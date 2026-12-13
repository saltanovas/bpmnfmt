package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge;
import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.graph.DeferredJoinTraversal;
import io.github.saltanovas.bpmnfmt.graph.VisualOrder;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Collaboration.Lane;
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
import java.util.function.Function;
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
 * everything else in it. Boundary events sit on the bottom of their activity. A process with lanes
 * gets a band for each lane, and its shapes move down into their lane's band.
 *
 * <p>
 * Subprocesses get a width and height that are multiples of twice the grid, and their content is
 * padded so that it lands on the grid too.
 */
final class ScopePlacement {
    /** Where a lane goes, top to bottom, in the frame of its process. */
    record Band(double top, double height) {}

    /** A process laid out in a frame of its own, with the bands of its lanes. */
    record Laid(Map<String, Box> boxes, Map<String, List<Point>> routes, Map<String, Band> lanes) {}

    /** Draws the connections of a scope between shapes that may have moved after ELK. */
    @FunctionalInterface
    private interface Routing {
        Map<String, List<Point>> route(Map<String, Box> boxes, Map<String, Double> shifts);
    }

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

    /** How often lanes are arranged again to make room for loops, before giving up. */
    private static final int MAX_PASSES = 10;

    private final BpmnDocument document;
    private final LayoutOptions options;
    private final DiagramGeometry before;

    private ScopePlacement(BpmnDocument document, LayoutOptions options) {
        this.document = document;
        this.options = options;
        this.before = document.geometry();
    }

    /**
     * Lays out a process in a frame of its own. With lanes, each lane gets a band: the bands are
     * stacked from 0 down, in the order the lanes were drawn.
     */
    static Laid place(
        BpmnDocument document,
        Scope process,
        List<Lane> lanes,
        LayoutOptions options
    ) {
        Map<String, Band> bands = new LinkedHashMap<>();
        Local local = new ScopePlacement(document, options)
            .layOut(ControlFlowGraph.of(process), lanes, bands);
        return new Laid(local.boxes(), local.routes(), bands);
    }

