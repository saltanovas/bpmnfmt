package bpmnfmt.experiments;

import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import org.codehaus.stax2.LocationInfo;
import org.codehaus.stax2.XMLStreamReader2;

/**
 * Element tree with exact character offsets into the original source text, read with Woodstox
 * (the JDK StAX implementation reports wrong character offsets, see the findings document). Used to move original text spans instead of re-serialising a DOM.
 *
 * <p>{@code chunkStart} is where the element's movable chunk begins: the end of the previous
 * sibling (or of the parent's start tag), so that leading whitespace and comments travel with
 * the element.
 */
record SourceTree(String source, Element root) {

  record Element(String namespace, String localName, String id, int chunkStart, int start,
      int end, List<Element> children) {

    String text(String source) {
      return source.substring(start, end);
    }
  }

  static XMLInputFactory secureFactory() {
    XMLInputFactory factory = new com.ctc.wstx.stax.WstxInputFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
    factory.setProperty(XMLInputFactory.IS_COALESCING, false);
    return factory;
  }

  static SourceTree parse(String source) {
    try {
      XMLStreamReader2 reader =
          (XMLStreamReader2) secureFactory().createXMLStreamReader(new StringReader(source));
      Deque<Builder> open = new ArrayDeque<>();
      Builder root = null;
      int lastSiblingEnd = 0;
      while (reader.hasNext()) {
        int event = reader.next();
        LocationInfo location = reader.getLocationInfo();
        int eventStart = (int) location.getStartingCharOffset();
        int eventEnd = (int) location.getEndingCharOffset();
        switch (event) {
          case XMLStreamConstants.START_ELEMENT -> {
            Builder builder = new Builder(reader.getNamespaceURI(), reader.getLocalName(),
                reader.getAttributeValue(null, "id"), lastSiblingEnd, eventStart);
            if (open.isEmpty()) {
              root = builder;
            } else {
              open.peek().children.add(builder);
            }
            open.push(builder);
            builder.startTagEnd = eventEnd;
            lastSiblingEnd = eventEnd;
          }
          case XMLStreamConstants.END_ELEMENT -> {
            Builder closed = open.pop();
            // An empty element (<a/>) reports its END_ELEMENT at the start tag's offsets.
            closed.end = Math.max(eventEnd, closed.startTagEnd);
            lastSiblingEnd = closed.end;
          }
          default -> { }
        }
      }
      return new SourceTree(source, root.build(source));
    } catch (XMLStreamException e) {
      throw new IllegalArgumentException("Cannot read BPMN source", e);
    }
  }

  private static final class Builder {
    final String namespace;
    final String localName;
    final String id;
    final int chunkStart;
    final int start;
    int startTagEnd;
    int end;
    final List<Builder> children = new ArrayList<>();

    Builder(String namespace, String localName, String id, int chunkStart, int start) {
      this.namespace = namespace;
      this.localName = localName;
      this.id = id;
      this.chunkStart = chunkStart;
      this.start = start;
    }

    Element build(String source) {
      String text = source.substring(start, end);
      if (!text.startsWith("<") || !text.endsWith(">")) {
        throw new IllegalStateException("Offset mismatch for " + localName + ": " + text);
      }
      return new Element(namespace, localName, id, chunkStart, start, end,
          children.stream().map(child -> child.build(source)).toList());
    }
  }
}
