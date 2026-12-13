package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Collaboration;
import io.github.saltanovas.bpmnfmt.model.Collaboration.MessageFlow;
import io.github.saltanovas.bpmnfmt.model.Collaboration.Pool;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToDoubleFunction;
import java.util.stream.DoubleStream;

/**
 * Places a whole diagram: its one process, or the pools of its collaboration with their lanes and
 * the message flows between them.
 *
 * <p>
 * Pools are stacked top to bottom in the order they were drawn, a vertical spacing apart, and all
 * get the width of the widest. Each pool has a band on its left for its name, as Camunda Modeler
 * draws it; its lanes fill the rest. A pool drawn as a black box, without a process, keeps its
 * height. A message flow leaves the top or bottom of its source, towards the other pool, and steps
 * sideways in the gap below or above the source's pool.
 *
 * <p>
 * The diagram keeps its top-left corner where it was, moved right or down by less than the grid so
 * that shapes land on the grid.
 */
final class DiagramPlacement {
    /** Width of the band on the left of a pool that holds its name, as Camunda Modeler draws it. */
    static final int LABEL_BAND = 30;

    /** Where everything goes. */
    record Placement(Map<String, Box> boxes, Map<String, List<Point>> routes) {}

    private DiagramPlacement() {}

    /** Places the diagram of a document that layout supports. */
    static Placement place(BpmnDocument document, LayoutOptions options) {
        DiagramGeometry before = document.geometry();
        Collaboration collaboration = document.collaboration();
        if (collaboration.pools().isEmpty()) {
            Scope process = document.scopes()
                .stream()
                .filter(scope -> scope.parentId() == null)
                .findFirst()
                .orElseThrow();
            ScopePlacement.Laid laid = ScopePlacement.place(document, process, List.of(), options);
            ControlFlowGraph graph = ControlFlowGraph.of(process);
            List<String> placed = graph.nodes()
                .stream()
                .filter(id -> !graph.isAttached(id))
                .toList();
            return kept(new Placement(laid.boxes(), laid.routes()), placed, before, options);
        }

        int grid = options.gridSize();
        int padding = options.subprocessPadding();
        List<Pool> pools = collaboration.pools()
            .stream()
            .sorted(Comparator.comparingDouble(pool -> before.box(pool.id()).orElseThrow().y()))
            .toList();
        Map<String, ScopePlacement.Laid> laid = new LinkedHashMap<>();
        double width = 0;
        for (Pool pool : pools) {
            String processId = pool.processId();
            if (processId != null) {
                ScopePlacement.Laid content = ScopePlacement.place(
                    document,
                    document.scope(processId).orElseThrow(),
                    document.lanes(processId),
                    options
                );
                laid.put(pool.id(), content);
                double contentWidth = content.boxes().isEmpty()
                    ? options.activityWidth()
                    : right(content) - left(content);
                width = Math.max(width, bands(content) + 2 * padding + grid + contentWidth);
            }
        }
        width = GridSnap.ceil(width, grid);

        Map<String, Box> boxes = new LinkedHashMap<>();
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        double y = 0;
        for (Pool pool : pools) {
            ScopePlacement.Laid content = laid.get(pool.id());
            double height;
            if (content == null) {
                height = before.box(pool.id()).orElseThrow().height();
            } else if (!content.lanes().isEmpty()) {
                height = content.lanes()
                    .values()
                    .stream()
                    .mapToDouble(ScopePlacement.Band::height)
                    .sum();
                for (Map.Entry<String, ScopePlacement.Band> lane : content.lanes().entrySet()) {
                    boxes.put(
                        lane.getKey(),
                        new Box(
                            LABEL_BAND,
                            y + lane.getValue().top(),
                            width - LABEL_BAND,
                            lane.getValue().height()
                        )
                    );
                }
                move(content, xShift(content, padding, grid), y, boxes, routes);
            } else if (content.boxes().isEmpty()) {
                height = GridSnap.ceil(2 * padding + options.activityHeight(), grid);
            } else {
                double topPadding = padding
                    + Math.floorMod(Math.round(top(content)) - padding, grid);
                height = GridSnap.ceil(topPadding + bottom(content) - top(content) + padding, grid);
                move(
                    content,
                    xShift(content, padding, grid),
                    y + topPadding - top(content),
                    boxes,
                    routes
                );
            }
            boxes.put(pool.id(), new Box(0, y, width, height));
            y = GridSnap.ceil(y + height + options.verticalSpacing(), grid);
        }

        Map<String, String> poolOf = poolOf(document, pools);
        for (MessageFlow flow : collaboration.messageFlows()) {
            routes.put(flow.id(), messageRoute(flow, boxes, poolOf, options));
        }
        return kept(
            new Placement(boxes, routes),
            pools.stream().map(Pool::id).toList(),
            before,
            options
        );
    }

    /**
     * How far right a process moves so its content sits right of the name bands, on the grid, with
     * padding.
     */
    private static double xShift(ScopePlacement.Laid content, int padding, int grid) {
        if (content.boxes().isEmpty()) {
            return 0;
        }
        double left = left(content);
        int bands = bands(content);
        double leftPadding = padding + Math.floorMod(Math.round(left) - bands - padding, grid);
        return bands + leftPadding - left;
    }

    /** The width of the name bands left of a process: its pool's, and its lanes' if it has any. */
    private static int bands(ScopePlacement.Laid content) {
        return content.lanes().isEmpty() ? LABEL_BAND : 2 * LABEL_BAND;
    }

