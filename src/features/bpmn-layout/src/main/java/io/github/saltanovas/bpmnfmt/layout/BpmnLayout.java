package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge;
import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.BpmnDocumentException;
import io.github.saltanovas.bpmnfmt.model.Collaboration;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import io.github.saltanovas.bpmnfmt.model.ElementSummary;
import io.github.saltanovas.bpmnfmt.model.Scope;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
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
        refuseUnsupported(document, source);
        List<ControlFlowGraph> graphs = document.scopes()
            .stream()
            .map(ControlFlowGraph::of)
            .toList();
        Collaboration collaboration = document.collaboration();
        List<String> shapeIds = new ArrayList<>();
        graphs.forEach(graph -> shapeIds.addAll(graph.nodes()));
        for (Collaboration.Pool pool : collaboration.pools()) {
            shapeIds.add(pool.id());
            if (pool.processId() != null) {
                document.lanes(pool.processId()).forEach(lane -> shapeIds.add(lane.id()));
            }
        }
        List<String> edgeIds = new ArrayList<>();
        graphs.forEach(
            graph -> graph.edges()
                .stream()
                .filter(ControlFlowEdge::isSequenceFlow)
                .forEach(edge -> edgeIds.add(edge.id()))
        );
        collaboration.messageFlows().forEach(flow -> edgeIds.add(flow.id()));
        Map<String, DiagramSource.Shape> shapes = drawn(
            document,
            source.shapes(),
            DiagramSource.Shape::element,
            shapeIds
        );
        Map<String, DiagramSource.Edge> edges = drawn(
            document,
            source.edges(),
            DiagramSource.Edge::element,
            edgeIds
        );
        refuseCollapsedAndVertical(document, shapes);

        DiagramPlacement.Placement placement = DiagramPlacement.place(document, options);
        Map<String, Box> boxes = placement.boxes();
        Map<String, List<Point>> routes = placement.routes();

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
            } else if (ScopePlacement.isGateway(type) || ScopePlacement.isEvent(type)) {
                Map<String, Double> size = TextEdits.coordinates(text, label);
                Point corner = Labels.outside(
                    box,
                    Objects.requireNonNull(size.get("width")),
                    Objects.requireNonNull(size.get("height")),
                    hasRouteEndAt(routes.values(), box.centerX(), box.y() + box.height()),
                    hasRouteEndAt(routes.values(), box.centerX(), box.y())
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

    /** Refuses a document whose structure layout doesn't support yet. */
    private static void refuseUnsupported(BpmnDocument document, DiagramSource source) {
        if (source.diagrams().isEmpty()) {
            throw BpmnLayoutException.unsupported("The document has no diagram to lay out");
        }
        if (source.diagrams().size() > 1) {
            throw BpmnLayoutException.unsupported(
                "Laying out a document with more than one diagram isn't supported yet"
            );
        }
        List<Scope> processes = document.scopes()
            .stream()
            .filter(scope -> scope.parentId() == null)
            .toList();
        List<Collaboration.Pool> pools = document.collaboration().pools();
        if (pools.isEmpty()) {
            if (processes.size() != 1) {
                throw BpmnLayoutException.unsupported(
                    "Laying out a document with " + processes.size()
                        + " processes and no pools isn't supported yet; only one"
                );
            }
            if (!document.lanes(processes.get(0).id()).isEmpty()) {
                throw BpmnLayoutException
                    .unsupported("Laying out lanes outside a pool isn't supported yet");
            }
        } else {
            Set<String> inPools = new HashSet<>();
            for (Collaboration.Pool pool : pools) {
                String processId = pool.processId();
                if (processId != null && !inPools.add(processId)) {
                    throw BpmnLayoutException.unsupported(
                        "Laying out a process in more than one pool isn't supported yet: process "
                            + processId
                    );
                }
            }
            if (inPools.isEmpty()) {
                throw BpmnLayoutException
                    .unsupported("The document has no process to lay out, only empty pools");
            }
            for (Scope process : processes) {
                if (!inPools.contains(process.id())) {
                    throw BpmnLayoutException.unsupported(
                        "Laying out a process outside the pools isn't supported yet: process "
                            + process.id()
                    );
                }
                for (Collaboration.Lane lane : document.lanes(process.id())) {
                    if (!lane.lanes().isEmpty()) {
                        throw BpmnLayoutException.unsupported(
                            "Laying out lanes inside lanes isn't supported yet: lane " + lane.id()
                        );
                    }
                }
            }
        }
        for (Scope scope : document.scopes()) {
            ControlFlowGraph graph = ControlFlowGraph.of(scope);
            for (String id : graph.nodes()) {
                ElementSummary summary = document.summary(id);
                if (
                    summary.type().equals("adHocSubProcess")
                    || (summary.type().equals("boundaryEvent") && !graph.isAttached(id))
                ) {
                    throw unsupported(summary);
                }
            }
        }
    }

    /**
     * Refuses subprocesses drawn collapsed, whose content is drawn on a page of its own or not at
     * all, and pools and lanes drawn top to bottom.
     */
    private static void refuseCollapsedAndVertical(
        BpmnDocument document,
        Map<String, DiagramSource.Shape> shapes
    ) {
        shapes.forEach((id, shape) -> {
            if (document.scope(id).isPresent() && !shape.isExpanded()) {
                throw BpmnLayoutException.unsupported(
                    "Laying out collapsed subprocesses isn't supported yet: "
                        + describe(document.summary(id))
                );
            }
            if (shape.isVertical()) {
                throw BpmnLayoutException.unsupported(
                    "Laying out pools and lanes drawn top to bottom isn't supported yet: "
                        + describe(document.summary(id))
                );
            }
        });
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
    private static boolean hasRouteEndAt(Collection<List<Point>> routes, double x, double y) {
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

    private static BpmnLayoutException unsupported(ElementSummary element) {
        return BpmnLayoutException.unsupported(
            "Laying out " + plural(element.type()) + " isn't supported yet: " + describe(element)
        );
    }

    /** "the user task "Review order" (Task_1)". */
    static String describe(ElementSummary element) {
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
