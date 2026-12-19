# Open questions and limitations

Three lists:

- **To do:** features we agreed to build that aren't in the roadmap yet.
- **Open questions:** things we chose not to decide yet, or decided for now but want to look at again. Each says when to come back to it.
- **Limitations:** things bpmnfmt can't do. Each says whether a fix is planned.

Decisions that are settled live elsewhere: in [ARCHITECTURE.md](../ARCHITECTURE.md), the [decision records](decisions/) and the [Iteration 0 report](iteration-0-technical-validation.md). When an open question is settled, move the outcome there and delete it here. When a limitation is fixed, delete it and mention it in the commit.

## To do

The first two change the process file itself, not only how it looks. So far bpmnfmt only moves things, so each needs a decision record before it is built. None of the three has an iteration yet. For the first two, the complete formatting pipeline in Iteration 11 is a natural place, because both have to run before layout and XML formatting.

### Add a closing gateway where branches meet

When two or more arrows go into one task or event, put an exclusive gateway in front of it: the arrows go into the gateway, and one new arrow goes on to the target. Diagrams then all join branches the same way, and an end event keeps its label below it.

- **It is a setting, off by default**, such as `layout.add-merge-gateways: true`.
- An exclusive gateway lets every arriving token through, as the target does today, so the process should do the same thing. The engine's history does get an extra step.
- The gateway and its arrow need ids that are the same on every run. See the next item.
- To decide: whether an arrow that loops back to a task counts as a branch.

*Agreed 18 December 2026.*

### Predictable ids

Give elements ids made from their type and name, such as `UserTask_CheckOrder` instead of `Activity_0x3k9fz`, so the same element always gets the same id.

- Every reference has to change with the id: arrows, lanes, default flows, boundary events, message flows and the diagram.
- **Ids are also used outside the file**: in code, tests, listeners, reports and the migration of running process instances. bpmnfmt can't see those, so renaming can break them.
- To decide: whether it is a setting that is off by default, as that risk suggests; what to do with elements without a name, with two elements of the same type and name, and with names that have characters an id can't have; and whether process ids, which start processes, are left alone.

*Agreed 18 December 2026.*

### A VS Code extension that runs NullAway while you type

A separate project, not part of bpmnfmt. Today VS Code shows null warnings from Eclipse's checker, which doesn't always agree with the NullAway check in our build:

