#!/usr/bin/env bash
# Build a TEST-ONLY openFit that connects to the mock console on 127.0.0.1:8080.
# The real app uses port 80, which an unprivileged app cannot bind in the emulator.
# The port change is made in a temporary copy; app/src is not modified.
# Signed with the throwaway debug key, so do not install it over a release-signed build
# without uninstalling that build first.
# Usage: build_test.sh [output.apk]
set -euo pipefail
source "$(dirname "$0")/common.sh"
OUT_APK="${1:-$EMU_DIR/out/openFit-test8080.apk}"
CFG="${OPENFIT_CONFIG:-$ROOT/local.properties}"
if [ ! -f "$CFG" ]; then CFG="$ROOT/local.properties.example"; fi
cfg() {
  local v
  v=$(sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "$CFG" | tail -1 | sed 's/[[:space:]]*$//')
  if [ -z "$v" ]; then printf '%s' "${2:-}"; else printf '%s' "$v"; fi
}
OUT="$EMU_DIR/out"
KS="$OUT/debug.keystore"
W="$OUT/apptest"
rm -rf "$W"
mkdir -p "$W/src" "$W/gen/com/demerstech/openfit" "$W/classes" "$W/dex" "$(dirname "$OUT_APK")"
cp -r "$ROOT/app/src/." "$W/src/"
sed -i 's/public static final int DEFAULT_PORT = 80;/public static final int DEFAULT_PORT = 8080;/' "$W/src/com/demerstech/openfit/MachineClient.java"
sed -i 's/new Draft76WebSocket("127.0.0.1", 80,/new Draft76WebSocket("127.0.0.1", 8080,/' "$W/src/com/demerstech/openfit/OpenFitGuardService.java"
grep -q 'DEFAULT_PORT = 8080;' "$W/src/com/demerstech/openfit/MachineClient.java"
grep -q '8080, "/control"' "$W/src/com/demerstech/openfit/OpenFitGuardService.java"

if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -alias debug -keyalg RSA -keysize 2048 -sigalg SHA1withRSA \
    -validity 3650 -storepass android -keypass android -dname "CN=openFit emulator debug" >/dev/null 2>&1
fi

# Generate LocalConfig from the chosen config file. No remote-debug relay in test builds.
FEED_URL="$(cfg update.feed.url "")" PROFILE_IDS="$(cfg profile.ids "user1,user2,user3,user4,user5,user6")" \
PROFILE_NAMES="$(cfg profile.names "User 1,User 2,User 3,User 4,User 5,User 6")" \
PROFILE_DEFAULT="$(cfg profile.default.id "user1")" OWNER_ID="$(cfg profile.owner.id "")" \
OWNER_BIRTH="$(cfg profile.owner.birthYear 0)" OWNER_WEIGHT="$(cfg profile.owner.weightLb 0)" \
GEN="$W/gen/com/demerstech/openfit" python3 - << 'PY'
import os
def q(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'
def split(s):
    return [x.strip() for x in s.split(",") if x.strip()]
ids, names = split(os.environ["PROFILE_IDS"]), split(os.environ["PROFILE_NAMES"])
g = os.environ["GEN"]
with open(os.path.join(g, "LocalConfig.java"), "w") as f:
    f.write("package com.demerstech.openfit;\nfinal class LocalConfig {\n")
    f.write("    static final String FEED_URL = %s;\n" % q(os.environ["FEED_URL"].strip()))
    f.write("    static final String[] PROFILE_IDS = new String[] { %s };\n" % ", ".join(q(x) for x in ids))
    f.write("    static final String[] PROFILE_NAMES = new String[] { %s };\n" % ", ".join(q(x) for x in names))
    f.write("    static final String DEFAULT_PROFILE_ID = %s;\n" % q(os.environ["PROFILE_DEFAULT"].strip() or ids[0]))
    f.write("    static final String OWNER_PROFILE_ID = %s;\n" % q(os.environ["OWNER_ID"].strip()))
    f.write("    static final int OWNER_BIRTH_YEAR = %d;\n" % int(os.environ["OWNER_BIRTH"] or 0))
    f.write("    static final double OWNER_WEIGHT_LB = %s;\n" % repr(float(os.environ["OWNER_WEIGHT"] or 0)))
    f.write("}\n")
with open(os.path.join(g, "RemoteConfig.java"), "w") as f:
    f.write("package com.demerstech.openfit;\nfinal class RemoteConfig {\n")
    f.write("    static final String DEFAULT_HOST = \"127.0.0.1\";\n    static final int DEFAULT_PORT = 44123;\n    static final String SHARED_SECRET = \"\";\n}\n")
PY

aapt package -f -m -J "$W/gen" -M "$ROOT/app/AndroidManifest.xml" -S "$ROOT/app/res" -A "$ROOT/app/assets" -I "$AJ" -F "$W/unsigned.apk" >/dev/null
javac -source 8 -target 8 -nowarn -bootclasspath "$AJ" -d "$W/classes" $(find "$W/src" "$W/gen" -name '*.java')
"$BT/d8" --release --min-api 8 --lib "$AJ" --output "$W/dex" $(find "$W/classes" -name '*.class')
(cd "$W/dex" && aapt add "$W/unsigned.apk" classes.dex >/dev/null)
zipalign -f 4 "$W/unsigned.apk" "$W/aligned.apk"
"$BT/apksigner" sign --ks "$KS" --ks-key-alias debug --ks-pass pass:android --key-pass pass:android \
  --min-sdk-version 8 --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false \
  --out "$OUT_APK" "$W/aligned.apk" >/dev/null
echo "built $OUT_APK (config: $CFG)"
