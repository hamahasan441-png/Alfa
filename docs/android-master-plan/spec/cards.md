# Implementation cards
Generated from work.json, version 1.0. All paths refer to the product unless prefixed with spec/. START.md governs execution.

## A01  Freeze the starting point

**Core** · Requires authorized start · git, package.json, tests/run-all.mjs

Record HEAD, dirty files, toolchain, device access and offline capabilities. Reproduce historical findings on an isolated copy. Capture 20/22/24 baseline and a blocking-versus-optional risk log.

- **Produce** Baseline manifest and per-suite results
- **Pass when** Pin source and environment, explain every mismatch to the historical audit. An unavailable device stays unverified.
- **If blocked** Do not apply stale patches. Delete the temporary checkout only.

## A02  Repair evidence parsing and browser cleanup

**Core** · Requires A01 · verifyledger.js, tests/test-controller-convergence.mjs, tests/test-v97.mjs

Review historical patches individually. Add spec/TAP/multiline and positive-failure fixtures. Close the same browser context in finally, including on exceptions.

- **Produce** Regression tests and before/after logs
- **Pass when** Passing fail-zero is accepted, nonzero failures and bad exits fail, v97 exits by itself with a real driver and with no driver.
- **If blocked** Revert only the parser or cleanup change that regresses another format.

## A03  Recover lost work and bound tests

**Core** · Requires A01 · runlog.js, taskqueue.js, tests/run-all.mjs

Track owner identity, process start and termination. Exercise stale PID, zombie, live owner, restart and scheduler races. Ensure timeouts reach only a child or an owned group.

- **Produce** Recovery fixtures and timeout test
- **Pass when** Killed runner plus live worker never runs twice. Dead worker becomes retryable. Leaking process ends within timeout plus grace without touching sibling.
- **If blocked** Disable automatic retry on ambiguous ownership. Preserve queue.

## A04  Separate ranking, verification and applying

**Core** · Requires A01 · tries.js, checkcmd.js, completion.js

Preserve ranking contract. Add explicit eligibility before merge. Require complete evidence for requested deliverables. Recognize Docker flag with separate value and equals form.

- **Produce** Decision table, isolated Git tests
- **Pass when** Timeout with passing partial check leaves tree unchanged. No check yields unverified. Complete attempt with full evidence applies exactly once. Test negative container examples.
- **If blocked** Keep patch for review, switch automatic application off.

## A05  Preserve Sorani intent and constraints

**Language** · Requires A01 · classify.js, contract.js, goal-contract.js, meta.js

Normalize only a matching copy. Preserve filenames, quotations and negations. Extract language, dialect, scope, requested output, offline and read-only flags before planning.

- **Produce** Bilingual fixtures and classification diff
- **Pass when** Run all 30 pairs and the historic repository audit prompt. Preserve every restrictive constraint and measure intent parity per acceptance.md.
- **If blocked** Unknown intent defaults to inspect or clarify. Never infer write permission.

## A06  Establish a repeatable CLI baseline

**QA** · Requires A02, A03, A04, A05 · tests, scripts/measure.mjs, CI

Run suites, clean installation, packaging, benchmark and release checks, recording host and cache. Fix regressions. Track host-specific timing separately.

- **Produce** Version matrix and evidence index
- **Pass when** No unexplained failures, hangs or skipped mandatory jobs. Docker check recognized. Repeat boot measurements under fixed conditions. Keep functional and speed claims separate.
- **If blocked** Block CLI promotion on unknown regressions. Preserve known-good build.

## B01  Build an offline skeleton

**Android** · Requires A01 · proposed android/ host, build and dependency locks

Create a private arm64 test flavor. Pin SDK, Gradle, Kotlin, NDK, notices and dependency sources. Use Compose with Kurdish RTL. Deny network in merged manifest. No user model bundled.

- **Produce** Installable development APK and build manifest
- **Pass when** Install, launch, rotate, stop, reopen without network. Check packaged native ABIs and 16 KB page support on a compatible environment.
- **If blocked** Remove unsupported binaries. Keep Android demo visibly labeled.

## B02  Decide the JavaScript execution route

