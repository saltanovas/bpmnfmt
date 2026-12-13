package io.github.saltanovas.bpmnfmt.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.BaseElement;
import org.operaton.bpm.model.bpmn.instance.bpmndi.BpmnDiagram;
import org.operaton.bpm.model.bpmn.instance.bpmndi.BpmnEdge;
import org.operaton.bpm.model.bpmn.instance.bpmndi.BpmnPlane;
import org.operaton.bpm.model.bpmn.instance.bpmndi.BpmnShape;
import org.operaton.bpm.model.bpmn.instance.dc.Bounds;
import org.operaton.bpm.model.bpmn.instance.di.DiagramElement;
import org.operaton.bpm.model.bpmn.instance.di.Waypoint;

/**
 * Where the elements of a document are drawn: the bounds of each shape and the waypoints of each
 * edge, keyed by the id of the BPMN element they draw.
 *
 * <p>
 * Read-only input for ordering decisions such as "which branch is on top". If an element is drawn
 * in several diagrams, the first diagram wins.
 */
public final class DiagramGeometry {
    private final Map<String, Box> boxes;
    private final Map<String, List<Point>> waypoints;

    private DiagramGeometry(Map<String, Box> boxes, Map<String, List<Point>> waypoints) {
        this.boxes = boxes;
        this.waypoints = waypoints;
    }

    /** A shape's rectangle. */
    public record Box(double x, double y, double width, double height) {
        public double centerX() {
            return x + width / 2;
        }

        public double centerY() {
            return y + height / 2;
        }
    }

    /** A point on an edge. */
    public record Point(double x, double y) {}

    static DiagramGeometry of(BpmnModelInstance model) {
        Map<String, Box> boxes = new HashMap<>();
        Map<String, List<Point>> waypoints = new HashMap<>();
        for (BpmnDiagram diagram : model.getDefinitions().getBpmDiagrams()) {
            BpmnPlane plane = diagram.getBpmnPlane();
            if (plane == null) {
                continue;
            }
            for (DiagramElement element : plane.getDiagramElements()) {
                if (element instanceof BpmnShape shape) {
                    String id = id(shape.getBpmnElement());
                    Bounds bounds = shape.getBounds();
                    if (id != null && bounds != null) {
                        boxes.putIfAbsent(
                            id,
                            new Box(
                                bounds.getX(),
                                bounds.getY(),
                                bounds.getWidth(),
                                bounds.getHeight()
                            )
                        );
                    }
                } else if (element instanceof BpmnEdge edge) {
                    String id = id(edge.getBpmnElement());
                    if (id != null) {
                        List<Point> points = new ArrayList<>();
                        for (Waypoint waypoint : edge.getWaypoints()) {
                            points.add(new Point(waypoint.getX(), waypoint.getY()));
                        }
                        waypoints.putIfAbsent(id, List.copyOf(points));
                    }
                }
            }
        }
        return new DiagramGeometry(Map.copyOf(boxes), Map.copyOf(waypoints));
    }

    /** The shape drawn for the element with this id, if there is one. */
    public Optional<Box> box(String id) {
        return Optional.ofNullable(boxes.get(id));
    }

    /** The waypoints of the edge drawn for the element with this id; empty if there is none. */
    public List<Point> waypoints(String id) {
        return waypoints.getOrDefault(id, List.of());
    }

    private static @Nullable String id(@Nullable BaseElement element) {
        return element == null ? null : element.getId();
    }
}
