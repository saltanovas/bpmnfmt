package io.github.saltanovas.bpmnfmt.format;

/**
 * Facts about the text between XML tags: what counts as whitespace, and line breaks.
 *
 * <p>
 * Whitespace means exactly what XML means by it: space, tab, carriage return and line feed. Other Unicode spaces, such
 * as the ideographic space U+3000, are text and must never be changed.
 */
final class XmlText {
    private XmlText() {}

    static boolean isWhitespace(char c) {
        return c == ' '
               || c == '\t'
               || c == '\n'
               || c == '\r';
    }

    static boolean isWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!isWhitespace(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** Where the first line break between {@code from} and {@code to} starts, or -1. */
    static int lineBreakAt(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                return i;
            }
        }
        return -1;
    }

    /**
     * The line break starting at {@code at}, as written: {@code "\r\n"}, {@code "\r"} or {@code "\n"}.
     */
    static String lineBreak(String text, int at) {
        if (text.charAt(at) == '\n') {
            return "\n";
        }
        return text.startsWith("\r\n", at) ? "\r\n" : "\r";
    }
}
