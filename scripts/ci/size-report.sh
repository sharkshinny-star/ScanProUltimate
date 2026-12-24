#!/usr/bin/env bash
# Prints a Markdown table of the release outputs' sizes. It only reports: there is no size limit
# (owner decision, 2026-12-05). It fails only when there is no arm64 APK, because the build is then incomplete.
# Usage: scripts/ci/size-report.sh <apk-dir> <bundle-dir>
set -euo pipefail
APK_DIR=$1
BUNDLE_DIR=$2

mb() {
  local bytes
  bytes=$(wc -c < "$1" | tr -d ' ')
  awk -v b="$bytes" 'BEGIN { printf "%.1f", b / 1048576 }'
}

echo "### Release output sizes"
echo
echo "| Output | MB |"
echo "|---|---|"
for f in "$BUNDLE_DIR"/*.aab "$APK_DIR"/*.apk; do
  [ -f "$f" ] || continue
  echo "| $(basename "$f") | $(mb "$f") |"
done
echo

arm64=$(ls "$APK_DIR"/*arm64-v8a*.apk | head -1)
echo "arm64 APK: $(mb "$arm64") MB"
