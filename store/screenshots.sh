#!/bin/bash
# Takes the 8 Play screenshots from the RELEASE build on a phone connected over adb (macOS host, like driver.sh).
# Usage (repo root): store/screenshots.sh <locale>      locale: en hi kn ml ta te
# Not published or uploaded anywhere: PNGs go to ~/ScanProStoreShots/<locale>/ for the owner to review.
# Semi-automatic on purpose: labels differ per language, so for each shot the script tells you what to show, then
# captures it with driver.sh `ss`. Needs Android 13+ for the per-app language command; otherwise set the phone's language.
set -eu
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DRV="$ROOT/.claude/skills/run-scanproultimate/driver.sh"
LOC="${1:?usage: store/screenshots.sh <en|hi|kn|ml|ta|te>}"
case "$LOC" in en|hi|kn|ml|ta|te) ;; *) echo "unknown locale $LOC" >&2; exit 2;; esac
export PKG=com.scanpro.android          # the release build, not com.scanpro.android.debug
DEST="$HOME/ScanProStoreShots/$LOC"; mkdir -p "$DEST"
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools"

adb shell cmd locale set-app-locales "$PKG" --locales "$LOC" >/dev/null 2>&1 \
  || echo "note: could not set the app language; set the phone to '$LOC' by hand"
adb shell settings put global sysui_demo_allowed 1 >/dev/null 2>&1 || true
# Clean status bar (demo mode): 12:00, full battery and signal, no notifications.
adb shell am broadcast -a com.android.systemui.demo -e command enter >/dev/null 2>&1 || true
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1200 >/dev/null 2>&1 || true
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false >/dev/null 2>&1 || true
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false >/dev/null 2>&1 || true
"$DRV" launch 5

SHOTS=(
 "01-scan|Camera with the live page outline on a real paper page, steady, ready to capture"
 "02-crop|Manual crop screen with the loupe on a page corner"
 "03-filters|The same page with a filter applied, before and after if shown"
 "04-search|Library with a full-text search result inside a scanned page"
 "05-tools|The PDF tools grid (merge, split, compress, protect, sign)"
 "06-private|Settings privacy card: no account, documents stay on your phone"
 "07-folders|Library with folders, tags and a locked folder"
 "08-language|Home or Settings in this language, showing the language list"
)
for s in "${SHOTS[@]}"; do
  name="${s%%|*}"; what="${s#*|}"
  read -r -p "[$LOC] Show: $what. Press Enter to capture $name (Ctrl-C to stop) " _
  f="$("$DRV" ss "$LOC-$name")"; mv "$f" "$DEST/$name.png"; echo "saved $DEST/$name.png"
done
adb shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null 2>&1 || true
echo "Done: $(ls "$DEST" | wc -l) files in $DEST. Use sample pages only: no real names, numbers or faces."