    /**
     * The pool each shape is in, and each pool in itself: the pool of the process that holds it,
     * however deep in subprocesses.
     */
    private static Map<String, String> poolOf(BpmnDocument document, List<Pool> pools) {
        Map<String, String> byProcess = new LinkedHashMap<>();
        Map<String, String> poolOf = new LinkedHashMap<>();
        for (Pool pool : pools) {
            poolOf.put(pool.id(), pool.id());
            if (pool.processId() != null) {
                byProcess.put(pool.processId(), pool.id());
            }
        }
        for (Scope scope : document.scopes()) {
            Scope process = scope;
            while (process.parentId() != null) {
                process = document.scope(process.parentId()).orElseThrow();
            }
            String pool = Objects.requireNonNull(byProcess.get(process.id()));
            scope.flowNodeIds().forEach(id -> poolOf.put(id, pool));
        }
        return poolOf;
    }

    /**
     * A message flow: from the side of its source that faces the target's pool, stepping sideways
     * in the gap next to the source's pool, into the facing side of its target.
     */
    private static List<Point> messageRoute(
        MessageFlow flow,
        Map<String, Box> boxes,
        Map<String, String> poolOf,
        LayoutOptions options
    ) {
        String sourcePool = Objects.requireNonNull(poolOf.get(flow.source()));
        String targetPool = Objects.requireNonNull(poolOf.get(flow.target()));
        if (sourcePool.equals(targetPool)) {
            throw BpmnLayoutException
                .unsupported("Message flow " + flow.id() + " connects two shapes in the same pool");
        }
        Box source = Objects.requireNonNull(boxes.get(flow.source()));
        Box target = Objects.requireNonNull(boxes.get(flow.target()));
        Box pool = Objects.requireNonNull(boxes.get(sourcePool));
        boolean isDown = pool.y() < Objects.requireNonNull(boxes.get(targetPool)).y();
        double sourceX = endX(source, flow.source().equals(sourcePool), target);
        double targetX = endX(target, flow.target().equals(targetPool), source);
        Point start = new Point(sourceX, isDown ? source.y() + source.height() : source.y());
        Point end = new Point(targetX, isDown ? target.y() : target.y() + target.height());
        if (sourceX == targetX) {
            return List.of(start, end);
        }
        double gap = options.verticalSpacing() / 2.0;
        double step = isDown ? pool.y() + pool.height() + gap : pool.y() - gap;
        double grid = options.gridSize();
        step = Math.round(step / grid) * grid;
        return List.of(start, new Point(sourceX, step), new Point(targetX, step), end);
    }

    /**
     * Where a message flow meets a shape: its middle, or for a pool, the point nearest the other
     * end, right of the name band.
     */
    private static double endX(Box box, boolean isPool, Box other) {
        if (!isPool) {
            return box.centerX();
        }
        double left = box.x() + LABEL_BAND;
        double right = box.x() + box.width();
        return Math.min(Math.max(other.centerX(), left), right);
    }

    /**
     * The placement moved so that the given shapes keep their top-left corner, give or take the
     * grid.
     */
    private static Placement kept(
        Placement placement,
        List<String> corner,
        DiagramGeometry before,
        LayoutOptions options
    ) {
        double oldLeft = corner.stream()
            .mapToDouble(id -> before.box(id).orElseThrow().x())
            .min()
            .orElseThrow();
        double oldTop = corner.stream()
            .mapToDouble(id -> before.box(id).orElseThrow().y())
            .min()
            .orElseThrow();
        double newLeft = corner.stream()
            .mapToDouble(id -> Objects.requireNonNull(placement.boxes().get(id)).x())
            .min()
            .orElseThrow();
        double newTop = corner.stream()
            .mapToDouble(id -> Objects.requireNonNull(placement.boxes().get(id)).y())
            .min()
            .orElseThrow();
        int grid = options.gridSize();
        double dx = GridSnap.ceil(oldLeft - newLeft, grid);
        double dy = GridSnap.ceil(oldTop - newTop, grid);
        Map<String, Box> boxes = new LinkedHashMap<>();
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        move(
            new ScopePlacement.Laid(placement.boxes(), placement.routes(), Map.of()),
            dx,
            dy,
            boxes,
            routes
        );
        return new Placement(boxes, routes);
    }

    private static void move(
        ScopePlacement.Laid laid,
        double dx,
        double dy,
        Map<String, Box> boxes,
        Map<String, List<Point>> routes
    ) {
        laid.boxes()
            .forEach(
                (id, box) -> boxes
                    .put(id, new Box(box.x() + dx, box.y() + dy, box.width(), box.height()))
            );
        laid.routes()
            .forEach(
                (id, route) -> routes.put(
                    id,
                    route.stream().map(point -> new Point(point.x() + dx, point.y() + dy)).toList()
                )
            );
    }

    private static double left(ScopePlacement.Laid laid) {
        return extent(laid, Box::x, Point::x).min().orElseThrow();
    }

    private static double right(ScopePlacement.Laid laid) {
        return extent(laid, box -> box.x() + box.width(), Point::x).max().orElseThrow();
    }

    private static double top(ScopePlacement.Laid laid) {
        return extent(laid, Box::y, Point::y).min().orElseThrow();
    }

    private static double bottom(ScopePlacement.Laid laid) {
        return extent(laid, box -> box.y() + box.height(), Point::y).max().orElseThrow();
    }

    /** The given edge of every shape and every point of every connection. */
    private static DoubleStream extent(
        ScopePlacement.Laid laid,
        ToDoubleFunction<Box> ofBox,
        ToDoubleFunction<Point> ofPoint
    ) {
        return DoubleStream.concat(
            laid.boxes().values().stream().mapToDouble(ofBox),
            laid.routes().values().stream().flatMap(List::stream).mapToDouble(ofPoint)
        );
    }
}
