package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge;
import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.graph.DeferredJoinTraversal;
import io.github.saltanovas.bpmnfmt.graph.VisualOrder;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * Places the shapes and connections of a process, and of the subprocesses in it.
 *
 * <p>
 * Each scope is laid out on its own, innermost first, in a frame of its own: ELK places the shapes
 * ({@link ElkPlacement}), their centres are snapped to the grid ({@link GridSnap}), and the
 * connections are drawn ({@link Routes}, {@link Detours}). A subprocess is then one big shape in
 * its parent, sized to hold its content with padding around it, and its content moves along with
 * it. Event subprocesses take no part in the flow of their parent: they go in a row below
 * everything else in it. Boundary events sit on the bottom of their activity.
 *
 * <p>
 * Subprocesses get a width and height that are multiples of twice the grid, and their content is
 * padded so that it lands on the grid too.
 */
final class ScopePlacement {
    /** Where everything goes. */
    record Placement(Map<String, Box> boxes, Map<String, List<Point>> routes) {}

    /** A scope laid out in a frame of its own. */
    private record Local(Map<String, Box> boxes, Map<String, List<Point>> routes) {
        boolean isEmpty() {
            return boxes.isEmpty();
        }

        double left() {
            return extent(Box::x, Point::x, true);
        }

        double top() {
            return extent(Box::y, Point::y, true);
        }

        double right() {
            return extent(box -> box.x() + box.width(), Point::x, false);
        }

        double bottom() {
            return extent(box -> box.y() + box.height(), Point::y, false);
        }

        private double extent(
            ToDoubleFunction<Box> ofBox,
            ToDoubleFunction<Point> ofPoint,
            boolean isMinimum
        ) {
            double result = isMinimum ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
            for (Box box : boxes.values()) {
                double value = ofBox.applyAsDouble(box);
                result = isMinimum ? Math.min(result, value) : Math.max(result, value);
            }
            for (List<Point> route : routes.values()) {
                for (Point point : route) {
                    double value = ofPoint.applyAsDouble(point);
                    result = isMinimum ? Math.min(result, value) : Math.max(result, value);
                }
            }
            return result;
        }
    }

    /** A subprocess's content and how it sits inside the subprocess. */
    private record Frame(Local content, double leftPadding, double topPadding, Box size) {}

    private final BpmnDocument document;
    private final LayoutOptions options;
    private final DiagramGeometry before;

    private ScopePlacement(BpmnDocument document, LayoutOptions options) {
        this.document = document;
        this.options = options;
        this.before = document.geometry();
    }

    /**
     * Places everything in the process. The diagram keeps its top-left corner where it was, moved
     * right or down by less than the grid so that shapes land on the grid.
     */
    static Placement place(BpmnDocument document, Scope process, LayoutOptions options) {
        ScopePlacement placement = new ScopePlacement(document, options);
        ControlFlowGraph graph = ControlFlowGraph.of(process);
        Local local = placement.layOut(graph);
        List<String> placed = graph.nodes().stream().filter(id -> !graph.isAttached(id)).toList();
        double oldLeft = placed.stream()
            .mapToDouble(id -> placement.before.box(id).orElseThrow().x())
            .min()
            .orElseThrow();
        double oldTop = placed.stream()
            .mapToDouble(id -> placement.before.box(id).orElseThrow().y())
            .min()
            .orElseThrow();
        double newLeft = placed.stream()
            .mapToDouble(id -> Objects.requireNonNull(local.boxes().get(id)).x())
            .min()
            .orElseThrow();
        double newTop = placed.stream()
            .mapToDouble(id -> Objects.requireNonNull(local.boxes().get(id)).y())
            .min()
            .orElseThrow();
        int grid = options.gridSize();
        Local moved = moved(
            local,
            GridSnap.ceil(oldLeft - newLeft, grid),
            GridSnap.ceil(oldTop - newTop, grid)
        );
        return new Placement(moved.boxes(), moved.routes());
    }

