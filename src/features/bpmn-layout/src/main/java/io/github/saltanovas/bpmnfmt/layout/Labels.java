package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.List;

/**
 * Where labels go. A label keeps its size, which the editor worked out from its text; only its
 * position changes.
 *
 * <ul>
 * <li>An event's or gateway's label goes centred below it, as Camunda Modeler puts it. Where a
 * connection leaves or enters through the bottom, it goes above instead; where the top is taken
 * too, above and to the left of the connection.
 * <li>A boundary event's label goes below it, right of the connection that leaves its bottom.
 * <li>A connection's label goes next to the middle segment of the connection, as Camunda Modeler
 * puts it: above a horizontal segment, to the right of a vertical one. Where the connection dips
 * below its ends, as a loop under the shapes does, the label goes below the segment, away from the
 * shapes.
 * </ul>
 */
final class Labels {
    /** The gap between a label and the shape or line it belongs to. */
    static final double GAP = 7;

    private Labels() {}

    /**
     * The top-left corner of an event's or gateway's label.
     *
     * @param isBottomTaken
     *            whether a connection leaves or enters through the middle of the shape's bottom
     * @param isTopTaken
     *            the same for the top
     */
    static Point outside(
        Box shape,
        double width,
        double height,
        boolean isBottomTaken,
        boolean isTopTaken
    ) {
        double centred = shape.centerX() - width / 2;
        if (!isBottomTaken) {
            return rounded(centred, shape.y() + shape.height() + GAP);
        }
        double above = shape.y() - GAP - height;
        if (!isTopTaken) {
            return rounded(centred, above);
        }
        return rounded(shape.centerX() - GAP - width, above);
    }

    /**
     * The top-left corner of a boundary event's label: below the event and right of the connection
     * that leaves its bottom, since above it is the activity the event is attached to.
     */
    static Point boundary(Box event) {
        return rounded(event.centerX() + GAP, event.y() + event.height() + GAP);
    }

    /** The top-left corner of a connection's label. */
    static Point flow(List<Point> route, double width, double height) {
        double middle = route.size() / 2.0 - 1;
        Point from = route.get((int) Math.floor(middle));
        Point to = route.get((int) Math.ceil(middle + 0.01));
        double x = (from.x() + to.x()) / 2;
        double y = (from.y() + to.y()) / 2;
        if (from.y() == to.y()) {
            boolean isBelowTheEnds = route.get(0).y() < y && route.get(route.size() - 1).y() < y;
            return rounded(x - width / 2, isBelowTheEnds ? y + GAP : y - GAP - height);
        }
        return rounded(x + GAP, y - height / 2);
    }

    private static Point rounded(double x, double y) {
        return new Point(Math.round(x), Math.round(y));
    }
}