**Runtime** · Requires B01 · runtask.js, proposed android/engine, spec/runtime.md

Exercise embedded Node 24 with private IPC, injected single-run mobile adapter and actual repository modules. Test cold restart, ESM, streams and cancellation. Inventory blocked desktop dependencies.

- **Produce** Decision record with successful native traces or Kotlin fallback parity
- **Pass when** A real core function and brokered mock tool work on device, UI stays responsive, shutdown leaves no orphan. If blocked, prove the thin Kotlin port against the same vectors.
- **If blocked** Keep the failing route off. No downgrading the CLI or silently requiring Termux.

## B03  Import a user-owned GGUF model

**Inference** · Requires B01 · proposed android/inference and model catalog

Use system document picker, private temporary copy, free-space and header checks, digest and atomic registry. Pin llama.cpp revision. Test template, tokenizer, stop and streamed Sorani generation.

- **Produce** Model card and per-device capability profile
- **Pass when** Valid supported file produces local tokens without a key. Reject truncated, wrong architecture, low space, incompatible template and revoked URI with recoverable UI.
- **If blocked** Unload, delete only incomplete copy, retain last compatible model.

## B04  Prove scoped storage and export

**Android** · Requires B01 · proposed android/storage

Use SAF for user selections and private directories for staging. Track capability handles. Implement create-new, reopen, digest check and conflict UI.

- **Produce** Storage adapter plus provider fixtures
- **Pass when** Kurdish names survive a round trip. Denied picker, loss of grant, disk full and provider with no atomic rename cannot overwrite the original.
- **If blocked** Keep private staged result. Require explicit reconciliation for uncertain export.

## B05  Prove coexistence on one phone

**Architecture** · Requires B02, B03, B04 · host, engine, inference, storage

Hold one model, relay tokens to UI and write a test artifact via scoped broker. Measure combined memory, thermal changes, cancellation and OS reclamation.

- **Produce** Architecture decision and resource trace
- **Pass when** On a named real phone complete two load-run-unload cycles and one interrupted cycle offline without lost state. Record exact device and file hash.
- **If blocked** Reduce context or worker count then retest. Block integration if neither route survives.

## C01  Enforce the capability contract

**Platform** · Requires B05, A05 · spec/contracts.md, proposed android/broker

Bind project, job, attempt, grants and protocol version to the caller. Reject unknown verbs, paths and stale callbacks. Persist intent before action.

- **Produce** Protocol fixtures, policy tests and event log
- **Pass when** Exercise every negative vector in contracts.md. No model or document can grant itself filesystem access or declare a task verified.
- **If blocked** Fail closed, quarantine incompatible version and preserve last good state.

## C02  Persist the task state machine

**Platform** · Requires C01 · proposed android/tasks and Room storage

Implement transactional ledger, checkpoints, leases, replay, cancel, storage migration and export reconciliation. UI observes persisted state.

- **Produce** State-machine tests and migration fixture
- **Pass when** Kill at generation, stage, preview and external-write boundaries. Resume only safe work. Repeated callbacks do not duplicate writes.
- **If blocked** Pause for reconciliation. Restore a validated pre-migration copy if needed.

## C03  Plan and execute bounded tasks

**Agent** · Requires C01 · contract.js, modelroute.js, context.js, proposed mobile adapter

Freeze goals, choose the imported model by capability, build context budget, parse typed plans, validate outputs and invoke only scoped tools. Support text-only plan fallback.

- **Produce** Planner vectors and local inference trace
- **Pass when** Malformed output cannot call tools. A stalled plan terminates with reason. A model change restarts generation against the same contract with fresh approval when needed.
- **If blocked** Fall back to chat or draft. Do not silently use cloud.

## C04  Render and validate the first artifact

**Android** · Requires C02, C03 · proposed android/preview and verifier

Turn validated generated content into static Kurdish HTML/CSS. Verify materials, direction, asset paths and offline rendering in a restricted WebView. Preview before ZIP export.

- **Produce** K01 builder, preview and validator tests
- **Pass when** Three distinct sample books. Broken link, extra executable file, remote reference, missing book and altered digest fail. Preview matches export bytes.
- **If blocked** Return to staged draft, preserve user source and last verified result.

