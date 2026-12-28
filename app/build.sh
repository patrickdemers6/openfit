#!/usr/bin/env bash
# Build openFit for Android 2.2 (API 8).
# Personal and deployment values come from local.properties (gitignored).
# If it is missing, local.properties.example is used.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APP_DIR="$ROOT/app"
RELEASE_DIR="$ROOT/release"
SDK_DIR="${ANDROID_SDK_DIR:-$ROOT/tools/android-sdk}"
ANDROID_JAR="$SDK_DIR/platforms/android-8/android.jar"
D8="$SDK_DIR/build-tools/35.0.0/d8"
WORK_DIR="${OPENFIT_WORK_DIR:-/tmp/openfit-compile}"

missing=0
need_cmd() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Missing tool: $1. $2" >&2
    missing=1
  fi
}
need_cmd javac "Install a JDK (17 or 21 works): sudo apt-get install openjdk-21-jdk-headless"
need_cmd keytool "Install a JDK: sudo apt-get install openjdk-21-jdk-headless"
need_cmd aapt "Install Android SDK build-tools 35.0.0 and put it on PATH."
need_cmd zipalign "Install Android SDK build-tools 35.0.0 and put it on PATH."
need_cmd apksigner "Install Android SDK build-tools 35.0.0 and put it on PATH."
need_cmd python3 "Install Python 3."
if [ ! -x "$D8" ]; then
  echo "Missing $D8. Install Android SDK build-tools 35.0.0 (see AGENTS.md), or set ANDROID_SDK_DIR." >&2
  missing=1
fi
if [ ! -f "$ANDROID_JAR" ]; then
  echo "Missing $ANDROID_JAR. The API 8 platform is no longer offered by sdkmanager." >&2
  echo "Download https://dl.google.com/android/repository/android-2.2_r03-linux.zip and unpack it as $SDK_DIR/platforms/android-8 (see AGENTS.md)." >&2
  missing=1
fi
if [ "$missing" -ne 0 ]; then
  echo "Build stopped: prerequisites are missing." >&2
  exit 1
fi

CFG="$ROOT/local.properties"
if [ ! -f "$CFG" ]; then
  CFG="$ROOT/local.properties.example"
  echo "local.properties not found; using local.properties.example"
fi

cfg() {
  # cfg KEY [DEFAULT]
  local v
  v=$(sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "$CFG" | tail -1 | sed 's/[[:space:]]*$//')
  if [ -z "$v" ]; then printf '%s' "${2:-}"; else printf '%s' "$v"; fi
}

FEED_URL=$(cfg update.feed.url "")
PROFILE_IDS=$(cfg profile.ids "user1,user2,user3,user4,user5,user6")
PROFILE_NAMES=$(cfg profile.names "User 1,User 2,User 3,User 4,User 5,User 6")
PROFILE_DEFAULT=$(cfg profile.default.id "user1")
OWNER_ID=$(cfg profile.owner.id "")
OWNER_BIRTH=$(cfg profile.owner.birthYear 0)
OWNER_WEIGHT=$(cfg profile.owner.weightLb 0)
KS=$(cfg keystore.path "app/openfit-release.keystore")
case "$KS" in /*) KEYSTORE="$KS" ;; *) KEYSTORE="$ROOT/$KS" ;; esac
KS_ALIAS=$(cfg keystore.alias openfit)
KS_STOREPASS=$(cfg keystore.storepass changeit)
KS_KEYPASS=$(cfg keystore.keypass changeit)
KS_DNAME=$(cfg keystore.dname "CN=openFit")
EP_FILE=$(cfg remote.endpoint.file "remote/ENDPOINT")
SECRET_FILE=$(cfg remote.secret.file "remote/SECRET")
case "$EP_FILE" in /*) ;; *) EP_FILE="$ROOT/$EP_FILE" ;; esac
case "$SECRET_FILE" in /*) ;; *) SECRET_FILE="$ROOT/$SECRET_FILE" ;; esac

rm -rf "$WORK_DIR"
mkdir -p "$WORK_DIR/gen/com/demerstech/openfit" "$WORK_DIR/classes" "$WORK_DIR/dex" "$RELEASE_DIR"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair \
    -keystore "$KEYSTORE" \
    -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -sigalg SHA1withRSA \
    -validity 9125 \
    -storepass "$KS_STOREPASS" -keypass "$KS_KEYPASS" \
    -dname "$KS_DNAME"
fi

# Generate LocalConfig.java and RemoteConfig.java at build time (values never printed).
FEED_URL="$FEED_URL" PROFILE_IDS="$PROFILE_IDS" PROFILE_NAMES="$PROFILE_NAMES" \
PROFILE_DEFAULT="$PROFILE_DEFAULT" OWNER_ID="$OWNER_ID" OWNER_BIRTH="$OWNER_BIRTH" OWNER_WEIGHT="$OWNER_WEIGHT" \
EP_FILE="$EP_FILE" SECRET_FILE="$SECRET_FILE" GEN_DIR="$WORK_DIR/gen/com/demerstech/openfit" \
python3 - << 'PYEOF'
import os

def q(s):
    return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'

def split(s):
    return [x.strip() for x in s.split(",") if x.strip()]

ids = split(os.environ["PROFILE_IDS"])
names = split(os.environ["PROFILE_NAMES"])
if len(ids) != len(names) or not ids:
    raise SystemExit("profile.ids and profile.names must be non-empty lists of the same length")
default = os.environ["PROFILE_DEFAULT"].strip() or ids[0]
owner = os.environ["OWNER_ID"].strip()
birth = int(os.environ["OWNER_BIRTH"] or 0)
weight = float(os.environ["OWNER_WEIGHT"] or 0)
feed = os.environ["FEED_URL"].strip()

gen = os.environ["GEN_DIR"]
with open(os.path.join(gen, "LocalConfig.java"), "w") as f:
    f.write("package com.demerstech.openfit;\n")
    f.write("/** Generated at build time from local.properties. Do not edit. */\n")
    f.write("final class LocalConfig {\n")
    f.write("    static final String FEED_URL = %s;\n" % q(feed))
    f.write("    static final String[] PROFILE_IDS = new String[] { %s };\n" % ", ".join(q(x) for x in ids))
    f.write("    static final String[] PROFILE_NAMES = new String[] { %s };\n" % ", ".join(q(x) for x in names))
    f.write("    static final String DEFAULT_PROFILE_ID = %s;\n" % q(default))
    f.write("    static final String OWNER_PROFILE_ID = %s;\n" % q(owner))
    f.write("    static final int OWNER_BIRTH_YEAR = %d;\n" % birth)
    f.write("    static final double OWNER_WEIGHT_LB = %s;\n" % repr(weight))
    f.write("}\n")

