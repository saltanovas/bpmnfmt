package io.github.saltanovas.bpmnfmt.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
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

    /** The sizes, grid and indentation are Camunda Modeler's, and the gaps are like the ones it leaves. */
    private static final Configuration DEFAULT_CONFIGURATION = new Configuration(
        new FormatOptions(2),
        new LayoutOptions(50, 40, 100, 80, 50, 36, 10, 30)
    );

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
        if (content.version() == null) {
            throw new ConfigurationException(file, -1, "\"version: " + SUPPORTED_VERSION + "\" is missing", null);
        }
        if (content.version() != SUPPORTED_VERSION) {
            throw new ConfigurationException(
                file,
                -1,
                "version " + content.version() + " is not supported; this bpmnfmt reads version " + SUPPORTED_VERSION,
                null
            );
        }
        return buildConfigurationFrom(file, content);
    }

    public static Configuration loadDefaults() {
        return DEFAULT_CONFIGURATION;
    }

    private static Configuration buildConfigurationFrom(Path file, Content content) {
        return new Configuration(
            new FormatOptions(
                resolveNumber(
                    file,
                    "format.indentation",
                    readProperty(content.format(), f -> f.indentation()),
                    DEFAULT_CONFIGURATION.format().indentSize(),
                    0,
                    FormatOptions.MAX_INDENT_SIZE
                )
            ),
            resolveLayoutOptionsFrom(file, content.layout())
        );
    }

    private static LayoutOptions resolveLayoutOptionsFrom(Path file, Content.@Nullable LayoutSection section) {
        LayoutOptions defaults = DEFAULT_CONFIGURATION.layout();
        if (section == null) {
            return defaults;
        }
        return new LayoutOptions(
            resolveSpacing(
                file,
                "layout.spacing.horizontal",
                readProperty(section.spacing(), s -> s.horizontal()),
                defaults.horizontalSpacing()
            ),
            resolveSpacing(
                file,
                "layout.spacing.vertical",
                readProperty(section.spacing(), s -> s.vertical()),
                defaults.verticalSpacing()
            ),
            resolveSize(
                file,
                "layout.activity.width",
                readProperty(section.activity(), a -> a.width()),
                defaults.activityWidth()
            ),
            resolveSize(
                file,
                "layout.activity.height",
                readProperty(section.activity(), a -> a.height()),
                defaults.activityHeight()
            ),
            resolveSize(
                file,
                "layout.gateway.size",
                readProperty(section.gateway(), g -> g.size()),
                defaults.gatewaySize()
            ),
            resolveSize(
                file,
                "layout.event.size",
                readProperty(section.event(), e -> e.size()),
                defaults.eventSize()
            ),
            resolveNumber(
                file,
                "layout.grid.size",
                readProperty(section.grid(), g -> g.size()),
                defaults.gridSize(),
                1,
                LayoutOptions.MAX_GRID
            ),
            resolveSpacing(
                file,
                "layout.subprocess.padding",
                readProperty(section.subprocess(), s -> s.padding()),
                defaults.subprocessPadding()
            )
        );
    }

    private static <T, R> @Nullable R readProperty(@Nullable T section, Function<T, @Nullable R> accessor) {
        return section == null ? null : accessor.apply(section);
    }

    private static int resolveSpacing(Path file, String key, @Nullable Integer value, int defaultValue) {
        return resolveNumber(file, key, value, defaultValue, 0, LayoutOptions.MAX_SPACING);
    }

    private static int resolveSize(Path file, String key, @Nullable Integer value, int defaultValue) {
        return resolveNumber(file, key, value, defaultValue, 1, LayoutOptions.MAX_SIZE);
    }

    private static int resolveNumber(
        Path file,
        String key,
        @Nullable Integer value,
        int defaultValue,
        int min,
        int max
    ) {
        int resolved = Objects.requireNonNullElse(value, defaultValue);
        if (resolved < min || resolved > max) {
            throw new ConfigurationException(
                file,
                -1,
                key + " must be between " + min + " and " + max + ", was " + resolved,
                null
            );
        }
        return resolved;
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

    /** What the file says. Everything it leaves out is {@code null}. */
    private record Content(
        @Nullable Integer version,
        @Nullable FormatSection format,
        @Nullable LayoutSection layout
    ) {
        private record FormatSection(@Nullable Integer indentation) {}

        private record LayoutSection(
            @Nullable SpacingSection spacing,
            @Nullable ActivitySection activity,
            @Nullable GatewaySection gateway,
            @Nullable EventSection event,
            @Nullable GridSection grid,
            @Nullable SubprocessSection subprocess
        ) {
            private record SpacingSection(@Nullable Integer horizontal, @Nullable Integer vertical) {}

            private record ActivitySection(@Nullable Integer width, @Nullable Integer height) {}

            private record GatewaySection(@Nullable Integer size) {}

            private record EventSection(@Nullable Integer size) {}

            private record GridSection(@Nullable Integer size) {}

            private record SubprocessSection(@Nullable Integer padding) {}
        }
    }
}
