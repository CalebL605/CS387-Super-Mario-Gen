# Evaluation harness

Ryan's harness is `src/levelGenerators/npclrf/eval/Evaluate.java`. It evaluates
saved maps independently of generation. The generator continues to use only the
deterministic static checker when deciding what to save.

## Running

Build from the repository root, then run the script in Git Bash on Windows:

```bash
bash scripts/build.sh
bash scripts/evaluate.sh --levels levels/npclrf --seed 1 --out results/npclrf.csv
```

The Java entry point also works directly from PowerShell:

```powershell
java -cp out levelGenerators.npclrf.eval.Evaluate --levels levels/npclrf --seed 1 --out results/npclrf.csv
```

The Java entry point forces headless mode, so no desktop window is opened.
PowerShell users can invoke the Bash scripts with
`& "C:\Program Files\Git\bin\bash.exe" scripts/evaluate.sh ...`.

| Option | Default | Meaning |
| --- | --- | --- |
| `--levels <path>` | `levels/npclrf` | Folder of `.txt` maps, or one `.txt` map |
| `--out <file.csv>` | `results/npclrf.csv` | Trial output; also determines sidecar names |
| `--runs <int>` | `1` | Positive number of trials per map |
| `--time <int>` | `60` | Positive game-clock seconds per trial |
| `--mario-state <int>` | `0` | Small (`0`), large (`1`), or fire (`2`) Mario |
| `--limit <int>` | All | Use the first N selected maps |
| `--seed <long>` | Unavailable | NPCLRF starting seed for `lvl-1.txt`; verifies maps and adds generation counts |
| `--help`, `-h` | | Show usage |

Folder searches are not recursive and select only names ending in `.txt`.
`lvl-N.txt` files sort numerically, so a limit of 100 selects `lvl-1.txt` through
`lvl-100.txt` when those files exist. Other filenames follow in lexical order.
Every map is checked for rectangular rows, known symbols, and an exit after
column zero before simulations or output truncation begin. Maps without explicit
`M` or `F` use the engine's default start/exit positions, as some baseline maps do.

Each trial creates a fresh game and `agents.robinBaumgarten.Agent`. Trials run
sequentially with graphics disabled and no frame-rate delay. The engine gives the
agent a 40 ms decision budget per step. Game-clock time and elapsed wall time are
different quantities. A loss or game timeout is a measurement and does not cause
a nonzero process exit. Invalid options/maps exit with status 2; I/O or simulation
failures exit with status 1.

## Outputs

For `--out results/npclrf.csv`, the harness writes:

| File | Contents |
| --- | --- |
| `npclrf.csv` | One row per map and trial |
| `npclrf.summary.csv` | One dataset summary, suitable for combining into a comparison table |
| `npclrf.summary.md` | Readable summary table including retry and fallback statistics |
| `npclrf.metadata.txt` | Completion flag, UTC timestamps, agent/settings, metric version, Java and OS information |

All four files use UTF-8 and LF; CSV numbers use a decimal point regardless of
the operating-system locale. Filenames and text are CSV-escaped. Existing output
files are replaced; level inputs cannot be overwritten by any of the outputs.
Keep output files outside the level input directory.

Only use a result set whose metadata says `completed=true`. The harness flushes
each finished trial to disk and sets `completed=false` while running. If a later
trial fails, its partial CSV can help diagnose the problem; an older summary may
still exist and must not be treated as belonging to a completed new run.

The trial CSV records:

- Dataset label (input directory name), filename, normalized map SHA-256, trial
  number, width, and height.
- Agent status (`WIN`, `LOSE`, `TIME_OUT`), completion percent clamped to 0–100,
  remaining game-clock seconds, elapsed wall-clock seconds, coins, kills, jumps,
  and hurts.
- Static checker pass/fail under the design limits, its failing column/reason,
  and pass/fail under the raw measured limits. A passing checker uses column -1.
- Enemy count, gap columns and runs, mean gap width, power-up and hazard counts,
  surface-height standard deviation, leniency, linearity, platform density, and
  terrain occupancy.
- Verified generation seed, retries, flat fallbacks, and reproducibility when
  `--seed` is supplied. These four fields are blank otherwise.

The SHA-256 hashes UTF-8 map text normalized to LF with exactly one trailing
newline. This allows CRLF and LF copies to identify the same simulated map.
Record the repository commit alongside experiment outputs using the README's
`git rev-parse HEAD` command. Commit any source changes used for final experiments
so that the recorded commit identifies the code actually run.

## Metric definitions (version `npclrf-literature-v2`)

The implementations use literature-based definitions with explicit tile-grid
and normalization choices. Sources:

