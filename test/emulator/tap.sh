#!/usr/bin/env bash
# Tap the emulator screen. Android 2.2/2.3 has no "input tap".
# Usage: tap.sh X Y [hold_ms]
set -euo pipefail
source "$(dirname "$0")/common.sh"
H="${3:-80}"
MKS="$(mktemp --suffix=.mks)"
printf 'type= raw events\ncount= 1\nspeed= 1.0\nstart data >>\nDispatchPointer(0, 0, 0, %s, %s, 1, 1, 0, 1, 1, 0, 0)\nUserWait(%s)\nDispatchPointer(0, 0, 1, %s, %s, 1, 1, 0, 1, 1, 0, 0)\n' "$1" "$2" "$H" "$1" "$2" > "$MKS"
"$ADB" push "$MKS" /data/local/tmp/flowtap.mks >/dev/null
"$ADB" shell monkey -f /data/local/tmp/flowtap.mks 1 >/dev/null 2>&1
rm -f "$MKS"
