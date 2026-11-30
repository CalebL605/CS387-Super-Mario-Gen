#!/usr/bin/env bash
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

if ! command -v java >/dev/null 2>&1; then
    printf 'java was not found. Install JDK 25 or newer and add its bin directory to PATH.\n' >&2
    exit 1
fi

if [ ! -f out/levelGenerators/npclrf/eval/Evaluate.class ]; then
    printf 'Evaluation CLI not found. Run bash scripts/build.sh first.\n' >&2
    exit 1
fi

exec java -Djava.awt.headless=true -cp out levelGenerators.npclrf.eval.Evaluate "$@"
