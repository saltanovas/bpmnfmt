# Using bpmnfmt in Maven and Gradle builds

This folder is a small project that checks and formats its BPMN files with bpmnfmt, once with Maven (`pom.xml`) and once with Gradle (`build.gradle.kts`). Both builds share the same BPMN files and the same `.bpmnfmt.yaml`, and produce the same result. This example sets 4-space indentation, so you can see the setting arrive.

| | Maven | Gradle |
|---|---|---|
| Check | `mvn verify` | `gradle spotlessCheck` |
| Format | `mvn exec:java@bpmnfmt-format` | `gradle spotlessApply` |
| How bpmnfmt runs | its own goal, next to Spotless | inside Spotless (`BpmnfmtStep`) |
| Configuration | the nearest `.bpmnfmt.yaml` for each file | the one file named in the build |
| 31 files | under 2 s | under 2 s |

## Why Maven doesn't go through Spotless

Spotless's Maven plugin can only use the steps built into it. A pom is settings, not code, so there's no way to hand it our step as Gradle does. The one built-in step that could run bpmnfmt starts a new Java process for every file, which was slow (30 seconds for 31 files), missed config changes and cut off error messages. So for now, Maven runs bpmnfmt's command line once for all files, next to Spotless. [ADR 0003](../../docs/decisions/0003-maven-runs-bpmnfmt-next-to-spotless.md) has the details and the plan to bring BPMN into `spotless:apply` later.

## Maven

Copy the plugin marked `bpmnfmt` in `pom.xml` into your project, and add a `.bpmnfmt.yaml` if you want settings other than the defaults.

[exec-maven-plugin](https://www.mojohaus.org/exec-maven-plugin/) runs bpmnfmt's command line inside Maven's own Java process, with bpmnfmt as the plugin's dependency. It has two executions:

- **`bpmnfmt-check`** runs `bpmnfmt check src` in `mvn verify`. The build fails if a file isn't formatted or bpmnfmt refuses it.
- **`bpmnfmt-format`** runs `bpmnfmt format src` when you ask for it: `mvn exec:java@bpmnfmt-format`. Together with your other formatting, that's `mvn spotless:apply exec:java@bpmnfmt-format`.

bpmnfmt works exactly as on the command line: it finds the nearest `.bpmnfmt.yaml` for each file, and shows its errors and warnings in full.

Things to know:

- **A failed check ends with a stack trace.** bpmnfmt ends with `System.exit`, which would stop Maven itself, so the pom sets `blockSystemExit`. exec-maven-plugin then fails the build with "System::exit was called with return code 1" (not formatted) or "2" (refused), followed by a stack trace you can ignore. bpmnfmt's own messages are just above it.
- **Every `mvn verify` checks every file.** There's no memory of files that passed, but it's fast enough not to matter.

## Gradle

Copy the parts of `build.gradle.kts` marked `bpmnfmt` into your build and add a `.bpmnfmt.yaml`:

```kotlin
buildscript {
    dependencies { classpath("io.github.saltanovas.bpmnfmt:bpmn-spotless:<version>") }
}

spotless {
    format("bpmn") {
        target("src/**/*.bpmn")
        lineEndings = LineEnding.PRESERVE
        addStep(BpmnfmtStep.create(file(".bpmnfmt.yaml")))
    }
}
```

`BpmnfmtStep` runs bpmnfmt inside Spotless, in the build's own Java process, so `spotlessApply` formats BPMN together with everything else. Spotless treats the configuration file as part of the step, so changing it makes Spotless check every file again. A refused file is reported like `broken.bpmn:L2 bpmnfmt(bpmnfmt) The document is not well-formed XML: ...`. Tested with Gradle 9.9 and the Spotless plugin 8.12, on Java 17 and newer.

Things to know:

- **One configuration file applies to the whole build**, the one named in the build file.
- **Line endings and the byte order mark are kept.** `lineEndings = PRESERVE` stops Spotless from converting them.
- **bpmnfmt's warnings, such as a scope it left unsorted, aren't shown.** Spotless has no place for them. `bpmnfmt check` shows them.

## Choosing and upgrading the version

The version in the build file (`bpmnfmt.version` in the pom, the `classpath(...)` line in Gradle) is the only place that decides which bpmnfmt formats the project. Everyone who builds the project, and CI, gets exactly that version. Formatting can change between versions, so upgrade on purpose:

1. Change the version.
2. Format: `mvn exec:java@bpmnfmt-format` or `gradle spotlessApply`.
3. Commit the build file and the reformatted files together.

## Not published yet

bpmnfmt isn't in Maven Central yet. Until it is, install it into your local Maven repository first: run `./mvnw install` in the bpmnfmt repository. Both builds use the version that builds, `0.1.0-SNAPSHOT`.
