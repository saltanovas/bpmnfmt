# bpmn-cli

The `bpmnfmt` command. It formats BPMN files in place, checks whether they are formatted, lays out their diagrams, and works with standard input and output for tools like Spotless. It is the only part of bpmnfmt that reads or writes files.

Builds on `bpmn-format` (formatting), `bpmn-layout` (diagram layout) and `bpmn-config` (the configuration file).

## Installing

`./mvnw package` builds `src/features/bpmn-cli/target/bpmnfmt-<version>.zip`. Unzip it anywhere and run `bin/bpmnfmt` (macOS, Linux) or `bin\bpmnfmt.cmd` (Windows). It needs Java 17 or newer: it uses `JAVA_HOME` if set, otherwise `java` on the `PATH`.

## Commands

```bash
bpmnfmt format order.bpmn            # format one file in place
bpmnfmt format .                     # every .bpmn file in this folder and below
bpmnfmt check .                      # report unformatted files, change nothing
bpmnfmt explain order.bpmn           # show the order formatting gives, change nothing
bpmnfmt layout order.bpmn            # lay out the diagram in place
bpmnfmt format --stdin < in.bpmn > out.bpmn
```

`check` is also the dry run: it says which files `format` would change.

`explain` shows the order `format` gives the flow nodes, so you can compare it with the diagram. It prints one table per scope: each process, then each subprocess (event subprocesses and transactions included) right after the table it appears in. It prints to standard output and never changes a file:

```text
order.bpmn
Process "Order handling" (Process_Order)
   #  Name            Type              Id
   1  Order received  start event       Start
   2  Ship            subprocess        Sub
   3  Done            end event         End
   4  On error        event subprocess  Event_Sub

Subprocess "Ship" (Sub), in Process_Order
   #  Name  Type         Id
   1  -     start event  Sub_Start
   2  Pack  task         Sub_A
   3  -     end event    Sub_End
```

`layout` lays out the diagram: shapes left to right in the order the process runs, arrows as Camunda Modeler draws them. It changes only coordinates, never the process, and is independent of `format`: run both to get both. Files it can't lay out yet, such as ones with collapsed subprocesses or lanes inside lanes, are refused with an error and left as they were; see [bpmn-layout](../bpmn-layout/README.md). There is no check mode for layout yet.

`-` means the element has no name. The tables come from the formatted result itself, not from a separate calculation, so they show exactly what `format` writes. Sequence flows are not listed: they always keep their original order. The options below work with `explain` too.

| Option | Meaning |
|---|---|
| `--config FILE` | Use this configuration file instead of looking for `.bpmnfmt.yaml`. |
| `--stdin` | Read one document from standard input. `format` and `layout` write the result to standard output. |
| `--stdin-filepath PATH` | Where the document on standard input lives. Used to find its configuration file and to name it in messages; the file doesn't have to exist. Without it, the search starts in the current folder. |
| `--include GLOB` | In folders, take only files that match. Repeatable. Default: every `.bpmn` file. |
| `--exclude GLOB` | In folders, skip files that match. Repeatable. |
| `--json` | Write messages as JSON, one object per line. |

Patterns are matched against the path relative to the folder given on the command line, with `/` between folders on every system. `**` crosses folders: `--exclude '**/generated/**'`. A file named directly on the command line is always processed. Hidden folders, such as `.git`, are never searched.

## Output and exit codes

Standard output carries only the BPMN with `format --stdin` and `layout --stdin`, or the tables from `explain`. Everything else goes to standard error: `Formatted <file>`, `Laid out <file>`, `Not formatted: <file>`, warnings and errors. With `--json`, each message is one line like:

```json
{"kind":"error","file":"order.bpmn","line":12,"column":5,"message":"The document is not well-formed XML: ..."}
```

`kind` is `formatted`, `laidOut`, `unformatted`, `warning` or `error`. `file`, `line`, `column` and `message` appear when they apply.

| Code | Meaning |
|---|---|
| 0 | Done. With `check`: every file is formatted. |
| 1 | `check` found files that aren't formatted. |
| 2 | Something went wrong: a file that can't be read, formatted or laid out, a broken configuration file, or a wrong command line. |

## Safety

- A file is written only after formatting succeeded and the result passed the formatter's own check. A file that can't be formatted is left as it was, and the other files are still processed.
- The new content is written to a temporary file in the same folder, then moved over the original in one step. A crash or a full disk never leaves a half-written file. File permissions are kept on macOS and Linux. For a link, the file it points to is replaced, and the link stays.
- Files that are already formatted are not touched at all.
- If a configuration file is broken, no file that it applies to is changed.
