#!/usr/bin/env bash
# Safety net check script before push: runs unit test suite, lint, and optionally release build checks.
# Usage: bash scripts/check-before-push.sh [--release] [--full]

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

# Set JAVA_HOME if needed
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/java" ]; then
    JAVA_HOME=""
    for app in "Android Studio Preview 2" "Android Studio" "Android Studio Preview"; do
        h="/Applications/$app.app/Contents/jbr/Contents/Home"
        if [ -x "$h/bin/java" ]; then JAVA_HOME="$h"; break; fi
    done
fi
if [ -n "$JAVA_HOME" ]; then export JAVA_HOME; fi

FULL_RELEASE=0
for arg in "$@"; do
    case "$arg" in
        --release|--full) FULL_RELEASE=1 ;;
    esac
done

echo "==> 1/2: Running unit tests..."
if ! ./gradlew -Dorg.gradle.jvmargs=-Xmx4g -Pscanpro.testHeap=4g --no-build-cache --max-workers=2 :app:testDebugUnitTest; then
    echo "FAILED: Unit tests failed" >&2
    exit 1
fi

echo "==> 2/2: Running lint..."
if ! ./gradlew :app:lintDebug; then
    echo "FAILED: Lint failed" >&2
    exit 1
fi

if [ "$FULL_RELEASE" = 1 ]; then
    echo "==> 3/3: Running release build check..."
    if ! ./gradlew -Pscanpro.sideload=true -Pscanpro.allFilesAccess=false -Pscanpro.allowMissingPolicy=true :app:assembleRelease :app:bundleRelease; then
        echo "FAILED: Release build failed" >&2
        exit 1
    fi
    if [ -f "scripts/ci/r8-keep-check.py" ]; then
        python3 scripts/ci/r8-keep-check.py || exit 1
    fi
fi

echo "SUCCESS: All pre-push checks passed!"
exit 0
