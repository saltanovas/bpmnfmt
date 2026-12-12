# Iteration 0 experiments

Throwaway spikes behind `docs/iteration-0-technical-validation.md`. Not part of the build. Delete once Iterations 4 and 8 have taken over what they validate.

Run on Java 17: `mvn -B clean test`.

| Experiment | Validates |
|---|---|
| `SourceTreeExperiment` | Woodstox gives exact element offsets |
| `SourcePreservingReorderExperiment` | Reordering preserves bytes, CRLF, BOM and non-ASCII, and is idempotent |
| `DeclarationOrderingExperiment` | Ordering of branches, joins, loops, boundary events and multiple starts |
| `ElkLayoutExperiment` | ELK layout is orthogonal, free of overlaps, deterministic and idempotent |
| `XmlSecurityExperiment` | No DOCTYPE or entity processing |
| `InvalidInputExperiment` | Operaton rejects broken references and schema violations |
| `PythonParityExperiment` | Prints the comparison with the Python prototype's 28 expected orders |
| `PerformanceExperiment` | Timings up to 8,000 flow nodes |

`StdinFormat` is the stdin-to-stdout entry point used for the Spotless check.
