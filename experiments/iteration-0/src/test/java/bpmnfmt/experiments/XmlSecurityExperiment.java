package bpmnfmt.experiments;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Untrusted input must not read local files or expand entity bombs. */
class XmlSecurityExperiment {

  private static String withDoctype(String doctype, String name) {
    return Fixtures.read("branching-convergence.bpmn")
        .replace("<bpmn:definitions ", doctype + "\n<bpmn:definitions ")
        .replace("name=\"Task A\"", "name=\"" + name + "\"");
  }

  @Test
  void externalEntitiesAreNotResolved(@TempDir Path temp) throws Exception {
    Path secret = Files.writeString(temp.resolve("secret.txt"), "TOP-SECRET");
    String xml = withDoctype(
        "<!DOCTYPE bpmn:definitions [<!ENTITY xxe SYSTEM \"" + secret.toUri() + "\">]>", "&xxe;");

    assertThatThrownBy(() -> Bpmn.readModelFromStream(
        new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))))
        .as("Camunda BPMN Model API")
        .hasStackTraceContaining("DOCTYPE");
    assertThatThrownBy(() -> SourceTree.parse(xml)).as("Woodstox with DTD support disabled")
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void internalEntityExpansionIsRejected() {
    String xml = withDoctype("<!DOCTYPE bpmn:definitions [<!ENTITY a \"aaaaaaaaaa\">"
        + "<!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]>", "&b;");
    assertThatThrownBy(() -> Bpmn.readModelFromStream(
        new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))))
        .hasStackTraceContaining("DOCTYPE");
  }
}
