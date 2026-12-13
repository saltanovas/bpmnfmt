package io.github.saltanovas.bpmnfmt.model;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.LaneSet;
import org.operaton.bpm.model.bpmn.instance.Participant;
import org.operaton.bpm.model.bpmn.instance.Process;

/**
 * The pools of a document and the messages between them, from all its collaborations, in
 * declaration order. A document without a collaboration has none.
 *
 * @param pools
 *            the participants
 * @param messageFlows
 *            the message flows between them
 */
public record Collaboration(List<Pool> pools, List<MessageFlow> messageFlows) {
    /** Copies the lists so the collaboration stays immutable. */
    public Collaboration {
        pools = List.copyOf(pools);
        messageFlows = List.copyOf(messageFlows);
    }

    /**
     * A participant.
     *
     * @param id
     *            the participant's id
     * @param processId
     *            the process it runs, or {@code null} for a pool drawn as a black box
     */
    public record Pool(String id, @Nullable String processId) {}

    /**
     * A lane of a process.
     *
     * @param id
     *            the lane's id
     * @param flowNodeIds
     *            the flow nodes it lists, in declaration order
     * @param lanes
     *            the lanes nested in it
     */
    public record Lane(String id, List<String> flowNodeIds, List<Lane> lanes) {
        /** Copies the lists so the lane stays immutable. */
        public Lane {
            flowNodeIds = List.copyOf(flowNodeIds);
            lanes = List.copyOf(lanes);
        }
    }

    /**
     * A message flow.
     *
     * @param id
     *            the message flow's id
     * @param source
     *            the id of the participant or flow node it comes from
     * @param target
     *            the id of the participant or flow node it goes to
     */
    public record MessageFlow(String id, String source, String target) {}

    static Collaboration of(BpmnModelInstance model) {
        List<Pool> pools = new ArrayList<>();
        List<MessageFlow> messageFlows = new ArrayList<>();
        for (org.operaton.bpm.model.bpmn.instance.Collaboration collaboration : model
            .getDefinitions()
            .getChildElementsByType(org.operaton.bpm.model.bpmn.instance.Collaboration.class)) {
            for (Participant participant : collaboration.getParticipants()) {
                Process process = participant.getProcess();
                pools.add(new Pool(participant.getId(), process == null ? null : process.getId()));
            }
            collaboration.getMessageFlows()
                .forEach(
                    flow -> messageFlows.add(
                        new MessageFlow(
                            flow.getId(),
                            flow.getSource().getId(),
                            flow.getTarget().getId()
                        )
                    )
                );
        }
        return new Collaboration(pools, messageFlows);
    }

    /** The lanes of a process, from all its lane sets, in declaration order. */
    static List<Lane> lanes(Process process) {
        List<Lane> lanes = new ArrayList<>();
        process.getLaneSets().forEach(set -> lanes.addAll(lanes(set)));
        return lanes;
    }

    private static List<Lane> lanes(@Nullable LaneSet set) {
        if (set == null) {
            return List.of();
        }
        return set.getLanes()
            .stream()
            .map(
                lane -> new Lane(
                    lane.getId(),
                    lane.getFlowNodeRefs().stream().map(FlowNode::getId).toList(),
                    lanes(lane.getChildLaneSet())
                )
            )
            .toList();
    }
}
