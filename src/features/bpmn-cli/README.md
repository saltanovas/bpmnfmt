# bpmn-cli

The `bpmnfmt` command. It formats BPMN files in place, checks whether they are formatted, and works with standard input and output for tools like Spotless. It is the only part of bpmnfmt that reads or writes files.

Builds on `bpmn-format` (formatting) and `bpmn-config` (the configuration file).

## Installing

`./mvnw package` builds `src/features/bpmn-cli/target/bpmnfmt-<version>.zip`. Unzip it anywhere and run `bin/bpmnfmt` (macOS, Linux) or `bin\bpmnfmt.cmd` (Windows). It needs Java 17 or newer: it uses `JAVA_HOME` if set, otherwise `java` on the `PATH`.

## Commands

```bash
bpmnfmt format order.bpmn            # format one file in place
bpmnfmt format .                     # every .bpmn file in this folder and below
bpmnfmt check .                      # report unformatted files, change nothing
bpmnfmt order order.bpmn             # list the order formatting gives, change nothing
bpmnfmt format --stdin < in.bpmn > out.bpmn
```

`check` is also the dry run: it says which files `format` would change.

`order` shows the order `format` would give the flow nodes, so you can compare it with the diagram. Each process is listed, and each subprocess (including event subprocesses and transactions) is listed with its own contents indented under it, the same way they are nested in the XML. It prints to standard output and never changes a file:

```text
order.bpmn
Process "Order handling" (Process_Order)
  1. Start event "Order received" (Start)
  2. Subprocess "Ship" (Sub)
     1. Start event (Sub_Start)
     2. Task "Pack" (Sub_A)
     3. End event (Sub_End)
  3. End event "Done" (End)
```

The list comes from the formatted result itself, not from a separate calculation, so it is exactly what `format` writes. Sequence flows are not listed: they always keep their original order. The options below work with `order` too.

| Option | Meaning |
|---|---|
| `--config FILE` | Use this configuration file instead of looking for `.bpmnfmt.yaml`. |
| `--stdin` | Read one document from standard input. `format` writes the result to standard output. |
| `--stdin-filepath PATH` | Where the document on standard input lives. Used to find its configuration file and to name it in messages; the file doesn't have to exist. Without it, the search starts in the current folder. |
| `--include GLOB` | In folders, take only files that match. Repeatable. Default: every `.bpmn` file. |
| `--exclude GLOB` | In folders, skip files that match. Repeatable. |
| `--json` | Write messages as JSON, one object per line. |

Patterns are matched against the path relative to the folder given on the command line, with `/` between folders on every system. `**` crosses folders: `--exclude '**/generated/**'`. A file named directly on the command line is always processed. Hidden folders, such as `.git`, are never searched.

## Output and exit codes

Standard output carries only the formatted BPMN with `format --stdin`, or the list from `order`. Everything else goes to standard error: `Formatted <file>`, `Not formatted: <file>`, warnings and errors. With `--json`, each message is one line like:

```json
{"kind":"error","file":"order.bpmn","line":12,"column":5,"message":"The document is not well-formed XML: ..."}
```

`kind` is `formatted`, `unformatted`, `warning` or `error`. `file`, `line`, `column` and `message` appear when they apply.

| Code | Meaning |
|---|---|
| 0 | Done. With `check`: every file is formatted. |
| 1 | `check` found files that aren't formatted. |
| 2 | Something went wrong: a file that can't be read or formatted, a broken configuration file, or a wrong command line. |

## Safety

- A file is written only after formatting succeeded and the result passed the formatter's own check. A file that can't be formatted is left as it was, and the other files are still processed.
- The new content is written to a temporary file in the same folder, then moved over the original in one step. A crash or a full disk never leaves a half-written file. File permissions are kept on macOS and Linux. For a link, the file it points to is replaced, and the link stays.
- Files that are already formatted are not touched at all.
- If a configuration file is broken, no file that it applies to is changed.
