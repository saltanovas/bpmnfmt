# bpmn-format

Formats the XML of a BPMN file so it reads in the same order as the process. It changes two things: the order of declarations, and the whitespace between elements (indentation and blank lines). Everything else, including the text inside elements, stays as it was.

Builds on `bpmn-model` (reading the file) and `bpmn-graph` (working out the order).

## What it does

- **Puts flow nodes in reading order** in every process and subprocess: start events first, then the steps in the order the flow reaches them, then end events, then event subprocesses (they are handlers, not steps of the flow; inside, each is ordered by the same rules). Branches go top to bottom as drawn, and where branches join, the joining step comes after all its branches. Unconnected steps come after the rest, top to bottom.
- **Keeps sequence flows in their original order**, after the flow nodes. The engine checks gateway conditions in that order, so changing it would change what the process does.
- **Sorts the diagram the same way.** In the diagram section at the end of the file, shapes and arrows follow the order of the elements they draw: pools and lanes first, then the flow nodes as the process runs, then the sequence flows. Their coordinates never change.
- **Moves comments with their element.** A comment on the line above an element moves with it; a comment at the end of an element's line stays with that element.
- **Re-indents** the whitespace between elements: one line per tag, two spaces per level by default. Blank lines between elements are removed. Text is never touched, so scripts, conditions and documentation stay exactly as written.
- **Checks every result** before returning it. A separate check reads the original and the result and confirms that only the order of flow nodes and diagram shapes, and the whitespace between elements, changed. If anything else differs, formatting fails and nothing is returned.

Everything else stays byte for byte as it was: attribute order, quoting, escaping, CDATA, line endings, the byte order mark, and every coordinate in the diagram.

## Main types

| Type | Purpose |
|---|---|
| `BpmnFormatter` | Entry point. Create one with its options, then call `format(document)` for each file. |
| `FormatOptions` | Settings. For now only the indentation size. The default is in [bpmn-config](../bpmn-config/README.md). |
| `FormatResult` | The formatted document, whether anything changed, and warnings about parts left as they were. |
| `BpmnFormatException` | The result failed the safety check. This means a bug in bpmnfmt; the input is unaffected. |

```java
BpmnDocument document = BpmnDocument.read(Files.readAllBytes(path));
BpmnFormatter formatter = new BpmnFormatter(new FormatOptions(2));
FormatResult result = formatter.format(document);
if (result.isChanged()) {
    Files.write(path, result.document().toBytes());
}
```

It never writes files itself; that is the caller's decision.

To use it from a terminal, see [bpmn-cli](../bpmn-cli/README.md).
