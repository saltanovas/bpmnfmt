# Known limitations and deferred decisions

A running list of constraints found while building bpmnfmt that limit what the toolkit can do, or that were deliberately put off. Add to it whenever a new one is found, and say which iteration found it. Remove an entry only when it is resolved, and say how.

## Deferred: embedded Groovy formatting

Found in Iteration 0. Decision of 10 December 2026: **not implemented in any iteration for now.**

- Groovy-Eclipse, the only established and licence-compatible Groovy formatter on the JVM, re-indents code and breaks blocks onto lines. It does **not** normalise spacing: `if(`, `){` and `f(a,1)` stay as they are, whatever the preferences say. So the output shown in `ARCHITECTURE.md` §2.3 cannot be produced.
- On Java 17, Spotless limits Groovy-Eclipse to version 4.36. 4.41 needs Java 21 and behaves the same.
- It downloads about 71 MB of Eclipse bundles from p2 update sites on first use. Using it from a library outside the Spotless plugins means implementing Spotless's Maven and p2 provisioners.
- Things to revisit later:
  - a newer formatter;
  - accepting indentation-only formatting;
  - bundling the Eclipse jars at build time.

What still applies: embedded scripts are preserved byte-for-byte by every operation, and Groovy syntax highlighting in VS Code (Iteration 13) does not depend on this.

## XML writing

- **The Operaton (formerly Camunda) BPMN Model API writer cannot be used for output.** It adds schema default attributes, sorts attributes, and inserts blank lines that multiply on every round trip. bpmnfmt writes by moving original source text instead (ADR 0001). Found in Iteration 0.
- **Schema-invalid documents are refused.** This was decided on 10 December 2026. Operaton validates against the BPMN XSD, so a well-formed file with, for example, `<bpmn:message>` after `<bpmndi:BPMNDiagram>` is not formatted. The formatter reports the file, line and column, leaves the file unchanged and exits with a failure status. The engine refuses such files at deployment too, and Camunda Modeler never writes them. A lenient reading path may be added later for linting (broken references), and only then reconsidered for formatting. Found in the Python port evaluation.
- **Only UTF-8 documents are accepted**, with or without a byte order mark. UTF-16, UTF-32 and other declared encodings are refused with a clear message. Camunda Modeler always writes UTF-8. Found in Iteration 2.
- **Schema errors report a line but no column.** Operaton's validation messages carry only the line. Found in Iteration 2.
- **Ad-hoc subprocesses are not modelled by Operaton**, so their contents cannot be ordered through the typed model. Found in the Python port evaluation.
- **Avoid `getModelElementsByType` on whole documents.** It is quadratic in document size in Operaton and Camunda alike. Found in Iteration 0.

## Diagram layout

- **ELK has no swimlane concept.** Pools and lanes need BPMN-specific handling on top of ELK. This was not attempted yet and is the largest layout risk, for Iteration 9.
- ELK places event subprocesses as separate components. Gateway branches leave from the side, and labels are not placed. All three need BPMN-specific adjustments in Iteration 9.
- `org.eclipse.xtext.xbase.lib` must be pinned to **2.42.0**: ELK needs it but does not declare it, and 2.43.0 and later need Java 21.

## Integrations

- **Camunda Modeler drops XML comments** inside a process, turns CDATA into escaped text, and spells `&` in attributes as `&#38;` when it saves. bpmnfmt cannot prevent this. Our ordering itself survives a Modeler save.
- **The Camunda Modeler plugin bridge relies on undocumented behaviour.** Client plugins cannot start processes or use custom IPC channels, so the planned route is a localhost bridge from the menu (main-process) part. It must be confirmed on a pinned Modeler version in Iteration 15.
- **Spotless `nativeCmd` passes only file content, not the file path**, so configuration must be passed as an explicit argument. Found in Iteration 0.

## Build tooling

Found in Iteration 1.

- **The build requires JDK 17 exactly.** Error Prone 2.43+ and Checkstyle 13+ need Java 21, so Error Prone 2.42.0 and Checkstyle 12.3.1 are pinned. The Eclipse formatter (4.41, through Spotless) runs on Java 17. Pinning one JDK keeps static analysis identical for everyone. Revisit if the build JDK moves to 21, which would not change the Java 17 runtime target.
- **NullAway runs in its standard mode, not JSpecify mode.** JSpecify mode needs JDK 22+, or a javac flag that JDK 17 lacks. `@NullMarked` and `@Nullable` from JSpecify are still honoured.

## Not yet verified

- **CI runs on Linux only** (decision of 10 December 2026, to keep CI light). Iterations 1 to 3 passed on Linux, macOS and Windows before the matrix was reduced. macOS and Windows support now rests on the cross-platform coding rules (AGENTS.md) and local builds; a problem specific to them would surface only when someone builds there.
- Runtime equivalence on an engine. Reordering was checked structurally only.
