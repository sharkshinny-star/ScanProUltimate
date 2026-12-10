#!/usr/bin/env bash
# OEM smoke test (docs/OEM_COMPATIBILITY.md, order of work step 3): the parts of the phone smoke test that adb can do
# on its own, on any brand, recorded so the matrix row can be filled in. Run it on the owner's Mac with a Samsung or
# Xiaomi/Redmi phone connected (or any other brand in the matrix).
#
#   bash scripts/oem-smoke.sh [--serial SERIAL] [--install] [--package com.scanpro.android.debug]
#
# --install   first builds and installs the release build with scripts/phone-release.sh (same signing rules).
# Without it, the app already on the phone is tested.
#
# What it does, each step followed by a crash/ANR check and a screenshot in build/oem-smoke/<model>-<serial>/:
#   A  device facts: brand, skin version, Android, page size, memory, standby bucket, background restriction
#   B  cold start x3 (force-stop, then am start -W), median TotalTime
#   C  "Open with": a one-page PDF pushed to Download is opened with ACTION_VIEW through its MediaStore address
#   D  "Share to": a photo sent with ACTION_SEND (it should open the scan review, F482)
#   E  rotation to landscape and back on Home
#   F  dark theme on and off; the largest font size
#   G  Home key, 20 seconds in the background, back again (the process should survive or restore cleanly)
# It never uninstalls, never clears app data and never taps inside the app. Phone settings it changes (rotation,
# font size, dark theme) are put back on exit, even on Ctrl-C. The two test files it pushes to Download are removed.
# Steps a script cannot judge (camera, scan, tools) stay NOT RUN in the result: do them by hand from
# docs/PHONE_SMOKE_TEST.md and fill them in. The screenshots of C and D must be looked at: the script can only say
# the app did not crash, not that the right screen opened.
#
# Exit codes: 0 no crash or ANR seen, 4 device problem, 5 a crash or ANR was seen.
set -uo pipefail

SERIAL="${ANDROID_SERIAL:-}"
PKG=com.scanpro.android
INSTALL=0
while [ $# -gt 0 ]; do
    case "$1" in
        --serial) SERIAL="$2"; shift 2 ;;
        --package) PKG="$2"; shift 2 ;;
        --install) INSTALL=1; shift ;;
        -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
        *) echo "Unknown option: $1" >&2; exit 4 ;;
    esac
done

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
die() { echo "oem-smoke: $1" >&2; exit "${2:-4}"; }

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then SDK="$(sed -n 's/^sdk\.dir=//p' local.properties | head -1)"; fi
[ -n "$SDK" ] || SDK="$HOME/Library/Android/sdk"
ADB="${OEM_SMOKE_ADB:-$SDK/platform-tools/adb}"
[ -x "$ADB" ] || ADB="$(command -v adb || true)"
[ -n "$ADB" ] && [ -x "$ADB" ] || die "adb not found"
[ -n "$SERIAL" ] || SERIAL="$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1}' | head -1)"
[ -n "$SERIAL" ] || die "no phone connected (adb devices)"
A=("$ADB" -s "$SERIAL")
sh_() { "${A[@]}" shell "$@" 2>/dev/null | tr -d '\r'; }

if [ "$INSTALL" = 1 ]; then
    bash scripts/phone-release.sh --serial "$SERIAL" || die "phone-release.sh failed (exit $?)" "$?"
