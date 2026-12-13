package io.github.saltanovas.bpmnfmt.format;

/**
 * Formatting produced a result that failed the safety check, so no result is returned. The input is
 * unaffected. This indicates a bug in the formatter, not a problem with the document.
 */
public final class BpmnFormatException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    BpmnFormatException(String message) {
        super(message);
    }

    BpmnFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
