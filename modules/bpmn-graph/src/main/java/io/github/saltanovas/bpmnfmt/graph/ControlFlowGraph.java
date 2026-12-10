package io.github.saltanovas.bpmnfmt.graph;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge.Kind;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.jgrapht.Graph;
import org.jgrapht.alg.connectivity.KosarajuStrongConnectivityInspector;
import org.jgrapht.graph.builder.GraphTypeBuilder;
import org.jgrapht.traverse.BreadthFirstIterator;
import org.operaton.bpm.model.bpmn.instance.Activity;
import org.operaton.bpm.model.bpmn.instance.BoundaryEvent;
import org.operaton.bpm.model.bpmn.instance.EndEvent;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;
import org.operaton.bpm.model.bpmn.instance.StartEvent;
import org.operaton.bpm.model.bpmn.instance.SubProcess;

/**
 * The control flow of one process or subprocess.
 *
 * <p>
 * Nodes are the flow nodes declared directly in the scope, identified by id. Edges are its sequence
 * flows, plus an {@link Kind#ATTACHMENT} edge from each activity to every boundary event attached
 * to it, so that exception paths count as reachable from their host. Parallel sequence flows and
 * self-loops are kept.
 *
 * <p>
 * Every list this class returns follows declaration order, so results never depend on hash
 * ordering.
 */
public final class ControlFlowGraph {

    private final Scope scope;
    private final Map<String, FlowNode> nodes;
    private final Map<String, Integer> declarationIndex;
    private final Graph<String, ControlFlowEdge> graph;
    private final List<String> warnings;

    private ControlFlowGraph(Scope scope) {
        this.scope = scope;
        this.nodes = new LinkedHashMap<>();
        this.declarationIndex = new HashMap<>();
        this.graph = GraphTypeBuilder.<String, ControlFlowEdge>directed()
            .allowingMultipleEdges(true)
            .allowingSelfLoops(true)
            .buildGraph();
        this.warnings = new ArrayList<>();
        build();
    }

    /** The graph of one scope. Sequence flows that leave the scope are ignored with a warning. */
    public static ControlFlowGraph of(Scope scope) {
        return new ControlFlowGraph(scope);
    }

    /** The graphs of every scope of the document, parents before children. */
    public static List<ControlFlowGraph> of(BpmnDocument document) {
        return document.scopes().stream().map(ControlFlowGraph::of).toList();
    }

    private void build() {
        for (FlowNode node : scope.flowNodes()) {
            declarationIndex.put(node.getId(), nodes.size());
            nodes.put(node.getId(), node);
            graph.addVertex(node.getId());
        }
        for (FlowNode node : scope.flowNodes()) {
            if (node instanceof BoundaryEvent boundary) {
                attach(boundary);
            }
        }
        List<SequenceFlow> flows = scope.sequenceFlows();
        for (int index = 0; index < flows.size(); index++) {
            SequenceFlow flow = flows.get(index);
            String source = flow.getSource().getId();
            String target = flow.getTarget().getId();
            if (!nodes.containsKey(source) || !nodes.containsKey(target)) {
                warnings.add(
                    "Sequence flow " + flow.getId() + " connects nodes outside scope " + scope.id()
                );
                continue;
            }
            ControlFlowEdge edge = new ControlFlowEdge(
                flow.getId(),
                source,
                target,
                Kind.SEQUENCE_FLOW,
                index
            );
            graph.addEdge(source, target, edge);
        }
    }

    private void attach(BoundaryEvent boundary) {
        Activity host = boundary.getAttachedTo();
        if (host == null || !nodes.containsKey(host.getId())) {
            warnings.add(
                "Boundary event " + boundary.getId() + " is not attached to an activity of scope "
                    + scope.id()
            );
            return;
        }
        graph.addEdge(
            host.getId(),
            boundary.getId(),
            new ControlFlowEdge(
                boundary.getId(),
                host.getId(),
                boundary.getId(),
                Kind.ATTACHMENT,
                declarationIndex(boundary.getId())
            )
        );
    }

    /** The process or subprocess this graph describes. */
    public Scope scope() {
        return scope;
    }

    /** Node ids in declaration order. */
    public List<String> nodes() {
        return List.copyOf(nodes.keySet());
    }

