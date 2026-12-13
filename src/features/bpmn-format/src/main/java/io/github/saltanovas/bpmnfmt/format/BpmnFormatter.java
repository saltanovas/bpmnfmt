package io.github.saltanovas.bpmnfmt.format;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import io.github.saltanovas.bpmnfmt.model.BpmnDocumentException;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Formats the XML of a BPMN document.
 *
 * <ul>
 * <li>In every process and subprocess, flow nodes are declared in reading order: start events
 * first, end events last, the rest following the control flow (see {@link DeclarationOrder}).
 * Sequence flows and other flow elements follow them, in their original relative order, because the
 * engine evaluates gateway conditions in sequence-flow declaration order.
 * <li>The shapes and edges of every diagram follow the same order (see {@link DiagramOrdering}).
 * <li>Whitespace between elements is re-indented (see {@link XmlIndentation}).
 * </ul>
 *
 * The document is changed only by moving and replacing ranges of its original text; everything else
 * stays byte for byte as it was. Every result is checked by {@link FormatCheck} and read back as a
 * {@link BpmnDocument} before it is returned. Formatting a formatted document changes nothing.
 */
public final class BpmnFormatter {
    private final FormatOptions options;

    /** A formatter that formats every document with the same options. */
    public BpmnFormatter(FormatOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    /**
     * Formats a document. Nothing is written anywhere; the caller decides what to do with the
     * result.
     *
     * @throws BpmnFormatException
     *             if the result fails the safety check; the input is unaffected
     */
    public FormatResult format(BpmnDocument document) {
        FlowElementReordering.Result reordered = FlowElementReordering.apply(document);
        DiagramOrdering.Result diagrams = DiagramOrdering.apply(reordered.text());
        String text = XmlIndentation.apply(diagrams.text(), options);
        FormatCheck.verify(document.text(), text);
        BpmnDocument result = readBack(document, text);
        return new FormatResult(
            result,
            !Arrays.equals(result.toBytes(), document.toBytes()),
            Stream.concat(reordered.warnings().stream(), diagrams.warnings().stream()).toList()
        );
    }

    private static BpmnDocument readBack(BpmnDocument original, String text) {
        try {
            return original.withText(text);
        } catch (BpmnDocumentException e) {
            throw new BpmnFormatException(
                "Formatting was refused because the result is not valid BPMN: " + e.getMessage(),
                e
            );
        }
    }
}
