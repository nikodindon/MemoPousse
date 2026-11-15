#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../android"
adb devices -l
if [[ $# != 1 ]]; then
  echo 'Usage: scripts/test-adb.sh AUTHORIZED_DEVICE_SERIAL' >&2
  exit 2
fi
serial="$1"
if [[ "$(adb -s "$serial" get-state)" != device ]]; then
  echo 'Device is not authorized and ready.' >&2
  exit 1
fi
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s "$serial" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" shell am start -W -n com.nikodindon.memopousse.debug/com.nikodindon.memopousse.MainActivity
ANDROID_SERIAL="$serial" ./gradlew :app:connectedDebugAndroidTest
echo 'Manual checks: capture, force-stop/reopen, search, detail, export, delete confirmation.'
echo 'The app has no network permission: local capture is independent of connectivity.'
