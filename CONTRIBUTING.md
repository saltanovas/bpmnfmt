# Contributing

## Setup

- **JDK 17 exactly.** The build refuses other JDKs, because the pinned analysis and formatting tools must behave the same for everyone. The libraries run on Java 17 and newer.
- **Maven** comes from the wrapper: `./mvnw`, or `mvnw.cmd` on Windows.

## Commands

| Task | Command |
|---|---|
| Full build: compile, analysis, tests, format check | `./mvnw verify` |
| One module | `./mvnw -pl fixtures verify` |
| Format Java code | `./mvnw spotless:apply` |

## Code style

- **Formatting** follows the Eclipse profile [`config/eclipse-formatter.xml`](config/eclipse-formatter.xml), applied by Spotless. The layout is close to Kotlin's: four-space indentation and continuation, 100 columns, and once a list of arguments, parameters or record components wraps, one item per line with the closing parenthesis on its own line. No blank line follows an opening brace or precedes a closing one, so a class body starts directly with its first member, annotation or comment. Import the profile into Eclipse, or IntelliJ with the Eclipse Code Formatter plugin, to format while editing.
- **Checkstyle** ([`config/checkstyle.xml`](config/checkstyle.xml)) checks only what a formatter cannot fix, such as naming and star imports.
- **Error Prone and NullAway** run during compilation. Mark every package `@NullMarked` in its `package-info.java`.
- Every warning or violation fails the build. Tool versions are pinned to the last ones that run on Java 17; do not upgrade them.

## Rules

- Work one iteration at a time ([ARCHITECTURE.md](ARCHITECTURE.md) §8–§9). Add no modules, packages or abstractions before the iteration that needs them.
- Back behaviour with tests (JUnit 5, AssertJ). Whole documents go in [`fixtures/`](fixtures/README.md) and must be synthetic.
- Keep code cross-platform: use `Path` and `Files`, start processes with argument arrays, and keep `.bpmn` files byte-exact.
- Record new constraints in [docs/known-limitations.md](docs/known-limitations.md), and significant decisions as an ADR in `docs/decisions/`.

## Workflow

1. Branch from `main`, one iteration or feature per branch, including its tests, docs and cleanup.
2. Write [Conventional Commits](https://www.conventionalcommits.org/) with the iteration as scope, for example `feat(iteration-4): keep comments with moved nodes`.
3. Make sure `./mvnw verify` passes locally and in CI (Linux).
4. Describe what changed, why, and how it was verified.
5. Once it is on `main`, delete the branch locally and on GitHub.