fi
sh_ pm path "$PKG" | grep -q package: || die "$PKG is not installed on $SERIAL (use --install)"
COMP="$(sh_ cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$PKG" | tail -1)"
case "$COMP" in */*) ;; *) COMP="$PKG/com.example.scanpro.MainActivity" ;; esac

MODEL="$(sh_ getprop ro.product.model)"
OUT="$ROOT/build/oem-smoke/$(printf '%s' "${MODEL:-phone}-$SERIAL" | tr -c 'A-Za-z0-9._-' '_')"
mkdir -p "$OUT"
LOG="$OUT/result.md"
SHOT=0
FAILS=0
RESULTS=()

# Settings to put back.
OLD_ACC="$(sh_ settings get system accelerometer_rotation)"
OLD_ROT="$(sh_ settings get system user_rotation)"
OLD_FONT="$(sh_ settings get system font_scale)"
OLD_NIGHT="$(sh_ cmd uimode night | sed -n 's/.*: //p')"
PDF_DEV=/sdcard/Download/scanpro-oem-smoke.pdf
IMG_DEV=/sdcard/Download/scanpro-oem-smoke.png
restore() {
    [ "$OLD_ACC" = null ] || [ -z "$OLD_ACC" ] || sh_ settings put system accelerometer_rotation "$OLD_ACC" >/dev/null
    [ "$OLD_ROT" = null ] || [ -z "$OLD_ROT" ] || sh_ settings put system user_rotation "$OLD_ROT" >/dev/null
    if [ "$OLD_FONT" = null ] || [ -z "$OLD_FONT" ]; then sh_ settings put system font_scale 1.0 >/dev/null
    else sh_ settings put system font_scale "$OLD_FONT" >/dev/null; fi
    case "$OLD_NIGHT" in yes|no|auto) sh_ cmd uimode night "$OLD_NIGHT" >/dev/null ;; esac
    sh_ rm -f "$PDF_DEV" "$IMG_DEV" >/dev/null
}
trap restore EXIT

shot() { SHOT=$((SHOT + 1)); "${A[@]}" exec-out screencap -p >"$OUT/$(printf '%02d' "$SHOT")-$1.png" 2>/dev/null || true; }
# Crash or ANR for the package since the last clear; then clear again.
check() {
    local name="$1" note="${2:-}" crash anr
    sleep "${OEM_SMOKE_WAIT:-${3:-3}}"
    crash="$("${A[@]}" logcat -d -b crash 2>/dev/null | grep -c "$PKG" || true)"
    anr="$("${A[@]}" logcat -d 2>/dev/null | grep -c "ANR in $PKG" || true)"
    shot "$name"
    if [ "${crash:-0}" != 0 ] || [ "${anr:-0}" != 0 ]; then
        FAILS=$((FAILS + 1))
        RESULTS+=("| $name | FAIL | crash lines $crash, ANR $anr; see crash-$name.txt |")
        { "${A[@]}" logcat -d -b crash; "${A[@]}" logcat -d | grep -A6 "ANR in $PKG"; } >"$OUT/crash-$name.txt" 2>/dev/null
    else
        RESULTS+=("| $name | no crash | $note |")
    fi
    "${A[@]}" logcat -c >/dev/null 2>&1 || true
}
launch() { sh_ am start -W -n "$COMP" "$@"; }

# A: device facts.
SDKV="$(sh_ getprop ro.build.version.sdk)"
SKIN="$(sh_ getprop ro.build.version.oneui)$(sh_ getprop ro.miui.ui.version.name)$(sh_ getprop ro.mi.os.version.name)$(sh_ getprop ro.build.version.opporom)$(sh_ getprop ro.vivo.os.version)"
FACTS="$(sh_ getprop ro.product.manufacturer) $MODEL, Android $(sh_ getprop ro.build.version.release) (SDK $SDKV)"
FACTS="$FACTS, skin ${SKIN:-unknown}, page size $(sh_ getconf PAGE_SIZE), memory $(sh_ cat /proc/meminfo | awk '/MemTotal/ {printf "%.1f GB", $2/1048576}')"
BUCKET="$(sh_ am get-standby-bucket "$PKG")"
BG="$(sh_ cmd appops get "$PKG" RUN_ANY_IN_BACKGROUND | head -1)"
VER="$(sh_ dumpsys package "$PKG" | grep -E -o 'versionName=[^ ]+' | head -1)"
"${A[@]}" logcat -c >/dev/null 2>&1 || true

# B: cold start.
TIMES=()
for _ in 1 2 3; do
    sh_ am force-stop "$PKG" >/dev/null; sleep 1
    T="$(launch | sed -n 's/^TotalTime: //p')"
    TIMES+=("${T:-?}")
    sleep 2
done
MED="$(printf '%s\n' "${TIMES[@]}" | grep -E '^[0-9]+$' | sort -n | sed -n 2p)"
check B-cold-start "TotalTime ${TIMES[*]} ms (median ${MED:-?} ms)"

# C: open a PDF from another app. A one-page PDF built here, so nothing from the repo or the phone is needed.
TMPD="$(mktemp -d)"
printf '%s\n' '%PDF-1.4' '1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj' '2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj' \
    '3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]>>endobj' 'trailer<</Root 1 0 R>>' '%%EOF' >"$TMPD/s.pdf"
cp "$ROOT/app/src/test/resources/golden/color.png" "$TMPD/s.png" 2>/dev/null || printf 'x' >"$TMPD/s.png"
"${A[@]}" push "$TMPD/s.pdf" "$PDF_DEV" >/dev/null 2>&1
"${A[@]}" push "$TMPD/s.png" "$IMG_DEV" >/dev/null 2>&1
rm -rf "$TMPD"
media_uri() {   # MediaStore address of a file in Download, after asking the scanner to index it
    sh_ am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$1" >/dev/null
    sleep 2
    local id
    id="$(sh_ content query --uri content://media/external/file --projection _id \
        --where "_display_name=\'${1##*/}\'" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -1)"
    [ -n "$id" ] && echo "content://media/external/file/$id"
}
PDF_URI="$(media_uri "$PDF_DEV")"
if [ -n "$PDF_URI" ]; then
    sh_ am force-stop "$PKG" >/dev/null
    launch -a android.intent.action.VIEW -t application/pdf -d "$PDF_URI" --grant-read-uri-permission >/dev/null
    check C-open-with-pdf "look at the screenshot: the PDF viewer alone (F481), one blank page" 4
    sh_ input keyevent KEYCODE_BACK >/dev/null; sleep 1
    RESULTS+=("| C-back | $(sh_ dumpsys activity activities | grep -q "topResumedActivity.*$PKG" && echo 'app still open' || echo 'app closed') | Back from the viewer should close it and return here |")
