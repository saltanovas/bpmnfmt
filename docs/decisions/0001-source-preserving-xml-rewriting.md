# ADR 0001: Source-preserving XML rewriting

Status: accepted, 10 December 2026.

## Context

`ARCHITECTURE.md` §3.2 originally said to use the Camunda BPMN Model API for reading **and** for serialization, and to add XML manipulation only if a real serialization problem appears. Iteration 0 found such problems (see `docs/iteration-0-technical-validation.md` §3.1). Writing an unchanged model with `Bpmn.convertToString`:

- adds XSD default attributes to most elements;
- sorts attributes and namespace declarations;
- inserts whitespace-only lines, and adds more on every further round trip, so the output is not idempotent;
- disagrees with Camunda Modeler's own serializer, so the two would rewrite each other's output on every save.

A formatter whose purpose is to reduce Git diffs cannot be built on that writer.

## Decision

- The Operaton BPMN Model API (which replaced Camunda 7's) is the parser, validator and typed model. It is used read-only. Its writer has the same problems as Camunda's.
- Writing is done by moving or replacing ranges of the original source text. Woodstox (`XMLStreamReader2.getLocationInfo()`) supplies exact character offsets for every element. The JDK StAX implementation does not report correct offsets.
- XML formatting moves whole flow-node chunks, including any leading comment and whitespace, within their scope. Visual formatting replaces only `dc:Bounds` and `di:waypoint` ranges, and label bounds that would be stale.
- Every output is re-parsed and checked by an independent validator before it is returned, following the earlier Python prototype `bpmn-formatter`. Its ideas are ported, not its code (`docs/python-formatter-port-evaluation.md`).

## Consequences

- Bytes that were not meant to change stay unchanged, including attribute order, prefixes, escaping, CDATA, comments and line endings.
- The XML diff contains only intended moves. Camunda Modeler re-saves keep our order.
- One extra dependency (Woodstox, Apache-2.0) and a second, streaming read of the document. Measured cost: about 0.4 s for an 8,000-node document, including the model parse.
- Indentation normalisation has to be written as text-range edits too. Iteration 4 must define its rules for mixed content and scripts.
- Operaton types stay confined to the model and graph modules, so a later change of model library stays local.
