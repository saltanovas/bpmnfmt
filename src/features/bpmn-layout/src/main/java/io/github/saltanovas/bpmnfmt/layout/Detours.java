package io.github.saltanovas.bpmnfmt.layout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;

/**
 * Draws connections that can't go straight to the right, the way people draw them in Camunda Modeler: loops that go
 * back, and connections that would cross a shape on the way. Such a connection leaves the bottom of the source, runs
 * below the shapes it passes and enters the bottom of the target.
 *
 * <p>
 * The line runs one vertical spacing below the lowest shape it passes. Connections that go forward are drawn before
 * loops, so they get the bottom first: going over the top would put a branch above its siblings and change the order of
 * branches the next layout starts from. Then shorter detours are drawn first, so a detour around another runs below it,
 * half a vertical spacing further down. Where the bottom of the source or the target is already taken by another
 * connection, or the way down would cross a shape, the detour goes over the top instead. Where the middle of the
 * target's bottom or top is in the way, such as by a boundary event sitting there, the detour enters a quarter of the
 * way along instead. A connection from a shape to itself leaves three quarters along its bottom and comes back a
 * quarter along, half a vertical spacing below it. Where all that fails, a connection is left out and keeps ELK's
 * route.
 */
final class Detours {
    /** A connection from source to target that can't go straight to the right. */
    record Detour(String id, String source, String target) {}

    private record Placed(double left, double right, double level, boolean isBelow) {}

    private record Free(List<Point> route, boolean isBelow) {}

    private Detours() {}

    /**
     * The routes of the detours that can be drawn this way.
     *
     * @param boxes every shape
     * @param taken the routes already drawn; detours don't start or end where they start or end
     * @param spacing the vertical spacing
     */
    static Map<String, List<Point>> route(
        List<Detour> detours,
        Map<String, Box> boxes,
        Collection<List<Point>> taken,
        int spacing,
        int grid
    ) {
        Set<Point> ends = new HashSet<>();
        taken.forEach(route -> {
            ends.add(route.get(0));
            ends.add(route.get(route.size() - 1));
        });
        List<Placed> placed = new ArrayList<>();
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        List<Detour> shortestFirst = new ArrayList<>(detours);
        shortestFirst.sort(
            Comparator.<Detour, Boolean>comparing(detour -> isBack(detour, boxes))
                .thenComparingDouble(detour -> span(detour, boxes))
        );
        for (Detour detour : shortestFirst) {
            Box source = Objects.requireNonNull(boxes.get(detour.source()));
            Box target = Objects.requireNonNull(boxes.get(detour.target()));
            firstFree(detour, boxes, ends, placed, spacing, grid).ifPresent(free -> {
                List<Point> route = free.route();
                routes.put(detour.id(), route);
                ends.add(route.get(0));
                ends.add(route.get(route.size() - 1));
                placed.add(
                    new Placed(
                        Math.min(source.x(), target.x()),
                        Math.max(source.x() + source.width(), target.x() + target.width()),
                        route.get(1).y(),
                        free.isBelow()
                    )
                );
            });
        }
        Map<String, List<Point>> inOrder = new LinkedHashMap<>();
        detours.stream()
            .filter(detour -> routes.containsKey(detour.id()))
            .forEach(detour -> inOrder.put(detour.id(), routes.get(detour.id())));
        return inOrder;
    }

    /** The first way around that nothing blocks: below before above, the middle of the target before its quarter. */
    private static Optional<Free> firstFree(
        Detour detour,
        Map<String, Box> boxes,
        Set<Point> ends,
        List<Placed> placed,
        int spacing,
        int grid
    ) {
        Box source = Objects.requireNonNull(boxes.get(detour.source()));
        Box target = Objects.requireNonNull(boxes.get(detour.target()));
        boolean isSelfLoop = detour.source().equals(detour.target());
        double exit = isSelfLoop ? along(source, 0.75, grid) : source.centerX();
        List<Double> entries = isSelfLoop
            ? List.of(along(target, 0.25, grid))
            : List.of(target.centerX(), along(target, 0.25, grid));
        int clearance = isSelfLoop ? spacing / 2 : spacing;
        for (boolean isBelow : List.of(true, false)) {
            for (double entry : entries) {
                List<Point> route = route(source, exit, target, entry, isBelow, boxes, placed, clearance, grid);
                if (isFree(route, ends, boxes, source, target)) {
                    return Optional.of(new Free(route, isBelow));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean isBack(Detour detour, Map<String, Box> boxes) {
        Box source = Objects.requireNonNull(boxes.get(detour.source()));
        Box target = Objects.requireNonNull(boxes.get(detour.target()));
        return target.centerX() <= source.centerX();
    }

    private static double span(Detour detour, Map<String, Box> boxes) {
        Box source = Objects.requireNonNull(boxes.get(detour.source()));
        Box target = Objects.requireNonNull(boxes.get(detour.target()));
        return Math.abs(source.centerX() - target.centerX());
    }

    /** The point that far along the box's width, from its left, rounded to the grid. */
    private static double along(Box box, double share, int grid) {
        return Math.round((box.x() + box.width() * share) / grid) * (double) grid;
    }

    private static List<Point> route(
        Box source,
        double exit,
        Box target,
        double entry,
        boolean isBelow,
        Map<String, Box> boxes,
        List<Placed> placed,
        int clearance,
        int grid
    ) {
        double left = Math.min(source.x(), target.x());
        double right = Math.max(source.x() + source.width(), target.x() + target.width());
        double level = isBelow ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        Collection<Box> passed = source.equals(target) ? List.of(source) : boxes.values();
        for (Box box : passed) {
            if (box.x() < right && box.x() + box.width() > left) {
                level = isBelow
                    ? Math.max(level, box.y() + box.height() + clearance)
                    : Math.min(level, box.y() - clearance);
            }
        }
        for (Placed other : placed) {
            if (
                other.isBelow() == isBelow
                && other.left() < right
                && other.right() > left
            ) {
                level = isBelow
                    ? Math.max(level, other.level() + clearance / 2.0)
                    : Math.min(level, other.level() - clearance / 2.0);
            }
        }
        level = isBelow ? Math.ceil(level / grid) * grid : Math.floor(level / grid) * grid;
        double sourceSide = isBelow ? source.y() + source.height() : source.y();
        double targetSide = isBelow ? target.y() + target.height() : target.y();
        return List.of(
            new Point(exit, sourceSide),
            new Point(exit, level),
            new Point(entry, level),
            new Point(entry, targetSide)
        );
    }

    /** Whether the route starts and ends where no other connection does and crosses no shape. */
    private static boolean isFree(List<Point> route, Set<Point> ends, Map<String, Box> boxes, Box source, Box target) {
        if (ends.contains(route.get(0)) || ends.contains(route.get(route.size() - 1))) {
            return false;
        }
        for (Box box : boxes.values()) {
            if (box.equals(source) || box.equals(target)) {
                continue;
            }
            for (int i = 1; i < route.size(); i++) {
                if (Routes.isCrossing(route.get(i - 1), route.get(i), box)) {
                    return false;
                }
            }
        }
        return true;
    }
}
