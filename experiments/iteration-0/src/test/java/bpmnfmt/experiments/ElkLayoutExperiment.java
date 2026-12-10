package bpmnfmt.experiments;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.junit.jupiter.api.Test;

class ElkLayoutExperiment {

  private static final List<String> SINGLE_PROCESS_FIXTURES = List.of(
      "branching-convergence.bpmn", "loops-subprocess-boundary.bpmn", "embedded-scripts.bpmn");

  @Test
  void producesOrthogonalNonOverlappingStableLayouts() {
    for (String name : SINGLE_PROCESS_FIXTURES) {
      String original = Fixtures.read(name);
      long started = System.nanoTime();
      ElkLayout.Result result = ElkLayout.layout(original);
      long elapsedMs = (System.nanoTime() - started) / 1_000_000;
      String laidOut = DiagramWriter.apply(original, result);
      Fixtures.writeOutput("layout", name, laidOut);
      System.out.printf("%s: %d shapes, %d edges, %d ms (includes parse)%n",
          name, result.shapes().size(), result.edges().size(), elapsedMs);

      Bpmn.validateModel(Bpmn.readModelFromStream(
          new ByteArrayInputStream(laidOut.getBytes(StandardCharsets.UTF_8))));
      assertOrthogonal(name, result);
      assertNoOverlaps(name, result, name.startsWith("loops")
          ? Set.of("Sub_Fulfil", "EventSub_Cancel", "Boundary_Timeout") : Set.of());
      // Process XML outside the diagram is untouched.
      assertThat(laidOut.substring(0, laidOut.indexOf("<bpmndi:")))
          .isEqualTo(original.substring(0, original.indexOf("<bpmndi:")));

      // Deterministic, idempotent and independent of XML declaration order.
      assertThat(ElkLayout.layout(original)).isEqualTo(result);
      assertThat(DiagramWriter.apply(laidOut, ElkLayout.layout(laidOut))).isEqualTo(laidOut);
      String reordered = SourcePreservingReorder.format(original);
      assertThat(ElkLayout.layout(reordered)).isEqualTo(result);
    }
  }

  private static void assertOrthogonal(String name, ElkLayout.Result result) {
    result.edges().forEach((id, points) -> {
      for (int i = 1; i < points.size(); i++) {
        ElkLayout.Point a = points.get(i - 1);
        ElkLayout.Point b = points.get(i);
        assertThat(Math.abs(a.x() - b.x()) < 0.5 || Math.abs(a.y() - b.y()) < 0.5)
            .as("%s: segment %d of %s is orthogonal", name, i, id).isTrue();
      }
    });
  }

  /** Containers and boundary events legitimately overlap the shapes they contain or touch. */
  private static void assertNoOverlaps(String name, ElkLayout.Result result, Set<String> skip) {
    List<Map.Entry<String, ElkLayout.Bounds>> shapes = result.shapes().entrySet().stream()
        .filter(entry -> !skip.contains(entry.getKey())).toList();
    for (int i = 0; i < shapes.size(); i++) {
      for (int j = i + 1; j < shapes.size(); j++) {
        ElkLayout.Bounds a = shapes.get(i).getValue();
        ElkLayout.Bounds b = shapes.get(j).getValue();
        boolean overlap = a.x() < b.x() + b.width() && b.x() < a.x() + a.width()
            && a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
        assertThat(overlap).as("%s: %s overlaps %s", name, shapes.get(i).getKey(),
            shapes.get(j).getKey()).isFalse();
      }
    }
  }
}
