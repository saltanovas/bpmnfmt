package bpmnfmt.experiments;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.Activity;
import org.operaton.bpm.model.bpmn.instance.BaseElement;
import org.operaton.bpm.model.bpmn.instance.BoundaryEvent;
import org.operaton.bpm.model.bpmn.instance.Event;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.Gateway;
import org.operaton.bpm.model.bpmn.instance.Process;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;
import org.operaton.bpm.model.bpmn.instance.SubProcess;
import org.eclipse.elk.alg.layered.options.LayeredOptions;
import org.eclipse.elk.core.RecursiveGraphLayoutEngine;
import org.eclipse.elk.core.math.ElkPadding;
import org.eclipse.elk.core.options.CoreOptions;
import org.eclipse.elk.core.options.Direction;
import org.eclipse.elk.core.options.EdgeRouting;
import org.eclipse.elk.core.options.HierarchyHandling;
import org.eclipse.elk.core.options.PortConstraints;
import org.eclipse.elk.core.options.PortSide;
import org.eclipse.elk.core.util.BasicProgressMonitor;
import org.eclipse.elk.graph.ElkConnectableShape;
import org.eclipse.elk.graph.ElkEdge;
import org.eclipse.elk.graph.ElkEdgeSection;
import org.eclipse.elk.graph.ElkNode;
import org.eclipse.elk.graph.ElkPort;
import org.eclipse.elk.graph.ElkShape;
import org.eclipse.elk.graph.util.ElkGraphUtil;

/**
 * Prototype BPMN to ELK adaptation for one process: flow nodes become ELK nodes, expanded
 * subprocesses become hierarchical nodes and boundary events become ports on the south side of
 * their host. Nodes are added in graph declaration order (not document order), so the layout
 * does not depend on how the XML happens to be ordered.
 */
final class ElkLayout {

  record Bounds(double x, double y, double width, double height) {}

  record Point(double x, double y) {}

  record Result(Map<String, Bounds> shapes, Map<String, List<Point>> edges) {}

  /** Time spent inside ELK alone during the most recent layout, for the timing experiment. */
  static volatile long lastElkMillis;

  private final Map<String, ElkConnectableShape> shapeById = new HashMap<>();
  private final Map<String, ElkEdge> edgeById = new LinkedHashMap<>();
  private final Map<String, ElkNode> nodeById = new LinkedHashMap<>();
  private final Map<String, ElkPort> boundaryPorts = new LinkedHashMap<>();

