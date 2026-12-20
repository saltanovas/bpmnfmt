# Contributing

## What you need

- **JDK 25, exactly.** The build stops with an error on any other version, so everyone's checks behave the same. The code is still compiled for Java 17, and users only need Java 17. The build also fails if a dependency needs a newer Java than 17.
- **To run the tests on Java 17 as well** (CI always does), point Maven at a Java 17 installation: `./mvnw verify -Djvm=/path/to/jdk-17/bin/java`.
- **Maven** is downloaded automatically by the wrapper. Use `./mvnw`, or `mvnw.cmd` on Windows.

## Where things are

- `src/core/`: building blocks the features share (`bpmn-model`, `bpmn-graph`).
- `src/features/`: what users run or depend on (`bpmn-format`, `bpmn-layout`, `bpmn-config`, `bpmn-cli`, later lint).
- `src/integrations/`: editor and build-tool integrations (`bpmn-spotless`, later VS Code and Camunda Modeler).
- `src/build/`: checks for our own code that run while it compiles (`error-prone-checks`). Users never get them.
- `examples/`: standalone projects that use bpmnfmt the way users would (`examples/build-tools`, for Maven and Gradle). They are not part of the main build; CI runs them.
- At the root: the build (`pom.xml`, `mvnw`), docs, shared tool configuration in `config/`, and example BPMN files for tests in `fixtures/`.

## Everyday commands

| To do this | Run |
|---|---|
| Build, run all checks and tests | `./mvnw verify` |
| Build and test one module only | `./mvnw -pl src/build/error-prone-checks,fixtures verify` (the first one is needed to compile any other) |
| Fix code formatting | `./mvnw spotless:apply` |

## Code style

**Formatting is automatic.** Run `./mvnw spotless:apply` and your code is formatted. The build fails if you forget. The rules live in [`config/eclipse-formatter.xml`](config/eclipse-formatter.xml) and look a lot like Kotlin's style:

```java
public record ControlFlowEdge(
    String id,
    String source,
    String target,
    Kind kind,
    int declarationIndex
) {
    public boolean isSelfLoop() {
        return source.equals(target);
    }
}
```

- Indent with four spaces, and lines are at most 120 characters.
- If a list of arguments or parameters doesn't fit on one line, put each one on its own line, with the closing `)` on a line of its own.
- The same goes for conditions: if there are three or more, or they don't fit, each condition goes on its own line, starting with `&&` or `||`. In an `if` or `while`, the conditions then start on the line after `if (`, and `) {` gets a line of its own. A `for` header that doesn't fit is laid out the same way, with each of its three parts on its own line.
- The formatter never joins lines that you split. If a call is wrapped in an odd place, put it on one line and run `spotless:apply` again.
- A Javadoc `@param` description starts on the same line as the name.
- Imports come in three groups with a blank line between them: static imports, `java` and `javax`, and everything else.
- No blank line right after `{` or right before `}`.

After changing that file, run `./mvnw clean spotless:apply`. Without `clean`, Spotless skips files it has already checked with the old settings.

To get the same formatting while you type, import that file into Eclipse, or into IntelliJ with the "Eclipse Code Formatter" plugin.

**Other checks** run during the build, and any problem fails it:

