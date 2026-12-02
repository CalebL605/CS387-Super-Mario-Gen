# Clean-clone reproduction check

Verification for issue #18 used a fresh clone of GitHub `main` at commit
`5c1318fd8902086e6415fe66e8b9a99bcf70cb20` (the merge of PR #38).
The environment was Windows with Git Bash and Eclipse Temurin
`25.0.5.1+2-LTS`.

## Commands checked

From outside the verification folder:

```bash
git clone --depth 1 --branch main https://github.com/CalebL605/CS387-Super-Mario-Gen.git clean-clone-verify
cd clean-clone-verify
bash scripts/experiments.sh out/reproduction-check 1
java -cp out levelGenerators.npclrf.eval.Compare --out results results/npclrf.summary.csv results/original.summary.csv results/notch.summary.csv
java -cp out levelGenerators.npclrf.eval.ComparisonSpotCheck
git status --short
```

The script performed the build itself: 122 Java source files compiled with no
additional Java libraries. Its one-trial workflow replay used the same map
selections and agent settings as the recorded experiment:

| Dataset | Maps | Replay trials | Replay wins |
| --- | ---: | ---: | ---: |
| NPCLRF seeds 1–100 | 100 | 100 | 100 |
| All original levels | 15 | 15 | 10 |
| Notch levels 1–100 | 100 | 100 | 97 |

All 215 replay trials completed and all dataset metadata reported
`completed=true`. The recorded experiment uses three trials per map (645 total);
the workflow verification uses one trial per map (215 total). The separate
`Compare` command rebuilds the recorded three-trial tables from their saved CSVs.

## Results checked

- All 100 regenerated NPCLRF map files matched the recorded files byte for byte.
- Every replay map hash and its leniency, linearity, density, static-check
  results, and available generation statistics matched the corresponding
  recorded map.
- Rebuilt `results/comparison.csv`, `results/comparison.md`, and
  `results/trial-summary.csv` matched their recorded versions byte for byte.
- All 15 comparison checks passed.
- `git status --short` was empty after the checks. Replay outputs and build
  files remained in ignored `out/` directories.

The replay happened to match the recorded aggregate win percentages. Agent
outcomes and timings can still vary because its search is wall-clock-limited.
Rebuilding tables from the same saved observations is deterministic. Preserve
the recorded run under `results/` and use a separate output directory for repeats.

See the [evaluation guide](evaluation.md) for metric definitions and limitations,
and the [experiment notes](../results/README.md) for the original recording.