- [Horn et al. (2014), section 3.2.1](https://julian.togelius.com/Horn2014Comparative.pdf):
  regression-based linearity and platform stacking density.
- [Marino, Reis, and Lelis (2015), Computational Metrics](https://levilelis.github.io/papers/2015/marinoRL15.pdf):
  the weighted-object leniency variant. Horn's paper describes a different,
  action-point-based leniency variant, so the choice is identified explicitly.

Higher leniency means a more generous object balance. Higher linearity means a
better straight-line fit. These measurements characterize levels; neither
establishes playability or measures human enjoyment.

Metrics use the engine's parsed tile and sprite IDs, accounting for aliases such
as `E`/`g`, `?`/`@`, and `Q`/`!`. A supporting tile blocks movement in all directions
or supports Mario from below (a one-way platform). Coins, decorative platform
backgrounds, flag graphics, and hidden blocks are excluded from terrain support.
Small Mario can stand immediately above a supporting tile if that cell is
inside the map and is not fully solid. Each maximal horizontal run of such
supporting tiles at one row is a platform. This extraction also handles pipes,
cannons, bricks, ground, and one-way platforms.

Let `W` be width, `H` height, `P` power-up blocks, `E` ordinary enemy sprites,
`C` cannon heads, `T` piranha plants, `G` contiguous gap runs, `A` mean gap width,
`N` standing positions, and `S` supporting tile count:

| Metric | Definition | Interpretation |
| --- | --- | --- |
| Enemy count | `E + C + T` | A piranha or cannon head counts once; its pipe/cannon body does not add enemies |
| Gaps | Contiguous runs of columns containing no supporting tile anywhere; `A = gap_columns / G` (zero with no gaps) | A floating platform provides support even if there is a pit underneath |
| Weighted leniency | `(P - E - 0.5*C - 0.5*T - 0.5*G - A) / W` | Published object weights and mean-gap-width penalty, divided by width; flat hazard-free ground scores zero; higher is more lenient and values can be negative |
| Surface-height standard deviation `s` | Population standard deviation of the bottommost exposed supporting row in each supported column | Gap columns are omitted; overhead blocks are ignored when ground lies beneath them |
| Linearity | Ordinary least-squares `R^2` fitting `y = a + bx` to both endpoints of every platform | Flat and straight sloped profiles score 1; a one-cell platform contributes its coincident endpoints twice; no platforms scores 0 |
| Platform density | `N / W` | Mean number of standing heights per column; flat ground scores 1, extra overhead platforms increase the score, and ground thickness does not change it |
| Terrain occupancy | `S / (W * H)` | Separate diagnostic for the occupied fraction, including ground thickness |
| Unique layout ratio | Distinct parsed layouts divided by number of maps | Normalizes tile aliases and includes effective start/exit positions |
| Pairwise tile distance | Differing cells divided by `W * H`, averaged over unordered pairs with equal width and height | Compares parsed tile/sprite IDs and effective start/exit markers; larger values indicate more differences |

The summary includes the number of comparable pairs. If none have matching
dimensions, mean pairwise distance is blank. For variable-width originals this
measure covers only their matching-size subset. Common empty space and ground
can dominate tile similarity; inspect screenshots alongside these measurements.
Uniqueness alone does not demonstrate strong structural variety.

Power-up blocks are those the engine marks SPECIAL or LIFE, including hidden
1-up blocks. Ordinary enemies have weight -1 regardless of species. A fully
solid wall is terrain rather than a gap. This gap extraction, the definition of
tile-grid platforms, and width normalization are documented adaptations to this
framework. Linearity uses `R^2 = Sxy^2 / (Sxx * Syy)`, with 1 for constant-height
points and 0 for a vertical-only varying-height set. Values are clamped to 0–1
to absorb roundoff.

The papers additionally rescale some scores across the evaluated datasets.
We report width-normalized leniency and raw mean platform density, keeping
individual map scores independent of which other maps are evaluated. These
values must not be compared directly with the papers' normalized result tables.
The earlier local prototype used `npclrf-descriptive-v1`; regenerate its outputs
before combining them with these results.

Win rate is `100 * wins / total trials`. Mean completion includes wins, losses,
and timeouts. Static pass rates and structural means count each map once;
gameplay statistics count every trial. No input map is excluded for failing a
static check or losing an agent run.

The static checker ignores enemies and uses conservative, standing-start jump
limits for small Mario, including when `--mario-state` changes the agent's starting
state. Keep both static pass rates separate from agent win rate, particularly
for original levels that may require a running jump. Neither a checker rejection
nor a single A* loss proves that a human cannot finish a map.

## Retry counts and reproducibility

Generation history is unavailable from map text alone. For NPCLRF maps, supply
`--seed S`, where `S` is the seed used for `lvl-1.txt`. The harness derives seed
`S + N - 1` for `lvl-N.txt`, including when evaluating just one file. It generates
the map twice using the input's width/height, requires both copies to match the
normalized saved input, and reads `LevelGenerator.lastStats()` from generation.
Wrong seeds, changed maps, and seed overflow reject the run before output is
truncated. The generator is only rerun for measurement; input files are preserved.

The summary counts retries/fallbacks once per verified map, independent of the
number of A* trials. It reports how many maps have verified generation statistics
and their reproducibility rate. Baselines without `--seed` have empty generation
CSV fields and `N/A` in the Markdown table, so unknown counts cannot be mistaken
for zero retries.

The README's `Check --seeds 1 100` command remains an independent cross-check of
the same generator statistics. Its output is a CSV block followed by a text
summary, so it is saved as `.txt`.

## Validation and experiments

Run the harness's known-answer and headless integration checks after building:

```bash
java -cp out levelGenerators.npclrf.eval.EvaluationSpotCheck
```

These exercise known regression fits, stacked platforms, reward/hazard weights,
tile aliases, cannon/piranha counting, CSV escaping and locale handling, file
ordering, repeat trials, seed verification, summary aggregation, and invalid-input
handling. They use tiny temporary maps and remove their temporary files.
They also parse and calculate finite metrics for every committed original and
Notch map, verifying baseline format compatibility without playing all 1,000
Notch levels.

Use the README commands for the planned 100-seed/original/Notch comparison.
Start with one trial per map, then use three for final reporting if time permits.
The A* search depends on wall-clock timing, so statuses, completion, and runtimes
can vary across repeats and machines. Fixed maps, metrics, and hashes remain
deterministic. Preserve all trials and report sample sizes and settings with the
results. The 90% A* target in PLAN.md is a team target to evaluate, not a filter
for selecting or discarding generated maps.
