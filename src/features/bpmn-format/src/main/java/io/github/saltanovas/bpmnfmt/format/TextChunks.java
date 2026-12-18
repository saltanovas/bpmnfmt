package io.github.saltanovas.bpmnfmt.format;

import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a run of sibling elements into chunks that can be moved around without changing a character.
 *
 * <p>
 * A chunk starts at the first line break after the previous element, so it carries the element's
 * indentation and any comment lines directly above it, and ends at the first line break after the
 * element, so a comment on the element's own line stays with it.
 */
final class TextChunks {
    private TextChunks() {}

    /**
     * The {@code n + 1} boundaries of the chunks around {@code n} sibling elements, given in
     * document order.
     */
    static List<Integer> boundaries(String text, List<SourceSpan> elements) {
        List<Integer> boundaries = new ArrayList<>(elements.size() + 1);
        boundaries.add(leadingBoundary(text, elements.get(0).start()));
        for (int i = 1; i < elements.size(); i++) {
            boundaries.add(lineBreakOr(text, elements.get(i - 1).end(), elements.get(i).start()));
        }
        int last = elements.get(elements.size() - 1).end();
        boundaries.add(lineBreakOr(text, last, skipWhitespaceAndComments(text, last)));
        return boundaries;
    }

    /** Whether only whitespace and comments separate the elements, so they can be moved. */
    static boolean isSeparatedOnlyByWhitespaceAndComments(String text, List<SourceSpan> elements) {
        for (int i = 1; i < elements.size(); i++) {
            int from = elements.get(i - 1).end();
            if (skipWhitespaceAndComments(text, from) < elements.get(i).start()) {
                return false;
            }
        }
        return true;
    }

    /** Skips back over whitespace and comments, then takes the first line break. */
    private static int leadingBoundary(String text, int elementStart) {
        int before = skipWhitespaceAndCommentsBackwards(text, elementStart);
        return lineBreakOr(text, before, elementStart);
    }

    /** The first line break in the range, or {@code from} if there is none. */
    private static int lineBreakOr(String text, int from, int to) {
        int at = XmlText.lineBreakAt(text, from, to);
        return at < 0 ? from : at;
    }

    /** The position after any whitespace and comments starting at {@code from}. */
    private static int skipWhitespaceAndComments(String text, int from) {
        int position = from;
        while (true) {
            while (position < text.length() && XmlText.isWhitespace(text.charAt(position))) {
                position++;
            }
            if (!text.startsWith("<!--", position)) {
                return position;
            }
            position = text.indexOf("-->", position) + 3;
        }
    }

    /** The position before any whitespace and comments that end at {@code to}. */
    private static int skipWhitespaceAndCommentsBackwards(String text, int to) {
        int position = to;
        while (true) {
            while (position > 0 && XmlText.isWhitespace(text.charAt(position - 1))) {
                position--;
            }
            if (!text.startsWith("-->", position - 3)) {
                return position;
            }
            position = text.lastIndexOf("<!--", position - 3);
        }
    }
}
