package io.github.saltanovas.bpmnfmt.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.Nulls;
import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;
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
 * Finds and loads {@value #FILE_NAME}.
 *
 * <p>
 * The file applies to the BPMN documents in its directory and below. The search for it starts in the document's
 * directory and goes up, but never beyond the Git repository the document is in (the first directory with a
 * {@code .git} entry), so a file elsewhere on the machine never applies by accident.
 *
 * <p>
 * Loading is strict: an unknown key, a wrong type, a missing or unsupported {@code version} or an out-of-range value is
 * an error that names the file and, where known, the line.
 */
public final class ConfigurationLoader {
    public static final String FILE_NAME = ".bpmnfmt.yaml";
    private static final int SUPPORTED_VERSION = 1;

    private static final YAMLMapper MAPPER = YAMLMapper.builder()
        .changeDefaultVisibility(visibility -> visibility.withFieldVisibility(Visibility.ANY))
        .changeDefaultNullHandling(nulls -> nulls.withValueNulls(Nulls.SKIP))
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .build();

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
            throw new ConfigurationException(file, location == null ? -1 : location.getLineNr(), buildReasonFrom(e), e);
        }
        if (content.version == null) {
            throw new ConfigurationException(file, -1, "\"version: " + SUPPORTED_VERSION + "\" is missing", null);
        }
        if (content.version != SUPPORTED_VERSION) {
            throw new ConfigurationException(
                file,
                -1,
                "version " + content.version + " is not supported; this bpmnfmt reads version " + SUPPORTED_VERSION,
                null
            );
        }
        validateBetween(file, "format.indentation", content.format.indentation, 0, FormatOptions.MAX_INDENT_SIZE);
        validateLayout(file, content.layout);
        return buildConfigurationFrom(content);
    }

    public static Configuration loadDefaults() {
        return buildConfigurationFrom(new Content());
    }

    private static Configuration buildConfigurationFrom(Content content) {
        Content.LayoutSection layout = content.layout;
        return new Configuration(
            new FormatOptions(content.format.indentation),
            new LayoutOptions(
                layout.spacing.horizontal,
                layout.spacing.vertical,
                layout.activity.width,
                layout.activity.height,
                layout.gateway.size,
                layout.event.size,
                layout.grid.size,
                layout.subprocess.padding
            )
        );
    }

    private static void validateLayout(Path file, Content.LayoutSection layout) {
        validateSpacing(file, "layout.spacing.horizontal", layout.spacing.horizontal);
        validateSpacing(file, "layout.spacing.vertical", layout.spacing.vertical);
        validateSize(file, "layout.activity.width", layout.activity.width);
        validateSize(file, "layout.activity.height", layout.activity.height);
        validateSize(file, "layout.gateway.size", layout.gateway.size);
        validateSize(file, "layout.event.size", layout.event.size);
        validateBetween(file, "layout.grid.size", layout.grid.size, 1, LayoutOptions.MAX_GRID);
        validateSpacing(file, "layout.subprocess.padding", layout.subprocess.padding);
    }

    private static void validateSpacing(Path file, String key, int value) {
        validateBetween(file, key, value, 0, LayoutOptions.MAX_SPACING);
    }

    private static void validateSize(Path file, String key, int value) {
        validateBetween(file, key, value, 1, LayoutOptions.MAX_SIZE);
    }

    private static void validateBetween(Path file, String key, int value, int min, int max) {
        if (value < min || value > max) {
            throw new ConfigurationException(
                file,
                -1,
                key + " must be between " + min + " and " + max + ", was " + value,
                null
            );
        }
    }

    /** Jackson's own messages mention Java types, so this one uses the keys from the user's file. */
    private static String buildReasonFrom(JacksonException e) {
        String key = e.getPath()
            .stream()
            .map(JacksonException.Reference::getPropertyName)
            .filter(Objects::nonNull)
            .collect(Collectors.joining("."));
        if (e instanceof UnrecognizedPropertyException unknown) {
            return "unknown key \"" + key + "\"; known keys here: " + unknown.getKnownPropertyIds()
                .stream()
                .map(String::valueOf)
                .sorted()
                .collect(Collectors.joining(", "));
        }
        if (e instanceof MismatchedInputException mismatch && !key.isEmpty()) {
            Class<?> type = mismatch.getTargetType();
            return "\"" + key + "\" must be " + (int.class.equals(type) || Integer.class.equals(type)
                ? "a whole number"
                : "a section of keys");
        }
        return e.getOriginalMessage();
    }

    /**
     * The file, with the defaults for everything it leaves out: Jackson creates these objects and then overwrites only
     * what the file sets. That is why they are classes and not records, which have to be created with every value.
     */
    private static final class Content {
        /** Has no default, because a file without a version is refused. */
        private @Nullable Integer version;
        private FormatSection format = new FormatSection();
        private LayoutSection layout = new LayoutSection();

        /** Camunda Modeler also indents with two spaces. */
        private static final class FormatSection {
            private int indentation = 2;
        }

        /** The sizes and the grid are Camunda Modeler's, and the gaps are like the ones it leaves. */
        private static final class LayoutSection {
            private SpacingSection spacing = new SpacingSection();
            private ActivitySection activity = new ActivitySection();
            private GatewaySection gateway = new GatewaySection();
            private EventSection event = new EventSection();
            private GridSection grid = new GridSection();
            private SubprocessSection subprocess = new SubprocessSection();

            private static final class SpacingSection {
                private int horizontal = 50;
                private int vertical = 40;
            }

            private static final class ActivitySection {
                private int width = 100;
                private int height = 80;
            }

            private static final class GatewaySection {
                private int size = 50;
            }

            private static final class EventSection {
                private int size = 36;
            }

            private static final class GridSection {
                private int size = 10;
            }

            private static final class SubprocessSection {
                private int padding = 30;
            }
        }
    }
}
