package io.github.saltanovas.bpmnfmt.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingTest {
    @Test
    void aMissingSettingStopsTheBuildAndSaysWhatToSet(@TempDir Path classes) {
        List<String> errors = ErrorProneRun.errors(
            ConditionPerLine.class,
            List.of(),
            "Example",
            "class Example { boolean is(boolean a, boolean b) { return a && b; } }",
            classes
        );

        assertThat(errors).singleElement()
            .asString()
            .contains("Set -XepOpt:ConditionPerLine:MaxOnOneLine in the root pom.xml");
    }
}
