# Iteration 0: technical validation

Status: complete, 10 December 2026.
Verdict: **ready to proceed to Iteration 1.** The decisions are recorded below and have been applied to `ARCHITECTURE.md`.

## Decisions taken after review (10 December 2026)

| Recommendation | Outcome |
|---|---|
| 1. Source-preserving XML writing | **Accepted.** It will be built by porting the ideas (not the code) of the earlier Python prototype `bpmn-formatter`; see [the porting evaluation](python-formatter-port-evaluation.md). |
| 2. Flow nodes first, then other flow elements in relative order | Accepted. |
| 3. Deferred-join ordering without post-dominators | Accepted, refined with the Python prototype's lane branch key, back-edge classification and grouping rules. |
| 4, 5. ELK in graph order, `xbase.lib` pinned to 2.42.0 | Accepted. ELK stays the layout engine. |
| 6, 7, 9, 10. Lenient lint path, scope walking, Spotless `nativeCmd`, CLI-per-request | Accepted. |
| 8. Groovy formatting | **Deferred.** Not implemented in any iteration for now; see [known limitations](known-limitations.md). |
| BPMN model library | **Operaton BPMN Model API** (`org.operaton.bpm.model`) instead of Camunda 7. The experiments now run on Operaton 2.2.2 with the same results, including its writer, which is just as lossy as Camunda's. |

`ARCHITECTURE.md` has no "Iteration 0" and says (§1.4, §8) that there is no standalone research phase. This validation was done because it was explicitly requested. It is kept small and throwaway: everything below can be reproduced with `experiments/iteration-0`, which is not part of any product build and should be deleted once Iterations 4 and 8 absorb the validated approaches.

## 1. Environment and versions

| Item | Value |
|---|---|
| JDK | Eclipse Temurin 17.0.21.1 (installed through mise, already present) |
| Maven | 3.10.2 |
| OS | macOS 27 (arm64). Linux and Windows were **not** exercised. |
| BPMN model API | `org.camunda.bpm.model:camunda-bpmn-model:7.24.0` (Java 11 bytecode) at first. The experiments now use `org.operaton.bpm.model:operaton-bpmn-model:2.2.2` (Java 17 bytecode), with identical results. |
| JGraphT | `org.jgrapht:jgrapht-core:1.5.3` (Java 11 bytecode) |
| ELK | `org.eclipse.elk:org.eclipse.elk.alg.layered:0.12.2` (Java 17 bytecode) |
| Xtend runtime for ELK | `org.eclipse.xtext:org.eclipse.xtext.xbase.lib:2.42.0`, see F-ELK-1 |
| Woodstox | `com.fasterxml.woodstox:woodstox-core:7.3.0` |
| Spotless | `spotless-maven-plugin:3.12.0`, `spotless-lib-extra:4.12.0` |
| Groovy-Eclipse | 4.36 through Spotless (newest usable on Java 17) |
| Tests | JUnit 6.1.3, AssertJ 3.27.7, XMLUnit 2.14.0 |
| bpmn.io (renderer and Modeler serializer checks) | `bpmn-js` 18.33.1, `bpmn-moddle` 10.4.0, `camunda-bpmn-moddle` 8.0.2 |

## 2. Fixtures

Four synthetic, anonymised fixtures were written to resemble Camunda Modeler output (`bpmn:` prefix, two-space indentation). They live in `experiments/iteration-0/src/test/resources/fixtures/`. Three of them joined the shared collection in `fixtures/` in Iteration 1, along with the 28 fixtures of the Python prototype.

| Fixture | Covers |
|---|---|
| `branching-convergence.bpmn` | The branching example from `ARCHITECTURE.md` §2.1, with nodes declared out of order, a convergence into an ordinary task, default flow, Groovy condition with escaped operators, Groovy execution listener, listener and input/output ordering, an unknown extension namespace, an XML comment and label DI |
| `loops-subprocess-boundary.bpmn` | Two start events (none and message), a loop back through a gateway, a self-loop, an embedded subprocess with a Groovy script task (escaped operators, multiline GString), a boundary timer, an event subprocess, input/output Groovy script |
| `embedded-scripts.bpmn` | Single-line, multiline, CDATA, JavaScript, external resource, invalid and empty scripts, comments, `'''` multiline strings with significant whitespace |
| `collaboration-lanes.bpmn` | Two pools, lanes, a message flow, two processes |

The performance experiment also generates documents of 42, 402, 2,002 and 8,002 flow nodes.

## 3. Findings

### 3.1 XML preservation with the Camunda BPMN Model API

