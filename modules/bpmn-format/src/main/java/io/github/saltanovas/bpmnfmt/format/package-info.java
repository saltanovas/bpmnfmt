/**
 * The BPMN XML formatter: puts flow-node declarations into reading order and normalises
 * indentation.
 *
 * <p>
 * Documents are changed only by moving and replacing ranges of their original text (ADR 0001), and
 * every result is checked independently before it is returned.
 */
@NullMarked
package io.github.saltanovas.bpmnfmt.format;

import org.jspecify.annotations.NullMarked;
