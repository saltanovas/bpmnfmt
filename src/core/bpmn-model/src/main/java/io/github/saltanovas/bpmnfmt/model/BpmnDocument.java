package io.github.saltanovas.bpmnfmt.model;

import java.io.ByteArrayInputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;
import org.operaton.bpm.model.bpmn.instance.BaseElement;
import org.operaton.bpm.model.bpmn.instance.Process;
import org.operaton.bpm.model.bpmn.instance.SubProcess;
import org.operaton.bpm.model.xml.ModelParseException;
import org.operaton.bpm.model.xml.instance.ModelElementInstance;

/**
 * A BPMN document that has been read safely and can be written back byte for byte.
 *
 * <p>
 * Reading refuses anything that cannot be processed safely: encodings other than UTF-8, malformed
 * XML, DOCTYPE declarations, duplicate ids, and documents that are not valid against the BPMN
 * schema or contain broken references. The Operaton model is used for typed, read-only access; it
 * is never used to write the document, because its serializer is lossy (ADR 0001).
 */
public final class BpmnDocument {
    private static final Pattern SCHEMA_ERROR = Pattern
        .compile("Line=(\\d+):\\s*(.*)", Pattern.DOTALL);

    private final SourceText source;
    private final SourceIndex index;
    private final BpmnModelInstance model;
    private final Map<String, Scope> scopes;
    private final DiagramGeometry geometry;
    private final Collaboration collaboration;

    private BpmnDocument(SourceText source, SourceIndex index, BpmnModelInstance model) {
        this.source = source;
        this.index = index;
        this.model = model;
        this.scopes = collectScopes(model);
        this.geometry = DiagramGeometry.of(model);
        this.collaboration = Collaboration.of(model);
        checkEveryFlowElementHasSpan();
    }

    /**
     * Reads a document from its bytes.
     *
     * @throws BpmnDocumentException
     *             if the document cannot be processed safely
     */
    public static BpmnDocument read(byte[] bytes) {
        SourceText source = SourceText.decode(bytes);
        SourceIndex index = SourceIndex.read(source.text());
        return new BpmnDocument(source, index, parseModel(bytes));
    }

    /**
     * Reads a changed version of this document: the given text, encoded like this document (UTF-8,
     * with a byte order mark if this one had one).
     *
     * @throws BpmnDocumentException
     *             if the text cannot be processed safely
     */
    public BpmnDocument withText(String text) {
        return read(new SourceText(text, source.hasByteOrderMark()).encode());
    }

    /** The decoded text, without a byte order mark. */
    public String text() {
        return source.text();
    }

    /**
     * The document encoded exactly as it was read: UTF-8, with its byte order mark if it had one.
     */
    public byte[] toBytes() {
        return source.encode();
    }

    /** Typed, read-only access to the document. Never use it to write the document. */
    public BpmnModelInstance model() {
        return model;
    }

    /** Processes and subprocesses, each parent before its children, in declaration order. */
    public List<Scope> scopes() {
        return List.copyOf(scopes.values());
    }

    /** The process or subprocess with this id. */
    public Optional<Scope> scope(String id) {
        return Optional.ofNullable(scopes.get(id));
    }

    /** The BPMN element with this id, if there is one of the requested type. */
    public <T extends BaseElement> Optional<T> element(String id, Class<T> type) {
        ModelElementInstance element = model.getModelElementById(id);
        return type.isInstance(element) ? Optional.of(type.cast(element)) : Optional.empty();
    }

    /**
     * The type and label of the element with this id.
     *
     * @throws IllegalArgumentException
     *             if the document has no element with this id
     */
    public ElementSummary summary(String id) {
        ModelElementInstance element = model.getModelElementById(id);
        if (element == null) {
            throw new IllegalArgumentException("The document has no element with id " + id);
        }
        String type = element instanceof SubProcess subProcess && subProcess.triggeredByEvent()
            ? "eventSubProcess"
            : element.getElementType().getTypeName();
        return new ElementSummary(id, type, element.getAttributeValue("name"));
    }

    /** The document's pools and the messages between them. */
    public Collaboration collaboration() {
        return collaboration;
    }

    /**
     * The lanes of a process, in declaration order.
     *
     * @throws IllegalArgumentException
     *             if the document has no process with this id
     */
    public List<Collaboration.Lane> lanes(String processId) {
        return element(processId, Process.class).map(Collaboration::lanes)
            .orElseThrow(
                () -> new IllegalArgumentException(
                    "The document has no process with id " + processId
                )
            );
    }

    /** Where the elements are drawn in the document's diagrams. */
    public DiagramGeometry geometry() {
        return geometry;
    }

    /** Where the BPMN element with this id is written in {@link #text()}. */
    public Optional<SourceSpan> span(String id) {
        return index.span(id);
    }

    private static BpmnModelInstance parseModel(byte[] bytes) {
        try {
            return Bpmn.readModelFromStream(new ByteArrayInputStream(bytes));
        } catch (ModelParseException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            String message = Objects.requireNonNullElse(cause.getMessage(), "");
            Matcher matcher = SCHEMA_ERROR.matcher(message);
            if (matcher.find()) {
                throw new BpmnDocumentException(
                    "The document is not valid BPMN: " + matcher.group(2).trim(),
                    Integer.parseInt(matcher.group(1)),
                    -1,
                    e
                );
            }
            throw new BpmnDocumentException(
                "The document is not valid BPMN: " + message,
                -1,
                -1,
                e
            );
        }
    }

    /**
     * Walks scopes from the root elements down. {@code getModelElementsByType} is avoided because
     * it is quadratic in document size.
     */
    private static Map<String, Scope> collectScopes(BpmnModelInstance model) {
        Map<String, Scope> result = new LinkedHashMap<>();
        Deque<Scope> pending = new ArrayDeque<>();
        for (Process process : model.getDefinitions().getChildElementsByType(Process.class)) {
            pending.add(Scope.of(process, null));
        }
        while (!pending.isEmpty()) {
            Scope scope = pending.removeFirst();
            result.put(scope.id(), scope);
            List<Scope> children = new ArrayList<>();
            for (SubProcess subProcess : scope.subProcesses()) {
                children.add(Scope.of(subProcess, scope.id()));
            }
            // Depth first, keeping declaration order: children go to the front, in order.
            for (int i = children.size() - 1; i >= 0; i--) {
                pending.addFirst(children.get(i));
            }
        }
        return result;
    }

    /** The two parsers must agree; a missing span would make later source edits unsafe. */
    private void checkEveryFlowElementHasSpan() {
        for (Scope scope : scopes.values()) {
            for (String id : scope.flowElementIds()) {
                if (index.span(id).isEmpty()) {
                    throw new IllegalStateException("No source position for element " + id);
                }
            }
        }
    }
}
