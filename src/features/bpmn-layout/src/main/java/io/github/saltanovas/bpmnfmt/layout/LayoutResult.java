package io.github.saltanovas.bpmnfmt.layout;

import io.github.saltanovas.bpmnfmt.model.BpmnDocument;

/**
 * The outcome of {@link BpmnLayout#layout(BpmnDocument)}.
 *
 * @param document
 *            the laid-out document, already read back and checked
 * @param isChanged
 *            whether its bytes differ from the input's
 */
public record LayoutResult(BpmnDocument document, boolean isChanged) {}
