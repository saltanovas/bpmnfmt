package io.github.saltanovas.bpmnfmt.config;

import io.github.saltanovas.bpmnfmt.format.FormatOptions;
import io.github.saltanovas.bpmnfmt.layout.LayoutOptions;

/**
 * Settings for every bpmnfmt operation.
 *
 * @param format settings for the XML formatter
 * @param layout settings for the diagram layout
 */
public record Configuration(FormatOptions format, LayoutOptions layout) {
    /** The sizes, grid and indentation are Camunda Modeler's, and the gaps are like the ones it leaves. */
    private static final Configuration DEFAULT_CONFIGURATION = new Configuration(
        new FormatOptions(2),
        new LayoutOptions(50, 40, 100, 80, 50, 36, 10, 30)
    );

    static Configuration defaults() {
        return DEFAULT_CONFIGURATION;
    }
}
