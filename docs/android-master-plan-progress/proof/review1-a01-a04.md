# First independent review, A01 to A04 (2026-12-31)

Written by a separate review agent that had not worked on the code. Copied as received.

Reviewed at clone HEAD d32c28a, plus worktrees of 7fc2bad and 8093c08 (removed afterwards; clone is clean). HOME was under /root/.cache. I did not run the full suite. "Base" below means 7fc2bad.

## A01: DECISION: REJECT (record incomplete; what it does state checks out)

**Checked and correct**
- Log counts match the narrative: Node 20 has 339 PASS; Node 22 has 340 PASS with `hardening` and `v97` failing; Node 24 has 338 PASS with `controller-convergence` failing. All SHA-256 digests match the ledger.
- The Node 20 and 24 suite sets equal the Node 22 set minus `e2e`, `cleanroom` and `cleanroom-pkg`.

**Explanations I re-ran on base**

| Suite | Result |
|---|---|
| `test-hardening-v21.mjs` | 162/0 with an ordinary HOME, 161/1 with HOME under /tmp |
| `test-controller-convergence.mjs` | 36/0 on Node 20, 34/2 on Node 24 |
| `test-v97.mjs` | hangs with a real browser (exit 124 at 40 s) |
| `test-audit-recovery.mjs` | under `unshare -p` with a PID 1 that never reaps: 60/2 on base, 62/0 on HEAD |

The last row reproduces the historical failure, so the init-process explanation is right. The proof only asserts it.

**Missing required content** (card: "dirty files… offline capabilities… reproduce historical findings… explain every mismatch")
1. The narrative says the audit "lists three failures". `spec/runtime.md:19` and `evidence/measure.json` also record 80/82 benchmark cases, with `docker-unknown-option-check` and `boot-budget` open. The baseline has no benchmark result, and the `boot-budget` mismatch is never explained. The later A06 record shows only the docker case.
2. The other historical findings are not mentioned: timed-out attempt accepted, `--memory-reservation`, Sorani SMALL versus MEDIUM. I ran `evidence/probes.mjs` on base; the reporter-format and Sorani results reproduce.
3. Dirty-file state and offline capabilities are not recorded.
4. The environment is not pinned. Node "20 and 24 from npm" has no patch version (the supplied binaries are 20.20.2 and 24.24.0). OS release, commands and concurrency are absent.
5. The audit ran on af0fa8b and this is 7fc2bad. The record does not say so. The diff is docs only.
6. "Fast lane" is stated but the three skipped suites are not named.

This can be fixed by amending the record, without recapturing the baseline.

## A02 / P21.1: DECISION: REJECT

**Runs**
- `test-controller-convergence.mjs`: 50/0 on Node 20, 22 and 24. No earlier assertion was removed.
- `test-v97.mjs`: 109/0, exit 0 with real Chrome (8.9 s), with `FORGE_BROWSER=0`, and on Node 20 and 24.
- My probe with a real CDP browser exits naturally in about 1.7 s, on success and when an exception is thrown before `finally`.

**My roughly 30 parser fixtures.** These are correct:
- fail 0 beside fail 1 or fail 10, and beside an adjacent AssertionError
- timeout text, `truncated: true`, SIGKILL
- exits 1 and 143, and an unobserved exit
- nested `not ok`, CRLF

**Blocking defect: genuine failures erased, a regression against base.** `verifyledger.js:260-275` (`withoutPassedNames`) drops a whole line that starts with one pass mark. In production, `agent.js:2138` always joins the last six output lines into one line. The `mixed` pattern does not include `FAIL`, `AssertionError`, `Error:`, `Segmentation fault` or a second `ok N`.

Reproduction: `package.json` test script `node t.test.js`, which prints `✓ adds`, then `FAIL subtracts: Error: expected 1, got 3`, and exits 0. Command `npm run -s test`, tail built with the `agent.js:2138` expression, passed to `createLedger().recordCommand`, plus a syntax check, then `status("medium", ["t.js"])`:
- **Base:** `test_failure`, ledger **FAILED**
- **HEAD:** `passed: true`, shape null, ledger **PASSED**, nothing missing

`ok 1 - a ok 2 - b Segmentation fault (core dumped)` with exit 0 also goes from `signal` to passed. This violates "never erase genuine failure evidence" and P21.1. The existing "collapsed tail" test only covers tails with `✖`, a non-zero count or `#`.

**Second defect (existed before this work, fix with it).** `browser.js:499-517`: if the browser starts but never prints its DevTools URL, the launch rejects and the child is not killed. `closeBrowserSession` then says "nothing to close", and the process stays alive as long as that child. Reproduced with `FORGE_BROWSER` set to a script running `sleep 45`: exit 124 at 30 s.

