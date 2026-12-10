#!/usr/bin/env bash
# 16 KB page-size check for the Play bundle (docs/OEM_COMPATIBILITY.md row 9): splits the .aab into the APKs Play
# would install, as bundletool does, and runs check-16kb-alignment.sh on every 64-bit split (base and feature modules,
# every SDK variant). The sideload APKs are checked directly with check-16kb-alignment.sh.
# Usage: BUNDLETOOL_JAR=/path/to/bundletool-all.jar bash scripts/ci/check-16kb-bundle.sh [app/build/outputs/bundle/release/app-release.aab]
# bundletool-all is Google's release jar (github.com/google/bundletool/releases); the copy in the Gradle cache is the
# library build and does not run on its own. Needs ANDROID_HOME (zipalign), readelf and java.
set -euo pipefail
AAB="${1:-app/build/outputs/bundle/release/app-release.aab}"
JAR="${BUNDLETOOL_JAR:-}"
if [ -z "$JAR" ] || [ ! -f "$JAR" ]; then echo "Set BUNDLETOOL_JAR to bundletool-all-<version>.jar" >&2; exit 2; fi
if [ ! -f "$AAB" ]; then echo "No bundle at $AAB (run :app:bundleRelease first)" >&2; exit 2; fi
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
java -jar "$JAR" build-apks --bundle="$AAB" --output="$WORK/app.apks" >/dev/null 2>&1
unzip -q "$WORK/app.apks" -d "$WORK/apks"
total=0; bad=0; failed=0; checked=0
for apk in "$WORK"/apks/splits/*arm64_v8a*.apk "$WORK"/apks/splits/*x86_64*.apk; do
    [ -f "$apk" ] || continue
    checked=$((checked + 1))
    if out="$(bash "$HERE/check-16kb-alignment.sh" "$apk" 2>&1)"; then status=OK; else status=FAILED; failed=$((failed + 1)); fi
    n=$(printf '%s\n' "$out" | sed -n 's/.*checked: \([0-9]*\).*/\1/p' | tail -1)
    m=$(printf '%s\n' "$out" | sed -n 's/.*misaligned: \([0-9]*\).*/\1/p' | tail -1)
    echo "$(basename "$apk"): libraries ${n:-0}, misaligned ${m:-?}, $status"
    total=$((total + ${n:-0})); bad=$((bad + ${m:-0}))
done
if [ "$checked" = 0 ]; then echo "No 64-bit split APKs found: nothing was checked" >&2; exit 1; fi
echo "Bundle: $checked split APKs, $total 64-bit libraries, $bad misaligned, $failed failed"
[ "$failed" = 0 ]
