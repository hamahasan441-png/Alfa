# Integration map and scope controls

## What the pilot actually ships

The baseline for the first slice is a single private app profile. It imports a user-selected, compatible local GGUF, accepts a Sorani prompt, generates structured content, previews a static site, and lets the user export and independently verify a ZIP. D04 adds daily-use UX, resource and privacy controls and a private installation rehearsal. No remote SDK, marketplace, general shell, cloud model, model comparison UI or arbitrary-code runner is needed for either milestone. Show feature availability honestly. A successful K01 demonstrates a narrow workflow, not an unrestricted coding agent.

Suggested paths below are new, relative to the product root. Preserve existing build and release behavior. A directory can be a package in the initial Gradle project. Promote to a separate module only when its API and tests justify it.

| Location | Responsibility | First meaningful test |
|---|---|---|
| android/app | Build flavors, manifest, app lifecycle, Compose navigation, RTL resources | Cold start works after airplane-mode install |
| android/host | Broker, authorization, project handles, job journal, Room migrations | A delayed response cannot write after cancellation |
| android/engine | Embedded runtime, private framing, capability handshake, shutdown | Two startups in fresh processes, no stray daemon |
| mobile/entry.mjs | Explicit ESM allowlist, platform-neutral classification, planning adapter | No CLI boot, global cwd change or ambient tool discovery |
| android/inference | JNI wrapper, GGUF catalog, token accounting, profiling | One on-device Sorani answer and safe model unload |
| android/storage | SAF, private snapshots, export receipts, backup and restoration | Interrupted provider write remains recoverable |
| android/preview | Immutable asset loader, untrusted text escaping, restricted WebView | Correct RTL and zero remote loads even on Wi-Fi |
| android/verification | Independent validators and result receipts, no write tools | Missing CSS prevents success despite a positive model claim |
| mobile/fixtures and android/app/src/androidTest | Frozen data, fault controls, device tests in test source sets | Production build excludes injected test hooks and canned answers |

Start with a pinned Gradle wrapper, JDK, AGP, NDK, CMake and compatible SDK identified by B01. Check native libraries on all tested page sizes. The proposed local build contract assumes a new `android/` root with an `app` module, product flavor `offline`, and debug variant. At B01 verify names via the wrapper task list and record exact resolved build and test commands. Include one desktop regression job and avoid mixing the new build into npm packaging. These are future commands, not claims about existing files.

```sh
cd android
./gradlew :app:tasks --all
./gradlew :app:assembleOfflineDebug :app:testOfflineDebugUnitTest :app:lintOfflineDebug
./gradlew :app:connectedOfflineDebugAndroidTest
```

Record SDK versions and the selected device serial alias before testing. Repeat builds with verified cached artifacts and Gradle offline mode. Inspect the built binary, merged permissions and certificates. Build-time network isolation, run-time network isolation and actual offline model inference are three different tests.

## Split large cards before implementation

One change should have one demonstrable failure and one reversible fix. For any multi-format card create subrecords for each format and operation. For runtime, model and device cards split by backend and profile. For automation split by trigger and intended effect. Record parent ID, child ID, affected module, precondition, acceptance test, denial/interruption case, reviewer and rollback. Close a parent only after all of its specified children pass. If a commitment is dropped, document it as a new plan revision and update user-facing support claims. Never treat an unsupported feature as a passed implementation.

| Card | Minimum increments in order |
|---|---|
| A02–A04 | Reporter parsing / browser cleanup / process ownership / suite timeout / rank vs apply / container check identity. Review each separately. |
| B02 | Import graph / arm64 build / no-op handshake / real classification / injected tool / cancellation / process restart / parity decision |
| B03 | Picker and temporary copy / validation / model catalog / template tests / live tokens / cancellation / replacement and restore |
| C02 | Persist intent / enforce exclusive owner / interrupt each boundary / replay or reconcile / upgrade an interrupted task |
| C03 | Freeze goal / select template / constrain output / parse and validate / dispatch approved tools / repair and stop |
| C04 | Escape and render / validate markup / restrict preview / archive / read-back / external reader confirmation |
| D03 | Project fences / retention and deletion / diagnostic redaction / backup validation / recovery with missing keys |
| E03–E04 | New recipe / quarantine / isolated examples / explicit enable / revoke / limited held-out comparison / reversal |
| F02 | One small fixture each for PDF, DOCX, XLSX and PPTX, each with its own operation claims and independent reader |
| G02–G05 | Separate modules for image, voice, codecs, scheduler and device integrations. No inherited permission across modules. |
| H03 | Scope freeze / supply-chain review / physical regression / migration / restore / channel compliance / documented decision |

