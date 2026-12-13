package io.github.saltanovas.bpmnfmt.config;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;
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
        return new Configuration(format(file, content.format), layout(file, content.layout));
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

    private static LayoutOptions layout(Path file, @Nullable LayoutSection section) {
        LayoutOptions defaults = LayoutOptions.defaults();
        if (section == null) {
            return defaults;
        }
        SpacingSection spacing = section.spacing == null ? new SpacingSection() : section.spacing;
        ActivitySection activity = section.activity == null
            ? new ActivitySection()
            : section.activity;
        SizeSection gateway = section.gateway == null ? new SizeSection() : section.gateway;
        SizeSection event = section.event == null ? new SizeSection() : section.event;
        SizeSection grid = section.grid == null ? new SizeSection() : section.grid;
        PaddingSection subprocess = section.subprocess == null
            ? new PaddingSection()
            : section.subprocess;
        return new LayoutOptions(
            spacing(
                file,
                "layout.spacing.horizontal",
                spacing.horizontal,
                defaults.horizontalSpacing()
            ),
            spacing(file, "layout.spacing.vertical", spacing.vertical, defaults.verticalSpacing()),
            size(file, "layout.activity.width", activity.width, defaults.activityWidth()),
            size(file, "layout.activity.height", activity.height, defaults.activityHeight()),
            size(file, "layout.gateway.size", gateway.size, defaults.gatewaySize()),
            size(file, "layout.event.size", event.size, defaults.eventSize()),
            inRange(
                file,
                "layout.grid.size",
                grid.size,
                defaults.gridSize(),
                1,
                LayoutOptions.MAX_GRID
            ),
            spacing(
                file,
                "layout.subprocess.padding",
                subprocess.padding,
                defaults.subprocessPadding()
            )
        );
    }

    private static int spacing(Path file, String key, @Nullable Integer value, int otherwise) {
        return inRange(file, key, value, otherwise, 0, LayoutOptions.MAX_SPACING);
    }

    private static int size(Path file, String key, @Nullable Integer value, int otherwise) {
        return inRange(file, key, value, otherwise, 1, LayoutOptions.MAX_SIZE);
    }

    private static int inRange(
        Path file,
        String key,
        @Nullable Integer value,
        int otherwise,
        int min,
        int max
    ) {
        if (value == null) {
            return otherwise;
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
        @JsonProperty
        private @Nullable LayoutSection layout;
    }

    private static final class FormatSection {
        @JsonProperty
        private @Nullable Integer indentation;
    }

    private static final class LayoutSection {
        @JsonProperty
        private @Nullable SpacingSection spacing;
        @JsonProperty
        private @Nullable ActivitySection activity;
        @JsonProperty
        private @Nullable SizeSection gateway;
        @JsonProperty
        private @Nullable SizeSection event;
        @JsonProperty
        private @Nullable SizeSection grid;
        @JsonProperty
        private @Nullable PaddingSection subprocess;
    }

    private static final class PaddingSection {
        @JsonProperty
        private @Nullable Integer padding;
    }

    private static final class SpacingSection {
        @JsonProperty
        private @Nullable Integer horizontal;
        @JsonProperty
        private @Nullable Integer vertical;
    }

    private static final class ActivitySection {
        @JsonProperty
        private @Nullable Integer width;
        @JsonProperty
        private @Nullable Integer height;
    }

    private static final class SizeSection {
        @JsonProperty
        private @Nullable Integer size;
    }
}
