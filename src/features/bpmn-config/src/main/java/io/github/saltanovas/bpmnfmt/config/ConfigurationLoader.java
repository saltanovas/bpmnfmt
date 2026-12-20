package io.github.saltanovas.bpmnfmt.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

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
     * The file, with the defaults for everything it leaves out. In each section, the constructor without parameters is
     * for a section that is missing. Jackson calls the other one, with {@code null} for every key that is missing.
     *
     * @param version has no default, because a file without a version is refused
     */
    private record Content(@Nullable Integer version, FormatSection format, LayoutSection layout) {
        private Content() {
            this(null, new FormatSection(), new LayoutSection());
        }

        private Content {
            format = Objects.requireNonNullElseGet(format, FormatSection::new);
            layout = Objects.requireNonNullElseGet(layout, LayoutSection::new);
        }

        /** Camunda Modeler also indents with two spaces. */
        private record FormatSection(Integer indentation) {
            private FormatSection() {
                this(2);
            }

            private FormatSection {
                indentation = Objects.requireNonNullElse(indentation, 2);
            }
        }

        /** The sizes and the grid are Camunda Modeler's, and the gaps are like the ones it leaves. */
        private record LayoutSection(
            SpacingSection spacing,
            ActivitySection activity,
            GatewaySection gateway,
            EventSection event,
            GridSection grid,
            SubprocessSection subprocess
        ) {
            private LayoutSection() {
                this(
                    new SpacingSection(),
                    new ActivitySection(),
                    new GatewaySection(),
                    new EventSection(),
                    new GridSection(),
                    new SubprocessSection()
                );
            }

            private LayoutSection {
                spacing = Objects.requireNonNullElseGet(spacing, SpacingSection::new);
                activity = Objects.requireNonNullElseGet(activity, ActivitySection::new);
                gateway = Objects.requireNonNullElseGet(gateway, GatewaySection::new);
                event = Objects.requireNonNullElseGet(event, EventSection::new);
                grid = Objects.requireNonNullElseGet(grid, GridSection::new);
                subprocess = Objects.requireNonNullElseGet(subprocess, SubprocessSection::new);
            }

            private record SpacingSection(Integer horizontal, Integer vertical) {
                private SpacingSection() {
                    this(50, 40);
                }

                private SpacingSection {
                    horizontal = Objects.requireNonNullElse(horizontal, 50);
                    vertical = Objects.requireNonNullElse(vertical, 40);
                }
            }

            private record ActivitySection(Integer width, Integer height) {
                private ActivitySection() {
                    this(100, 80);
                }

                private ActivitySection {
                    width = Objects.requireNonNullElse(width, 100);
                    height = Objects.requireNonNullElse(height, 80);
                }
            }

            private record GatewaySection(Integer size) {
                private GatewaySection() {
                    this(50);
                }

                private GatewaySection {
                    size = Objects.requireNonNullElse(size, 50);
                }
            }

            private record EventSection(Integer size) {
                private EventSection() {
                    this(36);
                }

                private EventSection {
                    size = Objects.requireNonNullElse(size, 36);
                }
            }

            private record GridSection(Integer size) {
                private GridSection() {
                    this(10);
                }

                private GridSection {
                    size = Objects.requireNonNullElse(size, 10);
                }
            }

            private record SubprocessSection(Integer padding) {
                private SubprocessSection() {
                    this(30);
                }

                private SubprocessSection {
                    padding = Objects.requireNonNullElse(padding, 30);
                }
            }
        }
    }
}
