# bpmn-spotless

A [Spotless](https://github.com/diffplug/spotless) step that formats BPMN files with bpmnfmt inside the build. Gradle uses it through `addStep(BpmnfmtStep.create(file(".bpmnfmt.yaml")))`; see [examples/build-tools](../../../examples/build-tools/README.md). Maven can't load steps from outside Spotless, so Maven builds run bpmnfmt as their own goal instead ([ADR 0003](../../../docs/decisions/0003-maven-runs-bpmnfmt-next-to-spotless.md)).

Builds on `bpmn-format` (formatting) and `bpmn-config` (reading `.bpmnfmt.yaml`). Spotless's own library is not bundled: the Spotless plugin that loads the step provides it.

## What it does

- Formats each file in the build's own Java process, with the settings of the configuration file it was given.
- Makes the bpmnfmt version and the configuration file part of the step, so Spotless checks every file again when either changes.
- Reports a file bpmnfmt refuses with bpmnfmt's reason and, where known, its line. A broken configuration file is reported with its own path and line.
- Keeps the file's byte order mark. Line endings are Spotless's job: set `lineEndings` to `PRESERVE`.

## Main types

| Type | Purpose |
|---|---|
| `BpmnfmtStep` | `create(configurationFile)` returns the Spotless `FormatterStep`. |
