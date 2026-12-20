# bpmn-layout

Lays out the diagram of a BPMN file: shapes left to right in the order the process runs, branches above and below each other, arrows drawn the way Camunda Modeler draws them. Only coordinates change; the process itself stays byte for byte as it was.

Builds on `bpmn-model` (reading the file) and `bpmn-graph` (the order of the process). The [Eclipse Layout Kernel](https://eclipse.dev/elk/) (ELK) does the placing.

## What it does

- **Places shapes with ELK's layered layout**, left to right. The main path runs straight along the top; other branches go below it, in the top-to-bottom order they were drawn in. Each shape goes as far left as its incoming arrows allow, so a short branch starts right after its gateway, as people draw it, and a long arrow takes it to the join.
- **Gives every shape its standard size**: 100 × 80 for tasks and other activities, 50 × 50 for gateways, 36 × 36 for events, with 50 between shapes left to right and 40 above each other. All of these are settings.
- **Draws arrows like Camunda Modeler.** Shapes in one row get a straight line. An arrow from a gateway to a shape above or below leaves through the gateway's top or bottom corner. An arrow to a shape above or below enters it from the bottom or top.
- **Draws loops and blocked arrows around the shapes**, as people do by hand in Camunda Modeler. An arrow that goes back, or that would cross a shape on its way right, leaves the bottom of its source, runs one vertical spacing below the shapes it passes, and enters the bottom of its target. A loop around another loop runs below it. Where the bottom is already taken, the arrow goes over the top instead. Only when neither works is ELK's route used.
- **Puts boundary events on the bottom of their activity**, spread evenly along it, with their centre on the bottom edge. Their arrows leave downwards and turn towards their target, which ELK places in a later column.
- **Lays out subprocesses and transactions from the inside out.** Their content is laid out first, on its own, and the subprocess becomes one big shape in its parent, sized to fit the content with 30 pixels of padding around it. Only expanded subprocesses are laid out.
- **Puts event subprocesses below the rest of their process or subprocess**, side by side from its left edge. They are handlers that can start at any time, not steps of the flow.
- **Draws an arrow from a shape back to itself** as a small loop under the shape: out three quarters along its bottom, back in a quarter along.
- **Lays out pools and lanes.** Pools are stacked top to bottom in the order they were drawn, 40 apart, all as wide as the widest. Each lane gets a band of the pool: ELK places the whole process, then every shape moves down into its lane's band, keeping its place relative to the other shapes of that lane. A lane is as high as its shapes and the loops between them, plus 30 pixels of padding. A pool drawn as a black box, without a process, keeps its height.
- **Draws message flows** straight down or up from their source towards the other pool. Where source and target aren't lined up, the flow steps sideways in the gap next to the source's pool.
- **Snaps shapes to a 10-pixel grid**, as Camunda Modeler does: the centre of every shape sits on a grid line. Shapes only ever move right or down to get there, so gaps grow by a few pixels at most and nothing new overlaps.
- **Keeps the diagram where it was**: the top-left corner stays in place, give or take the grid, so the diagram doesn't jump around in the editor.
- **Places labels where Camunda Modeler puts them.** An event's or gateway's label goes centred below it, or above it when an arrow leaves or enters through the bottom. A boundary event's label goes below it, right of its arrow. An arrow's label goes next to the arrow's middle segment: above it when the segment is horizontal, to its right when it is vertical, and below the bottom line of a loop. Labels keep their size, which the editor worked out from the text. Labels of other shapes move with their shape.
- **Changes only values.** It replaces the numbers in `dc:Bounds` and `di:waypoint`; quotes, attribute order, indentation, line endings and the byte order mark stay. An arrow's waypoints are written in the style of its first one.
- **Checks every result** before returning it: the result is read back, everything outside the diagram must be unchanged, and the diagram must say exactly what was calculated.

Laying out a laid-out diagram changes nothing.

## What it refuses, for now

Layout refuses a file it can't handle yet, with a message that says why, and the file stays as it was:

- lanes inside lanes, lanes outside a pool, and pools drawn top to bottom;
- a process outside the pools, or in more than one;
- collapsed subprocesses and ad-hoc subprocesses;
- text annotations, data objects and other artifacts;
- a document with more than one diagram, or with more than one process and no pools;
- an element that isn't drawn, or a diagram without the elements.

See [open questions and limitations](../../../docs/open-questions-and-limitations.md).

## Main types

| Type | Purpose |
|---|---|
| `BpmnLayout` | Entry point. Create one with its options, then call `layout(document)` for each file. |
| `LayoutOptions` | Spacing, shape sizes, the grid and subprocess padding. The defaults are in [bpmn-config](../bpmn-config/README.md). |
| `LayoutResult` | The laid-out document and whether anything changed. |
| `BpmnLayoutException` | The file uses something layout doesn't support yet (`isUnsupported()`), or the result failed the safety check (a bug in bpmnfmt). The input is unaffected either way. |

```java
LayoutOptions options = new LayoutOptions(50, 40, 100, 80, 50, 36, 10, 30);
BpmnDocument document = BpmnDocument.read(Files.readAllBytes(path));
LayoutResult result = new BpmnLayout(options).layout(document);
if (result.isChanged()) {
    Files.write(path, result.document().toBytes());
}
```

## Dependencies

ELK 0.12.2 and its helper library `xbase.lib`, pinned to 2.42.0 because newer versions need Java 21. ELK brings Guava and EMF, which make the command-line zip about 10 MB bigger.
