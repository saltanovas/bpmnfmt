package bpmnfmt.experiments;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.BaseElement;
import org.operaton.bpm.model.bpmn.instance.BoundaryEvent;
import org.operaton.bpm.model.bpmn.instance.FlowElement;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.Process;
import org.operaton.bpm.model.bpmn.instance.RootElement;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;
import org.operaton.bpm.model.bpmn.instance.SubProcess;
import org.operaton.bpm.model.bpmn.instance.bpmndi.BpmnDiagram;
import org.operaton.bpm.model.bpmn.instance.bpmndi.BpmnShape;
import org.operaton.bpm.model.bpmn.instance.di.DiagramElement;
import org.jgrapht.Graph;
import org.jgrapht.graph.DirectedPseudograph;

/**
 * Control-flow graph of one process or subprocess scope. Only the scope's direct flow nodes are
 * vertices; nested subprocesses are separate scopes.
 *
 * <p>Boundary events have no incoming sequence flow, so an ordering-only edge from the attached
 * activity keeps them next to it.
 */
record ScopeGraph(BaseElement scope, Graph<FlowNode, Edge> graph, Map<String, Integer> documentIndex,
    Map<String, Position> positions) {

  record Edge(String id, boolean attachment) {}

  record Position(double x, double y) {}

  static List<ScopeGraph> allScopes(BpmnModelInstance model) {
    Map<String, Position> positions = new HashMap<>();
    // Walk plane children instead of model.getModelElementsByType(BpmnShape.class): in Camunda
    // 7.24 that call is quadratic in document size (DeepNodeList is re-scanned per item).
    for (BpmnDiagram diagram : model.getDefinitions().getBpmDiagrams()) {
      for (DiagramElement element : diagram.getBpmnPlane().getDiagramElements()) {
        if (element instanceof BpmnShape shape && shape.getBpmnElement() != null
            && shape.getBounds() != null) {
          positions.put(shape.getBpmnElement().getId(),
              new Position(shape.getBounds().getX(), shape.getBounds().getY()));
        }
      }
    }
    List<ScopeGraph> scopes = new ArrayList<>();
    for (RootElement root : model.getDefinitions().getRootElements()) {
      if (root instanceof Process process) {
        collect(process, process.getFlowElements(), positions, scopes);
      }
    }
    return scopes;
  }

  private static void collect(BaseElement scope, Collection<FlowElement> elements,
      Map<String, Position> positions, List<ScopeGraph> scopes) {
    Graph<FlowNode, Edge> graph = new DirectedPseudograph<>(Edge.class);
    Map<String, Integer> documentIndex = new HashMap<>();
    int index = 0;
    for (FlowElement element : elements) {
      documentIndex.put(element.getId(), index++);
      if (element instanceof FlowNode node) {
        graph.addVertex(node);
      }
    }
    for (FlowElement element : elements) {
      if (element instanceof SequenceFlow flow) {
        graph.addEdge(flow.getSource(), flow.getTarget(), new Edge(flow.getId(), false));
      } else if (element instanceof BoundaryEvent boundary && boundary.getAttachedTo() != null) {
        graph.addEdge(boundary.getAttachedTo(), boundary,
            new Edge("attachment:" + boundary.getId(), true));
      }
    }
    scopes.add(new ScopeGraph(scope, graph, documentIndex, positions));
    for (FlowElement element : elements) {
      if (element instanceof SubProcess subProcess) {
        collect(subProcess, subProcess.getFlowElements(), positions, scopes);
      }
    }
  }
}
