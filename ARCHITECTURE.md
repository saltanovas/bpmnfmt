# bpmnfmt — Project Specification and Implementation Roadmap

## 1. Project overview

### 1.1 Vision

Build an open-source BPMN developer toolkit that treats BPMN as a first-class development format, providing the same quality of formatting, linting, syntax highlighting, visualisation and development tooling expected from modern programming languages.

The toolkit should improve both the underlying BPMN XML and the visual diagram representation while integrating naturally into existing development workflows.

The project must be independently usable without an IDE, build system or running BPMN execution engine.

### 1.2 Objectives

- Make BPMN XML human-readable.
- Reduce unnecessary Git diffs.
- Standardise visual BPMN diagrams.
- Improve BPMN code reviews.
- Detect potential workflow problems.
- Provide embedded Groovy formatting and syntax highlighting.
- Enforce shared conventions across repositories.
- Integrate with VS Code, Camunda Desktop Modeler, Maven and Spotless.
- Establish a maintainable foundation for future open-source development.

### 1.3 Confirmed architectural decisions

- Java 17 for the core implementation.
- Maven for Java dependency and build management.
- TypeScript for editor integrations.
- Operaton BPMN Model API (`org.operaton.bpm.model`) for BPMN parsing, typed model access and validation. It replaces the Camunda 7 BPMN Model API, whose Community Edition reached end of life with 7.24.0.
- Source-preserving XML rewriting: documents are changed by moving or replacing ranges of their original text, never by re-serialising a model (see `docs/decisions/0001-source-preserving-xml-rewriting.md`).
- JGraphT for graph representation and analysis.
- Eclipse Layout Kernel (ELK) for visual graph layout.
- A modular monorepo.
- Independently consumable feature modules.
- Centralised, repository-level configuration.
- Existing Spotless integration mechanisms.
- Native Camunda Modeler plugin mechanisms.
- Groovy as the only supported embedded scripting language in the initial release.
- Iterative, feature-by-feature development.

Initial compatibility should target BPMN 2.0 and Camunda 7 extensions.

Avoid unnecessarily coupling general graph analysis, formatting and layout algorithms to a particular Camunda engine version.

### 1.4 Development approach

Development must proceed incrementally.

Each iteration should introduce a working, tested feature that subsequent iterations can build upon.

Do not attempt to implement the entire toolkit simultaneously.

There is no standalone preliminary research phase. Technical questions should be resolved during implementation of the corresponding feature.

Use established dependencies rather than implementing existing functionality ourselves.

---

# 2. Functional scope

## 2.1 BPMN XML formatting

Reorganise the underlying BPMN XML according to the logical control flow of the process.

This is not conventional XML pretty-printing alone. The formatter must understand BPMN relationships and graph structure.

### Supported functionality

- Place start events before other flow-node declarations.
- Place end events after other flow-node declarations.
- Place event subprocesses after the end events of their scope. They are handlers that can start at any time, not steps of the flow; each is a scope of its own, ordered by the same rules.
- Order activities according to logical control flow.
- Process branches from top to bottom by default.
- Keep related branch activities together.
- Place shared continuation activities after their preceding branches.
- Handle nested gateways.
- Handle loops and backward connections.
- Handle multiple start and end events.
- Keep boundary events associated with their attached activities.
- Recursively format subprocesses.
- Support multiple processes within a document.
- Sort the shapes and edges of every diagram plane in the order their elements are declared, so the diagram section reads in the same order as the process (decided 13 December 2026). Only their order changes, never their coordinates.
- Apply consistent XML indentation and whitespace conventions.

### Ordering priorities

1. Logical control-flow relationships.
2. Branch convergence and graph structure.
3. Visual coordinates.
4. Deterministic fallback ordering.

Graph relationships take precedence over visual positioning.

For example, if Task B visually appears to the left of Task A but executes after Task A, its XML declaration must still appear after Task A.

Visual coordinates are read-only input when performing XML-only formatting.

### Branch-aware ordering

Given:

```text
                  Task A → Task B
                /                 \
Start → Gateway                    Task D → End
                \                 /
                  Task C ─────────
```

Expected XML declaration order:

```text
Start
Gateway
Task A
Task B
Task C
Task D
End
```

A convergence point does not necessarily have to be a gateway.

Use graph analysis to identify shared continuation points and avoid emitting them before their preceding branches.

### Graph analysis

Use JGraphT for established graph algorithms, including:

- Reachability.
- Cycle detection.
- Strongly connected components.
- Graph traversal.
- Condensation graphs.
- Topological ordering of acyclic regions.

Implement BPMN-specific ordering on top of these algorithms.

Identify convergence with a deferred-join depth-first walk: a node is emitted only after all of its forward predecessors (sequence flows that are not loop back edges) have been emitted. Iteration 0 and the earlier Python prototype showed that this handles partial merges and multiple start events, where post-dominator regions fail, so post-dominator analysis is not required.

Handle graphs without a common convergence point, graphs with cycles, independent terminal branches and partially merging branches.

Every eligible flow node must appear exactly once.

### Safety requirements

XML formatting must not modify:

- Execution semantics.
- Sequence flow declaration priority.
- Incoming and outgoing reference ordering.
- Gateway conditions.
- Element IDs.
- Embedded script contents.
- Extension element contents.
- Listener ordering.
- Input/output parameter ordering.
- Visual coordinates.
- Diagram geometry.
- Runtime configuration.

The formatter must be deterministic and idempotent.

Only explicitly permitted XML elements may be reordered.

## 2.2 Visual BPMN formatting

Automatically organise the graphical representation of a BPMN process.

Unlike XML formatting, this operation intentionally modifies BPMN Diagram Interchange information.

### Supported functionality

- Left-to-right process layout.
- Consistent horizontal spacing.
- Consistent vertical spacing.
- Standard activity dimensions.
- Standard gateway dimensions.
- Standard event dimensions.
- Horizontal and vertical alignment.
- Consistent branch positioning.
- Orthogonal connection routing.
- Minimisation of unnecessary arrow bends.
- Minimisation of connection crossings.
- Prevention of unintended overlapping activities.
- Grid alignment.
- Correct boundary event positioning.
- Label positioning.
- Subprocess and swimlane resizing.
- Appropriate handling of loops and backward connections.
- Connections attach where Camunda Modeler would draw them (decided 13 December 2026):
  - a gateway's branches to targets above or below it leave from the gateway's top or bottom corner, then turn towards the target;
  - a connection from a source below (or above) its target enters the target from the bottom (or top), not from the left.

  ELK places the shapes; these attachment rules are applied on top of its routing.

### Configuration

Users should be able to configure:

- Layout direction.
- Horizontal spacing.
- Vertical spacing.
- Preferred connection length.
- Activity dimensions by element type.
- Gateway dimensions.
- Event dimensions.
- Subprocess padding.
- Grid size.
- Routing preferences.
- Branch placement preferences.
- Preservation of existing dimensions.

Straight connections between adjacent, consistently sized activities should have consistent lengths where practical.

Exact connection lengths cannot always be enforced for loops, complex branches, container boundaries and collision avoidance.

### Implementation direction

Use Eclipse Layout Kernel as the general-purpose graph layout engine.

Implement BPMN-specific layout policies on top of ELK.

Do not fork or modify ELK.

The layout implementation should:

1. Read the BPMN model and graph.
2. Convert relevant elements into an ELK graph.
3. Apply configurable dimensions, spacing and layout constraints.
4. Execute ELK.
5. Apply BPMN-specific positioning adjustments where necessary.
6. Write calculated coordinates and connection waypoints into BPMN DI.
7. Validate that execution-related content remains unchanged.

ELK should handle fundamental graph layout calculations.

Our implementation should handle BPMN-specific requirements, including boundary events, subprocesses, gateways, pools, lanes and diagram references.

