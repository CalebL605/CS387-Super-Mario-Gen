#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

if [ "${1:-}" = "--help" ]; then
    printf 'Usage: bash scripts/experiments.sh [output-directory (out/experiment-repeat)] [trials-per-level (3)]\n'
    exit 0
fi
if [ "$#" -gt 2 ] || [[ "${1:-}" = --* ]]; then
    printf 'Use --help or supply an output directory and optional trial count.\n' >&2
    exit 2
fi
output_dir="${1:-out/experiment-repeat}"
runs="${2:-3}"
if ! [[ "$runs" =~ ^[1-9][0-9]*$ ]]; then
    printf 'Trials per level must be a positive integer.\n' >&2
    exit 2
fi

bash scripts/build.sh
mkdir -p "$output_dir"
git rev-parse HEAD > "$output_dir/source-commit.txt"
bash scripts/generate.sh --seed 1 --count 100 --width 200 --out "$output_dir/levels/npclrf"
bash scripts/check.sh --seeds 1 100 > "$output_dir/generation-check.txt"
bash scripts/evaluate.sh --levels "$output_dir/levels/npclrf" --seed 1 --runs "$runs" --out "$output_dir/npclrf.csv"
bash scripts/evaluate.sh --levels levels/original --runs "$runs" --out "$output_dir/original.csv"
bash scripts/evaluate.sh --levels levels/notch --limit 100 --runs "$runs" --out "$output_dir/notch.csv"
java -cp out levelGenerators.npclrf.eval.Compare --out "$output_dir" \
    "$output_dir/npclrf.summary.csv" "$output_dir/original.summary.csv" "$output_dir/notch.summary.csv"
