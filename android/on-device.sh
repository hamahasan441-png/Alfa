#!/usr/bin/env bash
# Builds both apps and runs their device tests on the one connected phone or emulator.
# adb does it by itself, so Gradle needs none of its extra device-test packages.
# Installing a test build can replace app data: use a disposable profile.
set -euo pipefail
cd "$(dirname "$0")"
adb="${ANDROID_HOME:+$ANDROID_HOME/platform-tools/}adb"
./gradlew --no-daemon "$@" :app:assembleConnectedDebug :app:assembleConnectedDebugAndroidTest :app:assembleOfflineDebug :app:assembleOfflineDebugAndroidTest
reports=app/build/reports/device-tests
mkdir -p "$reports"
failed=0
try() { # flavor, package, what to run
  local out=app/build/outputs/apk report="$reports/$1.txt"
  "$adb" install -r -t -g "$out/$1/debug/app-$1-debug.apk"
  "$adb" install -r -t -g "$out/androidTest/$1/debug/app-$1-debug-androidTest.apk"
  # The runner ends well even when tests fail, so its words decide.
  "$adb" shell am instrument -w "${@:3}" "$2.test/androidx.test.runner.AndroidJUnitRunner" | tee "$report"
  grep -qE '^OK \([1-9][0-9]* tests?\)' "$report" || failed=1
}
try connected org.alfa.mobile
# The app without the internet permission runs code as well.
try offline org.alfa.mobile.pilot -e class org.alfa.mobile.EngineTest,org.alfa.mobile.LocalAgentTest
exit "$failed"