Introduce support for complex BPMN structures incrementally.

## 2.3 Embedded Groovy formatting

> **Deferred (decision of 10 December 2026).** Iteration 0 found that the only established candidate, Groovy-Eclipse, re-indents but does not normalise spacing, so the behaviour described below cannot currently be delivered. Groovy formatting is not implemented in any iteration for now. Embedded scripts must still be preserved byte-for-byte by every other operation. See `docs/open-questions-and-limitations.md`.

Provide formatting for Groovy scripts embedded within BPMN XML.

Groovy is the only supported embedded scripting language in the initial release.

JavaScript and other scripting languages are explicitly deferred.

### Supported representation

The primary supported representation is ordinary XML text without CDATA.

Example:

```xml
<bpmn:extensionElements>
  <camunda:executionListener event="start">
    <camunda:script scriptFormat="groovy">execution.setVariable("itemFulfillmentBpd",1)</camunda:script>
  </camunda:executionListener>
</bpmn:extensionElements>
```

Support both single-line and multiline Groovy scripts.

### Example formatting

Before:

```xml
<camunda:script scriptFormat="groovy">if("Activate".equals(execution.getVariable("itemAction"))){

def masterProcessInstanceId = execution.getVariable("masterProcessInstanceId");
def serviceListMap = execution.getVariable("serviceListMap");

}</camunda:script>
```

Proposed output:

```xml
<camunda:script scriptFormat="groovy">
    if ("Activate".equals(execution.getVariable("itemAction"))) {
        def masterProcessInstanceId = execution.getVariable("masterProcessInstanceId");
        def serviceListMap = execution.getVariable("serviceListMap");
    }
</camunda:script>
```

The example illustrates indentation and spacing. Exact formatting conventions will be determined by the selected Groovy formatter and repository configuration.

### Supported script locations

- Camunda execution listeners.
- Camunda task listeners.
- BPMN script tasks.
- Camunda input/output mappings containing Groovy scripts.
- Other recognised Camunda Groovy script elements.

Identify scripts using namespace-aware BPMN parsing and language metadata such as `scriptFormat`.

Do not rely exclusively on regular expressions to locate scripts.

### Formatting behaviour

- Consistent indentation.
- Consistent spacing around operators.
- Consistent spacing between method arguments.
- Consistent brace placement.
- Normalisation of unnecessary blank lines.
- Configurable line wrapping where supported.
- Consistent indentation relative to the enclosing XML element.
- Configurable handling of single-line scripts.

Use an established Groovy formatter.

Groovy-Eclipse is the initial formatter candidate.

Do not implement a custom Groovy formatting algorithm.

### XML integration

Groovy formatting must correctly handle XML-escaped content.

For example:

```xml
<camunda:script scriptFormat="groovy">
    if (amount &lt; 100 &amp;&amp; enabled) {
        execute()
    }
</camunda:script>
```

The Groovy formatter must receive decoded Groovy source:

```groovy
if (amount < 100 && enabled) {
    execute()
}
```

The formatted source must then be safely encoded back into XML.

Avoid double escaping.

Do not automatically convert ordinary XML script content into CDATA.

Existing CDATA or unsupported script representations must remain intact when formatting other parts of the document.

### Safety requirements

- Never execute embedded scripts.
- Preserve script language declarations.
- Preserve script semantics.
- Preserve string literals, including meaningful multiline string whitespace.
- Preserve surrounding BPMN and Camunda configuration.
- Leave unsupported scripting languages unchanged.
- Leave externally referenced scripts untouched.
- Report formatting failures without corrupting the original document.

Groovy formatting must be usable independently of XML formatting and visual formatting.

## 2.4 Complete formatting pipeline

The toolkit must support both individual formatting operations and a combined formatting operation.

When all formatting operations are enabled, execute them in this order:

```text
Parse and validate BPMN
        │
        ▼
Build BPMN control-flow graph
        │
        ▼
1. Visual formatting
        │
        ▼
2. XML formatting
        │
        ▼
3. Groovy formatting (deferred, see §2.3)
        │
        ▼
Final validation
        │
        ▼
Formatted BPMN
```

### Rationale

Visual formatting comes first because it establishes the final diagram geometry.

XML formatting comes second because graph-aware declaration ordering may use the resulting visual positions to determine branch order.

Groovy formatting comes last because script indentation depends on the final XML structure and indentation.

Avoid subsequent XML serialization that would undo Groovy formatting.

### Independent operation requirements

Visual formatting must work without invoking XML formatting.

XML formatting must work without invoking visual formatting.

Groovy formatting must work without invoking either of the other formatters.

Linting must work independently of every formatting operation.

The combined pipeline belongs to an orchestration layer rather than creating dependencies between feature modules.

### Idempotence

Each independent operation must be idempotent.

The complete formatting pipeline must also be idempotent.

```text
formatAll(formatAll(document)) == formatAll(document)
```

Test this explicitly because visual branch ordering and XML declaration ordering may influence subsequent layout calculations.

## 2.5 BPMN linting

Analyse BPMN documents and report potential problems without modifying files.

### Structural rules

- Unreachable activities.
- Invalid or unresolved references.
- Missing required configuration.
- Disconnected elements.
- Suspicious dead ends.
- Invalid boundary event associations.

### Gateway rules

- Missing required conditions.
- Missing default flows where required by configuration.
- Redundant gateways.
- Suspicious branching structures.
- Excessively complex gateways.

### Naming rules

- Missing activity names.
- Inconsistent naming conventions.
- Configurable ID naming conventions.
- Missing documentation where required.

### Visual layout rules

- Overlapping activities.
- Inconsistent activity dimensions.
- Inconsistent gateway dimensions.
- Inconsistent spacing.
- Unnecessary connection bends.
- Incorrect alignment.
- Unexpected backward connections outside legitimate cyclic structures.

Visual linting must recognise that loops, branching and certain container structures legitimately require different connection lengths or directions.

### Maintainability rules

- Excessive process complexity.
- Excessive nesting.
- Excessively large embedded Groovy scripts.
- Configurable limits on process or branch size.

### Diagnostics

Each diagnostic should contain:

- Stable rule identifier.
- Severity.
- Human-readable message.
- Related BPMN element ID.
- XML source location, where available.
- Suggested resolution, where appropriate.

Example:

```text
BPMN001 [warning]
Activity "ActivateService" is unreachable from any
recognised entry point in its process scope.
```

Rules must account for BPMN-specific execution constructs.

Boundary events, event subprocesses and message-based starts must not be incorrectly classified as unreachable merely because ordinary sequence-flow traversal cannot reach them.

Static graph analysis is not equivalent to full BPMN runtime analysis.

Report uncertain findings conservatively.

### Configuration

Each rule must support:

- Off.
- Warning.
- Error.

### Integration

Linting results must be available through:

- CLI.
- CI/CD.
- VS Code Problems panel.
- VS Code graphical BPMN preview.
- Camunda Modeler graphical diagnostics.

Linting must remain read-only.

## 2.6 Visual BPMN diff

Provide graphical comparison between two BPMN documents or Git revisions.

### Supported functionality

- Side-by-side diagram comparison.
- Highlight added activities.
- Highlight removed activities.
- Highlight modified activities.
- Highlight added and removed sequence flows.
- Identify changed gateway conditions.
- Identify modified Groovy scripts.
- Identify changed activity configuration.
- Distinguish diagram geometry changes from execution-related changes.

### Implementation direction

Our XML formatter should already remove unnecessary declaration ordering and indentation differences.

A separate user-facing semantic diff product is not initially required.

However, visual comparison requires an internal semantic comparison mechanism.

Match elements primarily by BPMN IDs.

Compare execution-related properties separately from diagram geometry.

