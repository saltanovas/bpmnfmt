# Evaluation: porting the Python bpmn-formatter approach to Java

Status: evaluation only, 10 December 2026. No product code was written.
Source evaluated: `~/p/bpmn-formatter`, commit `288b544`. Its core is about 950 lines of Python, with 798 tests, 28 fixtures and `expected.json`.

## 1. Conclusion

**Porting the approach is low risk and of moderate size.** It is also the right replacement for Operaton's (Camunda's) XML writer.

- The Python tool and the Iteration 0 Java prototype independently reached the same architecture: never re-serialise; move original source ranges; order by deferred-join depth-first walk. The hard questions are already answered in both languages.
- Measured gap: the Java prototype, now running on Operaton, already produces the expected order for **23 of the 28** Python fixtures (`PythonParityExperiment`).
  - All five differences are ordering refinements that the Python tool has and the prototype lacks.
  - Fixtures 12 and 14 were first rejected by Operaton as schema-invalid. After their root elements were moved before the diagram (section 4), they parse and show two more refinements.
- Rough size of a Java port that meets the Python tool's guarantees, in the planned modules:
  - **about 1,300 to 1,600 lines of main code**;
  - **about 800 to 1,000 lines of tests**;
  - plus the 28 fixtures and `expected.json`, which can be reused unchanged.

  This replaces work that Iterations 2 to 5 would have had to do anyway. It does not add to it.

## 2. What the Python tool contains, and how each part maps to Java

| Python module | Lines | Responsibility | Java approach | Effort |
|---|---|---|---|---|
| `xmlsource.py` | 274 | Encoding and BOM detection; refuse UTF-16, DOCTYPE and unknown encodings; secure parse; a hand-written span tokenizer cross-checked against lxml; comment attachment ("a comment on its own line directly above moves with the node"); the splicer | Woodstox already supplies exact spans, so the hand tokenizer is **not** ported. Port the encoding checks, the comment rule and the splicer. The prototype's `SourceTree` and `SourcePreservingReorder` already cover most of this. | Low |
| `model.py` | 183 | Scopes (process, subProcess, transaction, adHocSubProcess), the movable flow-node tag list, boundary attachment, flows that leave their scope (warning, ignored), duplicate-id refusal, geometry where the **first diagram wins** | Typed access through Operaton. `Transaction` extends `SubProcess`, but **Operaton has no `adHocSubProcess` type**, because Camunda and Operaton never executed ad-hoc subprocesses, so those have to be refused or left unordered. Duplicate ids and first-diagram geometry are small additions. | Low |
| `graph.py` | 140 | DFS back-edge classification, Tarjan SCC, Cooper-Harvey-Kennedy dominators | Use **JGraphT** for SCC. Back-edge classification is about 40 lines (JGraphT has no edge-classifying DFS). **Drop dominators**: the Python research shows deferred joins make them unnecessary, and they existed only for comparison. | Low |
| `ordering.py` | 187 | Deferred-join DFS; **lane branch key** (the y of the last horizontal waypoint segment); visual key; presentation grouping (starts, walk, disconnected, event subprocesses, ends); totality fallback | A direct translation of the ideas. It replaces the prototype's SCC-condensation ordering, which loses on fixtures 18, 23 and 28. | Low to medium |
| `validate.py` | 140 | An **independent** check that re-parses both documents and compares them canonically, with only movable children's order erased. Everything else must match exactly: attribute order, namespaces, text, comments and the whitespace between unmoved siblings. | A StAX (Woodstox) event comparison. A JDK DOM cannot be used because it sorts attributes. It must stay independent of the splicer. | Medium |
| `formatter.py`, `cli.py` | 163 | Orchestration, plus `format`, `check`, `diff` and `explain` | The orchestration belongs in `bpmn-format`. The CLI belongs in Iteration 6 (Picocli); port `explain` then. | Later |
| Tests | 349, plus a 980-line fixture builder | Expected orders, idempotence, "same multiset of lines", byte-identical scripts, CRLF, BOM and entities, validator tamper tests, 300 random graphs × 2 modes | Reuse the `.bpmn` fixtures and `expected.json` directly. Port the tamper tests. Write a small Java random-process generator, about 150 lines, instead of porting the whole Python fixture builder. | Medium |

## 3. Ideas to adopt that the Java prototype does not have yet

