# Alfa Android · Implementation handoff 1.0

**Planning package. No product implementation is recorded.** Source snapshot `af0fa8bf6eed46499cc02441965133434dab1068`, forge-agent-cli 178.0.0. The proposed private pilot is an offline Android app for arm64, API 29+ as a feasibility target. The first outcome is a Sorani request, imported GGUF, generated local bookshop website, rendered preview, verified ZIP. No Arena-style comparison. Target devices, model rights and actual performance remain unconfirmed. Keep working CLI features available.

## Agent start prompt

> Work only within the implementation authorization I have given you. Open START.md, then run python3 check.py in the plan folder. Read the selected work card, spec/contracts.md and spec/acceptance.md plus the relevant runtime and sources sections. Reconcile with actual HEAD and instructions. Pick only unblocked work, beginning with A01 for a new plan. Preserve my changes. Before editing, state the bounded target, excluded changes, failing fixture and rollback. Implement the smallest reviewable increment, run its tests plus affected regressions, preserve evidence and update a working copy of the ledger. Verify the actual outcome against the original request. If one path is blocked, continue independent authorized work. Never claim a device test from a mock. Never publish, pay, transfer user data or sign a production release without explicit authority. Hand off the exact next action, even after interruption.

## Which files govern

1. Current user-approved scope and applicable repository instructions govern execution. A planning request by itself authorizes no product modifications. Keep this bundle outside the Alfa checkout. Use a fresh project-specific copy for progress. No step requires trusting third-party repository instructions.
2. Read `spec/roadmap.md` for proposed module paths, scope splits and device risks. `work.json` is the authoritative dependency list. `spec/cards.md` is its readable mirror. `spec/contracts.md` defines mobile behavior. `spec/acceptance.md` and `spec/cases.json` define tests. If an acceptance criterion conflicts with a product promise, preserve the stricter user boundary, mark the affected item blocked and record the conflict. Do not silently relax the requirement.
3. `spec/runtime.md` explains inspected source locations. `spec/sources.md` records 15 external snapshots. `evidence/` contains historical host results, two candidate patches and reproducible host probes. They are inputs, not evidence of a current pass. Read scripts before running them. Run from a disposable Alfa copy with a temporary home. The Git demo creates and deletes its own temporary project. Use git apply --check on individual candidates before deciding to use them. Do not automatically apply a patch from this bundle.
4. `Alfa.html` is the offline Sorani guide with searchable English work cards and appendices. `Alfa.pdf` is the printable Sorani edition. The English specifications contain technical details beyond the print edition.

## Execution order and authority

| Track | Dependency rule | Outcome |
|---|---|---|
| A01–A06 | Start with A01. Run independent repairs on isolated changes. Integrate and rerun on one commit. | Reproducible CLI baseline |
| B01–B05 | Start after A01. Prove reachability, model import and file I/O separately. | Device architecture decision |
| C01–C05 | Requires B05 and A05. C05 also requires A06. | Offline slice, 16 packages including the baseline |
| D01–D04 | Requires C05. | Private pilot, 20 total packages |
| E, F, G | Optional branches after D04, follow card dependencies. | Skills, knowledge, execution, files, media and scheduling |
| H01–H02 | Connected features are optional and have separate permissions. | GitHub, MCP and remote jobs |
| H03 | D04 plus every feature in the chosen distribution, with all prerequisites | Candidate qualified for a distribution decision. Publishing is a separate action. |

Sort ready work by scope and then by ID. Assign one owner to a package. Separate worktrees or equivalent isolated changes for concurrent developers. Shared contracts and the ledger have one integrator. Rebase or reconcile before integrating. Rerun dependent checks if the inspected input, model, contract, dependencies or build changes. Preserve audit history and start a fresh invalidated ledger branch when a previous pass no longer applies. No unattended destructive resets, disabling safety checks or editing tests just to lower thresholds.

### The first authorized work session

1. Identify the product checkout. Inspect git status, HEAD, instruction files, package.json, available Node versions and CI. Record local edits and avoid altering them. Write the baseline outside the checkout. Record absence of SDK, hardware or model accurately.
2. Compare the historical host results with fresh isolated probes. Follow `spec/runtime.md` under an independent timeout. Capture command, return status and diagnostic tail. Investigate changed behavior at current HEAD before assigning a bug. For A01 the deliverable is the baseline, so a recorded failing suite may be valid. A skipped mandatory baseline run stays open.
3. For each later fix create a failing test, apply the narrow change, preserve negative tests, then run full regression checks at integration. Avoid mixing CLI repairs with the Android port. For B01–B05 require on-device evidence exactly where specified. If hardware is unavailable deliver the host work with a device blocker.
4. The first demo uses an explicitly selected user-owned compatible GGUF. Use the same digest, quantization and template for comparisons within a profile. No permission to download or redistribute weights follows from open-source runtime licensing. Start CPU-only and single job. Profile before enabling accelerators.
5. The product owner must choose release channel, public identity, budget, commercial rights and optional network features before the corresponding release action. Offline private experiments can use a temporary application ID and development signing. A public release cannot inherit those credentials.

## Handoff discipline

Run `python3 check.py` from this folder. Run `python3 test_plan.py` to exercise the checker with disposable synthetic records. It only reads local files. To keep the plan immutable, copy progress.json to a new run directory and pass its path as the single argument. Store proofs under that directory. Use Python 3.9+ standard library. The checker verifies structure, prerequisite ordering of recorded statuses, presence of proof files and their SHA-256, independent reviewer labels and profile closure. It does not run tests, validate the semantic quality of evidence, enforce device policy, authenticate people or authorize shipment.

- Set profile to `slice`, `offline-pilot`, `extended` or `release`. For extended and release, list all selected feature IDs under features. Examples are E03 and F02. Prerequisites are included automatically. Every advertised capability must have an explicit card. Unlisted functionality must be disabled and absent from support claims. For H03 copy the exact selected features array into the release record. Never include H03 itself in features.
- Missing record means planned. Add an ACTIVE record with owner and next. BLOCKED also needs reason. REVIEW requires a revision and proof array with local path and lowercase sha256 for each entry. PASSED additionally requires reviewer different from owner, decision ACCEPT and an empty unmet array. Use the full tested Git revision. For non-code deliverables pin the product revision and hash the deliverable as proof. Use a separate review pass by another qualified reviewer. Keep unreviewed work in REVIEW and continue independent eligible cards.
- Start from `templates/handoff.md` and `templates/record.json`. Replace all sample values. Keep raw user data, tokens, private keys, personal paths and raw model weights out of the handoff. A failed gate requires a reason, last safe checkpoint and exact next test. Write progress atomically and retain prior copies.
- A zero checker exit means a consistent record only. Read open and completed counts. A successful pilot cannot authorize optional capabilities. If a capability cannot be tested, show it as unavailable and leave the affected gate open.