    /** The flow node with this id. */
    public FlowNode node(String id) {
        FlowNode node = nodes.get(id);
        if (node == null) {
            throw new IllegalArgumentException("No node " + id + " in scope " + scope.id());
        }
        return node;
    }

    /** Position of the node among the scope's flow nodes. */
    public int declarationIndex(String id) {
        Integer index = declarationIndex.get(id);
        if (index == null) {
            throw new IllegalArgumentException("No node " + id + " in scope " + scope.id());
        }
        return index;
    }

    /** Orders node ids by declaration. */
    public Comparator<String> declarationOrder() {
        return Comparator.comparingInt(this::declarationIndex);
    }

    /** All edges: attachments first, then sequence flows, each in declaration order. */
    public List<ControlFlowEdge> edges() {
        return sorted(graph.edgeSet());
    }

    /** Edges leaving the node, attachments first, each kind in declaration order. */
    public List<ControlFlowEdge> outgoing(String id) {
        return sorted(graph.outgoingEdgesOf(id));
    }

    /** Edges entering the node, attachments first, each kind in declaration order. */
    public List<ControlFlowEdge> incoming(String id) {
        return sorted(graph.incomingEdgesOf(id));
    }

    /** Start events, in declaration order. */
    public List<String> startEvents() {
        return nodesMatching(id -> nodes.get(id) instanceof StartEvent);
    }

    /** End events, in declaration order. */
    public List<String> endEvents() {
        return nodesMatching(id -> nodes.get(id) instanceof EndEvent);
    }

    /** Event subprocesses: started by an event, never by a sequence flow. */
    public List<String> eventSubProcesses() {
        return nodesMatching(
            id -> nodes.get(id) instanceof SubProcess sub && sub.triggeredByEvent()
        );
    }

    /** Whether the node is a boundary event attached to an activity of this scope. */
    public boolean isAttached(String id) {
        return graph.incomingEdgesOf(id).stream().anyMatch(edge -> edge.kind() == Kind.ATTACHMENT);
    }

    /**
     * Nodes where control flow can begin: nodes without incoming edges. This includes start events,
     * event subprocesses and disconnected nodes, but not attached boundary events.
     */
    public List<String> entries() {
        return nodesMatching(id -> graph.inDegreeOf(id) == 0);
    }

    /** Nodes where control flow ends: nodes without outgoing edges. */
    public List<String> terminals() {
        return nodesMatching(id -> graph.outDegreeOf(id) == 0);
    }

    /** Every node reachable from the given nodes, including them, in declaration order. */
    public List<String> reachableFrom(Collection<String> from) {
        if (from.isEmpty()) {
            return List.of();
        }
        Set<String> reached = new LinkedHashSet<>();
        new BreadthFirstIterator<>(graph, List.copyOf(from)).forEachRemaining(reached::add);
        return nodesMatching(reached::contains);
    }

    /**
     * Loops: strongly connected components with more than one node, or a single node with a
     * self-loop. Each loop lists its nodes in declaration order; loops are ordered by their first
     * node.
     */
    public List<List<String>> loops() {
        return new KosarajuStrongConnectivityInspector<>(graph).stronglyConnectedSets()
            .stream()
            .filter(component -> component.size() > 1 || hasSelfLoop(component.iterator().next()))
            .map(component -> nodesMatching(component::contains))
            .sorted(Comparator.comparingInt(loop -> declarationIndex(loop.get(0))))
            .toList();
    }

    /** Problems found while building the graph, such as sequence flows that leave the scope. */
    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    private boolean hasSelfLoop(String id) {
        return graph.getAllEdges(id, id).stream().findAny().isPresent();
    }

    private List<String> nodesMatching(Predicate<String> predicate) {
        return nodes.keySet().stream().filter(predicate).toList();
    }

    private static List<ControlFlowEdge> sorted(Collection<ControlFlowEdge> edges) {
        return edges.stream()
            .sorted(
                Comparator.comparing((ControlFlowEdge edge) -> edge.kind() != Kind.ATTACHMENT)
                    .thenComparingInt(ControlFlowEdge::declarationIndex)
            )
            .toList();
    }
}
