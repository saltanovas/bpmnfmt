package io.github.saltanovas.bpmnfmt.format;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;
import java.util.List;

/**
 * The outcome of {@link BpmnFormatter#format(io.github.saltanovas.bpmnfmt.model.BpmnDocument)}.
 *
 * @param document
 *            the formatted document, already read back and checked
 * @param changed
 *            whether its bytes differ from the input's
 * @param warnings
 *            what could not be formatted and was left as it was, such as a scope whose flow
 *            elements are interleaved with other content
 */
public record FormatResult(BpmnDocument document, boolean changed, List<String> warnings) {
    /** Copies the warnings so the result stays immutable. */
    public FormatResult {
        warnings = List.copyOf(warnings);
    }
}
