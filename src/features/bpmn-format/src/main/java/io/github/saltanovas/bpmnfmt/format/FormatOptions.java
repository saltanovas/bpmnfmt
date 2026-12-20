package io.github.saltanovas.bpmnfmt.format;

/**
 * Settings for {@link BpmnFormatter}.
 *
 * @param indentSize spaces per nesting level; Camunda Modeler uses 2
 */
public record FormatOptions(int indentSize) {
    public static final int MIN_INDENT_SIZE = 0;
    public static final int MAX_INDENT_SIZE = 8;

    /** Rejects indentation outside {@link #MIN_INDENT_SIZE} to {@link #MAX_INDENT_SIZE}. */
    public FormatOptions {
        if (indentSize < MIN_INDENT_SIZE || indentSize > MAX_INDENT_SIZE) {
            throw new IllegalArgumentException(
                "indentSize must be between " + MIN_INDENT_SIZE + " and " + MAX_INDENT_SIZE + ", was " + indentSize
            );
        }
    }
}
