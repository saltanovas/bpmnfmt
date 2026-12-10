package bpmnfmt.experiments;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.SequenceFlow;
import org.junit.jupiter.api.Test;
import org.xmlunit.builder.DiffBuilder;
import org.xmlunit.diff.ComparisonType;
import org.xmlunit.diff.DefaultNodeMatcher;
import org.xmlunit.diff.Diff;
import org.xmlunit.diff.Difference;
import org.xmlunit.diff.ElementSelectors;

class SourcePreservingReorderExperiment {

  @Test
  void reordersOnlyFlowElementsAndKeepsEverythingElseByteForByte() {
    for (String name : Fixtures.ALL) {
      String original = Fixtures.read(name);
      String formatted = SourcePreservingReorder.format(original);
      Fixtures.writeOutput("reorder", name, formatted);

      // Valid BPMN that Camunda can still read and validate.
      BpmnModelInstance model = parse(formatted);
      Bpmn.validateModel(model);

      // Same characters, only moved: no attribute, escaping or whitespace rewrite.
      assertThat(sorted(formatted)).as(name).isEqualTo(sorted(original));
      // Diagram interchange section untouched.
      assertThat(diagramSection(formatted)).isEqualTo(diagramSection(original));
      // Sequence flow declaration order unchanged.
      assertThat(sequenceFlowIds(model)).isEqualTo(sequenceFlowIds(parse(original)));

      // Structurally the documents differ only in child order (matched by id).
      Diff diff = DiffBuilder.compare(original).withTest(formatted)
          .withNodeMatcher(new DefaultNodeMatcher(
              ElementSelectors.byNameAndAttributes("id"), ElementSelectors.byName))
          .checkForSimilar().build();
      List<ComparisonType> kinds = new ArrayList<>();
      for (Difference difference : diff.getDifferences()) {
        kinds.add(difference.getComparison().getType());
      }
      assertThat(kinds).as(name).isSubsetOf(ComparisonType.CHILD_NODELIST_SEQUENCE);

      // Deterministic and idempotent.
      assertThat(SourcePreservingReorder.format(original)).isEqualTo(formatted);
      assertThat(SourcePreservingReorder.format(formatted)).isEqualTo(formatted);
    }
  }

  @Test
  void keepsCrlfLineEndingsNonAsciiTextAndByteOrderMark() {
    String original = "\uFEFF" + Fixtures.read("branching-convergence.bpmn")
        .replace("Task C", "Užduotis Č — 検査")
        .replace("\n", "\r\n");
    String formatted = SourcePreservingReorder.format(original);
    assertThat(formatted).startsWith("\uFEFF<?xml").contains("Užduotis Č — 検査");
    assertThat(formatted.replace("\r\n", "")).doesNotContain("\n");
    assertThat(sorted(formatted)).isEqualTo(sorted(original));
    assertThat(SourcePreservingReorder.format(formatted)).isEqualTo(formatted);
  }

  private static BpmnModelInstance parse(String xml) {
    return Bpmn.readModelFromStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
  }

  private static List<String> sequenceFlowIds(BpmnModelInstance model) {
    return model.getModelElementsByType(SequenceFlow.class).stream()
        .map(SequenceFlow::getId).toList();
  }

  private static String diagramSection(String xml) {
    return xml.substring(xml.indexOf("<bpmndi:BPMNDiagram"));
  }

  private static String sorted(String text) {
    char[] chars = text.toCharArray();
    java.util.Arrays.sort(chars);
    return new String(chars);
  }
}
