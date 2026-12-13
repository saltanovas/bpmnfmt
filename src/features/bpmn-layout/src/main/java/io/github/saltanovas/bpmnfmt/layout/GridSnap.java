package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.Collection;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;

/**
 * Moves shapes so that their centres sit on a grid, as Camunda Modeler snaps them.
 *
 * <p>
 * Each axis is handled on its own. The centres are taken from left to right (or top to bottom), and
 * each one moves right (or down) to the next grid line, together with everything after it. So
 * nothing ever moves closer to anything else: shapes that didn't overlap still don't, gaps only
 * grow, by less than one grid step each, and shapes that shared a row or column still do. Points of
 * connections move with the nearest centre before them, so straight segments stay straight.
 */
final class GridSnap {
    /** Tolerance for centres that are on a grid line up to rounding errors. */
    private static final double EPSILON = 1e-6;

    private final NavigableMap<Double, Double> xShifts;
    private final NavigableMap<Double, Double> yShifts;

    private GridSnap(NavigableMap<Double, Double> xShifts, NavigableMap<Double, Double> yShifts) {
        this.xShifts = xShifts;
        this.yShifts = yShifts;
    }

    /** Works out the moves that put the centres of these shapes on the grid. */
    static GridSnap of(Collection<Box> boxes, int grid) {
        return new GridSnap(shifts(boxes, Box::centerX, grid), shifts(boxes, Box::centerY, grid));
    }

    /** The shape moved so its centre is on the grid; its size stays. */
    Box box(Box box) {
        double dx = shift(xShifts, box.centerX());
        double dy = shift(yShifts, box.centerY());
        return new Box(box.x() + dx, box.y() + dy, box.width(), box.height());
    }

    /** The point moved along with the nearest centre before it, on each axis. */
    Point point(Point point) {
        return new Point(
            point.x() + shift(xShifts, point.x()),
            point.y() + shift(yShifts, point.y())
        );
    }

    private static NavigableMap<Double, Double> shifts(
        Collection<Box> boxes,
        ToDoubleFunction<Box> centre,
        int grid
    ) {
        NavigableMap<Double, Double> shifts = new TreeMap<>();
        boxes.forEach(box -> shifts.put(centre.applyAsDouble(box), 0.0));
        double shift = 0;
        for (Map.Entry<Double, Double> entry : shifts.entrySet()) {
            double moved = entry.getKey() + shift;
            double snapped = ceil(moved, grid);
            shift = snapped - entry.getKey();
            entry.setValue(shift);
        }
        return shifts;
    }

    /** The value rounded up to a multiple of the grid; values already on it stay. */
    static double ceil(double value, int grid) {
        return Math.ceil(value / grid - EPSILON) * grid;
    }

    /** Coordinates before the first centre move with the first centre. */
    private static double shift(NavigableMap<Double, Double> shifts, double coordinate) {
        Map.Entry<Double, Double> before = shifts.floorEntry(coordinate + EPSILON);
        return (before == null ? shifts.firstEntry() : before).getValue();
    }
}
