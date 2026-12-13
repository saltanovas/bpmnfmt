package io.github.saltanovas.bpmnfmt.config;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Finds and reads {@code .bpmnfmt.yaml}.
 *
 * <p>
 * The file applies to the BPMN documents in its directory and below. The search for it starts in
 * the document's directory and goes up, but never beyond the Git repository the document is in (the
 * first directory with a {@code .git} entry), so a file elsewhere on the machine never applies by
 * accident.
 *
 * <p>
 * Reading is strict: an unknown key, a wrong type, a missing or unsupported {@code version} or an
 * out-of-range value is an error that names the file and, where known, the line.
 */
public final class ConfigurationFile {
    /** The file name bpmnfmt looks for. */
    public static final String NAME = ".bpmnfmt.yaml";

    /** The only format version this release reads. */
    public static final int VERSION = 1;

    private static final YAMLMapper MAPPER = YAMLMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .build();

    private ConfigurationFile() {}

    /** The configuration that applies to a document: from the nearest file, or the defaults. */
    public static Configuration forDocument(Path document) {
        return find(document).map(ConfigurationFile::read).orElseGet(Configuration::defaults);
    }

    /** The nearest configuration file for a document, if there is one inside its repository. */
    public static Optional<Path> find(Path document) {
        Path directory = document.toAbsolutePath().normalize().getParent();
        while (directory != null) {
            Path candidate = directory.resolve(NAME);
            if (Files.isRegularFile(candidate)) {
                return Optional.of(candidate);
            }
            if (Files.exists(directory.resolve(".git"))) {
                return Optional.empty();
            }
            directory = directory.getParent();
        }
        return Optional.empty();
    }

    /** Reads a configuration file. */
    public static Configuration read(Path file) {
        String yaml;
        try {
            yaml = Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        if (yaml.isBlank()) {
            throw new ConfigurationException(file, -1, "the file is empty", null);
        }
        Content content;
        try {
            content = MAPPER.readValue(yaml, Content.class);
        } catch (JacksonException e) {
            TokenStreamLocation location = e.getLocation();
            throw new ConfigurationException(
                file,
                location == null ? -1 : location.getLineNr(),
                reason(e),
                e
            );
        }
        if (content.version == null) {
            throw new ConfigurationException(
                file,
                -1,
                "\"version: " + VERSION + "\" is missing",
                null
            );
        }
        if (content.version != VERSION) {
            throw new ConfigurationException(
                file,
                -1,
                "version " + content.version + " is not supported; this bpmnfmt reads version "
                    + VERSION,
                null
            );
        }
        return new Configuration(format(file, content.format));
    }

    private static FormatOptions format(Path file, @Nullable FormatSection section) {
        FormatOptions defaults = FormatOptions.defaults();
        if (section == null || section.indentation == null) {
            return defaults;
        }
        int indentation = section.indentation;
        if (indentation < 0 || indentation > FormatOptions.MAX_INDENT_SIZE) {
            throw new ConfigurationException(
                file,
                -1,
                "format.indentation must be between 0 and " + FormatOptions.MAX_INDENT_SIZE
                    + ", was " + indentation,
                null
            );
        }
        return new FormatOptions(indentation);
    }

    /** Jackson's messages name Java types; these name the keys as the user wrote them. */
    private static String reason(JacksonException e) {
        String key = e.getPath()
            .stream()
            .map(JacksonException.Reference::getPropertyName)
            .filter(Objects::nonNull)
            .collect(Collectors.joining("."));
        if (e instanceof UnrecognizedPropertyException unknown) {
            return "unknown key \"" + key + "\"; known keys here: "
                + unknown.getKnownPropertyIds()
                    .stream()
                    .map(String::valueOf)
                    .sorted()
                    .collect(Collectors.joining(", "));
        }
        if (e instanceof MismatchedInputException mismatch && !key.isEmpty()) {
            Class<?> type = mismatch.getTargetType();
            return "\"" + key + "\" must be "
                + (Integer.class.equals(type) ? "a whole number" : "a section of keys");
        }
        return e.getOriginalMessage();
    }

    /**
     * The file as written; every key is optional here and checked after reading. Plain fields
     * rather than records, so that Jackson reports the line of an unknown key.
     */
    private static final class Content {
        @JsonProperty
        private @Nullable Integer version;
        @JsonProperty
        private @Nullable FormatSection format;
    }

    private static final class FormatSection {
        @JsonProperty
        private @Nullable Integer indentation;
    }
}
