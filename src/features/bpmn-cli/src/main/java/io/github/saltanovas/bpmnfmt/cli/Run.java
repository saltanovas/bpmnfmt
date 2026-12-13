package io.github.saltanovas.bpmnfmt.cli;

import io.github.saltanovas.bpmnfmt.config.Configuration;
import io.github.saltanovas.bpmnfmt.config.ConfigurationException;
import io.github.saltanovas.bpmnfmt.config.ConfigurationFile;
import io.github.saltanovas.bpmnfmt.format.BpmnFormatException;
import io.github.saltanovas.bpmnfmt.format.BpmnFormatter;
import io.github.saltanovas.bpmnfmt.format.FormatResult;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.BpmnDocumentException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** One {@code format} or {@code check} run over files or standard input. */
final class Run {
    enum Mode {
        /** Write the formatted result. */
        FORMAT,
        /** Only report what would change. */
        CHECK,
        /** Print the resulting order of flow nodes; change nothing. */
        ORDER
    }

    private final Mode mode;
    private final Inputs inputs;
    private final Main.Streams streams;
    private final Reporter reporter;
    private final Map<Path, Configuration> configurations = new HashMap<>();
    private final Set<Path> brokenConfigurations = new HashSet<>();
    private boolean failed;
    private boolean notFormatted;
    private int printedOrders;

    Run(Mode mode, Inputs inputs, Main.Streams streams) {
        this.mode = mode;
        this.inputs = inputs;
        this.streams = streams;
        this.reporter = new Reporter(streams.err(), inputs.json);
    }

    int execute() {
        String usage = usageError();
        if (usage != null) {
            reporter.error(usage);
            return Main.ERROR;
        }
        Configuration explicit = null;
        if (inputs.config != null) {
            explicit = configuration(inputs.config);
            if (explicit == null) {
                return Main.ERROR;
            }
        }
        if (inputs.stdin) {
            standardInput(explicit);
        } else {
            for (Path file : FileFinder.find(inputs.paths, inputs.include, inputs.exclude)) {
                file(file, explicit);
            }
        }
        if (failed) {
            return Main.ERROR;
        }
        return notFormatted ? Main.NOT_FORMATTED : Main.OK;
    }

    private @Nullable String usageError() {
        if (inputs.stdin && !inputs.paths.isEmpty()) {
            return "Pass either --stdin or paths, not both";
        }
        if (!inputs.stdin && inputs.paths.isEmpty()) {
            return "Nothing to do: pass BPMN files or folders, or --stdin";
        }
        if (!inputs.stdin && inputs.stdinFilepath != null) {
            return "--stdin-filepath only applies together with --stdin";
        }
        for (Path path : inputs.paths) {
            if (!Files.exists(path)) {
                return "No such file or folder: " + path;
            }
        }
        return null;
    }

    private void standardInput(@Nullable Configuration explicit) {
        // Without a location, the document is treated as if it were in the working directory.
        Path location = inputs.stdinFilepath == null ? Path.of("stdin.bpmn") : inputs.stdinFilepath;
        String shown = inputs.stdinFilepath == null ? "<stdin>" : inputs.stdinFilepath.toString();
        Configuration configuration = explicit == null ? discovered(location) : explicit;
        if (configuration == null) {
            return;
        }
        try {
            byte[] bytes = streams.in().readAllBytes();
            FormatResult result = format(shown, bytes, configuration);
            if (result == null) {
                return;
            }
            if (mode == Mode.ORDER) {
                printOrder(shown, result);
            } else if (mode == Mode.FORMAT) {
                streams.out().write(result.document().toBytes());
                streams.out().flush();
            } else if (result.changed()) {
                reporter.unformatted(shown);
                notFormatted = true;
            }
        } catch (IOException e) {
            fail(shown, e);
        }
    }

    private void file(Path file, @Nullable Configuration explicit) {
        Configuration configuration = explicit == null ? discovered(file) : explicit;
        if (configuration == null) {
            return;
        }
        try {
            FormatResult result = format(file.toString(), Files.readAllBytes(file), configuration);
            if (result != null && mode == Mode.ORDER) {
                printOrder(file.toString(), result);
            }
            if (result == null || !result.changed() || mode == Mode.ORDER) {
                return;
            }
            if (mode == Mode.FORMAT) {
                SafeFiles.replace(file, result.document().toBytes());
                reporter.formatted(file.toString());
            } else {
                reporter.unformatted(file.toString());
                notFormatted = true;
            }
        } catch (IOException | UncheckedIOException e) {
            fail(file.toString(), e);
        }
    }

    /**
     * Prints the order of the formatted document, separated from the previous file by a blank line.
     */
    private void printOrder(String shown, FormatResult result) {
        if (printedOrders > 0) {
            streams.out().println();
        }
        streams.out().print(shown + System.lineSeparator() + OrderListing.of(result.document()));
        streams.out().flush();
        printedOrders++;
    }

    /** The formatted document, or {@code null} after reporting why there is none. */
    private @Nullable FormatResult format(String file, byte[] bytes, Configuration configuration) {
        try {
            FormatResult result = new BpmnFormatter(configuration.format())
                .format(BpmnDocument.read(bytes));
            result.warnings().forEach(warning -> reporter.warning(file, warning));
            return result;
        } catch (BpmnDocumentException e) {
            failed = true;
            reporter.error(file, e.line(), e.column(), e.reason());
        } catch (BpmnFormatException e) {
            failed = true;
            reporter.error(
                file,
                OptionalInt.empty(),
                OptionalInt.empty(),
                e.getMessage() + ". The file was left unchanged; please report this."
            );
        }
        return null;
    }

    /** The configuration that applies to a document, or {@code null} if it is broken. */
    private @Nullable Configuration discovered(Path document) {
        Optional<Path> file = ConfigurationFile.find(document);
        return file.isPresent() ? configuration(file.get()) : Configuration.defaults();
    }

    /** Reads a configuration file once; reports a broken one once and returns {@code null}. */
    private @Nullable Configuration configuration(Path file) {
        Path key = file.toAbsolutePath().normalize();
        if (brokenConfigurations.contains(key)) {
            failed = true;
            return null;
        }
        Configuration known = configurations.get(key);
        if (known != null) {
            return known;
        }
        try {
            Configuration read = ConfigurationFile.read(file);
            configurations.put(key, read);
            return read;
        } catch (ConfigurationException e) {
            brokenConfigurations.add(key);
            failed = true;
            reporter.error(e.file().toString(), e.line(), OptionalInt.empty(), e.reason());
            return null;
        } catch (UncheckedIOException e) {
            brokenConfigurations.add(key);
            fail(file.toString(), e);
            return null;
        }
    }

    /** Reports a file that could not be read or written. */
    private void fail(String file, Exception e) {
        failed = true;
        Throwable cause = e instanceof UncheckedIOException unchecked
            ? Objects.requireNonNull(unchecked.getCause())
            : e;
        reporter.error(
            file,
            OptionalInt.empty(),
            OptionalInt.empty(),
            cause.getClass().getSimpleName() + ": " + cause.getMessage()
        );
    }
}
