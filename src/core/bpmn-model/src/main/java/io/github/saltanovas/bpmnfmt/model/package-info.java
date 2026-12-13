/**
 * Reading BPMN documents safely: decoding, well-formedness and schema validation, source positions
 * of elements, process and subprocess scopes, and element lookup.
 *
 * <p>
 * Documents are never re-serialised. {@link io.github.saltanovas.bpmnfmt.model.BpmnDocument} keeps
 * the original text so that later changes can move or replace ranges of it (ADR 0001).
 */
@NullMarked
package io.github.saltanovas.bpmnfmt.model;

import org.jspecify.annotations.NullMarked;
