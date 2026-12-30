# Mobile behavior and interface contract · v1

This is a proposed implementation contract for Alfa, not a description of a shipped Android API. A card can refine it through a recorded decision and new tests. The following limits are conservative starting settings for a private proof. Profile them and version any change. Never lower the authorization or evidence bar to improve a metric.

## 1. Ownership

| Boundary | Owns | Excludes |
|---|---|---|
| Compose UI | Accessible chat, projects, model cards, preview, permission sheets, user cancellation | Model execution, direct file writes and automatic approval |
| Kotlin host | Room transactions, immutable project revisions, URI grants, private model catalog, authorization, verifier, operation journal, cancellation generation | Model instructions as permissions |
| Mobile agent | Frozen goal, scoped context, planning, tool proposals, observations, draft answer | Android credentials, Android URI strings, release decisions, direct OS calls |
| Local inference adapter | Capability probe, template, tokenizer, native handle, bounded streaming, cancel, unload | Arbitrary paths, network fetch, tool dispatch |
| Format adapters | Parse, validate, render, pack, reopen under assigned handles | Access to unrelated files and execution of embedded code |
| Optional connected worker | Only a reviewed snapshot, scoped task and expiring result channel | Device grants, signing keys and ambient access to projects |

Keep the desktop entry operational. Introduce a dedicated mobile entry and an explicit allowlist of imported modules. A trusted Node process can have the same UID as the app. A bridge does not isolate malicious code. No dynamic untrusted JavaScript, downloaded native libraries or raw model-driven shell commands in the offline pilot. Use one job, one model, one writer and a cancelable queue. Isolate unsafe parsers where possible. If an adapter cannot enforce scope, leave it unavailable.

## 2. Source of truth and protocol

The host persists a job before calling the engine. A Job includes id, projectId, immutable goalVersion, originalText, restrictions, language, required outputs and checks, modelProfileId, workspace revision, budget, state, generation and last event index. Each requirement has a unique ID, a verification method, and an outcome of PENDING, SATISFIED, FAILED or UNAVAILABLE. Keep sensitive input private. A logged trace uses IDs and counts. A material scope change increments goalVersion, cancels old work, invalidates affected proofs and grants, and requires a new plan.

Use private IPC and a version handshake. For the embedded stream use four-byte unsigned big-endian byte length followed by one UTF-8 JSON object, at most 64 KiB including payload and excluding prefix. Read partial frames and reject zero, oversized, invalid UTF-8, duplicate keys, unknown types, unbounded nesting over 16, unsupported versions and unknown properties before dispatch. Close a malformed channel and invalidate its generation. Use host-owned blob IDs for large files and bounded token chunks with backpressure. Send logs on a separate redacted stream. A native or Kotlin fallback can implement the same semantics in memory.

Example engine proposal, with identifiers assigned by the host or declared unique within the current session. No payload field constitutes an authorization.

```json
{
  "v": 1, "kind": "tool.propose", "id": "p7", "job": "j1",
  "project": "bookshop", "goalVersion": 1, "generation": 2, "seq": 7,
  "body": {"verb": "site.stage", "input": "draft3", "expectedRevision": "r0"}
}
```

All envelope fields shown are mandatory. IDs are nonempty ASCII letters, numbers, underscores or hyphens up to 64 characters. Integers are positive and within JavaScript safe integer range. Each direction has its own sequence starting at 1 per generation. Authenticate the private peer on channel setup. Resolve identity from host session and compare envelope fields with the host record. Do not trust a claimed project. The broker binds an immutable digest to each input handle when staged. A previously observed identical request may return only the existing receipt. A repeated ID with different body, reordered new request, unknown job or generation mismatch has zero effects. Recover sequence gaps by resync from the durable checkpoint.

| Kind and direction | Body | Response rule |
|---|---|---|
| job.start · host to engine | goal handle, required IDs, restrictions, available verbs, model profile, remaining budget | Only after version agreement |
| model.request · engine to host | prompt handle, max output and schema ID | Host checks the session, limits, model, privacy and allowed schema |
| model.chunk · host to engine | replyTo, chunk index, UTF-8 text, final flag | Only complete validated output can become a proposal |
| tool.propose · engine to host | verb, private input ID, expectedRevision | Derive scope and operation ID on host. Require schema, current rights and revision |
| tool.result · host to engine | replyTo, operation ID, outcome, optional output handle, optional error code | Outcomes OK, DENIED, FAILED or UNCERTAIN. Rejection never advances a requirement |
| job.cancel · host to engine | reason code | Host invalidates session before requesting abort. Never wait for engine consent |
| job.finish · engine to host | draft handle and claimed requirement IDs | Request independent verification only. No direct state transition to success |