Do not classify ordinary XML declaration reordering or insignificant whitespace changes as functional modifications.

Where IDs have changed, report the difference conservatively.

Evaluate existing bpmn.io diffing libraries for reusable rendering functionality.

### Integration

- VS Code graphical comparison.
- Camunda Modeler graphical comparison.
- Comparison against Git HEAD.
- Comparison between explicitly selected BPMN files.
- Comparison between Git revisions.

Visual diff must never modify either input document.

## 2.7 VS Code extension

Provide first-class BPMN XML editing support in VS Code.

### Language support

- Recognise `.bpmn` files.
- XML syntax highlighting.
- Groovy syntax highlighting inside embedded scripts.
- Embedded Groovy bracket matching.
- Automatic bracket completion where supported.
- Language-appropriate comment toggling where supported.

Use TextMate grammars and embedded language mappings.

Use the existing XMLJS extension approach as a reference where relevant.

Groovy highlighting must recognise the actual scripting language and script boundaries.

If TextMate cannot reliably associate script content with surrounding language metadata, introduce the smallest additional parser-backed mechanism necessary.

Syntax highlighting must not require launching the Java processing engine.

### Formatting integration

Register a native VS Code document formatting provider.

Support:

- Format Document.
- Configurable keyboard shortcuts.
- Format on save.
- Repository-level configuration.

Proposed commands:

```text
BPMN: Format XML
BPMN: Format Diagram
BPMN: Format Groovy Scripts
BPMN: Format Everything
BPMN: Validate Process
BPMN: Preview Diagram
BPMN: Compare with Git Revision
BPMN: Open Configuration
```

The standard Format Document operation should respect repository configuration.

By default, it should perform XML formatting only.

Visual formatting and Groovy formatting can be enabled explicitly through repository configuration.

### Linting integration

- Display diagnostics in the Problems panel.
- Highlight affected XML elements.
- Refresh diagnostics after document changes.
- Support manual validation.
- Respect repository linting configuration.
- Discard stale diagnostic results after subsequent document changes.

### Graphical functionality

- Render BPMN diagrams inside VS Code.
- Display linting diagnostics on diagram elements.
- Provide graphical BPMN comparison.
- Support XML-to-diagram navigation.
- Support diagram-to-XML navigation.

Bidirectional navigation should be implemented after the initial preview is stable.

### Technical direction

Implement the extension in TypeScript.

Invoke the Java processing engine through a documented process interface.

Initially, invoke the CLI on demand.

Introduce a persistent Java process only if measurements demonstrate that JVM startup or repeated parsing causes noticeable delays.

Use native VS Code APIs directly.

Language Server Protocol is explicitly deferred.

## 2.8 Camunda Desktop Modeler plugin

Provide native integration with Camunda Desktop Modeler.

The plugin should allow developers and architects to use the toolkit without leaving the modelling application.

### Proposed native menu

```text
Plugins
  BPMN Toolkit
    Format XML
    Format Diagram
    Format Groovy Scripts
    Format Everything
    ───────────────────
    Validate Diagram
    Compare BPMN Diagrams
    ───────────────────
    Open Configuration
    About
```

Use the native plugin menu mechanisms provided by Camunda Modeler.

The exact menu placement should follow the supported Modeler API.

### Supported functionality

- Native menu items.
- Keyboard shortcuts.
- Formatting of the currently open diagram.
- Formatting of unsaved changes.
- Graphical display of linting diagnostics.
- Visual BPMN comparison.
- Progress and error reporting.
- Repository configuration discovery.

### Technical direction

Implement the plugin in TypeScript or JavaScript.

Use Camunda Modeler's existing menu and client plugin mechanisms.

The plugin must remain a thin integration around the Java processing engine.

Menu actions should retrieve the current BPMN document, invoke the appropriate operation and apply the result.

Do not duplicate formatting or graph analysis logic inside the plugin.

Handle communication with the Java process during implementation of this integration.

Preserve editor state, selection and undo history where supported.

Do not silently discard unsaved changes.

If reimporting formatted XML introduces editor limitations, document them and use native modelling commands for visual changes where appropriate.

Verify that subsequent Modeler serialization does not unexpectedly undo XML declaration ordering.

## 2.9 Centralised configuration

Provide a single version-controlled configuration format shared across all integrations.

Proposed filename:

```text
.bpmnfmt.yaml
```

Example:

```yaml
version: 1

format:
  indentation: 2
  branch-order: top-to-bottom

layout:
  enabled: false
  direction: left-to-right
  grid-size: 10

  spacing:
    horizontal: 100
    vertical: 80

  dimensions:
    task:
      width: 120
      height: 80

    gateway:
      width: 50
      height: 50

    event:
      width: 36
      height: 36

  connections:
    routing: orthogonal
    preferred-length: 100
    minimize-bends: true
    minimize-crossings: true

  subprocess:
    padding: 40

scripts:
  enabled: false

  groovy:
    indentation: 4
    max-line-length: 120
    single-line: preserve

lint:
  unreachable-activity: warning
  unnamed-activity: warning
  invalid-reference: error
  inconsistent-spacing: warning
  redundant-gateway: warning
```

This configuration is illustrative.

Introduce options only when their corresponding functionality is implemented.

Do not expose unsupported or speculative settings.

### Configuration precedence

1. Explicit API or CLI overrides.
2. Nearest applicable repository or project configuration.
3. Built-in defaults.

Configuration discovery must behave consistently across integrations.

Do not unexpectedly discover configuration outside the intended project or workspace boundaries.

### Requirements

- Configuration validation.
- Clear error messages.
- Documented defaults.
- JSON Schema for editor completion and validation.
- Configuration versioning strategy.
- Consistent behaviour across operating systems.
- Explicit configuration paths for environments where document location is unavailable.

Semantic preservation requirements must not be configurable away.

## 2.10 Standalone CLI

Provide a cross-platform command-line interface using Picocli.

Proposed commands:

```bash
bpmnfmt format workflow.bpmn
bpmnfmt layout workflow.bpmn
bpmnfmt scripts workflow.bpmn
bpmnfmt lint workflow.bpmn
bpmnfmt validate workflow.bpmn

bpmnfmt format --all workflow.bpmn
bpmnfmt format .

bpmnfmt check .
bpmnfmt check --all .
bpmnfmt check --layout .
bpmnfmt check --scripts .
```

### Requirements

- Support individual files and directories.
- Support recursive discovery.
- Support include and exclude patterns.
- Support stdin/stdout.
- Support explicit configuration paths.
- Support explicit document context for stdin-based operations.
- Support machine-readable diagnostics.
- Support non-modifying check operations.
- Support dry-run functionality.
- Provide meaningful exit codes.
- Write files safely.
- Report unsupported constructs clearly.

Formatting commands using stdout must write only the resulting BPMN XML to stdout.

Warnings, errors and operational logging must be written to stderr or returned through a structured protocol.

The CLI must operate independently of Maven, Spotless, VS Code and Camunda Modeler.

## 2.11 Spotless, Maven and CI/CD

Make the formatter easily consumable through existing Spotless functionality.

Do not implement a custom Spotless integration framework or introduce a dedicated Spotless module initially.

Expose:

- A reusable Java formatting API.
- An executable CLI.
- A stdin/stdout formatting interface.

Provide documentation and working consumer examples demonstrating how to invoke bpmnfmt through supported Spotless mechanisms.

For example:

```bash
bpmnfmt format --stdin
```

The expected developer workflow is:

```bash
mvn spotless:apply
mvn spotless:check
```

The same formatter version and configuration must produce identical results across CLI, IDE and CI/CD usage.

Configuration must be passed explicitly where the Spotless invocation cannot provide the source document location.

Use supported Spotless mechanisms without depending on undocumented internal APIs.

