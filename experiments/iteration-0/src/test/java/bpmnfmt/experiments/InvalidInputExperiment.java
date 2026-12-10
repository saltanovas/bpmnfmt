package bpmnfmt.experiments;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.junit.jupiter.api.Test;

/**
 * Camunda rejects whole documents on schema or reference errors. Formatting can refuse such
 * input safely, but a linter that reports broken references needs its own lenient reading.
 */
class InvalidInputExperiment {

  private static void read(String xml) {
    Bpmn.readModelFromStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  void unresolvedSequenceFlowReferenceRejectsTheDocument() {
    String xml = Fixtures.read("branching-convergence.bpmn")
        .replace("sourceRef=\"Task_C\" targetRef=\"Task_D\"", "sourceRef=\"Task_C\" targetRef=\"Missing\"");
    assertThatThrownBy(() -> read(xml)).hasStackTraceContaining("Missing");
  }

  @Test
  void schemaViolationRejectsTheDocument() {
    String xml = Fixtures.read("branching-convergence.bpmn")
        .replace("<bpmn:task id=\"Task_C\" name=\"Task C\">", "<bpmn:task id=\"Task_C\" name=\"Task C\" bogus=\"1\">");
    assertThatThrownBy(() -> read(xml)).hasStackTraceContaining("bogus");
  }
}