- **Checkstyle** ([`config/checkstyle.xml`](config/checkstyle.xml)) checks things a formatter can't fix:
  - **Names.** Boolean variables, parameters, fields and record components, and methods that return a boolean, must start with `is`, `has`, `can`, `should` or `must`, as in `isChanged` or `hasByteOrderMark`. Constants and overriding methods are exempt. Packages are named after what they do, not `utils` or `helpers`. Exceptions end in `Exception`, and variables have no prefix, as in `mName` or `_name`. Numbers of six digits or more are written as `1_000_000`.
  - **Parts of the JDK main code may not use** ([`config/import-control.xml`](config/import-control.xml)): the network, scripts and `java.io.File`.
  - **Safety.** Operaton never writes a file, and every XML reader is a `WstxInputFactory` created with DTDs and external entities turned off. No running programs or loading classes by name.
  - **Failing loudly.** No catching `Exception` or `RuntimeException`, no `throws RuntimeException`, `Error` or `Throwable`, no `printStackTrace()` and no silently ignored exceptions. An exception thrown from a `catch` block gets the caught one as its cause.
  - **Clear conditions.** No `if (isDone == true)`, and no `if (isDone) return true; else return false;`. A pattern variable, such as `s` in `instanceof String s`, can't be assigned a new value. Write `a != b` instead of `!(a == b)`, `isEmpty()` instead of `size() == 0` or `!isPresent()`, and one `if` with `&&` instead of an `if` that holds only another `if`. No labels on loops: move nested loops to a method of their own and return from it.
  - **Nothing git already knows.** No commented-out code, and no `@author`, `@version` or `@since`.
  - **Tests.** Only AssertJ's assertions. `assertThatThrownBy` instead of `fail()` in a `try` block, and no `Thread.sleep`.
  - **No silencing.** `@SuppressWarnings`, `@NullUnmarked`, `@Disabled` and `TODO` comments are refused. Fix the cause. If a rule itself is wrong, change the rule.
- **Error Prone** catches common Java bugs. Its warnings fail the build too. We also turn on some checks it leaves off by default; they're listed, with reasons, as `errorprone.*` in the root `pom.xml`. Two checks are our own (`src/build/error-prone-checks`), and their limits are set in `errorprone.own`. Three or more conditions joined by `&&` or `||` go on a line each. And a `switch` over an enum with 10 constants or fewer must list them all and can't have a `default`, so a new constant doesn't compile until it's handled. Over a bigger enum, a `default` is fine.
- **NullAway** catches possible null pointer errors. Every package needs `@NullMarked` in its `package-info.java`, and the build fails without it.
  - **In VS Code**, the Java extension shows null warnings while you type. They come from Eclipse's own checker, because the extension can't run NullAway. It's only a helper: it misses some problems and flags some correct code, and NullAway decides. What the JDK can return as null comes from [no-npe](https://github.com/vegardit/no-npe), and the settings are in `config/eclipse-null-warnings.prefs`. `config/record-null-annotations.jar` holds one text file, `java/lang/Record.eea`, that replaces no-npe's.

**What a module may use** is decided by its own `pom.xml`. What isn't listed there doesn't compile in main code, even if another module brings it along. To use another module or library, add it with `<scope>compile</scope>`. For a new library, also add it to `<dependencyManagement>` in the root `pom.xml` with `<scope>runtime</scope>`. Tests may use everything that's on the classpath.

These checks apply to main and test code in every module, except `import-control.xml`, which covers main code only. Modules get them from the root `pom.xml`, so a new module needs no setup.

## Rules

- Work on one iteration at a time (see [ARCHITECTURE.md](ARCHITECTURE.md) §8). Don't add code "for later".
- Every change needs tests. Whole example BPMN files go in [`fixtures/`](fixtures/README.md), and must be made up, never real company files.
- **Fail fast and loudly.** If something can't happen, is very rare, or isn't worth handling, don't add a default value, a fallback or a silent skip. Throw an exception that says what's wrong. Simple code matters more than graceful handling of cases that shouldn't occur. A user's BPMN file is different: problems in it are expected, so refuse the file or warn with a clear message.
- Code must work on Linux, macOS and Windows: use `Path` and `Files` for file paths, and pass program arguments as a list, never as one shell string.
- If you find something bpmnfmt can't do, or a choice that should be looked at again later, add it to [open questions and limitations](docs/open-questions-and-limitations.md). Write settled decisions down in `docs/decisions/`.

## Workflow

1. Create a branch from `main` for one iteration or feature. Include its tests, docs, and removal of any code it replaces.
2. Write commit messages like `feat(iteration-4): keep comments with moved tasks` ([Conventional Commits](https://www.conventionalcommits.org/), with the iteration as the scope).
3. Make sure `./mvnw verify` passes on your machine and in CI.
4. Explain what changed, why, and how you checked it.
5. Once it's on `main`, delete the branch, both locally and on GitHub.
