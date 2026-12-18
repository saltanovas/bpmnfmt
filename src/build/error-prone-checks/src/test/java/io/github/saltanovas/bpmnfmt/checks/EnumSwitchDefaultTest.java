package io.github.saltanovas.bpmnfmt.checks;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Compiles small classes with Error Prone and looks at what it reports. */
class EnumSwitchDefaultTest {
    @TempDir
    private Path classes;

    @ParameterizedTest
    @ValueSource(
        strings = {"switch (value) { case C1: break; default: break; }",
            "switch (value) { case C1 -> {} default -> {} }", "int i = switch (value) { case C1 -> 1; default -> 2; };",
            "int i = switch (value) { case C1 -> 1; case null, default -> 2; };",}
    )
    void refusesDefaultForASmallEnum(String statement) {
        assertThat(compile(EnumSwitchDefault.MAX_CONSTANTS, statement)).singleElement()
            .asString()
            .contains("[EnumSwitchDefault] Value has only 10 constants: list them all");
    }

    @Test
    void allowsDefaultForABigEnum() {
        String statement = "int i = switch (value) { case C1 -> 1; default -> 2; };";

        assertThat(compile(EnumSwitchDefault.MAX_CONSTANTS + 1, statement)).isEmpty();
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
        String source = "class Example { enum Value { "
            + IntStream.rangeClosed(1, constants).mapToObj(i -> "C" + i).collect(Collectors.joining(", "))
            + " } void example(Value value) { " + statement + " } }";
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavaCompiler compiler = Objects.requireNonNull(ToolProvider.getSystemJavaCompiler(), "The tests need a JDK");
        compiler.getTask(
            null,
            null,
            diagnostics,
            List.of(
                "-d",
                classes.toString(),
                // Error Prone looks for extra checks only on an explicit processor path.
                "-processorpath",
                System.getProperty("java.class.path"),
                "-proc:none",
                "-XDcompilePolicy=simple",
                "--should-stop=ifError=FLOW",
                "-Xplugin:ErrorProne -XepDisableAllChecks -Xep:EnumSwitchDefault:ERROR"
            ),
            null,
            List.of(new Source(source))
        ).call();
        return diagnostics.getDiagnostics().stream().map(diagnostic -> diagnostic.getMessage(Locale.ROOT)).toList();
    }

    private static final class Source extends SimpleJavaFileObject {
        private final String text;

        Source(String text) {
            super(URI.create("string:///Example.java"), Kind.SOURCE);
            this.text = text;
        }

        @Override
        public CharSequence getCharContent(boolean shouldIgnoreEncodingErrors) {
            return text;
        }
    }
}
