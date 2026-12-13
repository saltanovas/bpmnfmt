package io.github.saltanovas.bpmnfmt.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.operaton.bpm.model.bpmn.instance.BaseElement;
import org.operaton.bpm.model.bpmn.instance.FlowElement;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;
import org.operaton.bpm.model.bpmn.instance.SubProcess;
import org.operaton.bpm.model.xml.instance.DomElement;

/**
 * A process or subprocess and the flow elements declared directly inside it, in declaration order.
 * Nested subprocesses are flow nodes of their parent scope and scopes of their own.
 *
 * <p>
 * Transactions and event subprocesses are subprocesses. Ad-hoc subprocesses are not: the Operaton
 * model has no type for them (see {@code docs/open-questions-and-limitations.md}).
 *
 * @param element
 *            the {@code process} or {@code subProcess} element (Operaton has no common container
 *            type for the two)
 * @param parentId
 *            id of the enclosing scope, or {@code null} for a process
 * @param flowNodes
 *            flow nodes declared directly in this scope
 * @param sequenceFlows
 *            sequence flows declared directly in this scope
 * @param flowElementIds
 *            ids of all flow elements declared directly in this scope (flow nodes, sequence flows,
 *            data objects and the like), in declaration order
 */
public record Scope(
    BaseElement element,
    @Nullable String parentId,
    List<FlowNode> flowNodes,
    List<SequenceFlow> sequenceFlows,
    List<String> flowElementIds
) {
    /** Copies the lists so the scope stays immutable. */
    public Scope {
        flowNodes = List.copyOf(flowNodes);
        sequenceFlows = List.copyOf(sequenceFlows);
        flowElementIds = List.copyOf(flowElementIds);
    }

    static Scope of(BaseElement element, @Nullable String parentId) {
        List<FlowElement> children = inDeclarationOrder(
            element,
            element.getChildElementsByType(FlowElement.class)
        );
        return new Scope(
            element,
            parentId,
            children.stream().filter(FlowNode.class::isInstance).map(FlowNode.class::cast).toList(),
            children.stream()
                .filter(SequenceFlow.class::isInstance)
                .map(SequenceFlow.class::cast)
                .toList(),
            children.stream().map(FlowElement::getId).toList()
        );
    }

    /**
     * {@code getChildElementsByType} groups children by type; the DOM gives their order in the
     * document.
     */
    private static List<FlowElement> inDeclarationOrder(
        BaseElement parent,
        Collection<FlowElement> children
    ) {
        Map<String, FlowElement> byId = new HashMap<>();
        children.forEach(child -> byId.put(child.getId(), child));
        List<FlowElement> ordered = new ArrayList<>(children.size());
        for (DomElement dom : parent.getDomElement().getChildElements()) {
            FlowElement child = byId.get(dom.getAttribute("id"));
            if (child != null) {
                ordered.add(child);
            }
        }
        return ordered;
    }

    /** The id of the process or subprocess. */
    public String id() {
        return element.getId();
    }

    /** Ids of the flow nodes declared directly in this scope, in declaration order. */
    public List<String> flowNodeIds() {
        return flowNodes.stream().map(FlowNode::getId).toList();
    }

    /** Subprocesses declared directly in this scope. */
    List<SubProcess> subProcesses() {
        return flowNodes.stream()
            .filter(SubProcess.class::isInstance)
            .map(SubProcess.class::cast)
            .toList();
    }
}
