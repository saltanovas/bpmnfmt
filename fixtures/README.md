# BPMN fixtures

Synthetic, anonymised BPMN documents shared by every module's tests. Never add proprietary or company BPMN files here.

## Layout

```text
fixtures/<category>/<scenario>/
├── input.bpmn            the document under test
└── expected-*.{json,bpmn} expected results, only for features the scenario exercises
```

Categories: `linear`, `branching`, `cyclic`, `subprocesses`, `events`, `collaborations`, `embedded-groovy`, `extensions`, `diagram-interchange`, `encoding` and `invalid`.

### Expected results

- `expected-order.json` holds the expected reading order of flow-node declarations, per process or subprocess id. It lists every flow node of that scope exactly once.

Add further expected files (`expected-format.bpmn`, `expected-layout.bpmn`, `expected-lint.json`) as the corresponding features are implemented.

## Rules

- Every fixture outside `invalid/` must be valid against the BPMN schema, because bpmnfmt refuses documents that are not.
- Every fixture in `invalid/` must be refused. Name the directory after the reason.
- No `DOCTYPE` anywhere.
- `*.bpmn` files are excluded from Git line-ending conversion (`.gitattributes`): fixtures such as `encoding/crlf-bom-tabs` depend on exact bytes.

`FixtureCatalogTest` enforces these rules. Run it with `./mvnw -pl fixtures verify`.

## Provenance

- 28 scenarios with `expected-order.json` come from the earlier Python prototype `bpmn-formatter`. In `events/multiple-starts` and `events/boundary-events` the `message` and `error` root elements were moved before the diagram to make them schema-valid. The original version of the first is kept as `invalid/root-element-after-diagram`.
- `collaborations/lanes`, `embedded-groovy/listeners-and-script-tasks` and `subprocesses/loops-boundary-event-subprocess` were written for the Iteration 0 technical validation.
