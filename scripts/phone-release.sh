#!/usr/bin/env bash
# Build the sideload release APK of the current commit, sign it, install it on a phone over adb, launch it once
# and check for a crash. One command for every agent (terminal, Android Studio, cloud with a phone), so nobody
# needs the upload key, the missing `installRelease` task, or a Gradle call that outlives a tool's time limit.
#
#   bash scripts/phone-release.sh [--serial SERIAL] [--no-build] [--debug-too]
#
# Signing: if the upload key is configured (SCANPRO_KEYSTORE in ~/.gradle/gradle.properties or the environment,
# see scripts/setup-upload-key.sh) Gradle signs the APK and it is installed as is. Otherwise the APK is signed with
# the shared QA key in ${SCANPRO_QA_KEY_DIR:-~/ScanProQA} (throwaway.jks + .pw, created on first use, kept outside the
# repo). Every agent on this Mac uses that same QA key, so later installs update the app in place.
# The QA key is never written to gradle.properties: a Play bundle must never be signed with it.
#
# Never prints key paths or passwords. Never uninstalls or clears data: if the phone has com.scanpro.android signed
# with another key, it stops (PHONE_PASS.md stop rule 7) and leaves the decision to the owner.
#
# Exit codes: 0 installed, 2 build/sign failure, 3 stop rule 7 (signature mismatch), 4 device problem, 5 crash.
#
# Android Studio agents: the build takes longer than the IDE tool's 3-minute wait. Start it with
# run_shell_command(runInBackground = true) and poll with interact_shell(action = "wait"); the full Gradle log is in
# build/phone-release/gradle.log.
set -euo pipefail

SERIAL="${ANDROID_SERIAL:-}"
BUILD=1
DEBUG_TOO=0
while [ $# -gt 0 ]; do
    case "$1" in
        --serial) SERIAL="$2"; shift 2 ;;
        --no-build) BUILD=0; shift ;;
        --debug-too) DEBUG_TOO=1; shift ;;
        -h|--help) sed -n '2,22p' "$0"; exit 0 ;;
        *) echo "Unknown option: $1" >&2; exit 2 ;;
    esac
done

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
OUT="$ROOT/build/phone-release"
mkdir -p "$OUT"
PKG=com.scanpro.android

die() { echo "phone-release: $*" >&2; exit "${2:-2}"; }

# JDK: JAVA_HOME if it has java, else Android Studio's bundled one (see AGENTS.md).
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/java" ]; then
    JAVA_HOME=""
    for app in "Android Studio Preview 2" "Android Studio" "Android Studio Preview"; do
        h="/Applications/$app.app/Contents/jbr/Contents/Home"
        if [ -x "$h/bin/java" ]; then JAVA_HOME="$h"; break; fi
    done
    [ -n "$JAVA_HOME" ] || die "no JDK found; set JAVA_HOME"
fi
export JAVA_HOME

# SDK: ANDROID_HOME, else sdk.dir from local.properties (read, never printed), else the macOS default.
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then
    SDK="$(sed -n 's/^sdk\.dir=//p' local.properties | head -1)"
fi
[ -n "$SDK" ] || SDK="$HOME/Library/Android/sdk"
ADB="$SDK/platform-tools/adb"
[ -x "$ADB" ] || ADB="$(command -v adb || true)"
[ -x "$ADB" ] || die "adb not found"
BT="$(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V | tail -1)"
APKSIGNER="$BT/apksigner"
[ -x "$APKSIGNER" ] || die "apksigner not found in the SDK build-tools"

# Device.
if [ -z "$SERIAL" ]; then
    SERIAL="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1}' | head -1)"
fi
[ -n "$SERIAL" ] || die "no phone connected (adb devices)" 4
"$ADB" -s "$SERIAL" get-state >/dev/null 2>&1 || die "phone $SERIAL not ready (unauthorised or offline?)" 4
A=("$ADB" -s "$SERIAL")

SHA="$(git rev-parse --short=8 HEAD)"
[ -z "$(git status --porcelain --untracked-files=no)" ] || echo "phone-release: note: tracked files have uncommitted changes; the APK is built from the working tree, not exactly $SHA"

# Build.
if [ "$BUILD" = 1 ]; then
    echo "phone-release: building sideload release of $SHA (log: build/phone-release/gradle.log)"
    if ! ./gradlew -Pscanpro.sideload=true -Pscanpro.allFilesAccess=false -Pscanpro.allowMissingPolicy=true \
        :app:assembleRelease >"$OUT/gradle.log" 2>&1; then
        grep -E '^(FAILURE|\* What went wrong|e: |> )' "$OUT/gradle.log" | head -15 >&2
        die "Gradle build failed; see build/phone-release/gradle.log"
    fi
    grep -E '^BUILD (SUCCESSFUL|FAILED)' "$OUT/gradle.log" | tail -1
    echo "$SHA" >"$OUT/built-commit"
