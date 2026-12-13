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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Lays out the diagram of a BPMN document: shapes left to right in the order the process runs,
 * branches above and below each other, connections drawn as Camunda Modeler draws them.
 *
 * <p>
 * ELK places the shapes ({@link ElkPlacement}). Shapes get the sizes of {@link LayoutOptions}, and
 * the diagram keeps its top-left corner where it was. Branches keep the top-to-bottom order they
 * were drawn in, so laying out a laid-out diagram changes nothing. Labels move with their shape or
 * connection, keeping their distance to it.
 *
 * <p>
 * Only the values of coordinates change: the process, and everything else in the document, stays
 * byte for byte as it was. Every result is read back and checked before it is returned.
 *
 * <p>
 * Supported for now: one process, with tasks and other activities, events and gateways, drawn in
 * one diagram. Anything else (pools and lanes, subprocesses, boundary events, text annotations and
 * other artifacts, elements without a shape) is refused with a {@link BpmnLayoutException}.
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
            Box old = before.box(id).orElseThrow();
            moveLabel(text, edits, shape.labelBounds(), box.x() - old.x(), box.y() - old.y());
        });
        routes.forEach((id, route) -> {
            DiagramSource.Edge edge = Objects.requireNonNull(edges.get(id));
            if (edge.waypoints().size() < 2) {
                throw BpmnLayoutException
                    .unsupported(describe(document.summary(id)) + " has fewer than two waypoints");
            }
            edits.setWaypoints(edge.waypoints(), route);
            Point oldMiddle = middle(before.waypoints(id));
            Point newMiddle = middle(route);
            moveLabel(
                text,
                edits,
                edge.labelBounds(),
                newMiddle.x() - oldMiddle.x(),
                newMiddle.y() - oldMiddle.y()
            );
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
            if (SUBPROCESS_TYPES.contains(summary.type()) || graph.isAttached(id)) {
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
        List<ElkPlacement.Node> nodes = new ArrayList<>();
        List<ElkPlacement.Edge> edges = new ArrayList<>();
        for (String id : order) {
            String type = document.summary(id).type();
            int width = isGateway(type)
                ? options.gatewaySize()
                : isEvent(type) ? options.eventSize() : options.activityWidth();
            int height = isGateway(type)
                ? options.gatewaySize()
                : isEvent(type) ? options.eventSize() : options.activityHeight();
            nodes.add(new ElkPlacement.Node(id, width, height));
            graph.outgoing(id)
                .stream()
                .filter(ControlFlowEdge::isSequenceFlow)
                .sorted(visual.branches())
                .forEach(
                    flow -> edges
                        .add(new ElkPlacement.Edge(flow.id(), flow.source(), flow.target()))
                );
        }
        ElkPlacement.Placement placement = ElkPlacement.place(nodes, edges, options);

        DiagramGeometry before = document.geometry();
        double oldLeft = order.stream()
            .mapToDouble(id -> before.box(id).orElseThrow().x())
            .min()
            .orElseThrow();
        double oldTop = order.stream()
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
        double dx = Math.round(oldLeft) - newLeft;
        double dy = Math.round(oldTop) - newTop;

        placement.boxes()
            .forEach(
                (id, box) -> boxes.put(
                    id,
                    new Box(
                        Math.round(box.x() + dx),
                        Math.round(box.y() + dy),
                        box.width(),
                        box.height()
                    )
                )
            );
        for (ElkPlacement.Edge edge : edges) {
            Box source = Objects.requireNonNull(boxes.get(edge.source()));
            Box target = Objects.requireNonNull(boxes.get(edge.target()));
            List<Box> others = boxes.entrySet()
                .stream()
                .filter(
                    entry -> !entry.getKey().equals(edge.source())
                             && !entry.getKey().equals(edge.target())
                )
                .map(Map.Entry::getValue)
                .toList();
            routes.put(
                edge.id(),
                Routes
                    .modelerStyle(
                        source,
                        isGateway(document.summary(edge.source()).type()),
                        target,
                        others
                    )
                    .orElseGet(
                        () -> Objects.requireNonNull(placement.routes().get(edge.id()))
                            .stream()
                            .map(
                                point -> new Point(
                                    Math.round(point.x() + dx),
                                    Math.round(point.y() + dy)
                                )
                            )
                            .toList()
                    )
            );
        }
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

    /** The point halfway along a route. */
    static Point middle(List<Point> route) {
        double length = 0;
        for (int i = 1; i < route.size(); i++) {
            length += distance(route.get(i - 1), route.get(i));
        }
        double remaining = length / 2;
        for (int i = 1; i < route.size(); i++) {
            Point from = route.get(i - 1);
            Point to = route.get(i);
            double segment = distance(from, to);
            if (remaining <= segment && segment > 0) {
                double share = remaining / segment;
                return new Point(
                    Math.round(from.x() + (to.x() - from.x()) * share),
                    Math.round(from.y() + (to.y() - from.y()) * share)
                );
            }
            remaining -= segment;
        }
        return route.get(0);
    }

    private static double distance(Point from, Point to) {
        return Math.hypot(to.x() - from.x(), to.y() - from.y());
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
