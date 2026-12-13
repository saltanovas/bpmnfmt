package io.github.saltanovas.bpmnfmt.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ExplanationTest {
    @ParameterizedTest
    @CsvSource(
        {"task, Task", "userTask, User task", "intermediateCatchEvent, Intermediate catch event",
            "subProcess, Subprocess", "eventSubProcess, Event subprocess",
            "adHocSubProcess, Ad hoc subprocess"}
    )
    void writesTypesAsWords(String type, String words) {
        assertThat(Explanation.words(type)).isEqualTo(words);
    }
}