**Notes**
- `signal: "SIGTERM"` with exit 0 passes; only SIGKILL is considered.
- `ℹ cancelled 1` with exit 0 passes.
- A passing `▶ error handling` suite header still reads as a failure.
- The card's "before/after logs" are not in the proof folder.
- `verifyledger.js` changed after the ledger's revision 24f0a90.

## A03 / P08.5, P12.3: DECISION: REJECT (one narrow gap; the core works)

**Runs**
- `test-process-owner.mjs`: 38/0 on Node 20, 22 and 24.
- `test-audit-recovery.mjs` 62/0, `test-taskqueue.mjs` 15/0, `test-queue-parallel.mjs` 12/0.
- Mutations: ignoring the birth mark causes 4 failures; ignoring the zombie state causes 1.

**My fixtures, using the real queue and real processes**
- Runner killed with SIGKILL while its worker lived, then three restarts: 1 start only, item stays RUNNING with an orphan note.
- Worker then killed (zombie): INTERRUPTED, retry allowed, one rerun, COMPLETED.
- The same sequence passes under a non-reaping PID 1, with a recycled worker PID, and with /proc replaced by an empty tmpfs.
- Failed workers: exit 1 and SIGSEGV both give FAILED, with the cause recorded.
- `runBounded`: a SIGTERM-ignoring tree and a deep leak were ended within timeout + grace + 1 s, and siblings survived.
- Mini `run-all` with a SIGTERM-ignoring suite and grandchild: 5.5 s total at a 2.5 s limit. SIGINT gives exit 130 and nothing is left running.

**Blocking defect.** `spec/runtime.md` requires that unknown identity "prevent duplicate starts **and offer reconciliation**". The first half holds; the second does not exist. Take a RUNNING item with no birth mark (older record or no procfs) whose `runner_pid` now belongs to a live stranger (`taskqueue.js:152-218` and the claim in `runQueue`):
- `reconcileQueue` returns 0 and leaves no note.
- `retryItem` says "already RUNNING".
- `removeItem` says "stop the runner (Ctrl+C) first", which is wrong advice here.
- `clearQueue({all:true})` removes 0.
- `runQueue` is refused with "another queue runner is already working here".

The queue is stuck for as long as the stranger lives, and nothing says the identity is unverified. It needs an explicit user-confirmed release and an honest message. If the integrator formally scopes that clause out, I found nothing else blocking this card.

**Notes**
- A descendant that calls `setsid` escapes the group, survives, and is not reported as leaked.
- `memory.js:295`, `securefs.js:336`, `worktree.js:278` and `runtimesession.js:278` still judge by PID alone.

## A04 / P03.3: DECISION: REJECT

**Runs**
- `test-tries.mjs`: 75/0 on Node 20, 22 and 24. `test-v120.mjs`: 65/0.

**My Git fixtures that pass**
- One eligible attempt applies once to a clean destination. With 3 tries, one call is made.
- A timed-out partial win is held, the tree is unchanged and the patch is kept, so P03.3 is met. Base applied it.
- A missing `DOCS.md` is held.
- With no check, the change is applied and marked `verified: false`.
- An overlapping edit is refused.

**Docker and Podman**
- Both flag forms are recognised for both engines, including `sudo podman`.
- Negatives are correct: `node server.js`, `echo npm test`, unknown flags, `ps`, `build`, missing image.

**Blocking defects**
1. **Stale destination is applied and called verified.** `tries.js:323-336` calls `mergeBack` with no check that HEAD or the working tree still equals the seed. The spec requires "an unchanged destination before automatic application. Otherwise preserve patch for review." I changed the checkout during `runAttempt` in three ways:
   - edited another file
   - appended `throw new Error(...)` to the same file
   - committed that change, so HEAD moved

   Each gave `applied: true, verified: true`, so `forge.js:860` would report COMPLETED for a tree the check never ran on. No test covers this.
2. **Bad exit accepted.** `applyEligibility` (`tries.js:210`) and `attemptPassed` with a usable check ignore `agent.exitCode`. `{exitCode: 139, result: {status: "COMPLETED"}}`, and the same with exit 1, are applied and verified.
3. **Completion inferred from the exit code.** At `tries.js:285`, no result file plus exit 0 becomes COMPLETED, then applied and verified. The spec says "Never derive completion from an exit code."

**Notes**
- An empty `DOCS.md`, or an old untouched one when the task says "update DOCS.md", counts as delivered.
- `spawnAttempt` sends SIGTERM to a single process with no escalation, so an attempt that ignores it has no bound (read from code, not run).
- `-e X=npm\ test` misparses the image name; base does this too.

## Ledger
`check.py` reports structure OK. The proof listed for A02–A04 is only `a06-matrix.md` at 24f0a90, so card-specific evidence should be added on resubmission. The memory index held no notes, and I used nothing from memory.