    /** Lays out one scope, and the subprocesses in it, in a frame of its own. */
    private Local layOut(ControlFlowGraph graph, List<Lane> lanes, Map<String, Band> bands) {
        VisualOrder visual = VisualOrder.of(before);
        List<String> order = DeferredJoinTraversal
            .traverse(graph, visual.nodes(), visual.branches())
            .order();
        Set<String> eventSubProcesses = Set.copyOf(graph.eventSubProcesses());

        Map<String, Frame> frames = new LinkedHashMap<>();
        for (String id : order) {
            Optional<Scope> scope = document.scope(id);
            if (scope.isPresent()) {
                frames.put(
                    id,
                    frame(
                        layOut(ControlFlowGraph.of(scope.get()), List.of(), new LinkedHashMap<>())
                    )
                );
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

        Map<String, Box> placed = new LinkedHashMap<>();
        Routing routing = (boxes, shifts) -> Map.of();
        if (!nodes.isEmpty()) {
            ElkPlacement.Placement placement = ElkPlacement.place(nodes, edges, options);
            GridSnap grid = GridSnap.of(placement.boxes().values(), options.gridSize());
            placement.boxes().forEach((id, box) -> placed.put(id, grid.box(box)));
            attached.forEach((host, events) -> {
                Box box = Objects.requireNonNull(placed.get(host));
                for (int i = 0; i < events.size(); i++) {
                    placed.put(events.get(i), onBottom(box, events.size(), i + 1));
                }
            });
            routing = (boxes, shifts) -> route(flows, boxes, hosts, flow -> {
                double shift = shifts.getOrDefault(flow.source(), 0.0);
                return elkRoute(
                    Objects.requireNonNull(placement.routes().get(flow.id())),
                    grid,
                    shift,
                    Objects.requireNonNull(boxes.get(flow.source())),
                    hosts.containsKey(flow.source()),
                    Objects.requireNonNull(boxes.get(flow.target()))
                );
            });
        }
        List<String> handlers = order.stream().filter(eventSubProcesses::contains).toList();
        Map<String, Box> boxes = new LinkedHashMap<>();
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        if (lanes.isEmpty()) {
            boxes.putAll(placed);
            routes.putAll(routing.route(boxes, Map.of()));
            placeBelow(handlers, frames, boxes, routes);
        } else {
            inLanes(
                new Lanes(
                    lanes,
                    laneOf(graph, lanes, hosts),
                    flows,
                    placed,
                    handlers,
                    frames,
                    routing
                ),
                boxes,
                routes,
                bands
            );
        }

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
        Function<ControlFlowEdge, List<Point>> fallback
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
            routes.put(flow.id(), route != null ? route : fallback.apply(flow));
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

    /** What lanes are arranged from. */
    private record Lanes(
        List<Lane> lanes,
        Map<String, String> laneOf,
        List<ControlFlowEdge> flows,
        Map<String, Box> placed,
        List<String> handlers,
        Map<String, Frame> frames,
        Routing routing
    ) {}

    /**
     * The lane of every shape in a process with lanes. A boundary event goes with its activity,
     * whatever lane lists it.
     */
    private Map<String, String> laneOf(
        ControlFlowGraph graph,
        List<Lane> lanes,
        Map<String, String> hosts
    ) {
        Set<String> nodes = Set.copyOf(graph.nodes());
        Map<String, String> laneOf = new LinkedHashMap<>();
        for (Lane lane : lanes) {
            for (String id : lane.flowNodeIds()) {
                if (!nodes.contains(id)) {
                    throw BpmnLayoutException.unsupported(
                        "Laying out a lane that lists a shape inside a subprocess isn't supported"
                            + " yet: lane " + lane.id() + " lists "
                            + BpmnLayout.describe(document.summary(id))
                    );
                }
                if (!hosts.containsKey(id) && laneOf.put(id, lane.id()) != null) {
                    throw BpmnLayoutException.unsupported(
                        BpmnLayout.describe(document.summary(id)) + " is in more than one lane"
                    );
                }
            }
        }
        for (String id : graph.nodes()) {
            String host = hosts.get(id);
            if (host != null) {
                continue;
            }
            if (!laneOf.containsKey(id)) {
                throw BpmnLayoutException.unsupported(
                    BpmnLayout.describe(document.summary(id))
                        + " isn't in a lane; every shape in a pool with lanes must be in one"
                );
            }
        }
        hosts.forEach((event, host) -> laneOf.put(event, Objects.requireNonNull(laneOf.get(host))));
        return laneOf;
    }

    /**
     * Arranges a process with lanes. Each lane gets a band of its own, top to bottom in the order
     * the lanes were drawn, and ELK's places are moved down into the band of each shape's lane, by
     * a multiple of the grid. Within a band, shapes keep their places relative to each other. A
     * band holds its shapes, the loops between them and padding; event subprocesses go in a row at
     * the bottom of their lane. Loops are only known once the shapes are placed, so the bands are
     * arranged again, with room for them, until they fit.
     */
    private void inLanes(
        Lanes in,
        Map<String, Box> boxes,
        Map<String, List<Point>> routes,
        Map<String, Band> bands
    ) {
        List<Lane> lanes = in.lanes()
            .stream()
            .sorted(Comparator.comparingDouble(lane -> before.box(lane.id()).orElseThrow().y()))
            .toList();
        Map<String, Double> above = new LinkedHashMap<>();
        Map<String, Double> below = new LinkedHashMap<>();
        for (int pass = 0;; pass++) {
            if (pass == MAX_PASSES) {
                throw new IllegalStateException(
                    "The lanes didn't settle in " + MAX_PASSES + " passes"
                );
            }
            boxes.clear();
            bands.clear();
            Map<String, Double> shifts = arrange(in, lanes, above, below, boxes, bands);
            routes.clear();
            routes.putAll(in.routing().route(boxes, shifts));
            if (!hasGrown(in, boxes, routes, above, below)) {
                return;
            }
        }
    }

    /** Places the shapes of each lane in its band; returns how far each shape moved down. */
    private Map<String, Double> arrange(
        Lanes in,
        List<Lane> lanes,
        Map<String, Double> above,
        Map<String, Double> below,
        Map<String, Box> boxes,
        Map<String, Band> bands
    ) {
        int grid = options.gridSize();
        int padding = options.subprocessPadding();
        double left = in.placed().values().stream().mapToDouble(Box::x).min().orElse(0);
        Map<String, Double> shifts = new LinkedHashMap<>();
        double top = 0;
        for (Lane lane : lanes) {
            List<String> members = members(in, lane);
            double bottom = top + padding;
            double next = top + padding;
            if (!members.isEmpty()) {
                double contentTop = top(in.placed(), members) - above.getOrDefault(lane.id(), 0.0);
                double contentBottom = bottom(in.placed(), members)
                    + below.getOrDefault(lane.id(), 0.0);
                double shift = GridSnap.ceil(top + padding - contentTop, grid);
                for (String id : members) {
                    Box box = Objects.requireNonNull(in.placed().get(id));
                    boxes.put(id, new Box(box.x(), box.y() + shift, box.width(), box.height()));
                    shifts.put(id, shift);
                }
                bottom = contentBottom + shift;
                next = bottom + options.verticalSpacing();
            }
            double x = GridSnap.ceil(left, grid);
            double y = GridSnap.ceil(next, grid);
            boolean isEmpty = members.isEmpty();
            for (String id : in.handlers()) {
                if (lane.id().equals(in.laneOf().get(id))) {
                    Box size = Objects.requireNonNull(in.frames().get(id)).size();
                    boxes.put(id, new Box(x, y, size.width(), size.height()));
                    x = GridSnap.ceil(x + size.width() + options.horizontalSpacing(), grid);
                    bottom = Math.max(bottom, y + size.height());
                    isEmpty = false;
                }
            }
            if (isEmpty) {
                bottom = top + padding + options.activityHeight();
            }
            double height = GridSnap.ceil(bottom + padding - top, grid);
            bands.put(lane.id(), new Band(top, height));
            top += height;
        }
        return shifts;
    }

    /**
     * Whether a connection between two shapes of one lane reaches further above or below them than
     * the room left for it; if so, the room grows to fit.
     */
    private static boolean hasGrown(
        Lanes in,
        Map<String, Box> boxes,
        Map<String, List<Point>> routes,
        Map<String, Double> above,
        Map<String, Double> below
    ) {
        boolean hasGrown = false;
        for (ControlFlowEdge flow : in.flows()) {
            String lane = Objects.requireNonNull(in.laneOf().get(flow.source()));
            if (!lane.equals(in.laneOf().get(flow.target()))) {
                continue;
            }
            Lane of = in.lanes()
                .stream()
                .filter(l -> l.id().equals(lane))
                .findFirst()
                .orElseThrow();
            List<String> members = members(in, of);
            List<Point> route = Objects.requireNonNull(routes.get(flow.id()));
            double highest = route.stream().mapToDouble(Point::y).min().orElseThrow();
            double lowest = route.stream().mapToDouble(Point::y).max().orElseThrow();
            double up = top(boxes, members) - highest;
            double down = lowest - bottom(boxes, members);
            if (up > above.getOrDefault(lane, 0.0)) {
                above.put(lane, up);
                hasGrown = true;
            }
            if (down > below.getOrDefault(lane, 0.0)) {
                below.put(lane, down);
                hasGrown = true;
            }
        }
        return hasGrown;
    }

    /** The shapes ELK placed in a lane, with their boundary events. */
    private static List<String> members(Lanes in, Lane lane) {
        return in.placed()
            .keySet()
            .stream()
            .filter(id -> lane.id().equals(in.laneOf().get(id)))
            .toList();
    }

    private static double top(Map<String, Box> boxes, List<String> ids) {
        return ids.stream()
            .mapToDouble(id -> Objects.requireNonNull(boxes.get(id)).y())
            .min()
            .orElseThrow();
    }

    private static double bottom(Map<String, Box> boxes, List<String> ids) {
        return ids.stream().mapToDouble(id -> {
            Box box = Objects.requireNonNull(boxes.get(id));
            return box.y() + box.height();
        }).max().orElseThrow();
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
     * ELK's route, snapped like the shapes and moved down with its source's lane. Its ends are put
     * exactly where ELK started and ended it: the middle of the source's right side, or the bottom
     * of a boundary event, and the middle of the target's left side. Where the target's lane moved
     * it to another height, the route steps up or down halfway along its last stretch.
     */
    private List<Point> elkRoute(
        List<Point> route,
        GridSnap grid,
        double shift,
        Box source,
        boolean isBoundary,
        Box target
    ) {
        List<Point> points = new ArrayList<>();
        for (Point point : route.subList(0, route.size() - 1)) {
            Point snapped = grid.point(point);
            points.add(new Point(snapped.x(), snapped.y() + shift));
        }
        points.set(
            0,
            isBoundary
                ? new Point(source.centerX(), source.y() + source.height())
                : new Point(source.x() + source.width(), source.centerY())
        );
        Point last = points.get(points.size() - 1);
        Point end = new Point(target.x(), target.centerY());
        if (last.y() != end.y()) {
            double step = options.gridSize();
            double middle = Math.round((last.x() + end.x()) / 2 / step) * step;
            points.add(new Point(middle, last.y()));
            points.add(new Point(middle, end.y()));
        }
        points.add(end);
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
