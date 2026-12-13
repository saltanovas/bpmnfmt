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
    static boolean separatedOnlyByWhitespaceAndComments(String text, List<SourceSpan> elements) {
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
        int position = elementStart;
        while (true) {
            int beforeSpace = position;
            while (beforeSpace > 0 && Character.isWhitespace(text.charAt(beforeSpace - 1))) {
                beforeSpace--;
            }
            if (beforeSpace >= 3 && text.startsWith("-->", beforeSpace - 3)) {
                position = text.lastIndexOf("<!--", beforeSpace - 3);
            } else {
                return lineBreakOr(text, beforeSpace, elementStart);
            }
        }
    }

    /** The first line break in the range, or {@code from} if there is none. */
    private static int lineBreakOr(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                return i;
            }
        }
        return from;
    }

    private static int skipWhitespaceAndComments(String text, int from) {
        int position = from;
        while (true) {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
            if (text.startsWith("<!--", position)) {
                position = text.indexOf("-->", position) + 3;
            } else {
                return position;
            }
        }
    }
}
