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
     * branches and unconnected nodes taken top to bottom as drawn), then end events, which keep
     * their reading order among themselves.
     */
    static List<String> of(ControlFlowGraph graph, DiagramGeometry geometry) {
        VisualOrder visual = VisualOrder.of(geometry);
        List<String> walk = DeferredJoinTraversal.traverse(graph, visual.nodes(), visual.branches())
            .order();
        Set<String> ends = Set.copyOf(graph.endEvents());
        List<String> order = new ArrayList<>(walk.size());
        walk.stream().filter(id -> !ends.contains(id)).forEach(order::add);
        walk.stream().filter(ends::contains).forEach(order::add);
        return order;
    }
}
