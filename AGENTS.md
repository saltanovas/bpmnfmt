# Instructions for AI coding agents

These rules apply to every automated change. [ARCHITECTURE.md](ARCHITECTURE.md) is the source of truth; read the sections relevant to your task first. [CONTRIBUTING.md](CONTRIBUTING.md) covers commands and code style.

## Scope

- Work on the current iteration only (ARCHITECTURE.md §8 and the status in README.md).
- Reuse what exists. Implement the smallest complete solution.
- Do not create empty modules or packages, placeholder classes, speculative interfaces or options, or infrastructure for later iterations.
- Do not implement deferred functionality (ARCHITECTURE.md §11), including embedded Groovy formatting.
- If the architecture cannot support a requirement, say so and propose a revision. Do not work around it silently.

## Boundaries

- **Java 17 is fixed.** No APIs or dependencies that need a newer runtime.
- **Operaton is read-only.** Parse with the Operaton BPMN Model API and keep its types inside the model and graph modules. Never write documents with its serializer: change documents by moving or replacing ranges of the original text, and validate every result (ADR 0001).
- **Refuse unsafe input** (schema-invalid, DOCTYPE, unsupported encodings) with a clear error, and leave the file untouched.
- **Keep sequence-flow order.** Never change the relative order of sequence flows within a scope: the engine evaluates exclusive gateway conditions in that order.
- **Minimal dependencies**, established libraries, no application frameworks such as Spring.
- **Untrusted input.** Never execute embedded scripts or send BPMN content to external services.
- **Cross-platform.** Use `Path` and `Files`, start processes with argument arrays, and handle CRLF, BOM and non-ASCII text.

## Finishing

- Back every behaviour with tests; whole documents go in `fixtures/`. Never remove valid regression coverage.
- Run `./mvnw spotless:apply`, then `./mvnw verify`. It must pass. Never suppress warnings to make it pass.
- Remove superseded code, unused dependencies, debugging output and abandoned experiments.
- Keep documentation true to what is implemented, and add new constraints to `docs/known-limitations.md`.
- Commit with Conventional Commits, scoped by iteration: `feat(iteration-N): summary`.
- Report unresolved issues and partial support explicitly. Never call a partly implemented feature supported.
