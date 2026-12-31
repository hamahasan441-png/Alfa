# B01 private pilot handoff

Owner Codex. Revision 6234a3e. BLOCKED on physical device evidence and
independent review. No production signing, network SDK, inference, model
import or delegated provider calls in this build. Existing host providers
remain in the CLI. This APK stores a single private draft.

## Host reproduction

Linux x86_64, Corretto JDK 21.0.13.1, Gradle 8.11.1, AGP 8.9.1,
Kotlin 2.1.20, compile and target 35, min 29, SDK platform 35 revision 2,
Build Tools 35.0.0. No CMake tasks or NDK compilation. The configuration
reserves NDK 27.2.12479018 for native work. The wrapper was bootstrapped
with a locally cached Gradle distribution matching its pinned checksum.
Wrapper JAR SHA-256 2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046.

From android/ after resolving pinned dependencies, writing locks and
generating the initial SHA-256 verification metadata

    ./gradlew --offline clean :app:tasks --all :app:pilotInventory :app:assembleOfflineDebug :app:assembleOfflineDebugAndroidTest :app:testOfflineDebugUnitTest :app:lintOfflineDebug
    cmp pilot-runtime.sha256 app/build/reports/pilot-runtime.sha256
    python3 check-apk.py

All returned 0. Clean offline Gradle run took 92.81 s with other host
tests running, 79 tasks executed. All 57 resolved runtime artifact digests
matched. DraftTest 3 passed, zero skipped. Offline lint had no errors.
Two warnings remain. ChromeOS x86_64 is outside the private arm64 pilot.
The KTX preference edit shortcut would discard the boolean commit result
used for error reporting. Online lint can also report outdated versions.

| Output | SHA-256 |
|---|---|
| app-offline-debug.apk | 29545160a8db094eeb1087632bb0c6ad229bff2e25b897bcd4937934488d871b |
| app-offline-debug-androidTest.apk | 24a9116dfd9ec47aeb6bfe490e4e9d9cf157011037688b2f89ffa154ee9dc13b |
| debug signing certificate | 3babc16267c321c9601c2576417038c402e8a1f73245e447cc573211571f7714 |
| lib/arm64-v8a/libandroidx.graphics.path.so | 41e9a793c43a0f4fddb19e33f346bace464f30f888ba7b9eaf96294ea115bfb6 |

apksigner verified the debug APK. The only requested permission is its
own DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION. ZIP alignment passed with
16 KB pages. The one native object is ELF64 AArch64, with all three LOAD
segments aligned to 0x4000. There are no GGUF entries. These are static
checks. See android/README.md for full instructions, origin and notice files.
Hashes are a record of the inputs used here. Upstream signature and
redistribution review remain open.

## Device work

adb devices had no entries. No device serial or measurements were available.
The instrumentation APK compiled. No instrumentation was executed. Next
use a clean private arm64 profile, run connectedOfflineDebugAndroidTest,
then verify the exact APK through install, rotation, force-stop, relaunch,
offline and monitored-network checks on 4 KB and 16 KB targets. Preserve
failures, skipped tests and device details. Roll back by removing the
disposable pilot, retaining the host CLI and original data.