    /** Lays out one scope, and the subprocesses in it, in a frame of its own. */
    private Local layOut(ControlFlowGraph graph) {
        VisualOrder visual = VisualOrder.of(before);
        List<String> order = DeferredJoinTraversal
            .traverse(graph, visual.nodes(), visual.branches())
            .order();
        Set<String> eventSubProcesses = Set.copyOf(graph.eventSubProcesses());

        Map<String, Frame> frames = new LinkedHashMap<>();
        for (String id : order) {
            Optional<Scope> scope = document.scope(id);
            if (scope.isPresent()) {
                frames.put(id, frame(layOut(ControlFlowGraph.of(scope.get()))));
            }
        }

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
            if (host == null && !eventSubProcesses.contains(id)) {
                Box size = size(id, frames);
                nodes.add(
                    new ElkPlacement.Node(
                        id,
                        (int) size.width(),
                        (int) size.height(),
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

        Map<String, Box> boxes = new LinkedHashMap<>();
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        if (!nodes.isEmpty()) {
            ElkPlacement.Placement placement = ElkPlacement.place(nodes, edges, options);
            GridSnap grid = GridSnap.of(placement.boxes().values(), options.gridSize());
            placement.boxes().forEach((id, box) -> boxes.put(id, grid.box(box)));
            attached.forEach((host, events) -> {
                Box box = Objects.requireNonNull(boxes.get(host));
                for (int i = 0; i < events.size(); i++) {
                    boxes.put(events.get(i), onBottom(box, events.size(), i + 1));
                }
            });
            routes.putAll(route(flows, boxes, hosts, placement, grid));
        }
        placeBelow(
            order.stream().filter(eventSubProcesses::contains).toList(),
            frames,
            boxes,
            routes
        );

        frames.forEach((id, frame) -> {
            if (frame.content().isEmpty()) {
                return;
            }
            Box box = Objects.requireNonNull(boxes.get(id));
            Local content = moved(
                frame.content(),
                box.x() + frame.leftPadding() - frame.content().left(),
                box.y() + frame.topPadding() - frame.content().top()
            );
            boxes.putAll(content.boxes());
            routes.putAll(content.routes());
        });
        return new Local(boxes, routes);
    }

    /** The routes of the connections of one scope, drawn between its placed shapes. */
    private Map<String, List<Point>> route(
        List<ControlFlowEdge> flows,
        Map<String, Box> boxes,
        Map<String, String> hosts,
        ElkPlacement.Placement placement,
        GridSnap grid
    ) {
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
                isGateway(type(flow.source())) || hosts.containsKey(flow.source()),
                target,
                others
            );
            if (route.isPresent()) {
                drawn.put(flow.id(), route.get());
            } else {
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
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        for (ControlFlowEdge flow : flows) {
            List<Point> route = drawn.get(flow.id());
            routes.put(
                flow.id(),
                route != null
                    ? route
                    : elkRoute(
                        Objects.requireNonNull(placement.routes().get(flow.id())),
                        grid,
                        Objects.requireNonNull(boxes.get(flow.source())),
                        hosts.containsKey(flow.source()),
                        Objects.requireNonNull(boxes.get(flow.target()))
                    )
            );
        }
        return routes;
    }

    /**
     * Puts event subprocesses in a row below everything else in their scope, starting at its left
     * edge, a vertical spacing below its lowest shape or line.
     */
    private void placeBelow(
        List<String> eventSubProcesses,
        Map<String, Frame> frames,
        Map<String, Box> boxes,
        Map<String, List<Point>> routes
    ) {
        if (eventSubProcesses.isEmpty()) {
            return;
        }
        int grid = options.gridSize();
        Local above = new Local(boxes, routes);
        double x = above.isEmpty() ? 0 : GridSnap.ceil(above.left(), grid);
        double y = above.isEmpty()
            ? 0
            : GridSnap.ceil(above.bottom() + options.verticalSpacing(), grid);
        for (String id : eventSubProcesses) {
            Box size = Objects.requireNonNull(frames.get(id)).size();
            boxes.put(id, new Box(x, y, size.width(), size.height()));
            x = GridSnap.ceil(x + size.width() + options.horizontalSpacing(), grid);
        }
    }

    /**
     * The frame of a subprocess around its content: padding on every side, a little more on the
     * left and top where needed to put the content on the grid, and a size rounded up to a multiple
     * of twice the grid, so that a subprocess centred on the grid has its corner on it too.
     */
    private Frame frame(Local content) {
        int grid = options.gridSize();
        if (content.isEmpty()) {
            return new Frame(
                content,
                0,
                0,
                new Box(0, 0, options.activityWidth(), options.activityHeight())
            );
        }
        int padding = options.subprocessPadding();
        double left = padding + Math.floorMod(Math.round(content.left()) - padding, grid);
        double top = padding + Math.floorMod(Math.round(content.top()) - padding, grid);
        double width = GridSnap.ceil(left + content.right() - content.left() + padding, 2 * grid);
        double height = GridSnap.ceil(top + content.bottom() - content.top() + padding, 2 * grid);
        return new Frame(content, left, top, new Box(0, 0, width, height));
    }

    private Box size(String id, Map<String, Frame> frames) {
        Frame frame = frames.get(id);
        if (frame != null) {
            return frame.size();
        }
        String type = type(id);
        if (isGateway(type)) {
            return new Box(0, 0, options.gatewaySize(), options.gatewaySize());
        }
        if (isEvent(type)) {
            return new Box(0, 0, options.eventSize(), options.eventSize());
        }
        return new Box(0, 0, options.activityWidth(), options.activityHeight());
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
     * ELK's route, snapped like the shapes. Its ends are put exactly where ELK started and ended
     * it: the middle of the source's right side, or the bottom of a boundary event, and the middle
     * of the target's left side.
     */
    private static List<Point> elkRoute(
        List<Point> route,
        GridSnap grid,
        Box source,
        boolean isBoundary,
        Box target
    ) {
        List<Point> points = new ArrayList<>();
        for (Point point : route) {
            points.add(grid.point(point));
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

    private static Local moved(Local local, double dx, double dy) {
        Map<String, Box> boxes = new LinkedHashMap<>();
        local.boxes()
            .forEach(
                (id, box) -> boxes
                    .put(id, new Box(box.x() + dx, box.y() + dy, box.width(), box.height()))
            );
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        local.routes()
            .forEach(
                (id, route) -> routes.put(
                    id,
                    route.stream().map(point -> new Point(point.x() + dx, point.y() + dy)).toList()
                )
            );
        return new Local(boxes, routes);
    }

    private String type(String id) {
        return document.summary(id).type();
    }

    static boolean isGateway(String type) {
        return type.endsWith("Gateway");
    }

    static boolean isEvent(String type) {
        return type.endsWith("Event");
    }
}
