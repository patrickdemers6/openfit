#!/usr/bin/env bash
# Publish an openFit APK and refresh the plain-HTTP manifest.
# Host, URL, and container come from local.properties (gitignored).
# Usage: scripts/publish_update.sh /path/to/openFit.apk [notes]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CFG="$ROOT/local.properties"
if [ ! -f "$CFG" ]; then
  echo "local.properties is required (copy local.properties.example)" >&2
  exit 1
fi
cfg() {
  sed -n "s/^[[:space:]]*$1[[:space:]]*=[[:space:]]*//p" "$CFG" | tail -1 | sed 's/[[:space:]]*$//'
}

APK=${1:?usage: publish_update.sh APK [notes]}
NOTES=${2:-}
SSH_HOST=$(cfg publish.ssh.host)
BASE_URL=$(cfg publish.base.url)
CONTAINER=$(cfg publish.container)
REMOTE_DIR=$(cfg publish.remote.dir)
REMOTE_DIR=${REMOTE_DIR:-/data/openfit}

if [ -z "$SSH_HOST" ] || [ -z "$BASE_URL" ] || [ -z "$CONTAINER" ]; then
  echo "Set publish.ssh.host, publish.base.url, and publish.container in local.properties" >&2
  exit 1
fi
SSH=(ssh -o BatchMode=yes "$SSH_HOST")

if [ ! -f "$APK" ]; then
  echo "APK not found: $APK" >&2
  exit 1
fi

BADGING=$(aapt dump badging "$APK")
VERSION_CODE=$(printf '%s\n' "$BADGING" | sed -n "s/.*versionCode='\([^']*\)'.*/\1/p" | head -1)
VERSION_NAME=$(printf '%s\n' "$BADGING" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
SHA=$(sha256sum "$APK" | awk '{print $1}')
FILE="openFit-${VERSION_NAME}.apk"

if [ -z "$VERSION_CODE" ] || [ -z "$VERSION_NAME" ]; then
  echo "Could not read version from $APK" >&2
  exit 1
fi

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
python3 - "$TMP/manifest.json" "$VERSION_CODE" "$VERSION_NAME" "$BASE_URL/$FILE" "$SHA" "$NOTES" << 'PY'
import json, sys
path, code, name, url, sha, notes = sys.argv[1:]
manifest = {
    "versionCode": int(code),
    "versionName": name,
    "url": url,
    "sha256": sha,
    "notes": notes,
}
with open(path, "w") as f:
    json.dump(manifest, f, indent=2)
    f.write("\n")
PY

"${SSH[@]}" "docker exec $CONTAINER mkdir -p $REMOTE_DIR"
cat "$APK" | "${SSH[@]}" "docker exec -i $CONTAINER sh -c 'cat > $REMOTE_DIR/$FILE'"
cat "$TMP/manifest.json" | "${SSH[@]}" "docker exec -i $CONTAINER sh -c 'cat > $REMOTE_DIR/manifest.json'"

echo "Published $FILE versionCode=$VERSION_CODE sha256=$SHA"
echo "Manifest: $BASE_URL/manifest.json"
