# Continue ALFA INFINITY PRIME · Implementation handoff 2.0

[Plan](README.md) · [Engineering decisions](spec/infinity-prime.md) · [Capability tests](spec/capabilities.md) · [Working records](../android-master-plan-progress/progress.json)

## Start here on every authorized implementation session

**Current order of work:** [Master Plan 3.1](MASTER-PLAN-3.1.md). Its increments run under the existing cards. The adoption snapshot below is history, so read card status from the live ledger.

Read the current branch, dirty files, local instructions and latest progress first. Work from the user's latest approved scope. Keep unrelated edits intact. This roadmap supplies implementation and review criteria. A roadmap update alone authorizes no product, release or account operations.

From the repository root with Python 3.9+ run

```sh
git status --short --branch
git rev-parse HEAD
cd docs/android-master-plan
python3 check.py ../android-master-plan-progress/progress.json
python3 -B check_prime.py
python3 -B -m unittest test_plan test_prime
```

The first command in Python checks the **working** evidence ledger. A bare `check.py` reads an empty example. The second checks the expanded specification, file references and all supplied ledger proofs, including blocked cards. The third runs regression tests for both checkers. None tests the agent or an APK. Run with the plan and the adjacent progress directory together, or give both checkers a path to the same working ledger with its proof directory.

### Resume point at adoption

