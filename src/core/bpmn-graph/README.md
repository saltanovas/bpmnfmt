# bpmn-graph

Turns each process or subprocess into a graph of steps and arrows, and works out the order in which a person would read it. The XML formatter uses that order to rearrange the file.

Builds on `bpmn-model`.

## What it does

- **Builds a graph per scope.** Every task, event and gateway is a node. Every sequence flow is an arrow. A boundary event is linked to the task it is attached to.
- **Answers questions about the flow**: where it starts and ends, what can be reached from a given step, and which steps form loops.
- **Computes the reading order.** It walks the flow branch by branch, starting from the start events. A step where branches join comes only after every branch leading into it. Loops are detected from the connections, not from how the diagram is drawn. The result is the same however the file is currently ordered.
- **Breaks ties by the drawing.** When the flow leaves the order open, such as which branch of a gateway comes first, branches go top to bottom by the row their arrow is drawn in, and unconnected steps go top to bottom, then left to right.
- **Reports problems without failing**, for example a sequence flow that points outside its scope.

## Main types

| Type | Purpose |
|---|---|
| `ControlFlowGraph` | The graph of one scope. `ControlFlowGraph.of(document)` builds one per scope. |
| `ControlFlowEdge` | One arrow: a sequence flow, or a boundary event's link to its task. |
| `DeferredJoinTraversal` | Computes the reading order of a graph. |
| `VisualOrder` | Orders branches and unconnected steps top to bottom, from the diagram. |

```java
for (ControlFlowGraph graph : ControlFlowGraph.of(document)) {
    VisualOrder visual = VisualOrder.of(document.geometry());
    List<String> order = DeferredJoinTraversal
        .traverse(graph, visual.nodes(), visual.branches())
        .order();   // element ids
}
```

It does not change any file; it only computes the order.
