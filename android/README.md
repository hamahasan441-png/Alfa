# Alfa Android offline pilot

B01 development build for an arm64 phone, Android 10 (API 29) or later.
Temporary package ID `org.alfa.mobile.pilot`. This is a private debug app.

The app opens on the chat screen of the agreed design
(`docs/android-master-plan/design`), in Sorani, right to left, light or dark:

- **Chat**: five modes, five thinking levels and a runtime choice. Every reply
  is a sample, carries the label «نموونە» and comes from text inside the app.
  A request without a sample is told that no model is connected, and which mode
  and runtime it would use. Stop, plan-then-carry-out and the memory strip follow
  the rules in `Chat.kt`, which the real chat will keep.
- **Settings**: models, providers, phone, agents and more, over sample data.
  Nothing there connects, asks for a key or starts a model. Three parts are real:
  the look, clearing the chat, and the phone test, which times one processor
  core, memory copies and the screen, not a model.
- **Files and draft**: real, and described below. Open it from the chat's menu.

Mode, thinking level, runtime and look are kept in private preferences. The chat
and the sample settings survive rotation and a system restart of the process, and
are gone once the app is closed for good.

The files screen lets you edit one Sorani draft, explicitly save it to private preferences
or discard it with confirmation. Save replaces the previous draft. The
editor accepts up to 8,000 UTF-16 code units. Unsaved edits can be lost
when the process stops. Preferences are sandboxed, without app-level encryption.

The files panel requests local documents through Android's system picker.
Import previews UTF-8 text up to the editor limit. Confirm to replace the
editor contents, then save separately to persist the draft. Export opens a
format menu and a read-only preview. Choose a trusted local destination
outside the sandbox. Rename in the picker while keeping the extension.
The app requests local-only selection and retains no persistent URI grants.
Providers decide what is offered and how it is stored.

## Text formats

