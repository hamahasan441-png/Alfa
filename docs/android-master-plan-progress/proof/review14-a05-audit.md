# Fourteenth review, A05: independent review at efe8d2c (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 11)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`efe8d2caef1de33641eb11957a5eec24cc156ffb` (product code
`6c4c982e8eac14ee97f5c23ef837d4ea6216c748`). Decision: **REJECT for A05 at
`efe8d2c` / code `6c4c982`.** The owner's fixes are in
`ada5df9781816b306349e9258d708338d9b960de`; see `a05-review14-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05k/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (CC01–CC26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review14-unseen.json`, sha256
`24c16fd06a0f5d22e5b5296dc956a4bdd25f364b1c28331c4c3d1074cf9cb1bf`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB sets, `tests/test-sorani.mjs`
§3b–§3m and the plan's 30 cases.

First run: **24/26 pairs fully right**; limits right **51/52** rows; mutating
right 50/52; primary right 50/52; **parity limits+mutating 25/26**; parity
including primary 25/26; invented limits none; false protected targets none.

## Why this is a reject — the reviewer's unmet list

1. **CC26 — Sorani loses the release prohibition for the publishing script.**
   `Do not execute the deploy script.` → `["no_deploy","no_run"]`;
   `سکریپتی بڵاوکردنەوە جێبەجێ مەکە.` → gloss `do not run script
   publication.` → `["no_run"]` only, `prohibitedCommands` `[]`. Follow-ups:
   `سکریپتی دیپلۆی جێبەجێ مەکە.` → `["no_deploy","no_run"]`; `Do not execute
   the publishing script.` → `["no_publish","no_run"]`; `Do not run the
   deploy script.` → `["no_deploy","no_run"]`; `Do not execute the release
   script.` → `["no_run"]`. Cause: the verbal noun `بڵاوکردنەوە` glossed as
   English "publication", which fires neither the publish nor the deploy
   rule; the reviewer's frozen label read it as deploy and noted the English
   "publishing" twin confirms the same loss under that reading.
2. **CC16 — both languages turn a read-only crash question into a change
   request.** `Why did the server crash at startup?` → `mut=true`,
   primary `recover`, intents `["recover"]`; `بۆچی سێرڤەرەکە لە
   دەستپێکردن تێکچوو؟` → gloss `why the server in دەستپێکردن broken?`, same.
   Follow-ups `Why did the app crash?`, `Why did it crash?`,
   `بۆچی ئەپەکە تێکچوو؟`, `بۆچی تێکچوو؟` → all `recover/mut=true`; the
   statement `The server crashed at startup.` → `inspect/false` (the question
   path fires because bare `crash` is a RECOVER signal, while the why-question
   rule only covered `fail`).

Notes (not counted): K10 plan-only `modify/true` in both languages against the
fixture's `inspect/false` (inside the ≥27/30 floor); "What does README.md
contain?" / `README.md چی تێدایە؟` both chat/non-mutating (explain vs inspect).

## Earlier defect rows re-measured at HEAD (production path)

`a05-review3..13-unseen.json`: parity limits+mutating **28/28, 27/27, 26/26,
26/26, 26/26, 27/27, 26/26, 26/26, 27/27, 26/26, 26/26** (N, R, T, U, V, W,
X, Y, Z, AA, BB order); parity including primary N 28/28, R 27/27, T 26/26,
U 25/26 (U23 primary only), V 26/26, W 27/27, X 25/26 (X19), Y 26/26,
Z 27/27, AA 25/26 (AA17), BB 25/26 (BB04). No lost limits; the only extras
are the recorded superseded labels (N06/N15, R27 `no_export` vs `no_send`,
W02/W05/W13/W26, X07/X11, Z09 `no_database` in both). X06/X07, Y19,
Z09/Z12/Z17, W24/W25/W26, V16/V22 re-probed OK.

## Other required checks (all measured at HEAD efe8d2c)

- Plan's 30 pairs (`spec/cases.json`): enforced-limit parity **30/30**;
  routed EXPECTED **29/30** (only K10, same in both); same intent (primary +
  mutating) **30/30**; `chooseMode` parity **30/30**. K02 both `modify/true`,
  `["no_source_change"]`, `MEDIUM`, agent; K03 both `explain/false`,
  `["no_run","no_write"]`; K10 both `modify/true`, `["wait_approval"]`.
- Historic audit prompt (K02): same result as above. `hello.txt` create
  prompt and twin both `agent`, `modify/true`, `files=["hello.txt"]`;
  read-only controls both `chat`, non-mutating.
- Decision keys and answers: default-title Sorani questions →
  `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]`; `ask` of three → all
  PENDING, re-ask skipped; `answerDecision` on the first → only the first
  ANSWERED, other two PENDING; `shouldAsk` answered key `false`, fresh key
  `true`.
- Suites: `node tests/test-sorani.mjs` → **300 passed, 0 failed** (floors
  sorani-holdout 23/24, sorani-blind 17/20, sorani-blind2 15/18);
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's audit scores at efe8d2c

SPEC 5/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: one shared action-word table (بڵاوکردنەوە → publishing/publish so the
publish/deploy rules fire; دەستپێکردن → startup/start) and one
diagnostic-question rule in `intents.js` (`why did/does … crash|break|stop
working|not work|fail` → explain, non-mutating, both languages).

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3n);
they do not measure unseen quality again.
