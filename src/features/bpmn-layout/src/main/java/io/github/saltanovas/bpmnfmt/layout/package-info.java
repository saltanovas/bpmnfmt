/**
 * Diagram layout: places the shapes of a BPMN diagram left to right and draws its connections, using the Eclipse Layout
 * Kernel.
 *
 * <p>
 * Only the diagram's coordinates are changed, by replacing values in the original text (ADR 0001), and every result is
 * checked before it is returned.
 */
@NullMarked
package io.github.saltanovas.bpmnfmt.layout;

import org.jspecify.annotations.NullMarked;