- It says nothing about a method that [no-npe](https://github.com/vegardit/no-npe) doesn't list.
- It warns about some correct code, such as `map.get(key)` after `containsKey(key)`, or calling `element.name()` again after checking it for null.

We found no existing extension that runs NullAway or Error Prone. A quick test looked promising: a compiler kept running in the background checked one unsaved file with NullAway in about 0.3 seconds. The extension would check the open file after a pause in typing and recheck the module on save. Start with NullAway and Maven only. The harder parts are reading library paths and NullAway options from Maven, and staying correct when several files change at once. Once it works, remove the `editor-null-annotations` profile and the Eclipse settings.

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

### Bringing BPMN into `spotless:apply` for Maven

Gradle formats BPMN inside Spotless ([ADR 0002](decisions/0002-spotless-step.md)). Maven can't load outside Spotless steps, so for now it runs bpmnfmt as its own goal next to Spotless ([ADR 0003](decisions/0003-maven-runs-bpmnfmt-next-to-spotless.md)). It's fast and complete, but it's one more command. The ways forward, each needing the one before:

1. Publish bpmnfmt to Maven Central.
2. Our own `bpmnfmt-maven-plugin`, if the exec-maven-plugin setup feels clumsy.
3. A bpmnfmt step built into Spotless, so that `mvn spotless:apply` covers BPMN too. Needs the Spotless maintainers' agreement.

*Revisit once bpmnfmt is published. Raised 13 December 2026.*

### The main path along the top

Layout keeps the main path straight along the top and puts other branches below it, which is ELK's default way of placing shapes. The other way, centring a gateway between its branches, gave zig-zags where branches of different lengths join (tried 13 December 2026 on the example files). Some teams draw the main path in the middle instead.

*Revisit if someone asks for centred branches; it would be one more layout setting. Raised 13 December 2026.*

### Checking the layout in CI

`check` tells whether `format` would change a file; layout has no such mode yet. It could be `bpmnfmt layout --check`, or `check` could cover both once the complete formatting pipeline exists.

*Revisit with the complete formatting pipeline in Iteration 11. Raised 13 December 2026.*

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

- **ELK doesn't know about lanes.** It places the whole process, and then each shape moves down into its lane. A process that goes back and forth between lanes can get long arrows and arrows that cross each other. A better fit would tell ELK the lanes up front, but its layered layout has no such option. No fix planned yet.
- **Layout refuses lanes inside lanes, lanes outside a pool, pools drawn top to bottom, and a lane that lists a shape inside a subprocess.** Camunda Modeler doesn't draw the last two. No fix planned yet.
- **Message flows can cross shapes.** A message flow runs straight between its ends and steps sideways next to its source's pool. With three or more pools, it can cross the pools in between. Pools are not lined up to shorten message flows either. No fix planned yet.
- **Layout refuses collapsed subprocesses.** Their content is drawn on a page of its own (a second diagram), or not at all. Ad-hoc subprocesses are refused too, because Operaton doesn't know them. No fix planned yet.
- **A subprocess's size comes from its content.** A subprocess drawn bigger or smaller than its content shrinks or grows to fit it, and an empty one gets the size of a task. Its label stays where Camunda Modeler draws it, at the top.
- **Event subprocesses always go in a row below the rest of their scope**, even if they were drawn beside it. A long row makes the diagram wide. No fix planned yet.
- **Boundary events always go on the bottom of their activity**, spread evenly, even if they were drawn on another side. Compensation boundary events are refused, because their handler is joined by an association, which layout doesn't support (see the next point).
- **Layout refuses text annotations, data objects, groups and other artifacts**, and the lines connecting them. Iteration 9 doesn't list them. No fix planned yet.
- **Layout refuses a document with more than one diagram, or with more than one process and no pools.** No fix planned yet.
- **Layout doesn't add missing shapes or arrows.** An element that isn't drawn makes it refuse the file. No fix planned yet.
- **Labels can overlap other things.** They go where Camunda Modeler puts them, without checking what is already there. A label wider than the gap between two shapes reaches into them, and a long arrow label can cross another arrow. No fix planned yet.
- **Layout doesn't add labels.** A named element without a label in the diagram stays without one; Camunda Modeler then draws the name at its default place.
- **Loops and blocked arrows can share a line.** Each goes around the shapes it passes, and loops around loops are stacked, but two of them that start or end at the same shape, or arrows of different detours, can run along each other for a stretch. Where neither going under nor over works, ELK's route is used, which can hug the shapes. No fix planned yet.
- **There is no check mode for layout**, like `check` is for `format`, so CI can't yet fail on a diagram that isn't laid out. See "Checking the layout in CI" above.
- **ELK's helper library `xbase.lib` is pinned to 2.42.0**, because newer versions need Java 21.
- **ELK makes the command-line zip about 10 MB bigger** (15 MB in all), mostly Guava and EMF, which ELK needs. No fix planned.

### Integrations

- **Camunda Modeler changes files when it saves them:** it removes comments inside processes and rewrites some special characters. Our order survives. Out of our hands.
- **A Modeler plugin can reach bpmnfmt only in an unofficial way.** *To be tried first in Iteration 15.*
- **With Maven, BPMN files aren't part of `spotless:apply`.** They're checked in `mvn verify` and formatted with `mvn exec:java@bpmnfmt-format`. See "Bringing BPMN into `spotless:apply` for Maven" above.
- **With Maven, a failed check ends with a stack trace** from exec-maven-plugin ("System::exit was called with return code N"). bpmnfmt's own messages are just above it. Goes away with our own Maven plugin.
- **With Gradle, one configuration file applies to the whole build**, named in the build file. The command line, and the Maven setup, find the nearest one per BPMN file instead. No fix planned: Spotless decides what's an input for the whole format, not per file.
- **With Gradle, the Spotless step doesn't pass on bpmnfmt's warnings**, such as a scope left unsorted; Spotless has no place for them. Run `bpmnfmt check` to see them.
- **bpmnfmt isn't published yet**, so both examples need `./mvnw install` of bpmnfmt first. *Planned for release in Iteration 17.*

### Not checked yet

- **That reordered processes run the same on an engine.** So far we only check that the structure stays the same.
