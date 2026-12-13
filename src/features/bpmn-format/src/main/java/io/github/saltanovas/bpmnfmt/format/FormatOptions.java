package io.github.saltanovas.bpmnfmt.format;

/**
 * Settings for {@link BpmnFormatter}.
 *
 * @param indentSize
 *            spaces per nesting level; Camunda Modeler uses 2
 */
public record FormatOptions(int indentSize) {
    /** The largest indentation accepted. */
    public static final int MAX_INDENT_SIZE = 8;

    /** Rejects indentation outside 0 to {@link #MAX_INDENT_SIZE}. */
    public FormatOptions {
        if (indentSize < 0 || indentSize > MAX_INDENT_SIZE) {
            throw new IllegalArgumentException(
                "indentSize must be between 0 and " + MAX_INDENT_SIZE + ", was " + indentSize
            );
        }
    }

    /** Two-space indentation, as Camunda Modeler writes it. */
    public static FormatOptions defaults() {
        return new FormatOptions(2);
    }
}
