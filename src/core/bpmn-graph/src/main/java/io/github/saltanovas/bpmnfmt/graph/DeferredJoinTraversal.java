package io.github.saltanovas.bpmnfmt.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Visits every node of a {@link ControlFlowGraph} once, following branches depth first but never
 * visiting a node before all of its forward predecessors.
 *
 * <ol>
 * <li><b>Loops.</b> A depth-first search from the start events, then from the other entries, marks
 * each sequence flow that returns to a node still on the search path as a back edge. Removing back
 * edges leaves an acyclic graph. Loops are recognised from topology only, never from the direction
 * a flow is drawn in.
 * <li><b>Deferred joins.</b> The walk pushes a node only when every forward sequence flow into it
 * has been followed (Kahn readiness), so a shared continuation, gateway or not, waits until every
 * branch leading to it is complete. Successors are pushed in reverse branch order so the first
 * branch is followed first and completely.
 * <li><b>Boundary events</b> are visited together with their host; their outgoing flows become
 * further branches of the host.
 * <li><b>Totality.</b> All start events are visited first, then the walk; then nodes without
 * forward predecessors that were not reached; then anything left over (reported as a fallback,
 * which a well-formed graph never needs); then event subprocesses.
 * </ol>
 *
 * <p>
 * The result depends only on the graph, the two orders passed in and element ids, so applying a
 * traversal to a reordered document gives the same result.
 *
 * <p>
 * The algorithm follows the earlier Python prototype {@code bpmn-formatter}, which compared it with
 * coordinate sorting, plain depth-first search and post-dominator regions; it was the only one to
 * place every shared continuation after all of its branches.
 */
public final class DeferredJoinTraversal {
    /**
     * The outcome of a traversal.
     *
     * @param order
     *            every node exactly once
     * @param backEdges
     *            sequence flows that close a loop, in declaration order
     * @param fallback
     *            nodes the walk could not place and that were appended in priority order; empty for
     *            every graph built from a valid document
     */
    public record Result(
        List<String> order,
        List<ControlFlowEdge> backEdges,
        List<String> fallback
    ) {
        /** Copies the lists so the result stays immutable. */
        public Result {
            order = List.copyOf(order);
            backEdges = List.copyOf(backEdges);
            fallback = List.copyOf(fallback);
        }
    }

    private final ControlFlowGraph graph;
    private final Comparator<String> nodePriority;
    private final Comparator<ControlFlowEdge> branchOrder;
    private final List<String> byPriority;
    private final Set<String> startEvents;
    private final Set<ControlFlowEdge> backEdges = new LinkedHashSet<>();
    private final Map<String, Integer> remaining = new HashMap<>();
    private final Set<String> emitted = new HashSet<>();
    private final List<String> order = new ArrayList<>();

    private DeferredJoinTraversal(
        ControlFlowGraph graph,
        Comparator<String> nodePriority,
        Comparator<ControlFlowEdge> branchOrder
    ) {
        this.graph = graph;
        this.nodePriority = nodePriority.thenComparing(graph.declarationOrder());
        this.branchOrder = branchOrder.thenComparingInt(ControlFlowEdge::declarationIndex);
        this.byPriority = graph.nodes().stream().sorted(this.nodePriority).toList();
        this.startEvents = Set.copyOf(graph.startEvents());
    }

    /** Traverses with nodes and branches in declaration order. */
    public static Result traverse(ControlFlowGraph graph) {
        Comparator<ControlFlowEdge> declared = Comparator
            .comparingInt(ControlFlowEdge::declarationIndex);
        return traverse(graph, graph.declarationOrder(), declared);
    }

    /**
     * Traverses the graph.
     *
     * @param nodePriority
     *            which start events, entries and boundary events come first; ties fall back to
     *            declaration order
     * @param branchOrder
     *            which outgoing sequence flow is followed first; ties fall back to declaration
     *            order
     */
    public static Result traverse(
        ControlFlowGraph graph,
        Comparator<String> nodePriority,
        Comparator<ControlFlowEdge> branchOrder
    ) {
        return new DeferredJoinTraversal(graph, nodePriority, branchOrder).run();
    }

