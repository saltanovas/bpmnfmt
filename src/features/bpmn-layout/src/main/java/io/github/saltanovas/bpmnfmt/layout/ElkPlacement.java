package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.eclipse.elk.alg.layered.options.CycleBreakingStrategy;
import org.eclipse.elk.alg.layered.options.LayeredOptions;
import org.eclipse.elk.alg.layered.options.LayeringStrategy;
import org.eclipse.elk.alg.layered.options.OrderingStrategy;
import org.eclipse.elk.core.RecursiveGraphLayoutEngine;
import org.eclipse.elk.core.math.ElkPadding;
import org.eclipse.elk.core.options.CoreOptions;
import org.eclipse.elk.core.options.Direction;
import org.eclipse.elk.core.options.EdgeRouting;
import org.eclipse.elk.core.options.PortConstraints;
import org.eclipse.elk.core.options.PortSide;
import org.eclipse.elk.core.util.BasicProgressMonitor;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkEdgeSection;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.ElkPort;
import org.eclipse.elk.graph.util.ElkGraphUtil;

/**
 * Runs ELK's layered algorithm: left to right, orthogonal connections.
 *
 * <p>
 * Every node has one port in the middle of its left side for incoming connections and one in the
 * middle of its right side for outgoing ones, so shapes of different heights line up on their
 * centres and a straight run of shapes gets straight connections. Nodes and edges are given to ELK
 * in reading order and ELK is told to respect it, so that branches stay in the order they were
 * drawn and connections that go back are the ones that go back in reading order.
 *
 * <p>
 * A node can also have ports along its bottom, evenly spread, for the connections of boundary
 * events attached there: the events sit on those ports, so their connections leave the bottom.
 */
final class ElkPlacement {
    /**
     * A shape to place.
     *
     * @param bottomPorts
     *            how many ports to spread along the bottom
     */
    record Node(String id, int width, int height, int bottomPorts) {}

    /**
     * A connection between two shapes.
     *
     * @param sourcePort
     *            0 to leave the source on the right; 1 or more to leave through that port along its
     *            bottom, counted from the left
     */
    record Edge(String id, String source, String target, int sourcePort) {}

    /**
     * Where ELK put everything, in its own coordinates.
     *
     * @param boxes
     *            the shape of each node
     * @param routes
     *            the points of each edge, from source to target
     */
    record Placement(Map<String, Box> boxes, Map<String, List<Point>> routes) {}

    private ElkPlacement() {}

    /**
     * Lays out the nodes and edges, both given in reading order.
     *
     * @param options
     *            supplies the spacing
     */
    static Placement place(List<Node> nodes, List<Edge> edges, LayoutOptions options) {
        ElkNode root = ElkGraphUtil.createGraph();
        root.setProperty(CoreOptions.ALGORITHM, LayeredOptions.ALGORITHM_ID);
        root.setProperty(CoreOptions.DIRECTION, Direction.RIGHT);
        root.setProperty(CoreOptions.EDGE_ROUTING, EdgeRouting.ORTHOGONAL);
        root.setProperty(CoreOptions.PADDING, new ElkPadding(0));
        root.setProperty(CoreOptions.SPACING_NODE_NODE, (double) options.verticalSpacing());
        root.setProperty(
            LayeredOptions.SPACING_NODE_NODE_BETWEEN_LAYERS,
            (double) options.horizontalSpacing()
        );
        root.setProperty(
            LayeredOptions.CONSIDER_MODEL_ORDER_STRATEGY,
            OrderingStrategy.NODES_AND_EDGES
        );
        root.setProperty(LayeredOptions.CYCLE_BREAKING_STRATEGY, CycleBreakingStrategy.MODEL_ORDER);
        // Each node as far left as it can go: a short branch starts right after its gateway.
        root.setProperty(LayeredOptions.LAYERING_STRATEGY, LayeringStrategy.LONGEST_PATH_SOURCE);

        Map<String, ElkNode> elkNodes = new LinkedHashMap<>();
        Map<String, ElkPort> inputs = new LinkedHashMap<>();
        Map<String, List<ElkPort>> outputs = new LinkedHashMap<>();
        for (Node node : nodes) {
            ElkNode elkNode = ElkGraphUtil.createNode(root);
            elkNode.setIdentifier(node.id());
            elkNode.setDimensions(node.width(), node.height());
            elkNode.setProperty(CoreOptions.PORT_CONSTRAINTS, PortConstraints.FIXED_POS);
            inputs.put(node.id(), port(elkNode, PortSide.WEST, 0, node.height() / 2.0));
            List<ElkPort> ports = new ArrayList<>();
            ports.add(port(elkNode, PortSide.EAST, node.width(), node.height() / 2.0));
            for (int i = 1; i <= node.bottomPorts(); i++) {
                double x = bottomPortX(node.width(), node.bottomPorts(), i);
                ports.add(port(elkNode, PortSide.SOUTH, x, node.height()));
            }
            outputs.put(node.id(), ports);
            elkNodes.put(node.id(), elkNode);
        }
        Map<String, ElkEdge> elkEdges = new LinkedHashMap<>();
        for (Edge edge : edges) {
            ElkEdge elkEdge = ElkGraphUtil.createSimpleEdge(
                Objects.requireNonNull(outputs.get(edge.source())).get(edge.sourcePort()),
                inputs.get(edge.target())
            );
            elkEdge.setIdentifier(edge.id());
            elkEdges.put(edge.id(), elkEdge);
        }

        new RecursiveGraphLayoutEngine().layout(root, new BasicProgressMonitor());

        Map<String, Box> boxes = new LinkedHashMap<>();
        elkNodes.forEach(
            (id, node) -> boxes
                .put(id, new Box(node.getX(), node.getY(), node.getWidth(), node.getHeight()))
        );
        Map<String, List<Point>> routes = new LinkedHashMap<>();
        elkEdges.forEach((id, edge) -> routes.put(id, route(edge)));
        return new Placement(boxes, routes);
    }

    /** Where the given port along the bottom of a node sits, from the node's left. */
    static double bottomPortX(double width, int ports, int port) {
        return width * port / (ports + 1);
    }

    private static ElkPort port(ElkNode node, PortSide side, double x, double y) {
        ElkPort port = ElkGraphUtil.createPort(node);
        port.setDimensions(0, 0);
        port.setLocation(x, y);
        port.setProperty(CoreOptions.PORT_SIDE, side);
        return port;
    }

    /** All nodes are children of the root, so section coordinates are the root's. */
    private static List<Point> route(ElkEdge edge) {
        if (edge.getSections().size() != 1) {
            throw new IllegalStateException(
                "ELK routed " + edge.getIdentifier() + " in " + edge.getSections().size()
                    + " sections"
            );
        }
        ElkEdgeSection section = edge.getSections().get(0);
        List<Point> points = new ArrayList<>();
        points.add(new Point(section.getStartX(), section.getStartY()));
        section.getBendPoints().forEach(bend -> points.add(new Point(bend.getX(), bend.getY())));
        points.add(new Point(section.getEndX(), section.getEndY()));
        return points;
    }
}
