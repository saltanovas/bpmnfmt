# bpmnfmt

🏴‍☠ rebel against messy bpmn

Java 17 libraries and tools for BPMN 2.0 files used with Camunda 7 and Operaton: XML formatting in reading order, visual layout, linting, visual diff, and integrations for Spotless, the CLI, VS Code and Camunda Modeler.

## Status

Early development. **No formatting, layout or linting is available yet.**

| Iteration | State |
|---|---|
| 1. Repository foundation | Done |
| 2. BPMN model: safe reading, source positions, scopes | Done |
| 3. Graph: control flow per scope, loops, deferred-join traversal | Done |
| 4. Basic XML formatter | Next |

## Building

Needs JDK 17. Maven comes with the wrapper.

```bash
./mvnw verify
```

## Documentation

- [Architecture and roadmap](ARCHITECTURE.md)
- [Contributing](CONTRIBUTING.md)
- [Known limitations](docs/known-limitations.md)
- [Iteration 0 technical validation](docs/iteration-0-technical-validation.md)
- [Decision records](docs/decisions/)
