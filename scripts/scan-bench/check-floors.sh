#!/usr/bin/env bash
# Scan-bench floors (P2-7): the page-filter bench ("enhance", about a minute, desktop JVM, no phone) must give the same
# numbers as the committed baseline, so a change to the filters cannot make a bench scene worse unnoticed.
# Usage: bash scripts/scan-bench/check-floors.sh [--update]
#   (no flag)  run the bench and compare with results/floors-enhance.txt; exit 1 on any difference
#   --update   run the bench and replace the baseline (only after a change you meant, recorded in AUDIT_FINDINGS.md)
# Timing lines, "Picked up" lines and the DocScanner section (it needs the downloaded dataset, which not every machine
# has) are left out of the comparison.
# Then the page-finder floors (P2-7, about 35 seconds): "extra noml hard fold" must keep every page, card and hard scene and crop
# no no-page scene, and the DocScanner val split (only when datasets/docscanner/ is downloaded; skipped with a note if not)
# must find at least as many pages, and as many under 2% error, as on 2026-12-10. These floors are fixed numbers below:
# --update does not change them; raise them by hand when the finder gets better, lower them only with a reason in
# AUDIT_FINDINGS.md.
set -euo pipefail
cd "$(dirname "$0")"
MODES=(enhance stage2 marks)   # the page filters, the glare and show-through scenes, marks on the page (about 1.5 minutes together)
# Naturalness on real photos (2026-12-16: ink level, stroke weight, grain, clipping, edge hardness, ink colour, Enhance off
# and on): only where the DocScanner photos are downloaded, as its numbers come from them (about a minute more).
[ -d datasets/docscanner/dev ] && MODES+=(natural)
RAW="$(mktemp)"; NOW="$(mktemp)"; trap 'rm -f "$RAW" "$NOW"' EXIT
bad=0
for mode in "${MODES[@]}"; do
  BASE="results/floors-$mode.txt"
  gradle -q run --args="$mode" >"$RAW" 2>&1 || { echo "FAILED: the $mode bench did not run. Last lines:" >&2; tail -20 "$RAW" >&2; exit 1; }
  # Without the parts that say which photos this machine has: a baseline must read the same with and without them.
  awk '/^DocScanner dev split/{exit} /^== fires on real photos/{exit} {print}' "$RAW" | grep -v -i -E '^Picked up| ms|time|seconds|^DocScanner dev: skipped' >"$NOW"
  if [ "${1:-}" = "--update" ]; then cp "$NOW" "$BASE"; echo "Baseline updated: $BASE ($(wc -l <"$BASE") lines)"; continue; fi
  [ -f "$BASE" ] || { echo "No baseline at $BASE: run with --update first." >&2; exit 1; }
  if diff -u "$BASE" "$NOW" >/dev/null; then echo "Scan-bench floors, $mode: unchanged ($(wc -l <"$BASE") lines compared)."; else
    echo "Scan-bench floors, $mode: CHANGED (baseline -> now):" >&2; { diff -u "$BASE" "$NOW" || true; } | head -30 >&2 || true; bad=1
  fi
done
[ "${1:-}" = "--update" ] && exit 0

# Page-finder floors. Each entry: the start of a summary line | text that line must contain.
FINDER_FLOORS=(
  "post-capture gate|pages cropped 50/50"
  "post-capture gate|cards cropped 9/9"
  "post-capture gate|no-page scenes cropped 0/12"
  "card cases (grey-only):|under 2% err: 9/9"
  "hard cases (T72):|under 2% err: 12/12"
  "extra:|under 2% err: 21/21"
  # The book-fold cut of Document mode (F818): flat pages with a rule, columns, a table, a crease or a second sheet stay
  # whole, open books are cut at the fold, and the fold finder alone agrees on every scene.
  "book fold scenes (BookFoldCut):|must not be cut, whole (under 2% err): 13/13 (finder alone, no cut: 13/13)"
  "book fold scenes (BookFoldCut):|must be cut at the fold (under 2% err): 4/4 (finder alone: 4/4)"
)
DOCSCANNER_FOUND_MIN=112      # of 112 val photos with an outline (F552: 111 with the tint source; F549: 110 -> 109, D14-S4: a tighter correct outline of 10.6% of the frame is refused by the 12% area gate)
DOCSCANNER_UNDER2_MIN=107     # of 112 with under 2% corner error (F818: 101 -> 107, the six open-textbook photos D21 and D22 cut at the fold)
gradle -q run --args="extra noml hard fold" >"$RAW" 2>&1 || { echo "FAILED: the page-finder bench did not run. Last lines:" >&2; tail -20 "$RAW" >&2; exit 1; }
# True only for a non-empty run of digits, so an empty or garbled count is a floor breach, not a pass (R240).
is_int() { case "${1:-}" in ''|*[!0-9]*) return 1 ;; *) return 0 ;; esac; }
fbad=0
for entry in "${FINDER_FLOORS[@]}"; do
  start="${entry%%|*}"; want="${entry#*|}"
  line="$(grep -F -- "$start" "$RAW" | grep -v '^[a-z]_' | head -1 || true)"
  case "$line" in *"$want"*) ;; *) echo "Page-finder floor broken: wanted \"$want\" in the \"$start\" line, got: ${line:-no such line}" >&2; fbad=1 ;; esac
