# Alfa Android offline pilot

B01 development build for an arm64 phone, Android 10 (API 29) or later.
Temporary package ID `org.alfa.mobile.pilot`. This is a private debug app.
It lets you edit one Sorani draft, explicitly save it to private preferences
or discard it with confirmation. Save replaces the previous draft. The
editor accepts up to 8,000 UTF-16 code units. Unsaved edits can be lost
when the process stops. Preferences are sandboxed, without app-level encryption.

The files panel requests local documents through Android's system picker.
Import previews UTF-8 text up to the editor limit. Confirm to replace the
editor contents, then save separately to persist the draft. Export writes
a TXT snapshot to the selected destination outside the sandbox. A provider
may handle files differently, so use a trusted local location. The app
requests local-only selection and retains no persistent URI grants.

Save up to 32 named copies in private no-backup storage. Relative names
(up to 150 UTF-8 bytes) are labels such as work/notes.txt. Existing labels
cannot be overwritten. Delete a copy explicitly to reuse its name.
Open notes.txt to see matching paths or ./notes.txt for the root copy.
An unanswered selection survives relaunch. Cancelling leaves the draft
alone. Deleting a draft does not delete copies or exports.

No model is installed or invoked. No agent, project access or
provider configuration runs inside this APK. Existing CLI providers are separate.
Do not enter keys or sensitive material in the draft.

## Build and inspect

Use JDK 21, Linux Android SDK Platform 35, Build Tools 35.0.0, GNU readelf
and Python 3. Set ANDROID_HOME and JAVA_HOME and put the JDK on PATH.
Gradle 8.11.1, AGP 8.9.1 and Kotlin 2.1.20 are pinned. The app builds no
native source. NDK 27.2.12479018 is reserved. No CMake task is configured.
The only packaged native object comes from AndroidX graphics-path.

Run from this directory. The first dependency fetch requires a connection.
Once cached, repeat with `--offline` before the task names.

```sh
./gradlew :app:tasks --all
./gradlew clean :app:pilotInventory :app:assembleOfflineDebug \
  :app:assembleOfflineDebugAndroidTest :app:testOfflineDebugUnitTest :app:lintOfflineDebug
cmp pilot-runtime.sha256 app/build/reports/pilot-runtime.sha256
python3 check-apk.py
```

The app is at `app/build/outputs/apk/offline/debug/app-offline-debug.apk`.
The checker verifies the signature, permissions, SDK, launcher, native inventory,
ELF and ZIP alignment. A debug signing identity can differ across hosts.
An initial checksum snapshot records the resolved downloads from the configured
repositories. Check independently before release. Plugin and dependency
signatures, third-party notices and redistribution rights still need review.
See `app/gradle.lockfile`, `gradle/verification-metadata.xml`,
`pilot-runtime.sha256` and `app/src/main/assets/notices/`. Keep dependency
updates separate and inspect changed origins, licenses and hashes.

## Device gate

Use a fresh disposable test profile and one authorized device. The test
writes and deletes its own sample in the private pilot app. It skips profiles
that already have a saved draft. Installing a test build can replace app data.

```sh
adb devices
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.build.version.sdk
adb shell getconf PAGE_SIZE
./gradlew :app:connectedOfflineDebugAndroidTest
```

Check the connected test report for skips. The Compose test covers recreation,
explicit save, fresh activity, cancelled deletion and confirmed deletion.
The library test needs an empty library and exercises a restored choice
and preview. Manually import a Sorani TXT file, cancel and repeat with
confirmation. Export and verify exact UTF-8 content. Check invalid UTF-8,
oversize input and picker cancellation preserve the draft. Save two copies
with matching basenames, request that name and force-stop during the prompt.
Reopen, select the second path and verify the preview before replacing.
Separately install the exact candidate from above on a dedicated test device.
Start offline, type Sorani and a mixed-script filename, rotate before saving,
save, force-stop and relaunch. Check the exact text. Confirm cancellation
retains it, then delete, force-stop and reopen to verify removal. Repeat on
4 KB and 16 KB targets, record device alias, available RAM, OS, page size,
APK digest, crashes and traces. Observe outbound attempts including delegated
intents on a monitored network. A static permission check alone cannot show this.
Remove only the disposable pilot profile to roll back. The CLI has its own tests.

## Automated build

The Android offline pilot workflow builds the app and instrumentation APK on
Ubuntu with JDK 21 and the pinned SDK components. It then removes build outputs
and rebuilds with Gradle offline mode, compares the runtime inventory and checks
the APK permissions and 16 KB alignment. Successful runs retain development APKs
and reports as the alfa-offline-pilot-debug Actions artifact for seven days.
The workflow compiles instrumentation tests. The device gate above remains open.
