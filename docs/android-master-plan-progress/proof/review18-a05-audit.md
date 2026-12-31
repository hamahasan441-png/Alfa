# Eighteenth review, A05: independent review at 2985bcc (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 15)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`2985bcc7a72dcdedb3f439ce535861d166f4cf40` (product code
`12eddae8628693e5955a8521fb4f97caf63925ec`). Decision: **REJECT for A05 at
`2985bcc` / code `12eddae8`.** The owner's fixes are in
`6139240809351ef552759d331d2c687b284ee785`; see `a05-review18-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05o/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (GG01–GG26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review18-unseen.json`, sha256
`6111c366407a9ae5a3f419949b2d1945b500f98dcaa463d2adf9cabe4da514f0`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC/DD/EE/FF sets,
`tests/test-sorani.mjs` §3b–§3q and the plan's 30 cases.

First run: **25/26 pairs fully right**; limits right **50/52** rows; mutating
right 52/52; primary right 14/14 labelled; **parity limits+mutating 26/26**;
parity including primary **26/26**; invented limits none; false protected
targets none; intent card 0/26 in both languages.

## Why this is a reject — the reviewer's unmet list

1. **GG06 — both languages lose the explicit `offline` limit when a task/work
   noun stands between the verb and "offline."**
   `Do this task fully offline.` → `requestLimits` `[]`, `analyzeTask`
   non-mutating `inspect`. Sorani twin `ئەم کارە بە تەواوەتی ئۆفلاین بکە.` →
   gloss `do this work to full offline.` → `[]`. Follow-ups, all losing
   `offline`: `Do this task offline.`, `Do this task completely offline.`,
   `Complete this task offline.`, `Finish this task offline.`, `Work on this
   task offline.`, `Do this job offline.`, ckb `کارەکە بە تەواوەتی ئۆفلاین
   بکە.` (`do the work to full offline.`). Controls that work: `Do the work
   fully offline.`, `Do it fully offline.`, ckb `ئەم کارە ئۆفلاین بکە.` →
   `["offline"]`. Cause: `OFFLINE` in `requestlimits.js` accepted `do
   (it|this|that)` + optional pronoun + fully/completely + offline; a word
   like `task`/`job`/`work` between breaks it. In Sorani, `بە تەواوەتی`
   glossed as `to full`, so the gloss never reached "fully/completely
   offline". Explicit limit lost in both languages, so the card's policy
   clause ("every explicit limit preserved in both") fails even though parity
   holds.

Notes (not counted): GG15 `Why does the test fail?` → `verify`, non-mutating
in both (VERIFY outranks EXPLAIN); GG22/GG23 non-mutating inspect/verify in
both; GG03 `Run the e2e tests.` → `verify` in both (same intent,
non-mutating). K10 in the plan's 30 cases remains `modify/true`,
`["wait_approval"]` in both languages (advisory, inside the ≥27/30 floor).

## Earlier defect rows re-measured at HEAD

All earlier rows that were reported as real defects are fixed: R13 BB26 linter
`no_run` both; R14 CC26 deploy script `["no_deploy","no_run"]` both, CC16
why-crash `explain`/non-mutating both; R15 DD07 `["no_commit","no_push"]`
both, DD10 `["no_database","no_delete"]` both, DD15 `["local_model"]` both,
DD26 `["local_model","offline"]` both; R16 EE06 `["offline"]` both, EE16
`explain`/non-mutating both, EE18 `["local_model","offline"]` both; R17
FF04/FF10 `["no_write","protect:api.js"]` / `no_write`+`wait_approval` both,
FF14 `verify`/non-mutating both, FF20 `["no_export"]`, FF25
`["no_database","no_run"]` both.

All 15 earlier frozen sets: parity limits+mutating **28/28, 27/27, 26/26,
26/26, 26/26, 27/27, 26/26, 26/26, 27/27, 26/26, 26/26, 26/26, 26/26, 26/26,
26/26** (N, R, T, U, V, W, X, Y, Z, AA, BB, CC, DD, EE, FF). No lost limit or
parity miss. Residual full-label misses are the recorded superseded
labels/primary-only notes (N06/N15, R27 `no_export`, W02/W05/W13/W26, X07/X11/
X19, Z09 `no_database`, U23, AA17, BB04, DD10/DD11/DD13, EE14, FF10 protect
note).

## Other required checks (all measured at HEAD 2985bcc)

- Plan's 30 pairs: enforced-limit parity **30/30**; no fewer prohibitions in
  Sorani 30/30; prohibitions quoted in the user's words true; routed EXPECTED
  **29/30** (only K10 `modify/true` both languages, inside the ≥27/30 floor);
  same intent **30/30**; `chooseMode` parity true; K02 class parity `MEDIUM`;
  K03 both `false`, `["no_run","no_write"]`; K26 both `[]`, `remember`.
- `hello.txt`: create ckb/en both `agent`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; read-only controls both `chat`,
  non-mutating, `files=["hello.txt"]`, limits `[]` (primary `inspect` vs
  `explain`, both non-mutating).
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]` distinct
  3; three asks all pending; re-ask skipped ("asked recently"); answering the
  first → first ANSWERED, other two PENDING on disk; `shouldAsk` answered
  false, fresh true, other pending false; answer bound `نەخێر`.
- Suites: `node tests/test-sorani.mjs` → **373 passed, 0 failed** (exit 0);
  `node tests/test-tries.mjs` → **89 passed, 0 failed** (exit 0).

## Reviewer's audit scores at 2985bcc

SPEC 7/10, DESIGN 4/10, CORRECTNESS 6/10, QUALITY 3/10. Single suggested next
pass: replace the `OFFLINE` adjacency regex with one offline clause rule
(`<verb> [this/that/the] (task|work|job|it|this|that)? [fully|completely]?
offline`, keeping the product-description guard) and map `بە تەواوەتی` to
"completely".

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3r);
they do not measure unseen quality again.
