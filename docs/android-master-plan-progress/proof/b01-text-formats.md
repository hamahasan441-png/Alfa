# Android offline pilot document formats

Codex host run, 2026-12-31 UTC, source d60d3b006ed6be2b2e972cd494c1217a1bde10f8, based on
b2b04992d0b5bfd4f6b3a06f8073028cd5267720. No independent review yet.
B01 remains blocked. These experiments cover the user-operated text
subset from F01. They do not advance the F01 or runtime gates.

## Scope and recovery

At the base revision the picker filtered out application/json, export
always requested Alfa.txt and a closed output stream counted as success.
See android/README.md for the format matrix and manual device protocol.
Gson 2.11.0 provides a strict streaming JSON reader. Its checksums and those
of the annotations were already present in the dependency verification file.
The runtime lock, inventory and packaged notices now list both artifacts.

The preview freezes the source before opening the picker. Invalid JSON,
broken CSV and formula-like CSV output cannot open the writer. Different
extensions, partial output, extra bytes and revoked read access do not
count as verified. No automatic retry or cleanup of provider documents.
The draft and private copy storage schema remain unchanged. No migration
or downgrade was tested. Exports survive removal of the test profile.

## Host results

Corretto 21, Linux, SDK 35. Commands in android/ all exited 0.

    ./gradlew --offline --no-daemon clean :app:pilotInventory :app:assembleOfflineDebug :app:assembleOfflineDebugAndroidTest :app:testOfflineDebugUnitTest :app:lintOfflineDebug
    cmp pilot-runtime.sha256 app/build/reports/pilot-runtime.sha256
    python3 check-apk.py
    python3 check-formats.py

Gradle reported 1 minute and 78 executed tasks. 15 JVM tests passed with
zero skips. Two existing lint warnings concern ChromeOS ABI coverage and
SharedPreferences.edit. The pilot targets arm64 and checks commit results.
The independent Python writers generated 500 CSV and 500 JSON samples.
All 1,000 passed byte comparison through the production Kotlin reader and
writer in 0.91 seconds. Fixture input SHA-256
87c777e10feda655c635d9beb80e06a04eead91b44954befb1e282d4eaa2d566.

Local debug APK SHA-256
077651e0fffedd4203c08b7a36382bf2b9441855db95e36f102bd385ebd93136.
Instrumentation APK SHA-256
e674fe3e90d3891c85ea2d2643638a1efc40d2ab87ee68602c94a38c7d5dcb38.
The signing key can differ on other hosts.

## Next verification

adb devices listed no device. Run connectedOfflineDebugAndroidTest on
a disposable arm64 profile, then verify the picker, rotation, interruption,
network activity and page sizes on the actual candidate. Instrumentation
was compiled only. Provider support, external write atomicity and real
device behaviour remain unverified. No ZIP, office conversion, agent
runtime, model, API calls or change to the CLI.
