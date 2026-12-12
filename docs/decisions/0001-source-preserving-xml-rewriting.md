# ADR 0001: Source-preserving XML rewriting

Status: accepted, 10 December 2026.

## Context

`ARCHITECTURE.md` §3.2 first planned to read and write BPMN with the model API. Iteration 0 showed its writer is unusable for a formatter: on an unchanged document it adds schema default attributes, sorts attributes, and inserts blank lines that multiply on every round trip. It also disagrees with Camunda Modeler's serializer, so the two would rewrite each other's output.

## Decision

- Operaton's BPMN Model API is the parser, validator and typed model, used read-only.
- Documents are changed only by moving or replacing ranges of the original text. Woodstox supplies exact element offsets.
- XML formatting moves whole flow-node declarations within their scope. Visual formatting replaces only diagram geometry.
- Every result is re-parsed and checked by an independent validator before it is returned.

## Consequences

- Bytes not meant to change stay unchanged: attribute order, prefixes, escaping, CDATA, comments and line endings. Diffs show only intended moves.
- One extra dependency (Woodstox) and a second streaming read, about 0.4 s on 8,000 nodes.
- Re-indentation must also be written as text-range edits.
- Operaton types stay in the model and graph modules, so changing the model library stays local.
