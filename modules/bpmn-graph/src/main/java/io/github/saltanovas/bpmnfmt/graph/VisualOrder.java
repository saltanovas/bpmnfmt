package io.github.saltanovas.bpmnfmt.graph;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Orders nodes and branches the way they are drawn: top to bottom, then left to right.
 *
 * <p>
 * Used only to break ties the control flow leaves open, such as which branch of a gateway comes
 * first or where an unconnected task goes. Elements that are not drawn come after drawn ones, by
 * id. Neither order depends on where elements are declared, so formatting a formatted document
 * changes nothing.
 */
public final class VisualOrder {
    private final DiagramGeometry geometry;

    private VisualOrder(DiagramGeometry geometry) {
        this.geometry = geometry;
    }

    public static VisualOrder of(DiagramGeometry geometry) {
        return new VisualOrder(geometry);
    }

    /** Nodes by the centre of their shape: top to bottom, then left to right, then by id. */
    public Comparator<String> nodes() {
        return Comparator.<String, Boolean>comparing(id -> geometry.box(id).isEmpty())
            .thenComparingDouble(id -> geometry.box(id).map(Box::centerY).orElse(0.0))
            .thenComparingDouble(id -> geometry.box(id).map(Box::centerX).orElse(0.0))
            .thenComparing(Comparator.naturalOrder());
    }

    /**
     * Outgoing branches top to bottom, by the row the branch is drawn in.
     *
     * <p>
     * The row is the height of the edge's last horizontal segment. For the way Camunda Modeler
     * draws connections (down or up, then across) that is the row of the target; for a branch
     * routed around other shapes it is the row the line actually runs in. Without a horizontal
     * segment the row is the target's centre. Ties: the target's horizontal position, then the
     * order the sequence flows are declared in, then the target's id.
     */
    public Comparator<ControlFlowEdge> branches() {
        return Comparator.<ControlFlowEdge, Boolean>comparing(edge -> row(edge).isEmpty())
            .thenComparingDouble(edge -> row(edge).orElse(0))
            .thenComparingDouble(
                edge -> geometry.box(edge.target())
                    .map(Box::centerX)
                    .orElse(Double.POSITIVE_INFINITY)
            )
            .thenComparingInt(ControlFlowEdge::declarationIndex)
            .thenComparing(ControlFlowEdge::target);
    }

    private OptionalDouble row(ControlFlowEdge edge) {
        List<Point> points = geometry.waypoints(edge.id());
        for (int i = points.size() - 1; i > 0; i--) {
            Point from = points.get(i - 1);
            Point to = points.get(i);
            if (Math.abs(from.y() - to.y()) < 1 && Math.abs(to.x() - from.x()) >= 1) {
                return OptionalDouble.of(from.y());
            }
        }
        Optional<Box> target = geometry.box(edge.target());
        return target.isPresent()
            ? OptionalDouble.of(target.get().centerY())
            : OptionalDouble.empty();
    }
}