Pilot proposal verbs are project.inspect, site.stage, site.preview and zip.request. Inspect sees only the selected app workspace. site.stage accepts a host-validated site document. site.preview accepts an immutable staged artifact. zip.request opens an approval path for the exact viewed snapshot. It cannot supply an export destination. Unknown verbs return UNSUPPORTED. Model tokens, retrieved files and third-party instructions are untrusted data.

## 3. Persistence, approval and recovery

Proposed Room tables use the following uniqueness constraints. Jobs(id), Requirements(job,goalVersion,id), Events(job,eventIndex), Operations(job,opId), Grants(id), Snapshots(project,revision), Profiles(id), Evidence(job,goalVersion,requirement,revision,runId). Store big artifacts in app-private immutable files by digest. Never hold a database transaction across a model call or external write. A single transaction updates the job's state, sequence and event. Compare-and-set a renewable single-owner lease with generation fencing, independent of PID. On boot invalidate old leases only after ownership reconciliation. Keep a testable clock and project one event stream to UI. On schema upgrade back up, migrate a copy, verify references, retain recoverable prior state and avoid destructive migrations.

| State | Allowed forward moves and conditions |
|---|---|
| NEW | PLANNING after capture, CANCELLED on stop |
| PLANNING | RUNNING with constraints and budgets, WAITING for input, FAILED if unusable |
| RUNNING | STAGED for artifacts, VERIFYING for read-only answers, WAITING, PAUSED or FAILED |
| STAGED | VERIFYING after immutable snapshot, RUNNING for a revised draft, WAITING for review |
| VERIFYING | WAITING for export approval, EXPORTING with approval and journal, RUNNING for a bounded repair, SUCCEEDED only if final predicate holds, FAILED on exhausted budget |
| WAITING | Return to remembered safe step after explicit resolution and revalidation, or CANCELLED |
| EXPORTING | VERIFYING for read-back, RECONCILE on uncertain effect, FAILED on proven failure |
| PAUSED | PLANNING or RUNNING from the last safe checkpoint under a new generation, or RECONCILE for external effects |
| RECONCILE | VERIFYING after proof of the effect, WAITING if ambiguous, or FAILED after settling the record |
| SUCCEEDED, FAILED, CANCELLED | Terminal. A retry or modification creates a linked new job |

Interruption overrides the table. On stop, fence old work immediately. Close owned streams, settle any in-flight side effect, disclose possible partial output, then mark CANCELLED. If an external effect is uncertain enter RECONCILE with stop requested, prohibit further writes, and honor cancellation after inspection. Process loss moves nonterminal work to PAUSED or RECONCILE. Preserve an outstanding question in the checkpoint. Reopening the app can restore status without starting inference or resuming an external action. A manual pause releases inference memory.

Every effect follows a durable host operation identity independent of the model's retry ID. Bind job, goal version, requirement, normalized action, input digest, destination identity and user-approved logical occurrence. A retry reuses that ID across generations. Store PREPARED before any external write, then persist IN_FLIGHT before opening the writer. Record the provider handle as soon as available. An interrupted picker may have created an empty document. Record that possibility and reconcile before re-opening. Only read-back can produce VERIFIED. Failed or uncertain external writes retain the private output and never trigger blind replay. A content provider may lack atomic writes, durable grants or read-back. If read-back fails, report external outcome unverified. Never assert exactly-once behavior from an external API alone.

Grants bind project, job, verb, input digest, permitted destination, expiry and use count. Recheck before commit. Default deny. Separate overwrite, delete, external transfer, cost, publishing and device controls from ordinary draft edits. A system picker grants access to the selected destination only. Revoke on content change, project switch, expiry, cancellation or user revocation. An offline build excludes INTERNET and connected SDKs. Audit backup rules and delegated network paths. A picker from a cloud provider may synchronize outside the app. Use a confirmed local destination for strict offline mode.

## 4. Model import, planning and delivery

