package bpmnfmt.experiments;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.operaton.bpm.model.bpmn.instance.EndEvent;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.StartEvent;
import org.jgrapht.Graph;
import org.jgrapht.alg.connectivity.GabowStrongConnectivityInspector;
import org.jgrapht.graph.DefaultEdge;

/**
 * Prototype of graph-aware declaration ordering.
 *
 * <p>Strongly connected components (loops) are condensed with JGraphT so the remaining graph is
 * acyclic. Components are then emitted with a depth-first preference: a component becomes ready
 * only when all its predecessors were emitted, which places shared continuations after every
 * branch leading into them without explicit post-dominator analysis. Among newly ready
 * components the branch order is attachment first, then visual top-to-bottom, then document
 * order. End events are collected and emitted last.
 */
final class DeclarationOrdering {

  private final ScopeGraph scope;
  private final Graph<FlowNode, ScopeGraph.Edge> graph;

  DeclarationOrdering(ScopeGraph scope) {
    this.scope = scope;
    this.graph = scope.graph();
  }

  List<FlowNode> order() {
    var inspector = new GabowStrongConnectivityInspector<>(graph);
    Graph<Graph<FlowNode, ScopeGraph.Edge>, DefaultEdge> condensation = inspector.getCondensation();
    Map<FlowNode, Graph<FlowNode, ScopeGraph.Edge>> componentOf = new HashMap<>();
    Map<Graph<FlowNode, ScopeGraph.Edge>, Integer> remainingPredecessors = new HashMap<>();
    for (var component : condensation.vertexSet()) {
      component.vertexSet().forEach(node -> componentOf.put(node, component));
      remainingPredecessors.put(component, condensation.inDegreeOf(component));
    }

    Deque<Graph<FlowNode, ScopeGraph.Edge>> ready = new ArrayDeque<>();
    List<Graph<FlowNode, ScopeGraph.Edge>> entries = condensation.vertexSet().stream()
        .filter(component -> condensation.inDegreeOf(component) == 0)
        .sorted(Comparator.comparing((Graph<FlowNode, ScopeGraph.Edge> c) -> !containsStart(c))
            .thenComparing(c -> firstNode(c), nodeOrder()))
        .toList();
    entries.forEach(ready::addLast);

    List<FlowNode> result = new ArrayList<>();
    List<FlowNode> endEvents = new ArrayList<>();
    while (!ready.isEmpty()) {
      var component = ready.pop();
      for (FlowNode node : orderWithinComponent(component)) {
        (isEndEvent(node) ? endEvents : result).add(node);
      }
      // Distinct successor components: parallel edges count once, as in the condensation.
      Set<Graph<FlowNode, ScopeGraph.Edge>> successors = new LinkedHashSet<>();
      for (ScopeGraph.Edge edge : outgoingInBranchOrder(component)) {
        successors.add(componentOf.get(graph.getEdgeTarget(edge)));
      }
      successors.remove(component);
      List<Graph<FlowNode, ScopeGraph.Edge>> newlyReady = new ArrayList<>();
      for (var successor : successors) {
        if (remainingPredecessors.merge(successor, -1, Integer::sum) == 0) {
          newlyReady.add(successor);
        }
      }
      for (int i = newlyReady.size() - 1; i >= 0; i--) {
        ready.push(newlyReady.get(i));
      }
    }
    result.addAll(endEvents);
    return result;
  }

  private List<FlowNode> orderWithinComponent(Graph<FlowNode, ScopeGraph.Edge> component) {
    if (component.vertexSet().size() == 1) {
      return List.copyOf(component.vertexSet());
    }
    FlowNode entry = component.vertexSet().stream()
        .filter(node -> graph.incomingEdgesOf(node).stream()
            .anyMatch(edge -> !component.containsVertex(graph.getEdgeSource(edge))))
        .min(nodeOrder())
        .orElseGet(() -> firstNode(component));
    Set<FlowNode> visited = new LinkedHashSet<>();
    Deque<FlowNode> stack = new ArrayDeque<>();
    stack.push(entry);
    while (!stack.isEmpty()) {
      FlowNode node = stack.pop();
      if (!visited.add(node)) {
        continue;
      }
      List<FlowNode> successors = graph.outgoingEdgesOf(node).stream()
          .sorted(edgeOrder())
          .map(graph::getEdgeTarget)
          .filter(component::containsVertex)
          .toList();
      for (int i = successors.size() - 1; i >= 0; i--) {
        stack.push(successors.get(i));
      }
    }
    return List.copyOf(visited);
  }

  private List<ScopeGraph.Edge> outgoingInBranchOrder(Graph<FlowNode, ScopeGraph.Edge> component) {
    List<ScopeGraph.Edge> edges = new ArrayList<>();
    for (FlowNode node : orderWithinComponent(component)) {
      graph.outgoingEdgesOf(node).stream().sorted(edgeOrder()).forEach(edges::add);
    }
    return edges;
  }

  private Comparator<ScopeGraph.Edge> edgeOrder() {
    return Comparator.comparing((ScopeGraph.Edge edge) -> !edge.attachment())
        .thenComparing(graph::getEdgeTarget, nodeOrder())
        .thenComparing(edge -> scope.documentIndex().getOrDefault(edge.id(), Integer.MAX_VALUE));
  }

  /** Visual top-to-bottom, then left-to-right, then original document order. */
  private Comparator<FlowNode> nodeOrder() {
    return Comparator
        .comparing((FlowNode node) -> position(node).y())
        .thenComparing(node -> position(node).x())
        .thenComparing(node -> scope.documentIndex().get(node.getId()));
  }

  private ScopeGraph.Position position(FlowNode node) {
    return scope.positions().getOrDefault(node.getId(), new ScopeGraph.Position(0, 0));
  }

  private FlowNode firstNode(Graph<FlowNode, ScopeGraph.Edge> component) {
    return component.vertexSet().stream().min(nodeOrder()).orElseThrow();
  }

  private static boolean containsStart(Graph<FlowNode, ScopeGraph.Edge> component) {
    return component.vertexSet().stream().anyMatch(StartEvent.class::isInstance);
  }

  private boolean isEndEvent(FlowNode node) {
    return node instanceof EndEvent && graph.outDegreeOf(node) == 0;
  }
}