    private Result run() {
        findBackEdges();
        for (String node : byPriority) {
            remaining.put(node, forwardFlows(graph.incoming(node)).size());
        }
        Set<String> eventSubProcesses = new HashSet<>(graph.eventSubProcesses());

        List<String> first = new ArrayList<>();
        for (String start : byPriority) {
            if (startEvents.contains(start) && !emitted.contains(start)) {
                for (String ready : emit(start)) {
                    if (!first.contains(ready)) {
                        first.add(ready);
                    }
                }
            }
        }
        walk(first);
        for (String node : byPriority) {
            if (
                !emitted.contains(node)
                && !eventSubProcesses.contains(node)
                && !graph.isAttached(node)
                && forwardFlows(graph.incoming(node)).isEmpty()
            ) {
                walk(List.of(node));
            }
        }
        List<String> fallback = new ArrayList<>();
        for (String node : byPriority) {
            if (!emitted.contains(node) && !eventSubProcesses.contains(node)) {
                fallback.add(node);
                walk(List.of(node));
            }
        }
        for (String node : byPriority) {
            if (eventSubProcesses.contains(node)) {
                walk(List.of(node));
            }
        }
        if (order.size() != byPriority.size()) {
            throw new IllegalStateException(
                "Traversal of scope " + graph.scope().id() + " is not total"
            );
        }
        return new Result(
            order,
            backEdges.stream()
                .sorted(Comparator.comparingInt(ControlFlowEdge::declarationIndex))
                .toList(),
            fallback
        );
    }

    /** Iterative depth-first search, so large models cannot overflow the stack. */
    private void findBackEdges() {
        Set<String> roots = new LinkedHashSet<>();
        for (String node : byPriority) {
            if (startEvents.contains(node)) {
                roots.add(node);
            }
        }
        for (String node : byPriority) {
            if (
                !roots.contains(node)
                && !graph.isAttached(node)
                && sequenceFlows(graph.incoming(node)).isEmpty()
            ) {
                roots.add(node);
            }
        }
        roots.addAll(byPriority);
        final Set<String> visiting = new HashSet<>();
        final Set<String> done = new HashSet<>();
        for (String root : roots) {
            if (visiting.contains(root) || done.contains(root)) {
                continue;
            }
            Deque<Map.Entry<String, Iterator<ControlFlowEdge>>> stack = new ArrayDeque<>();
            visiting.add(root);
            stack.push(Map.entry(root, successors(root).iterator()));
            while (!stack.isEmpty()) {
                Map.Entry<String, Iterator<ControlFlowEdge>> top = stack.peek();
                if (!top.getValue().hasNext()) {
                    visiting.remove(top.getKey());
                    done.add(top.getKey());
                    stack.pop();
                    continue;
                }
                ControlFlowEdge edge = top.getValue().next();
                String target = edge.target();
                if (visiting.contains(target)) {
                    if (edge.isSequenceFlow()) {
                        backEdges.add(edge);
                    }
                } else if (!done.contains(target)) {
                    visiting.add(target);
                    stack.push(Map.entry(target, successors(target).iterator()));
                }
            }
        }
    }

    /** Boundary attachments first, then sequence flows in branch order. */
    private List<ControlFlowEdge> successors(String node) {
        List<ControlFlowEdge> result = new ArrayList<>(attachments(node));
        result.addAll(sequenceFlows(graph.outgoing(node)).stream().sorted(branchOrder).toList());
        return result;
    }

    private List<ControlFlowEdge> attachments(String node) {
        return graph.outgoing(node)
            .stream()
            .filter(edge -> !edge.isSequenceFlow())
            .sorted(Comparator.comparing(ControlFlowEdge::target, nodePriority))
            .toList();
    }

    private void walk(List<String> initial) {
        Deque<String> stack = new ArrayDeque<>();
        for (int i = initial.size() - 1; i >= 0; i--) {
            stack.push(initial.get(i));
        }
        while (!stack.isEmpty()) {
            String node = stack.pop();
            if (emitted.contains(node)) {
                continue;
            }
            List<String> ready = emit(node);
            for (int i = ready.size() - 1; i >= 0; i--) {
                stack.push(ready.get(i));
            }
        }
    }

    /** Visits the node and its boundary events; returns the successors that became ready. */
    private List<String> emit(String node) {
        List<String> group = new ArrayList<>();
        group.add(node);
        for (ControlFlowEdge attachment : attachments(node)) {
            if (!emitted.contains(attachment.target())) {
                group.add(attachment.target());
            }
        }
        for (String member : group) {
            emitted.add(member);
            order.add(member);
        }
        List<ControlFlowEdge> flows = new ArrayList<>();
        for (String member : group) {
            flows.addAll(forwardFlows(graph.outgoing(member)));
        }
        flows.sort(branchOrder);
        List<String> ready = new ArrayList<>();
        for (ControlFlowEdge flow : flows) {
            int left = remaining.merge(flow.target(), -1, Integer::sum);
            if (left == 0 && !emitted.contains(flow.target()) && !ready.contains(flow.target())) {
                ready.add(flow.target());
            }
        }
        return ready;
    }

    private List<ControlFlowEdge> forwardFlows(List<ControlFlowEdge> edges) {
        return sequenceFlows(edges).stream().filter(edge -> !backEdges.contains(edge)).toList();
    }

    private static List<ControlFlowEdge> sequenceFlows(List<ControlFlowEdge> edges) {
        return edges.stream().filter(ControlFlowEdge::isSequenceFlow).toList();
    }
}
