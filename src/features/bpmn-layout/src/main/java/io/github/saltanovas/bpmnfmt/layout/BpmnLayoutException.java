package io.github.saltanovas.bpmnfmt.layout;

import org.jspecify.annotations.Nullable;

/**
 * A document could not be laid out, so no result is returned and the input is unaffected.
 *
 * <p>
 * {@link #isUnsupported()} tells the two causes apart: the document uses something layout can't
 * handle yet (a limitation, explained in the message), or the result failed the safety check (a bug
 * in bpmnfmt).
 */
public final class BpmnLayoutException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final boolean isUnsupported;

    private BpmnLayoutException(String message, boolean isUnsupported, @Nullable Throwable cause) {
        super(message, cause);
        this.isUnsupported = isUnsupported;
    }

    static BpmnLayoutException unsupported(String reason) {
        return new BpmnLayoutException(reason, true, null);
    }

    static BpmnLayoutException failedCheck(String reason, @Nullable Throwable cause) {
        return new BpmnLayoutException(reason, false, cause);
    }

    /** Whether the document uses something layout doesn't support yet. */
    public boolean isUnsupported() {
        return isUnsupported;
    }
}
