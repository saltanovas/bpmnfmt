# Instructions for AI coding agents

These rules apply to every change made by an AI agent. [ARCHITECTURE.md](ARCHITECTURE.md) is the main spec: read the parts that matter for your task first. [CONTRIBUTING.md](CONTRIBUTING.md) explains the commands and code style.

## What to work on

- Work only on the current iteration. You'll find it in ARCHITECTURE.md §8 and the status table in README.md.
- Look at what exists and reuse it. Build the smallest thing that fully does the job.
- Don't add anything "for later": no empty modules or packages, placeholder classes, unused interfaces or options.
- Don't build postponed features (ARCHITECTURE.md §11), such as formatting Groovy scripts.
- If the architecture can't support what's asked, say so and suggest a change. Don't quietly work around it.

## Hard rules

- **Java 17 for users.** The build runs on JDK 25, but the code is compiled for Java 17. Don't use anything that needs a newer Java version, in our code or in a dependency.
- **Operaton only reads.** Use Operaton to read and understand BPMN files, and keep its classes inside the model and graph modules. Never let it write a file. To change a file, cut and paste pieces of the original text, then check the result ([ADR 0001](docs/decisions/0001-source-preserving-xml-rewriting.md) explains why).
- **Refuse unsafe files** (files that break BPMN rules, contain a `DOCTYPE`, or aren't UTF-8) with a clear error, and leave them unchanged.
- **Never change the order of sequence flows** within a process or subprocess. The engine checks gateway conditions in that order, so changing it changes what the process does.
- **Fail fast and loudly.** If something can't happen, is very rare, or isn't worth handling, don't add a default value, a fallback or a silent skip. Throw an exception that says what's wrong. Simple code matters more than graceful handling of cases that shouldn't occur. A user's BPMN file is different: problems in it are expected, so refuse the file or warn with a clear message.
- **Few dependencies.** Prefer well-known libraries. No frameworks such as Spring.
- **BPMN files are untrusted.** Never run scripts from them, and never send their content to outside services.
- **Name booleans as questions.** Every boolean variable, parameter, field and record component, and every method that returns a boolean, starts with `is`, `has`, `can`, `should` or `must`. Checkstyle enforces it.
- **Cross-platform.** Use `Path` and `Files`, pass program arguments as a list, and handle Windows line endings, byte order marks and non-English text.

## Before you finish

- Add tests for every behaviour. Whole example files go in `fixtures/`. Never delete working tests to make code simpler.
- Run `./mvnw spotless:apply`, then `./mvnw verify`. It must pass. Don't silence warnings to make it pass: the build refuses `@SuppressWarnings` and `@Disabled`. If your change needs a new dependency between packages, add it to `config/import-control.xml` and say why.
- Remove code you replaced, unused dependencies, debug output and failed experiments.
- Make sure the docs describe what the code really does. Add anything bpmnfmt can't do, and any choice to revisit later, to `docs/open-questions-and-limitations.md`.
- Commit as `feat(iteration-N): summary`.
- Say clearly what isn't finished or only partly works. Never call a half-done feature supported.
