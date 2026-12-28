#!/usr/bin/env bash
# Wake the emulator screen and dismiss the keyguard if needed.
set -euo pipefail
source "$(dirname "$0")/common.sh"
if "$ADB" shell dumpsys power | grep -q 'mPowerState=0'; then
  "$ADB" shell sendevent /dev/input/event0 1 116 1; "$ADB" shell sendevent /dev/input/event0 0 0 0
  sleep 0.2
  "$ADB" shell sendevent /dev/input/event0 1 116 0; "$ADB" shell sendevent /dev/input/event0 0 0 0
  sleep 2
fi
if "$ADB" shell dumpsys window | grep mCurrentFocus | grep -q Keyguard; then
  "$ADB" shell input keyevent 82
  sleep 1
fi
"$ADB" shell dumpsys window | grep mCurrentFocus
