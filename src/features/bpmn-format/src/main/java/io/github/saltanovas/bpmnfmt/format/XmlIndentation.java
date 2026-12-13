package io.github.saltanovas.bpmnfmt.format;

import com.ctc.wstx.stax.WstxInputFactory;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import org.codehaus.stax2.LocationInfo;
import org.codehaus.stax2.XMLStreamReader2;
import org.jspecify.annotations.Nullable;

/**
 * Re-indents the whitespace between elements.
 *
 * <p>
 * Only whitespace that separates markup inside an element whose content is other elements (and
 * comments) is touched, and only where it already contains a line break. Such whitespace becomes
 * one line break, written as the first line break it contained, followed by the indentation of the
 * next tag or comment. So blank lines between elements disappear, and nothing is ever split onto a
 * new line or joined.
 *
 * <p>
 * Left exactly as written: text and CDATA (scripts, conditions, documentation), every element that
 * contains any text, elements with {@code xml:space="preserve"}, the inside of tags and comments,
 * and everything outside the root element.
 */
final class XmlIndentation {
    private final String text;
    private final String indentUnit;
    private final List<Run> runs = new ArrayList<>();

    private XmlIndentation(String text, FormatOptions options) {
        this.text = text;
        this.indentUnit = " ".repeat(options.indentSize());
    }

    static String apply(String text, FormatOptions options) {
        return new XmlIndentation(text, options).run();
    }

    private String run() {
        Deque<Frame> open = new ArrayDeque<>();
        XMLStreamReader2 reader = null;
        try {
            reader = (XMLStreamReader2) factory().createXMLStreamReader(new StringReader(text));
            while (reader.hasNext()) {
                int event = reader.next();
                Frame frame = open.peek();
                switch (event) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        boolean inherited = frame != null && frame.preserve;
                        boolean preserve = inherited
                                           || "preserve".equals(
                                               reader.getAttributeValue(
                                                   XMLConstants.XML_NS_URI,
                                                   "space"
                                               )
                                           );
                        if (frame != null) {
                            frame.markup(open.size());
                        }
                        open.push(new Frame(preserve));
                    }
                    case XMLStreamConstants.END_ELEMENT -> {
                        Frame closed = open.pop();
                        closed.close(open.size());
                        if (closed.hasMarkup && !closed.hasText && !closed.preserve) {
                            runs.addAll(closed.runs);
                        }
                    }
                    case XMLStreamConstants.COMMENT, XMLStreamConstants.PROCESSING_INSTRUCTION -> {
                        if (frame != null) {
                            frame.markup(open.size());
                        }
                    }
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.SPACE -> {
                        if (frame != null) {
                            LocationInfo location = reader.getLocationInfo();
                            if (isWhitespace(reader.getText())) {
                                frame.whitespace(
                                    (int) location.getStartingCharOffset(),
                                    (int) location.getEndingCharOffset()
                                );
                            } else {
                                frame.hasText = true;
                            }
                        }
                    }
                    case XMLStreamConstants.CDATA, XMLStreamConstants.ENTITY_REFERENCE -> {
                        if (frame != null) {
                            frame.hasText = true;
                        }
                    }
                    default -> {
                        // The XML declaration and the end of the document carry no whitespace.
                    }
                }
            }
        } catch (XMLStreamException e) {
            throw new BpmnFormatException("Could not re-indent the document", e);
        } finally {
            close(reader);
        }
        return rewrite();
    }

    private String rewrite() {
        runs.sort((a, b) -> Integer.compare(a.start, b.start));
        StringBuilder result = new StringBuilder(text.length());
        int position = 0;
        for (Run run : runs) {
            String lineBreak = firstLineBreak(run.start, run.end);
            if (lineBreak != null) {
                result.append(text, position, run.start)
                    .append(lineBreak)
                    .append(indentUnit.repeat(run.depth));
                position = run.end;
            }
        }
        return result.append(text, position, text.length()).toString();
    }

    private @Nullable String firstLineBreak(int start, int end) {
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                return "\n";
            }
            if (c == '\r') {
                return i + 1 < end && text.charAt(i + 1) == '\n' ? "\r\n" : "\r";
            }
        }
        return null;
    }

    private static boolean isWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                return false;
            }
        }
        return true;
    }

    private static XMLInputFactory factory() {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, false);
        return factory;
    }

    private static void close(@Nullable XMLStreamReader2 reader) {
        if (reader != null) {
            try {
                reader.close();
            } catch (XMLStreamException e) {
                // Reading a String cannot leak resources; nothing to report.
            }
        }
    }

    /** A whitespace range and the nesting depth of the tag or comment that follows it. */
    private record Run(int start, int end, int depth) {}

    /** An open element and the whitespace found among its children so far. */
    private static final class Frame {
        final boolean preserve;
        final List<Run> runs = new ArrayList<>();
        boolean hasMarkup;
        boolean hasText;
        int pendingStart = -1;
        int pendingEnd = -1;

        Frame(boolean preserve) {
            this.preserve = preserve;
        }

        /** Whitespace, possibly reported in several pieces. */
        void whitespace(int start, int end) {
            if (pendingStart < 0) {
                pendingStart = start;
            }
            pendingEnd = end;
        }

        /** A child element, comment or processing instruction at the given depth starts. */
        void markup(int depth) {
            hasMarkup = true;
            flush(depth);
        }

        /** The element's end tag, at the given depth, follows. */
        void close(int depth) {
            flush(depth);
        }

        private void flush(int depth) {
            if (pendingStart >= 0) {
                runs.add(new Run(pendingStart, pendingEnd, depth));
                pendingStart = -1;
            }
        }
    }
}
