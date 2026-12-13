package io.github.saltanovas.bpmnfmt.config;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;

/**
 * Settings for every bpmnfmt operation.
 *
 * @param format
 *            settings for the XML formatter
 * @param layout
 *            settings for the diagram layout
 */
public record Configuration(FormatOptions format, LayoutOptions layout) {
    /** The settings used when there is no configuration file. */
    public static Configuration defaults() {
        return new Configuration(FormatOptions.defaults(), LayoutOptions.defaults());
    }
}