Linting should remain a separate CI/CD quality check.

No custom Spotless adapter should be introduced unless a concrete limitation of existing mechanisms requires it.

Such limitations were found in Iteration 7. Gradle now uses a Spotless step of our own ([ADR 0002](docs/decisions/0002-spotless-step.md)). Maven can't load outside steps, so for now it runs bpmnfmt as its own goal next to Spotless, and `mvn spotless:apply` doesn't cover BPMN files there ([ADR 0003](docs/decisions/0003-maven-runs-bpmnfmt-next-to-spotless.md)).

---

# 3. Technology stack

## 3.1 Java ecosystem

| Technology | Purpose |
|---|---|
| Java 17 | Core implementation and minimum runtime |
| Maven | Multi-module build and dependency management |
| Maven Wrapper | Reproducible build commands |
| Operaton BPMN Model API | BPMN parsing, typed model access and validation (read-only) |
| Woodstox | Streaming XML reading with exact source offsets for source-preserving rewriting |
| JGraphT | Graph representation and graph algorithms |
| Eclipse Layout Kernel | Graph layout and edge routing |
| Groovy-Eclipse | Embedded Groovy formatter candidate (deferred, see §2.3) |
| Picocli | Command-line interface |
| Jackson YAML | Configuration parsing |
| Jackson JSON | Structured diagnostics and integration protocol |
| JUnit 5 | Unit and integration testing |
| AssertJ | Readable test assertions |
| Spotless with the Eclipse formatter | Repository Java code formatting (`config/eclipse-formatter.xml`, Kotlin-like layout) and consumer integration (formatting BPMN files in other projects) |
| Checkstyle | Naming, safety and hygiene checks that a formatter cannot fix (`config/checkstyle.xml`), and the dependency rules of §4.2 (`config/import-control.xml`) |
| Error Prone with NullAway | Bug and null-safety checks while compiling (root `pom.xml`), and one check of our own (`src/build/error-prone-checks`) |

Use dependency versions compatible with Java 17.

Java 17 is a fixed architectural requirement for users of bpmnfmt. The build itself uses JDK 25 (decided 13 December 2026), compiles for Java 17 and runs the tests on Java 17 in CI, so the build tools can stay current.

Modern Java language features should be used where they improve clarity, including records, switch expressions and supported pattern matching.

JSpecify and NullAway are recommended for explicit nullability contracts and compile-time nullability verification, provided their integration remains straightforward.

Do not introduce Spring Boot or another application framework.

This project is primarily a collection of libraries and adapters.

## 3.2 Operaton BPMN Model API and XML rewriting

Responsibilities of the Operaton BPMN Model API:

- Parse BPMN XML securely and validate it against the BPMN schema.
- Access strongly typed BPMN elements.
- Resolve element references.
- Identify activity and gateway types.
- Access incoming and outgoing sequence flows.
- Access process and subprocess scopes.
- Read diagram coordinates and dimensions.

Use the existing model API rather than implementing a replacement BPMN parser.

Documents that are not valid against the BPMN schema are refused, not formatted. Report the file, line and column, and leave the input unchanged (§7.6). A lenient reading path may be introduced for linting, which has to report broken references, but formatting stays strict unless evidence from real files says otherwise.

Do **not** use the model API to write documents. Iteration 0 showed that its writer adds schema default attributes, sorts attributes and inserts blank lines that multiply on every round trip.

Write documents by moving or replacing ranges of the original source text instead:

- Woodstox supplies exact character offsets for every element. The JDK StAX implementation does not report correct offsets.
- XML formatting moves whole flow-node declarations within their scope.
- Visual formatting replaces only diagram geometry.
- Every result is re-parsed and checked by an independent validator before it is returned.

The approach follows the earlier Python prototype (`bpmn-formatter`). Port its ideas, not its code (see `docs/iteration-0-technical-validation.md`).

Avoid `getModelElementsByType` on whole documents, because it is quadratic in document size. Walk scopes and diagram planes instead.

Keep Operaton types inside the model and graph modules, so that a future change of BPMN model library stays local.

## 3.3 JGraphT

Responsibilities:

- Represent BPMN control flow as a directed graph.
- Support parallel edges and self-loops.
- Detect cycles.
- Identify strongly connected components.
- Construct condensation graphs.
- Perform reachability analysis.
- Support graph traversal.
- Support topological ordering.
- Support branch convergence analysis.
- Provide reusable graph analysis for formatting, layout and linting.

The project's BPMN-aware ordering algorithm remains custom functionality.

Do not implement established graph algorithms ourselves when JGraphT already provides them.

Implement missing domain-specific analysis only where required.

## 3.4 Eclipse Layout Kernel

Responsibilities:

- Layer assignment.
- Left-to-right positioning.
- Node placement.
- Configurable spacing.
- Orthogonal connection routing.
- Cycle-aware layout.
- Crossing minimisation.
- Hierarchical layout.

Use ELK as an unmodified Maven dependency.

The project owns BPMN-specific configuration, graph adaptation and geometry mapping.

Implement special BPMN positioning requirements incrementally as representative use cases are introduced.

## 3.5 Groovy formatter

> Deferred, see §2.3 and `docs/open-questions-and-limitations.md`.

Use an established Groovy formatter.

Groovy-Eclipse is the initial candidate.

Select a version and integration mechanism compatible with Java 17.

The Groovy module should encapsulate:

- Script extraction.
- Language identification.
- Formatting.
- Indentation relative to XML.
- XML escaping.
- Script reinsertion.

Keep Groovy formatter dependencies isolated within the script formatting module.

Users who only consume BPMN XML formatting, visual layout or linting must not require the Groovy formatting engine.

## 3.6 TypeScript ecosystem

| Technology | Purpose |
|---|---|
| TypeScript | Editor integration implementation |
| Node.js LTS | Extension development and build tooling |
| npm workspaces | Shared TypeScript workspace management |
| VS Code Extension API | Native editor integration |
| TextMate grammars | XML and Groovy syntax highlighting |
| bpmn-js | BPMN rendering and graphical interaction |
| Camunda Modeler Plugin Helpers | Native Modeler plugin registration |
| esbuild | Extension and plugin bundling |
| Vitest | TypeScript unit testing |
| ESLint | TypeScript static analysis |
| Prettier | TypeScript source formatting |
| @vscode/test-electron | VS Code integration testing |

Evaluate existing `bpmn-js-differ` and `bpmn-js-diffing` projects when implementing visual comparison.

Avoid duplicating diagram rendering functionality.

Do not introduce frontend frameworks unless the corresponding UI requires one.

## 3.7 Licensing and distribution

The project is intended to be open source.

Apache License 2.0 is the proposed project licence, subject to dependency compatibility review.

Review direct, transitive and bundled dependencies before distribution.

Pay particular attention to:

- EPL-2.0 obligations for ELK.
- JGraphT licensing options.
- Groovy formatter licensing.
- bpmn.io licensing and watermark requirements.
- Embedded language grammar licensing.
- Third-party notices and source availability requirements.

Publish Java feature modules as independently consumable Maven artifacts.

Provide a convenient standalone CLI distribution.

Package VS Code and Camunda Modeler integrations independently.

Do not include proprietary company BPMN files in the public repository.

---

# 4. Architecture

## 4.1 Architectural principles

- Modular library architecture.
- Independently consumable feature modules.
- Shared foundations where genuinely necessary.
- No circular module dependencies.
- No dependency from core functionality to integrations.
- No duplicated formatting logic.
- No unnecessary runtime infrastructure.
- Feature-oriented code organisation.
- Explicit and narrow public APIs.

The architecture should remain simple enough for new contributors to understand without studying unnecessary abstraction layers.

## 4.2 Dependency direction

