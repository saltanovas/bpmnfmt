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
        return new FormatOptions(resolve(NumericProperty.INDENTATION, section, f -> f.indentation()));
    }

    private LayoutOptions resolveLayoutOptions(Content.@Nullable LayoutSection section) {
        if (section == null) {
            return Configuration.defaults().layout();
        }
        return new LayoutOptions(
            resolve(NumericProperty.HORIZONTAL_SPACING, section.spacing(), s -> s.horizontal()),
            resolve(NumericProperty.VERTICAL_SPACING, section.spacing(), s -> s.vertical()),
            resolve(NumericProperty.ACTIVITY_WIDTH, section.activity(), a -> a.width()),
            resolve(NumericProperty.ACTIVITY_HEIGHT, section.activity(), a -> a.height()),
            resolve(NumericProperty.GATEWAY_SIZE, section.gateway(), g -> g.size()),
            resolve(NumericProperty.EVENT_SIZE, section.event(), e -> e.size()),
            resolve(NumericProperty.GRID_SIZE, section.grid(), g -> g.size()),
            resolve(NumericProperty.SUBPROCESS_PADDING, section.subprocess(), s -> s.padding())
        );
    }

    private <T> int resolve(
        NumericProperty property,
        @Nullable T section,
        Function<T, @Nullable Integer> accessor
    ) {
        Integer value = section == null ? null : accessor.apply(section);
        int resolved = Objects.requireNonNullElse(value, property.defaultValue);
        if (resolved < property.min || resolved > property.max) {
            throw new ConfigurationException(
                file,
                property.key + " must be between " + property.min + " and " + property.max + ", was " + resolved
            );
        }
        return resolved;
    }

    private enum NumericProperty {
        INDENTATION(
            "format.indentation",
            Configuration.defaults().format().indentSize(),
            FormatOptions.MIN_INDENT_SIZE,
            FormatOptions.MAX_INDENT_SIZE
        ),
        HORIZONTAL_SPACING(
            "layout.spacing.horizontal",
            Configuration.defaults().layout().horizontalSpacing(),
            LayoutOptions.MIN_SPACING,
            LayoutOptions.MAX_SPACING
        ),
        VERTICAL_SPACING(
            "layout.spacing.vertical",
            Configuration.defaults().layout().verticalSpacing(),
            LayoutOptions.MIN_SPACING,
            LayoutOptions.MAX_SPACING
        ),
        ACTIVITY_WIDTH(
            "layout.activity.width",
            Configuration.defaults().layout().activityWidth(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE
        ),
        ACTIVITY_HEIGHT(
            "layout.activity.height",
            Configuration.defaults().layout().activityHeight(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE
        ),
        GATEWAY_SIZE(
            "layout.gateway.size",
            Configuration.defaults().layout().gatewaySize(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE
        ),
        EVENT_SIZE(
            "layout.event.size",
            Configuration.defaults().layout().eventSize(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE
        ),
        GRID_SIZE(
            "layout.grid.size",
            Configuration.defaults().layout().gridSize(),
            LayoutOptions.MIN_GRID,
            LayoutOptions.MAX_GRID
        ),
        SUBPROCESS_PADDING(
            "layout.subprocess.padding",
            Configuration.defaults().layout().subprocessPadding(),
            LayoutOptions.MIN_SPACING,
            LayoutOptions.MAX_SPACING
        );

        private final String key;
        private final int defaultValue;
        private final int min;
        private final int max;

        NumericProperty(String key, int defaultValue, int min, int max) {
            this.key = key;
            this.defaultValue = defaultValue;
            this.min = min;
            this.max = max;
        }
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
