package io.github.saltanovas.bpmnfmt.model;

/**
 * A range of characters in a document's decoded text, from the {@code <} of an element's start tag
 * to just after the {@code >} of its end tag.
 *
 * @param start
 *            index of the first character
 * @param end
 *            index after the last character
 */
public record SourceSpan(int start, int end) {

    /** Rejects negative or reversed ranges. */
    public SourceSpan {
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("Invalid span " + start + ".." + end);
        }
    }

    /** The characters of this span in {@code text}. */
    public String of(String text) {
        return text.substring(start, end);
    }
}
