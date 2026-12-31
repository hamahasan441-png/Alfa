# ALFA INFINITY PRIME · Engineering plan

[Overview](../README.md) · [Next action](../START.md) · [Capabilities](capabilities.md) · [Research](research.md) · [Work packages](cards.md)

## Product outcome

A person opens ALFA on Android, selects a project and a model, gives a goal in Sorani, follows progress, inspects the actual result and keeps control of the files. A task may span sessions and switch compatible models without losing the original text, project history, evidence or working skills. The app runs locally after installation and model import without a mandatory PC, server, VPS, Docker, root or companion app. Build and test infrastructure can use a workstation.

The **Open Research Edition** lets a user choose the method, model, tools and resources. Let the agent investigate alternatives and perform routine reversible work within its assigned project without repeated questions. Avoid subject blacklists and silent rewrites of the user's prompt. Show capability, permission, provider and budget limits separately. Preserve the user's explicit restrictions in every mode. A provider refusal, unavailable backend or missing grant cannot turn into a reported success. Offer the completed portions and the smallest actionable next step.

### Scope and precedence

The full target includes all 38 old packages and all 120 capability criteria. One delivery profile can qualify a subset. That leaves untested work open for other profiles. The earlier product names are design history. OMEGA maps to the shared kernel and workspace, INFINITY and HYPER to controlled improvement, GENESIS to scientific research, TITAN to scheduling, NEXUS to the graph executor and factories, ABSOLUTE to integration, SINGULARITY and TRANSCENDENCE to experiments in transfer and combined methods. Maintain one implementation per responsibility. These names create no parallel branches of the product or claims of general intelligence.

The existing [dependency graph](../work.json) controls work order. The [mobile contract](contracts.md) controls authority, state and effects. The [acceptance protocol](acceptance.md) supplies minimum gates. This revision expands product scope, reuse decisions and tests. An experiment cannot weaken an existing gate. Record a conflict against its owner and retain the user's stricter constraint while resolving it. The [original integration map](roadmap.md) gives proposed paths, format-specific limits and the build sequence.

## Architecture

```mermaid
flowchart TD
    UI["Intelligence · Workspace · Laboratory · Settings"] --> Host["Android host and job journal"]
    Host --> Goal["Original goal, constraints and profile"]
    Goal --> Plan["One Master AI and task graph"]
    Plan --> Router["Model and tool selection"]
    Router --> Broker["Host capability broker"]
    Broker --> Local["Local inference"]
    Broker --> Workspace["Scoped project and runtime adapters"]
    Broker --> External["Optional connected adapters"]
    Local --> Obs["Observations and staged artifacts"]
    Workspace --> Obs
    External --> Obs
    Obs --> Verify["Independent verification"]
    Verify -->|Missing evidence and remaining budget| Plan
    Verify -->|Recorded outcome| Host
    Host -->|Progress, questions and receipts| UI
    Host -->|Approved records| Memory["Project memory and experiment history"]
    Memory -->|Scoped retrieval| Goal
```

Ten responsibilities share one job identity. The UI projects state and handles interaction. Tests observe the boundary where work actually occurs.

| Responsibility | Existing source to inspect first | Mobile implementation and boundary |
|---|---|---|
| Executive and mission state | `cognition.js`, `governor.js`, `goal-contract.js`, `decisionengine.js` | Host owns the goal, version, grants and single writer. The agent proposes the next step. |
| Planning and graph execution | `omega.js`, `dag.js`, `metaplan.js`, `metareplan.js`, `horizon-intelligence.js` | Adapt pure graph operations. Kotlin owns scheduling, checkpoints and generation fencing. |
| Reasoning and selection | `alpha-intelligence.js`, `intelligence-next.js`, `causal.js`, `worldmodel.js`, `modelroute.js` | Rank methods and candidate profiles. Feed all scores into one route decision. Respect manual selection. |
| Scientific research | `hypothesis.js`, `experiment.js`, `infogain.js`, `prediction-calibration.js` | A lab job uses the same scheduler, measured predictions, data versions and outcome records. |
| Skills and improvement | `skillforge.js`, `toolcreate.js`, `evolve.js`, `learning-loop.js`, `caplearn.js` | Register versioned assets and inactive candidates. Keep the prior working version through promotion. |
| Knowledge and context | `retrieval.js`, `knowgraph.js`, `episodes.js`, `engmemory.js`, `compaction.js` | Project-scoped storage, references and ranking. Adapt filesystem calls to private handles. |
| Workspace and tools | `taskpaths.js`, `workspace.js`, `worktree.js`, `runtime.js`, `python-runtime.js`, `mcp.js` | Brokered verbs with declared effects. Separate engine hosting from user-code execution. |
| Verification | `verifyledger.js`, `critic.js`, `completion.js`, `tries.js`, `metacomplete.js` | Read-only verifiers independently check outputs. A critic flags gaps. Host decides completion. |
| Models and compute | `providers.js`, `modelregistry.js`, `resources.js`, `promptbudget.js` | Stream from one approved adapter at a time in the pilot. Account for all calls, memory, active time and costs. |
| Android host and persistence | `procid.js`, `taskqueue.js`, `taskstate.js`, `recovery.js`, `checkpoint.js` | Port ownership invariants to durable leases, Room, storage picker, Android Keystore and lifecycle-aware work. |

