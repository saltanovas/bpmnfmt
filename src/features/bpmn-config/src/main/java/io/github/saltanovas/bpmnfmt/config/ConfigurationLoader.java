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
            resolveFormatOptionsFrom(file, content.format),
            resolveLayoutOptionsFrom(file, content.layout)
        );
    }

    private static FormatOptions resolveFormatOptionsFrom(Path file, Content.@Nullable FormatSection section) {
        FormatOptions defaults = FormatOptions.defaults();
        if (section == null || section.indentation == null) {
            return defaults;
        }
        int indentation = section.indentation;
        if (indentation < 0 || indentation > FormatOptions.MAX_INDENT_SIZE) {
            throw new ConfigurationException(
                file,
                -1,
                "format.indentation must be between 0 and " + FormatOptions.MAX_INDENT_SIZE + ", was " + indentation,
                null
            );
        }
        return new FormatOptions(indentation);
    }

    private static LayoutOptions resolveLayoutOptionsFrom(Path file, Content.@Nullable LayoutSection section) {
        LayoutOptions defaults = LayoutOptions.defaults();
        if (section == null) {
            return defaults;
        }
        Content.LayoutSection.SpacingSection spacing = section.spacing == null
            ? new Content.LayoutSection.SpacingSection(null, null)
            : section.spacing;
        Content.LayoutSection.ActivitySection activity = section.activity == null
            ? new Content.LayoutSection.ActivitySection(null, null)
            : section.activity;
        Content.LayoutSection.SizeSection gateway = section.gateway == null
            ? new Content.LayoutSection.SizeSection(null)
            : section.gateway;
        Content.LayoutSection.SizeSection event = section.event == null
            ? new Content.LayoutSection.SizeSection(null)
            : section.event;
        Content.LayoutSection.SizeSection grid = section.grid == null
            ? new Content.LayoutSection.SizeSection(null)
            : section.grid;
        Content.LayoutSection.PaddingSection subprocess = section.subprocess == null
            ? new Content.LayoutSection.PaddingSection(null)
            : section.subprocess;
        return new LayoutOptions(
            resolveSpacing(file, "layout.spacing.horizontal", spacing.horizontal, defaults.horizontalSpacing()),
            resolveSpacing(file, "layout.spacing.vertical", spacing.vertical, defaults.verticalSpacing()),
            resolveSize(file, "layout.activity.width", activity.width, defaults.activityWidth()),
            resolveSize(file, "layout.activity.height", activity.height, defaults.activityHeight()),
            resolveSize(file, "layout.gateway.size", gateway.size, defaults.gatewaySize()),
            resolveSize(file, "layout.event.size", event.size, defaults.eventSize()),
            resolveNumber(file, "layout.grid.size", grid.size, defaults.gridSize(), 1, LayoutOptions.MAX_GRID),
            resolveSpacing(file, "layout.subprocess.padding", subprocess.padding, defaults.subprocessPadding())
        );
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
        if (value == null) {
            return defaultValue;
        }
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

    /** The file as written. Every key is optional here and checked after reading. */
    private record Content(
        @Nullable Integer version,
        @Nullable FormatSection format,
        @Nullable LayoutSection layout
    ) {
        private record FormatSection(
            @Nullable Integer indentation
        ) {}

        private record LayoutSection(
            @Nullable SpacingSection spacing,
            @Nullable ActivitySection activity,
            @Nullable SizeSection gateway,
            @Nullable SizeSection event,
            @Nullable SizeSection grid,
            @Nullable PaddingSection subprocess
        ) {
            private record SpacingSection(
                @Nullable Integer horizontal,
                @Nullable Integer vertical
            ) {}
            private record ActivitySection(
                @Nullable Integer width,
                @Nullable Integer height
            ) {}
            private record SizeSection(
                @Nullable Integer size
            ) {}
            private record PaddingSection(
                @Nullable Integer padding
            ) {}
        }
    }
}
