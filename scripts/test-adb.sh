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
# Run instrumentation directly: Gradle's connected runner removes the target APK
# after its run, which can also remove existing debug notes. Never uninstall or
# clear application data on an owner's phone.
adb -s "$serial" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
instrumentation_output="$(adb -s "$serial" shell am instrument -w -r \
  com.nikodindon.memopousse.debug.test/androidx.test.runner.AndroidJUnitRunner)"
printf '%s\n' "$instrumentation_output"
if [[ "$instrumentation_output" =~ FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|shortMsg= ]] ||
   ! [[ "$instrumentation_output" =~ OK\ \([1-9][0-9]*\ tests?\) ]]; then
  echo 'Instrumentation did not report a successful test run.' >&2
  exit 1
fi
echo 'Manual checks: capture, force-stop/reopen, search, detail, export, delete confirmation.'
echo 'Capture is local-first; sync is opt-in. Check offline/retry with an isolated backend.'