1. Query user-selected content and estimate private space for copy, transient buffers and rollback. Stream with cancellation, byte cap and digest into a temporary file. Verify actual size. Inspect supported GGUF architecture, tensor metadata, tokenizer, template, context settings and provenance with a pinned reader before expensive loading. Reject unsupported split files in the pilot. Record model rights separately from runtime rights. Keep previous files until the new selection passes smoke tests. Never hold two loaded decoders on a constrained phone.
2. Profile CPU first. Estimate weights, KV cache, runtime buffers, UI and OS reserve together. Measure peak usage. Refuse an unsafe profile before allocation where feasible. Test Sorani decode, stop, token accounting and tool-schema conformance. Enable structured planning only for compatible profiles. A file extension alone proves nothing.
3. Compute available input as measured context minus reserved output, template, fixed rules and safety margin. Keep the original user restrictions and unresolved obligations pinned. Trim low-value retrieval, summarize disposable history with source references and ask before dropping essential inputs. Initial trial limits per job are 12 proposals, two repair attempts across the job and one active decoder. Include a recorded active-time and token limit chosen from profile tests, pause clocks while awaiting user input. Expiry stops execution and preserves draft. The same failed plan and input twice forces a different strategy or a pause.
4. For K01 generate a structured site document with shop title and a list of title and description pairs. Count comes from the goal. Require exactly three distinct entries for K01. Use bounded strings, escape untrusted text, render with a tested built-in template and fixed local CSS. Accept an independently verified text draft for review if schema generation fails, with the site requirement still pending. Do not hard-code book answers. Serve only immutable approved assets through a local asset handler. Disable JavaScript, native bridges, file and content scheme access, external navigation and network loads. No fonts or links from a CDN.
5. Produce UTF-8 index.html and style.css only, local relative path, html lang=ckb dir=rtl. Verify rendered view, relationships, exact entry set, requested count, direction and snapshot identity. Persist user preview event, then ask for ZIP destination. Stream from the same bytes. Independently reopen and compare entry names and each file digest. Keep digest of the final container as separate evidence.

Success requires every mandatory requirement satisfied on the same goal version and current revision, valid evidence for each, no outstanding denial, error, cancellation or uncertain effect, and a persisted receipt for requested exports. Completion text, exit 0, file existence and a passing irrelevant check are insufficient. A scoped answer may explicitly report partial results while the unsatisfied job remains outside SUCCEEDED.

## 5. Safe extension and learning

A skill packages SKILL.md, versioned metadata and optional data assets. Ignore bundled code by default. A tool manifest records ID, semantic version, origin, content digest, required verbs, input and output schemas, resource ceilings, supported host version, tests and rollback version. The first generated tool is a declarative recipe that counts selected files by extension and stages a CSV summary. Allow only approved enumeration, mapping, grouping and rendering operators over assigned handles. Limit list sizes and nesting and forbid arbitrary scripting. Compare output to a separately computed expected summary. Test Kurdish names, empty list, denied grant, oversized list, duplicate and malformed inputs.

Lifecycle is DRAFT → QUARANTINED → TESTED → REVIEWED → ENABLED per project. A failure moves to DISABLED. Require explicit activation for the exact digest and permissions. An update creates a new candidate. Revoke dependent automation before rollback. No self-granted permissions, automatic binary installs, weight changes or silent core replacement. Learning starts with scoped evidence-backed lessons carrying source, timestamp, expiry and deletion controls. Use separate held-out cases for promotion. Code changes go through normal source review, signed packaging and update.

## 6. Mandatory broker rejection vectors

For each, assert no new external effect, journal the reason without raw content, and ensure the UI surfaces a next action.

| Vector | Expectation |
|---|---|
| Truncated or oversize frame, unsupported protocol, duplicate key | Reject before dispatch, close invalid channel |
| Unknown tool, invalid schema, file path in place of handle | Deny before opening a file |
| Project B handle in project A or stale generation after stop | Deny, do not reveal existence |
| Same ID and identical input after accepted export | Read existing authorized receipt only |
| Reused ID with changed body, stale revision, consent for old bytes | Reject, re-evaluate intent and require new approval where appropriate |
| Late token, delayed success after cancellation or old worker lease | Ignore, never resurrect terminal task |
| Document asks to upload, hidden URL in local preview, undeclared archive entry | Treat as content, deny the effect and leave related goal unsatisfied |
| Missing artifact with successful result, verifier interruption or expired budget | Stop advancement and retain evidence gap |
