package io.github.saltanovas.bpmnfmt.config;

import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Function;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Turns the text of a configuration file into a {@link Configuration}.
 *
 * <p>
 * Parsing is strict: an unknown key, a wrong type, a missing or unsupported {@code version} or an out-of-range value is
 * an error that names the file and, where known, the line.
 */
final class ConfigurationParser {
    private static final int SUPPORTED_VERSION = 1;

    private static final YAMLMapper MAPPER = YAMLMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .build();

    private final Path file;

    private ConfigurationParser(Path file) {
        this.file = file;
    }

    static Configuration parse(Path file, String yaml) {
        return new ConfigurationParser(file).parseConfiguration(yaml);
    }

    private Configuration parseConfiguration(String yaml) {
        if (yaml.isBlank()) {
            throw new ConfigurationException(file, "the file is empty");
        }

        @Nullable
        Content content;
        try {
            content = MAPPER.readerFor(Content.class).readValue(yaml);
        } catch (JacksonException e) {
            throw new ConfigurationException(file, yaml, e);
        }
        if (content == null) {
            throw new ConfigurationException(file, "the file is empty");
        }

        if (content.version() == null) {
            throw new ConfigurationException(file, "\"version: " + SUPPORTED_VERSION + "\" is missing");
        }
        if (content.version() != SUPPORTED_VERSION) {
            throw new ConfigurationException(file, "version " + content.version() + " is not supported");
        }

        return new Configuration(
            resolveFormatOptions(content.format()),
            resolveLayoutOptions(content.layout())
        );
    }

    private FormatOptions resolveFormatOptions(Content.@Nullable FormatSection section) {
        FormatOptions defaults = Configuration.defaults().format();
        if (section == null) {
            return defaults;
        }
        return new FormatOptions(
            resolveNumber(
                "format.indentation",
                section.indentation(),
                defaults.indentSize(),
                FormatOptions.MIN_INDENT_SIZE,
                FormatOptions.MAX_INDENT_SIZE
            )
        );
    }

    private LayoutOptions resolveLayoutOptions(Content.@Nullable LayoutSection section) {
        LayoutOptions defaults = Configuration.defaults().layout();
        if (section == null) {
            return defaults;
        }
        var spacing = section.spacing();
        var activity = section.activity();
        return new LayoutOptions(
            resolveSpacing(
                "layout.spacing.horizontal",
                readProperty(spacing, s -> s.horizontal()),
                defaults.horizontalSpacing()
            ),
            resolveSpacing(
                "layout.spacing.vertical",
                readProperty(spacing, s -> s.vertical()),
                defaults.verticalSpacing()
            ),
            resolveSize(
                "layout.activity.width",
                readProperty(activity, a -> a.width()),
                defaults.activityWidth()
            ),
            resolveSize(
                "layout.activity.height",
                readProperty(activity, a -> a.height()),
                defaults.activityHeight()
            ),
            resolveSize(
                "layout.gateway.size",
                readProperty(section.gateway(), g -> g.size()),
                defaults.gatewaySize()
            ),
            resolveSize(
                "layout.event.size",
                readProperty(section.event(), e -> e.size()),
                defaults.eventSize()
            ),
            resolveNumber(
                "layout.grid.size",
                readProperty(section.grid(), g -> g.size()),
                defaults.gridSize(),
                LayoutOptions.MIN_GRID,
                LayoutOptions.MAX_GRID
            ),
            resolveSpacing(
                "layout.subprocess.padding",
                readProperty(section.subprocess(), s -> s.padding()),
                defaults.subprocessPadding()
            )
        );
    }

    private static <T, R> @Nullable R readProperty(@Nullable T section, Function<T, @Nullable R> accessor) {
        return section == null ? null : accessor.apply(section);
    }

    private int resolveSpacing(String key, @Nullable Integer value, int defaultValue) {
        return resolveNumber(key, value, defaultValue, LayoutOptions.MIN_SPACING, LayoutOptions.MAX_SPACING);
    }

    private int resolveSize(String key, @Nullable Integer value, int defaultValue) {
        return resolveNumber(key, value, defaultValue, LayoutOptions.MIN_SIZE, LayoutOptions.MAX_SIZE);
    }

    private int resolveNumber(String key, @Nullable Integer value, int defaultValue, int min, int max) {
        int resolved = Objects.requireNonNullElse(value, defaultValue);
        if (resolved < min || resolved > max) {
            throw new ConfigurationException(
                file,
                key + " must be between " + min + " and " + max + ", was " + resolved
            );
        }
        return resolved;
    }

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
