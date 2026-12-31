# Private Android projects and ZIP

Codex host evidence for B01, offline pilot, 2026-12-31 UTC.
Source 72a5adfeff417c2ec9b9acb375f06eefd49dcbc9 based on 1a377b6.
B01 remains blocked for physical tests and independent review. This
experiment covers a bounded subset of F01. No later gate is closed.

Previously each picker operation transferred one draft. ProjectStore now
keeps the existing library intact alongside up to 12 separate project
libraries. Confirmed imports stage the whole set before an atomic directory
rename. No user path becomes a filesystem path. Export rechecks the approved
project, versions and bytes after the picker, then verifies read-back.
An interrupted provider write may leave an external file. No automatic retry.

See android/README.md for the format limits and device checklist. The ZIP
implementation uses the platform streams, checks classic ZIP metadata and
adds no dependency. No nested archives, binary formats or execution. Only
file paths and text bytes are preserved. No migration of old copies, real
device rollback, network measurements, agent or model tests were performed.

## Reproduction on Linux

Corretto 21 and Android SDK 35. Commands in android/ exited 0.

    ./gradlew --offline --no-daemon clean :app:pilotInventory :app:assembleOfflineDebug :app:assembleOfflineDebugAndroidTest :app:testOfflineDebugUnitTest :app:lintOfflineDebug
    cmp pilot-runtime.sha256 app/build/reports/pilot-runtime.sha256
    python3 check-apk.py
    python3 check-formats.py

Gradle completed 78 tasks in 66 seconds. 24 JVM tests passed with no skips.
Two pre-existing lint warnings remain for ChromeOS and SharedPreferences.
ProjectTest includes interrupted staging, orphan cleanup, private library
isolation, stale deletion and export, questions on reopen, path collisions,
symlinks, altered records, size bounds and CSV formula restrictions.

The host format checker took 3.04 seconds. Python wrote stored and deflated
Sorani archives covering all seven formats. Kotlin read and repacked them.
Python checked the returned paths, CRCs and exact bytes of all eight files
in each case. The 1,000 CSV and JSON fixtures also passed.
Local SHA-256 values follow. Debug signing keys can differ by machine.

- Pilot APK ba0398be5b9f0b9a31cf167b0ee07ba247207d7e1adba937763505a4b8f1b6db
- Test APK 26ca5ebf5d3f8c584c238bb1f946349da76b6c70cd1e6375e0463c0ff8c62bc8
- Deflated sample 1e9ec96ac7dc1c210556037b5c937014ef2f32a978387c8e8ddae9d8538953a9

No device listed by adb. Next run connectedOfflineDebugAndroidTest on
a disposable arm64 profile, then verify picker behaviour, cancellation,
reopening, the duplicate README.md question and exported ZIP using the
sample on both page sizes. Confirm absence of outbound attempts separately.
