package io.github.saltanovas.bpmnfmt.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.operaton.bpm.model.bpmn.instance.ExtensionElements;
import org.operaton.bpm.model.bpmn.instance.FlowElement;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;
import org.operaton.bpm.model.bpmn.instance.SubProcess;
import org.operaton.bpm.model.bpmn.instance.Task;
import org.operaton.bpm.model.bpmn.instance.UserTask;

class BpmnDocumentTest {
    static List<String> validFixtures() throws Exception {
        return Fixtures.valid().toList();
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void writesEveryFixtureBackByteForByte(String fixture) {
        byte[] input = Fixtures.bytes(fixture);

        assertThat(BpmnDocument.read(input).toBytes()).isEqualTo(input);
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void everyFlowElementHasTheSpanOfItsOwnSource(String fixture) {
        BpmnDocument document = Fixtures.read(fixture);

        for (Scope scope : document.scopes()) {
            for (FlowElement element : flowElements(scope)) {
                String source = document.span(element.getId()).orElseThrow().of(document.text());
                assertThat(source).as(element.getId())
                    .startsWith("<")
                    .endsWith(">")
                    .contains("id=\"" + element.getId() + "\"")
                    .startsWith(
                        "<" + element.getDomElement().getPrefix() + ":"
                            + element.getElementType().getTypeName()
                    );
            }
        }
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void scopesHoldTheFlowNodesOfTheExpectedOrder(String fixture) {
        BpmnDocument document = Fixtures.read(fixture);
        Map<String, List<String>> expected = Fixtures.expectedOrder(fixture);

        expected.forEach(
            (scopeId, order) -> assertThat(document.scope(scopeId).orElseThrow().flowNodes())
                .extracting(FlowNode::getId)
                .containsExactlyInAnyOrderElementsOf(order)
        );
    }

    @Test
    void nestedSubprocessesAreScopesOfTheirOwnInDeclarationOrder() {
        BpmnDocument document = Fixtures.read("subprocesses/embedded-subprocesses");

        assertThat(document.scopes()).extracting(Scope::id, Scope::parentId)
            .containsExactly(
                tuple("Process_Sub", null),
                tuple("Event_Sub", "Process_Sub"),
                tuple("Sub", "Process_Sub")
            );
        assertThat(document.scope("Process_Sub").orElseThrow().flowNodes())
            .extracting(FlowNode::getId)
            .contains("Event_Sub", "Sub");
    }

    @ParameterizedTest
    @MethodSource("validFixtures")
    void listsFlowElementsInDeclarationOrder(String fixture) {
        BpmnDocument document = Fixtures.read(fixture);

        for (Scope scope : document.scopes()) {
            assertThat(scope.flowElementIds()).as(scope.id())
                .extracting(id -> document.span(id).orElseThrow().start())
                .isSorted();
            assertThat(scope.flowNodes())
                .extracting(node -> document.span(node.getId()).orElseThrow().start())
                .isSorted();
        }
    }

    @Test
    void sequenceFlowsKeepTheirDeclarationOrder() {
        BpmnDocument document = Fixtures.read("branching/overlapping-conditions");
        List<Integer> positions = document.scopes()
            .get(0)
            .sequenceFlows()
            .stream()
            .map(flow -> document.span(flow.getId()).orElseThrow().start())
            .toList();
        assertThat(positions).hasSizeGreaterThan(1).isSorted();
    }

    @Test
    void looksUpElementsByIdAndType() {
        BpmnDocument document = Fixtures.read("linear/linear");

        assertThat(document.element("Task_A", Task.class)).isPresent();
        assertThat(document.element("Task_A", SubProcess.class)).isEmpty();
        assertThat(document.element("Unknown", Task.class)).isEmpty();
        assertThat(document.scope("Unknown")).isEmpty();
        assertThat(document.span("Unknown")).isEmpty();
    }

    @Test
    void readsPoolsLanesAndMessageFlows() {
        BpmnDocument document = Fixtures.read("collaborations/lanes");

        assertThat(document.collaboration().pools()).containsExactly(
            new Collaboration.Pool("Pool_Customer", "Process_Customer"),
            new Collaboration.Pool("Pool_Shop", "Process_Shop")
        );
        assertThat(document.collaboration().messageFlows()).containsExactly(
            new Collaboration.MessageFlow("MsgFlow_Order", "Task_Order", "Start_Shop")
        );
        assertThat(document.lanes("Process_Shop")).containsExactly(
            new Collaboration.Lane("Lane_Sales", List.of("Start_Shop", "Task_Check"), List.of()),
            new Collaboration.Lane("Lane_Warehouse", List.of("Task_Ship", "End_Shop"), List.of())
        );
        assertThat(document.lanes("Process_Customer")).isEmpty();
        assertThat(Fixtures.read("linear/linear").collaboration().pools()).isEmpty();
        assertThatThrownBy(() -> document.lanes("Task_Ship"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("The document has no process with id Task_Ship");
    }

    @Test
    void summarisesElementsByTypeAndLabel() {
        BpmnDocument document = Fixtures.read("subprocesses/embedded-subprocesses");

        assertThat(document.summary("Sub"))
            .isEqualTo(new ElementSummary("Sub", "subProcess", "Sub process"));
        assertThat(document.summary("Event_Sub"))
            .isEqualTo(new ElementSummary("Event_Sub", "eventSubProcess", "On error"));
        assertThat(document.summary("Sub_A")).isEqualTo(new ElementSummary("Sub_A", "task", null));
        assertThatThrownBy(() -> document.summary("Unknown"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Unknown");
    }

    @Test
    void listsTheFlowNodeIdsOfAScope() {
        Scope sub = Fixtures.read("subprocesses/embedded-subprocesses").scope("Sub").orElseThrow();

        assertThat(sub.flowNodeIds())
            .isEqualTo(sub.flowNodes().stream().map(node -> node.getId()).toList())
            .contains("Sub_A");
    }

    @Test
    void resolvesReferencesBetweenFlowNodesAndSequenceFlows() {
        BpmnDocument document = Fixtures.read("branching/exclusive-gateway");

        for (SequenceFlow flow : document.scopes().get(0).sequenceFlows()) {
            assertThat(flow.getSource()).as(flow.getId()).isNotNull();
            assertThat(flow.getTarget()).as(flow.getId()).isNotNull();
            assertThat(flow.getSource().getOutgoing()).contains(flow);
        }
    }

    @Test
    void keepsForeignExtensionsReadableAndUntouched() {
        String fixture = "extensions/custom-extensions";
        BpmnDocument document = Fixtures.read(fixture);

        assertThat(document.text()).contains("<acme:rule  when=\"weekend\"   >skip</acme:rule>");
        assertThat(
            document.model()
                .getModelElementsByType(ExtensionElements.class)
                .stream()
                .flatMap(extensions -> extensions.getDomElement().getChildElements().stream())
                .map(child -> child.getNamespaceURI())
        ).contains("urn:acme:bpmn");
        assertThat(document.toBytes()).isEqualTo(Fixtures.bytes(fixture));
    }

    @Test
    void keepsByteOrderMarkAndLineEndingsOutOfTheText() {
        BpmnDocument document = Fixtures.read("encoding/crlf-bom-tabs");

        assertThat(document.text()).doesNotStartWith("﻿").startsWith("<?xml").contains("\r\n");
        assertThat(document.toBytes()).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
    }

    @Test
    void readsNonAsciiNamesExactly() {
        byte[] input = Fixtures.text("linear/linear")
            .replace("name=\"Check order\"", "name=\"Užduotis Ä — 処理\"")
            .getBytes(StandardCharsets.UTF_8);
        BpmnDocument document = BpmnDocument.read(input);

        assertThat(document.element("Task_A", UserTask.class).orElseThrow().getName())
            .isEqualTo("Užduotis Ä — 処理");
        assertThat(document.toBytes()).isEqualTo(input);
    }

    private static List<FlowElement> flowElements(Scope scope) {
        return Stream
            .concat(
                scope.flowNodes().stream().map(FlowElement.class::cast),
                scope.sequenceFlows().stream().map(FlowElement.class::cast)
            )
            .toList();
    }
}