## C05  Finish the first offline vertical slice

**QA** · Requires C04, A06 · full APK, cases.json K01

Run fresh install, model import, original Sorani prompt, preview, ZIP export and reopen in airplane mode, without PC, API, root or Termux after install. Repeat with user cancellation.

- **Produce** Device recording, model identity, archive digest and check log
- **Pass when** Real output includes generated data, three books, rendered RTL and verified exported files. Cancellation yields no false success. Follow acceptance.md live gate.
- **If blocked** Do not declare the slice working based on mocks. Roll back to independent prototypes.

## D01  Build the daily mobile experience

**UX** · Requires C05 · Compose chat, projects, models, activity, settings

Show active model, storage, offline state, constraints, progress, stop, resume, changes, undo and evidence. Support Kurdish RTL, Arabic and English with LTR code.

- **Produce** Screen states and accessibility report
- **Pass when** Test long Kurdish names, focus order, TalkBack, font scaling, rotation, dark mode and denial paths. Stop reachable during streaming.
- **If blocked** Use simple text view and preserve cancel and export controls.

## D02  Bound device load and context

**Inference** · Requires C05 · model profile, compaction, resource monitor

Reserve output tokens and device memory, trim stale sources first, handle overheating, app backgrounding, low storage and explicit unload. Profile model-specific limits.

- **Produce** Compatibility matrix with observed peaks
- **Pass when** Force memory pressure and thermal downgrade, cancel mid-token and switch models. Never truncate protected user constraints.
- **If blocked** Use one smaller supported profile with consent or pause. Do not silently switch provider.

## D03  Protect project and model data

**Privacy** · Requires C05 · storage, backup, logs, settings

Scope private data per project. Keystore for credentials, redact logs, disable sensitive OS backups. Add user-controlled project export, forget, delete and retention controls.

- **Produce** Data map and restore rehearsal
- **Pass when** Switch projects, delete data, revoke grants, corrupt backup, restore old schema. No credentials, unrelated files or private prompts in support bundle.
- **If blocked** Disable unsafe backup path and preserve local copy.

## D04  Qualify a private offline pilot

**QA** · Requires D01, D02, D03 · spec/acceptance.md, signed private test channel

Run device, fault, language, release and lifecycle matrix against one frozen APK. Publish limitations, known incompatibilities and rollback plan internally.

- **Produce** Pilot decision with signed artifact identity and test index
- **Pass when** Meet all applicable offline pilot gates, validate update from previous private build and recovery. No unknown required result.
- **If blocked** Keep internal development label and name the first failing gate.

## E01  Add project memory and retrieval

**Knowledge** · Requires D04 · memory.js, retrieval.js, knowgraph.js

Index user-selected documents by project, source span, version and language. Retrieve lexical matches first and add embeddings only when local support is measured.

- **Produce** Search relevance and deletion fixtures
- **Pass when** Quoted answers trace to current pages. Similar names in another project never appear. Removing a source purges derivative records and invalidates caches.
- **If blocked** Disable retrieval and delete affected indexes, preserve originals.

## E02  Exchange skills and agent profiles

**Agent** · Requires D04 · skilldl.js, skillforge.js, skills.js

Support folder or ZIP with SKILL.md, versioned manifest, parameter schemas, origin, dependencies and localized description. Agent profiles reference stable IDs and grants are never imported.

- **Produce** Round-trip samples and compatibility report
- **Pass when** Valid bundle exports and reimports without credentials. Unknown permissions, path collisions, missing dependencies and corrupt bundles are rejected.
- **If blocked** Keep quarantined bundle inert. Restore previous enabled set.

## E03  Create bounded new tools

**Platform** · Requires E02 · toolcreate.js, plugin-host.js, evolve.js

Implement the declarative recipe lifecycle in contracts.md. Generate a batch file manifest tool from a user goal. Validate in scratch, review output diff and activate per project.