else
    RESULTS+=("| C-open-with-pdf | NOT RUN | the phone did not index the test PDF; open Download/scanpro-oem-smoke.pdf with ScanPro by hand |")
fi

# D: share a photo.
IMG_URI="$(media_uri "$IMG_DEV")"
if [ -n "$IMG_URI" ]; then
    sh_ am force-stop "$PKG" >/dev/null
    launch -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM "$IMG_URI" \
        --grant-read-uri-permission >/dev/null
    check D-share-photo "look at the screenshot: the scan review of the photo (F482), not Home" 5
    sh_ input keyevent KEYCODE_BACK >/dev/null; sleep 1
else
    RESULTS+=("| D-share-photo | NOT RUN | the phone did not index the test photo; share one from Gallery by hand |")
fi

# E: rotation on Home.
sh_ am force-stop "$PKG" >/dev/null; launch >/dev/null; sleep 2
sh_ settings put system accelerometer_rotation 0 >/dev/null
sh_ settings put system user_rotation 1 >/dev/null
check E-landscape "layout not broken, nothing under the camera hole"
sh_ settings put system user_rotation 0 >/dev/null
check E-portrait-again "same screen as before rotating"

# F: dark theme and the largest font.
sh_ cmd uimode night yes >/dev/null
check F-dark "text readable"
sh_ cmd uimode night no >/dev/null
BIG=1.3; [ "${SDKV:-0}" -ge 34 ] 2>/dev/null && BIG=2.0
sh_ settings put system font_scale "$BIG" >/dev/null
check F-font-$BIG "no clipped or overlapping text on Home"
if [ "$OLD_FONT" = null ] || [ -z "$OLD_FONT" ]; then sh_ settings put system font_scale 1.0 >/dev/null
else sh_ settings put system font_scale "$OLD_FONT" >/dev/null; fi

# G: background and return (row 3, the short version; the long-job test stays manual).
sh_ input keyevent KEYCODE_HOME >/dev/null
sleep 20
ALIVE="$(sh_ pidof "$PKG")"
launch >/dev/null
if [ -n "$ALIVE" ]; then STATE=alive; else STATE="killed (the app must come back on Home without losing anything)"; fi
check G-background-20s "process after 20 s in the background: $STATE"

{
    echo "# OEM smoke test: $FACTS"
    echo
    echo "$(date '+%Y-%m-%d %H:%M') · $PKG $VER · standby bucket ${BUCKET:-?} · ${BG:-RUN_ANY_IN_BACKGROUND: ?}"
    echo
    echo "| Step | Result | Note |"
    echo "|---|---|---|"
    printf '%s\n' "${RESULTS[@]}"
    echo
    echo "Not run by the script (do by hand from docs/PHONE_SMOKE_TEST.md and add PASS or FAIL): camera and auto-capture,"
    echo "filters, save and reopen, export and share to WhatsApp, Gmail and the brand's Files app, text recognition,"
    echo "Merge/Split/Compress/Protect, a long merge with the screen locked, app lock with fingerprint and face."
} >"$LOG"

echo "oem-smoke: $FACTS"
echo "oem-smoke: cold start ${TIMES[*]} ms; crashes/ANRs: $FAILS; result and screenshots in ${OUT#$ROOT/}"
[ "$FAILS" = 0 ] || exit 5
