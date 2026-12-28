#!/usr/bin/env bash
# Send commands to the mock console. Each argument is one command line.
# Commands: rpm N | mph X | miles X | res N | pulse N | chest N | key CODE [HELD] | drop | pause | resume
# Usage: cmd.sh "rpm 60" "mph 4.0"
set -euo pipefail
source "$(dirname "$0")/common.sh"
printf '%s\n' "$@" > /tmp/mock.cmd
"$ADB" push /tmp/mock.cmd /mnt/sdcard/mock.cmd >/dev/null 2>&1
sleep 1
