# ADR 0002: A Spotless step of our own, for Gradle now and for Spotless itself later

Status: accepted, 13 December 2026. Its Maven half is replaced by [ADR 0003](0003-maven-runs-bpmnfmt-next-to-spotless.md): Maven now runs bpmnfmt as its own goal next to Spotless.

## The problem

Iteration 7 connected bpmnfmt to Spotless through `nativeCmd`, Spotless's way of running an outside program on each file. It works on Linux, macOS and Windows, but it has five problems:

1. **Config changes go unnoticed.** Spotless remembers which files passed. It only knows the program and its arguments, not `.bpmnfmt.yaml`, so after changing the configuration it keeps accepting files formatted the old way until `mvn clean`.
2. **Errors lose their reason.** Spotless shows only the first line of a program's error, which is the command line, not bpmnfmt's message.
3. **It's slow.** Every file starts a Java process: 31 files took 30 seconds.
4. **Maven needs `mvn initialize spotless:apply`** after a clean, so that bpmnfmt is unpacked first.
5. **bpmnfmt isn't published**, so it has to be installed locally first.

Problems 1 to 3 come from running bpmnfmt outside the build. The spec allows a custom Spotless adapter only for "a concrete limitation of existing mechanisms"; these are concrete.

## Options

- **A. A Spotless step of our own.** One class that calls `BpmnFormatter` inside the build and tells Spotless about the configuration file. Gradle can load such a step today (`addStep`). Maven can't load steps from outside Spotless, so Maven would need Spotless to include it.
- **B. Our own Maven and Gradle plugins, without Spotless.** This fixes everything and could find the configuration per file like the command line. But users lose what Spotless gives them, above all one command (`spotless:apply`) for all their formatting, and we'd maintain two plugins.
- **C. Keep `nativeCmd` and soften the edges.** Gradle could fix problems 1 and 4 with task settings; Maven couldn't, and nothing fixes 2 and 3.

## Decision

A. The new module `src/integrations/bpmn-spotless` holds `BpmnfmtStep`.

What that leaves, per build tool:

| Problem | Gradle (`BpmnfmtStep`) | Maven (`nativeCmd`) |
|---|---|---|
| 1. Config changes go unnoticed | fixed | **remains**: run `mvn clean` once after changing `.bpmnfmt.yaml` |
| 2. Errors lose their reason | fixed: reason and line are shown | **remains**: run `bpmnfmt check <file>` to see the reason |
| 3. Slow | fixed: 31 files in under 2 seconds | **remains**: about a second per file on a first run or in CI |
| 4. Extra `initialize` step | fixed | **remains**: `mvn initialize spotless:apply` after a clean |
| 5. Not published | **remains** | **remains** |

Maven keeps these until Spotless itself includes a bpmnfmt step, because Maven can't load steps from outside Spotless. Offering the step to Spotless is a later step, which needs bpmnfmt on Maven Central first. It's tracked in [open questions and limitations](../open-questions-and-limitations.md).

Both examples live in one folder, [`examples/build-tools`](../../examples/build-tools), sharing the same files and configuration, and CI runs both on all three systems.

## Consequences

- The step depends on Spotless's library API (`FormatterStep`, `FileSignature`, `Lint`). That API is public, but it isn't promised to stay stable between Spotless major versions; the step is tested against one version (see the root `pom.xml`).
- With Spotless the configuration is still one file per build, not found per BPMN file as on the command line.
- Problem 5 remains until bpmnfmt is published to Maven Central.
