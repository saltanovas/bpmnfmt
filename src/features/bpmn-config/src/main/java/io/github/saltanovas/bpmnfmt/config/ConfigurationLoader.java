package io.github.saltanovas.bpmnfmt.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Finds and loads {@value #FILE_NAME}.
 *
 * <p>
 * The file applies to the BPMN documents in its directory and below. The search for it starts in the document's
 * directory and goes up, but never beyond the Git repository the document is in (the first directory with a
 * {@code .git} entry), so a file elsewhere on the machine never applies by accident.
 */
public final class ConfigurationLoader {
    public static final String FILE_NAME = ".bpmnfmt.yaml";

    private ConfigurationLoader() {}

    public static Optional<Path> findNearestConfigurationFileFor(Path document) {
        for (
            Path directory = document.toAbsolutePath().normalize().getParent();
            directory != null;
            directory = directory.getParent()
        ) {
            Path candidate = directory.resolve(FILE_NAME);
            if (Files.isRegularFile(candidate)) {
                return Optional.of(candidate);
            }
            if (Files.exists(directory.resolve(".git"))) {
                break;
            }
        }

        return Optional.empty();
    }

    public static Configuration loadFrom(Path file) {
        try {
            return ConfigurationParser.parse(file, Files.readString(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    public static Configuration loadDefaults() {
        return Configuration.defaults();
    }
}
