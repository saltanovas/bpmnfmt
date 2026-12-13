/**
 * Control-flow graphs of BPMN scopes and the graph analysis the formatter, layout and linter share:
 * entry and terminal nodes, reachability, loops and deterministic traversal.
 *
 * <p>
 * Established algorithms come from JGraphT. Only BPMN-specific analysis lives here.
 */
@NullMarked
package io.github.saltanovas.bpmnfmt.graph;

import org.jspecify.annotations.NullMarked;
