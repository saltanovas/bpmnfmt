# Iteration 0 experiments

Throwaway validation spikes behind `docs/iteration-0-technical-validation.md`. This is not a product module and is not part of any build. Delete it once Iterations 4 (XML formatter) and 8 (visual formatting) have taken over the validated approaches.

Run the experiments with a Java 17 JDK:

```bash
mvn -B clean test
```

| Experiment | Validates |
|---|---|
| `SourceTreeExperiment` | Woodstox gives exact element offsets |
| `SourcePreservingReorderExperiment` | Graph-ordered declarations, byte preservation, idempotence, CRLF, BOM, non-ASCII |
| `DeclarationOrderingExperiment` | Branch, convergence, loop, boundary and multi-start ordering with JGraphT |
| `ElkLayoutExperiment` | Orthogonal, non-overlapping, deterministic, idempotent ELK layout written back into DI |
| `XmlSecurityExperiment` | No DOCTYPE, external entity or entity expansion processing |
| `InvalidInputExperiment` | Operaton rejects broken references and schema violations |
| `PythonParityExperiment` | Prints how the prototype's ordering compares with the Python bpmn-formatter's 28 expected orders (copied to `src/test/resources/python-fixtures`) |
| `PerformanceExperiment` | Timings up to 8,000 flow nodes |

`StdinFormat` is the stdin-to-stdout entry point used for the Spotless `nativeCmd` check.
