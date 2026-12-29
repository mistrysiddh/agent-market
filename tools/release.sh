#!/usr/bin/env bash
# Builds a non-debuggable release APK and signs it with the app's key.
# Usage: KEYSTORE=~/.android/debug.keystore KS_PASS=android KS_ALIAS=androiddebugkey tools/release.sh
set -euo pipefail
cd "$(dirname "$0")/.."
KEYSTORE="${KEYSTORE:-$HOME/.android/debug.keystore}"
KS_PASS="${KS_PASS:-android}"
KS_ALIAS="${KS_ALIAS:-androiddebugkey}"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"

./gradlew assembleRelease
UNSIGNED=app/build/outputs/apk/release/app-release-unsigned.apk
VERSION="$("$BT/aapt2" dump badging "$UNSIGNED" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)"
OUT="Skills.md-v$VERSION.apk"

"$BT/zipalign" -p -f 4 "$UNSIGNED" "$OUT.aligned"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias "$KS_ALIAS" --out "$OUT" "$OUT.aligned"
rm -f "$OUT.aligned" "$OUT.idsig"
"$BT/apksigner" verify --print-certs "$OUT" | grep -E "SHA-(1|256)"
sha256sum "$OUT"
