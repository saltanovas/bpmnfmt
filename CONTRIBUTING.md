# Contributing

## Local setup

- **JDK 17.** The build refuses other JDKs, because the pinned static-analysis and formatting tools support only a narrow JDK range, and formatting must be the same for everyone. CI builds with Temurin 17 on Linux, macOS and Windows. The libraries produced run on Java 17 and newer.
- **Maven** comes from the wrapper (`./mvnw`, or `mvnw.cmd` on Windows). The version is pinned in `.mvn/wrapper/maven-wrapper.properties`.

## Commands

| Task | Command |
|---|---|
| Full build: compile, static analysis, tests, formatting check | `./mvnw verify` |
| Tests of one module | `./mvnw -pl fixtures verify` |
| Format all Java code | `./mvnw spotless:apply` |
| Check formatting only | `./mvnw spotless:check` |

## Conventions

- **Code style:** the project's Eclipse formatter profile, [`config/eclipse-formatter.xml`](config/eclipse-formatter.xml), applied by Spotless. `verify` fails on unformatted code; run `./mvnw spotless:apply` to fix it. The layout is close to Kotlin's:
  - four-space indentation and a single four-space continuation indent, 100-column lines;
  - when arguments, parameters or record components do not fit on one line, each goes on its own line, and the closing parenthesis gets a line of its own;
  - wrapped call chains put each call on its own line.

  In Eclipse or IntelliJ (with the Eclipse Code Formatter plugin), import the profile to format the same way while editing. `.editorconfig` sets the basics for other editors.
- **Checkstyle** ([`config/checkstyle.xml`](config/checkstyle.xml)) checks only what a formatter cannot fix: naming, star imports, braces, empty catch blocks and similar. Every violation fails the build.
- **Static analysis:**
  - Error Prone and NullAway run during compilation. Compiler warnings fail the build.
  - NullAway checks packages annotated with JSpecify's `@NullMarked`. Mark each new package `@NullMarked` in its `package-info.java`.
- **Pinned tooling:** Error Prone 2.42.0 and Checkstyle 12.3.1 are the newest versions that run on Java 17. The Eclipse formatter version (4.41) is pinned so formatting cannot change under you. Do not upgrade them while Java 17 is the build JDK.
- **Tests:** JUnit 5 and AssertJ.
  - Add fixtures under [`fixtures/`](fixtures/README.md), following its rules.
  - Fixtures must be synthetic.
- **Cross-platform:**
  - Use `Path` and `Files`.
  - Never build shell command strings.
  - Keep `.bpmn` files byte-exact (they are excluded from Git line-ending conversion).
- **Architecture:**
  - Work one iteration at a time, as described in [ARCHITECTURE.md](ARCHITECTURE.md) §8–§9.
  - Do not add modules, packages or abstractions before the iteration that needs them.
  - Record newly found constraints in [docs/known-limitations.md](docs/known-limitations.md).

## Contribution workflow

1. Branch from `main`.
2. Keep each change to one feature or iteration, including its tests, documentation and cleanup of anything it supersedes.
3. Write commit messages as [Conventional Commits](https://www.conventionalcommits.org/): `type(scope): summary`. Use the iteration as the scope, for example `feat(iteration-2): parse BPMN documents with Operaton` or `fix(iteration-4): keep comments with moved nodes`.
4. Make sure `./mvnw verify` passes locally.
5. Open a pull request.

## Pull request expectations

- CI passes on Linux, macOS and Windows.
- The description says what changed, why, and how it was verified.
- Behaviour changes come with tests, and with fixtures where a whole document is involved.
- User-facing behaviour, limitations and decisions are documented: README, `docs/`, or an ADR in `docs/decisions/` for significant choices.
