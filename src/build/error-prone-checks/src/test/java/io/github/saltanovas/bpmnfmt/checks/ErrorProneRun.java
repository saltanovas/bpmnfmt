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

/** Compiles source code with one of our checks. */
final class ErrorProneRun {
    private ErrorProneRun() {}

    /**
     * Everything the compiler reports.
     *
     * @param options
     *            more Error Prone options, such as the check's settings
     * @param source
     *            a class that isn't public, so that its name doesn't have to match a file name
     * @param classes
     *            the folder for the class files
     */
    static List<String> errors(
        Class<? extends BugChecker> check,
        List<String> options,
        String source,
        Path classes
    ) {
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
                "-Xplugin:ErrorProne -XepDisableAllChecks -Xep:" + check.getSimpleName() + ":ERROR "
                    + String.join(" ", options)
            ),
            null,
            List.of(new Source(source))
        ).call();
        return diagnostics.getDiagnostics().stream().map(diagnostic -> diagnostic.getMessage(Locale.ROOT)).toList();
    }

    private static final class Source extends SimpleJavaFileObject {
        private final String text;

        Source(String text) {
            super(URI.create("string:///source" + Kind.SOURCE.extension), Kind.SOURCE);
            this.text = text;
        }

        @Override
        public CharSequence getCharContent(boolean shouldIgnoreEncodingErrors) {
            return text;
        }
    }
}
