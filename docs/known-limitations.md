# Known limitations

Constraints that limit bpmnfmt, and work deliberately put off. Each entry says where it was found. Remove an entry only when it is resolved, and say how in the commit.

## Deferred

- **Embedded Groovy formatting** is not planned in any iteration (decided 10 December 2026). Groovy-Eclipse, the only usable formatter, re-indents but does not normalise spacing, so `ARCHITECTURE.md` §2.3 cannot be met. It also needs a 71 MB download and is hard to embed outside Spotless. Scripts are still preserved byte for byte. Revisit with a newer formatter, or accept indentation-only formatting. (Iteration 0)

## Input

- **Schema-invalid documents are refused**, with the file and line, and left unchanged (decided 10 December 2026). The engine refuses them at deployment, and Camunda Modeler never writes them. A lenient read path may come with linting. (Iteration 0)
- **Only UTF-8 is accepted**, with or without a byte order mark. (Iteration 2)
- **Schema errors give a line but no column**, because Operaton's messages carry only the line. (Iteration 2)
- **Ad-hoc subprocesses are not modelled by Operaton**, so their contents cannot be ordered. (Iteration 0)

## Implementation

- **The model API's writer is never used.** It adds default attributes, sorts attributes and multiplies blank lines; bpmnfmt moves source text instead (ADR 0001). (Iteration 0)
- **`getModelElementsByType` is quadratic** in document size. Walk scopes instead. (Iteration 0)

## Layout

- **ELK has no swimlanes.** Pools and lanes need BPMN-specific handling; this is the largest layout risk. (Iteration 0, for Iteration 9)
- **ELK needs BPMN adjustments** for event subprocess placement, gateway exit sides and labels. (Iteration 0, for Iteration 9)
- **`xbase.lib` is pinned to 2.42.0.** ELK needs it without declaring it, and 2.43.0+ needs Java 21. (Iteration 0)

## Integrations

- **Camunda Modeler** drops comments in processes, turns CDATA into escaped text and writes `&` as `&#38;` when saving. Our ordering survives a save. (Iteration 0)
- **The Modeler plugin bridge relies on undocumented behaviour**: a localhost bridge from the menu part. Confirm on a pinned Modeler version. (Iteration 0, for Iteration 15)
- **Spotless `nativeCmd` passes content, not the file path**, so configuration goes in arguments. (Iteration 0, for Iteration 7)

## Build

- **The build needs JDK 17 exactly.** Error Prone 2.42.0 and Checkstyle 12.3.1 are the last versions for Java 17; Eclipse formatter 4.41 is pinned too. Moving the build JDK to 21 would allow upgrades without changing the Java 17 runtime target. (Iteration 1)
- **NullAway runs without JSpecify mode**, which needs JDK 22+. `@NullMarked` and `@Nullable` still apply. (Iteration 1)
- **CI runs on Linux only** (decided 10 December 2026). Iterations 1 to 3 also passed on macOS and Windows; since then those rely on the cross-platform coding rules and local builds.

## Not verified

- Runtime equivalence on an engine. Reordering was checked structurally only.
