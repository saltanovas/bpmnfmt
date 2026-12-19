package io.github.saltanovas.bpmnfmt.format;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import org.junit.jupiter.api.Test;

/** Diagram shapes and edges follow the order of the elements they draw. */
class DiagramOrderingTest {
    private static final BpmnFormatter FORMATTER = new BpmnFormatter(FormatOptions.defaults());
    private static final String HEADER = """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" \
        xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" \
        xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" \
        xmlns:di="http://www.omg.org/spec/DD/20100524/DI" id="D" targetNamespace="http://example.org">
          <bpmn:process id="Process">
            <bpmn:startEvent id="Start" />
            <bpmn:task id="A" />
            <bpmn:endEvent id="End" />
            <bpmn:sequenceFlow id="F1" sourceRef="Start" targetRef="A" />
            <bpmn:sequenceFlow id="F2" sourceRef="A" targetRef="End" />
          </bpmn:process>
          <bpmndi:BPMNDiagram id="Diagram">
            <bpmndi:BPMNPlane id="Plane" bpmnElement="Process">
        """;
    private static final String FOOTER = """
            </bpmndi:BPMNPlane>
          </bpmndi:BPMNDiagram>
        </bpmn:definitions>
        """;
    private static final String START = shape("Start", 100);
    private static final String A = shape("A", 200);
    private static final String END = shape("End", 300);
    private static final String F1 = """
              <bpmndi:BPMNEdge id="F1_di" bpmnElement="F1">
                <di:waypoint x="136" y="118" />
                <di:waypoint x="200" y="118" />
              </bpmndi:BPMNEdge>
        """;
    private static final String F2 = """
              <bpmndi:BPMNEdge id="F2_di" bpmnElement="F2">
                <di:waypoint x="236" y="118" />
                <di:waypoint x="300" y="118" />
              </bpmndi:BPMNEdge>
        """;

    @Test
    void sortsShapesAndEdgesInTheOrderOfTheirElements() {
        String output = format(HEADER + F2 + END + START + F1 + A + FOOTER);

        assertThat(output).isEqualTo(HEADER + START + A + END + F1 + F2 + FOOTER);
    }

    @Test
    void movesACommentWithTheShapeBelowIt() {
        String note = "      <!-- the task -->\n";

        String output = format(HEADER + note + A + START + END + F1 + F2 + FOOTER);

        assertThat(output).isEqualTo(HEADER + START + note + A + END + F1 + F2 + FOOTER);
    }

    @Test
    void leavesAPlaneWithAShapeForNoElementAsItIsAndSaysWhy() {
        String loose = """
                  <bpmndi:BPMNShape id="Loose_di">
                    <dc:Bounds x="0" y="0" width="10" height="10" />
                  </bpmndi:BPMNShape>
            """;
        String input = HEADER + END + loose + START + A + F1 + F2 + FOOTER;

        FormatResult result = FORMATTER.format(read(input));

        assertThat(text(result)).isEqualTo(input);
        assertThat(result.warnings()).singleElement().asString().contains("Diagram Process");
    }

    @Test
    void sortingTwiceChangesNothingMore() {
        String once = format(HEADER + END + F1 + A + F2 + START + FOOTER);

        assertThat(format(once)).isEqualTo(once);
    }

    private static String shape(String element, int x) {
        return String.format(Locale.ROOT, """
                  <bpmndi:BPMNShape id="%s_di" bpmnElement="%s">
                    <dc:Bounds x="%d" y="100" width="36" height="36" />
                  </bpmndi:BPMNShape>
            """, element, element, x);
    }

    private static String format(String input) {
        return text(FORMATTER.format(read(input)));
    }

    private static BpmnDocument read(String input) {
        return BpmnDocument.read(input.getBytes(StandardCharsets.UTF_8));
    }

    private static String text(FormatResult result) {
        return new String(result.document().toBytes(), StandardCharsets.UTF_8);
    }
}
