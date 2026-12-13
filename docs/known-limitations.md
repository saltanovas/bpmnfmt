# Known limitations

Things bpmnfmt can't do, or that we decided to leave for later. Each entry says when we found it. When one gets fixed, remove it and mention it in the commit.

## Postponed

**Formatting Groovy scripts inside BPMN.** Not planned for now (decided 10 December 2026). The only usable Groovy formatter fixes indentation but not spacing, so it can't produce the result the spec asks for. It also downloads 71 MB on first use. Scripts are still kept exactly as written. We might revisit this if a better formatter appears, or if indentation-only formatting turns out to be enough. *(Iteration 0)*

## Files we refuse

- **Files that break BPMN rules**, even if they are valid XML. For example, a `<bpmn:message>` placed after the diagram section. We report the file and line, and leave it unchanged. The Camunda engine rejects such files anyway, and Camunda Modeler never creates them (decided 10 December 2026). *(Iteration 0)*
- **Files not in UTF-8.** Camunda Modeler always saves UTF-8, so this should rarely matter. *(Iteration 2)*

## XML formatting

- **Branches follow the order of their sequence flows, not the drawing.** The spec asks for top-to-bottom order as drawn; that comes in Iteration 5. Today 11 of the 28 example orders from the Python prototype already match. *(Iteration 4)*
- **Unconnected elements come after the rest, in the order they were declared**, not by their position in the diagram. *(Iteration 4, for Iteration 5)*
- **A scope that contains an ad-hoc subprocess is not reordered.** Operaton doesn't know that element, so bpmnfmt can't tell where it belongs. Its indentation is still fixed, and the result lists a warning. *(Iteration 4)*
- **Indentation never adds or removes line breaks inside a line.** Elements written on one line stay on one line, and long tags are not wrapped. *(Iteration 4)*
- **Blank lines between elements are removed**, to match Camunda Modeler's output. *(Iteration 4)*

## Other limits

- **BPMN errors show a line number but no column**, because Operaton only reports the line. *(Iteration 2)*
- **Ad-hoc subprocesses can't be reordered.** Operaton doesn't know this element type, because Camunda never supported running it. *(Iteration 0)*
- **We never let Operaton write files**, because it changes far more than we asked. See [ADR 0001](decisions/0001-source-preserving-xml-rewriting.md). *(Iteration 0)*
- **Don't use Operaton's `getModelElementsByType` on whole files.** It gets very slow on big files. Walk the process instead. *(Iteration 0)*

## Diagram layout

- **Pools and lanes aren't supported by ELK**, the layout library. We'll need our own code for them. This is the biggest open risk for layout. *(Iteration 0, to solve in Iteration 9)*
- **ELK needs BPMN-specific fixes** for event subprocesses, gateway arrows and labels. *(Iteration 0, to solve in Iteration 9)*
- **One of ELK's helper libraries, `xbase.lib`, is pinned to 2.42.0.** ELK needs it but doesn't say so, and newer versions need Java 21. *(Iteration 0)*

## Integrations

- **Camunda Modeler changes files when it saves them**: it removes comments inside processes and rewrites some special characters. Our order survives. *(Iteration 0)*
- **A Modeler plugin can only reach bpmnfmt in an unofficial way.** We need to try it on a fixed Modeler version first. *(Iteration 0, for Iteration 15)*
- **Spotless passes only the file's content to external tools, not its name**, so settings have to be passed as arguments. *(Iteration 0, for Iteration 7)*

## Building

- **The build needs exactly JDK 17.** Some build tools (Error Prone, Checkstyle) have newer versions that need Java 21, so we stay on the last versions that work with 17. If we ever build with JDK 21, we can upgrade them. bpmnfmt itself would still run on Java 17. *(Iteration 1)*
- **NullAway, our null checker, runs in its older mode.** Its newer mode needs JDK 22. *(Iteration 1)*
- **CI only runs on Linux** (decided 10 December 2026, to keep it fast). Iterations 1 to 3 also passed on macOS and Windows. Since then we rely on writing cross-platform code and on local builds.

## Not checked yet

- That reordered processes behave the same when run on an engine. So far we only checked that the structure stays the same.
