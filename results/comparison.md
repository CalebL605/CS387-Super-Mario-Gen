# Experiment comparison

Robin Baumgarten A*, small Mario, 60 game-clock seconds, 40 ms per decision, no graphics; 3 trials per map.

| Dataset | Levels | Trials | A* wins (%) | Mean completion (%) | Leniency | Linearity (R²) | Platform density |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| npclrf | 100 | 300 | 100.00 | 100.00 | -0.1086 | 0.1765 | 0.9644 |
| original | 15 | 45 | 66.67 | 78.62 | -0.1107 | 0.0092 | 1.1809 |
| notch | 100 | 300 | 97.00 | 98.95 | -0.0534 | 0.0415 | 0.9702 |

Structural means count each map once; win/completion rates include all trials, including losses and timeouts.

| Dataset | Static design pass (%) | Static measured pass (%) | Unique maps | Tile distance | Comparable pairs | Mean retries | Mean fallbacks |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| npclrf | 100.0000 | 100.0000 | 100 | 0.1022 | 4950 | 0.0000 | 0.0000 |
| original | 13.3333 | 46.6667 | 15 | 0.0088 | 1 | N/A | N/A |
| notch | 29.0000 | 29.0000 | 100 | 0.1678 | 4950 | N/A | N/A |

Tile distances compare matching-size pairs only. The original levels' variable widths limit their comparable subset.
N/A generation counts are unknown, not zero. Static checks ignore enemies and use conservative jump limits.

| Dataset | Trial | Levels | A* wins (%) | Mean completion (%) |
| --- | ---: | ---: | ---: | ---: |
| npclrf | 1 | 100 | 100.00 | 100.00 |
| npclrf | 2 | 100 | 100.00 | 100.00 |
| npclrf | 3 | 100 | 100.00 | 100.00 |
| original | 1 | 15 | 66.67 | 78.62 |
| original | 2 | 15 | 66.67 | 78.62 |
| original | 3 | 15 | 66.67 | 78.62 |
| notch | 1 | 100 | 97.00 | 98.95 |
| notch | 2 | 100 | 97.00 | 98.95 |
| notch | 3 | 100 | 97.00 | 98.95 |

Agent outcomes depend on wall-clock search timing. Repeats reuse the same maps and are not independent level samples.

| Dataset | Maps won every trial | Maps won some trials | Maps won no trials |
| --- | ---: | ---: | ---: |
| npclrf | 100 | 0 | 0 |
| original | 10 | 0 | 5 |
| notch | 97 | 0 | 3 |

Metric version: `npclrf-literature-v2`. See `docs/evaluation.md` for definitions.
