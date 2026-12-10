package bpmnfmt.experiments;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.FlowNode;
import org.junit.jupiter.api.Test;

class DeclarationOrderingExperiment {

  static Map<String, List<String>> orderByScope(String source) {
    BpmnModelInstance model = Bpmn.readModelFromStream(
        new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    Map<String, List<String>> result = new LinkedHashMap<>();
    for (ScopeGraph scope : ScopeGraph.allScopes(model)) {
      List<String> order = new DeclarationOrdering(scope).order().stream()
          .map(FlowNode::getId).toList();
      assertThat(order).doesNotHaveDuplicates().hasSize(scope.graph().vertexSet().size());
      result.put(scope.scope().getId(), order);
    }
    return result;
  }

  @Test
  void branchesBeforeSharedContinuation() {
    assertThat(orderByScope(Fixtures.read("branching-convergence.bpmn")).get("Process_Branching"))
        .containsExactly("Start", "Gateway", "Task_A", "Task_B", "Task_C", "Task_D", "End");
  }

  @Test
  void loopsBoundaryEventsSubprocessesAndMultipleStarts() {
    Map<String, List<String>> order = orderByScope(Fixtures.read("loops-subprocess-boundary.bpmn"));
    order.forEach((scope, ids) -> System.out.println(scope + " -> " + ids));
    assertThat(order.get("Process_Loops")).containsExactly(
        "Start_None", "Start_Message", "Task_Validate", "Gw_Valid", "Task_Fix", "Sub_Fulfil",
        "Boundary_Timeout", "Task_Escalate", "Task_Retry", "EventSub_Cancel",
        "End_Escalated", "End_Ok");
    assertThat(order.get("Sub_Fulfil")).containsExactly("Sub_Start", "Task_Script", "Sub_End");
    assertThat(order.get("EventSub_Cancel"))
        .containsExactly("Start_Cancel", "Task_Notify", "End_Cancelled");
  }

  @Test
  void eachProcessOfACollaborationIsOrderedSeparately() {
    Map<String, List<String>> order = orderByScope(Fixtures.read("collaboration-lanes.bpmn"));
    assertThat(order.get("Process_Customer"))
        .containsExactly("Start_Customer", "Task_Order", "End_Customer");
    assertThat(order.get("Process_Shop"))
        .containsExactly("Start_Shop", "Task_Check", "Task_Ship", "End_Shop");
  }
}
