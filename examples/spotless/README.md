# Using bpmnfmt from Spotless

This folder is a small Maven project that formats its BPMN files with bpmnfmt through [Spotless](https://github.com/diffplug/spotless). It uses only what Spotless already offers: its `nativeCmd` step, which pipes each file through a program and takes what the program prints. There is no bpmnfmt plugin for Spotless, and none is needed.

```bash
mvn verify                     # fails if a BPMN file isn't formatted (spotless:check)
mvn initialize spotless:apply  # formats them
```

## How it works

1. **The dependency plugin unpacks bpmnfmt** into `target/bpmnfmt/bpmnfmt-<version>/`. bpmnfmt's zip is an ordinary Maven artifact: `io.github.saltanovas.bpmnfmt:bpmn-cli:<version>:zip`.
2. **Spotless runs `bin/bpmnfmt format --stdin --config .bpmnfmt.yaml`** for every `src/**/*.bpmn` file. On Windows, a profile switches to `bin\bpmnfmt.cmd`.
3. bpmnfmt prints the formatted file. Spotless compares it with the file (`check`) or writes it (`apply`).

To use it in your project, copy the parts of `pom.xml` marked `bpmnfmt` and add a `.bpmnfmt.yaml`.

## The configuration file is passed explicitly

Spotless gives bpmnfmt the content of a file, not its name, so bpmnfmt can't look for the nearest `.bpmnfmt.yaml` the way the command line does. The pom therefore names it with `--config ${project.basedir}/.bpmnfmt.yaml`. If you don't want a configuration file, remove those two arguments: bpmnfmt then uses its defaults.

This example sets 4-space indentation, so you can see the setting arrive.

## Choosing and upgrading the version

`bpmnfmt.version` in the pom is the only place that decides which bpmnfmt formats the project. Everyone who builds the project, and CI, gets exactly that version from the Maven repository. Formatting results can change between versions, so upgrade on purpose:

1. Change `bpmnfmt.version`.
2. Run `mvn initialize spotless:apply`.
3. Commit the pom and the reformatted files together.

The version is part of the path Spotless runs, so Spotless notices the change and checks every file again.

## Things to know

- **Run `initialize` before `spotless:apply` after a `mvn clean`.** Spotless needs bpmnfmt unpacked in `target/`, and calling a plugin goal on its own doesn't run the lifecycle. `mvn verify` always works. Without it, Spotless says "File signature can only be created for existing regular files" and names the missing `bin/bpmnfmt`.
- **After you change `.bpmnfmt.yaml`, run `mvn clean` once.** Spotless remembers which files already passed and only checks changed files again. It doesn't know that `.bpmnfmt.yaml` affects the result, so without `clean` it would keep accepting files formatted with the old settings. CI builds from scratch, so it isn't affected.
- **Spotless shows only the first line of an error.** If bpmnfmt refuses a file, for example because it isn't valid BPMN, Spotless names the file but cuts off the reason. Run `bpmnfmt check <file>` (from `target/bpmnfmt/bpmnfmt-<version>/bin/`) to see it.
- **Each file starts its own Java process**, about half a second per file, twice when the file changes, because Spotless checks that formatting again changes nothing. Spotless's memory of passed files keeps later runs fast: 31 files took 30 seconds the first time and under a second after that.
- **Line endings and the byte order mark are kept.** The pom sets `<lineEndings>PRESERVE</lineEndings>` so Spotless doesn't convert them either.

## Not published yet

bpmnfmt isn't in Maven Central yet. Until it is, install it into your local Maven repository first: run `./mvnw install` in the bpmnfmt repository. The example uses the version that builds, `0.1.0-SNAPSHOT`.
