package io.github.saltanovas.bpmnfmt.config;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;

/**
 * Settings for every bpmnfmt operation.
 *
 * @param format
 *            settings for the XML formatter
 */
public record Configuration(FormatOptions format) {
    /** The settings used when there is no configuration file. */
    public static Configuration defaults() {
        return new Configuration(FormatOptions.defaults());
    }
}
