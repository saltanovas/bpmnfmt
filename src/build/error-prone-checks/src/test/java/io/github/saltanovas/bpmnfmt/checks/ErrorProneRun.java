package io.github.saltanovas.bpmnfmt.checks;

import com.google.errorprone.bugpatterns.BugChecker;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Compiles a class called Example with one of our checks. */
final class ErrorProneRun {
    private ErrorProneRun() {}

    /** Everything the compiler reports, with the class files written to {@code classes}. */
    static List<String> errors(Class<? extends BugChecker> check, String source, Path classes) {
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
                "-Xplugin:ErrorProne -XepDisableAllChecks -Xep:" + check.getSimpleName() + ":ERROR"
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
