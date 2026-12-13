package io.github.saltanovas.bpmnfmt.model;

import org.jspecify.annotations.Nullable;

/**
 * What a person needs to recognise a BPMN element in an editor.
 *
 * @param id
 *            the element's id
 * @param type
 *            the XML element name, such as {@code userTask} or {@code exclusiveGateway}; an event
 *            subprocess (a {@code subProcess} with {@code triggeredByEvent="true"}) is
 *            {@code eventSubProcess}, because editors show it as a different kind of element
 * @param name
 *            the label shown in the diagram, or {@code null} if there is none
 */
public record ElementSummary(String id, String type, @Nullable String name) {}