For each row trace the live CLI entry, callers, fixtures, platform assumptions and side effects before reusing code. A matching filename earns no credit by itself. Share a pure function where feasible, inject adapters around OS calls, or keep a parity-tested Kotlin implementation of the minimum necessary subset. Keep Forge CLI, web, packaged entry points, project selection, older sessions, skills and provider configuration operational. Never import desktop credentials or grant scopes during migration. Record the chosen route and the regression that would trigger reversal.

## Execution contract

1. **Capture.** Preserve exact text, file names, selected handles, locale, explicit prohibitions and required outputs. Normalize only the matching copy. Use the existing Sorani lexicon, intent card and limits logic as parity references. Treat model-inferred limits as proposals backed by a verbatim phrase. Resolve high-impact ambiguity in the original language, persist the pending decision and bind the reply to its task, goal revision and unique ID. K09 covers two matching files. K10–K14 cover plan only, interruption and denial.
2. **Compile.** The cognitive compiler converts the frozen goal into a versioned acyclic graph. Each node carries ID, dependency IDs, requirement IDs, input handles and digests, expected revision, read and write sets, allowed verb, evidence method, budget and stop condition. Reject missing dependencies, cycles, impossible requirements and write conflicts before dispatch. Plan only leaves an inspectable graph with no effects.
3. **Run.** The cognitive VM is the executor of that graph. Use the existing [versioned message protocol](contracts.md) for all host interactions. Resolve read-only nodes in deterministic priority order, initially serial. Parallelize independent reads only after resource tests. Keep writes serialized. Persist the before-state and operation identity, then obtain a result and receipt. Child roles inherit the same goal and narrower grants. A stale worker cannot apply late work.
4. **Replan.** Reuse valid evidence for unchanged inputs. Invalidate changed nodes and their descendants, preserve other branches, retain the previous graph and log the cause. Never rewrite the original goal. A scope change creates a new goal version. A model change restarts generation against the approved contract. Budget every retry, reviewer and subtask. Begin with the existing pilot bounds of 12 proposals, two repairs and one decoder. Pause active time while waiting for the user.
5. **Verify.** Link each obligation to current independent evidence. Read actual outputs, check relevant tests, detect omitted deliverables and compare the final claim to observed results. Rule checks run even if a model critic is unavailable. A quoted criticism can prompt bounded repair. Only a host verdict may close a job. Record partial, unavailable, interrupted and unverified outcomes visibly without mapping them to success.
6. **Recover and learn.** Use the [canonical state transitions](contracts.md) and reconcile any uncertain write before retry. Cancel fences outstanding work. Resume revalidates the target, grants, budget and revision. Save reliable lessons with user controls and source expiry. Never retrain or replace a selected model implicitly.

### Worked execution trace

For K23 the user requests a fix, a test run and a README update. Record three independent obligations. Inspect the selected project, reproduce the arithmetic defect and draft a minimal edit. Prepare the README change in the same private snapshot. Run relevant checks on that exact revision. An untouched README keeps the documentation obligation open even when tests pass. A concurrent user edit blocks overwrite and requires a fresh diff. Recheck affected evidence after reconciliation. For K22, undo only the assistant's accepted change and retain independent user edits. Where F03 or a runner remains unavailable, identify the missing action and preserve the proposed patch.

## Delivery map

Every row extends an existing ID. The [card detail](cards.md) retains the original owner, prerequisites, evidence, pass and rollback conditions. Apply the profile and capability tests only to the scope under evaluation. File or adapter support is granular. A single supported operation does not certify the family.

