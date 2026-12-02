# Evaluation

The [README](../README.md#reproducing-the-experiments) gives the full experiment
command and settings. To choose another output folder and use one trial per map:

```bash
bash scripts/experiments.sh out/experiment-check 1
```

To evaluate just two original levels, run from the repository root in Bash:

```bash
bash scripts/build.sh
bash scripts/evaluate.sh --levels levels/original --limit 2 --out out/smoke/original.csv
```

Use `--levels` for another folder or file and `--runs` for repeat trials.
`bash scripts/evaluate.sh --help` lists all options.

Each dataset writes trial rows (`.csv`), averages (`.summary.csv`), and settings
(`.metadata.txt`). Matching output files are overwritten; a finished run has
`completed=true` in its settings file.

To rebuild the comparison table from the saved results without replaying A*:

```bash
bash scripts/build.sh
java -cp out levelGenerators.npclrf.eval.Compare --out results results/npclrf.summary.csv results/original.summary.csv results/notch.summary.csv
```

This writes `comparison.md` and `comparison.csv`. Win rate counts trials that
reach the exit; mean completion includes wins, losses, and timeouts. The three
level metrics are explained in the [write-up](writeup.md#evaluation-and-results).

Run the automated checks after building:

```bash
java -cp out levelGenerators.npclrf.eval.EvaluationSpotCheck
java -cp out levelGenerators.npclrf.eval.ComparisonSpotCheck
```

These check calculations, output files, and real A* runs on small test levels.
