package io.github.saltanovas.bpmnfmt.layout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Box;
import io.github.saltanovas.bpmnfmt.model.DiagramGeometry.Point;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BpmnLayoutTest {
    /** Start, a task and an end, drawn badly: shapes out of line and the task too small. */
    private static final String LINEAR = """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" \
        xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" \
        xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" \
        xmlns:di="http://www.omg.org/spec/DD/20100524/DI" id="Definitions" \
        targetNamespace="http://bpmn.io/schema/bpmn">
          <bpmn:process id="Process" isExecutable="true">
            <bpmn:startEvent id="Start" name="Order received">
              <bpmn:outgoing>Flow_1</bpmn:outgoing>
            </bpmn:startEvent>
            <bpmn:task id="Task" name="Ship">
              <bpmn:incoming>Flow_1</bpmn:incoming>
              <bpmn:outgoing>Flow_2</bpmn:outgoing>
            </bpmn:task>
            <bpmn:endEvent id="End">
              <bpmn:incoming>Flow_2</bpmn:incoming>
            </bpmn:endEvent>
            <bpmn:sequenceFlow id="Flow_1" name="go" sourceRef="Start" targetRef="Task" />
            <bpmn:sequenceFlow id="Flow_2" sourceRef="Task" targetRef="End" />
          </bpmn:process>
          <bpmndi:BPMNDiagram id="Diagram">
            <bpmndi:BPMNPlane id="Plane" bpmnElement="Process">
              <bpmndi:BPMNShape id="Start_di" bpmnElement="Start">
                <dc:Bounds x='152' y='100' width='36' height='36'/>
                <bpmndi:BPMNLabel>
                  <dc:Bounds x="130" y="143" width="80" height="14" />
                </bpmndi:BPMNLabel>
              </bpmndi:BPMNShape>
              <bpmndi:BPMNShape id="Task_di" bpmnElement="Task">
                <dc:Bounds x="300" y="200" width="60" height="40" />
              </bpmndi:BPMNShape>
              <bpmndi:BPMNShape id="End_di" bpmnElement="End">
                <dc:Bounds x="500" y="90" width="36" height="36" />
              </bpmndi:BPMNShape>
              <bpmndi:BPMNEdge id="Flow_1_di" bpmnElement="Flow_1">
                <di:waypoint x="188" y="118" />
                <di:waypoint x="300" y="220" />
                <bpmndi:BPMNLabel>
                  <dc:Bounds x="240" y="150" width="20" height="14" />
                </bpmndi:BPMNLabel>
              </bpmndi:BPMNEdge>
              <bpmndi:BPMNEdge id="Flow_2_di" bpmnElement="Flow_2">
                <di:waypoint x="360" y="220" />
                <di:waypoint x="430" y="220" />
                <di:waypoint x="500" y="108" />
              </bpmndi:BPMNEdge>
            </bpmndi:BPMNPlane>
          </bpmndi:BPMNDiagram>
        </bpmn:definitions>
        """;

    @Test
    void putsAStraightProcessInOneLineOnTheGrid() {
        BpmnDocument result = layout(LINEAR, LayoutOptions.defaults());

        assertThat(result.geometry().box("Start")).hasValue(new Box(152, 112, 36, 36));
        assertThat(result.geometry().box("Task")).hasValue(new Box(240, 90, 100, 80));
        assertThat(result.geometry().box("End")).hasValue(new Box(392, 112, 36, 36));
        assertThat(result.geometry().waypoints("Flow_1"))
            .containsExactly(new Point(188, 130), new Point(240, 130));
        assertThat(result.geometry().waypoints("Flow_2"))
            .containsExactly(new Point(340, 130), new Point(392, 130));
    }

    @Test
    void usesTheConfiguredSizesAndSpacing() {
        BpmnDocument result = layout(LINEAR, new LayoutOptions(80, 40, 120, 60, 50, 30, 1, 30));

        assertThat(result.geometry().box("Start")).hasValue(new Box(152, 105, 30, 30));
        assertThat(result.geometry().box("Task")).hasValue(new Box(262, 90, 120, 60));
        assertThat(result.geometry().box("End")).hasValue(new Box(462, 105, 30, 30));
    }

    @Test
    void changesOnlyTheValuesOfCoordinates() {
        String text = layout(LINEAR, LayoutOptions.defaults()).text();

        assertThat(text).contains("<dc:Bounds x='152' y='112' width='36' height='36'/>")
            .contains(
                "<di:waypoint x=\"340\" y=\"130\" />\n        <di:waypoint x=\"392\" y=\"130\" />"
            );
    }

    @Test
    void putsLabelsWhereCamundaModelerPutsThem() {
        String text = layout(LINEAR, LayoutOptions.defaults()).text();

        // Centred below the start event, 7 under it.
        assertThat(text).contains("<dc:Bounds x=\"130\" y=\"155\" width=\"80\" height=\"14\" />");
        // Centred above the middle of Flow_1, 7 over it.
        assertThat(text).contains("<dc:Bounds x=\"204\" y=\"109\" width=\"20\" height=\"14\" />");
    }

    @Test
    void keepsTheByteOrderMarkAndWindowsLineEndings() {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = LINEAR.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        System.arraycopy(body, 0, bytes, bom.length, body.length);

        byte[] result = new BpmnLayout(LayoutOptions.defaults()).layout(BpmnDocument.read(bytes))
            .document()
            .toBytes();

        assertThat(List.of(result[0], result[1], result[2]))
            .containsExactly(bom[0], bom[1], bom[2]);
        String text = new String(result, StandardCharsets.UTF_8);
        assertThat(text.replace("\r\n", "")).doesNotContain("\n");
    }

    @Test
    void reportsAnUnchangedDocumentAsUnchanged() {
        BpmnDocument once = layout(LINEAR, LayoutOptions.defaults());

        assertThat(new BpmnLayout(LayoutOptions.defaults()).layout(once).isChanged()).isFalse();
    }

    @Test
    void refusesADocumentWithoutADiagram() {
        String withoutDiagram = LINEAR
            .replaceAll("(?s)<bpmndi:BPMNDiagram.*</bpmndi:BPMNDiagram>", "");

        assertThatThrownBy(() -> layout(withoutDiagram, LayoutOptions.defaults()))
            .isInstanceOf(BpmnLayoutException.class)
            .hasMessage("The document has no diagram to lay out");
    }

    @Test
    void refusesATextAnnotation() {
        String annotated = LINEAR.replace(
            "  </bpmn:process>",
            "  <bpmn:textAnnotation id=\"Note\"><bpmn:text>Hi</bpmn:text></bpmn:textAnnotation>\n"
                + "  </bpmn:process>"
        )
            .replace(
                "    </bpmndi:BPMNPlane>",
                "  <bpmndi:BPMNShape id=\"Note_di\" bpmnElement=\"Note\">"
                    + "<dc:Bounds x=\"1\" y=\"1\" width=\"1\" height=\"1\" /></bpmndi:BPMNShape>\n"
                    + "    </bpmndi:BPMNPlane>"
            );

        assertThatThrownBy(() -> layout(annotated, LayoutOptions.defaults()))
            .isInstanceOf(BpmnLayoutException.class)
            .hasMessage("Laying out text annotations isn't supported yet: text annotation Note");
    }

    @Test
    void refusesACollapsedSubprocess() throws IOException {
        String collapsed = Files
            .readString(
                Fixtures.ROOT.resolve("subprocesses/embedded-subprocesses/input.bpmn"),
                StandardCharsets.UTF_8
            )
            .replace("bpmnElement=\"Sub\" isExpanded=\"true\"", "bpmnElement=\"Sub\"");

        assertThatThrownBy(() -> layout(collapsed, LayoutOptions.defaults()))
            .isInstanceOf(BpmnLayoutException.class)
            .hasMessageStartingWith("Laying out collapsed subprocesses isn't supported yet: ");
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        textBlock = """
            bpmnElement="Pool_Shop" isHorizontal="true" | bpmnElement="Pool_Shop" isHorizontal="false" | Laying out pools and lanes drawn top to bottom isn't supported yet: participant "Shop" (Pool_Shop)
            <bpmn:flowNodeRef>Task_Ship</bpmn:flowNodeRef> | '' | task "Ship" (Task_Ship) isn't in a lane; every shape in a pool with lanes must be in one
            <bpmn:flowNodeRef>Task_Check</bpmn:flowNodeRef> | <bpmn:flowNodeRef>Task_Check</bpmn:flowNodeRef><bpmn:flowNodeRef>Task_Ship</bpmn:flowNodeRef> | task "Ship" (Task_Ship) is in more than one lane
            <bpmn:flowNodeRef>End_Shop</bpmn:flowNodeRef> | <bpmn:flowNodeRef>End_Shop</bpmn:flowNodeRef><bpmn:childLaneSet id="Inner"><bpmn:lane id="Lane_Inner" /></bpmn:childLaneSet> | Laying out lanes inside lanes isn't supported yet: lane Lane_Warehouse
            '<bpmn:participant id="Pool_Customer" name="Customer" processRef="Process_Customer" />' | '<bpmn:participant id="Pool_Customer" name="Customer" />' | Laying out a process outside the pools isn't supported yet: process Process_Customer
            """
    )
    void refusesPoolsAndLanesItCannotLayOut(String from, String to, String message)
        throws IOException {
        String changed = Files
            .readString(
                Fixtures.ROOT.resolve("collaborations/lanes/input.bpmn"),
                StandardCharsets.UTF_8
            )
            .replace(from, to);

        assertThatThrownBy(() -> layout(changed, LayoutOptions.defaults()))
            .isInstanceOf(BpmnLayoutException.class)
            .hasMessage(message);
    }

    @Test
    void rejectsSettingsOutOfRange() {
        assertThatThrownBy(() -> new LayoutOptions(-1, 40, 100, 80, 50, 36, 10, 30))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("horizontalSpacing must be between 0 and 1000, was -1");
        assertThatThrownBy(() -> new LayoutOptions(50, 40, 100, 80, 0, 36, 10, 30))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("gatewaySize must be between 1 and 1000, was 0");
    }

    private static BpmnDocument layout(String xml, LayoutOptions options) {
        return new BpmnLayout(options)
            .layout(BpmnDocument.read(xml.getBytes(StandardCharsets.UTF_8)))
            .document();
    }
}
