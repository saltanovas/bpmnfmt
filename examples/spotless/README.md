# Using bpmnfmt from Spotless

This folder is a small project that formats its BPMN files with bpmnfmt through [Spotless](https://github.com/diffplug/spotless), once with Maven (`pom.xml`) and once with Gradle (`build.gradle.kts`). Both builds share the same BPMN files and the same `.bpmnfmt.yaml`, and produce the same result.

| | Maven | Gradle |
|---|---|---|
| Check | `mvn verify` (runs `spotless:check`) | `gradle spotlessCheck` |
| Format | `mvn initialize spotless:apply` | `gradle spotlessApply` |
| How bpmnfmt runs | the command-line tool, once per file (`nativeCmd`) | inside the build (`BpmnfmtStep`) |
| 31 files, first run | about 30 s | under 2 s |
| Notices a changed `.bpmnfmt.yaml` | no: run `mvn clean` once | yes |
| When bpmnfmt refuses a file | names the file only | shows bpmnfmt's reason and line |

Gradle can load a Spotless step from outside Spotless, so it runs bpmnfmt inside the build. Maven can't, so it runs the command-line tool through Spotless's `nativeCmd`, which explains the differences. [ADR 0002](../../docs/decisions/0002-spotless-step.md) has the background.

This example sets 4-space indentation, so you can see the setting arrive.

## Maven

Copy the parts of `pom.xml` marked `bpmnfmt` into your project and add a `.bpmnfmt.yaml`.

1. **The dependency plugin unpacks bpmnfmt** into `target/bpmnfmt/bpmnfmt-<version>/`. bpmnfmt's zip is an ordinary Maven artifact: `io.github.saltanovas.bpmnfmt:bpmn-cli:<version>:zip`.
2. **Spotless runs `bin/bpmnfmt format --stdin --config .bpmnfmt.yaml`** for every `src/**/*.bpmn` file. On Windows, a profile switches to `bin\bpmnfmt.cmd`.
3. bpmnfmt prints the formatted file. Spotless compares it with the file (`check`) or writes it (`apply`).

Spotless gives the program a file's content, not its name, so bpmnfmt can't look for the nearest `.bpmnfmt.yaml` itself: the pom names it with `--config`. Without a configuration file, remove those two arguments and bpmnfmt uses its defaults.

Things to know:

- **Run `initialize` before `spotless:apply` after a `mvn clean`.** Spotless needs bpmnfmt unpacked in `target/`, and calling a plugin goal on its own doesn't run the lifecycle. `mvn verify` always works. Without it, Spotless says "File signature can only be created for existing regular files" and names the missing `bin/bpmnfmt`.
- **After you change `.bpmnfmt.yaml`, run `mvn clean` once.** Spotless remembers which files already passed and only checks changed files again. It doesn't know that `.bpmnfmt.yaml` matters, so without `clean` it would keep accepting files formatted the old way. CI builds from scratch, so it isn't affected.
- **Spotless shows only the first line of an error**, which is the command, not bpmnfmt's reason. Run `bpmnfmt check <file>` (from `target/bpmnfmt/bpmnfmt-<version>/bin/`) to see it.
- **Each file starts its own Java process**, about half a second each, twice for a changed file because Spotless checks that formatting again changes nothing. Later runs only check changed files, so they're fast.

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

`BpmnfmtStep` runs bpmnfmt in the build's own Java process. Spotless treats the configuration file as part of the step, so changing it makes Spotless check every file again. A refused file is reported like `broken.bpmn:L2 bpmnfmt(bpmnfmt) The document is not well-formed XML: ...`. Tested with Gradle 9.9 and the Spotless plugin 8.12, on Java 17 and newer.

## In both

- **The configuration file applies to the whole build.** The command line finds the nearest `.bpmnfmt.yaml` for each file; through Spotless, you name one.
- **Line endings and the byte order mark are kept.** Both builds set `lineEndings` to `PRESERVE` so that Spotless doesn't convert them either.
- **bpmnfmt's warnings, such as a scope it left unsorted, aren't shown.** Spotless has no place for them. `bpmnfmt check` shows them.

## Choosing and upgrading the version

The version in the build file (`bpmnfmt.version` in the pom, the `classpath(...)` line in Gradle) is the only place that decides which bpmnfmt formats the project. Everyone who builds the project, and CI, gets exactly that version. Formatting can change between versions, so upgrade on purpose:

1. Change the version.
2. Run `spotless:apply` (Maven, with `initialize`) or `spotlessApply` (Gradle).
3. Commit the build file and the reformatted files together.

Spotless notices the new version and checks every file again.

## Not published yet

bpmnfmt isn't in Maven Central yet. Until it is, install it into your local Maven repository first: run `./mvnw install` in the bpmnfmt repository. Both builds use the version that builds, `0.1.0-SNAPSHOT`.