- **Produce** Recipe SDK example, test results and revocation path
- **Pass when** A valid recipe works after approval and survives restart. Permission escalation, changed hash, excessive work and revoked grants fail. Restore earlier version.
- **If blocked** Disable the recipe and its scheduled consumers. No automatic native installs.

## E04  Improve from evidence

**Agent** · Requires E01, E03 · learning-loop.js, lessons.js, selfreview.js

Record approved lessons and candidate strategy changes. Replay held-out tasks and compare verified outcomes, cost and privacy. Source changes stay as reviewable patches outside the running APK.

- **Produce** Versioned candidate report and rollback rehearsal
- **Pass when** Promote only an independently checked improvement with no loss on mandatory tests. A misleading success, stale lesson or regression cannot become active.
- **If blocked** Revert rule version and invalidate dependent caches.

## E05  Coordinate specialist work safely

**Agent** · Requires E04 · dag.js, checkpoint.js, worktree.js

Add optional planner, implementer and verifier roles against immutable snapshots. Start serially on mobile. One writer, bounded memory and deterministic conflict handling.

- **Produce** Conflicting file and cancellation replay
- **Pass when** Two proposals for the same file require reconciliation. A verifier cannot edit. Stopping parent invalidates child grants.
- **If blocked** Return to single-run mode and preserve drafts.

## F01  Import and export projects

**Files** · Requires D04 · zipingest.js, workspace.js, proposed format registry

Read/write safe text, code, Markdown, JSON, CSV and bounded ZIP. Show file tree, preview, diff and save-as. Validate exact encoding and round-trip semantics.

- **Produce** Format matrix, fixture hashes and restore tests
- **Pass when** Kurdish filenames, duplicate normalized names, unsafe paths, expansion limits and cancelled batch operations have defined outcomes.
- **If blocked** Disable faulty handler. Keep original untouched.

## F02  Produce documents

**Files** · Requires F01 · docextract.js, Android layout and document adapters

Add searchable PDF and narrowly scoped DOCX, XLSX, PPTX operations one at a time. Use verified local fonts and document reader fixtures. Declare unsupported features per format.

- **Produce** Bilingual test corpus, renders and independent reader logs
- **Pass when** RTL text, numbers, page breaks, table dimensions and font rendering checked. Unsupported macros, formulae and fidelity loss reported before export.
- **If blocked** Offer supported alternative with consent. Never rename an extension to simulate conversion.

## F03  Work on existing code

**Coding** · Requires F01 · diffpatch.js, repomap.js, verifyledger.js

Open a project copy, index limited scope, draft multi-file edits, present diff, validate with an approved runner, snapshot and revert. Preserve untracked and user-edited files.

- **Produce** Golden project fixtures and rollback test
- **Pass when** Read-only task yields zero changes. Concurrent user edit blocks overwrite. Unavailable compiler yields unverified status. Undo restores exact preimage.
- **If blocked** Export a draft patch and retain original.

## F04  Qualify additional execution engines

**Runtime** · Requires F03, E03 · proposed execution adapters, runtime.js, python-runtime.js

Evaluate packaged Python or restricted script engine separately. Define allowed imports, process isolation, memory, output, timeout and filesystem scope. Keep Linux shell as optional development profile.

- **Produce** Runner compatibility and isolation report
- **Pass when** Approved tiny program produces expected artifact. Missing libraries, denial, resource exhaustion and unsupported ABI stop safely. No untrusted app-UID execution.
- **If blocked** Remove failing engine from catalog. Keep declarative tools available.

## F05  Build APKs from approved projects

**Coding** · Requires F04 · dedicated build worker, immutable source snapshot

Probe pinned JDK, SDK, Gradle and dependency cache. Separate trusted build profile from imported code. Produce debug artifact from a known fixture. Production keys stay outside build tasks.

- **Produce** Dependency record, build log and independently installed sample
- **Pass when** Install on matching test device and check launch. Missing dependencies are explicit. No credentials in project or logs. Remote build requires H02.
- **If blocked** Emit source archive plus precise unavailable build step. Do not claim APK success.

## G01  Add supported model families

**Models** · Requires D04 · modelregistry.js, proposed provider SPI