| Choice | Extension | Import and export policy |
|---|---|---|
| Plain text | .txt | UTF-8. Unrecognized text/* inputs open as plain text. |
| Markdown | .md | Raw source. No HTML rendering, media requests or link following. |
| JSON | .json | One strict value, unique decoded keys per object, up to 32 containers deep. No numeric reformatting. |
| CSV | .csv | Comma-separated, rectangular, LF or CRLF, doubled quotes and multiline quoted cells. |
| Kotlin, Python, JavaScript | .kt, .py, .js | Inert source text. No compilation, execution or syntax check. |

Choosing a format saves the current source, without conversion. A recognized
name supplies a hint when a provider reports generic text or octet-stream.
Conflicting recognized types are rejected. The editor keeps the UTF-8 BOM
and original line endings in the text, counted toward the editor limit.
Empty or whitespace-only files, invalid UTF-8 and NUL are rejected.
CSV formula-like fields can be viewed. Export as CSV blocks leading =, +,
- and @ including full-width variants after whitespace or formatting marks,
except simple signed numbers. Use TXT to preserve such content as plain
text. Other spreadsheet dialects can interpret data differently.

Export validates the approved snapshot again before opening the output.
A missing or mismatched destination extension stops the write. Successful
export requires a byte-for-byte read-back. If a provider denies reading,
interrupts a write or changes the result, inspect the destination manually.
The picker may already have created a file. The app never retries or
deletes a provider file on failure. Existing private copies remain editable
as text even if their label suggests a structured format. The format is
suggested from the label and validated for export. The saved draft retains
text only.

Save up to 32 named copies in private no-backup storage. Relative names
(up to 150 UTF-8 bytes) are labels such as work/notes.txt. NFC-equivalent labels
cannot be saved twice. Delete a copy explicitly to reuse its name.
Open notes.txt to see matching paths or ./notes.txt for the root copy.
An unanswered selection survives relaunch. Cancelling leaves the draft
alone. Deleting a draft does not delete copies or exports.

## Private projects and ZIP

Open the files panel and use the project menu to create or switch projects.
The original library stays in place. The active project survives relaunch.
Each of up to 12 named projects has a separate set of up to 32 copies.
The single editor draft is shared and remains unchanged on project switch,
import or deletion. Save a named copy to include an edit in a project.
Project names have an 80-byte UTF-8 limit. Deletion requires confirmation
and is unavailable for the original library.

Use **هاوردەی ZIP** to inspect file paths and tap a path for a text preview.
Give the project an unused name and confirm to save. The app builds a
private staging directory and publishes the whole set with one atomic
rename. Cancellation before confirmation writes nothing. Recreating the
activity before approval dismisses the preview. Orphan staging directories
are discarded on the next load. Imported paths are labels only. The app
never extracts to user-supplied filesystem paths.

Use **هەناردەی ZIP** to review all saved copies of the active project.
The editor draft, metadata and empty directories are excluded. Changing
project, file versions or ZIP bytes invalidates the approval. Keep the .zip
suffix in the Android picker. Success requires exact provider read-back.
An interrupted write may leave an incomplete external file.

This pilot handles classic stored or deflated ZIPs up to 1 MiB and 64
records including directories. It accepts 1–32 files in the seven formats
above with up to 8 path components, 150 UTF-8 path bytes and 8,000 UTF-16
units per file. The reader probes at most 24,001 bytes per file and limits
the combined file data to 768,000 bytes. It rejects the whole archive for
unsupported data, malformed structures, CRC errors, links, special files,
unsafe paths or collisions after NFC normalization and uppercasing. It
requires matching local and central record order. No nested archives,
ZIP64, encrypted entries or archive comments. Only timestamp and numeric
ownership extra fields are accepted and neither is applied. Paths and
contents round-trip, while ZIP compression and metadata may change.

No model is installed or invoked. No agent or provider configuration
runs inside this APK. Existing CLI providers are separate.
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
python3 check-formats.py
```

The app is at `app/build/outputs/apk/offline/debug/app-offline-debug.apk`.
The checker verifies the signature, permissions, SDK, launcher, native inventory,
ELF and ZIP alignment. The format check uses the compiled Kotlin classes,
two digest-checked Gradle cache JARs and Python's CSV and JSON writers to
verify 1,000 in-memory round trips on the host. Python also writes stored
and deflated archives, checks returned paths and CRCs and compares each
file against the original. Use `python3 check-formats.py --sample /tmp/Alfa.zip`
to create the eight-file Sorani sample at an unused path.
A debug signing identity can differ across hosts.
An initial checksum snapshot records the resolved downloads from the configured
repositories. Check independently before release. Plugin and dependency
signatures, third-party notices and redistribution rights still need review.
See `app/gradle.lockfile`, `gradle/verification-metadata.xml`,
`pilot-runtime.sha256` and `app/src/main/assets/notices/`. The font is Vazirmatn
33.003 under the SIL Open Font License. `ui-tooling-preview` is compile-only, for
the editor's previews, and is not packaged. Keep dependency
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

Check the connected test report for skips. The chat tests cover the label on
every reply, recreation, stop, plan and carry out, and the kept look. The Compose test covers recreation,
explicit save, fresh activity, cancelled deletion and confirmed deletion.
The library test needs an empty library and exercises a restored choice
and preview. Additional tests cover a local content provider, picker
intents and cancellation of an invalid export across rotation.
In the chat, run each of the four samples, stop one half way, and check the
label «نموونە» on every reply. Repeat with the phone on its side, with the
largest system text, in the dark look and with TalkBack. Run the phone test in
settings three times and note the numbers and the heat.
Open the files screen from the menu. Manually import one Sorani sample per format, cancel and repeat with
confirmation. Export and verify exact UTF-8 content. Check a provider
that denies read-back, a changed suffix and a CSV formula-like field. Check invalid UTF-8,
oversize input and picker cancellation preserve the draft. Save two copies
with matching basenames, request that name and force-stop during the prompt.
Reopen, select the second path and verify the preview before replacing.
Import the sample ZIP, inspect the paths and cancel. Confirm no new project.
Import again under a fresh name, search for README.md, rotate and resolve
the prompt. Export, independently compare the eight files, switch away and
back, and test both cancellation and confirmation of project deletion.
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
