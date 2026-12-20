package io.github.saltanovas.bpmnfmt.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonPointer;
import tools.jackson.core.JsonToken;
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
            int line = location == null ? -1 : location.getLineNr();
            if (line < 1 && e instanceof UnrecognizedPropertyException unknown) {
                line = findUnknownPropertyLine(yaml, unknown);
            }
            throw new ConfigurationException(file, line, buildReasonFrom(e), e);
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
        return new Configuration(
            buildFormatOptionsFrom(file, content.format),
            content.layout == null ? LayoutOptions.defaults() : buildLayoutOptionsFrom(file, content.layout)
        );
    }

    private static FormatOptions buildFormatOptionsFrom(Path file, Content.FormatSection format) {
        return new FormatOptions(
            requireBetween(file, "format.indentation", format.indentation, 0, FormatOptions.MAX_INDENT_SIZE)
        );
    }

    private static LayoutOptions buildLayoutOptionsFrom(Path file, Content.LayoutSection layout) {
        return new LayoutOptions(
            requireSpacing(file, "layout.spacing.horizontal", layout.spacing.horizontal),
            requireSpacing(file, "layout.spacing.vertical", layout.spacing.vertical),
            requireSize(file, "layout.activity.width", layout.activity.width),
            requireSize(file, "layout.activity.height", layout.activity.height),
            requireSize(file, "layout.gateway.size", layout.gateway.size),
            requireSize(file, "layout.event.size", layout.event.size),
            requireBetween(file, "layout.grid.size", layout.grid.size, 1, LayoutOptions.MAX_GRID),
            requireSpacing(file, "layout.subprocess.padding", layout.subprocess.padding)
        );
    }

    private static int requireSpacing(Path file, String key, int value) {
        return requireBetween(file, key, value, 0, LayoutOptions.MAX_SPACING);
    }

    private static int requireSize(Path file, String key, int value) {
        return requireBetween(file, key, value, 1, LayoutOptions.MAX_SIZE);
    }

    private static int requireBetween(Path file, String key, int value, int min, int max) {
        if (value < min || value > max) {
            throw new ConfigurationException(
                file,
                -1,
                key + " must be between " + min + " and " + max + ", was " + value,
                null
            );
        }
        return value;
    }

    /** Jackson loses the line of an unknown key when it fills a record, so this looks the key up again. */
    private static int findUnknownPropertyLine(String yaml, UnrecognizedPropertyException e) {
        JsonPointer path = JsonPointer.empty();
        for (JacksonException.Reference reference : e.getPath()) {
            path = path.appendProperty(reference.getPropertyName());
        }
        try (JsonParser parser = MAPPER.createParser(yaml)) {
            while (parser.nextToken() != null) {
                if (
                    parser.currentToken() == JsonToken.PROPERTY_NAME
                    && path.equals(parser.streamReadContext().pathAsPointer())
                ) {
                    return parser.currentTokenLocation().getLineNr();
                }
            }
        }
        throw new IllegalStateException("No key " + path + " in the file that contains it", e);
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
            return "\"" + key + "\" must be " + (Integer.class.equals(type) ? "a whole number" : "a section of keys");
        }
        return e.getOriginalMessage();
    }

    /**
     * The file, with a default for every key it leaves out. For a missing section, {@code AS_EMPTY} makes Jackson
     * create one without values, and its constructor fills in the defaults.
     */
    private record Content(
        @Nullable Integer version,
        @JsonSetter(nulls = Nulls.AS_EMPTY) FormatSection format,
        @Nullable LayoutSection layout
    ) {
        private record FormatSection(Integer indentation) {
            @JsonCreator
            private FormatSection {
                indentation = Objects.requireNonNullElse(indentation, FormatOptions.defaults().indentSize());
            }
        }

        private record LayoutSection(
            @JsonSetter(nulls = Nulls.AS_EMPTY) SpacingSection spacing,
            @JsonSetter(nulls = Nulls.AS_EMPTY) ActivitySection activity,
            @JsonSetter(nulls = Nulls.AS_EMPTY) GatewaySection gateway,
            @JsonSetter(nulls = Nulls.AS_EMPTY) EventSection event,
            @JsonSetter(nulls = Nulls.AS_EMPTY) GridSection grid,
            @JsonSetter(nulls = Nulls.AS_EMPTY) SubprocessSection subprocess
        ) {
            private static final LayoutOptions DEFAULTS = LayoutOptions.defaults();

            private record SpacingSection(Integer horizontal, Integer vertical) {
                @JsonCreator
                private SpacingSection {
                    horizontal = Objects.requireNonNullElse(horizontal, DEFAULTS.horizontalSpacing());
                    vertical = Objects.requireNonNullElse(vertical, DEFAULTS.verticalSpacing());
                }
            }

            private record ActivitySection(Integer width, Integer height) {
                @JsonCreator
                private ActivitySection {
                    width = Objects.requireNonNullElse(width, DEFAULTS.activityWidth());
                    height = Objects.requireNonNullElse(height, DEFAULTS.activityHeight());
                }
            }

            private record GatewaySection(Integer size) {
                @JsonCreator
                private GatewaySection {
                    size = Objects.requireNonNullElse(size, DEFAULTS.gatewaySize());
                }
            }

            private record EventSection(Integer size) {
                @JsonCreator
                private EventSection {
                    size = Objects.requireNonNullElse(size, DEFAULTS.eventSize());
                }
            }

            private record GridSection(Integer size) {
                @JsonCreator
                private GridSection {
                    size = Objects.requireNonNullElse(size, DEFAULTS.gridSize());
                }
            }

            private record SubprocessSection(Integer padding) {
                @JsonCreator
                private SubprocessSection {
                    padding = Objects.requireNonNullElse(padding, DEFAULTS.subprocessPadding());
                }
            }
        }
    }
}
