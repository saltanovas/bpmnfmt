# Instructions for AI coding agents

These rules apply to every automated change in this repository. [ARCHITECTURE.md](ARCHITECTURE.md) is the source of truth. Read the sections relevant to your task before you change anything.

## Iterative development

- Identify the current iteration (ARCHITECTURE.md §8, and the status in README.md). Work on that iteration only.
- Before adding code, inspect what exists and reuse it.
- Implement the smallest complete solution.
- Do not create:
  - empty modules or packages,
  - placeholder classes,
  - speculative interfaces or options,
  - infrastructure for later iterations.
- Do not implement deferred functionality (ARCHITECTURE.md §11), including embedded Groovy formatting.
- If the architecture cannot support a requirement, say so and propose a deliberate revision. Do not work around it silently.

## Architectural boundaries

- **Java 17 is fixed.** Do not use APIs or dependencies that need a newer runtime.
- **BPMN model:**
  - Parse BPMN with the Operaton BPMN Model API (`org.operaton.bpm.model`), read-only.
  - **Never write documents with the model API's serializer.** Change documents by moving or replacing ranges of the original source text, and validate every result (ADR 0001).
  - Keep Operaton types inside the model and graph modules.
- **Formatting safety:** refuse schema-invalid or unsafe input (DOCTYPE, unsupported encodings) with a clear error, and leave the file untouched.
- **Engine semantics:** never change the relative order of sequence-flow declarations within a scope. The engine evaluates exclusive gateway conditions in that order.
- **Dependencies:** keep them minimal and prefer established libraries.
- **No frameworks:** do not use Spring or any other application framework.

## Testing and cleanup

- Back every behaviour with tests. Use fixtures in `fixtures/` for whole documents. Never remove valid regression coverage to simplify code.
- Run `./mvnw verify` before you finish. It must pass, and that includes the Spotless formatting check, Checkstyle and Error Prone. Run `./mvnw spotless:apply` after editing Java code. Never claim completion while it fails.
- Do not suppress warnings to make the build pass.
- **Clean up as you go:**
  - Remove superseded code, unused dependencies, debugging output and abandoned experiments.
  - Update documentation to describe what is actually implemented.
  - Add newly found constraints to `docs/known-limitations.md`.
- Treat BPMN input as untrusted. Never execute embedded scripts. Never send BPMN content to external services.
- Keep everything working on Linux, macOS and Windows:
  - Use `Path`/`Files`, never Unix-only paths.
  - Launch processes with argument arrays, not shell strings.
  - Handle CRLF, BOM and non-ASCII text.

## Commits

- Use Conventional Commits with the iteration as the scope: `feat(iteration-N): summary` (see CONTRIBUTING.md).

## Reporting

- Report unresolved issues and partial support explicitly.
- Never describe a partly implemented feature as supported.
