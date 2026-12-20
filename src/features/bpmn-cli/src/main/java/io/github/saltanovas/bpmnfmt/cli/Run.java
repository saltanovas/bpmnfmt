package io.github.saltanovas.bpmnfmt.cli;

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

import io.github.saltanovas.bpmnfmt.config.Configuration;
import io.github.saltanovas.bpmnfmt.config.ConfigurationException;
import io.github.saltanovas.bpmnfmt.config.ConfigurationLoader;
import io.github.saltanovas.bpmnfmt.format.BpmnFormatException;
import io.github.saltanovas.bpmnfmt.format.BpmnFormatter;
import io.github.saltanovas.bpmnfmt.format.FormatResult;
import io.github.saltanovas.bpmnfmt.layout.BpmnLayout;
import io.github.saltanovas.bpmnfmt.layout.BpmnLayoutException;
import io.github.saltanovas.bpmnfmt.layout.LayoutResult;
import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.BpmnDocumentException;
import org.jspecify.annotations.Nullable;

/** One run of a command over files or standard input. */
final class Run {
    enum Mode {
        /** Write the formatted result. */
        FORMAT,
        /** Only report what would change. */
        CHECK,
        /** Print the resulting order of flow nodes per scope; change nothing. */
        EXPLAIN,
        /** Write the laid-out diagram. */
        LAYOUT
    }

    /** What the command made of a document. */
    private record Outcome(BpmnDocument document, boolean isChanged) {}

    private final Mode mode;
    private final Inputs inputs;
    private final Main.Streams streams;
    private final Reporter reporter;
    private final Map<Path, Configuration> loadedConfigurations = new HashMap<>();
    private final Set<Path> brokenConfigurationFiles = new HashSet<>();
    private boolean hasFailed;
    private boolean hasUnformatted;
    private int explained;

    Run(Mode mode, Inputs inputs, Main.Streams streams) {
        this.mode = mode;
        this.inputs = inputs;
        this.streams = streams;
        this.reporter = new Reporter(streams.err(), inputs.isJson);
    }

    int execute() {
        String usage = usageError();
        if (usage != null) {
            reporter.error(usage);
            return Main.ERROR;
        }
        Configuration explicitConfiguration = null;
        if (inputs.config != null) {
            explicitConfiguration = loadConfigurationOnce(inputs.config);
            if (explicitConfiguration == null) {
                return Main.ERROR;
            }
        }
        if (inputs.isStdin) {
            standardInput(explicitConfiguration);
        } else {
            for (Path file : FileFinder.find(inputs.paths, inputs.include, inputs.exclude)) {
                file(file, explicitConfiguration);
            }
        }
        if (hasFailed) {
            return Main.ERROR;
        }
        return hasUnformatted ? Main.NOT_FORMATTED : Main.OK;
    }

    private @Nullable String usageError() {
        if (inputs.isStdin && !inputs.paths.isEmpty()) {
            return "Pass either --stdin or paths, not both";
        }
        if (!inputs.isStdin && inputs.paths.isEmpty()) {
            return "Nothing to do: pass BPMN files or folders, or --stdin";
        }
        if (!inputs.isStdin && inputs.stdinFilepath != null) {
            return "--stdin-filepath only applies together with --stdin";
        }
        for (Path path : inputs.paths) {
            if (!Files.exists(path)) {
                return "No such file or folder: " + path;
            }
        }
        return null;
    }

    private void standardInput(@Nullable Configuration explicitConfiguration) {
        // Without a location, the document is treated as if it were in the working directory.
        Path location = inputs.stdinFilepath == null ? Path.of("stdin.bpmn") : inputs.stdinFilepath;
        String shown = inputs.stdinFilepath == null ? "<stdin>" : inputs.stdinFilepath.toString();
        Configuration configuration = explicitConfiguration == null
            ? resolveConfigurationFor(location)
            : explicitConfiguration;
        if (configuration == null) {
            return;
        }
        try {
            byte[] bytes = streams.in().readAllBytes();
            Outcome result = process(shown, bytes, configuration);
            if (result == null) {
                return;
            }
            if (mode == Mode.EXPLAIN) {
                explain(shown, result);
            } else if (mode == Mode.FORMAT || mode == Mode.LAYOUT) {
                streams.out().write(result.document().toBytes());
                streams.out().flush();
            } else if (result.isChanged()) {
                reporter.unformatted(shown);
                hasUnformatted = true;
            }
        } catch (IOException e) {
            fail(shown, e);
        }
    }

