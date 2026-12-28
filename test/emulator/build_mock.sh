#!/usr/bin/env bash
# Build the mock console service APK. Signed with a throwaway debug key created on first use.
set -euo pipefail
source "$(dirname "$0")/common.sh"
OUT="$EMU_DIR/out"
KS="$OUT/debug.keystore"
SRC="$EMU_DIR/mockconsole"
rm -rf "$OUT/mock"
mkdir -p "$OUT/mock/gen" "$OUT/mock/classes" "$OUT/mock/dex"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias debug -keyalg RSA -keysize 2048 -sigalg SHA1withRSA \
    -validity 3650 -storepass android -keypass android -dname "CN=openFit emulator debug" >/dev/null 2>&1
fi
aapt package -f -m -J "$OUT/mock/gen" -M "$SRC/AndroidManifest.xml" -I "$AJ" -F "$OUT/mock/unsigned.apk" >/dev/null
javac -source 8 -target 8 -nowarn -bootclasspath "$AJ" -d "$OUT/mock/classes" $(find "$SRC/src" -name '*.java')
"$BT/d8" --release --min-api 8 --lib "$AJ" --output "$OUT/mock/dex" $(find "$OUT/mock/classes" -name '*.class')
(cd "$OUT/mock/dex" && aapt add "$OUT/mock/unsigned.apk" classes.dex >/dev/null)
zipalign -f 4 "$OUT/mock/unsigned.apk" "$OUT/mock/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias debug --ks-pass pass:android --key-pass pass:android \
  --min-sdk-version 8 --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false \
  --out "$OUT/mock-console.apk" "$OUT/mock/aligned.apk" >/dev/null
echo "built $OUT/mock-console.apk"
