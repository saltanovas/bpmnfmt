package io.github.saltanovas.bpmnfmt.format;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class BpmnFormatterTest {
    private static final Pattern ID = Pattern.compile("<bpmn:(?!sequenceFlow)\\w+ id=\"([^\"]+)\"");

    @Test
    void ordersALinearProcessFromStartToEnd() {
        String result = format(process("""
                <bpmn:endEvent id="End" />
                <bpmn:task id="B" />
                <bpmn:startEvent id="Start" />
                <bpmn:task id="A" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="A" />
                <bpmn:sequenceFlow id="F2" sourceRef="A" targetRef="B" />
                <bpmn:sequenceFlow id="F3" sourceRef="B" targetRef="End" />
            """));

        assertThat(declared(result)).containsExactly("Process", "Start", "A", "B", "End");
    }

    @Test
    void putsStartEventsFirstAndEndEventsLast() {
        String result = format(process("""
                <bpmn:task id="A" />
                <bpmn:endEvent id="Early_End" />
                <bpmn:task id="B" />
                <bpmn:endEvent id="Late_End" />
                <bpmn:startEvent id="Start" />
                <bpmn:exclusiveGateway id="Gateway" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="Gateway" />
                <bpmn:sequenceFlow id="F2" sourceRef="Gateway" targetRef="Early_End" />
                <bpmn:sequenceFlow id="F3" sourceRef="Gateway" targetRef="A" />
                <bpmn:sequenceFlow id="F4" sourceRef="A" targetRef="B" />
                <bpmn:sequenceFlow id="F5" sourceRef="B" targetRef="Late_End" />
            """));

        assertThat(declared(result))
            .containsExactly("Process", "Start", "Gateway", "A", "B", "Early_End", "Late_End");
    }

    @Test
    void keepsSequenceFlowsInTheirOriginalOrderAfterTheFlowNodes() {
        String result = format(process("""
                <bpmn:sequenceFlow id="F_Second" sourceRef="Gateway" targetRef="B" />
                <bpmn:task id="B" />
                <bpmn:sequenceFlow id="F_First" sourceRef="Gateway" targetRef="A" />
                <bpmn:exclusiveGateway id="Gateway" />
                <bpmn:sequenceFlow id="F_Start" sourceRef="Start" targetRef="Gateway" />
                <bpmn:task id="A" />
                <bpmn:startEvent id="Start" />
            """));

        assertThat(result.indexOf("F_Second")).isLessThan(result.indexOf("F_First"));
        assertThat(result.indexOf("F_First")).isLessThan(result.indexOf("F_Start"));
        assertThat(result.indexOf("id=\"Start\"")).isLessThan(result.indexOf("F_Second"));
    }

    @Test
    void movesACommentLineTogetherWithTheElementBelowIt() {
        String result = format(process("""
                <bpmn:task id="A" /> <!-- stays with A -->
                <!-- about the start -->
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="A" />
            """));

        assertThat(result).contains("""
                <!-- about the start -->
                <bpmn:startEvent id="Start" />
                <bpmn:task id="A" /> <!-- stays with A -->
            """);
    }

    @Test
    void reordersNestedSubprocessesToo() {
        String result = format(process("""
                <bpmn:endEvent id="End" />
                <bpmn:subProcess id="Sub">
                  <bpmn:endEvent id="Sub_End" />
                  <bpmn:startEvent id="Sub_Start" />
                  <bpmn:sequenceFlow id="S1" sourceRef="Sub_Start" targetRef="Sub_End" />
                </bpmn:subProcess>
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="Sub" />
                <bpmn:sequenceFlow id="F2" sourceRef="Sub" targetRef="End" />
            """));

        assertThat(declared(result))
            .containsExactly("Process", "Start", "Sub", "Sub_Start", "Sub_End", "End");
    }

    @Test
    void reIndentsElementsButNeverText() {
        String script = "\n      if(x){\n\t  y()\n         }\n";
        String result = format(process("""
                <bpmn:startEvent id="Start" />


                    <bpmn:scriptTask id="Script" scriptFormat="groovy">
              <bpmn:documentation>  keep   my spacing  </bpmn:documentation>
                   <bpmn:script>%s</bpmn:script>
                </bpmn:scriptTask>
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="Script" />
            """.formatted(script)));

        assertThat(result).contains("""
                <bpmn:startEvent id="Start" />
                <bpmn:scriptTask id="Script" scriptFormat="groovy">
                  <bpmn:documentation>  keep   my spacing  </bpmn:documentation>
                  <bpmn:script>%s</bpmn:script>
                </bpmn:scriptTask>
            """.formatted(script));
    }

    @Test
    void usesTheConfiguredIndentation() {
        String result = format(process("<bpmn:startEvent id=\"Start\" />\n"), new FormatOptions(4));

        assertThat(result).contains(
            "\n    <bpmn:process id=\"Process\">\n        <bpmn:startEvent id=\"Start\" />\n    </bpmn:process>"
        );
    }

    @Test
    void keepsTheByteOrderMarkAndLineEndings() {
        String crlf = process("""
                <bpmn:task id="A" />
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="A" />
            """).replace("\n", "\r\n");
        byte[] body = crlf.getBytes(StandardCharsets.UTF_8);
        byte[] input = new byte[body.length + 3];
        input[0] = (byte) 0xEF;
        input[1] = (byte) 0xBB;
        input[2] = (byte) 0xBF;
        System.arraycopy(body, 0, input, 3, body.length);

        byte[] output = BpmnFormatter.format(BpmnDocument.read(input), FormatOptions.defaults())
            .document()
            .toBytes();

        assertThat(output).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
        String text = new String(output, 3, output.length - 3, StandardCharsets.UTF_8);
        assertThat(text.replace("\r\n", "")).doesNotContain("\n").doesNotContain("\r");
        assertThat(declared(text)).containsExactly("Process", "Start", "A");
    }

    @Test
    void reportsWhetherAnythingChanged() {
        FormatResult first = BpmnFormatter.format(
            BpmnDocument
                .read(bytes(process("<bpmn:task id=\"A\" />\n<bpmn:startEvent id=\"Start\" />\n"))),
            FormatOptions.defaults()
        );
        FormatResult second = BpmnFormatter.format(first.document(), FormatOptions.defaults());

        assertThat(first.changed()).isTrue();
        assertThat(second.changed()).isFalse();
        assertThat(first.warnings()).isEmpty();
    }

    @Test
    void leavesAScopeWithAnAdHocSubprocessInItsOrderAndSaysWhy() {
        String input = process("""
                <bpmn:task id="B" />
                <bpmn:adHocSubProcess id="AdHoc">
                  <bpmn:task id="X" />
                </bpmn:adHocSubProcess>
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="B" />
            """);

        FormatResult result = BpmnFormatter
            .format(BpmnDocument.read(bytes(input)), FormatOptions.defaults());

        assertThat(result.changed()).isFalse();
        assertThat(result.warnings()).singleElement().asString().contains("Process", "ad-hoc");
    }

    @Test
    void rejectsIndentationOutOfRange() {
        assertThatThrownBy(() -> new FormatOptions(-1))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FormatOptions(9)).isInstanceOf(IllegalArgumentException.class);
    }

    /** A document with one process whose content is {@code body}, indented by four spaces. */
    static String process(String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<bpmn:definitions xmlns:bpmn=\"http://www.omg.org/spec/BPMN/20100524/MODEL\""
            + " id=\"D\" targetNamespace=\"http://example.org\">\n"
            + "  <bpmn:process id=\"Process\">\n" + body + "  </bpmn:process>\n"
            + "</bpmn:definitions>\n";
    }

    private static String format(String xml) {
        return format(xml, FormatOptions.defaults());
    }

    private static String format(String xml, FormatOptions options) {
        return BpmnFormatter.format(BpmnDocument.read(bytes(xml)), options).document().text();
    }

    private static byte[] bytes(String xml) {
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    /** Ids of processes and flow nodes, in the order they are declared. */
    private static List<String> declared(String xml) {
        List<String> ids = new ArrayList<>();
        Matcher matcher = ID.matcher(xml);
        while (matcher.find()) {
            ids.add(matcher.group(1));
        }
        return ids;
    }
}
