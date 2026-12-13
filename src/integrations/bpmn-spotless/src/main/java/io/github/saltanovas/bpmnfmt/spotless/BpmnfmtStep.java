package io.github.saltanovas.bpmnfmt.spotless;

import com.diffplug.spotless.FileSignature;
import com.diffplug.spotless.FormatterFunc;
import com.diffplug.spotless.FormatterStep;
import com.diffplug.spotless.Lint;
import io.github.saltanovas.bpmnfmt.config.ConfigurationException;
import io.github.saltanovas.bpmnfmt.config.ConfigurationFile;
import io.github.saltanovas.bpmnfmt.format.BpmnFormatter;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.BpmnDocumentException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Properties;

/**
 * A Spotless step that formats BPMN files with bpmnfmt, inside the build.
 *
 * <p>
 * Unlike running the command-line tool through Spotless's {@code nativeCmd}, no process is started
 * per file, Spotless knows the configuration file (a changed {@code .bpmnfmt.yaml} makes it check
 * every file again), and a refused file is reported with bpmnfmt's reason and line.
 *
 * <pre>
 * spotless {
 *     format("bpmn") {
 *         target("src/**&#47;*.bpmn")
 *         addStep(BpmnfmtStep.create(file(".bpmnfmt.yaml")))
 *     }
 * }
 * </pre>
 */
public final class BpmnfmtStep {
    /** The step's name, shown by Spotless in its messages. */
    public static final String NAME = "bpmnfmt";

    private BpmnfmtStep() {}

    /** A step that formats with the settings in this {@code .bpmnfmt.yaml}. */
    public static FormatterStep create(File configuration) {
        Objects.requireNonNull(configuration, "configuration");
        return FormatterStep.create(NAME, State.of(configuration), State::formatter);
    }

    /**
     * Everything that decides the result: the bpmnfmt version and the configuration file. Spotless
     * compares states to decide whether files it checked before must be checked again.
     */
    private record State(String version, FileSignature configuration) implements Serializable {
        private static final long serialVersionUID = 1L;

        static State of(File configuration) {
            try {
                return new State(bpmnfmtVersion(), FileSignature.signAsList(configuration));
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read " + configuration, e);
            }
        }

        FormatterFunc formatter() {
            File file = configuration.getOnlyFile();
            BpmnFormatter formatter;
            try {
                formatter = new BpmnFormatter(ConfigurationFile.read(file.toPath()).format());
            } catch (ConfigurationException e) {
                throw lint(e.line(), Objects.requireNonNull(e.getMessage()));
            }
            return input -> format(formatter, input);
        }

        private static String format(BpmnFormatter formatter, String input) {
            try {
                byte[] bytes = formatter
                    .format(BpmnDocument.read(input.getBytes(StandardCharsets.UTF_8)))
                    .document()
                    .toBytes();
                return new String(bytes, StandardCharsets.UTF_8);
            } catch (BpmnDocumentException e) {
                throw lint(e.line(), e.reason());
            }
        }

        /** Spotless shows the reason and, where known, the line next to the file name. */
        private static RuntimeException lint(OptionalInt line, String reason) {
            Lint lint = line.isPresent()
                ? Lint.atLine(line.getAsInt(), NAME, reason)
                : Lint.atUndefinedLine(NAME, reason);
            return lint.shortcut();
        }

        private static String bpmnfmtVersion() throws IOException {
            try (InputStream in = BpmnfmtStep.class.getResourceAsStream("version.properties")) {
                Properties properties = new Properties();
                properties.load(Objects.requireNonNull(in, "version.properties is missing"));
                return Objects.requireNonNull(
                    properties.getProperty("version"),
                    "version.properties has no version"
                );
            }
        }
    }
}