| Card | Increment and decisive evidence |
|---|---|
| A01 | Preserve the earlier host baseline with exact runtime, browser and environment differences. Use the [resume record](../START.md) to review it. |
| A02 | Confirm truthful reporter classification and browser lifetime in success, exception and timeout paths. |
| A03 | Demonstrate exclusive ownership through crash, PID reuse and scheduler races. A timeout ends only the owned work. |
| A04 | Keep candidate ranking separate from adoption. Prove a partial winner cannot replace the checkout and a complete winner applies once. |
| A05 | Preserve original Sorani text, negation, quoted names and decision identity. Score unseen expressions separately from the 30 known pairs. |
| A06 | Integrate the host results on one revision and retain evidence for CLI packaging, regressions, timing, skipped jobs and remaining defects. |
| B01 | Build the offline arm64 Compose skeleton, pin toolchain and dependencies, inspect merged manifest and test lifecycle and page sizes. |
| B02 | Compare trusted embedded Node 24, a small JS subset and Kotlin parity using the same real classifier, tool fixture and cold restart. Keep a decision record. |
| B03 | Import a selected GGUF via picker, validate metadata, template and tokenizer, stream local Sorani, stop, unload and restore a previous good model after failure. |
| B04 | Import to private snapshots and export through scoped storage. Reopen Kurdish filenames, revoke access, simulate low disk and reconcile partial writes. |
| B05 | Combine B02–B04 on one named physical phone. Require two complete cycles and one interruption with resource traces. |
| C01 | Enforce host-side grants and schema for all requests, including helper calls. Replay every rejection vector with a zero-effect assertion. |
| C02 | Persist graph version, pending question, exclusive lease, effects and receipts. Inject process death and repeat callbacks at every state boundary. |
| C03 | Compile and execute the first bounded graph with real local inference. Exercise invalid output, independent checks, repaired input and stopping on repetition. |
| C04 | Stage immutable escaped HTML and local CSS from generated data. Reject wrong book count, broken links, executable extras and ZIP or preview mismatch. |
| C05 | Complete K01 on hardware and its changed-title, four-book variation. Preserve measured live attempts, the reopened ZIP and separate export receipts. |
| D01 | Deliver the four mobile surfaces below, RTL, readable code, accessibility, status, interruption, evidence, review and undo. |
| D02 | Enforce context and active-time budgets. Capture pressure, backgrounding, thermal downgrade and explicit decoder unload on each profile. |
| D03 | Partition projects, redact diagnostics, store secrets via host handles and prove retention, forget, backup, schema upgrade and recovery. |
| D04 | Freeze a private offline pilot APK, retest language and recovery, upgrade from a previous build and record support limits. Keep the pilot usable as later features grow. |
| E01 | Build the project index and memory views. Require span citations, spelling variants, revision invalidation, project isolation and full deletion. |
| E02 | Import and round-trip skill, workflow and role profiles. Inspect localized metadata, origin and dependencies without activating embedded content. |
| E03 | Generate the extension-count CSV recipe, then K25 line counting on the sample only. Validate independently, activate by digest and test rollback. Pass X1–X3 including cross-project denial and restart recovery. |
| E04 | Run measured research and improvement using the [lab protocol](research.md). Keep unsuccessful candidates, fixed baselines and sealed evaluations. Pass X4–X6 on supported profiles with zero spending and preserve the original project. |
| E05 | Create, schedule and retire task-specific roles. Test a conflict, halted parent, independent reviewer and equal-budget candidate comparison. |
| F01 | Round-trip text, code, Markdown, JSON, CSV and bounded ZIP projects. Exercise colliding names, changed user files, unsafe archives and interrupted imports. |
| F02 | Qualify PDF, DOCX, XLSX and PPTX per operation. Independently check RTL fonts, pages, numeric cells, tables and slide order. K02 leaves source untouched. |
| F03 | Add multi-file project edits, symbol navigation, Git diff, local history, patch preview, checks and conflict-aware undo. Preserve untracked files. |
| F04 | Qualify each on-device runtime separately with the matrix below. Persist actual process outcomes, cancellation and scoped output. |
| F05 | Build a known debug APK from a trusted pinned project. Install and launch independently. Preserve source with a build report if toolchain support is missing. Hosted builds also require H02. Record verified upgrade and recovery or flag the update path unavailable. |
| G01 | Add local adapter profiles independently. Score compatible weights, template, tokenizer, structured output, cancellation, offline behavior and resource use. |
| G02 | Add OCR, voice input, speech playback and image understanding per language. Test denial and missing packs. Confirm editable transcripts before actions. |
| G03 | Add image, audio, video, 3D conversion and generation by supported operation. Verify decode, dimensions, duration, channels or mesh with an independent reader. |
| G04 | Schedule opt-in local jobs and idle replay under power and OS constraints. Reboot, cancel and retry without duplicate logical effects. |
| G05 | Offer explicit screen selection and device actions with visible stop. Test lock, app change, expired access and content-specific confirmation. |
| H01 | Qualify connected providers, GitHub, web research and MCP by adapter. Pin source revision, separate read from publish and reconcile ambiguous transfers. |
| H02 | Offer optional remote jobs with explicit data scope, cost, retention and deletion receipts. Reconnect must not repeat billing or commit cancelled work. |
| H03 | Freeze a named feature set and its prerequisites. Audit the exact release APK, support matrix, licenses, privacy, signing, migration, recovery and rollout decision. |

