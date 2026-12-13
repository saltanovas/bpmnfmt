# bpmnfmt

🏴‍☠ rebel against messy bpmn

Tools that tidy up BPMN files for Camunda 7 and Operaton. The goal: when you open a `.bpmn` file, the XML reads in the same order as the process, the diagram is neatly laid out, and Git diffs show only real changes. Planned features include XML formatting, diagram layout, linting and a visual diff, usable from the command line, Spotless, VS Code and Camunda Modeler.

## Status

Early development. The XML formatter and a first diagram layout ([bpmn-layout](src/features/bpmn-layout/README.md)) work from Java and from the command line ([bpmn-cli](src/features/bpmn-cli/README.md)), reads its settings from `.bpmnfmt.yaml` ([bpmn-config](src/features/bpmn-config/README.md)), and works in other projects' builds: Gradle through Spotless, Maven as its own goal for now ([example](examples/build-tools/README.md)). Nothing is published yet: build it yourself.

| Step | State |
|---|---|
| 1. Project setup | Done |
| 2. Reading BPMN files safely ([bpmn-model](src/core/bpmn-model/README.md)) | Done |
| 3. Understanding how a process flows ([bpmn-graph](src/core/bpmn-graph/README.md)) | Done |
| 4. First version of the XML formatter ([bpmn-format](src/features/bpmn-format/README.md)) | Done |
| 5. XML formatter for branching processes | Done |
| 6. Configuration and command-line tool ([bpmn-config](src/features/bpmn-config/README.md), [bpmn-cli](src/features/bpmn-cli/README.md)) | Done |
| 7. Using bpmnfmt from Spotless and CI ([example](examples/build-tools/README.md)) | Done |
| 8. Basic visual formatting ([bpmn-layout](src/features/bpmn-layout/README.md)): one process with tasks, events and gateways | Done |
| 9. Advanced visual formatting: pools, lanes, subprocesses, boundary events, labels | In progress: labels, grid, loops, boundary events, subprocesses, pools and lanes done |

## Building

You need JDK 25 to build. bpmnfmt itself runs on Java 17 or newer. Maven is downloaded automatically.

```bash
./mvnw verify
```

This also builds the command-line tool as a zip in `src/features/bpmn-cli/target/`. See [bpmn-cli](src/features/bpmn-cli/README.md) for how to run it.

## Documentation

- [Architecture and roadmap](ARCHITECTURE.md)
- [How to contribute](CONTRIBUTING.md)
- [Open questions and limitations](docs/open-questions-and-limitations.md)
- [Iteration 0: checking the risky parts first](docs/iteration-0-technical-validation.md)
- [Decision records](docs/decisions/)
