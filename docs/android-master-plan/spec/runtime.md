# Runtime engineering appendix

Target a local, offline arm64-v8a prototype on Android API 29 or newer. This is a feasibility target. Record specific device support only after measurements. The app must start without root, Termux, API keys, a desktop companion or an internet connection after installation and model import.

## Evidence boundary

The inspected source is `forge-agent-cli` 178.0.0, Git commit `af0fa8bf6eed46499cc02441965133434dab1068`. Paths and lines refer to that tree. For a different revision, re-map the functions and rerun the probes before modifying them.

A read-only host probe on Node 24.22.3 reproduced five results with injected data. These are unit-level observations.

| Input | Observation | Consequence for the mobile design |
|---|---|---|
| `runTask` with explicit single mode and injected runner returning INCOMPLETE | Runner called once | An existing integration point supports a mobile runner. |
| `exitCodeOf` on that result | 0 | Never derive completion from an exit code. |
| `detectFailureShape("ℹ pass 1 ℹ fail 0")` | `test_failure` | Correct the verifier before reusing textual evidence. |
| `attemptPassed` with TIMED_OUT, exit 1 and usable passing check | true | Introduce a stricter, separate decision to apply a candidate. |
| Equivalent requests for a repository audit and PDF in Sorani and English | SMALL versus MEDIUM | Pass the same normalized intent and required outputs to planning. |

The earlier host audit recorded **339 of 342 suites passing** and **80 of 82 benchmark cases**. The previously demonstrated candidate patches were exercised on a separate copy. Re-establish baseline results in a clean checkout. No Android execution, model inference, runtime performance or compatibility is established by these figures.

## Host regression work

Use disposable private test homes and temporary projects. Preserve the user's checkout. Capture the Node version, OS, revision, full command, stdout, stderr, status, duration, skips and timeouts for each test. Remove any credentials from saved output. Run each failing case before and after the edit.

| Source | Required change and rejection cases |
|---|---|
| `verifyledger.js:234–254,282` | Recognize standalone TAP and Node spec reporter zero-count fields, including collapsed summaries. Test `# fail 0`, `ℹ fail 0`, nonzero failures, a real error adjacent to zero counts, timeout, signal, truncated output and nonzero exit. Never erase genuine failure evidence. Extend `tests/test-controller-convergence.mjs`. |
| `tries.js:178–184,256–266,297–304` | Separate candidate ranking from automatic application. Preserve rank diagnostics. Require successful final status, complete requirement coverage, relevant fresh verification, no timeout, abort or error and an unchanged destination before automatic application. Otherwise preserve patch for review. `tests/test-tries.mjs:118–120` explicitly allows some incomplete or unchecked candidates to rank. Add a two-output test where only one output passes and prove checkout bytes remain unchanged. Document the behavior change. |
| `runlog.js:146`, `taskqueue.js:165,185–191` | On supported Linux hosts compare stored process birth identity and PID, treat zombie state as terminal, distinguish permission denied from absence. Unknown identity must prevent duplicate starts and offer reconciliation. Exercise a live orphan, exited child, recycled PID and unavailable procfs. Repeat `tests/test-audit-recovery.mjs` with and without orphan reaping. Use durable ownership on Android. |
| `tests/test-v97.mjs:343`, `browser.js:894` | Retain the same context and close the browser in a finally block. Require natural process exit on both success and exception. |
| `tests/run-all.mjs:485–508` | Signal a process group only when created and owned by the runner. Fall back to the owned child if group signaling fails. Cancel escalation on exit. Test hang, nested child and unaffected sibling. A timeout remains a test failure. |
| `checkcmd.js:57,102,147` | Recognize `--memory-reservation 512m` and `--memory-reservation=512m` for Docker and Podman. Check valid test commands and ordinary commands. Keep unknown commands unverified. Parser coverage does not require running containers. |
| `classify.js:30,175,211`, `meta.js:576` | Normalize Sorani spelling only for intent matching. Preserve literal file names and user text. Add paired audit-to-PDF, read-only and edit fixtures in `tests/test-audit-routing.mjs`. Match constraints and outputs across languages. |
| `benchsuite.js:97,2356` | Record the existing 120 ms desktop budget separately from Android cold start. Repeat on an idle reference host and report dispersion before changing import structure. Retain the original gate. |

Run these commands from the repository root in an isolated environment, with an independent outer timeout while testing the runner itself. Repeat focused regressions on Node 20, 22 and 24 for compatibility with the declared engine range. Use supported, patched versions for distribution.

```sh
set -eu
node --version
git rev-parse HEAD
node tests/test-controller-convergence.mjs
node tests/test-tries.mjs
node tests/test-audit-recovery.mjs
node tests/test-v97.mjs
node tests/test-audit-routing.mjs
npm run build:single
node scripts/measure.mjs --out "$(mktemp -d)"
npm test
```

Include any newly added test files in the runner manifest. Inspect the JSON case IDs and compare failures by name. A passing build alone only exercises packaging. Record unrelated existing failures explicitly and keep their affected features disabled until resolved.

