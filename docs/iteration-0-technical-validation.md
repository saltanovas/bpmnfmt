# Iteration 0: checking the risky parts first

Status: done, 10 December 2026.

Before writing real code, we tried out the parts of the plan most likely to fail, with small throwaway experiments. They lived in `experiments/iteration-0` and were deleted once the formatter and the layout were built (Iteration 8); Git history still has them. We tested on a Mac, using a few hand-made BPMN files and generated ones with up to 8,000 elements.

This page explains what we found and what we decided because of it.

## Summary of decisions

| Question | What we decided |
|---|---|
| Which library reads BPMN? | Operaton, not Camunda 7. Camunda 7's free edition stopped getting updates in October 2025; Operaton is its open-source continuation. |
| How do we save changed files? | By editing the original text, never by letting the library regenerate the XML. See [ADR 0001](decisions/0001-source-preserving-xml-rewriting.md). |
| In what order do elements go? | Tasks, events and gateways first, in reading order. Sequence flows (the arrows) after them, in the order they already had. |
| How do we work out reading order? | Walk the process from the start, branch by branch, and only place a step once every branch leading into it is placed. Ported from an earlier Python prototype. |
| What about files that break BPMN rules? | We refuse them with a clear error and leave the file alone. |
| What draws the diagram layout? | ELK, an existing layout library. |
| How do other projects use bpmnfmt in their build? | Through Spotless's existing "run an external command" feature. No special plugin needed. |
| Formatting Groovy scripts inside BPMN? | Postponed. See [open questions and limitations](open-questions-and-limitations.md). |

## What we found

### Saving files

Letting Operaton regenerate the XML changes the whole file even when nothing changed: it adds attributes, sorts them, and adds blank lines on every save. That would make Git diffs useless, so we edit the original text instead. The details and an example are in [ADR 0001](decisions/0001-source-preserving-xml-rewriting.md).

Editing the text works well. We moved tasks around and everything else stayed byte for byte the same, including comments, Windows line endings and non-English characters. Running it twice gives the same result as running it once.

Two smaller findings:

- Java's built-in XML reader reports slightly wrong positions in the text, so we can't use it to find where elements start and end. Woodstox reports them correctly.
- One Operaton method, `getModelElementsByType`, gets very slow on big files (up to 29 seconds on 8,000 elements). Going through the process step by step instead takes under a second.

### Reading order

A process is a graph: steps connected by arrows. To put steps in reading order, we walk that graph. The tricky part is where branches join again. We want the joining step to come after all the branches, not in the middle of them.

The rule that solves it: only place a step once everything leading into it has been placed. The earlier Python prototype `bpmn-formatter` arrived at the same rule. We copied its 28 test files with their expected orders. Our first attempt got 23 of them right; the remaining 5 need small refinements planned for Iteration 5.

We also took a few more ideas from the Python prototype: use the drawn position of arrows to decide which branch comes first, detect loops from the connections rather than the drawing, keep a comment together with the element below it, and double-check every result before saving.

### Diagram layout

ELK can lay out a BPMN diagram with straight, right-angled arrows and no overlapping shapes, and it gives the same result every time. It works on Java 17 as long as we pin one of its helper libraries (`xbase.lib`) to version 2.42.0, because newer versions need Java 21.

It doesn't understand BPMN-specific things: pools and lanes, where event subprocesses go, which side a gateway's arrows leave from, and where labels go. Those need our own code in Iteration 9. A rendered example is in `docs/iteration-0/elk-layout-comparison.jpg`.

### Speed

| Elements | File size | Reorder | Layout |
|---|---|---|---|
| 400 | 182 KB | 0.07 s | 0.10 s |
| 2,000 | 922 KB | 0.18 s | 0.34 s |
| 8,000 | 3.7 MB | 0.44 s | 0.88 s |

Time grows in proportion to file size. Starting the command-line tool from scratch takes about a quarter of a second, which is fine for editors to call on every save.

### Groovy scripts

The only usable Groovy formatter (Groovy-Eclipse) fixes indentation but not spacing, so `if(x){` stays as it is. It also downloads 71 MB on first use and is hard to use outside Spotless. We postponed this feature.

### Using bpmnfmt from another project's build

We set up a test project that formats its `.bpmn` files with Spotless, by calling a small program that reads a file and prints the formatted version. Checking, fixing and re-checking all worked. One catch: Spotless only passes the file's content, not its name, so any settings have to be passed as arguments.

### Camunda Modeler

- When Modeler saves a file we formatted, our order survives.
- Modeler changes some things on its own, whatever we do: it removes comments inside processes and rewrites some special characters.
- A Modeler plugin can only call our tool in an indirect way that Modeler doesn't officially support. Iteration 15 should try it on a fixed Modeler version first.

### Licences

All libraries we use (Apache 2.0, EPL 2.0, LGPL) allow us to release bpmnfmt under Apache 2.0. EPL libraries need a notice when we distribute them.

## What we didn't check

- We read Camunda Modeler's source code but didn't run a plugin in it.
- We didn't run reordered processes on a real engine. We only checked that the structure stayed the same.
- We didn't try laying out pools and lanes, re-indenting XML, or putting formatted Groovy back into the file.
