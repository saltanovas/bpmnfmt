# Open questions and limitations

Two lists:

- **Open questions:** things we chose not to decide yet, or decided for now but want to look at again. Each says when to come back to it.
- **Limitations:** things bpmnfmt can't do. Each says whether a fix is planned.

Decisions that are settled live elsewhere: in [ARCHITECTURE.md](../ARCHITECTURE.md), the [decision records](decisions/) and the [Iteration 0 report](iteration-0-technical-validation.md). When an open question is settled, move the outcome there and delete it here. When a limitation is fixed, delete it and mention it in the commit.

## Open questions

### More XML format options

The formatter has one option today, the indentation size. Possible additions, none of them in the spec yet: keep one blank line where the author put one (today all blank lines between elements are removed), wrap long tags, indent with tabs.

The configuration file exists since Iteration 6, so any of these would be one more key in `.bpmnfmt.yaml`. None was added, because none was asked for.

*Revisit when someone asks for one. Raised 13 December 2026.*

### Formatting Groovy scripts

Postponed on 10 December 2026. The only usable Groovy formatter (Groovy-Eclipse) fixes indentation but not spacing, so it can't produce what the spec asks for. It also downloads 71 MB on first use and is hard to use outside Spotless. Until then, scripts are kept exactly as written.

*Revisit if a better formatter appears, or if indentation-only formatting turns out to be enough.*

### Accepting files that break BPMN rules

Decided for now (10 December 2026): such files are refused. The engine rejects them anyway, and Camunda Modeler never writes them. The linter, though, will need to read broken files to report what is wrong with them.

*Revisit with the linter in Iteration 12.*

### A JSON Schema for the configuration file

The spec asks for one, so editors can complete and check `.bpmnfmt.yaml`. With a single setting it would add little; bpmnfmt itself already refuses anything it doesn't understand.

*Revisit when the file has more settings, or with the VS Code extension in Iteration 13. Raised 13 December 2026.*

### A faster Spotless integration

Spotless runs bpmnfmt as an outside program, once per file, which costs about half a second each time and doesn't let Spotless see `.bpmnfmt.yaml`. A small Spotless step written in Java would run bpmnfmt inside the build without new processes, and could tell Spotless about the configuration file. The spec allows such an adapter only if the existing mechanism has a concrete problem; these two might count.

*Revisit when someone formats a project with many BPMN files, or before release in Iteration 17. Raised 13 December 2026.*

## Limitations

### Configuration and command line

- **The configuration search stops at the Git repository root.** Outside a Git repository it goes up to the root of the drive. Other version control systems are not recognised. No fix planned unless asked.
- **An unknown key, a wrong type or a value out of range in `.bpmnfmt.yaml` is always an error.** There is no way to keep settings for a newer bpmnfmt in the same file. This is on purpose: `version` is the way to change the format. No fix planned.
- **On Windows, file permissions and other file attributes are not copied** when a file is replaced; on macOS and Linux the permissions are kept. No fix planned unless someone hits it.
- **The command-line tool is not published anywhere yet.** You build the zip yourself. *Planned for release in Iteration 17.*

### Reading files

- **Only UTF-8 files are read.** Camunda Modeler always saves UTF-8. No fix planned.
- **BPMN errors show a line number but no column**, because Operaton only reports the line. No fix planned.

### XML formatting

- **Without a diagram, branches follow the order of their sequence flows.** Branch order comes from the drawing; elements that aren't drawn come after drawn ones, by id. No fix planned: there is nothing else to go by.
- **A process or subprocess that contains an ad-hoc subprocess is not reordered**, because Operaton doesn't know that element. Its indentation is still fixed, and the result includes a warning. No fix planned.
- **A diagram is not sorted if one of its shapes draws no declared element** (a shape without `bpmnElement`, or one that points to an element bpmnfmt doesn't know). The result includes a warning. No fix planned.
- **We haven't checked whether Camunda Modeler keeps the sorted diagram order** when it saves the file again. If it doesn't, the next format run sorts it again.
- **Line breaks are never added or removed inside a line.** Elements written on one line stay on one line, and long tags are not wrapped. See "More XML format options" above.

### Diagram layout

- **ELK, the layout library, has no pools or lanes.** We need our own code for them; this is the biggest risk for layout. *Planned for Iteration 9.*
- **ELK needs BPMN-specific fixes** for event subprocesses, gateway arrows and labels. *Planned for Iteration 9.*
- **ELK's helper library `xbase.lib` is pinned to 2.42.0**, because newer versions need Java 21.

### Integrations

- **Camunda Modeler changes files when it saves them:** it removes comments inside processes and rewrites some special characters. Our order survives. Out of our hands.
- **A Modeler plugin can reach bpmnfmt only in an unofficial way.** *To be tried first in Iteration 15.*
- **Through Spotless, the configuration file must be named explicitly** with `--config`, because Spotless passes a file's content, not its name. One file therefore applies to the whole Maven project. No fix planned: Spotless offers no way to pass the name.
- **Spotless doesn't notice changes to `.bpmnfmt.yaml`.** It remembers which files passed and only checks changed files again; after changing the configuration, run `mvn clean` once. No fix planned unless it bites; see "A faster Spotless integration" above.
- **Spotless shows only the first line of an error**, so bpmnfmt's reason for refusing a file is cut off. Run `bpmnfmt check <file>` to see it. Out of our hands.
- **Through Spotless, every file starts its own Java process** (about half a second each, twice for a changed file). Repeat runs are fast thanks to Spotless's memory of passed files. See "A faster Spotless integration" above.
- **`spotless:apply` on its own needs bpmnfmt unpacked first** (`mvn initialize spotless:apply`), because a single plugin goal doesn't run the lifecycle. No fix planned: it's how Maven works.

### Not checked yet

- **That reordered processes run the same on an engine.** So far we only check that the structure stays the same.
