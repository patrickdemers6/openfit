#!/usr/bin/env bash
# Shared settings for the emulator harness. Source this file.
EMU_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$EMU_DIR/../.." && pwd)"
SDK="${ANDROID_SDK_DIR:-$ROOT/tools/android-sdk}"
BT="$SDK/build-tools/35.0.0"
AJ="$SDK/platforms/android-8/android.jar"
if [ -x "$SDK/platform-tools/adb" ]; then
  ADB="$SDK/platform-tools/adb"
else
  ADB="$(command -v adb || true)"
fi
