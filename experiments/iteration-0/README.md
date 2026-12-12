# Iteration 0 experiments

Throwaway experiments we used to try out risky ideas before building the real thing. Results are in [`docs/iteration-0-technical-validation.md`](../../docs/iteration-0-technical-validation.md). This folder is not part of the build. Delete it once the XML formatter (Iteration 4) and the layout (Iteration 8) are done.

To run them, use Java 17: `mvn -B clean test`.

| Experiment | What it checks |
|---|---|
| `SourceTreeExperiment` | Woodstox reports exactly where each element starts and ends |
| `SourcePreservingReorderExperiment` | Moving elements leaves everything else untouched, and running twice changes nothing more |
| `DeclarationOrderingExperiment` | Reading order for branches, joins, loops, boundary events and several start events |
| `ElkLayoutExperiment` | ELK draws a tidy diagram, and the same one every time |
| `XmlSecurityExperiment` | Files can't make the parser load other files or expand entities |
| `InvalidInputExperiment` | Operaton refuses broken files |
| `PythonParityExperiment` | Prints how our ordering compares with the Python prototype's 28 examples |
| `PerformanceExperiment` | Timings for files with up to 8,000 elements |

`StdinFormat` is a tiny program that reads a file from input and prints it formatted. We used it to try Spotless.
