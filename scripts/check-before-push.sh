#!/usr/bin/env bash
# Pre-push gates: unit suite, lint and (with --release) the release builds plus the R8 keep check.
# Usage: bash scripts/check-before-push.sh [--release] [--bench] [--allow-dirty]
#
# The gates must test exactly what will be pushed. On 2026-12-07 tests were pushed without the app code they test:
# they passed on the Mac only because that code was uncommitted there, and the pushed branch did not compile. So this
# script refuses to run while app code, tests or build files have uncommitted or untracked changes: commit first
# (locally), then run it, then push. --allow-dirty runs anyway and says the result does not cover the push.
# --bench also runs the scan-bench floors (scripts/scan-bench/check-floors.sh, about 2 minutes): the page filters and the
# page finder (synthetic scenes, plus the DocScanner val split when it is downloaded). Use it whenever imaging code changed.
# Output is kept short: Gradle runs quietly into a log, and only its last lines are shown when a step fails.

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

# JAVA_HOME: Android Studio's bundled JDK on the owner's Mac (see AGENTS.md); elsewhere the one already set.
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/java" ]; then
    JAVA_HOME=""
    for app in "Android Studio Preview 2" "Android Studio" "Android Studio Preview"; do
        h="/Applications/$app.app/Contents/jbr/Contents/Home"
        if [ -x "$h/bin/java" ]; then JAVA_HOME="$h"; break; fi
    done
fi
if [ -n "$JAVA_HOME" ]; then export JAVA_HOME; fi

RELEASE=0
BENCH=0
ALLOW_DIRTY=0
for arg in "$@"; do
    case "$arg" in
        --release|--full) RELEASE=1 ;;
        --bench) BENCH=1 ;;
        --allow-dirty) ALLOW_DIRTY=1 ;;
        *) echo "Unknown option: $arg (use --release, --bench, --allow-dirty)" >&2; exit 2 ;;
    esac
done

# Paths whose uncommitted state would make the gates test something other than the push.
CODE_PATHS=(app opencv translate baselineprofile macrobenchmark scripts/scan-bench build.gradle.kts settings.gradle.kts gradle.properties gradle)
DIRTY="$(git status --porcelain --untracked-files=all -- "${CODE_PATHS[@]}")"
if [ -n "$DIRTY" ]; then
    echo "Uncommitted or untracked changes in code or build files:" >&2
    echo "$DIRTY" | head -20 >&2
    if [ "$ALLOW_DIRTY" = 1 ]; then
        echo "WARNING: --allow-dirty: these results do NOT cover what a push would send." >&2
    else
        echo "STOP: commit them (or, for Android Studio's own build.gradle.kts or gradle-wrapper edits, revert them:" >&2
        echo "see AGENTS.md), then run this again. A push must contain everything the tests need." >&2
        exit 1
    fi
fi

LOG="$(mktemp -t scanpro-check.XXXXXX)"
trap 'rm -f "$LOG"' EXIT

step() {
    local label="$1"; shift
    echo "==> $label"
    if ! "$@" >"$LOG" 2>&1; then
        echo "FAILED: $label. Last lines of the log:" >&2
        grep -v -E '^Picked up ' "$LOG" | tail -40 >&2
        exit 1
    fi
}

GRADLE=(./gradlew -q --console=plain -Dorg.gradle.jvmargs=-Xmx4g --no-build-cache --max-workers=2)

step "Unit tests (:app:testDebugUnitTest)" "${GRADLE[@]}" -Pscanpro.testHeap=4g :app:testDebugUnitTest
# Totals from the JUnit reports, so the record can say how many ran.
python3 -I - <<'EOF' || true
import glob, xml.etree.ElementTree as ET
t = f = e = s = 0
for p in glob.glob("app/build/test-results/testDebugUnitTest/*.xml"):
    r = ET.parse(p).getroot()
    t += int(r.get("tests", 0)); f += int(r.get("failures", 0)); e += int(r.get("errors", 0)); s += int(r.get("skipped", 0))
print(f"    {t} run, {f + e} failed, {s} skipped")
EOF

step "Lint (:app:lintDebug)" "${GRADLE[@]}" :app:lintDebug
# Source audit: strings, manifest permissions, every tool reachable by search (R310). No Gradle needed.
step "Source audit (scanpro-quality-audit.py)" python3 -I scripts/ci/scanpro-quality-audit.py

if [ "$BENCH" = 1 ]; then
    step "Scan-bench floors (filters, page finder)" bash scripts/scan-bench/check-floors.sh
fi

if [ "$RELEASE" = 1 ]; then
    # Two separate builds: the sideload switch changes the build, so the Play bundle must not be made with it.
    # The bundle goes last, so the R8 keep check reads the Play bundle's mapping.
    step "Sideload APKs (assembleRelease)" "${GRADLE[@]}" -Pscanpro.sideload=true :app:assembleRelease
    step "Play bundle (bundleRelease, test bundle: privacy policy check waived)" "${GRADLE[@]}" \
        -Pscanpro.allowMissingPolicy=true :app:bundleRelease
    step "R8 keep check" python3 -I scripts/ci/r8-keep-check.py
fi

echo "SUCCESS: all pre-push checks passed on commit $(git rev-parse --short HEAD)$([ -n "$DIRTY" ] && echo ' plus uncommitted changes (not what a push sends)')."
