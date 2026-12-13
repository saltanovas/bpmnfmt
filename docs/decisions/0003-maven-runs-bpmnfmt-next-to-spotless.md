# ADR 0003: In Maven, run bpmnfmt as its own goal, next to Spotless

Status: accepted, 13 December 2026. Replaces the Maven half of [ADR 0002](0002-spotless-step.md).

## The problem

Gradle runs bpmnfmt inside Spotless through our own step ([ADR 0002](0002-spotless-step.md)). Maven can't do the same: the Spotless Maven plugin only offers the steps built into it, because a pom is settings, not code, and there's no way to add a step from outside.

The only built-in step that can run bpmnfmt is `nativeCmd`, which starts the command-line tool once per file. That's what we used, and it had four problems:

1. **Slow:** each file starts Java and loads bpmnfmt again, about 0.4 seconds, and twice for a changed file. 31 files took 30 seconds.
2. **Config changes went unnoticed** until `mvn clean`, because Spotless didn't know `.bpmnfmt.yaml` matters.
3. **Errors were cut to their first line**, which hid bpmnfmt's reason.
4. **`spotless:apply` needed `mvn initialize` first**, to unpack bpmnfmt.

## Options

- **A. Keep `nativeCmd`.** BPMN stays part of `spotless:apply`, with all four problems.
- **B. Our own script engine for Spotless's `jsr223` step.** `jsr223` is meant for small rules written in Groovy or JavaScript; bpmnfmt would register an "engine" that is really the formatter. It would run inside the build, but nobody uses `jsr223` this way, and problem 2 would remain.
- **C. Replace a Spotless class through Maven's `implementation` attribute.** Fast, but it relies on Spotless's internal classes, which the spec rules out.
- **D. Run bpmnfmt's command line once, inside Maven, with `exec-maven-plugin`.** A standard plugin with a pom snippet and no code of ours. It sits next to Spotless rather than in it.
- **E. Our own `bpmnfmt-maven-plugin`.** Like D, but nicer to use (`mvn bpmnfmt:format`), at the cost of a module to write and maintain.
- **F. A bpmnfmt step built into Spotless.** The clean fix, but it needs bpmnfmt on Maven Central first, and the Spotless maintainers' agreement.

## Decision

D, for now. The example's pom checks the files in `mvn verify` and formats them with `mvn exec:java@bpmnfmt-format`.

It fixes all four problems: one start for the whole build (31 files format in under 2 seconds, Maven's own start included), the configuration is found per file just as on the command line, errors and warnings are shown in full, and no unpacking is needed. It also needs fewer pieces than A: no unpacking, no launcher scripts, no Windows profile, no explicit `--config`.

The price is that BPMN files aren't part of `spotless:apply`. A Maven project runs `mvn spotless:apply exec:java@bpmnfmt-format`.

## Consequences

- bpmnfmt's `main` ends with `System.exit`, which would end Maven itself. The pom sets `blockSystemExit`, and exec-maven-plugin then fails the build with "System::exit was called with return code N", followed by a stack trace that's only noise. bpmnfmt's own messages appear just above it.
- Every `mvn verify` checks every BPMN file again. That's fast enough not to matter.
- The pom names the version of `bpmn-cli` to use, so it still needs bpmnfmt in a Maven repository. Until bpmnfmt is published, that's the local one (`./mvnw install`).

## How to improve it

In order, each one building on the one before:

1. **Publish bpmnfmt to Maven Central.** Nothing else reaches other projects without it. Planned for Iteration 17, but could come sooner.
2. **E, our own Maven plugin**, if the exec setup feels clumsy: shorter goals, proper pom settings, no `System.exit` workaround, and it could skip unchanged files.
3. **F, a bpmnfmt step built into Spotless**, so that Maven gets a `<bpmnfmt>` block and BPMN joins `spotless:apply`. Our `BpmnfmtStep` is the starting point. This needs step 1, and we'd ask before opening a pull request there.

These are tracked in [open questions and limitations](../open-questions-and-limitations.md).
