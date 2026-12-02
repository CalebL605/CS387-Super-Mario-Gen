# Evaluation experiment

This folder records the planned comparison for issue #17. Start with
[the combined results table](comparison.md). The [combined CSV](comparison.csv)
contains the full dataset summaries, and [trial-summary.csv](trial-summary.csv)
shows the results for each trial number.

## Sample and settings

| Dataset | Maps | Selection | Trials per map |
| --- | ---: | --- | ---: |
| NPCLRF | 100 | Seeds 1–100, 200 columns by 16 rows; files in `results/levels/npclrf/` | 3 |
| Original | 15 | All files in `levels/original/`; native dimensions retained | 3 |
| Notch | 100 | `levels/notch/lvl-1.txt` through `lvl-100.txt`, in numeric order | 3 |

There are 215 input level files and 645 gameplay trials. Each trial creates
a fresh Robin Baumgarten A* agent and game, starts as small Mario, and allows
60 game-clock seconds. The engine gives each agent decision 40 milliseconds.
There are no graphics or frame-rate delays. Maps are visited in numeric filename
order, with three consecutive trials per map. Datasets run sequentially in
separate JVMs. No warm-up trials or failures are discarded.

The generator, engine, agent, and evaluation harness match commit
`f78d3329cd6b298d38e6140d43ff90f3ad1556a6`, also recorded in
[source-commit.txt](source-commit.txt). The new experiment runner and comparison
table builder were added after that commit; they do not change the evaluated
generator or agent. Each dataset's metadata records the actual UTC timestamps,
Java/OS details, and evaluation settings.
The batch was resumed between the NPCLRF and baseline datasets; the completed
NPCLRF observations were retained without rerunning or discarding trials.

## Raw evidence

| Dataset | Trials | Summary | Metadata |
| --- | --- | --- | --- |
| NPCLRF | [npclrf.csv](npclrf.csv) | [npclrf.summary.md](npclrf.summary.md) | [npclrf.metadata.txt](npclrf.metadata.txt) |
| Original | [original.csv](original.csv) | [original.summary.md](original.summary.md) | [original.metadata.txt](original.metadata.txt) |
| Notch | [notch.csv](notch.csv) | [notch.summary.md](notch.summary.md) | [notch.metadata.txt](notch.metadata.txt) |

Each trial carries the SHA-256 of its normalized map text. The 100 generated maps
are preserved in [levels/npclrf/](levels/npclrf/); the 20 maps submitted under the
team directory remain in the repository's top-level `levels/npclrf/`.
[generation-check.txt](generation-check.txt) independently checks all 100 seeds
and reports reproducibility, retry, and fallback counts.

## Reading the numbers

Win and completion percentages include all agent trials. Structural metrics,
static-check rates, uniqueness, and generation statistics count each map once.
The [evaluation guide](../docs/evaluation.md) defines the exact metric formulas.
Leniency uses published object weights with width normalization; linearity is
an endpoint regression fit; density is the mean number of standing heights per
column. These values use the project's documented adaptations and must not be
compared directly with normalized tables in the cited papers.

Repeated trials use the same maps and are not additional independent level
samples. The original set also contains fewer levels and varying widths. Its
pairwise tile distance covers only equal-size pairs; the combined table includes
the comparable-pair count. Static checker failures reflect conservative terrain
limits and do not prove human unplayability. The agent search is timed, so
machine load and JVM warm-up can affect outcomes. These measurements do not
establish human enjoyment or fairness for every player.

There is a specific start-inference limitation in the frozen checker: when a map
has no explicit `M`, its fallback requires solid ground in column zero. The
engine's `MarioLevel.findFirstFloor` also recognizes `%` platforms there. Thus
some Notch maps can be won by the agent while the checker reports no start/floor.
The raw `static_reason` field preserves these cases. NPCLRF maps have explicit
start markers. Baseline checker percentages must not be used to rank actual
playability without accounting for this mismatch.

## Findings from the recorded run

- NPCLRF won all 300 trials across all 100 seeds. All 100 maps were unique and
  reproduced exactly, with zero retries and flat fallbacks. This sample met the
  team's 90% A* target; it does not guarantee every future seed or human player.
- The original collection won 30 of 45 trials (66.67%), with 78.62% mean
  completion. Levels 3, 6, 10, 12, and 15 lost every trial. The plan's earlier
  80% pilot is historical; use this recording's captured settings and results
  when presenting the final comparison.
- Notch won 291 of 300 trials (97%), with 98.95% mean completion. Levels 18, 58,
  and 70 lost every trial. No map changed between a win and loss across the
  three trials in this recording, although timings and gameplay details varied.
- NPCLRF's weighted leniency (-0.1086) was close to the originals (-0.1107),
  while Notch scored -0.0534. Under the defined object weights, the generated
  maps had a less generous reward/hazard balance than Notch while remaining
  highly solvable by this agent. This score is a descriptor, not a human study.
- Mean pairwise tile distance was 0.1022 for NPCLRF and 0.1678 for Notch, each
  over 4,950 equal-size pairs. All seeds being unique still leaves substantial
  shared structure; the lower NPCLRF distance is consistent with a constrained
  reusable chunk library. The originals have only one comparable-size pair, so
  their 0.0088 distance is not a whole-collection variety comparison.
- The checker rejected the inferred start on 71 Notch maps. The remaining 29
  passed both design and measured checks. Account for that model mismatch when
  comparing the 29% static pass rate with the 97% agent win rate.

## Reproduce

From the repository root in Git Bash on Windows:

```bash
bash scripts/experiments.sh
```

This writes a new run to `out/experiment-repeat/`, preserving this recording.
Choose another output folder or repeat count explicitly:

```bash
bash scripts/experiments.sh out/another-experiment 3
```

Rebuild the combined tables deterministically from these saved observations:

```bash
bash scripts/build.sh
java -cp out levelGenerators.npclrf.eval.Compare --out results results/npclrf.summary.csv results/original.summary.csv results/notch.summary.csv
```

Replaying the full experiment can change A* outcomes and timings. The seed-based
maps and their structural metrics should reproduce exactly with the same code.
Preserve all raw trial rows when recording another experiment.
