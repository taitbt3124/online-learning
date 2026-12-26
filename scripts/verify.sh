#!/usr/bin/env bash
# Runs the API scripts in parallel against a running stack; each one creates its own users and courses.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 1
out=${REPORT_DIR:-build/e2e}
mkdir -p "$out"
names=(smoke business_cases extended_flow authz_cases)
pids=()
for name in "${names[@]}"; do python3 "scripts/$name.py" >"$out/$name.txt" 2>&1 & pids+=($!); done
failed=0
for i in "${!names[@]}"; do
  if wait "${pids[$i]}"; then echo "PASS ${names[$i]}: $(tail -n 1 "$out/${names[$i]}.txt")"
  else failed=1; echo "FAIL ${names[$i]}"; tail -n 15 "$out/${names[$i]}.txt"; fi
done
exit $failed
