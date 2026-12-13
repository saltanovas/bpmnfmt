# Open questions and limitations

Two lists:

- **Open questions:** things we chose not to decide yet, or decided for now but want to look at again. Each says when to come back to it.
- **Limitations:** things bpmnfmt can't do. Each says whether a fix is planned.

Decisions that are settled live elsewhere: in [ARCHITECTURE.md](../ARCHITECTURE.md), the [decision records](decisions/) and the [Iteration 0 report](iteration-0-technical-validation.md). When an open question is settled, move the outcome there and delete it here. When a limitation is fixed, delete it and mention it in the commit.

## Open questions

### How to arrange the modules in folders

Today the Java modules sit in `modules/`. That folder doesn't say anything about them. Some modules are internal helpers (`bpmn-model`, `bpmn-graph`), others are features users get (`bpmn-format`, later layout, lint and diff), and later there will be the command-line tool that puts them together. The options:

- **A. One folder per layer:** `foundation/` (model, graph), `features/` (format, layout, lint, diff), `app/` (config, CLI), `integrations/` (editor plugins). Clearest, at the cost of one more folder level. Current favourite.
- **B. Only the helpers in a folder** (`core/`), everything else at the root.
- **C. Merge model and graph** into one `bpmn-core` module.

A related question: should the helper modules be usable by others, or hidden with Java's module system so only the features and the CLI are public?

*Revisit before Iteration 6, which adds the config and CLI modules. Raised 13 December 2026.*

### More XML format options

The formatter has one option today, the indentation size. Possible additions, none of them in the spec yet: keep one blank line where the author put one (today all blank lines between elements are removed), wrap long tags, indent with tabs.

*Revisit when the configuration file arrives in Iteration 6. Raised 13 December 2026.*

### Sorting diagram shapes in process order

The diagram section (`bpmndi`) keeps its shapes in the order they were drawn. Sorting them to follow the process would make that part of the file easier to read too. Not planned.

*Revisit with the layout work in Iteration 8. Raised 13 December 2026.*

### Formatting Groovy scripts

Postponed on 10 December 2026. The only usable Groovy formatter (Groovy-Eclipse) fixes indentation but not spacing, so it can't produce what the spec asks for. It also downloads 71 MB on first use and is hard to use outside Spotless. Until then, scripts are kept exactly as written.

*Revisit if a better formatter appears, or if indentation-only formatting turns out to be enough.*

### Accepting files that break BPMN rules

Decided for now (10 December 2026): such files are refused. The engine rejects them anyway, and Camunda Modeler never writes them. The linter, though, will need to read broken files to report what is wrong with them.

*Revisit with the linter in Iteration 12.*

### Building with a newer JDK

The build needs exactly JDK 17, because the newest versions of Error Prone and Checkstyle need Java 21. Building with JDK 21 would let us upgrade them and use NullAway's stricter mode (which needs JDK 22). bpmnfmt itself would still run on Java 17.

*Revisit when the pinned tools become a problem, or before release in Iteration 17.*

### Testing on macOS and Windows in CI

CI runs on Linux only, to keep it fast (decided 10 December 2026). Iterations 1 to 3 also passed on macOS and Windows; since then we rely on writing cross-platform code.

*Revisit before release in Iteration 17, and as soon as anything platform-specific appears, such as the CLI's file handling in Iteration 6.*

## Limitations

### Reading files

- **Only UTF-8 files are read.** Camunda Modeler always saves UTF-8. No fix planned.
- **BPMN errors show a line number but no column**, because Operaton only reports the line. No fix planned.

### XML formatting

- **Branches follow the order of their sequence flows, not the drawing.** Today 11 of the 28 example orders from the Python prototype match. *Fix planned in Iteration 5.*
- **Unconnected elements come after the rest in the order they were declared**, not by their position in the diagram. *Fix planned in Iteration 5.*
- **A process or subprocess that contains an ad-hoc subprocess is not reordered**, because Operaton doesn't know that element. Its indentation is still fixed, and the result includes a warning. No fix planned.
- **Line breaks are never added or removed inside a line.** Elements written on one line stay on one line, and long tags are not wrapped. See "More XML format options" above.

### Diagram layout

- **ELK, the layout library, has no pools or lanes.** We need our own code for them; this is the biggest risk for layout. *Planned for Iteration 9.*
- **ELK needs BPMN-specific fixes** for event subprocesses, gateway arrows and labels. *Planned for Iteration 9.*
- **ELK's helper library `xbase.lib` is pinned to 2.42.0**, because newer versions need Java 21.

### Integrations

- **Camunda Modeler changes files when it saves them:** it removes comments inside processes and rewrites some special characters. Our order survives. Out of our hands.
- **A Modeler plugin can reach bpmnfmt only in an unofficial way.** *To be tried first in Iteration 15.*
- **Spotless gives external tools the file's content, not its name**, so settings have to be passed as arguments. *To be handled in Iteration 7.*

### Not checked yet

- **That reordered processes run the same on an engine.** So far we only check that the structure stays the same.
