#!/usr/bin/env bash
# Scan-bench floors (P2-7): the page-filter bench ("enhance", about a minute, desktop JVM, no phone) must give the same
# numbers as the committed baseline, so a change to the filters cannot make a bench scene worse unnoticed.
# Usage: bash scripts/scan-bench/check-floors.sh [--update]
#   (no flag)  run the bench and compare with results/floors-enhance.txt; exit 1 on any difference
#   --update   run the bench and replace the baseline (only after a change you meant, recorded in AUDIT_FINDINGS.md)
# Timing lines, "Picked up" lines and the DocScanner section (it needs the downloaded dataset, which not every machine
# has) are left out of the comparison. Scanner (page finder) floors are not covered: that bench takes much longer.
set -euo pipefail
cd "$(dirname "$0")"
MODES=(enhance stage2 marks)   # the page filters, the glare and show-through scenes, marks on the page (about 1.5 minutes together)
RAW="$(mktemp)"; NOW="$(mktemp)"; trap 'rm -f "$RAW" "$NOW"' EXIT
bad=0
for mode in "${MODES[@]}"; do
  BASE="results/floors-$mode.txt"
  gradle -q run --args="$mode" >"$RAW" 2>&1 || { echo "FAILED: the $mode bench did not run. Last lines:" >&2; tail -20 "$RAW" >&2; exit 1; }
  awk '/^DocScanner dev split/{exit} {print}' "$RAW" | grep -v -i -E '^Picked up| ms|time|seconds' >"$NOW"
  if [ "${1:-}" = "--update" ]; then cp "$NOW" "$BASE"; echo "Baseline updated: $BASE ($(wc -l <"$BASE") lines)"; continue; fi
  [ -f "$BASE" ] || { echo "No baseline at $BASE: run with --update first." >&2; exit 1; }
  if diff -u "$BASE" "$NOW" >/dev/null; then echo "Scan-bench floors, $mode: unchanged ($(wc -l <"$BASE") lines compared)."; else
    echo "Scan-bench floors, $mode: CHANGED (baseline -> now):" >&2; diff -u "$BASE" "$NOW" | head -30 >&2; bad=1
  fi
done
exit $bad
