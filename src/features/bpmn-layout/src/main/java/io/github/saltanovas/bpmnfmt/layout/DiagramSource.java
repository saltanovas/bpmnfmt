package io.github.saltanovas.bpmnfmt.layout;

import com.ctc.wstx.stax.WstxInputFactory;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import org.codehaus.stax2.LocationInfo;
import org.codehaus.stax2.XMLStreamReader2;
import org.jspecify.annotations.Nullable;

/**
 * Where the diagrams of a document are written in its text: each diagram, and for each shape and
 * edge the tags that hold its coordinates.
 *
 * <p>
 * The document was already read safely as a {@code BpmnDocument}, so it is well-formed and has no
 * document type declaration.
 */
final class DiagramSource {
    private static final String BPMNDI = "http://www.omg.org/spec/BPMN/20100524/DI";
    private static final String DC = "http://www.omg.org/spec/DD/20100524/DC";
    private static final String DI = "http://www.omg.org/spec/DD/20100524/DI";

    /**
     * A {@code BPMNShape}.
     *
     * @param element
     *            the id of the BPMN element it draws, or {@code null} if it names none
     * @param bounds
     *            the start tag of its {@code dc:Bounds}
     * @param labelBounds
     *            the start tag of its label's {@code dc:Bounds}, if it has a label with bounds
     * @param isExpanded
     *            whether it says {@code isExpanded="true"}: a subprocess drawn with its content
     * @param isVertical
     *            whether it says {@code isHorizontal="false"}: a pool or lane drawn top to bottom
     */
    record Shape(
        @Nullable String element,
        SourceSpan bounds,
        @Nullable SourceSpan labelBounds,
        boolean isExpanded,
        boolean isVertical
    ) {}

    /**
     * A {@code BPMNEdge}.
     *
     * @param element
     *            the id of the BPMN element it draws, or {@code null} if it names none
     * @param waypoints
     *            its {@code di:waypoint} elements, in order
     * @param labelBounds
     *            the start tag of its label's {@code dc:Bounds}, if it has a label with bounds
     */
    record Edge(
        @Nullable String element,
        List<SourceSpan> waypoints,
        @Nullable SourceSpan labelBounds
    ) {}

    private final List<SourceSpan> diagrams = new ArrayList<>();
    private final List<Shape> shapes = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();

    private DiagramSource() {}

    /** The {@code BPMNDiagram} elements, in document order. */
    List<SourceSpan> diagrams() {
        return List.copyOf(diagrams);
    }

    List<Shape> shapes() {
        return List.copyOf(shapes);
    }

    List<Edge> edges() {
        return List.copyOf(edges);
    }

    static DiagramSource read(String text) {
        DiagramSource source = new DiagramSource();
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        XMLStreamReader2 reader = null;
        try {
            reader = (XMLStreamReader2) factory.createXMLStreamReader(new StringReader(text));
            source.collect(reader);
        } catch (XMLStreamException e) {
            throw new IllegalStateException(
                "A document that was read safely is not well-formed",
                e
            );
        } finally {
            close(reader);
        }
        return source;
    }

    /** One open element; diagram parts fill in what they find inside. */
    private static final class Open {
        final String namespace;
        final String name;
        final int start;
        final int startTagEnd;
        final @Nullable String bpmnElement;
        final boolean isExpanded;
        final boolean isVertical;
        @Nullable
        SourceSpan bounds;
        @Nullable
        SourceSpan labelBounds;
        final List<SourceSpan> waypoints = new ArrayList<>();

        Open(
            String namespace,
            String name,
            int start,
            int startTagEnd,
            @Nullable String element,
            boolean isExpanded,
            boolean isVertical
        ) {
            this.namespace = namespace;
            this.name = name;
            this.start = start;
            this.startTagEnd = startTagEnd;
            this.bpmnElement = element;
            this.isExpanded = isExpanded;
            this.isVertical = isVertical;
        }

        boolean isElement(String namespace, String name) {
            return this.namespace.equals(namespace) && this.name.equals(name);
        }
    }

    private void collect(XMLStreamReader2 reader) throws XMLStreamException {
        Deque<Open> open = new ArrayDeque<>();
        while (reader.hasNext()) {
            int event = reader.next();
            LocationInfo location = reader.getLocationInfo();
            if (event == XMLStreamConstants.START_ELEMENT) {
                String namespace = Objects.requireNonNullElse(reader.getNamespaceURI(), "");
                boolean isDi = BPMNDI.equals(namespace);
                open.push(
                    new Open(
                        namespace,
                        reader.getLocalName(),
                        (int) location.getStartingCharOffset(),
                        (int) location.getEndingCharOffset(),
                        isDi ? reader.getAttributeValue(null, "bpmnElement") : null,
                        isDi && "true".equals(reader.getAttributeValue(null, "isExpanded")),
                        isDi && "false".equals(reader.getAttributeValue(null, "isHorizontal"))
                    )
                );
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                Open element = open.pop();
                // An empty element (<a/>) reports its end at the start tag's offsets.
                int end = Math.max((int) location.getEndingCharOffset(), element.startTagEnd);
                closed(element, end, open.peek());
            }
        }
    }

    private void closed(Open element, int end, @Nullable Open parent) {
        if (element.isElement(BPMNDI, "BPMNDiagram")) {
            diagrams.add(new SourceSpan(element.start, end));
        } else if (element.isElement(BPMNDI, "BPMNShape")) {
            shapes.add(
                new Shape(
                    element.bpmnElement,
                    Objects.requireNonNull(element.bounds, "BPMNShape without dc:Bounds"),
                    element.labelBounds,
                    element.isExpanded,
                    element.isVertical
                )
            );
        } else if (element.isElement(BPMNDI, "BPMNEdge")) {
            edges.add(
                new Edge(element.bpmnElement, List.copyOf(element.waypoints), element.labelBounds)
            );
        } else if (parent == null) {
            return;
        } else if (element.isElement(DC, "Bounds")) {
            parent.bounds = new SourceSpan(element.start, element.startTagEnd);
        } else if (element.isElement(BPMNDI, "BPMNLabel")) {
            parent.labelBounds = element.bounds;
        } else if (element.isElement(DI, "waypoint")) {
            parent.waypoints.add(new SourceSpan(element.start, end));
        }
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
}
