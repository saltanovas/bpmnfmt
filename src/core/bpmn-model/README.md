# bpmn-model

Reads a `.bpmn` file safely and gives the rest of bpmnfmt three views of it: what the file contains, where each element sits in the text, and where it is drawn.

Every other module starts here. It is the only place, together with `bpmn-graph`, that uses Operaton.

## What it does

- **Refuses unsafe or broken files** with a clear error and the line number: files that are not UTF-8, contain a `DOCTYPE`, have duplicate ids, or break BPMN rules.
- **Understands the content** through Operaton: tasks, events, gateways, sequence flows and so on, as Java objects.
- **Records positions in the text.** For every BPMN element with an id, it knows where the element starts and ends in the original file. The formatter uses this to move elements by cutting and pasting text ([ADR 0001](../../../docs/decisions/0001-source-preserving-xml-rewriting.md)).
- **Lists the scopes**: each process and subprocess, with the tasks, events and gateways it contains and its sequence flows, in file order.
- **Reads the drawing**: the box of each shape and the points of each arrow, so other modules can tell what is drawn above what.
- **Gives back the exact original bytes**, including a byte order mark if there was one.

## Main types

| Type | Purpose |
|---|---|
| `BpmnDocument` | Entry point. `BpmnDocument.read(bytes)` checks and loads a file; `withText(text)` reads a changed version of it, encoded the same way. |
| `Scope` | One process or subprocess and its contents. |
| `Collaboration` | The pools, from `collaboration()`, and the message flows between them. `lanes(processId)` gives the lanes of a process. |
| `SourceSpan` | Start and end of an element in the text. |
| `DiagramGeometry` | Where each element is drawn: shape boxes and arrow points. |
| `ElementSummary` | An element's type, id and label, from `BpmnDocument.summary(id)`, for showing it to a person. |
| `BpmnDocumentException` | Why a file was refused, with its line (and column, where known). |

```java
BpmnDocument document = BpmnDocument.read(Files.readAllBytes(path));
for (Scope scope : document.scopes()) {
    SourceSpan span = document.span(scope.id()).orElseThrow();
    String xml = span.of(document.text());   // the scope's original XML
}
```

It only reads. It never writes or changes a file.

## Note for contributors

Don't use Operaton's `getModelElementsByType` on a whole document: it gets very slow on big files (up to 29 seconds on 8,000 elements). Walk the processes and subprocesses instead, as `BpmnDocument` does.
