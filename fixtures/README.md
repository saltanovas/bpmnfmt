# Test BPMN files

Example BPMN files that every module's tests use. They are all made up. Never add real company files here.

## Layout

Each example has its own folder, grouped by topic:

```text
fixtures/<topic>/<example>/
├── input.bpmn             the file to test
└── expected-order.json    optional: the order we expect elements to end up in
```

Topics: `linear`, `branching`, `cyclic`, `subprocesses`, `events`, `collaborations`, `embedded-groovy`, `extensions`, `diagram-interchange`, `encoding` and `invalid`. When a new feature needs its own expected result (such as `expected-format.bpmn`), add that file next to `input.bpmn`.

`expected-order.json` lists, for each process or subprocess, the ids of its tasks, events and gateways in the order we expect. `expected-format.bpmn` is the exact file the XML formatter should produce, and `expected-layout.bpmn` the exact file the diagram layout should produce, with the default settings.

## Rules

A test (`FixtureCatalogTest`, run with `./mvnw -pl fixtures verify`) checks that:

- every file outside `invalid/` is valid BPMN, and every file inside it is refused. Name an `invalid/` folder after what's wrong with it;
- no file contains a `DOCTYPE`;
- `expected-order.json` lists every element exactly once;
- `expected-format.bpmn` and `expected-layout.bpmn` are valid BPMN.

Git never changes line endings in `.bpmn` files, because some examples test exact bytes (such as Windows line endings).

## Where they came from

28 examples come from the earlier Python prototype, `bpmn-formatter`. Two of them broke BPMN rules, so we fixed them. The original, broken version of one is kept in `invalid/root-element-after-diagram`. The other 3 were written for Iteration 0, and `subprocesses/nested-transaction` and `collaborations/lanes-with-loops` for Iteration 9.
