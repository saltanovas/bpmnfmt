package io.github.saltanovas.bpmnfmt.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.operaton.bpm.model.bpmn.instance.ScriptTask;

/**
 * Reading never alters embedded scripts: not their whitespace, escaping, CDATA sections or invalid
 * syntax. Scripts are never executed or parsed as code.
 */
class EmbeddedScriptPreservationTest {

    private static final String FIXTURE = "embedded-groovy/listeners-and-script-tasks";

    @Test
    void documentWithScriptsIsWrittenBackByteForByte() {
        assertThat(Fixtures.read(FIXTURE).toBytes()).isEqualTo(Fixtures.bytes(FIXTURE));
    }

    @Test
    void scriptTaskSourceKeepsItsEscapingAndTheModelSeesTheDecodedScript() {
        BpmnDocument document = Fixtures.read(FIXTURE);
        ScriptTask task = document.element("Task_Strings", ScriptTask.class).orElseThrow();

        String source = document.span("Task_Strings").orElseThrow().of(document.text());
        assertThat(source).contains("// comment with &lt;xml&gt; inside")
            .contains("greeting.size() &gt;= 3 || block.contains(\"x\")");
        assertThat(task.getScript().getTextContent()).contains("// comment with <xml> inside")
            .contains("greeting.size() >= 3 || block.contains(\"x\")");
    }

    @Test
    void listenerScriptsInCdataAndInvalidScriptsAreKeptVerbatim() {
        BpmnDocument document = Fixtures.read(FIXTURE);
        String listeners = document.span("Task_Listeners").orElseThrow().of(document.text());
        String invalid = document.span("Task_Invalid").orElseThrow().of(document.text());

        assertThat(listeners)
            .contains(
                "<![CDATA[if (task.priority > 50 && task.assignee == null) "
                    + "{ task.setAssignee(\"lead\") }]]>"
            )
            .contains("if(\"Activate\".equals(execution.getVariable(\"itemAction\"))){");
        assertThat(invalid).contains("<bpmn:script>if (x { println \"unbalanced\"</bpmn:script>");
    }
}
