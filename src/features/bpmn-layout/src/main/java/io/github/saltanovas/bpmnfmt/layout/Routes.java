package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Draws a connection to a shape on its right the way Camunda Modeler would.
 *
 * <ul>
 * <li>Shapes in the same row: a straight line between them.
 * <li>From a gateway or a boundary event to a shape above or below it: out of its top or bottom,
 * then across to the target.
 * <li>Otherwise, to a shape above or below: across from the source, then into the target's bottom
 * or top.
 * </ul>
 *
 * Connections that go back, and connections whose drawing would cross another shape, keep ELK's
 * route instead.
 */
final class Routes {
    private Routes() {}

    /**
     * The route Camunda Modeler would draw, if the target is to the right of the source and the
     * route crosses no other shape.
     *
     * @param others
     *            every shape except the source and the target
     */
    static Optional<List<Point>> modelerStyle(
        Box source,
        boolean shouldLeaveVertically,
        Box target,
        Collection<Box> others
    ) {
        if (target.x() < source.x() + source.width()) {
            return Optional.empty();
        }
        List<Point> route = route(source, shouldLeaveVertically, target);
        for (int i = 1; i < route.size(); i++) {
            for (Box other : others) {
                if (isCrossing(route.get(i - 1), route.get(i), other)) {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(route);
    }

    private static List<Point> route(Box source, boolean shouldLeaveVertically, Box target) {
        double sourceRight = source.x() + source.width();
        double rise = target.centerY() - source.centerY();
        if (rise == 0) {
            return List.of(
                new Point(sourceRight, source.centerY()),
                new Point(target.x(), target.centerY())
            );
        }
        if (shouldLeaveVertically) {
            double corner = rise < 0 ? source.y() : source.y() + source.height();
            return List.of(
                new Point(source.centerX(), corner),
                new Point(source.centerX(), target.centerY()),
                new Point(target.x(), target.centerY())
            );
        }
        double side = rise < 0 ? target.y() + target.height() : target.y();
        return List.of(
            new Point(sourceRight, source.centerY()),
            new Point(target.centerX(), source.centerY()),
            new Point(target.centerX(), side)
        );
    }

    /** Whether an axis-parallel segment passes through the inside of a box. */
    static boolean isCrossing(Point from, Point to, Box box) {
        double left = Math.min(from.x(), to.x());
        double right = Math.max(from.x(), to.x());
        double top = Math.min(from.y(), to.y());
        double bottom = Math.max(from.y(), to.y());
        return left < box.x() + box.width()
               && right > box.x()
               && top < box.y() + box.height()
               && bottom > box.y();
    }
}
