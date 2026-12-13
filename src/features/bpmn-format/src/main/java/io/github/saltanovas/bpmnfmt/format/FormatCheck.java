package io.github.saltanovas.bpmnfmt.format;

import com.ctc.wstx.stax.WstxInputFactory;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.jspecify.annotations.Nullable;

/**
 * Checks that a formatted document differs from its input only in the ways formatting permits.
 *
 * <p>
 * Deliberately independent of the code that formats: it reads both documents into plain trees and
 * compares them. It allows exactly two kinds of difference:
 * <ul>
 * <li>whitespace between elements, inside elements that contain no text;
 * <li>the order of flow nodes (tasks, events, gateways, subprocesses) and comments directly inside
 * a process or subprocess;
 * <li>the order of shapes, edges and comments directly inside a diagram plane.
 * </ul>
 * Everything else must match: element and attribute names, prefixes and values in order, namespace
 * declarations, text, CDATA, comments, the relative order of all other children (sequence flows in
 * particular), and the content outside the root element.
 */
final class FormatCheck {
    private static final String BPMN = "http://www.omg.org/spec/BPMN/20100524/MODEL";
    private static final Set<String> SCOPES = Set.of("process", "subProcess", "transaction");
    private static final Set<String> FLOW_NODES = Set.of(
        "task",
        "serviceTask",
        "sendTask",
        "receiveTask",
        "userTask",
        "manualTask",
        "businessRuleTask",
        "scriptTask",
        "callActivity",
        "subProcess",
        "adHocSubProcess",
        "transaction",
        "startEvent",
        "endEvent",
        "intermediateCatchEvent",
        "intermediateThrowEvent",
        "boundaryEvent",
        "implicitThrowEvent",
        "exclusiveGateway",
        "inclusiveGateway",
        "parallelGateway",
        "complexGateway",
        "eventBasedGateway"
    );

    private FormatCheck() {}

    /**
     * Throws if {@code result} differs from {@code original} in a way formatting does not permit.
     */
    static void verify(String original, String result) {
        Element before = read(original);
        Element after = read(result);
        compare(before, after, "/");
    }

    private static void compare(Element before, Element after, String path) {
        String here = path + before.name;
        if (
            !before.name.equals(after.name)
            || !before.namespaces.equals(after.namespaces)
            || !before.attributes.equals(after.attributes)
        ) {
            throw mismatch(here, "element name, namespaces or attributes changed");
        }
        boolean shouldIgnoreWhitespace = before.isElementOnly();
        List<Node> left = shouldIgnoreWhitespace
            ? withoutWhitespace(before.children)
            : before.children;
        List<Node> right = shouldIgnoreWhitespace
            ? withoutWhitespace(after.children)
            : after.children;
        if (before.isScope()) {
            compareScope(left, right, here);
        } else if (before.isPlane()) {
            compareInOrder(sortedForComparison(left), sortedForComparison(right), here);
        } else {
            compareInOrder(left, right, here);
        }
    }

    private static void compareInOrder(List<Node> left, List<Node> right, String path) {
        if (left.size() != right.size()) {
            throw mismatch(path, "number of children changed");
        }
        for (int i = 0; i < left.size(); i++) {
            compareNodes(left.get(i), right.get(i), path + "/");
        }
    }

    private static void compareScope(List<Node> left, List<Node> right, String path) {
        Map<String, Element> movedBefore = movable(left, path);
        Map<String, Element> movedAfter = movable(right, path);
        if (!movedBefore.keySet().equals(movedAfter.keySet())) {
            throw mismatch(path, "set of flow nodes changed");
        }
        for (Map.Entry<String, Element> entry : movedBefore.entrySet()) {
            compare(
                entry.getValue(),
                Objects.requireNonNull(movedAfter.get(entry.getKey())),
                path + "/"
            );
        }
        List<String> commentsBefore = comments(left);
        List<String> commentsAfter = comments(right);
        commentsBefore.sort(null);
        commentsAfter.sort(null);
        if (!commentsBefore.equals(commentsAfter)) {
            throw mismatch(path, "comments changed");
        }
        compareInOrder(fixed(left), fixed(right), path);
    }

    /**
     * The children of a diagram plane in a canonical order: elements by name and attributes, then
     * comments by text.
     */
    private static List<Node> sortedForComparison(List<Node> nodes) {
        return nodes.stream().sorted(Comparator.comparing(FormatCheck::sortKey)).toList();
    }

    private static String sortKey(Node node) {
        if (node instanceof Element element) {
            return "1" + element.name + element.attributes;
        }
        return node instanceof Comment comment ? "2" + comment.text() : "3";
    }

    private static void compareNodes(Node before, Node after, String path) {
        if (before instanceof Element element) {
            if (!(after instanceof Element other)) {
                throw mismatch(path, "an element was replaced");
            }
            compare(element, other, path);
        } else if (!before.equals(after)) {
            throw mismatch(path, "text, comment or processing instruction changed");
        }
    }

    private static Map<String, Element> movable(List<Node> nodes, String path) {
        Map<String, Element> result = new HashMap<>();
        for (Node node : nodes) {
            if (node instanceof Element element && element.isFlowNode()) {
                String id = element.attribute("id");
                if (id == null || result.put(id, element) != null) {
                    throw mismatch(path, "flow node without a unique id");
                }
            }
        }
        return result;
    }

    private static List<String> comments(List<Node> nodes) {
        List<String> result = new ArrayList<>();
        for (Node node : nodes) {
            if (node instanceof Comment comment) {
                result.add(comment.text());
            }
        }
        return result;
    }