## Source boundaries and replacements

| Inspected dependency | Action for the offline profile |
|---|---|
| `package.json:10` requires Node ≥20. `forge-boot.js:22–26` enables caching and launches the CLI. `forge.js:81,86` can exit the process. | Build a dedicated ESM entry, keep CLI entry points out of the mobile bundle. Disable compile cache initially. Compile and package a pinned arm64 Node 24 runtime. |
| `runtask.js:100–114` accepts a runner. `core.js:299,332` loads the meta controller. | Use explicit single mode, inject a platform-limited runner, propagate the event callback and abort signal. Keep one runnable task per engine. Reuse classification, plan and evidence logic after auditing imports. Controller resumption is desktop-specific. |
| `agent.js:540–564,715,750–776,980,1450–1451` discovers sources, opens logs, loads plugins, creates desktop tools and probes Git. | Extract reusable loop operations behind injected ports. Avoid importing the unrestricted runner on startup. A test double proves the seam only. Require the actual Alfa planning and verification path for acceptance. |
| `agent.js:415,1821`, `providers.js:132,1781,1858` invoke provider, retries and failover. | Supply a local provider through the broker for every call, including planning and repair. Accept a model handle, bounded messages, generation limits and cancellation. Return response, usage and typed failures. Disable discovery, online failover and telemetry. |
| `sourceresolve.js:972`, `datadir.js:49,66`, `securefs.js:49,155,223` assume paths, global cwd and conditional Linux descriptor semantics. | Pass immutable workspace and snapshot handles. Kotlin reads granted URIs, stages private copies, validates relative paths and controls export. Disable process-wide directory changes. No model-supplied absolute paths or URI-to-path conversion. |
| `tools.js:1324`, `runtime.js:126,359`, `mcp.js:869`, `plugins.js:250` launch shell, ps or external programs. | Exclude these routes. The broker exposes only the narrow, versioned operations needed by the task. Skills cannot silently activate code. |
| `tries.js:139,157`, `taskqueue.js:224`, `worktree.js:491` launch child executables. `docextract.js:490` starts a JS worker. | An embedded library provides no guarantee of a runnable Node binary or worker support. Use host scheduling and private staged revisions. Disable parallel attempts, Git worktrees and worker-based extraction until each has a tested mobile adapter. |
| `security-mode.js:22–27` honors environment overrides outside production. | Build with enforced production policy. Never merge workspace settings into permission decisions. Disable ambient plugin discovery and fail closed on missing policy. |

## Embedded runtime decision

1. **Pin provenance.** Evaluate [DSH's engine contract](https://github.com/jackwener/DSH-Android/blob/main/docs/ENGINE-CONTRACT.md) as a design reference and [Node mobile recipes](https://github.com/fogtape/nodejs-mobile) as a build candidate. Independently validate the Node release, source, patches, licenses, checksums, ABI, native transitive dependencies and reproducible build instructions. Confirm full Unicode/ICU behavior on Sorani strings. Do not fetch an executable or JS engine during first launch.
2. **Prove the bridge.** Ship trusted ESM with the app, loading only an approved immutable module graph. Start the engine in a private non-exported service process. Keep model decoding off the UI thread. Exchange bounded frames over private IPC. Never use public listening ports. Kotlin owns operation validation, authorization, journals and side effects. An ordinary separate process may share the app UID. It cannot safely host untrusted plugins.
3. **Prove lifecycle.** Test cold start, rotation, cancel during generation, rebind, service death before and after a write, stale responses, invalid frames and loss of storage permissions. Retain one Node instance per engine process. Restart that process if teardown cannot be proved. Reject stale generations. Reconcile already-recorded operations before retrying. Do not replay an uncertain export.
4. **Prove packaging.** Inspect the final merged manifest and APK, verify arm64 libraries and 16 KB page compatibility on applicable devices. Run at minimum on the API floor and a current API, including a real target phone. Record device, SoC, RAM, ABI, OS, page size, APK size, model hash and memory peaks. A mock bridge cannot satisfy this gate.
5. **Prove a user outcome.** Offline, import a compatible GGUF through the picker, request a static Sorani website, inspect the rendered RTL preview, export ZIP, reopen independently and compare required files and content. Also test a missing asset, unsupported model, denied export and cancellation. Preserve source files in every negative case. Verify no remote attempt or unexpected tool activation.

**Failure path.** If the pinned Node runtime fails packaging, startup, lifecycle, policy or memory gates, retain its traces. First remove nonessential desktop imports and retest. If still blocked, isolate a small pure JS subset behind the same contract and test a supported JS runtime, or port those operations to Kotlin with parity fixtures. Require identical intents, denials, evidence and artifact outcomes on the same fixtures. Document the resulting reuse and obtain architectural review before replacing core logic. Keep the desktop CLI working. A failed gate cannot silently introduce Termux, root, cloud delivery or broader permissions.
