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
    private final Content content;

    private ConfigurationParser(Path file, Content content) {
        this.file = file;
        this.content = content;
    }

    static Configuration parse(Path file, String yaml) {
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

        return new ConfigurationParser(file, content).buildConfiguration();
    }

    private Configuration buildConfiguration() {
        validateVersion();
        return new Configuration(resolveFormatOptions(), resolveLayoutOptions());
    }

    private void validateVersion() {
        if (content.version() == null) {
            throw new ConfigurationException(file, "\"version: " + SUPPORTED_VERSION + "\" is missing");
        }
        if (content.version() != SUPPORTED_VERSION) {
            throw new ConfigurationException(file, "version " + content.version() + " is not supported");
        }
    }

    private FormatOptions resolveFormatOptions() {
        return new FormatOptions(resolve(NumericProperty.INDENTATION));
    }

    private LayoutOptions resolveLayoutOptions() {
        return new LayoutOptions(
            resolve(NumericProperty.HORIZONTAL_SPACING),
            resolve(NumericProperty.VERTICAL_SPACING),
            resolve(NumericProperty.ACTIVITY_WIDTH),
            resolve(NumericProperty.ACTIVITY_HEIGHT),
            resolve(NumericProperty.GATEWAY_SIZE),
            resolve(NumericProperty.EVENT_SIZE),
            resolve(NumericProperty.GRID_SIZE),
            resolve(NumericProperty.SUBPROCESS_PADDING)
        );
    }

    private int resolve(NumericProperty property) {
        int resolved = Objects.requireNonNullElse(property.accessor().apply(content), property.defaultValue());
        if (resolved < property.min() || resolved > property.max()) {
            throw new ConfigurationException(
                file,
                property.key() + " must be between " + property.min() + " and " + property.max() + ", was " + resolved
            );
        }
        return resolved;
    }

    private static <T, R> @Nullable R readProperty(@Nullable T section, Function<T, @Nullable R> accessor) {
        return section == null ? null : accessor.apply(section);
    }

    private record NumericProperty(
        String key,
        int defaultValue,
        int min,
        int max,
        Function<Content, @Nullable Integer> accessor
    ) {
        private static final NumericProperty INDENTATION = new NumericProperty(
            "format.indentation",
            Configuration.defaults().format().indentSize(),
            FormatOptions.MIN_INDENT_SIZE,
            FormatOptions.MAX_INDENT_SIZE,
            content -> readProperty(content.format(), f -> f.indentation())
        );

        private static final NumericProperty HORIZONTAL_SPACING = new NumericProperty(
            "layout.spacing.horizontal",
            Configuration.defaults().layout().horizontalSpacing(),
            LayoutOptions.MIN_SPACING,
            LayoutOptions.MAX_SPACING,
            content -> readProperty(content.layout(), l -> readProperty(l.spacing(), s -> s.horizontal()))
        );

        private static final NumericProperty VERTICAL_SPACING = new NumericProperty(
            "layout.spacing.vertical",
            Configuration.defaults().layout().verticalSpacing(),
            LayoutOptions.MIN_SPACING,
            LayoutOptions.MAX_SPACING,
            content -> readProperty(content.layout(), l -> readProperty(l.spacing(), s -> s.vertical()))
        );

        private static final NumericProperty ACTIVITY_WIDTH = new NumericProperty(
            "layout.activity.width",
            Configuration.defaults().layout().activityWidth(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE,
            content -> readProperty(content.layout(), l -> readProperty(l.activity(), a -> a.width()))
        );

        private static final NumericProperty ACTIVITY_HEIGHT = new NumericProperty(
            "layout.activity.height",
            Configuration.defaults().layout().activityHeight(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE,
            content -> readProperty(content.layout(), l -> readProperty(l.activity(), a -> a.height()))
        );

        private static final NumericProperty GATEWAY_SIZE = new NumericProperty(
            "layout.gateway.size",
            Configuration.defaults().layout().gatewaySize(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE,
            content -> readProperty(content.layout(), l -> readProperty(l.gateway(), g -> g.size()))
        );

        private static final NumericProperty EVENT_SIZE = new NumericProperty(
            "layout.event.size",
            Configuration.defaults().layout().eventSize(),
            LayoutOptions.MIN_SIZE,
            LayoutOptions.MAX_SIZE,
            content -> readProperty(content.layout(), l -> readProperty(l.event(), e -> e.size()))
        );

        private static final NumericProperty GRID_SIZE = new NumericProperty(
            "layout.grid.size",
            Configuration.defaults().layout().gridSize(),
            LayoutOptions.MIN_GRID,
            LayoutOptions.MAX_GRID,
            content -> readProperty(content.layout(), l -> readProperty(l.grid(), g -> g.size()))
        );

        private static final NumericProperty SUBPROCESS_PADDING = new NumericProperty(
            "layout.subprocess.padding",
            Configuration.defaults().layout().subprocessPadding(),
            LayoutOptions.MIN_SPACING,
            LayoutOptions.MAX_SPACING,
            content -> readProperty(content.layout(), l -> readProperty(l.subprocess(), s -> s.padding()))
        );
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
