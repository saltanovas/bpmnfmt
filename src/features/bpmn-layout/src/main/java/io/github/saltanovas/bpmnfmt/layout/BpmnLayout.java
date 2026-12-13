package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge;
import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.graph.DeferredJoinTraversal;
import io.github.saltanovas.bpmnfmt.graph.VisualOrder;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.BpmnDocumentException;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import io.github.saltanovas.bpmnfmt.model.ElementSummary;
import io.github.saltanovas.bpmnfmt.model.Scope;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Lays out the diagram of a BPMN document: shapes left to right in the order the process runs,
 * branches above and below each other, connections drawn as Camunda Modeler draws them.
 *
 * <p>
 * ELK places the shapes ({@link ElkPlacement}). Shapes get the sizes of {@link LayoutOptions}, and
 * the diagram keeps its top-left corner where it was, give or take the grid that shapes are snapped
 * to ({@link GridSnap}). Branches keep the top-to-bottom order they were drawn in, so laying out a
 * laid-out diagram changes nothing. Labels of events, gateways and connections go where Camunda
 * Modeler puts them ({@link Labels}); other labels move with their shape.
 *
 * <p>
 * Only the values of coordinates change: the process, and everything else in the document, stays
 * byte for byte as it was. Every result is read back and checked before it is returned.
 *
 * <p>
 * Supported for now: one process, with tasks and other activities, events, boundary events and
 * gateways, drawn in one diagram. Anything else (pools and lanes, subprocesses, text annotations
 * and other artifacts, elements without a shape) is refused with a {@link BpmnLayoutException}.
 */
public final class BpmnLayout {
    private static final Set<String> SUBPROCESS_TYPES = Set
        .of("subProcess", "transaction", "adHocSubProcess", "eventSubProcess");

    private final LayoutOptions options;