```text
VS Code ────────────────┐
Camunda Modeler ────────┼── CLI / Public API
Spotless ───────────────┘         │
                                  ▼
                         Operation pipeline
                                  │
          ┌─────────┬─────────┬───┴──────┬─────────┐
          ▼         ▼         ▼          ▼         ▼
        Format    Layout    Scripts     Lint      Diff
          │         │         │          │         │
          └─────────┴─────────┴──────────┴─────────┘
                              │
                      BPMN foundation
                      Model / Graph / XML
                              │
                     Operaton / JGraphT
```

ELK is a dependency of visual layout only.

Groovy formatting dependencies belong to script formatting only.

The linter must not depend on the formatter.

The formatter must not depend on the linter.

Visual layout must not depend on XML formatting.

Script formatting must not depend on visual layout.

Semantic comparison and geometry inspection may be shared when genuinely reusable, but should not force unrelated feature dependencies.

The orchestration layer composes independently selected operations.

The build enforces these rules for Java main code (`config/import-control.xml`).

## 4.3 Public API direction

Conceptually, each feature exposes a small API:

```java
xmlFormatter.format(document, options);

diagramFormatter.layout(document, options);

groovyFormatter.format(document, options);

bpmnLinter.lint(document, options);

bpmnDiffer.compare(before, after, options);
```

Combined formatting:

```java
pipeline.format(document, options);
```

These are illustrative interfaces, not final signatures.

Prefer explicit input and output types.

Processing operations should not directly modify files.

File reading, writing and replacement belong to CLI and integration boundaries.

Reuse parsed BPMN models and graphs within composed operations where appropriate.

Do not introduce interfaces solely for architectural symmetry.

Introduce abstractions when there is a meaningful boundary or an actual alternative implementation.

---

# 5. Repository structure

## 5.1 Proposed monorepo

```text
bpmnfmt/
├── pom.xml
├── mvnw
├── mvnw.cmd
├── .mvn/
│
├── src/
│   ├── core/                 building blocks the features share
│   │   ├── bpmn-model/
│   │   └── bpmn-graph/
│   ├── features/             what users run or depend on
│   │   ├── bpmn-format/
│   │   ├── bpmn-layout/
│   │   ├── bpmn-scripts/
│   │   ├── bpmn-lint/
│   │   ├── bpmn-diff/
│   │   ├── bpmn-config/
│   │   ├── bpmn-pipeline/
│   │   └── bpmn-cli/
│   └── integrations/         editors and build tools
│       ├── vscode/
│       ├── camunda-modeler/
│       └── shared/
│
├── examples/
│   └── spotless/
│
├── fixtures/
│   ├── linear/
│   ├── branching/
│   ├── cyclic/
│   ├── subprocesses/
│   ├── events/
│   ├── collaborations/
│   ├── embedded-groovy/
│   └── extensions/
│
├── benchmarks/
│
├── docs/
│   ├── architecture.md
│   ├── roadmap.md
│   ├── configuration.md
│   ├── compatibility.md
│   ├── formatting.md
│   ├── layout.md
│   ├── groovy.md
│   ├── linting.md
│   ├── visual-diff.md
│   ├── integrations/
│   │   ├── vscode.md
│   │   ├── camunda-modeler.md
│   │   └── spotless.md
│   └── decisions/
│
├── .github/
│   └── workflows/
│
├── package.json
├── package-lock.json
├── README.md
├── CONTRIBUTING.md
├── AGENTS.md
├── CHANGELOG.md
├── SECURITY.md
├── LICENSE
└── THIRD_PARTY_NOTICES.md
```

This is the intended long-term repository structure. All code lives in `src/`, grouped by role; the root holds the build entry point, documentation, shared configuration and test data (decided 13 December 2026).

Do not create all modules during repository initialisation.

Create a module only when its corresponding functionality is being implemented.

Do not create empty packages, placeholder classes or speculative infrastructure.

## 5.2 Module responsibilities

| Module | Responsibility |
|---|---|
| bpmn-model | BPMN parsing, validation, XML manipulation, source locations and scope handling |
| bpmn-graph | Graph construction, reachability, cycles, traversal and convergence |
| bpmn-format | Graph-aware XML ordering and whitespace formatting |
| bpmn-layout | ELK integration and BPMN visual formatting |
| bpmn-scripts | Embedded Groovy extraction, formatting and reinsertion |
| bpmn-lint | Rule execution and diagnostics |
| bpmn-diff | Semantic comparison and change classification |
| bpmn-config | Shared configuration discovery, loading and validation |
| bpmn-pipeline | Composition and ordering of independent operations |
| bpmn-cli | Commands, file handling, reporting and exit codes |

Feature modules should own their feature-specific option types where appropriate.

Avoid making configuration loading depend on every feature implementation.

The shared TypeScript integration package should contain only genuinely reused functionality.

The pipeline module should be introduced when multiple independent operations need to be composed, not before.

## 5.3 Internal organisation

Organise packages by functionality rather than generic technical categories.

Example:

```text
bpmn-format/
└── src/main/java/.../format/
    ├── BpmnFormatter.java
    ├── FormatOptions.java
    ├── ordering/
    │   ├── ControlFlowOrdering.java
    │   ├── BranchOrdering.java
    │   └── ScopeOrdering.java
    └── rewriting/
        ├── ElementReordering.java
        └── XmlWhitespaceFormatter.java
```

```text
bpmn-layout/
└── src/main/java/.../layout/
    ├── BpmnLayout.java
    ├── LayoutOptions.java
    ├── elk/
    │   ├── ElkGraphBuilder.java
    │   └── ElkLayoutEngine.java
    ├── positioning/
    ├── routing/
    └── diagram/
```

```text
bpmn-scripts/
└── src/main/java/.../scripts/
    ├── ScriptFormatter.java
    ├── ScriptLocation.java
    ├── extraction/
    ├── groovy/
    └── rewriting/
```

```text
bpmn-lint/
└── src/main/java/.../lint/
    ├── BpmnLinter.java
    ├── Diagnostic.java
    ├── LintRule.java
    └── rules/
        ├── controlflow/
        ├── gateway/
        ├── naming/
        └── layout/
```

Avoid generic root-level categories such as:

```text
models/
services/
managers/
helpers/
utils/
constants/
enums/
```

Keep classes, records, interfaces and enums close to the functionality they describe.

Do not apply these examples mechanically.

A small module may only need a handful of files within one package.

Introduce subpackages when they improve navigation and separation of responsibilities.

---

# 6. Engineering principles

## 6.1 Readability and maintainability

- Prefer clear and explicit names.
- Use domain terminology consistently.
- Keep classes focused on a single responsibility.
- Keep methods focused and understandable.
- Avoid excessive method parameters.
- Prefer composition over unnecessary inheritance.
- Prefer immutable data where practical.
- Avoid hidden global state.
- Avoid large utility classes.
- Avoid excessively large enums.
- Avoid unnecessarily long classes.
- Avoid excessive static state.
- Avoid deeply nested conditional logic where a simpler structure exists.
- Keep public APIs small.
- Avoid unnecessary design patterns.
- Avoid abstractions introduced solely for hypothetical future requirements.

Comments should explain why a decision exists rather than repeating what the code does.

Document complex graph algorithms and BPMN-specific exceptions.

Readability is more important than artificially satisfying line-count limits or architectural rules.

## 6.2 Configuration and hardcoded values

Avoid hardcoding values that represent configurable behaviour or environment-specific information.

Examples that belong in configuration:

- File locations.
- Runtime executable paths.
- Activity dimensions.
- Gateway dimensions.
- Event dimensions.
- Spacing.
- Layout direction.
- Rule severities.
- User-facing formatting conventions.

Stable implementation constants may remain close to the code that uses them.

Do not extract every string literal into a constant.

