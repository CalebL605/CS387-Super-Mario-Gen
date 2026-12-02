# Experiment comparison

Robin Baumgarten A*, small Mario, 60 game-clock seconds, 40 ms per decision, no graphics; 3 trials per map.

| Dataset | Levels | Trials | A* wins (%) | Mean completion (%) | Leniency | Linearity (R²) | Platform density |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| npclrf | 100 | 300 | 100.00 | 100.00 | -0.1086 | 0.1765 | 0.9644 |
| original | 15 | 45 | 66.67 | 78.62 | -0.1107 | 0.0092 | 1.1809 |
| notch | 100 | 300 | 97.00 | 98.95 | -0.0534 | 0.0415 | 0.9702 |

Level metrics average each map once. Win rate and completion include all trials.
A* results may vary because the agent uses a timed search.
