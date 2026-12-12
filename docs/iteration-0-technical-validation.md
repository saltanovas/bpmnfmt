# Iteration 0: technical validation

Status: complete, 10 December 2026. Reproduce with `experiments/iteration-0` (`mvn -B clean test` on Java 17).

A one-off check, before Iteration 1, of the riskiest technical assumptions in `ARCHITECTURE.md`. Ran on macOS with Temurin 17, using four synthetic fixtures and generated documents of up to 8,002 flow nodes.

## Decisions

| Topic | Decision |
|---|---|
| BPMN model | Operaton BPMN Model API 2.2.2, read-only. Camunda 7 Community reached end of life with 7.24.0. |
| XML writing | Move ranges of the original source text; never use the model API's writer ([ADR 0001](decisions/0001-source-preserving-xml-rewriting.md)). |
| Declaration order | Flow nodes first, in graph order; other flow elements after them in their original relative order. |
| Ordering algorithm | Deferred-join depth-first walk, ported from the Python prototype. No post-dominators. |
| Schema-invalid input | Refused. |
| Layout | ELK, given nodes in graph order; `xbase.lib` pinned to 2.42.0. |
| Spotless | Built-in `nativeCmd` step; no custom adapter. |
| Editors | Start the CLI per request; no persistent process. |
| Groovy formatting | Deferred ([known limitations](known-limitations.md)). |

## Findings

### XML writing

- The model API's writer is unusable for a formatter. On an unchanged document it adds schema default attributes, sorts attributes, and inserts blank lines, more on every round trip (116 → 232 → 348 lines).
- Source-preserving rewriting works. Woodstox gives exact element offsets. Moving each flow node as one text chunk keeps every other byte unchanged (attribute order, escaping, CDATA, comments, CRLF, BOM), and is deterministic and idempotent.
- The JDK's built-in StAX parser reports wrong character offsets, so it cannot be used.
- `getModelElementsByType` is quadratic (7 to 29 s on 8,002 nodes). Walking the scopes takes well under a second.
- `DOCTYPE` is refused by both parsers, so external entities and entity bombs never run.

### Ordering

- JGraphT covers strongly connected components but has no dominator algorithm. None is needed.
- The deferred-join walk places a shared continuation after every branch that leads into it, without detecting convergence explicitly.
- The Python prototype `bpmn-formatter` had reached the same design. Its 28 fixtures and expected orders were imported. The Iteration 0 prototype matched 23 of them; the other five need refinements planned for Iteration 5.
- Ideas taken from the Python prototype: the lane branch key, first diagram wins, back edges found by topology, comment attachment, input refusals and an independent validator.
- Not taken: keeping sequence flows in their original slots, dominators, a hand-written tokenizer, and TypeScript as the core language.

### Layout

- ELK runs from plain Maven dependencies, without OSGi. It needs the undeclared `xbase.lib`, pinned to 2.42.0 because later versions need Java 21.
- The output is orthogonal, free of overlaps, deterministic and idempotent. Laying out a reordered document gives identical geometry, so layout and XML ordering cannot undo each other.
- Still needed for BPMN (Iteration 9): lanes, event subprocess placement, gateway exit sides, and labels. See `docs/iteration-0/elk-layout-comparison.jpg`.

### Performance

| Flow nodes | Size | Reorder | Layout |
|---|---|---|---|
| 402 | 182 KB | 66 ms | 103 ms |
| 2,002 | 922 KB | 182 ms | 335 ms |
| 8,002 | 3.7 MB | 440 ms | 878 ms |

Time grows linearly. One CLI run from a cold start takes about 250 ms.

### Groovy formatting

Groovy-Eclipse, the only usable formatter, re-indents code but does not normalise spacing. It needs a 71 MB download on first use and is hard to embed outside the Spotless plugins. Deferred.

### Spotless

A consumer project formatted `.bpmn` files through `nativeCmd` and a stdin-to-stdout entry point: `check` failed, `apply` fixed, `check` passed. `nativeCmd` passes only the content, not the path, so configuration must go in arguments.

### Camunda Modeler

- Saving in Modeler keeps our flow-node and sequence-flow order.
- Modeler itself drops comments in processes, turns CDATA into escaped text and writes `&` as `&#38;`.
- A plugin can reach the CLI only through its main-process menu part and a localhost bridge. That is undocumented behaviour, so Iteration 15 should start with a spike.

### Licences

Operaton, Woodstox: Apache-2.0. JGraphT: LGPL-2.1 or EPL-2.0. ELK: EPL-2.0. None blocks an Apache-2.0 release; EPL notices are needed when distributing.

## Not validated

- Camunda Modeler was researched, not run.
- No engine run proved runtime behaviour unchanged; checks were structural.
- Pools and lanes layout, XML re-indentation and Groovy re-insertion were not prototyped.