    /** Lays out every document with the same options. */
    public BpmnLayout(LayoutOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    /**
     * Lays out a document. Nothing is written anywhere; the caller decides what to do with the
     * result.
     *
     * @throws BpmnLayoutException
     *             if the document uses something layout doesn't support yet, or the result failed
     *             the safety check; the input is unaffected either way
     */
    public LayoutResult layout(BpmnDocument document) {
        String text = document.text();
        DiagramSource source = DiagramSource.read(text);
        ControlFlowGraph graph = supportedGraph(document, source);
        Map<String, DiagramSource.Shape> shapes = drawn(
            document,
            source.shapes(),
            DiagramSource.Shape::element,
            graph.nodes()
        );
        List<ControlFlowEdge> flows = graph.edges()
            .stream()
            .filter(ControlFlowEdge::isSequenceFlow)
            .toList();
        Map<String, DiagramSource.Edge> edges = drawn(
            document,
            source.edges(),
            DiagramSource.Edge::element,
            flows.stream().map(ControlFlowEdge::id).toList()
        );

        Map<String, Box> boxes = new LinkedHashMap<>();
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        place(document, graph, boxes, routes);

        TextEdits edits = new TextEdits(text);
        DiagramGeometry before = document.geometry();
        boxes.forEach((id, box) -> {
            DiagramSource.Shape shape = Objects.requireNonNull(shapes.get(id));
            edits.setCoordinates(
                shape.bounds(),
                Map.of("x", box.x(), "y", box.y(), "width", box.width(), "height", box.height())
            );
            SourceSpan label = shape.labelBounds();
            if (label == null) {
                return;
            }
            String type = document.summary(id).type();
            if (type.equals("boundaryEvent")) {
                Point corner = Labels.boundary(box);
                edits.setCoordinates(label, Map.of("x", corner.x(), "y", corner.y()));
            } else if (isGateway(type) || isEvent(type)) {
                Map<String, Double> size = TextEdits.coordinates(text, label);
                Point corner = Labels.outside(
                    box,
                    Objects.requireNonNull(size.get("width")),
                    Objects.requireNonNull(size.get("height")),
                    touches(routes.values(), box.centerX(), box.y() + box.height()),
                    touches(routes.values(), box.centerX(), box.y())
                );
                edits.setCoordinates(label, Map.of("x", corner.x(), "y", corner.y()));
            } else {
                Box old = before.box(id).orElseThrow();
                moveLabel(text, edits, label, box.x() - old.x(), box.y() - old.y());
            }
        });
        routes.forEach((id, route) -> {
            DiagramSource.Edge edge = Objects.requireNonNull(edges.get(id));
            if (edge.waypoints().size() < 2) {
                throw BpmnLayoutException
                    .unsupported(describe(document.summary(id)) + " has fewer than two waypoints");
            }
            edits.setWaypoints(edge.waypoints(), route);
            SourceSpan label = edge.labelBounds();
            if (label != null) {
                Map<String, Double> size = TextEdits.coordinates(text, label);
                Point corner = Labels.flow(
                    route,
                    Objects.requireNonNull(size.get("width")),
                    Objects.requireNonNull(size.get("height"))
                );
                edits.setCoordinates(label, Map.of("x", corner.x(), "y", corner.y()));
            }
        });
        String laidOut = edits.apply();
        BpmnDocument result = checked(document, source, laidOut, boxes, routes);
        return new LayoutResult(result, !Arrays.equals(result.toBytes(), document.toBytes()));
    }

    /** The control flow of the document's one process, after refusing what isn't supported. */
    private static ControlFlowGraph supportedGraph(BpmnDocument document, DiagramSource source) {
        if (source.diagrams().isEmpty()) {
            throw BpmnLayoutException.unsupported("The document has no diagram to lay out");
        }
        if (source.diagrams().size() > 1) {
            throw BpmnLayoutException.unsupported(
                "Laying out a document with more than one diagram isn't supported yet"
            );
        }
        for (DiagramSource.Shape shape : source.shapes()) {
            String element = shape.element();
            if (element != null && document.summary(element).type().equals("participant")) {
                throw BpmnLayoutException
                    .unsupported("Laying out pools and lanes isn't supported yet");
            }
        }
        List<Scope> processes = document.scopes()
            .stream()
            .filter(scope -> scope.parentId() == null)
            .toList();
        if (processes.size() != 1) {
            throw BpmnLayoutException.unsupported(
                "Laying out a document with " + processes.size()
                    + " processes isn't supported yet; only one"
            );
        }
        ControlFlowGraph graph = ControlFlowGraph.of(processes.get(0));
        for (String id : graph.nodes()) {
            ElementSummary summary = document.summary(id);
            if (
                SUBPROCESS_TYPES.contains(summary.type())
                || (summary.type().equals("boundaryEvent") && !graph.isAttached(id))
            ) {
                throw unsupported(summary);
            }
        }
        return graph;
    }

    /**
     * The diagram part that draws each element, after refusing parts that draw other elements and
     * elements that aren't drawn.
     */
    private static <T> Map<String, T> drawn(
        BpmnDocument document,
        List<T> parts,
        Function<T, @Nullable String> element,
        List<String> ids
    ) {
        Set<String> wanted = Set.copyOf(ids);
        Map<String, T> byElement = new LinkedHashMap<>();
        for (T part : parts) {
            String id = element.apply(part);
            if (id == null) {
                throw BpmnLayoutException
                    .unsupported("The diagram has a shape or edge that names no BPMN element");
            }
            if (!wanted.contains(id)) {
                throw unsupported(document.summary(id));
            }
            if (byElement.put(id, part) != null) {
                throw BpmnLayoutException
                    .unsupported(describe(document.summary(id)) + " is drawn more than once");
            }
        }
        for (String id : ids) {
            if (!byElement.containsKey(id)) {
                throw BpmnLayoutException.unsupported(
                    describe(document.summary(id))
                        + " isn't drawn in the diagram; adding missing shapes isn't supported yet"
                );
            }
        }
        return byElement;
    }

    /** Runs ELK, then moves the result to where the diagram was and draws the connections. */
    private void place(
        BpmnDocument document,
        ControlFlowGraph graph,
        Map<String, Box> boxes,
        Map<String, List<Point>> routes
    ) {
        VisualOrder visual = VisualOrder.of(document.geometry());
        List<String> order = DeferredJoinTraversal
            .traverse(graph, visual.nodes(), visual.branches())
            .order();
        DiagramGeometry before = document.geometry();
        Map<String, List<String>> attached = new LinkedHashMap<>();
        for (String id : order) {
            graph.outgoing(id)
                .stream()
                .filter(edge -> edge.kind() == ControlFlowEdge.Kind.ATTACHMENT)
                .map(ControlFlowEdge::target)
                .sorted(
                    Comparator
                        .<String>comparingDouble(event -> before.box(event).orElseThrow().centerX())
                        .thenComparing(Comparator.naturalOrder())
                )
                .forEach(
                    event -> attached.computeIfAbsent(id, host -> new ArrayList<>()).add(event)
                );
        }
        Map<String, String> hosts = new LinkedHashMap<>();
        attached.forEach((host, events) -> events.forEach(event -> hosts.put(event, host)));

        List<ElkPlacement.Node> nodes = new ArrayList<>();
        List<ControlFlowEdge> flows = new ArrayList<>();
        List<ElkPlacement.Edge> edges = new ArrayList<>();
        for (String id : order) {
            String host = hosts.get(id);
            if (host == null) {
                String type = document.summary(id).type();
                int width = isGateway(type)
                    ? options.gatewaySize()
                    : isEvent(type) ? options.eventSize() : options.activityWidth();
                int height = isGateway(type)
                    ? options.gatewaySize()
                    : isEvent(type) ? options.eventSize() : options.activityHeight();
                nodes.add(
                    new ElkPlacement.Node(
                        id,
                        width,
                        height,
                        attached.getOrDefault(id, List.of()).size()
                    )
                );
            }
            for (ControlFlowEdge flow : graph.outgoing(id)
                .stream()
                .filter(ControlFlowEdge::isSequenceFlow)
                .sorted(visual.branches())
                .toList()) {
                flows.add(flow);
                edges.add(
                    host == null
                        ? new ElkPlacement.Edge(flow.id(), id, flow.target(), 0)
                        : new ElkPlacement.Edge(
                            flow.id(),
                            host,
                            flow.target(),
                            Objects.requireNonNull(attached.get(host)).indexOf(id) + 1
                        )
                );
            }
        }
        ElkPlacement.Placement placement = ElkPlacement.place(nodes, edges, options);

        List<String> placed = nodes.stream().map(ElkPlacement.Node::id).toList();
        double oldLeft = placed.stream()
            .mapToDouble(id -> before.box(id).orElseThrow().x())
            .min()
            .orElseThrow();
        double oldTop = placed.stream()
            .mapToDouble(id -> before.box(id).orElseThrow().y())
            .min()
            .orElseThrow();
        double newLeft = placement.boxes()
            .values()
            .stream()
            .mapToDouble(Box::x)
            .min()
            .orElseThrow();
        double newTop = placement.boxes().values().stream().mapToDouble(Box::y).min().orElseThrow();
        double dx = oldLeft - newLeft;
        double dy = oldTop - newTop;
        Map<String, Box> moved = new LinkedHashMap<>();
        placement.boxes()
            .forEach(
                (id, box) -> moved
                    .put(id, new Box(box.x() + dx, box.y() + dy, box.width(), box.height()))
            );
        GridSnap grid = GridSnap.of(moved.values(), options.gridSize());
        moved.forEach((id, box) -> boxes.put(id, grid.box(box)));
        attached.forEach((host, events) -> {
            Box box = Objects.requireNonNull(boxes.get(host));
            for (int i = 0; i < events.size(); i++) {
                boxes.put(events.get(i), onBottom(box, events.size(), i + 1));
            }
        });

        Map<String, List<Point>> drawn = new LinkedHashMap<>();
        List<Detours.Detour> detours = new ArrayList<>();
        for (ControlFlowEdge flow : flows) {
            Box source = Objects.requireNonNull(boxes.get(flow.source()));
            Box target = Objects.requireNonNull(boxes.get(flow.target()));
            List<Box> others = boxes.entrySet()
                .stream()
                .filter(
                    entry -> !entry.getKey().equals(flow.source())
                             && !entry.getKey().equals(flow.target())
                )
                .map(Map.Entry::getValue)
                .toList();
            Optional<List<Point>> route = Routes.modelerStyle(
                source,
                isGateway(document.summary(flow.source()).type())
                        || hosts.containsKey(flow.source()),
                target,
                others
            );
            if (route.isPresent()) {
                drawn.put(flow.id(), route.get());
            } else if (!flow.isSelfLoop()) {
                detours.add(new Detours.Detour(flow.id(), flow.source(), flow.target()));
            }
        }
        drawn.putAll(
            Detours.route(
                detours,
                boxes,
                drawn.values(),
                options.verticalSpacing(),
                options.gridSize()
            )
        );
        for (ControlFlowEdge flow : flows) {
            List<Point> route = drawn.get(flow.id());
            routes.put(
                flow.id(),
                route != null
                    ? route
                    : elkRoute(
                        Objects.requireNonNull(placement.routes().get(flow.id())),
                        dx,
                        dy,
                        grid,
                        Objects.requireNonNull(boxes.get(flow.source())),
                        hosts.containsKey(flow.source()),
                        Objects.requireNonNull(boxes.get(flow.target()))
                    )
            );
        }
    }

    /**
     * A boundary event on the bottom of its host: the given one of several, spread evenly as the
     * host's ports are, with its centre on the host's bottom edge.
     */
    private Box onBottom(Box host, int count, int index) {
        double size = options.eventSize();
        double x = host.x() + ElkPlacement.bottomPortX(host.width(), count, index);
        double grid = options.gridSize();
        double centreX = Math.round(x / grid) * grid;
        return new Box(centreX - size / 2, host.y() + host.height() - size / 2, size, size);
    }

    /**
     * ELK's route, moved like the shapes. Its ends are put exactly where ELK started and ended it:
     * the middle of the source's right side, or the bottom of a boundary event, and the middle of
     * the target's left side.
     */
    private static List<Point> elkRoute(
        List<Point> route,
        double dx,
        double dy,
        GridSnap grid,
        Box source,
        boolean isBoundary,
        Box target
    ) {
        List<Point> points = new ArrayList<>();
        for (Point point : route) {
            points.add(grid.point(new Point(point.x() + dx, point.y() + dy)));
        }
        points.set(
            0,
            isBoundary
                ? new Point(source.centerX(), source.y() + source.height())
                : new Point(source.x() + source.width(), source.centerY())
        );
        points.set(points.size() - 1, new Point(target.x(), target.centerY()));
        return points;
    }

    private static void moveLabel(
        String text,
        TextEdits edits,
        @Nullable SourceSpan labelBounds,
        double dx,
        double dy
    ) {
        if (labelBounds == null || (dx == 0 && dy == 0)) {
            return;
        }
        Map<String, Double> label = TextEdits.coordinates(text, labelBounds);
        edits.setCoordinates(
            labelBounds,
            Map.of(
                "x",
                Objects.requireNonNull(label.get("x")) + dx,
                "y",
                Objects.requireNonNull(label.get("y")) + dy
            )
        );
    }

    /** Whether a route starts or ends at this point. */
    private static boolean touches(Collection<List<Point>> routes, double x, double y) {
        Point point = new Point(x, y);
        return routes.stream()
            .anyMatch(
                route -> route.get(0).equals(point) || route.get(route.size() - 1).equals(point)
            );
    }

    /**
     * Reads the result back and checks it independently: only diagrams changed, and they say
     * exactly what layout calculated.
     */
    private static BpmnDocument checked(
        BpmnDocument original,
        DiagramSource source,
        String text,
        Map<String, Box> boxes,
        Map<String, List<Point>> routes
    ) {
        BpmnDocument result;
        try {
            result = original.withText(text);
        } catch (BpmnDocumentException e) {
            throw BpmnLayoutException.failedCheck(
                "Layout was refused because the result is not valid BPMN: " + e.getMessage(),
                e
            );
        }
        if (
            !withoutDiagrams(original.text(), source.diagrams())
                .equals(withoutDiagrams(text, DiagramSource.read(text).diagrams()))
        ) {
            throw BpmnLayoutException
                .failedCheck("Layout was refused because it changed more than the diagram", null);
        }
        DiagramGeometry geometry = result.geometry();
        boxes.forEach((id, box) -> {
            if (!geometry.box(id).orElseThrow().equals(box)) {
                throw BpmnLayoutException.failedCheck(
                    "Layout was refused because the shape of " + id + " is wrong",
                    null
                );
            }
        });
        routes.forEach((id, route) -> {
            if (!geometry.waypoints(id).equals(route)) {
                throw BpmnLayoutException.failedCheck(
                    "Layout was refused because the edge of " + id + " is wrong",
                    null
                );
            }
        });
        return result;
    }

    private static String withoutDiagrams(String text, List<SourceSpan> diagrams) {
        StringBuilder result = new StringBuilder();
        int copied = 0;
        for (SourceSpan diagram : diagrams) {
            result.append(text, copied, diagram.start());
            copied = diagram.end();
        }
        return result.append(text, copied, text.length()).toString();
    }

    private static boolean isGateway(String type) {
        return type.endsWith("Gateway");
    }

    private static boolean isEvent(String type) {
        return type.endsWith("Event");
    }

    private static BpmnLayoutException unsupported(ElementSummary element) {
        return BpmnLayoutException.unsupported(
            "Laying out " + plural(element.type()) + " isn't supported yet: " + describe(element)
        );
    }

    /** "the user task "Review order" (Task_1)". */
    private static String describe(ElementSummary element) {
        String words = words(element.type());
        return element.name() == null || element.name().isBlank()
            ? words + " " + element.id()
            : words + " \"" + element.name() + "\" (" + element.id() + ")";
    }

    private static String plural(String type) {
        return switch (type) {
            case "adHocSubProcess" -> "ad-hoc subprocesses";
            default -> words(type) + (type.endsWith("Process") ? "es" : "s");
        };
    }

    /** "userTask" becomes "user task". */
    private static String words(String type) {
        return type.replaceAll("([a-z])([A-Z])", "$1 $2")
            .toLowerCase(Locale.ROOT)
            .replace("sub process", "subprocess");
    }
}