    private void file(Path file, @Nullable Configuration explicitConfiguration) {
        Configuration configuration = explicitConfiguration == null
            ? resolveConfigurationFor(file)
            : explicitConfiguration;
        if (configuration == null) {
            return;
        }
        try {
            Outcome result = process(file.toString(), Files.readAllBytes(file), configuration);
            if (result != null && mode == Mode.EXPLAIN) {
                explain(file.toString(), result);
            }
            if (
                result == null
                || !result.isChanged()
                || mode == Mode.EXPLAIN
            ) {
                return;
            }
            if (mode == Mode.FORMAT || mode == Mode.LAYOUT) {
                SafeFiles.replace(file, result.document().toBytes());
                if (mode == Mode.FORMAT) {
                    reporter.formatted(file.toString());
                } else {
                    reporter.laidOut(file.toString());
                }
            } else {
                reporter.unformatted(file.toString());
                hasUnformatted = true;
            }
        } catch (IOException | UncheckedIOException e) {
            fail(file.toString(), e);
        }
    }

    /**
     * Prints the explanation of the formatted document, a blank line after the previous file's.
     */
    private void explain(String shown, Outcome result) {
        if (explained > 0) {
            streams.out().println();
        }
        streams.out().print(shown + System.lineSeparator() + Explanation.of(result.document()));
        streams.out().flush();
        explained++;
    }

    /**
     * The formatted or laid-out document, or {@code null} after reporting why there is none.
     */
    private @Nullable Outcome process(String file, byte[] bytes, Configuration configuration) {
        try {
            BpmnDocument document = BpmnDocument.read(bytes);
            if (mode == Mode.LAYOUT) {
                LayoutResult result = new BpmnLayout(configuration.layout()).layout(document);
                return new Outcome(result.document(), result.isChanged());
            }
            FormatResult result = new BpmnFormatter(configuration.format()).format(document);
            result.warnings().forEach(warning -> reporter.warning(file, warning));
            return new Outcome(result.document(), result.isChanged());
        } catch (BpmnDocumentException e) {
            hasFailed = true;
            reporter.error(file, e.line(), e.column(), e.reason());
        } catch (BpmnFormatException e) {
            hasFailed = true;
            reporter.error(
                file,
                OptionalInt.empty(),
                OptionalInt.empty(),
                e.getMessage() + ". The file was left unchanged; please report this."
            );
        } catch (BpmnLayoutException e) {
            hasFailed = true;
            String message = Objects.requireNonNull(e.getMessage());
            reporter.error(
                file,
                OptionalInt.empty(),
                OptionalInt.empty(),
                e.isUnsupported() ? message : message + ". The file was left unchanged; please report this."
            );
        }
        return null;
    }

    /** Returns {@code null} if the configuration file that applies is broken. */
    private @Nullable Configuration resolveConfigurationFor(Path document) {
        Optional<Path> file = ConfigurationLoader.findNearestConfigurationFileFor(document);
        return file.isPresent() ? loadConfigurationOnce(file.get()) : ConfigurationLoader.loadDefaults();
    }

    /** Remembers each file, so a broken one is reported only once. Returns {@code null} for a broken one. */
    private @Nullable Configuration loadConfigurationOnce(Path file) {
        Path key = file.toAbsolutePath().normalize();
        if (brokenConfigurationFiles.contains(key)) {
            hasFailed = true;
            return null;
        }
        Configuration alreadyLoaded = loadedConfigurations.get(key);
        if (alreadyLoaded != null) {
            return alreadyLoaded;
        }
        try {
            Configuration configuration = ConfigurationLoader.loadFrom(file);
            loadedConfigurations.put(key, configuration);
            return configuration;
        } catch (ConfigurationException e) {
            brokenConfigurationFiles.add(key);
            hasFailed = true;
            reporter.error(e.getFile().toString(), e.getLine(), OptionalInt.empty(), e.getReason());
            return null;
        } catch (UncheckedIOException e) {
            brokenConfigurationFiles.add(key);
            fail(file.toString(), e);
            return null;
        }
    }

    /** Reports a file that could not be read or written. */
    private void fail(String file, Exception e) {
        hasFailed = true;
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