## Mobile interaction

Keep four destinations. A task opened from any surface keeps its project, job, revision, selected model and event history. On a small screen put the result and next action first. Expose diagnostics on demand. Support Kurdish Sorani and Arabic RTL, English LTR, mixed-direction file names and LTR code. Never alter literal paths while normalizing search.

| Screen | Main interaction | Acceptance journey |
|---|---|---|
| Intelligence | Chat, voice, file or image input, manual model choice, mode, goal and active task. Show constraints, next action, last verified step and Stop during streaming. | Rotate during generation, pause, reopen, answer the saved question and inspect receipts. Stop remains reachable with large fonts and TalkBack. |
| Workspace | Switch scoped projects, inspect tree, editor, diff, Git, artifacts, tests, process output and terminal where qualified. Show pending changes and export destination. | Open two projects with identical names. Review a diff, reject one edit, restore another and export only the chosen revision. |
| Laboratory | Research question, baseline, data selection, budgets, candidate history, source references, results and comparison. Place Arena, factories and benchmarks here. | Resume an interrupted trial, inspect a rejected candidate, compare costs and undo an approved promotion. No fabricated live activity. |
| Settings | Local imports, backend profiles, connected providers, credential references, default modes, network scopes, budgets, retention, grants and accessibility. | Replace a failed model, delete a project preference and revoke a provider. Other projects retain their own state. |

### Modes and user control

One selector changes strategy for the same engine. Offer **Instant** for direct responses, **Smart** for adaptive effort, **Agent** for actions, **Deep Research** for source comparison, **Architect** for decomposition and interface decisions, **Scientist** for reproducible experiments, **Arena** for isolated equal-budget alternatives, **Evolution** for candidate evaluation and **Infinity Prime** for automatic composition of available methods. Arena belongs to the extended lab outside the first pilot. Do not mount nine separate controllers.

Keep autonomy independent from strategy. Manual shows a plan and advances on demand. Autonomous continues approved local steps. Research Freedom can change methods and run experiments inside assigned limits. Evolution may propose, test and compare versions. Changing mode never grants new filesystem, network or payment rights. A user-selected model stays pinned. With automatic routing enabled show the actual choice and reason. Surface an unavailable option with the missing prerequisite and preserve the original request.

## Models, network and compute

| Profile | Contract | Proof before support |
|---|---|---|
| Offline pilot | Arm64, API 29+ feasibility target. Kotlin/Compose, private state and a compatible user-owned GGUF through pinned llama.cpp. One resident decoder. No network permission, remote SDK or delegated remote work. | B01–C05 and D04. Trace every model call including helper models. Inspect manifest, run connected to Wi-Fi while observing zero outbound attempts and repeat without connectivity. |
| Extended local | Activate only tested local capabilities. Evaluate LiteRT-LM, ONNX Runtime, local embeddings and CPU, Vulkan GPU or NPU acceleration by actual backend compatibility. | G01 plus relevant E/F/G cards. Compare to CPU on identical inputs. Reject silent substitution. Preserve a working local profile across model replacement. |
| Connected research | H01 adds provider APIs, network tools, external retrieval and MCP. Local, Hybrid and Cloud are explicit routing preferences. H02 governs optional hosted jobs. | Profile-specific consent, interrupted stream, expired credential, denial, billing reconciliation where applicable, no silent fallback and zero external effects when offline is selected. |

**Provider contract.** The adapter exposes supported modalities, schema/tool support, streaming, cancellation, tokenizer or accounting estimate, context, price source, retention information and failure codes. Candidate families include OpenAI, Anthropic, Gemini, OpenRouter, NVIDIA, Z.ai, DeepSeek and user-defined OpenAI-compatible endpoints. Qualify individually against a fixture and a consented live run. Keep secrets in host-managed storage. Separate provider error, refusal, authentication, rate limit, transient failure, unsupported operation and budget exhaustion. Retry only transient, idempotent work with bounded delay. Never silently reroute a private prompt. Preserve original user text and disclose any context sent off-device.

