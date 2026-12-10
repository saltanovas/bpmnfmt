package io.github.saltanovas.bpmnfmt.graph;

/**
 * A directed edge of a {@link ControlFlowGraph}.
 *
 * @param id
 *            the sequence flow id, or the boundary event id for an attachment
 * @param source
 *            id of the source node
 * @param target
 *            id of the target node
 * @param kind
 *            what the edge represents
 * @param declarationIndex
 *            position of the sequence flow among the scope's sequence flows, or of the boundary
 *            event among the scope's flow nodes for an attachment
 */
public record ControlFlowEdge(
    String id,
    String source,
    String target,
    Kind kind,
    int declarationIndex
) {

    /** What an edge represents. */
    public enum Kind {
        /** A {@code sequenceFlow}. */
        SEQUENCE_FLOW,
        /** From an activity to a boundary event attached to it; not a sequence flow. */
        ATTACHMENT
    }

    public boolean isSequenceFlow() {
        return kind == Kind.SEQUENCE_FLOW;
    }

    public boolean isSelfLoop() {
        return source.equals(target);
    }
}
