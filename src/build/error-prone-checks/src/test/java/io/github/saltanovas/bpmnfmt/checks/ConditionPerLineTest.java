package io.github.saltanovas.bpmnfmt.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConditionPerLineTest {
    @TempDir
    private Path classes;

    @ParameterizedTest
    @ValueSource(
        strings = {
            "a && b && c",
            "a || b || c",
            "a\n&& b && c",
            "a && b\n&& c",
            "a && (b || c) && d",
            "a && (b || c || d)",
            "Boolean.valueOf(\na) && b\n&& c",
        }
    )
    void refusesThreeConditionsThatShareALine(String condition) {
        assertThat(compile(condition)).singleElement()
            .asString()
            .contains("[ConditionPerLine] Put each of these 3 conditions on its own line");
    }

    @ParameterizedTest
    @ValueSource(strings = {"a && b", "a\n&& b\n&& c", "a && (b || c)", "(a && b) || (c && d)", "a & b & c"})
    void allowsTwoConditionsOnALineAndMoreOnTheirOwn(String condition) {
        assertThat(compile(condition)).isEmpty();
    }

    private List<String> compile(String condition) {
        return ErrorProneRun.errors(
            ConditionPerLine.class,
            "class Example { boolean is(boolean a, boolean b, boolean c, boolean d) { return " + condition + "; } }",
            classes
        );
    }
}