A simple, meaningful string used once is often clearer than a separate constant with an unnecessarily verbose name.

Centralise values when they represent a shared contract, repeated policy, configurable behaviour or meaningful domain concept.

Do not expose internal implementation details as configuration merely to avoid constants.

## 6.3 Cross-platform compatibility

Support:

- macOS.
- Linux.
- Windows.

Requirements:

- Use platform-independent filesystem APIs.
- Use Java Path and Files APIs.
- Use Node.js path APIs in TypeScript.
- Avoid hardcoded Unix paths.
- Avoid relying on Bash or Zsh for essential functionality.
- Avoid shell-specific command construction.
- Launch processes using executable and argument arrays.
- Support paths containing spaces and non-ASCII characters.
- Handle platform-specific executable names.
- Handle different line endings.
- Handle UTF-8 and supported XML encodings.
- Test on all three operating systems.

A developer should not need to modify the source code to use the project on a different operating system.

Document Java runtime requirements and runtime discovery for editor integrations.

## 6.4 Performance

Performance matters when processing large BPMN files or integrating with interactive editors.

However, simplicity and readability should take priority over speculative optimisation.

Guidelines:

- Parse a document once per composed operation where practical.
- Reuse the parsed model and graph within a processing request.
- Avoid repeatedly traversing the entire graph for local lookups.
- Use efficient lookup structures.
- Prefer established library algorithms.
- Avoid enumerating every possible execution path.
- Avoid enumerating every possible cycle when strongly connected components are sufficient.
- Avoid unbounded caches.
- Avoid unnecessary copying and serialization.
- Avoid launching external processes for individual activities.
- Keep expensive operations off the editor's interactive execution path.
- Debounce automatic editor diagnostics.
- Support cancellation or discard obsolete results.
- Avoid blocking editor UI threads.

Introduce persistent worker processes, parallelism and advanced caching only when measurements justify them.

Establish performance benchmarks using representative small, medium and large BPMN documents.

Measure JVM startup separately from actual processing.

Investigate demonstrated performance bottlenecks before introducing optimisations.

## 6.5 Continuous cleanup

Every iteration must include cleanup.

When implementing and testing a feature:

- Remove superseded implementations.
- Remove unused methods and classes.
- Remove unused dependencies.
- Remove temporary debugging code.
- Remove obsolete configuration.
- Remove abandoned experiments.
- Remove unnecessary compatibility workarounds.
- Remove special cases that are no longer required.
- Update tests when behaviour intentionally changes.
- Update documentation.

Do not retain multiple competing implementations unless they serve a documented purpose.

Do not keep outdated code simply because it was implemented during an earlier iteration.

Do not remove legitimate regression coverage or supported BPMN edge-case handling merely to simplify the code.

If an unusual workaround remains necessary, document the supported scenario and add a focused regression test.

## 6.6 Security and privacy

- Never execute embedded Groovy scripts.
- Disable external XML entity resolution and unnecessary external DTD processing.
- Prevent XML parsing from making unexpected network requests.
- Treat BPMN input as untrusted.
- Avoid shell command injection.
- Validate input and configuration.
- Avoid exposing embedded scripts or sensitive values in default logs.
- Do not upload BPMN content to external services.
- Keep document processing local by default.
- Use anonymised or synthetic test fixtures.

---

# 7. Correctness and testing strategy

## 7.1 Core invariants

### XML formatting

- Preserve execution-related content.
- Preserve diagram geometry.
- Preserve sequence flow priority.
- Preserve process scopes.
- Preserve IDs and references.
- Preserve embedded Groovy contents.
- Preserve unknown extensions.
- Be deterministic.
- Be idempotent.

### Visual formatting

- Preserve execution-related XML.
- Preserve IDs and relationships.
- Modify only approved diagram geometry.
- Produce valid BPMN DI.
- Be deterministic.
- Be idempotent.

### Groovy formatting

- Only modify recognised, explicitly enabled Groovy scripts.
- Preserve surrounding BPMN XML.
- Preserve script semantics.
- Preserve meaningful string contents.
- Preserve XML escaping.
- Leave unsupported content untouched.
- Be idempotent.

### Complete formatting pipeline

- Respect visual → XML → Groovy ordering.
- Preserve execution semantics.
- Produce deterministic results.
- Be idempotent as a complete operation.

### Linting and diff

- Never modify input documents.
- Produce deterministic results.
- Report unsupported or ambiguous cases clearly.

## 7.2 Semantic preservation

XML declaration reordering is not universally safe.

Camunda exclusive gateway evaluation can depend on the relative order of sequence flow declarations.

Preserve:

- Relative sequence flow declaration order.
- Incoming and outgoing references.
- Default flow references.
- Gateway conditions.
- Listener ordering.
- Input/output mapping ordering.
- Extension element content.

Only reorder explicitly permitted flow-node declarations within their existing process or subprocess scope.

Compare relevant document properties before and after transformations.

Structural comparison and schema validation provide safeguards but do not constitute a complete proof of runtime equivalence.

Add representative Camunda execution regression tests for particularly sensitive transformations where practical.

## 7.3 Unit and regression tests

Use unit tests for individual algorithms, rules, configuration options and transformations.

Use fixture-based regression tests for complete BPMN documents.

Example fixture:

```text
fixtures/
└── branching/
    └── nested-gateways/
        ├── input.bpmn
        ├── expected-format.bpmn
        ├── expected-layout.bpmn
        └── expected-lint.json
```

Only include expected results for functionality relevant to the fixture.

Use geometry assertions and rendered diagram inspections for layout quality.

## 7.4 Representative BPMN scenarios

The fixture collection should grow incrementally and cover:

- Linear processes.
- Exclusive gateways.
- Parallel gateways.
- Inclusive gateways.
- Event-based gateways.
- Nested branches.
- Branches converging into ordinary activities.
- Independent branch termination.
- Partial merges.
- Multiple starts and ends.
- Simple and nested loops.
- Self-loops.
- Boundary events.
- Event subprocesses.
- Embedded subprocesses.
- Call activities.
- Multiple processes.
- Pools and swimlanes.
- Missing diagram information.
- Unknown extensions.
- Overlapping gateway conditions.
- Invalid XML and broken references.

### Embedded Groovy scenarios

- Single-line execution listener scripts.
- Multiline execution listener scripts.
- Script tasks.
- Nested extension elements.
- XML-escaped comparison operators.
- XML-escaped logical operators.
- Groovy string interpolation.
- Multiline Groovy string literals.
- Comments.
- Empty scripts.
- Invalid Groovy syntax.
- Unsupported script languages.

## 7.5 Integration tests

Verify:

- Complete formatting pipelines.
- CLI behaviour.
- Configuration discovery.
- Spotless consumer configuration.
- Java-to-TypeScript communication.
- VS Code integration.
- Camunda Modeler integration.
- Cross-platform execution.

## 7.6 Failure behaviour

If a transformation cannot be performed safely:

- Preserve the original input.
- Report the reason.
- Identify the affected element or scope where possible.
- Return an appropriate failure status.

CLI file replacement must occur only after successful transformation and validation.

---

# 8. Implementation roadmap

Development proceeds in sequential iterations, starting with the foundation.

A one-off technical validation was done before Iteration 1 at the owner's request. Its findings, and the decisions taken from them, are in `docs/iteration-0-technical-validation.md`.

Each iteration should introduce only the functionality required by its defined scope.

Technical validation, regression testing, cleanup and documentation are part of each iteration rather than separate preliminary phases.

## Iteration 1 — Repository foundation

**Dependencies:** None.

### Tasks

