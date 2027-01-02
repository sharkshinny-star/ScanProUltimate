#!/bin/bash
# Switches the camera-first new look on (docs/NEW_LOOK.md). The change to the shipped files is kept ready in
# app/src/newlook/switch-on.patch; nothing in the shipped app refers to the new look until this is run.
#
#   bash scripts/newlook-switch-on.sh --check   says whether the change still applies; run it after editing
#                                               navigation/ScanProNavHost.kt, app/build.gradle.kts or gradle.properties
#   bash scripts/newlook-switch-on.sh           applies it; then run the whole suite, lint and the release build
set -e
cd "$(dirname "$0")/.."
PATCH=app/src/newlook/switch-on.patch
if [ "$1" = "--check" ]; then
    git apply --check "$PATCH"
    echo "The switch-on change still applies."
    exit 0
fi
git apply --3way "$PATCH"
echo "The new look is switched on: Home shows the camera-first screen (scanpro.newLook=true in gradle.properties)."
echo "Before pushing: the whole unit suite, lint, the release build, and the phone check R455."
echo "To build with today's Home again: set scanpro.newLook=false in gradle.properties."