  static Result layout(String xml) {
    BpmnModelInstance model = Bpmn.readModelFromStream(
        new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    Process process = model.getDefinitions().getRootElements().stream()
        .filter(Process.class::isInstance).map(Process.class::cast).findFirst().orElseThrow();
    return new ElkLayout().run(model, process);
  }

  private Result run(BpmnModelInstance model, Process process) {
    Map<String, List<FlowNode>> orderByScope = new HashMap<>();
    for (ScopeGraph scope : ScopeGraph.allScopes(model)) {
      orderByScope.put(scope.scope().getId(), new DeclarationOrdering(scope).order());
    }
    ElkNode root = ElkGraphUtil.createGraph();
    root.setProperty(CoreOptions.ALGORITHM, LayeredOptions.ALGORITHM_ID);
    root.setProperty(CoreOptions.DIRECTION, Direction.RIGHT);
    root.setProperty(CoreOptions.EDGE_ROUTING, EdgeRouting.ORTHOGONAL);
    root.setProperty(CoreOptions.HIERARCHY_HANDLING, HierarchyHandling.INCLUDE_CHILDREN);
    root.setProperty(LayeredOptions.CONSIDER_MODEL_ORDER_STRATEGY,
        org.eclipse.elk.alg.layered.options.OrderingStrategy.NODES_AND_EDGES);
    root.setProperty(LayeredOptions.SPACING_NODE_NODE_BETWEEN_LAYERS, 50.0);
    root.setProperty(CoreOptions.SPACING_NODE_NODE, 40.0);
    root.setProperty(LayeredOptions.SPACING_EDGE_NODE_BETWEEN_LAYERS, 20.0);
    root.setProperty(CoreOptions.PADDING, new ElkPadding(20));

    addScope(root, process, orderByScope);
    addEdges(model);

    long started = System.nanoTime();
    new RecursiveGraphLayoutEngine().layout(root, new BasicProgressMonitor());
    lastElkMillis = (System.nanoTime() - started) / 1_000_000;
    return collect();
  }

  private void addScope(ElkNode parent, BaseElement scope, Map<String, List<FlowNode>> order) {
    List<BoundaryEvent> boundaries = new ArrayList<>();
    for (FlowNode node : order.get(scope.getId())) {
      if (node instanceof BoundaryEvent boundary) {
        boundaries.add(boundary);
        continue;
      }
      ElkNode elkNode = ElkGraphUtil.createNode(parent);
      elkNode.setIdentifier(node.getId());
      if (node instanceof SubProcess subProcess) {
        elkNode.setProperty(CoreOptions.PADDING, new ElkPadding(40, 30, 30, 30));
        addScope(elkNode, subProcess, order);
      } else {
        double[] size = sizeOf(node);
        elkNode.setDimensions(size[0], size[1]);
      }
      shapeById.put(node.getId(), elkNode);
      nodeById.put(node.getId(), elkNode);
    }
    for (BoundaryEvent boundary : boundaries) {
      ElkNode host = nodeById.get(boundary.getAttachedTo().getId());
      host.setProperty(CoreOptions.PORT_CONSTRAINTS, PortConstraints.FIXED_SIDE);
      ElkPort port = ElkGraphUtil.createPort(host);
      port.setIdentifier(boundary.getId());
      port.setDimensions(1, 1);
      port.setProperty(CoreOptions.PORT_SIDE, PortSide.SOUTH);
      shapeById.put(boundary.getId(), port);
      boundaryPorts.put(boundary.getId(), port);
    }
  }

  private void addEdges(BpmnModelInstance model) {
    List<SequenceFlow> flows = new ArrayList<>();
    for (ScopeGraph scope : ScopeGraph.allScopes(model)) {
      scope.graph().edgeSet().stream().filter(edge -> !edge.attachment())
          .map(edge -> (SequenceFlow) model.getModelElementById(edge.id()))
          .forEach(flows::add);
    }
    for (SequenceFlow flow : flows) {
      ElkConnectableShape source = shapeById.get(flow.getSource().getId());
      ElkConnectableShape target = shapeById.get(flow.getTarget().getId());
      if (source == null || target == null) {
        continue;
      }
      ElkEdge edge = ElkGraphUtil.createSimpleEdge(source, target);
      edge.setIdentifier(flow.getId());
      ElkGraphUtil.updateContainment(edge);
      edgeById.put(flow.getId(), edge);
    }
  }

  /** Placeholder dimensions; in the product these come from configuration. */
  private static double[] sizeOf(FlowNode node) {
    if (node instanceof Gateway) {
      return new double[] {50, 50};
    }
    if (node instanceof Event) {
      return new double[] {36, 36};
    }
    if (node instanceof Activity) {
      return new double[] {100, 80};
    }
    return new double[] {100, 80};
  }

  private Result collect() {
    Map<String, Bounds> shapes = new LinkedHashMap<>();
    nodeById.forEach((id, node) -> {
      Point origin = absolute(node);
      shapes.put(id, new Bounds(origin.x(), origin.y(), node.getWidth(), node.getHeight()));
    });
    boundaryPorts.forEach((id, port) -> {
      Point host = absolute(port.getParent());
      double centerX = host.x() + port.getX() + port.getWidth() / 2;
      double centerY = host.y() + port.getParent().getHeight();
      shapes.put(id, new Bounds(centerX - 18, centerY - 18, 36, 36));
    });
    Map<String, List<Point>> edges = new LinkedHashMap<>();
    edgeById.forEach((id, edge) -> {
      Point offset = absolute(edge.getContainingNode());
      ElkEdgeSection section = edge.getSections().get(0);
      List<Point> points = new ArrayList<>();
      points.add(new Point(offset.x() + section.getStartX(), offset.y() + section.getStartY()));
      section.getBendPoints().forEach(bend ->
          points.add(new Point(offset.x() + bend.getX(), offset.y() + bend.getY())));
      points.add(new Point(offset.x() + section.getEndX(), offset.y() + section.getEndY()));
      edges.put(id, points);
    });
    return new Result(shapes, edges);
  }

  /** ELK coordinates are relative to the parent node; BPMN DI coordinates are absolute. */
  private static Point absolute(ElkShape shape) {
    double x = 0;
    double y = 0;
    for (ElkShape current = shape; current instanceof ElkNode node && node.getParent() != null;
        current = node.getParent()) {
      x += node.getX();
      y += node.getY();
    }
    return new Point(x, y);
  }
}