done
[ "$fbad" = 0 ] && echo "Page-finder floors, extra noml hard fold: kept (${#FINDER_FLOORS[@]} gates)." || bad=1
if [ -n "$(ls -A datasets/docscanner/dev 2>/dev/null)" ]; then
  gradle -q run --args="docscanner split=val" >"$RAW" 2>&1 || { echo "FAILED: the DocScanner val bench did not run. Last lines:" >&2; tail -20 "$RAW" >&2; exit 1; }
  # The "all" row: all | n | found/n | err% med | err% mean | under 2%/n | ...
  read -r found under2 < <(awk -F'|' '$1 ~ /^all +$/ {split($3,a,"/"); split($6,b,"/"); gsub(/ /,"",a[1]); gsub(/ /,"",b[1]); print a[1], b[1]; exit}' "$RAW") || true
  if [ -z "${found:-}" ]; then echo "Page-finder floor broken: no \"all\" row in the DocScanner val output." >&2; bad=1
  elif ! is_int "$found" || ! is_int "${under2:-}"; then
    echo "Page-finder floor broken: could not read the DocScanner val counts (found \"$found\", under 2% err \"${under2:-}\"); expected whole numbers." >&2; bad=1
  elif [ "$found" -lt "$DOCSCANNER_FOUND_MIN" ] || [ "$under2" -lt "$DOCSCANNER_UNDER2_MIN" ]; then
    echo "Page-finder floor broken: DocScanner val found $found (floor $DOCSCANNER_FOUND_MIN), under 2% err $under2 (floor $DOCSCANNER_UNDER2_MIN)." >&2; bad=1
  else echo "Page-finder floors, DocScanner val: kept (found $found/112, under 2% err $under2/112)."; fi
else
  echo "Page-finder floors, DocScanner val: skipped (dataset not downloaded; python3 -I fetch-docscanner.py fetches it)."
fi
# F549: SmartDoc 2015 dev split (639 frames, CC BY 4.0, bench only; python3 -I fetch-smartdoc.py). Floors are the 2026-12-13 result (F621: found 584, within 2 % 565).
SMARTDOC_FOUND_MIN=584
SMARTDOC_UNDER2_MIN=565
if [ -f datasets/smartdoc2015/truth.csv ]; then
  gradle -q run --args="smartdoc split=dev" >"$RAW" 2>&1 || { echo "FAILED: the SmartDoc dev bench did not run. Last lines:" >&2; tail -20 "$RAW" >&2; exit 1; }
  read -r found under2 < <(awk -F'|' '$1 ~ /^all +$/ {split($3,a,"/"); split($6,b,"/"); gsub(/ /,"",a[1]); gsub(/ /,"",b[1]); print a[1], b[1]; exit}' "$RAW") || true
  if [ -z "${found:-}" ]; then echo "Page-finder floor broken: no \"all\" row in the SmartDoc dev output." >&2; bad=1
  elif ! is_int "$found" || ! is_int "${under2:-}"; then
    echo "Page-finder floor broken: could not read the SmartDoc dev counts (found \"$found\", under 2% err \"${under2:-}\"); expected whole numbers." >&2; bad=1
  elif [ "$found" -lt "$SMARTDOC_FOUND_MIN" ] || [ "$under2" -lt "$SMARTDOC_UNDER2_MIN" ]; then
    echo "Page-finder floor broken: SmartDoc dev found $found (floor $SMARTDOC_FOUND_MIN), under 2% err $under2 (floor $SMARTDOC_UNDER2_MIN)." >&2; bad=1
  else echo "Page-finder floors, SmartDoc dev: kept (found $found/639, under 2% err $under2/639)."; fi
else
  echo "Page-finder floors, SmartDoc dev: skipped (dataset not downloaded; python3 -I fetch-smartdoc.py fetches it)."
fi
exit $bad
