package io.github.saltanovas.bpmnfmt.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Compiles small classes with Error Prone and looks at what it reports. */
class EnumSwitchDefaultTest {
    private static final int MAX_CONSTANTS = 3;

    @TempDir
    private Path classes;

    @ParameterizedTest
    @ValueSource(
        strings = {"switch (value) { case C1: break; default: break; }",
            "switch (value) { case C1 -> {} default -> {} }", "int i = switch (value) { case C1 -> 1; default -> 2; };",
            "int i = switch (value) { case C1 -> 1; case null, default -> 2; };",}
    )
    void refusesDefaultForASmallEnum(String statement) {
        assertThat(compile(MAX_CONSTANTS, statement)).singleElement()
            .asString()
            .contains("[EnumSwitchDefault] Value has only 3 constants: list them all");
    }

    @Test
    void allowsDefaultForABigEnum() {
        String statement = "int i = switch (value) { case C1 -> 1; default -> 2; };";

        assertThat(compile(MAX_CONSTANTS + 1, statement)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
        strings = {"int i = switch (value) { case C1 -> 1; case C2 -> 2; };",
            "int i = switch (value.name()) { case \"C1\" -> 1; default -> 2; };",
            "switch (value.ordinal()) { case 1 -> {} default -> {} }",}
    )
    void allowsListingEveryConstantAndDefaultForOtherTypes(String statement) {
        assertThat(compile(2, statement)).isEmpty();
    }

    /** The errors for a method with this statement, where {@code value} is an enum with constants C1, C2 and so on. */
    private List<String> compile(int constants, String statement) {
        String names = IntStream.rangeClosed(1, constants).mapToObj(i -> "C" + i).collect(Collectors.joining(", "));
        return ErrorProneRun.errors(
            EnumSwitchDefault.class,
            List.of("-XepOpt:" + EnumSwitchDefault.MAX_CONSTANTS + "=" + MAX_CONSTANTS),
            "Example",
            "class Example { enum Value { " + names + " } void example(Value value) { " + statement + " } }",
            classes
        );
    }
}
