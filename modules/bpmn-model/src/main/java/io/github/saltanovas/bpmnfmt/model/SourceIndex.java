package io.github.saltanovas.bpmnfmt.model;

import com.ctc.wstx.stax.WstxInputFactory;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.xml.stream.Location;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import org.codehaus.stax2.LocationInfo;
import org.codehaus.stax2.XMLStreamReader2;
import org.jspecify.annotations.Nullable;

/**
 * Source spans of the BPMN elements of a document, keyed by id.
 *
 * <p>
 * Woodstox is used because it reports exact character offsets; the JDK's StAX implementation does
 * not. Reading also checks well-formedness and refuses document type declarations, so no entity is
 * ever expanded and nothing is fetched.
 */
final class SourceIndex {

    static final String BPMN_NAMESPACE = "http://www.omg.org/spec/BPMN/20100524/MODEL";

    private final Map<String, SourceSpan> spansById;

    private SourceIndex(Map<String, SourceSpan> spansById) {
        this.spansById = spansById;
    }

    Optional<SourceSpan> span(String id) {
        return Optional.ofNullable(spansById.get(id));
    }

    static SourceIndex read(String text) {
        Map<String, SourceSpan> spans = new HashMap<>();
        Deque<OpenElement> open = new ArrayDeque<>();
        XMLStreamReader2 reader = null;
        try {
            reader = (XMLStreamReader2) secureFactory()
                .createXMLStreamReader(new StringReader(text));
            while (reader.hasNext()) {
                int event = reader.next();
                LocationInfo location = reader.getLocationInfo();
                switch (event) {
                    case XMLStreamConstants.DTD -> throw refusal(
                        "DOCTYPE declarations are not supported",
                        reader.getLocation()
                    );
                    case XMLStreamConstants.START_ELEMENT -> {
                        String id = BPMN_NAMESPACE.equals(reader.getNamespaceURI())
                            ? reader.getAttributeValue(null, "id")
                            : null;
                        open.push(
                            new OpenElement(
                                id,
                                (int) location.getStartingCharOffset(),
                                (int) location.getEndingCharOffset()
                            )
                        );
                    }
                    case XMLStreamConstants.END_ELEMENT -> {
                        OpenElement element = open.pop();
                        if (element.id != null) {
                            // An empty element (<a/>) reports its end at the start tag's offsets.
                            int end = Math
                                .max((int) location.getEndingCharOffset(), element.startTagEnd);
                            SourceSpan previous = spans
                                .put(element.id, new SourceSpan(element.start, end));
                            if (previous != null) {
                                throw refusal(
                                    "Duplicate BPMN id \"" + element.id + "\"",
                                    reader.getLocation()
                                );
                            }
                        }
                    }
                    default -> {
                        // Text, comments and processing instructions have no id.
                    }
                }
            }
            return new SourceIndex(Map.copyOf(spans));
        } catch (XMLStreamException e) {
            Location location = e.getLocation();
            throw new BpmnDocumentException(
                "The document is not well-formed XML: " + stripLocation(e.getMessage()),
                location == null ? -1 : location.getLineNumber(),
                location == null ? -1 : location.getColumnNumber(),
                e
            );
        } finally {
            close(reader);
        }
    }

    private static XMLInputFactory secureFactory() {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        return factory;
    }

    private static BpmnDocumentException refusal(String reason, Location location) {
        return new BpmnDocumentException(
            reason,
            location.getLineNumber(),
            location.getColumnNumber(),
            null
        );
    }

    /** Woodstox appends " at [row,col {unknown-source}]: [l,c]" to its messages. */
    private static String stripLocation(@Nullable String message) {
        if (message == null) {
            return "unknown error";
        }
        String firstLine = message.lines().findFirst().orElse(message);
        return firstLine.replaceFirst("^ParseError at \\[row,col\\]:\\[\\d+,\\d+\\]\\s*", "")
            .trim();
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

    private record OpenElement(@Nullable String id, int start, int startTagEnd) {}
}