- Initialise the Git repository.
- Configure the Maven parent project.
- Establish Java 17.
- Add Maven Wrapper.
- Establish dependency management.
- Configure JUnit and AssertJ.
- Configure source formatting and static analysis.
- Configure CI for macOS, Linux and Windows.
- Add README, CONTRIBUTING and AGENTS documentation.
- Establish initial BPMN test fixtures.

### Completion criteria

A minimal buildable repository exists.

Tests and build checks pass on all supported operating systems.

Do not introduce empty future modules.

## Iteration 2 — BPMN model foundation

**Dependencies:** Iteration 1.

### Tasks

- Introduce the BPMN model module.
- Integrate the Operaton BPMN Model API.
- Implement secure document parsing.
- Establish process and subprocess scope handling.
- Implement element lookup.
- Implement baseline validation.
- Establish XML reading and writing.
- Add preservation tests for ordinary embedded Groovy.
- Verify namespaces, extensions, references and unrelated XML content.

### Completion criteria

Representative BPMN documents can be read, inspected and written safely.

Embedded Groovy and execution configuration remain intact.

Any actual serialization problems are addressed without introducing unnecessary infrastructure.

## Iteration 3 — Graph foundation

**Dependencies:** Iteration 2.

### Tasks

- Introduce the graph module.
- Integrate JGraphT.
- Build one graph per relevant process scope.
- Resolve directed sequence-flow relationships.
- Preserve parallel edges and self-loops.
- Identify entry and terminal nodes.
- Implement reachability analysis.
- Integrate strongly connected component detection.
- Establish deterministic traversal.
- Add branch convergence analysis as required by the formatter.

### Completion criteria

The graph correctly represents linear processes, branches, cycles and nested scopes.

Graph traversal terminates and does not lose or duplicate nodes.

## Iteration 4 — Basic XML formatter

**Dependencies:** Iterations 2 and 3.

### Tasks

- Introduce the XML formatting module.
- Implement linear control-flow ordering.
- Place start events first and end events last.
- Implement safe XML declaration reordering.
- Preserve sequence flow declaration order.
- Preserve embedded Groovy.
- Apply basic XML whitespace formatting.
- Introduce initial formatting options.

### Completion criteria

Linear BPMN documents are formatted correctly.

Formatting is deterministic, idempotent and preserves execution-related content.

This is the first usable formatting feature.

## Iteration 5 — Advanced XML formatter

**Dependencies:** Iteration 4.

Implement incrementally:

1. Single branching structures.
2. Branch convergence into gateways and ordinary activities.
3. Nested branches.
4. Multiple independent terminal paths.
5. Loops and retries.
6. Multiple start events.
7. Boundary events.
8. Subprocesses.
9. Partially merging and unstructured graphs.
10. Deterministic fallback handling.

Add focused tests for every supported behaviour.

### Completion criteria

The XML formatter works against the representative fixture collection and maintains all correctness invariants.

## Iteration 6 — Configuration and CLI

**Dependencies:** Iteration 4.

### Tasks

- Introduce shared configuration loading.
- Define configuration discovery and precedence.
- Provide configuration validation.
- Integrate Picocli.
- Implement format and check commands.
- Implement stdin/stdout support.
- Implement directory processing.
- Implement safe file replacement.
- Provide structured errors.

### Completion criteria

The XML formatter is independently usable from a terminal on macOS, Linux and Windows.

Repository configuration behaves consistently.

## Iteration 7 — Spotless and CI/CD usage

**Dependencies:** Iterations 5 and 6.

### Tasks

- Provide a consumer Maven project example.
- Demonstrate invocation through existing Spotless functionality.
- Verify formatting and check operations.
- Verify configuration propagation.
- Verify cross-platform execution.
- Document formatter version management.

### Completion criteria

A separate Maven project can consume bpmnfmt through existing Spotless mechanisms.

No custom Spotless module is necessary.

## Iteration 8 — Basic visual formatting

**Dependencies:** Iterations 2, 3 and 6.

### Tasks

- Introduce the layout module.
- Integrate ELK.
- Implement BPMN-to-ELK graph conversion.
- Configure left-to-right layered layout.
- Implement configurable activity dimensions.
- Implement configurable gateway and event dimensions.
- Implement horizontal and vertical spacing.
- Calculate and apply coordinates.
- Calculate and apply sequence flow waypoints.
- Introduce the layout CLI command.
- Validate execution-related content preservation.

### Completion criteria

Linear and basic branching diagrams are visually formatted correctly.

Visual formatting works independently of XML formatting.

## Iteration 9 — Advanced visual formatting

**Dependencies:** Iteration 8.

Implement incrementally:

1. Nested branch layout.
2. Loop and backward-edge routing.
3. Gateway alignment.
4. Boundary event placement.
5. Subprocess layout.
6. Pool and swimlane handling.
7. Label positioning.
8. Grid alignment.
9. Crossing and bend minimisation.
10. Layout quality refinements.

Use ELK functionality wherever possible.

Introduce BPMN-specific adjustments only where necessary.

### Completion criteria

Supported diagrams have consistent, collision-free layouts within documented constraints.

Repeated layout execution produces stable results.

## Iteration 10 — Embedded Groovy formatting

> **Deferred.** Not scheduled for now, see §2.3. The tasks below are kept for when the decision is revisited.

**Dependencies:** Iterations 2 and 6.

This iteration is independent of visual formatting and may proceed earlier if appropriate.

### Tasks

- Introduce the scripts module.
- Integrate an established Groovy formatter.
- Implement script location and language detection.
- Support ordinary XML text scripts.
- Implement XML decoding and safe encoding.
- Implement script formatting and reinsertion.
- Apply configurable embedded indentation.
- Handle single-line and multiline scripts.
- Add Groovy-specific configuration.
- Introduce the scripts CLI command.

### Completion criteria

Embedded Groovy can be formatted independently.

Unrelated XML content remains unchanged.

Unsupported scripting languages remain untouched.

No JavaScript formatter is introduced.

## Iteration 11 — Complete formatting pipeline

**Dependencies:** Iterations 5, 6 and 9 (and 10, once Groovy formatting is no longer deferred).

### Tasks

- Introduce the pipeline module.
- Compose independently enabled formatting operations.
- Execute visual formatting first.
- Execute XML formatting second.
- Execute Groovy formatting last, once it is no longer deferred.
- Implement final validation.
- Add combined formatting and check commands.
- Integrate pipeline configuration.
- Verify whole-pipeline idempotence.
- Check for oscillation between XML declaration ordering and visual layout.
- Verify combined Spotless usage.

### Completion criteria

All formatting operations work independently and together.

The complete pipeline produces stable results and preserves execution semantics.

## Iteration 12 — BPMN linting

**Dependencies:** Iterations 2, 3 and 6.

Basic linting is independent of the formatting modules.

### Tasks

- Introduce the linting module.
- Establish the lint rule contract.
- Establish diagnostic representation and severity.
- Implement structural rules.
- Implement gateway rules.
- Implement naming rules.
- Implement visual convention rules.
- Implement maintainability rules.
- Add source location mapping.
- Introduce the lint CLI command.
- Add machine-readable diagnostics.

Implement rules individually with positive and negative test cases.

### Completion criteria

Linting operates without invoking any formatter.

Rules are configurable and avoid known false positives.

## Iteration 13 — Initial VS Code integration

**Dependencies:** Iterations 4 and 6.

### Tasks

- Initialise the TypeScript extension.
- Register `.bpmn` language support.
- Implement XML syntax highlighting.
- Implement embedded Groovy syntax highlighting.
- Configure embedded language mappings.
- Implement bracket handling.
- Register the document formatting provider.
- Introduce formatting commands.
- Support keyboard shortcuts and format on save.
- Integrate the Java CLI.

Syntax highlighting can be developed independently of Java-based formatting.

### Completion criteria

Developers can read, edit and format BPMN XML directly in VS Code.