    private static List<Node> fixed(List<Node> nodes) {
        return nodes.stream()
            .filter(node -> !(node instanceof Comment))
            .filter(node -> !(node instanceof Element element && element.isFlowNode()))
            .toList();
    }

    private static List<Node> withoutWhitespace(List<Node> nodes) {
        return nodes.stream()
            .filter(node -> !(node instanceof Text text && text.isWhitespace()))
            .toList();
    }

    private static BpmnFormatException mismatch(String path, String reason) {
        return new BpmnFormatException(
            "Formatting was refused because the result failed the safety check at " + path + ": "
                + reason
        );
    }

    /**
     * Reads a document; the root's siblings (comments, processing instructions) become a wrapper.
     */
    private static Element read(String text) {
        Element document = new Element("", List.of(), List.of());
        Deque<Element> open = new ArrayDeque<>();
        open.push(document);
        XMLStreamReader reader = null;
        try {
            reader = factory().createXMLStreamReader(new StringReader(text));
            document.children.add(
                new Declaration(
                    reader.getVersion(),
                    reader.getCharacterEncodingScheme(),
                    reader.standaloneSet() ? reader.isStandalone() : null
                )
            );
            while (reader.hasNext()) {
                int event = reader.next();
                Element parent = open.peek();
                switch (event) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        Element element = startElement(reader);
                        parent.children.add(element);
                        open.push(element);
                    }
                    case XMLStreamConstants.END_ELEMENT -> open.pop();
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.SPACE -> {
                        if (open.size() > 1) {
                            parent.text(reader.getText(), false);
                        }
                    }
                    case XMLStreamConstants.CDATA -> parent.text(reader.getText(), true);
                    case XMLStreamConstants.ENTITY_REFERENCE ->
                        parent.children.add(new Text("&" + reader.getLocalName() + ";", false));
                    case XMLStreamConstants.COMMENT ->
                        parent.children.add(new Comment(reader.getText()));
                    case XMLStreamConstants.PROCESSING_INSTRUCTION -> parent.children
                        .add(new Instruction(reader.getPITarget(), reader.getPIData()));
                    default -> {
                        // Nothing else can occur in a document without a DOCTYPE.
                    }
                }
            }
            return document;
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

    private static Element startElement(XMLStreamReader reader) {
        List<String> namespaces = new ArrayList<>();
        for (int i = 0; i < reader.getNamespaceCount(); i++) {
            namespaces.add(
                orEmpty(reader.getNamespacePrefix(i)) + "=" + orEmpty(reader.getNamespaceURI(i))
            );
        }
        List<String> attributes = new ArrayList<>();
        for (int i = 0; i < reader.getAttributeCount(); i++) {
            attributes.add(
                orEmpty(reader.getAttributePrefix(i)) + ":" + reader.getAttributeLocalName(i) + "{"
                    + orEmpty(reader.getAttributeNamespace(i)) + "}=" + reader.getAttributeValue(i)
            );
        }
        String name = "{" + orEmpty(reader.getNamespaceURI()) + "}" + orEmpty(reader.getPrefix())
            + ":" + reader.getLocalName();
        return new Element(name, namespaces, attributes);
    }

    private static String orEmpty(@Nullable String value) {
        return Objects.requireNonNullElse(value, "");
    }

    private static XMLInputFactory factory() {
        XMLInputFactory factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, false);
        return factory;
    }

    private interface Node {}

    private record Text(String text, boolean isCdata) implements Node {
        boolean isWhitespace() {
            return !isCdata && XmlText.isWhitespace(text);
        }
    }

    private record Comment(String text) implements Node {}

    private record Instruction(String target, @Nullable String data) implements Node {}

    private record Declaration(
        @Nullable String version,
        @Nullable String encoding,
        @Nullable Boolean isStandalone
    ) implements Node {}

    private static final class Element implements Node {
        final String name;
        final List<String> namespaces;
        final List<String> attributes;
        final List<Node> children = new ArrayList<>();

        Element(String name, List<String> namespaces, List<String> attributes) {
            this.name = name;
            this.namespaces = namespaces;
            this.attributes = attributes;
        }

        /** Appends text, merging it with directly preceding text of the same kind. */
        void text(String value, boolean isCdata) {
            int last = children.size() - 1;
            if (
                last >= 0
                && children.get(last) instanceof Text previous
                && previous.isCdata() == isCdata
            ) {
                children.set(last, new Text(previous.text() + value, isCdata));
            } else {
                children.add(new Text(value, isCdata));
            }
        }

        @Nullable
        String attribute(String localName) {
            String prefix = ":" + localName + "{}=";
            for (String attribute : attributes) {
                if (attribute.startsWith(prefix)) {
                    return attribute.substring(prefix.length());
                }
            }
            return null;
        }

        boolean isElementOnly() {
            boolean isMarkup = false;
            for (Node child : children) {
                if (child instanceof Text text && !text.isWhitespace()) {
                    return false;
                }
                isMarkup |= !(child instanceof Text);
            }
            return isMarkup;
        }

        boolean isScope() {
            return name.startsWith("{" + BPMN + "}") && SCOPES.contains(localName());
        }

        boolean isPlane() {
            return name.startsWith("{" + DiagramOrdering.BPMNDI + "}")
                   && "BPMNPlane".equals(localName());
        }

        boolean isFlowNode() {
            return name.startsWith("{" + BPMN + "}") && FLOW_NODES.contains(localName());
        }

        private String localName() {
            return name.substring(name.indexOf(':', name.indexOf('}')) + 1);
        }
    }
}
