#!/usr/bin/env bash
# Save an emulator screenshot. screencap is not available on these old images.
# Usage: shot.sh NAME   -> test/emulator/shots/NAME.png
set -euo pipefail
source "$(dirname "$0")/common.sh"
mkdir -p "$EMU_DIR/shots"
"$ADB" emu screenrecord screenshot "$EMU_DIR/shots/$1.png" >/dev/null 2>&1
sleep 0.5
ls -l "$EMU_DIR/shots/$1.png"
