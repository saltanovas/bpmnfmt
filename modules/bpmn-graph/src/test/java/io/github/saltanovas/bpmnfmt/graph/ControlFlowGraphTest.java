package io.github.saltanovas.bpmnfmt.graph;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.saltanovas.bpmnfmt.graph.ControlFlowEdge.Kind;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.Scope;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;

class ControlFlowGraphTest {

    static List<String> validFixtures() throws Exception {
        return Fixtures.valid().toList();
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void representsEveryScopeWithAllOfItsNodesAndSequenceFlows(String fixture) {
        BpmnDocument document = Fixtures.read(fixture);
        List<ControlFlowGraph> graphs = ControlFlowGraph.of(document);

        assertThat(graphs).extracting(graph -> graph.scope().id())
            .containsExactlyElementsOf(document.scopes().stream().map(Scope::id).toList());
        for (ControlFlowGraph graph : graphs) {
            Scope scope = graph.scope();
            assertThat(graph.nodes()).containsExactlyElementsOf(
                scope.flowNodes().stream().map(FlowNode::getId).toList()
            );
            assertThat(graph.edges().stream().filter(ControlFlowEdge::isSequenceFlow))
                .extracting(ControlFlowEdge::id)
                .containsExactlyElementsOf(
                    scope.sequenceFlows().stream().map(SequenceFlow::getId).toList()
                );
            assertThat(graph.warnings()).isEmpty();
        }
    }

    @Test
    void keepsParallelEdgesAndSelfLoops() {
        ControlFlowGraph graph = new TestProcess()
            .flows("Start->A", "A->G", "G->End", "G->End", "A->A")
            .graph();

        assertThat(graph.outgoing("G")).extracting(ControlFlowEdge::id)
            .containsExactly("F_G_End", "F_G_Endx");
        assertThat(graph.outgoing("A")).extracting(ControlFlowEdge::id)
            .containsExactly("F_A_G", "F_A_A");
        assertThat(graph.edges().stream().filter(ControlFlowEdge::isSelfLoop))
            .extracting(ControlFlowEdge::id)
            .containsExactly("F_A_A");
        assertThat(graph.loops()).containsExactly(List.of("A"));
    }

    @Test
    void identifiesEntryAndTerminalNodes() {
        ControlFlowGraph graph = ControlFlowGraph.of(firstScope("linear/disconnected-nodes"));

        assertThat(graph.startEvents()).containsExactly("Start");
        assertThat(graph.endEvents()).containsExactly("End");
        assertThat(graph.entries()).contains("Start").doesNotContain("Task_A", "End");
        assertThat(graph.terminals()).contains("End").doesNotContain("Start", "Task_A");
    }

    @Test
    void findsWhatIsReachable() {
        ControlFlowGraph graph = ControlFlowGraph.of(firstScope("linear/disconnected-nodes"));

        assertThat(graph.reachableFrom(graph.startEvents()))
            .containsExactlyInAnyOrder("Start", "Task_A", "End");
        assertThat(graph.nodes()).contains("Orphan_X", "Orphan_Y", "Orphan_Z");
        assertThat(graph.reachableFrom(List.of())).isEmpty();
    }

    @Test
    void findsLoopsAsStronglyConnectedComponents() {
        ControlFlowGraph nested = ControlFlowGraph.of(firstScope("cyclic/nested-loops"));
        ControlFlowGraph linear = ControlFlowGraph.of(firstScope("linear/linear"));

        assertThat(nested.loops()).hasSize(1);
        assertThat(nested.loops().get(0))
            .containsExactlyInAnyOrder("M1", "A", "M2", "B", "G2", "G1");
        assertThat(linear.loops()).isEmpty();
    }

    @Test
    void attachesBoundaryEventsToTheirHost() {
        ControlFlowGraph graph = ControlFlowGraph.of(firstScope("events/boundary-events"));

        assertThat(graph.outgoing("Task_Book")).filteredOn(edge -> edge.kind() == Kind.ATTACHMENT)
            .extracting(ControlFlowEdge::target)
            .containsExactly("Error_Book");
        assertThat(graph.isAttached("Error_Book")).isTrue();
        assertThat(graph.isAttached("Task_Book")).isFalse();
        assertThat(graph.entries()).doesNotContain("Error_Book", "Timer_Remind");
        assertThat(graph.reachableFrom(graph.startEvents())).contains("Error_Book", "Timer_Remind");
    }

    @Test
    void buildsSeparateGraphsForNestedScopes() {
        List<ControlFlowGraph> graphs = ControlFlowGraph
            .of(Fixtures.read("subprocesses/embedded-subprocesses"));

        assertThat(graphs).extracting(graph -> graph.scope().id())
            .containsExactly("Process_Sub", "Event_Sub", "Sub");
        assertThat(graphs.get(0).eventSubProcesses()).containsExactly("Event_Sub");
        assertThat(graphs.get(0).entries()).contains("Event_Sub");
    }

    @Test
    void warnsAboutSequenceFlowsThatLeaveTheScope() {
        String xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                id="D" targetNamespace="http://bpmn.io/schema/bpmn">
              <bpmn:process id="Process">
                <bpmn:startEvent id="Start" />
                <bpmn:subProcess id="Sub">
                  <bpmn:task id="Inner" />
                  <bpmn:sequenceFlow id="Escape" sourceRef="Inner" targetRef="End" />
                </bpmn:subProcess>
                <bpmn:endEvent id="End" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="Sub" />
              </bpmn:process>
            </bpmn:definitions>
            """;
        List<ControlFlowGraph> graphs = ControlFlowGraph
            .of(BpmnDocument.read(xml.getBytes(StandardCharsets.UTF_8)));

        ControlFlowGraph sub = graphs.get(1);
        assertThat(sub.edges()).isEmpty();
        assertThat(sub.warnings()).singleElement().asString().contains("Escape");
    }

    private static Scope firstScope(String fixture) {
        return Fixtures.read(fixture).scopes().get(0);
    }
}