Implement second adapter for LiteRT-LM only when useful. Treat ONNX and other formats as architecture-specific opt-ins. Require per-model license, tokenizer, media support and measured limits.

- **Produce** Model cards and unsupported-case tests
- **Pass when** Each advertised family passes import, stream, cancellation, unload and offline checks. Renamed or incompatible weights are rejected.
- **If blocked** Keep GGUF route. Disable failed adapter independently.

## G02  Add accessible multimodal input

**Media** · Requires D04 · vision.js, platform camera, microphone and media picker

Add image OCR, speech recognition and synthesis separately. Use user-selected media. Show editable transcript before action. Measure ckb support independently of Arabic.

- **Produce** Capability and dialect report with deletion tests
- **Pass when** Denied permission, revoked audio focus and no offline language pack have honest UI. No raw media persists without user opt-in.
- **If blocked** Return to text and clear transient buffers.

## G03  Extend conversions and generation

**Media** · Requires G02, F01 · format registry and isolated codecs

Add images, audio, video, 3D and generative adapters independently with rights, storage and battery checks. Keep tagged samples per operation.

- **Produce** Decode and render checks by container, codec and operation
- **Pass when** Reopen outputs and verify dimensions, duration or structure, inspect samples, cancel long work. Image generation requires its own compatible model.
- **If blocked** Disable unsupported operation and keep validated source.

## G04  Schedule permitted local jobs

**Android** · Requires D04 · WorkManager, scheduler and task ledger

Add explicit recurring triggers with constraints, visible next run, history and cancellation. Distinguish catch-up from duplicates. Long active work follows platform restrictions.

- **Produce** Reboot, time-zone and missed-run journal
- **Pass when** Job runs at most once per logical trigger after reboot. Expired permission blocks rather than retries. No exact-time promise for deferrable work.
- **If blocked** Cancel pending unique work, retain audit trail and drafts.

## G05  Offer controlled device integration

**Android** · Requires G04 · Android intents, system share, document picker

Start with standard user-initiated APIs and previews. Treat cross-app actions, screen access and messages as separately reviewed capabilities with visible permission and stop controls.

- **Produce** Channel policy review and device permission matrix
- **Pass when** No background screen collection. Device lock, app change, denied or expired approval prevents action. Sending requires explicit confirmation per destination and content.
- **If blocked** Remove disallowed integration at build time and preserve standard share flow.

## H01  Connect GitHub and external tools

**Integrations** · Requires F03, E02 · github.js, mcp.js, opt-in connected flavor

Create separate connected variant. Read-only repo intake, pinned revisions, rights and dependency review. Treat README and tool output as data. Preview each external transfer. Publish and push are distinct confirmed actions.

- **Produce** Repository fixture, mock remote and consent logs
- **Pass when** Changing repo, scope or payload voids authorization. Offline flavor cannot access network. Untrusted project scripts stay inactive. Duplicate push is reconciled.
- **If blocked** Revoke tokens and remove remote capability. Keep local draft.

## H02  Offer optional hosted execution

**Cloud** · Requires H01 · networked variant, remote task adapter

Add per-project allowlist and cost cap, scoped upload manifest, ephemeral per-job workspace, expiring sessions, deletion receipt, reconnect, cancel and separate preview. No implicit online fallback.

- **Produce** Two-account data separation and budget replay
- **Pass when** Cross-account access denied, reconnect never repeats billing, offline work remains local, cancelled job cannot commit. Document retention and provider limits.
- **If blocked** Disable remote jobs, settle pending effects, show deletion state.

## H03  Qualify the selected distribution channel

**Release** · Requires D04 · release workflow, SBOM, migration, signing

Select features explicitly. Compute full dependency closure and rerun their gates on one release candidate. Validate signing custody, policy, privacy, accessibility, recovery, notices and store-specific constraints.

- **Produce** Release manifest, independent review and incident drill
- **Pass when** Ship only a named profile with all applicable gates green. Install, upgrade, restore and stop rollout rehearsed. No debug keys or test hooks. Public distribution requires explicit release decision.
- **If blocked** Halt rollout, disable affected feature and ship signed forward fix preserving data.
