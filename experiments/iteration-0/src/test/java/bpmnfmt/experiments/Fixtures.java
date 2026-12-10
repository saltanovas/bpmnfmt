package bpmnfmt.experiments;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class Fixtures {

  static final List<String> ALL = List.of(
      "branching-convergence.bpmn",
      "loops-subprocess-boundary.bpmn",
      "embedded-scripts.bpmn",
      "collaboration-lanes.bpmn");

  private Fixtures() {}

  static String read(String name) {
    try (var in = Fixtures.class.getResourceAsStream("/fixtures/" + name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Writes experiment output below target/ so results can be inspected by hand. */
  static Path writeOutput(String directory, String name, String content) {
    try {
      Path dir = Path.of("target", "experiment-output", directory);
      Files.createDirectories(dir);
      return Files.writeString(dir.resolve(name), content, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
