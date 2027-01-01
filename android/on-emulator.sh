#!/usr/bin/env bash
# Starts an Android emulator and runs every device test on it. Needs KVM, ANDROID_HOME, and
# sdkmanager and avdmanager in PATH.
# The engine that runs code is Android's own WebView, so nothing less than Android can test it.
set -euo pipefail
cd "$(dirname "$0")"
image='system-images;android-36;google_apis;x86_64'
(yes || true) | sdkmanager --install "$image" emulator platform-tools > /dev/null
echo no | avdmanager create avd --force --name alfa --package "$image" --device pixel_6 > /dev/null
"$ANDROID_HOME/emulator/emulator" -avd alfa -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 4096 -cores 4 -partition-size 6144 &
emulator=$!
trap 'kill "$emulator" 2>/dev/null || true' EXIT
adb="$ANDROID_HOME/platform-tools/adb"
timeout 300 "$adb" wait-for-device
timeout 600 "$adb" shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do "$adb" shell settings put global "$scale" 0; done
"$adb" shell dumpsys webviewupdate | grep -i 'current webview' || true
"$adb" logcat -c
"$adb" logcat > logcat.txt &
./gradlew --no-daemon --continue -Palfa.emulator :app:connectedConnectedDebugAndroidTest
# The app without the internet permission runs code as well.
./gradlew --no-daemon -Palfa.emulator :app:connectedOfflineDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=org.alfa.mobile.EngineTest
