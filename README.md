# bpmnfmt

🏴‍☠ rebel against messy bpmn

bpmnfmt is a set of Java 17 libraries and tools for BPMN 2.0 files used with Camunda 7 and Operaton:

- graph-aware XML formatting that puts declarations into reading order,
- visual layout,
- linting,
- visual diff,
- integrations for Spotless, the CLI, VS Code and Camunda Modeler.

## Status

Early development. **No formatting, layout or linting features are available yet.**

| Iteration | State |
|---|---|
| 1. Repository foundation | Done |
| 2. BPMN model foundation (`modules/bpmn-model`): safe reading, source positions, scopes, element lookup, byte-exact writing | Done |
| 3. Graph foundation (`modules/bpmn-graph`): control-flow graph per scope, entries and terminals, reachability, loops, deferred-join traversal | Done |
| 4. Basic XML formatter | Next |

- [Architecture and roadmap](ARCHITECTURE.md)
- [Iteration 0 technical validation](docs/iteration-0-technical-validation.md)
- [Known limitations and deferred decisions](docs/known-limitations.md)
- [Architecture decision records](docs/decisions/)

## Building

You need JDK 17: the build checks for it, and the resulting libraries run on Java 17 and newer. Maven is downloaded by the wrapper.

```bash
./mvnw verify
```

On Windows, use `mvnw.cmd verify`.

See [CONTRIBUTING.md](CONTRIBUTING.md) for development details.
