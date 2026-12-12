#!/usr/bin/env bash
# 16 KB page-size check (P2-11 row 9, docs/OEM_COMPATIBILITY.md): every 64-bit native library in an APK must have its
# ELF LOAD segments aligned to at least 16 KB, and the APK's uncompressed .so entries must sit on 16 KB boundaries.
# Usage: bash scripts/ci/check-16kb-alignment.sh path/to.apk   (needs readelf and the SDK's zipalign)
# For a bundle, check one of the split APKs bundletool makes from it. 32-bit libraries (armeabi-v7a) are not checked:
# 16 KB pages apply to 64-bit devices only.
set -euo pipefail
APK="${1:?usage: $0 path/to.apk}"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] && [ -f local.properties ]; then SDK="$(sed -n 's/^sdk.dir=//p' local.properties)"; fi
ZIPALIGN="$(ls -d "$SDK"/build-tools/*/zipalign 2>/dev/null | sort -V | tail -1 || true)"
WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
unzip -q -o "$APK" 'lib/arm64-v8a/*' 'lib/x86_64/*' -d "$WORK" 2>/dev/null || true
bad=0; n=0
for so in "$WORK"/lib/*/*.so; do
  [ -e "$so" ] || continue
  n=$((n + 1))
  # Smallest LOAD alignment of the library, in bytes.
  min=$(for a in $(readelf -lW "$so" | awk '/LOAD/{print $NF}'); do printf '%d\n' "$a"; done | sort -n | head -1)
  if [ -z "$min" ] || [ "$min" -lt 16384 ]; then echo "NOT 16 KB aligned: ${so#"$WORK"/} (LOAD align $min)"; bad=$((bad + 1)); fi
done
echo "64-bit libraries checked: $n, misaligned: $bad"
# No 64-bit library found is a failure, not a pass: a wrong path or an APK without native code was not checked at all.
# An APK that really has none can say so with ALLOW_NO_NATIVE=1.
if [ "$n" -eq 0 ] && [ "${ALLOW_NO_NATIVE:-0}" != 1 ]; then echo "No 64-bit libraries found in the APK: nothing was checked (ALLOW_NO_NATIVE=1 if that is expected)"; bad=$((bad + 1)); fi
if [ -n "$ZIPALIGN" ]; then
  if "$ZIPALIGN" -c -P 16 4 "$APK" >/dev/null; then echo "zipalign -P 16: OK"; else echo "zipalign -P 16: FAILED"; bad=$((bad + 1)); fi
else
  echo "zipalign not found (set ANDROID_HOME): zip alignment NOT checked"
fi
[ "$bad" -eq 0 ]
