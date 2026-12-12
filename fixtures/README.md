# BPMN fixtures

Synthetic BPMN documents shared by all tests. Never add proprietary BPMN files.

## Layout

```text
fixtures/<category>/<scenario>/
├── input.bpmn             the document under test
└── expected-order.json    optional: expected flow-node order per process or subprocess id
```

Categories: `linear`, `branching`, `cyclic`, `subprocesses`, `events`, `collaborations`, `embedded-groovy`, `extensions`, `diagram-interchange`, `encoding` and `invalid`. Add other expected files (`expected-format.bpmn` and so on) with the features they test.

## Rules

`FixtureCatalogTest` enforces these (`./mvnw -pl fixtures verify`):

- Fixtures outside `invalid/` are schema-valid. Fixtures in `invalid/` are refused, and their directory names the reason.
- No `DOCTYPE`.
- An `expected-order.json` lists every flow node of its scope exactly once.

`.bpmn` files are excluded from line-ending conversion, because some fixtures depend on exact bytes.

## Provenance

28 scenarios come from the Python prototype `bpmn-formatter`. Two of them had root elements moved before the diagram to make them schema-valid; the original of one is kept as `invalid/root-element-after-diagram`. Three were written for Iteration 0.