## Format acceptance ledger

For each row split into import, view, create, edit, convert and export. Start cells as UNVERIFIED. Each cell stores the exact engine, limits, fixtures, last verified revision and one of VERIFIED, PARTIAL, UNSUPPORTED or UNVERIFIED. Display PARTIAL with its actual limits. A successful export never implies edit support. Expose requirements and dependencies before starting, including whether the operation is local.

| First owner | File family | Positive fixture | Stop or fallback |
|---|---|---|---|
| B03 | GGUF import | Matching tokenizer, supported architecture, measured inference and unload | Unsupported architecture, broken split or missing template stays inactive |
| C04 | Static HTML, CSS and ZIP | Two root entries and matching preview digests | Unexpected entry or unreadable destination stays unverified |
| E02 | Skills, profiles and recipes | Round trip known IDs with no grants, code inactive | Reject unknown schema, missing source and privilege changes |
| F01 | Text, code, Markdown, JSON, CSV | UTF-8 ckb, right-to-left text with literal LTR identifiers, quotes and line breaks | Preserve original encoding, do not evaluate formula-like data |
| F01 | ZIP import | Extract into a bounded fresh private workspace and preserve names | Reject links, aliases, parent segments, absolute paths and unexpected expansion |
| F02 | PDF | Selectable Kurdish text rendered with embedded licensed fonts, tested page order | Mark scanned pages as requiring OCR, no fabricated extraction |
| F02 | DOCX, XLSX and PPTX | One heading and paragraph, a known table with numeric types, two titled slides, respectively | Unsupported embedded content stays inert, no fidelity guarantees without round trip |
| F05 | APK creation | Install a known debug example separately and check launch | Return source and build report if environment unavailable |
| G03 | Images, audio, video, 3D | Decode independently and check dimensions, channels, duration or mesh, respectively | No silent transcode, no claimed generation without a suitable model and rights |

For F01 start with at most 256 entries, 32 MiB per extracted file, 128 MiB total and depth 8, counting actual streamed bytes. No recursive archive expansion. Keep limits configurable and visibly report partial handling. These proposed limits apply to project archive import only. GGUF uses the separate model importer. Unsupported formats can be preserved as opaque user files without processing.

## Decisions and risk ownership

| Trigger | Owner and action | Proof before proceeding |
|---|---|---|
| Phone, OS and available RAM unknown | B01 records a representative test profile. Keep the requested phone unverified. | B05 on real hardware before combining |
| ABI, page-size or Node lifecycle incompatibility | B02 isolates desktop imports, tests a pure subset or Kotlin port. | Same intent and evidence vectors on each candidate |
| Local model cannot reliably follow Sorani | B03 and C03 test templates, structured responses and a different user-approved profile. | Live K01 plus language gates, no hard-coded prompt lookup |
| Device storage provider cannot prove final bytes | B04 and C02 keep the last private snapshot and request reconciliation. | Independent read-back or explicit unverified result |
| Open-source or model redistribution unclear | Release owner withholds that component. | Rights and attribution record per snapshot |
| Work exceeds budget, thermal limits or OS policy | D02 pauses, checkpoints and explains the constraint. | Resume and cancellation drill, user controls remain visible |
| Selected distribution excludes dynamic execution or device controls | H03 disables the affected component in the shipped variant. | Final manifest and applicable policy review |
| Remote upload requested | H01 or H02 shows exact scope, package size, retention and cost before sending. | Per-operation authorization, receipt and deletion test |

## Measure before estimating

A01 establishes baseline work and blockers. B05 provides actual build and device measurements. C05 establishes the length and cost of one real end-to-end attempt. After each, update a range for remaining effort using measured task times, missing hardware, failed integrations and unresolved rights. Never promise a fixed shipping date or a device tier based solely on nominal RAM.
