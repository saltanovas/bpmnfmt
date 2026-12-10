package bpmnfmt.experiments;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.FlowNode;

/**
 * Runs the Java ordering prototype over the 28 fixtures of the Python bpmn-formatter and
 * compares with its expected orders, to size the gap a port has to close.
 */
class PythonParityExperiment {

  @Test
  void compareWithPythonExpectedOrders() throws IOException {
    Map<String, Map<String, List<String>>> expected = readExpected();
    int passed = 0;
    List<String> report = new ArrayList<>();
    for (var fixture : expected.entrySet()) {
      byte[] raw;
      try (InputStream in = getClass().getResourceAsStream(
          "/python-fixtures/" + fixture.getKey() + ".bpmn")) {
        raw = in.readAllBytes();
      }
      Map<String, List<String>> actual = new LinkedHashMap<>();
      try {
        BpmnModelInstance model = Bpmn.readModelFromStream(new ByteArrayInputStream(raw));
        for (ScopeGraph scope : ScopeGraph.allScopes(model)) {
          actual.put(scope.scope().getId(), new DeclarationOrdering(scope).order().stream()
              .map(FlowNode::getId).toList());
        }
      } catch (RuntimeException e) {
        report.add(fixture.getKey() + ": REJECTED " + rootMessage(e));
        continue;
      }
      List<String> mismatches = new ArrayList<>();
      fixture.getValue().forEach((scope, order) -> {
        if (!order.equals(actual.get(scope))) {
          mismatches.add(scope + "\n      expected " + order + "\n      actual   " + actual.get(scope));
        }
      });
      if (mismatches.isEmpty()) {
        passed++;
      } else {
        report.add(fixture.getKey() + ": " + String.join("\n    ", mismatches));
      }
    }
    System.out.println("PARITY " + passed + "/" + expected.size());
    report.forEach(line -> System.out.println("  " + line));
  }

  private static String rootMessage(Throwable e) {
    while (e.getCause() != null) {
      e = e.getCause();
    }
    return e.getClass().getSimpleName() + ": " + e.getMessage();
  }

  /** Tiny reader for the fixed shape {fixture: {scope: [ids]}} to avoid a JSON dependency. */
  private Map<String, Map<String, List<String>>> readExpected() throws IOException {
    String json;
    try (InputStream in = getClass().getResourceAsStream("/python-fixtures/expected.json")) {
      json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    Map<String, Map<String, List<String>>> result = new LinkedHashMap<>();
    Matcher fixtures = Pattern.compile("\"([^\"]+)\":\\s*\\{(.*?)\\}", Pattern.DOTALL).matcher(json);
    while (fixtures.find()) {
      Map<String, List<String>> scopes = new LinkedHashMap<>();
      Matcher scope = Pattern.compile("\"([^\"]+)\":\\s*\\[(.*?)\\]", Pattern.DOTALL)
          .matcher(fixtures.group(2));
      while (scope.find()) {
        List<String> ids = new ArrayList<>();
        Matcher id = Pattern.compile("\"([^\"]+)\"").matcher(scope.group(2));
        while (id.find()) {
          ids.add(id.group(1));
        }
        scopes.put(scope.group(1), ids);
      }
      result.put(fixtures.group(1), scopes);
    }
    return result;
  }
}
