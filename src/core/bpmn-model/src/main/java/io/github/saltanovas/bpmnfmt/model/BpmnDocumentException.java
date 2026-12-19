package io.github.saltanovas.bpmnfmt.model;

import java.util.OptionalInt;

import org.jspecify.annotations.Nullable;

/**
 * The input cannot be processed safely: it is not UTF-8, not well-formed, contains a DOCTYPE, or is not valid against
 * the BPMN schema. The input must be left unchanged.
 */
public final class BpmnDocumentException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String reason;
    private final int line;
    private final int column;

    BpmnDocumentException(String reason) {
        this(reason, -1, -1, null);
    }

    BpmnDocumentException(String reason, int line, int column, @Nullable Throwable cause) {
        super(describe(reason, line, column), cause);
        this.reason = reason;
        this.line = line;
        this.column = column;
    }

    /** What is wrong, without the position. */
    public String reason() {
        return reason;
    }

    /** The 1-based line of the problem, if known. */
    public OptionalInt line() {
        return line > 0 ? OptionalInt.of(line) : OptionalInt.empty();
    }

    /** The 1-based column of the problem, if known. */
    public OptionalInt column() {
        return column > 0 ? OptionalInt.of(column) : OptionalInt.empty();
    }

    private static String describe(String reason, int line, int column) {
        if (line <= 0) {
            return reason;
        }
        return "line " + line + (column > 0 ? ", column " + column : "") + ": " + reason;
    }
}