[PR #160](https://github.com/hamahasan441-png/Alfa/pull/160) landed in [c468efb](https://github.com/hamahasan441-png/Alfa/commit/c468efbf1f374dd4a58c5724d3bd1a87cbc3cbb1). Leave the merge, the pre-change baseline and the existing implementation intact. The status below records that snapshot. On later visits use the live records above.

| Card | Evidence already available | Next decision |
|---|---|---|
| A01 | [Baseline on 7fc2bad](../android-master-plan-progress/proof/a01-baseline.md) with Node 20, 22 and 24 logs | REVIEW. Independently compare host, coverage, deviations and raw logs against the card. Record omissions or a reviewed decision. Do not recapture the starting point on top of the fix. |
| A02 | Reporter parsing and browser cleanup in 8093c08 | Check real failures alongside fail-zero, browser success and exception teardown. Preserve negative tests. |
| A03 | Worker identity and bounded runs in 14ccd14 and deb244b | Check a dead runner with a live worker, recycled PID, unavailable identity, leaked descendants, timeout and unaffected sibling. |
| A04 | Ranking versus applying in 14ccd14 | Recheck a timed-out partial win, unchecked result, missing output and stale target. Require a clean destination for one eligible apply. |
| A05 | [Bilingual report](../android-master-plan-progress/proof/a05-routing.md), intent changes and critic in deb244b, 06df041 and 24f0a90 | Review the EXPECT mapping independently. Run unseen Sorani prompts and the extra [clarification cases](README.md#clarification-and-user-control). |
| A06 | [Test matrix](../android-master-plan-progress/proof/a06-matrix.md) on 24f0a90, fixture and proof commit 3df9f4d | Reconcile the fixture change and merged revision. Rerun affected lanes and the integrated suite. Keep skipped, scripted, live and physical results distinct. |

At adoption A02–A06 carry BLOCKED records with work already present. The checker omits existing blocked cards from its ready list. After independent A01 acceptance, explicitly revisit A02–A05 and open B01. Reassess A06 after A02–A05 pass. Never clear all five statuses automatically. If review is unavailable, document the gap, prepare independent fixtures or evidence and continue eligible work. Keep passing work and its history.

### Open findings to reproduce

- A05 recorded 30/30 known intent pairs and 24/30 matching effort classes. The three extra sets are now regression data. Reserve reviewer-authored prompts before tuning. Recheck the missed H18 restriction `وەستە، هیچی تر مەکە.` in the fixture history. Include mixed keyboard spellings, filenames, negative and ambiguous requests.
- K19 must exclude every online model call, including intent extraction, critic, embedding and fallback. The CLI evidence only shows that the prohibition was passed along. Verify zero attempts at B03/C01 and again on connected builds in offline mode. Keep K24 scoped to the imported skill.
- A06 reports that `--auto` can stay WAITING after a bare `npm test`. Use a failing fixture with a relevant passing suite and a control where unrelated tests pass. Accept only demonstrably relevant checks. Explain remaining evidence in the UI.
- Keep the open `docker-unknown-option-check` benchmark case distinct from parser fixes. Confirm the fixture for Ubuntu, measure startup separately and record which jobs ran. The earlier live provider benchmark was skipped. No device performance or model quality follows from those logs.

## Work selection and handoff

1. Pick one eligible [card](spec/cards.md) from [work.json](work.json). Respect its prerequisites, scope and original rejection criteria. Read the corresponding engineering row, [mobile contract](spec/contracts.md), [acceptance tests](spec/acceptance.md), [runtime notes](spec/runtime.md) and [dependency review](spec/sources.md). Match existing code and tests against the requested behavior first. Preserve verified behavior and implement the smallest missing part.
2. Before editing identify the failing fixture, exclusions and recovery path. Pin the code and environment in the evidence. Keep host and device jobs distinct. Use private temporary projects and clean test homes. Read historical probes before use and check candidate patches against the current tree. Never auto-apply the bundle's old patches.
3. Exercise the real call path, the failure or denial case and interruption. Rerun affected regressions. Use independent checks on the actual files and effects. Record exact commands, exit, duration, exclusions and evidence. Keep model-output claims separate from observations. A successful build alone leaves runtime behavior open.
4. Save the [handoff](templates/handoff.md) and reference immutable proof files from the same ledger. Include capability IDs and profile where relevant. One integrator owns shared records. If work overlaps use isolated changes, reconcile before integration and repeat affected checks. Preserve the previous record when sources, devices, models, builds or constraints change. End with the exact next action and remaining blockers.
5. For B01 inspect actual SDK and wrapper tasks. See the [integration map](spec/roadmap.md) for proposed module paths and build commands. For B03 use an explicitly selected compatible user model. Record digest, quantization and template. Begin with CPU and one job. Keep device gates open until measured.
6. For later features read the [research protocol](spec/research.md). Compare against the same budget and hardware. Keep the desktop CLI working and use the same mobile ports for every mode. A source change goes through normal review. Publishing, production signing, payment or private data transfer requires separate user authority.

## Ledger compatibility

Retain `plan: "1.0"` for this schema. Keep the current ledger and its proof directory together. For a new evaluation series copy both into a separate run folder and record the reason. Do not rewrite prior proof bytes or use the blank [template](progress.json) over existing work.

- **slice** targets C05 and its 16-card closure. **offline-pilot** targets D04 and its 20-card closure. **extended** selects the additional feature IDs under `features`. **release** adds H03 to D04 and the closure of the exact selected features. Copy the ordered selection to H03's record and omit H03 from that list. Offline distribution may omit connected components. Keep all unselected capabilities in the roadmap.
- Missing means planned. ACTIVE needs owner and next step. BLOCKED also needs a reason. REVIEW adds exact tested revision and at least one relative local proof path with a SHA-256 digest. PASSED needs a different qualified reviewer, ACCEPT, an empty unmet list and prerequisite passes. Follow the [record shape](templates/record.json). Review the proof content as well as its digest.
- The [capability register](spec/capabilities.md) adds acceptance details within existing cards. Link scoped evidence by ID in the handoff. No new parent IDs or shadow progress counters. A narrow pilot pass never qualifies untested extensions. Changed scope requires fresh review. Label unsupported and experimental operations honestly.
- Keep credentials, raw weights, user content and personal paths out of shared proofs. Write records atomically. Record failed trials, last safe checkpoint and restoration. Only a separate release decision authorizes distribution.