secret_path = os.environ["SECRET_FILE"]
ep_path = os.environ["EP_FILE"]
secret = open(secret_path).read().strip() if os.path.exists(secret_path) else ""
ep = open(ep_path).read().strip() if os.path.exists(ep_path) else "127.0.0.1:44123"
host, port_s = ep.rsplit(":", 1)
with open(os.path.join(gen, "RemoteConfig.java"), "w") as f:
    f.write("package com.demerstech.openfit;\n")
    f.write("final class RemoteConfig {\n")
    f.write("    static final String DEFAULT_HOST = %s;\n" % q(host))
    f.write("    static final int DEFAULT_PORT = %d;\n" % int(port_s))
    f.write("    static final String SHARED_SECRET = %s;\n" % q(secret))
    f.write("}\n")
PYEOF

echo "=== 1. aapt package resources & R.java ==="
aapt package -f -m \
  -J "$WORK_DIR/gen" \
  -M "$APP_DIR/AndroidManifest.xml" \
  -S "$APP_DIR/res" \
  -A "$APP_DIR/assets" \
  -I "$ANDROID_JAR" \
  -F "$WORK_DIR/unsigned.apk"

echo "=== 2. javac compile (Java 8 bytecode against API 8 android.jar) ==="
JAVA_FILES=$(find "$APP_DIR/src" "$WORK_DIR/gen" -name "*.java")
javac -source 8 -target 8 -g:lines,source -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d "$WORK_DIR/classes" $JAVA_FILES

echo "=== 3. d8 --release --min-api 8 ==="
CLASS_FILES=$(find "$WORK_DIR/classes" -name "*.class")
"$D8" --release --min-api 8 --lib "$ANDROID_JAR" --output "$WORK_DIR/dex" $CLASS_FILES

echo "=== 4. Add classes.dex to APK & zipalign ==="
(cd "$WORK_DIR/dex" && aapt add "$WORK_DIR/unsigned.apk" classes.dex)
zipalign -f 4 "$WORK_DIR/unsigned.apk" "$WORK_DIR/aligned.apk"

echo "=== 5. Sign APK (v1 JAR signing only for Android 2.2 Froyo API 8) ==="
apksigner sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KS_ALIAS" \
  --ks-pass "pass:$KS_STOREPASS" \
  --key-pass "pass:$KS_KEYPASS" \
  --min-sdk-version 8 \
  --v1-signing-enabled true \
  --v2-signing-enabled false \
  --v3-signing-enabled false \
  --v4-signing-enabled false \
  --out "$RELEASE_DIR/openFit.apk" \
  "$WORK_DIR/aligned.apk"

echo "=== 6. Verify APK ==="
aapt dump badging "$RELEASE_DIR/openFit.apk" | awk "NR<=15"
apksigner verify --verbose --min-sdk-version 8 "$RELEASE_DIR/openFit.apk"
sha256sum "$RELEASE_DIR/openFit.apk"
ls -lh "$RELEASE_DIR/openFit.apk"