1. **The lane branch key.** Branches are ordered by the row the edge is actually drawn in, which is the last horizontal waypoint segment, not by the target's centre. This fixes `28_routed_branch`.
2. **First diagram wins** when several `BPMNDiagram` elements draw the same element. This fixes `23_multiple_diagrams`.
3. **Disconnected nodes** come after the main walk, in visual order, and unreachable end events come last. This fixes `18_disconnected`.
4. **Back-edge classification by DFS from the start events.** Loops are decided by topology, never by visual direction. This also handles irreducible two-entry loops (`27_irreducible_cycle`).
5. **An independent validator on every run.** Refuse to write if anything other than the permitted moves changed. This is stronger than the prototype's tests, because it runs in production.
6. **Comment attachment.** Only a comment on its own line directly above a node moves with it.
7. **Input refusals with clear errors:** UTF-16 and UTF-32, DOCTYPE, unknown encodings, duplicate BPMN ids, and any disagreement between the two parsers.
8. **An idempotence argument by construction.** The order depends only on topology, geometry, sequence-flow declaration index and ids, never on a node's current position. The prototype already followed this. The Python design states it explicitly, and it should go into `docs/formatting.md`.

Not adopted:

- The **`keep` sequence-flow mode.** Python defaults to keeping flows in their slots. The accepted decision here is flow nodes first, then flows in their original relative order (Python's `group` mode). Keeping both modes would be two competing implementations (§6.5).
- **Dominators**, the **hand tokenizer** and **TypeScript as the core language**. Python's §8 recommends TypeScript. That conflicts with the fixed Java 17 decision, and Spotless consumption works through `nativeCmd` anyway.

## 4. Decision: strict Operaton parsing (option A, chosen on 10 December 2026)

Operaton validates against the BPMN XSD while parsing. Two Python fixtures fail that validation:

- `12_multiple_starts` and `14_boundary_events` declare `<bpmn:message>` and `<bpmn:error>` **after** `<bpmndi:BPMNDiagram>`.
- The XSD requires root elements to come before diagrams. Camunda Modeler never writes them in that order.
- The Python tool, which uses lxml without a schema, accepts these files. Operaton refuses them.

Options:

| | Behaviour | Pros | Cons |
|---|---|---|---|
| **A. Strict, through Operaton (recommended)** | Refuse schema-invalid documents with a clear message and leave the file untouched. | One parser. The engine rejects such files at deployment anyway, so formatting them has little value. The safety story is simpler. | Hand-edited files that are well-formed but schema-invalid cannot be formatted until they are fixed. Two Python fixtures need their root elements moved before the diagram. |
| B. Lenient model from the Woodstox tree, as in Python | Format any well-formed document. Operaton is used only where typed access helps. | Accepts everything the Python tool accepts. | A second model-extraction path to maintain. It partly duplicates what Operaton provides. |

The linter needs a lenient path regardless, for broken references (Iteration 0 finding 3.1), so it can introduce option B later if it turns out to be needed.

## 5. Risks

- **The independent validator is the most delicate part.** It must compare attribute order, namespace declarations and inter-sibling whitespace without reusing the splicer's code. Port the Python tamper tests first.
- **Operaton's quadratic `getModelElementsByType`**, the same code as Camunda's. Walk the scopes instead, as the prototype already does.
- **The expected orders are judgement calls.** In particular, fixture 09 (partial merge) and fixture 14 (exception paths after the main path) still need confirmation on real diagrams. That is also an open item in the Python design document.
- **Licensing of reused fixtures.** They are synthetic and come from your own repository. Confirm you are happy to publish them under the project's licence.

## 6. Suggested placement in the roadmap

| Iteration | Python parts it absorbs |
|---|---|
| 1 | Add the 28 fixtures and `expected.json` to `fixtures/`, with 12 and 14 fixed (root elements moved before the diagram). Keep one unfixed copy as a fixture that must be refused. |
| 2 | Source document, encoding refusals and Operaton parsing. |
| 3 | Scope graph, back edges, JGraphT SCC. |
| 4 | Splicer, comment attachment, independent validator, linear ordering. |
| 5 | Full deferred-join ordering, lane key, grouping, the random-graph property test. |
| 6 | CLI, including `explain`. |

That is the existing roadmap. No new iteration is needed.

## 7. How the gap was measured

`experiments/iteration-0/src/test/java/bpmnfmt/experiments/PythonParityExperiment.java` runs the prototype's ordering over copies of the 28 Python fixtures and compares it with `expected.json`:

| Result | Fixtures |
|---|---|
| Expected order produced | 23 |
| Start events emitted together before the walk (Python's `finalize` grouping) | 1: `12_multiple_starts` (after the schema fix) |
| Exception paths of boundary events placed after the main path, ends in walk order | 1: `14_boundary_events` (after the schema fix) |
| Disconnected nodes in the wrong order | 1: `18_disconnected` |
| Last diagram used instead of the first | 1: `23_multiple_diagrams` |
| Branch key ignores the waypoint lane | 1: `28_routed_branch` |