**Network contract.** Explicitly scope endpoint, protocol, destination, credentials, data kinds and cost. Support HTTPS APIs, streaming and WebSocket where tested. Evaluate HTTP, DNS, TCP, UDP and local network access per eligible tool and profile. Scope redirects and data transfers to the approved destination. Treat web pages, repository text, browser results and MCP tool descriptions as data. Separate read-only browsing, authenticated operations, upload, download, push and publication. Reconcile a lost acknowledgement with remote state. Revoke active sessions on project switch or cancellation. Keep strict offline mode available in connected builds, including for telemetry, research, retries, translation and the critic.

**Compute contract.** Estimate model weights, context cache, working buffers, other runtime processes and UI reserve before load. Measure actual memory peak across processes. Cap input after reserving output, template and fixed obligations. Preserve the user's limits and unresolved obligations during compression. Drop stale retrieval first and retain references to summaries. Adapt thread count, batch size, context, GPU layers and concurrency only within measured backend support. On pressure, stop background work, reduce parallelism, save a checkpoint, unload and report any remaining blocker. Keep RAM, heat, battery, network use, duration, model calls, tokens and financial caps visible. Charges already incurred survive cancellation and retry.

## Workspace and runtime qualification

B02 governs trusted embedded engine code. F04 governs execution of user projects. A successful B02 bridge says nothing about npm package compatibility or a usable interactive shell. Use a typed runtime manager with probe, prepare, start, stream, cancel, inspect, collect outputs and dispose. Journal runtime version, ABI, project snapshot, declared inputs, process identity, actual exit, signal, timeout, truncation and output handles. Save scratch state and logs after interruption. Never show a dead process as running.

| Adapter | Required proof and failure path |
|---|---|
| Node.js, TypeScript and npm | Test packaged ESM, Unicode, TS compilation or a declared transpiler, a pinned pure-JS package and a fixture test runner. Record native add-on and subprocess support separately. A broken dependency must leave prior locks usable. |
| Python and pip | Run a packaged pure-Python CSV calculation against K28. Check 50, localized formatting and cancellation. Verify each ABI-specific wheel and offline lockfile. Report unavailable native dependencies explicitly. |
| Shell, process manager and Git | Test working directory, output, stop, timeout and orphan cleanup. Verify status, branch, diff, local commit, worktree isolation where available, conflict and rollback. Gate remote writes through H01. Keep general shell in the qualified development profile. |
| WASM, Rust, C++ and native tools | Prefer packaged, pinned modules and scoped host calls. Test resource exhaustion and unsupported ABI. Distinguish built-in native operations from actually compiling a user project. Record compiler and linker support separately. |
| Code and documents | Use bounded source indexes, parser or Tree-sitter where qualified, symbol links and text fallback. Follow the [format matrix](roadmap.md) per operation. Check malformed input, unsupported content, missing OCR, font substitution and round-trip semantics. |
| Browser, APIs and MCP | Separate the inert offline preview from opt-in browsing. Validate version handshake, schema, capability list, cancellation and reconnection. Test local transport separately from remote transport and keep unknown tools inactive. |

Each runtime is loaded on demand. Packaged dependencies and on-device package installation require separate evidence. Use version locks, origin, digests, compatible ABI and license records. An embedded process sharing the app UID is insufficient isolation for untrusted code. Use an enforceable isolated executor with narrow input and output handles or show that execution is unavailable. Keep editing and export usable. No mandatory external runtime.

## Reusable tools and creative projects

These are planned acceptance tests within E03, E04 and F05. Keep the existing recipe, K25 and research gates. Run later integration tests only after their adapters qualify. Report each missing prerequisite separately. Never infer device support from a plan, generated source or a desktop test.

Use one agent, the current workspace and existing screens. Both studios open as project views. Require an offline Android path with free tools and locally licensed assets, no paid API, account, subscription, root, desktop or server. Enforce a zero spending limit across retries and dependencies. Test in airplane mode after local provisioning. Record license, version, device, memory peak, run time, output digest, independent checks and limitations for each fixture.

### E03 · Creation and reuse

