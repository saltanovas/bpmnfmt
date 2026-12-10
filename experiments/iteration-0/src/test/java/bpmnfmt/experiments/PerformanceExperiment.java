package bpmnfmt.experiments;

import org.junit.jupiter.api.Test;

/**
 * Rough in-process timings on synthetic documents (warm JVM, single run after warm-up). JVM
 * startup is measured separately in the findings document.
 */
class PerformanceExperiment {

  /**
   * Each segment: exclusive split into three branches of two tasks, then a join. Generated as
   * text because Camunda's fluent builder is quadratic (every setId scans the whole document).
   */
  static String syntheticProcess(int segments) {
    StringBuilder nodes = new StringBuilder();
    StringBuilder flows = new StringBuilder();
    StringBuilder shapes = new StringBuilder();
    StringBuilder edges = new StringBuilder();
    int[] flowCounter = {0};
    java.util.function.BiConsumer<String, String> flow = (from, to) -> {
      String id = "f" + flowCounter[0]++;
      flows.append("    <bpmn:sequenceFlow id=\"").append(id).append("\" sourceRef=\"").append(from)
          .append("\" targetRef=\"").append(to).append("\" />\n");
      edges.append("      <bpmndi:BPMNEdge id=\"").append(id).append("_di\" bpmnElement=\"").append(id)
          .append("\">\n        <di:waypoint x=\"0\" y=\"0\" />\n        <di:waypoint x=\"1\" y=\"0\" />\n")
          .append("      </bpmndi:BPMNEdge>\n");
    };
    java.util.function.BiConsumer<String, String> node = (type, id) -> {
      nodes.append("    <bpmn:").append(type).append(" id=\"").append(id).append("\" />\n");
      shapes.append("      <bpmndi:BPMNShape id=\"").append(id).append("_di\" bpmnElement=\"")
          .append(id).append("\">\n        <dc:Bounds x=\"0\" y=\"0\" width=\"10\" height=\"10\" />\n")
          .append("      </bpmndi:BPMNShape>\n");
    };
    node.accept("startEvent", "start");
    String previous = "start";
    for (int s = 0; s < segments; s++) {
      String split = "split" + s;
      String join = "join" + s;
      node.accept("exclusiveGateway", split);
      node.accept("exclusiveGateway", join);
      flow.accept(previous, split);
      for (String branch : new String[] {"a", "c", "e"}) {
        node.accept("userTask", branch + s);
        node.accept("userTask", branch + "x" + s);
        flow.accept(split, branch + s);
        flow.accept(branch + s, branch + "x" + s);
        flow.accept(branch + "x" + s, join);
      }
      previous = join;
    }
    node.accept("endEvent", "end");
    flow.accept(previous, "end");
    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" \
        xmlns:bpmndi="http://www.omg.org/spec/BPMN/20100524/DI" \
        xmlns:dc="http://www.omg.org/spec/DD/20100524/DC" \
        xmlns:di="http://www.omg.org/spec/DD/20100524/DI" id="Definitions_Synthetic" \
        targetNamespace="http://bpmn.io/schema/bpmn">
          <bpmn:process id="Synthetic" isExecutable="true">
        """ + nodes + flows + """
          </bpmn:process>
          <bpmndi:BPMNDiagram id="Diagram">
            <bpmndi:BPMNPlane id="Plane" bpmnElement="Synthetic">
        """ + shapes + edges + """
            </bpmndi:BPMNPlane>
          </bpmndi:BPMNDiagram>
        </bpmn:definitions>
        """;
  }

  @Test
  void timings() {
    for (int segments : new int[] {5, 5, 50, 250, 1000}) {
      String xml = syntheticProcess(segments);
      long t0 = System.nanoTime();
      String reordered = SourcePreservingReorder.format(xml);
      long t1 = System.nanoTime();
      ElkLayout.Result layout = ElkLayout.layout(reordered);
      long t2 = System.nanoTime();
      DiagramWriter.apply(reordered, layout);
      long t3 = System.nanoTime();
      System.out.printf("nodes=%d bytes=%d reorder(parse+graph+rewrite)=%d ms "
              + "layout(parse+ELK)=%d ms (ELK alone %d ms) diWrite=%d ms%n",
          layout.shapes().size(), xml.length(), (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, ElkLayout.lastElkMillis,
          (t3 - t2) / 1_000_000);
    }
  }
}