Parsing and validating all four fixtures works. Comments, CDATA sections, entity escaping inside scripts, multiline string whitespace, unknown extensions, listener order and input/output order all survive a parse and write.

Writing with `Bpmn.convertToString` is not usable for a formatter that aims to reduce diffs:

| Effect on a parse, then write, with no changes in between | Example |
|---|---|
| Schema default attributes are added to every element. | `completionQuantity="1" isForCompensation="false" startQuantity="1"`, `isClosed`, `processType`, `implementation="##WebService"`, `expressionLanguage`, `typeLanguage`. Attribute count grows about 12 percent (168 to 189 on one fixture). |
| Attributes and namespace declarations are sorted alphabetically. | Every element line changes compared with Modeler output. |
| Whitespace-only lines are inserted around every element (the JDK serializer's indent behaviour with existing whitespace nodes). | 116 lines become 232. |
| **Not idempotent.** Each further round trip adds another set of blank lines. | 116, 232, 348, 464 lines after one, two and three round trips. |
| The XML declaration gains `standalone="no"`, and empty elements lose the space before `/>`. | |

Camunda Modeler then rewrites all of this again on its next save (see 3.8), so the two would fight over every file.

Two further findings matter for later iterations:

- **Invalid input is rejected wholesale.** An unresolved `targetRef` or an attribute that is not in the schema makes `Bpmn.readModelFromStream` throw. That is fine for formatting, which must refuse unsafe input anyway. It is not enough for the linter, which must *report* broken references (§2.5), so linting needs a lenient read path.
- **Some lookups are quadratic.** `ModelInstance.getModelElementsByType` re-scans a DOM `NodeList` for every item it returns. On an 8,002-node document this one call made a run take 7 to 29 seconds. Walking `definitions → rootElements` and `plane → diagramElements` instead brought it to well under a second. The Camunda fluent builder is also quadratic (every `setId` scans the document), so test documents should be generated as text.

### 3.2 Source-preserving rewriting (validated alternative)

Prototype: Camunda reads the typed model and builds the graph (read-only). A Woodstox StAX pass records the exact character range of every element. Each flow node is moved as one text chunk: its own text plus any comment and whitespace before it. Nothing else is touched.

Result on all fixtures, verified by `SourcePreservingReorderExperiment`:

- The output is valid BPMN that Camunda parses and validates.
- It holds exactly the same characters as the input, only moved. Attribute order, prefixes, escaping, CDATA, comments and whitespace are byte-identical.
- The whole `bpmndi` section is byte-identical.
- Sequence flow declaration order is unchanged.
- XMLUnit, matching elements by `id`, reports no difference other than child order.
- It is deterministic and idempotent.
- CRLF line endings, a UTF-8 byte order mark and non-ASCII names survive.

**The JDK's built-in StAX parser cannot be used for this.** Its `Location.getCharacterOffset()` drifts past the real position (6,145 reported for a 6,139-character document). Woodstox reports exact starting and ending offsets through `XMLStreamReader2.getLocationInfo()`.

Two placements of sequence flows were compared:

1. Flow nodes are permuted only among the positions flow nodes already occupied. This gives the smallest diff, but nodes and flows stay interleaved, which reads poorly.
2. **All flow nodes come first, in graph order, then every other flow element (sequence flows, data objects and so on) in its original relative order.**

Both satisfy §7.2: the relative order of sequence flows is preserved, and the XSD allows any order within the `flowElement` group. Option 2 is recommended and option 1 was removed.

### 3.3 XML security

The Camunda parser rejects any document with a `DOCTYPE`, so external entities are never resolved and entity-expansion bombs never run. Woodstox configured with `SUPPORT_DTD=false` and `IS_SUPPORTING_EXTERNAL_ENTITIES=false` also refuses them. Both are covered by `XmlSecurityExperiment`, which uses a local file as the external entity target, so no network access is involved.

### 3.4 Graph analysis with JGraphT

- `DirectedPseudograph` represents parallel edges and self-loops directly.
- `GabowStrongConnectivityInspector.getCondensation()` gives the acyclic component graph.
- **JGraphT 1.5.3 has no dominator or post-dominator algorithm.** If one is ever needed, it would be custom code. The ordering prototype shows that it may not be needed.

Prototype ordering (`DeclarationOrdering`):

1. Condense loops into strongly connected components.
2. Emit components depth-first, but a component only becomes ready once all its predecessors have been emitted. This automatically places a shared continuation, whether a gateway or an ordinary task, after every branch that leads into it, with no explicit convergence detection.
3. Order branches by attachment first (boundary events stay right after their host), then visual top-to-bottom, then left-to-right, then document order.
4. Inside a loop, order nodes depth-first from the node that is entered from outside.
5. Start events come first and end events are collected last.

On the fixtures it produced:

- `Start, Gateway, Task A, Task B, Task C, Task D, End`, which is exactly the example in §2.1.
- `Start_None, Start_Message, Validate, Valid?, Fix, Fulfil, Timeout (boundary), Escalate, Retry, Cancel event subprocess, End_Escalated, End_Ok`, with each subprocess ordered recursively.
- Each process of a collaboration ordered on its own.

Every node appears exactly once in every case.

Open questions for Iteration 5: the order of event subprocesses (currently after reachable nodes), unreachable "orphan" nodes (currently after everything reachable from a start), and how visual coordinates should break ties when diagram information is missing (currently document order).

### 3.5 Layout with ELK

- **F-ELK-1: an undeclared runtime dependency.** `elk.alg.layered` requires `org.eclipse.xtext.xbase.lib` at runtime (OSGi `Require-Bundle`), but its POM does not declare it. Without it, layout fails with `NoClassDefFoundError`. Xbase lib 2.43.0 and later are compiled for Java 21, so **2.42.0 must be pinned** for Java 17.
- No OSGi is needed. ELK registers its algorithms through `ServiceLoader` and runs from plain Maven dependencies.
- Configuration used: layered, direction right, orthogonal routing, `INCLUDE_CHILDREN` hierarchy handling, `considerModelOrder=NODES_AND_EDGES`. Expanded subprocesses become hierarchical nodes. Boundary events become ports on the south side of their host, with the event shape centred on the port.
- `ElkLayoutExperiment` checks:
  - every edge segment is orthogonal;
  - no shapes overlap (apart from containers and boundary events);
  - the process XML outside DI is unchanged;
  - the result is identical on a second run (deterministic);
  - laying out an already laid-out file changes nothing (idempotent);
  - laying out the XML-reordered document gives identical geometry.

  The last check matters because nodes are given to ELK in graph order, not document order. That removes the visual-to-XML oscillation risk named in §2.4.
- DI is written by replacing only the `dc:Bounds` and `di:waypoint` text, using the same source ranges as 3.2. Label bounds that would be stale are dropped, so renderers fall back to their default label placement.
- Rendered in bpmn-js for inspection: `docs/iteration-0/elk-layout-comparison.jpg`. The branching fixture looks right. The loop fixture is readable, but it shows the BPMN-specific work that Iteration 9 has to do:
  - event subprocesses are placed as a separate component on the left instead of below;
  - gateway branches leave from the side, not from the top and bottom corners;
  - labels need their own placement.
- **Not validated:** pools and lanes. ELK has no swimlane concept, so lanes need either one ELK partition per lane or BPMN-specific post-processing. Treat this as the largest layout risk.

### 3.6 Performance

Measured on a warm JVM with the synthetic generator, after removing the quadratic paths:

| Flow nodes | Bytes | Reorder (parse, graph, rewrite) | Layout (parse, ELK) | ELK alone | DI write |
|---|---|---|---|---|---|
| 402 | 182 KB | 66 ms | 103 ms | 58 ms | 16 ms |
| 2,002 | 922 KB | 182 ms | 335 ms | 155 ms | 35 ms |
| 8,002 | 3.7 MB | 440 ms | 878 ms | 465 ms | 114 ms |

- Each time scales roughly linearly with size.
- One CLI invocation from cold, `java -cp … StdinFormat < file`, takes about 250 ms in total. The JVM on its own (`java -version`) takes about 30 ms, so most of the time is class loading and the first Camunda parse.
- That is acceptable for on-demand CLI calls from editors, as §2.7 proposes. A persistent process is not justified by these numbers.

### 3.7 Embedded Groovy formatting with Groovy-Eclipse

Run through `spotless-maven-plugin` on scripts decoded from the fixtures:

- **Java 17 caps Groovy-Eclipse at 4.36.** Spotless hard-codes 17 → 4.36 and 21 → 4.41.
- It **downloads the Eclipse bundles from p2 update sites on first use**: about 80 s and 71 MB in `~/.m2/repository/dev/equo`. Later runs take about 2 s. Offline or locked-down CI needs a p2 mirror or a pre-filled cache.
- It is idempotent. It preserves `"""` and `'''` multiline string contents exactly and GString interpolation. It removes unnecessary semicolons (configurable), indents consistently and breaks `{ … }` blocks onto lines.
- **It does not normalise spacing.** `if(`, `){` and `setVariable("x",1)` stay as they are, even with the JDT spacing preferences set. Version 4.41 on Java 21 behaves the same. So the `ARCHITECTURE.md` §2.3 example output (`if ("Activate"…) {`) **cannot be produced**, and "consistent spacing around operators and method arguments" is not available from this formatter.
- It changed the leading whitespace inside a `/* … */` block comment.
- Invalid syntax gives an error and leaves the file unchanged, which is good for "report without corrupting".
- **Embedding is not trivial.** `GrEclipseFormatterStep.createBuilder` needs a Maven `Provisioner` and a `P2Provisioner`. The Spotless Gradle and Maven plugins supply these, but `spotless-lib-extra` alone does not. Calling it from our own library would mean implementing both, with network access at runtime, or bundling the resolved Eclipse jars.

There is no other established, licence-compatible Groovy formatter on the JVM. `npm-groovy-lint` is GPL-3.0 and Node-based.

### 3.8 Spotless consumption

A separate consumer Maven project formatted `.bpmn` files, including a path with a space, through Spotless's built-in `nativeCmd` step. It called a stdin-to-stdout entry point:

```xml
<format>
  <includes><include>src/**/*.bpmn</include></includes>
  <nativeCmd>
    <name>bpmnfmt</name>
    <pathToExe>${java.home}/bin/java</pathToExe>
    <arguments>
      <argument>-cp</argument><argument>${bpmnfmt.classpath}</argument>
      <argument>bpmnfmt.experiments.StdinFormat</argument>
    </arguments>
  </nativeCmd>
</format>
```

`spotless:check` failed on unformatted files, `spotless:apply` fixed them, and `check` then passed. The output was byte-identical to the Java API output. **No custom Spotless integration is needed**, which matches §2.11.

Constraints for Iteration 7:

- `nativeCmd` passes only the content, not the file path, so configuration has to be passed as an explicit argument.
- The consumer needs a resolvable CLI artifact, for example a runnable jar copied by `maven-dependency-plugin`.
- `pathToExe` must work on Windows (`java.exe`). That was not tested.

### 3.9 Camunda Modeler

**Serialization.** Every reordered fixture was imported and saved again with `bpmn-moddle` and the Camunda moddle extension, which is the serializer Modeler uses:

- **Flow-node order and sequence-flow order are preserved**, so Modeler will not undo the XML ordering. The collaboration fixture came back byte-identical.
- Scripts, conditions and the unknown extension survive. A second save is stable.
- Modeler itself changes a few things, independent of bpmnfmt:
  - it drops XML comments inside a process;
  - it turns CDATA scripts into escaped text, which means the same thing;
  - it writes `&amp;` in attributes as `&#38;`;
  - it re-indents mixed-content extensions;
  - it removes explicit default attributes such as `isInterrupting="true"`.

  bpmnfmt's whitespace conventions should match `bpmn-moddle`'s `format: true` output to avoid ping-pong.

**Plugin mechanics.** These come from the Modeler 5.54 source. A plugin was not run, because Modeler is not installed on this machine.

- Menu entries (`menu.js`) run in the Electron main process with full Node, so they can start the Java CLI with an argument array.
- Client plugins run in a sandboxed, context-isolated renderer. They can get the current XML from the modeler instance, including unsaved changes, through `saveXML`. They cannot start processes, and `backend.send` accepts only a fixed allow-list of IPC channels.
- The page CSP restricts only `script-src`, so a client plugin can reach a `127.0.0.1` endpoint that the main-process part opens. That endpoint must use a random port and token, and it would start the CLI per request.
- A menu click can reach the client plugin through the Modeler's own `menu:action` `emit-event` pattern.
- Re-importing XML resets undo history and selection. XML-only formatting does not change the diagram, so the plugin can apply the returned order to the existing model, and layout can be applied as undoable modelling commands.

Feasibility: **likely, with medium risk.** The localhost bridge and `_getGlobal('backend')` are not a documented, stable plugin API. Iteration 15 should start with a running spike on a pinned Modeler version.

### 3.10 Dependency longevity and licensing

- **Camunda 7 Community Edition reached end of life with 7.24.0 on 14 October 2025.** Camunda says no further Community releases or security patches will follow. The model API is pure parsing code that bpmnfmt uses read-only, which limits the exposure. The Apache-2.0 fork Operaton (`org.operaton.bpm.model:operaton-bpmn-model`, 2.2.2) is a near drop-in replacement under another package name. Keep all Camunda types inside `bpmn-model` and `bpmn-graph` so a switch stays local.
- Licences seen:
  - Camunda model API, Woodstox and Guava: Apache-2.0
  - JGraphT: LGPL-2.1-or-later or EPL-2.0
  - ELK, EMF and Xtext xbase lib: EPL-2.0
  - Groovy-Eclipse and JDT: EPL-2.0, downloaded at runtime and not redistributed
  - bpmn-js: the bpmn.io licence, which requires the watermark to stay visible

  None blocks Apache-2.0 for bpmnfmt. EPL-2.0 notices must go into `THIRD_PARTY_NOTICES.md` when distributing.

## 4. Recommended architectural decisions

1. **Write XML by moving original source text, not by re-serialising a DOM.** Camunda stays the parser and typed model (read-only). Woodstox supplies exact source ranges. This replaces "Use Camunda's XML manipulation and serialization capabilities initially" in §3.2, which the findings in 3.1 rule out. See [ADR 0001](decisions/0001-source-preserving-xml-rewriting.md).
2. **Declaration order: flow nodes first, then other flow elements in their original relative order.**
3. **Ordering algorithm: SCC condensation plus predecessor-complete, depth-first emission.** Drop post-dominator analysis from the plan unless a fixture needs it, because JGraphT does not provide it.
4. **Give ELK nodes in graph order**, so that layout and XML ordering cannot oscillate.
5. **Pin `org.eclipse.xtext.xbase.lib` 2.42.0** next to ELK and add a test that fails if a Java 21 build of it arrives.
6. **Linting needs a lenient read path**, for example the Woodstox source tree, because Camunda rejects documents with broken references.
7. **Avoid `getModelElementsByType` on whole documents.** Walk scopes instead.
8. **Groovy: reconsider the formatting goals before Iteration 10.** (Outcome: deferred.) Either accept Groovy-Eclipse as an indentation-only formatter and remove operator and argument spacing from §2.3, or keep looking for another established formatter. Also decide how the scripts module gets the Eclipse bundles: a runtime p2 download, or bundled at build time.
9. **Spotless through `nativeCmd`**, with configuration passed explicitly, and no custom adapter.
10. **Keep CLI-per-request** for editors. 250 ms cold is acceptable.

Proposed `ARCHITECTURE.md` changes, left for the owner to decide:

- §3.2: decision 1.
- §2.1: decision 3.
- §2.3: decision 8.
- §3.1: add Woodstox to the technology table.
- §8: record that this validation happened.

## 5. Not validated, and remaining risks

- **Linux and Windows were not run.** Path handling used only `Path` and `ProcessBuilder` argument arrays, and CRLF was tested in-process, but the Iteration 1 CI matrix must confirm all three.
- **Camunda Modeler was not run**, only researched (3.9).
- No Camunda engine was used to prove that runtime behaviour is unchanged. Structural checks only (§7.2 says this is not proof).
- Pools and lanes layout, label placement and gateway port sides were not attempted.
- Whitespace normalisation (re-indenting XML) was not prototyped. The source-range approach supports it, but rules for mixed content and scripts are needed.
- Groovy reinsertion into XML (decode, format, encode, indent) was not prototyped. The formatter was validated on decoded scripts only.
- The VS Code integration was outside the requested priorities.

## 6. Experiments removed after recording

| Experiment | Why it was removed |
|---|---|
| Camunda parse and write round trip as the formatter's writer | Lossy and not idempotent (3.1) |
| JDK StAX character offsets | Wrong offsets (3.2) |
| "Keep slots" placement of sequence flows | Superseded by decision 2 |
| Synthetic documents built with the Camunda fluent builder | Quadratic, so replaced by a text generator |
| bpmn-js viewer page, Groovy-Eclipse scratch project, Spotless consumer project | Ran from a temporary folder and were never added to the repository. Their configuration and results are recorded above. |

## 7. Reproducing

Run the following from `experiments/iteration-0` with `JAVA_HOME` pointing at a Java 17 JDK:

```bash
mvn -B clean test
```

13 experiments pass. `PythonParityExperiment` prints the comparison with the Python prototype's expected orders instead of asserting it. Output written for inspection goes to `target/experiment-output/`: `reorder/` and `layout/`.

## 8. Readiness for Iteration 1

Iteration 1 (repository foundation) depends on none of the open questions: Maven parent, Java 17, wrapper, JUnit, AssertJ, formatting, a three-OS CI and fixtures. The decisions that matter later (1 to 7) are backed by passing experiments. The remaining risks belong to Iterations 9, 10 and 15 and are documented above. **Ready to proceed.** Fixing decision 1 and decision 8 in `ARCHITECTURE.md` before Iteration 2 would stop later iterations from following the outdated "Camunda serialization" guidance.
