package io.github.saltanovas.bpmnfmt.format;

import static io.github.saltanovas.bpmnfmt.format.BpmnFormatterTest.process;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The safety check accepts only the changes formatting is allowed to make. */
class FormatCheckTest {
    private static final String ORIGINAL = process("""
            <!-- note -->
            <bpmn:task id="A" name="A &amp; B" />
            <bpmn:startEvent id="Start" />
            <bpmn:scriptTask id="Script" scriptFormat="groovy">
              <bpmn:script>x = 1</bpmn:script>
            </bpmn:scriptTask>
            <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="A" />
            <bpmn:sequenceFlow id="F2" sourceRef="A" targetRef="Script" />
        """);

    @Test
    void acceptsMovedFlowNodesAndComments() {
        String moved = ORIGINAL.replace("    <!-- note -->\n", "")
            .replace(
                "    <bpmn:startEvent id=\"Start\" />\n",
                "    <bpmn:startEvent id=\"Start\" />\n    <!-- note -->\n"
            );
        String reordered = moved.replace("    <bpmn:task id=\"A\" name=\"A &amp; B\" />\n", "")
            .replace(
                "    <bpmn:sequenceFlow id=\"F1\"",
                "    <bpmn:task id=\"A\" name=\"A &amp; B\" />\n    <bpmn:sequenceFlow id=\"F1\""
            );

        assertThatCode(() -> FormatCheck.verify(ORIGINAL, reordered)).doesNotThrowAnyException();
    }

    @Test
    void acceptsChangedWhitespaceBetweenElements() {
        String reindented = ORIGINAL.replace("\n    <bpmn:", "\n\n\t<bpmn:");

        assertThatCode(() -> FormatCheck.verify(ORIGINAL, reindented)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        delimiter = '|',
        value = {
            "changed sequence flow ends | F1\" sourceRef=\"Start\" targetRef=\"A\" | F1\" sourceRef=\"A\" targetRef=\"Script\"",
            "changed attribute | name=\"A &amp; B\" | name=\"A and B\"",
            "changed script | x = 1 | x  =  1", "changed comment | <!-- note --> | <!-- other -->",
            "changed element | bpmn:task id=\"A\" | bpmn:userTask id=\"A\"",
            "added attribute | id=\"Start\" | id=\"Start\" name=\"Begin\"",
            "changed space in text | <bpmn:script>x = 1 | <bpmn:script> x = 1"}
    )
    void refusesAnyOtherChange(String change, String from, String to) {
        String tampered = ORIGINAL.replace(from, to);

        assertThatThrownBy(() -> FormatCheck.verify(ORIGINAL, tampered)).as(change)
            .isInstanceOf(BpmnFormatException.class);
    }

    @Test
    void refusesReorderedSequenceFlows() {
        String f1 = "    <bpmn:sequenceFlow id=\"F1\" sourceRef=\"Start\" targetRef=\"A\" />\n";
        String reordered = ORIGINAL.replace(f1, "")
            .replace("  </bpmn:process>", f1 + "  </bpmn:process>");

        assertThatThrownBy(() -> FormatCheck.verify(ORIGINAL, reordered))
            .isInstanceOf(BpmnFormatException.class);
    }

    @Test
    void refusesAFlowNodeMovedOutOfItsScope() {
        String withSub = process("""
                <bpmn:subProcess id="Sub">
                  <bpmn:task id="Inner" />
                </bpmn:subProcess>
                <bpmn:task id="Outer" />
            """);
        String moved = withSub.replace("      <bpmn:task id=\"Inner\" />\n", "")
            .replace(
                "    <bpmn:task id=\"Outer\" />\n",
                "    <bpmn:task id=\"Outer\" />\n    <bpmn:task id=\"Inner\" />\n"
            );

        assertThatThrownBy(() -> FormatCheck.verify(withSub, moved))
            .isInstanceOf(BpmnFormatException.class);
    }

    @Test
    void acceptsReorderedDiagramShapesButNotChangedOnes() {
        String plane = """
            <bpmndi:BPMNPlane xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" id="P">
              <bpmndi:BPMNShape id="B_di" bpmnElement="B" />
              <bpmndi:BPMNShape id="A_di" bpmnElement="A" />
            </bpmndi:BPMNPlane>
            """;
        String swapped = plane.replace("<bpmndi:BPMNShape id=\"B_di\" bpmnElement=\"B\" />", "TMP")
            .replace(
                "<bpmndi:BPMNShape id=\"A_di\" bpmnElement=\"A\" />",
                "<bpmndi:BPMNShape id=\"B_di\" bpmnElement=\"B\" />"
            )
            .replace("TMP", "<bpmndi:BPMNShape id=\"A_di\" bpmnElement=\"A\" />");

        assertThatCode(() -> FormatCheck.verify(plane, swapped)).doesNotThrowAnyException();
        assertThatThrownBy(
            () -> FormatCheck
                .verify(plane, swapped.replace("bpmnElement=\"A\"", "bpmnElement=\"C\""))
        ).isInstanceOf(BpmnFormatException.class);
    }

    @Test
    void treatsOnlyXmlWhitespaceAsWhitespace() {
        // U+3000 is a space in Chinese and Japanese text, not XML whitespace: removing it is a
        // change.
        String original = "<a>\n  <b/>\u3000\n</a>";
        String result = "<a>\n  <b/>\n</a>";

        assertThatThrownBy(() -> FormatCheck.verify(original, result))
            .isInstanceOf(BpmnFormatException.class);
    }
}
