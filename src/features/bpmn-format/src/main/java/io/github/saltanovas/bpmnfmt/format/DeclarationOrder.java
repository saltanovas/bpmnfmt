package io.github.saltanovas.bpmnfmt.format;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowGraph;
import io.github.saltanovas.bpmnfmt.graph.DeferredJoinTraversal;
import io.github.saltanovas.bpmnfmt.graph.VisualOrder;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The order in which the flow nodes of one scope are declared after formatting. */
final class DeclarationOrder {
    private DeclarationOrder() {}

    /**
     * Start events first, then the other nodes in reading order (deferred-join traversal, with
     * branches and unconnected nodes taken top to bottom as drawn), then end events, then event
     * subprocesses. End events and event subprocesses keep their reading order among themselves.
     *
     * <p>
     * Event subprocesses come last because they are not steps of the flow but handlers that can
     * start at any time; each is a scope of its own, ordered by the same rules.
     */
    static List<String> of(ControlFlowGraph graph, DiagramGeometry geometry) {
        VisualOrder visual = VisualOrder.of(geometry);
        List<String> walk = DeferredJoinTraversal.traverse(graph, visual.nodes(), visual.branches())
            .order();
        Set<String> ends = Set.copyOf(graph.endEvents());
        Set<String> handlers = Set.copyOf(graph.eventSubProcesses());
        List<String> order = new ArrayList<>(walk.size());
        walk.stream()
            .filter(id -> !ends.contains(id) && !handlers.contains(id))
            .forEach(order::add);
        walk.stream().filter(ends::contains).forEach(order::add);
        walk.stream().filter(handlers::contains).forEach(order::add);
        return order;
    }
}