elif [ -f "$OUT/built-commit" ]; then
    SHA="$(cat "$OUT/built-commit")"
    echo "phone-release: --no-build: using the APK built earlier from $SHA"
fi

APK_DIR="$ROOT/app/build/outputs/apk/release"
SRC=""
for f in app-universal-release.apk app-universal-release-unsigned.apk; do
    if [ -f "$APK_DIR/$f" ]; then SRC="$APK_DIR/$f"; break; fi
done
[ -n "$SRC" ] || die "no universal release APK in app/build/outputs/apk/release (was it built with -Pscanpro.sideload=true?)"

# Sign. An APK Gradle signed with the upload key verifies already; anything else gets the shared QA key.
FINAL="$OUT/scanpro-$SHA-release.apk"
if [[ "$SRC" != *-unsigned.apk ]] && "$APKSIGNER" verify "$SRC" >/dev/null 2>&1; then
    cp "$SRC" "$FINAL"
    echo "phone-release: signed by Gradle with the configured upload key"
else
    KEYDIR="${SCANPRO_QA_KEY_DIR:-$HOME/ScanProQA}"
    KS="$KEYDIR/throwaway.jks"
    PW="$KEYDIR/.pw"
    if [ ! -f "$KS" ]; then
        echo "phone-release: creating the shared QA key (outside the repo)"
        mkdir -p "$KEYDIR"; chmod 700 "$KEYDIR"
        (umask 077; LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 24 >"$PW")
        "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -alias qa -keyalg RSA -keysize 3072 -validity 10000 \
            -dname "CN=ScanPro QA throwaway" -storepass:file "$PW" -keypass:file "$PW" >/dev/null 2>&1 \
            || die "keytool could not create the QA key"
    fi
    [ -f "$PW" ] || die "QA key found but its password file is missing in the QA key folder"
    # Key password = store password. Do not also pass --key-pass file:$PW: apksigner would read it from line 2.
    "$APKSIGNER" sign --ks "$KS" --ks-pass "file:$PW" --out "$FINAL" "$SRC" >/dev/null 2>&1 \
        || die "apksigner could not sign the APK with the QA key"
    rm -f "$FINAL.idsig"
    echo "phone-release: signed with the shared QA key (not for Play upload)"
fi
"$APKSIGNER" verify "$FINAL" >/dev/null 2>&1 || die "signed APK does not verify"
SIZE="$(stat -f %z "$FINAL" 2>/dev/null || stat -c %s "$FINAL")"

# Install. -r keeps the app's data; a key mismatch stops here (stop rule 7), never uninstall.
echo "phone-release: installing on $SERIAL"
if ! RES="$("${A[@]}" install -r "$FINAL" 2>&1)"; then
    case "$RES" in
        *INSTALL_FAILED_UPDATE_INCOMPATIBLE*|*signatures\ do\ not\ match*)
            echo "phone-release: STOP (PHONE_PASS.md stop rule 7): $PKG on the phone is signed with a different key." >&2
            echo "  Installing needs an uninstall, which deletes the app's data. Ask the owner; with their yes run:" >&2
            echo "  adb -s $SERIAL uninstall $PKG && bash scripts/phone-release.sh --no-build --serial $SERIAL" >&2
            exit 3 ;;
        *) echo "$RES" | tail -3 >&2; die "adb install failed" 4 ;;
    esac
fi

VER="$("${A[@]}" shell dumpsys package "$PKG" | grep -E -o 'versionCode=[0-9]+|versionName=[^ ]+' | head -2 | tr '\n' ' ')"

# Launch once and look for a crash in the next few seconds.
"${A[@]}" logcat -c >/dev/null 2>&1 || true
"${A[@]}" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
sleep 6
CRASH="$("${A[@]}" logcat -d -b crash 2>/dev/null | grep -c "$PKG" || true)"

if [ "$DEBUG_TOO" = 1 ]; then
    echo "phone-release: also installing the debug build (com.scanpro.android.debug)"
    ANDROID_SERIAL="$SERIAL" ./gradlew -Pscanpro.sideload=true -Pscanpro.allFilesAccess=false :app:installDebug \
        >"$OUT/gradle-debug.log" 2>&1 || die "installDebug failed; see build/phone-release/gradle-debug.log"
fi

echo "phone-release: commit $SHA | apk $(basename "$FINAL") $((SIZE / 1048576)) MB | $VER| installed on $SERIAL | crashes after launch: $CRASH"
[ "$CRASH" = 0 ] || { "${A[@]}" logcat -d -b crash | grep -A8 "$PKG" | head -20 >&2; exit 5; }
