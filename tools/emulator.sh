#!/usr/bin/env bash
# The emulator without its own window (which freezes on this PC under GNOME), shown and clicked through scrcpy.
# Closing the scrcpy window stops the emulator.
set -euo pipefail
sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
adb="$sdk/platform-tools/adb"
avd="${1:-curodav_35}"
serial=emulator-5554
command -v scrcpy >/dev/null || { echo "scrcpy is missing: sudo pacman -S scrcpy" >&2; exit 1; }
if ! "$adb" devices | grep -q "^$serial"; then
  log="$(mktemp --suffix=-emulator.log)"
  "$sdk/emulator/emulator" -avd "$avd" -no-window -no-audio -no-snapshot -gpu swiftshader_indirect -memory 4096 -cores 6 -port 5554 >"$log" 2>&1 &
  emulator=$!
  trap '"$adb" -s "$serial" emu kill >/dev/null 2>&1 || true; wait "$emulator" 2>/dev/null || true' EXIT
  echo "Starting $avd (log: $log)"
  for _ in $(seq 1 90); do
    kill -0 "$emulator" 2>/dev/null || { echo "The emulator stopped; see $log" >&2; exit 1; }
    [ "$("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 2
  done
fi
ADB="$adb" scrcpy -s "$serial" --no-audio --window-title "$avd"