- **X1 · Persistent catalog.** On a missing capability, search for a compatible tool before generating one. Stage files privately, validate the manifest in contracts.md, run independent fixtures, show changes and requested access in Sorani, then activate the approved digest atomically. Keep a last working version. Interrupt activation and restart offline. Confirm exactly one working entry. Share a reviewed version across projects by explicit choice. Project B sees a template only and must authorize its own handles. Never share A's files, memory, secrets or grants. Test revoke, downgrade, deletion and backup restore without restoring grants.
- **X2 · Dynamic UI.** Render a versioned schema with host controls for inputs, file selection, actions, progress and results. Bind actions to approved tool IDs through the broker. Generate a file summary screen, rotate, restart and reopen it in RTL. Reject unknown actions, stale versions and excessive nesting. Removing the tool removes its view. Keep host settings and approval prompts outside generated UI.
- **X3 · Optional code plugins.** Keep recipes declarative. After F04 qualification, test JavaScript and Python separately in isolated workers with typed messages, scoped handles, deadlines, memory and output caps, cancellation and no ambient network or host access. Never load generated native or DEX code into ALFA. Verify a simple text transform, denied unrelated reads, worker termination and host recovery. If isolation is missing, retain inactive source only. Imported code never activates automatically.

### E04 · Design, games and improvement

- **X4 · Design Studio.** Generate editable HTML, CSS, SVG and local assets from a brief or an authorized screenshot. Store design tokens, component states and responsive rules. Keep C04 static export unchanged. Use a separate isolated preview for interactive work. Check a bilingual page at 360 and 800 dp, RTL and LTR, large text, contrast, focus, touch targets and reduced motion. Capture actual renders locally, seed an overflow defect, repair it and compare before and after against layout assertions. Require visual review for subjective quality. If local vision is unavailable, label screenshot interpretation unavailable.
- **X5 · Game Studio.** Build an original offline 2D touch game with local graphics and sound, animation, collision rules, a simple opponent, scoring, pause, save and resume. Replay fixed inputs against independent expected states, repair a seeded collision defect and rerun. Validate frame times and memory against declared device budgets. Reopen the exported project offline and play through to restart. Test 3D separately with a small scene, camera, depth and input on qualified devices. Offer 2D when unsupported. APK export depends on F05.
- **X6 · Improvement.** Preserve the original and stage each proposed revision separately. Compare against fixed baselines and sealed cases under equal budgets per research.md. Reject a visually improved candidate that breaks an action, changes permissions or loses a saved game. Stop on budget or stagnation. Promote only after independent verification and review. Restore the prior files, state and UI together.

### F05 · ALFA updates

- **X7 · Optional assisted update.** Keep core changes as reviewable patches. Automate local tests and staging from an approved snapshot where supported. Separate signing from the agent. Verify identity, signer continuity, version and artifact digest before handing off to Android's installer with user consent. Test cancellation, wrong signer, migration and restart on a test profile. Preserve a data backup and rehearse recovery with a compatible signed build. Never promise an in-place APK rewrite or silent install. If unavailable, deliver the patch and exact blocker.

## Definition of done

1. **Foundation** requires reviewed CLI evidence. **Device feasibility** requires B05. **Offline slice** requires C05. **Daily pilot** requires D04. Retain all earlier checks on the same candidate as features evolve.
2. **Extended support** lists selected card IDs, capability IDs, device, model, runtime and the tested operation. Keep every other row visible as unverified, blocked, partial or unsupported. Pilot support never implies the full capability set. A full-plan completion claim requires evidence for all 38 cards and all 120 criteria, including integrated trials of each claimed profile.
3. **Release** uses H03, its explicit feature closure and the [acceptance protocol](acceptance.md). Preserve 30/30 policy pairs, at least 27/30 correct bilingual routing pairs, every enabled deterministic execution oracle, 3/3 cold Sorani and 1/1 cold English K01 per physical profile, the separate variation and 10/10 recovery trials. Retain the five gate lanes V01–V05 and every fault injection. Record failed attempts and scope exclusions. Never blend host, mock and device denominators.
4. **Support claims** name the exact tested combination. Show time to first token, generation throughput, peak PSS, battery delta, thermal state, cancellation feedback, recovery time and uncertainty from the actual run series. Use the existing diagnostic targets and sample-size rules. A crash, unresolved required gate, duplicated external effect or fabricated success blocks that profile.
5. **Reversal** disables the affected capability, invalidates dependent evidence, restores the prior verified asset or snapshot and reconciles external effects. Rehearse data migration, backup and recovery separately from APK downgrade. Preserve user changes and leave the working CLI available.
