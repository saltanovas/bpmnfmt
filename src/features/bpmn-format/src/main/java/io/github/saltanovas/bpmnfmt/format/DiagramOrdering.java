package io.github.saltanovas.bpmnfmt.format;

import com.ctc.wstx.stax.WstxInputFactory;
import io.github.saltanovas.bpmnfmt.model.SourceSpan;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import org.codehaus.stax2.LocationInfo;
import org.codehaus.stax2.XMLStreamReader2;
import org.jspecify.annotations.Nullable;

/**
 * Sorts the shapes and edges of every diagram plane in the order their BPMN elements are declared.
 *
 * <p>
 * Run after the flow elements were reordered, so the diagram follows the same reading order: pools
 * and lanes first, then the flow nodes as the process runs, then the sequence flows. Elements are
 * moved by cutting and pasting their original text in chunks (see {@link TextChunks}); shapes
 * declared for the same element keep their relative order. A plane is left as it is, with a
 * warning, if a shape refers to no declared element, or if anything other than whitespace and
 * comments separates its shapes.
 */
final class DiagramOrdering {
    static final String BPMN = "http://www.omg.org/spec/BPMN/20100524/MODEL";
    static final String BPMNDI = "http://www.omg.org/spec/BPMN/20100524/DI";

    private final String text;
    private final List<String> warnings = new ArrayList<>();
    private final Map<String, Integer> declarationIndex = new HashMap<>();
    private final List<Plane> planes = new ArrayList<>();

    private DiagramOrdering(String text) {
        this.text = text;
    }

    static Result apply(String text) {
        DiagramOrdering ordering = new DiagramOrdering(text);
        return new Result(ordering.run(), ordering.warnings);
    }

    record Result(String text, List<String> warnings) {}

    private String run() {
        read();
        StringBuilder result = new StringBuilder(text.length());
        int position = 0;
        for (Plane plane : planes) {
            List<Integer> sorted = sorted(plane);
            if (sorted == null) {
                continue;
            }
            List<Integer> boundaries = TextChunks
                .boundaries(text, plane.shapes.stream().map(Shape::span).toList());
            result.append(text, position, boundaries.get(0));
            for (int index : sorted) {
                result.append(text, boundaries.get(index), boundaries.get(index + 1));
            }
            position = boundaries.get(boundaries.size() - 1);
        }
        return result.append(text, position, text.length()).toString();
    }

    /**
     * The positions of the plane's shapes in declaration order, or {@code null} if the plane must
     * stay as it is.
     */
    private @Nullable List<Integer> sorted(Plane plane) {
        if (plane.shapes.size() < 2) {
            return null;
        }
        for (Shape shape : plane.shapes) {
            if (shape.element == null || !declarationIndex.containsKey(shape.element)) {
                warnings.add(
                    "Diagram " + plane.name + " was not sorted: a shape or edge refers to no"
                        + " declared element (" + shape.element + ")"
                );
                return null;
            }
        }
        if (
            !TextChunks.separatedOnlyByWhitespaceAndComments(
                text,
                plane.shapes.stream().map(Shape::span).toList()
            )
        ) {
            warnings.add(
                "Diagram " + plane.name + " was not sorted: it contains text between its shapes"
            );
            return null;
        }
        List<Integer> order = new ArrayList<>(plane.shapes.size());
        for (int i = 0; i < plane.shapes.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingInt(i -> declarationIndex(plane.shapes.get(i))));
        return order;
    }

    private int declarationIndex(Shape shape) {
        Integer index = shape.element == null ? null : declarationIndex.get(shape.element);
        return index == null ? Integer.MAX_VALUE : index;
    }

    private void read() {
        // The plane each open element is, or null; ArrayDeque cannot hold null.
        List<@Nullable Plane> open = new ArrayList<>();
        Deque<Integer> starts = new ArrayDeque<>();
        Deque<Integer> startTagEnds = new ArrayDeque<>();
        XMLStreamReader2 reader = null;
        try {
            reader = (XMLStreamReader2) factory().createXMLStreamReader(new StringReader(text));
            while (reader.hasNext()) {
                int event = reader.next();
                LocationInfo location = reader.getLocationInfo();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    String namespace = reader.getNamespaceURI();
                    if (BPMN.equals(namespace)) {
                        String id = reader.getAttributeValue(null, "id");
                        if (id != null) {
                            declarationIndex.putIfAbsent(id, declarationIndex.size());
                        }
                    }
                    boolean isPlane = BPMNDI.equals(namespace)
                                      && "BPMNPlane".equals(reader.getLocalName());
                    if (isPlane) {
                        Plane plane = new Plane(
                            String.valueOf(reader.getAttributeValue(null, "bpmnElement"))
                        );
                        planes.add(plane);
                    }
                    Plane parent = open.isEmpty() ? null : open.get(open.size() - 1);
                    if (parent != null) {
                        parent.pending = reader.getAttributeValue(null, "bpmnElement");
                    }
                    open.add(isPlane ? planes.get(planes.size() - 1) : null);
                    starts.push((int) location.getStartingCharOffset());
                    startTagEnds.push((int) location.getEndingCharOffset());
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    open.remove(open.size() - 1);
                    int start = starts.pop();
                    // An empty element (<a/>) reports its end at the start tag's offsets.
                    int end = Math.max((int) location.getEndingCharOffset(), startTagEnds.pop());
                    Plane parent = open.isEmpty() ? null : open.get(open.size() - 1);
                    if (parent != null) {
                        parent.shapes.add(new Shape(parent.pending, new SourceSpan(start, end)));
                    }
                }
            }
        } catch (XMLStreamException e) {
            throw new BpmnFormatException("Formatting produced XML that cannot be read", e);
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (XMLStreamException e) {
                    // Reading a String cannot leak resources; nothing to report.
                }
            }
        }
    }

    private static XMLInputFactory factory() {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        return factory;
    }

    private static final class Plane {
        final String name;
        final List<Shape> shapes = new ArrayList<>();
        @Nullable
        String pending;

        Plane(String name) {
            this.name = name;
        }
    }

    private record Shape(@Nullable String element, SourceSpan span) {}
}
