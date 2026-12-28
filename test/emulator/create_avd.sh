#!/usr/bin/env bash
# Create the 800x480 emulator used for openFit testing.
# Uses the Android 2.3.3 (API 10) x86 system image, the closest old image that boots
# on a current emulator. The app itself targets API 8.
set -euo pipefail
source "$(dirname "$0")/common.sh"
NAME="${1:-openfit_test}"
AVDMANAGER="$SDK/cmdline-tools/latest/bin/avdmanager"
if [ ! -x "$AVDMANAGER" ]; then AVDMANAGER="$(command -v avdmanager || true)"; fi
if [ -z "$AVDMANAGER" ]; then echo "avdmanager not found" >&2; exit 1; fi
echo no | "$AVDMANAGER" create avd -n "$NAME" -k "system-images;android-10;default;x86" --force >/dev/null
CFG="$HOME/.android/avd/$NAME.avd/config.ini"
cat >> "$CFG" << 'EOF'
hw.lcd.width=800
hw.lcd.height=480
hw.lcd.density=160
hw.ramSize=256
hw.keyboard=yes
EOF
echo "created AVD $NAME"
echo "start it with: $SDK/emulator/emulator -avd $NAME -no-snapshot -gpu swiftshader_indirect"