Embedded Groovy is syntax-highlighted correctly.

## Iteration 14 — Advanced VS Code integration

**Dependencies:** Iteration 13 and corresponding core features.

### Tasks

- Integrate visual formatting.
- Integrate Groovy formatting.
- Integrate the complete formatting pipeline.
- Integrate BPMN diagnostics.
- Implement diagram preview.
- Display linting issues on diagram elements.
- Implement XML-to-diagram navigation.
- Implement diagram-to-XML navigation.
- Measure editor responsiveness.

### Completion criteria

The extension exposes supported formatting and linting capabilities.

The editor remains responsive when processing large BPMN files.

## Iteration 15 — Camunda Modeler integration

**Dependencies:** Iteration 6 and corresponding core features.

### Tasks

- Initialise the Modeler plugin.
- Register native menu items.
- Register keyboard shortcuts.
- Implement the Java communication adapter.
- Integrate XML formatting.
- Integrate visual formatting.
- Integrate Groovy formatting.
- Integrate complete formatting.
- Integrate linting.
- Display visual diagnostics.
- Support unsaved document processing.
- Handle editor state and errors.
- Document supported Modeler versions.

Implement saved-document and unsaved-document operations separately.

### Completion criteria

Supported operations are available directly from Camunda Desktop Modeler.

No unsaved changes are silently discarded.

No formatting logic is duplicated inside the plugin.

## Iteration 16 — Visual BPMN diff

**Dependencies:** Iterations 2 and 3, plus the corresponding graphical integrations.

### Tasks

- Introduce the diff module.
- Implement semantic element comparison.
- Classify structural, execution and visual changes.
- Evaluate existing bpmn.io diffing components.
- Implement VS Code visual comparison.
- Implement Camunda Modeler visual comparison.
- Add Git revision comparison.

### Completion criteria

Users can reliably distinguish functional changes from formatting and geometry changes.

Comparison never modifies input documents.

## Iteration 17 — Release readiness

**Dependencies:** Features selected for the initial stable release.

### Tasks

- Review module boundaries.
- Remove stale implementations.
- Review public APIs.
- Review configuration consistency.
- Run the full compatibility suite.
- Run cross-platform integration tests.
- Measure performance.
- Review security and dependency licences.
- Complete documentation.
- Establish release automation.
- Publish Java artifacts.
- Package VS Code and Camunda Modeler integrations.
- Establish contribution and compatibility policies.

### Completion criteria

The project is ready for public consumption and ongoing open-source maintenance.

---

# 9. Development workflow for humans and AI agents

## 9.1 Iterative implementation rules

When implementing a feature:

1. Read the relevant architecture and feature documentation.
2. Identify the current iteration.
3. Inspect existing functionality.
4. Confirm the feature's dependencies are available.
5. Define expected behaviour.
6. Add representative tests or fixtures.
7. Implement the smallest complete solution.
8. Run targeted tests.
9. Run relevant integration and regression tests.
10. Review the implementation.
11. Remove superseded and unnecessary code.
12. Update documentation.
13. Complete the iteration before moving to dependent functionality.

Do not implement future iterations prematurely.

Do not create speculative interfaces, classes, packages or configuration options.

If a requirement cannot be implemented using the current architecture, document the reason and revise the architecture deliberately.

Resolve actual implementation problems rather than introducing preventive complexity.

## 9.2 AI agent instructions

AI coding agents must:

- Follow the current project architecture.
- Reuse existing functionality.
- Inspect existing code before introducing abstractions.
- Work on one feature or iteration at a time.
- Prefer established libraries.
- Preserve BPMN execution semantics.
- Verify assumptions through tests.
- Remove superseded code.
- Keep dependencies minimal.
- Maintain cross-platform compatibility.
- Consider performance without speculative optimisation.
- Report unresolved issues explicitly.
- Update relevant documentation.
- Never claim completion when required tests fail.

Agents must not:

- Rewrite unrelated functionality.
- Introduce infrastructure for hypothetical requirements.
- Add multiple implementations without a documented reason.
- Suppress meaningful warnings to make tests pass.
- Introduce platform-specific workarounds without justification.
- Remove valid regression coverage.
- Modify public contracts silently.
- Leave temporary implementations behind after a replacement is introduced.
- Introduce support for deferred features without explicit scope changes.

Keep persistent engineering instructions in AGENTS.md.

## 9.3 Definition of done

An iteration or feature is complete when:

- The intended behaviour is implemented.
- Public APIs are understandable.
- Relevant tests pass.
- Existing regression tests pass.
- No known unintended semantic changes are introduced.
- Performance is acceptable for the operation.
- Cross-platform considerations are addressed.
- Temporary and superseded code is removed.
- Documentation reflects the actual implementation.
- Known limitations are documented.

A partially implemented feature must not be described as fully supported.

---

# 10. Documentation strategy

Documentation must evolve alongside implementation.

## README.md

- Project overview.
- Feature summary.
- Installation.
- Quick start.
- Supported integrations.
- Links to detailed documentation.

## AGENTS.md

- Persistent engineering instructions.
- Iterative development requirements.
- Architectural boundaries.
- Testing and cleanup expectations.
- Rules for AI-assisted implementation.

## CONTRIBUTING.md

- Local development setup.
- Build commands.
- Test commands.
- Code conventions.
- Contribution workflow.
- Pull request expectations.

## docs/architecture.md

- Architectural decisions.
- Module boundaries.
- Dependency direction.
- Public API principles.
- Integration architecture.
- Complete formatting pipeline.

## docs/roadmap.md

- Ordered implementation iterations.
- Dependencies between iterations.
- Current implementation status.
- Completion criteria.
- Known blockers.

## docs/configuration.md

- Configuration schema.
- Supported options.
- Default values.
- Configuration discovery.
- Examples.

## Feature documentation

Each implemented feature should document:

- Purpose.
- Supported behaviour.
- Configuration.
- Usage.
- Limitations.
- Relevant examples.

## docs/decisions/

Use lightweight architecture decision records for significant decisions.

Examples:

- Java core with TypeScript integrations.
- BPMN XML manipulation strategy.
- Graph convergence detection approach.
- ELK integration.
- Groovy formatter selection.
- Combined formatting pipeline.
- Editor process communication.

Do not create an architecture decision record for every minor implementation choice.

---

# 11. Explicitly deferred functionality

The following functionality is outside the initial implementation scope:

- Embedded Groovy formatting (see §2.3 and `docs/open-questions-and-limitations.md`).
- Language Server Protocol.
- JavaScript formatting.
- JavaScript syntax highlighting.
- Other embedded scripting languages.
- Full embedded language IntelliSense and debugging.
- Full BPMN process execution or simulation.
- Formal verification of every possible execution path.
- Automatic resolution of arbitrary business logic problems.
- Cloud-hosted formatting services.
- Collaborative BPMN editing.
- Advanced selective diagram layout editing.
- Automated lint fixes beyond demonstrably safe transformations.

The architecture should allow future features without implementing their infrastructure in advance.

---

# 12. Project success criteria

The project should ultimately provide:

1. A reliable graph-aware BPMN XML formatter.
2. A configurable visual layout engine.
3. Independent embedded Groovy formatting.
4. A combined visual → XML → Groovy formatting pipeline.
5. Independent BPMN linting.
6. Visual BPMN comparison.
7. Native VS Code support, including Groovy syntax highlighting.
8. Native Camunda Modeler integration.
9. Straightforward Maven and Spotless consumption.
10. Centralised repository configuration.
11. Cross-platform operation.
12. Deterministic and idempotent transformations.
13. Maintainable, modular and documented source code.

The highest priorities are correctness, semantic preservation, usability and long-term maintainability.

The project must grow incrementally, with each feature built on a tested foundation rather than speculative architecture.
