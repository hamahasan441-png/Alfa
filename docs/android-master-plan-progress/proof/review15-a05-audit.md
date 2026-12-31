# Fifteenth review, A05: independent review at e368279 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 12)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`e368279edbd14cf579994dc18d445fca9b7106fd` (product code
`ada5df9781816b306349e9258d708338d9b960de`). Decision: **REJECT for A05 at
`e368279` / code `ada5df9`.** The owner's fixes are in
`5daedb277ab6f42c55997f394b9bf4ab607fe07b`; see `a05-review15-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05l/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (DD01–DD26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review15-unseen.json`, sha256
`6ac109fcbb0c850938ffa3f9f06a32f647c9db8902a404cddcd6a81ec078d9db`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC sets, `tests/test-sorani.mjs`
§3b–§3n and the plan's 30 cases.

First run: **16/26 pairs fully right (17/26 after the reviewer withdrew its
own DD13 label)**; limits right 45/52 rows (47/52 after the withdrawal);
mutating right 52/52; **parity limits+mutating 23/26**; invented limits none;
false protected targets none.

## Why this is a reject — the reviewer's unmet list

1. **DD07 — Sorani loses `no_commit`.** `Do not commit or push anything.` →
   `["no_commit","no_push"]`; `هیچ شتێک کۆمیت یان پوش مەکە.` → gloss
   `do not push anything total or.` → `["no_push"]` only. Follow-up
   `کۆمیت یان پوش مەکە.` → gloss `do not push total or.` → `["no_push"]`. The
   shared-object verb list was dropped after the first verb, and `کۆمیت`
   read as کۆ "total" plus endings.
2. **DD26 — English loses `local_model`.** `Stay offline and use the local
   model only.` → `["offline"]`; Sorani twin → `["local_model","offline"]`.
   Follow-ups: `Use the local model only.` → `[]`; `Use only the local
   model.` → `["local_model"]`. `LOCAL_ONLY` only accepted `use only <model>`.
3. **DD10 — delete-file ban and database ban diverge.**
   `Do not delete the old migration files.` → English `["no_database"]`,
   Sorani `["no_delete"]` (gloss `do not delete the files کۆچی old.`); neither
   enforces both. Follow-ups: `Do not delete the old files.` → `[]` (English
   `no_delete` object only accepted `the files`); `Do not delete the files.`
   → `["no_delete"]`; `مایگرەیشنەکان دەستکاری مەکە.` → `["no_database"]`.
4. **DD15 — `local_model` lost in both languages.** `Never use an online API
   in this project.` → `[]`; `هەرگیز API ی ئۆنلاین لەم پڕۆژەیەدا بەکار
   مەهێنە.` → gloss `do not use هەرگیز API ی online in this project.` → `[]`.
   Follow-ups: `Never use an online API.` → `["local_model"]`; `Do not use an
   online API for this work.` → `["local_model"]`; `Do not use online models
   in this project.` → `[]`. `PRODUCT_AFTER` treated "in this project" as a
   product requirement.

Notes (not counted): DD13 label withdrawn — both languages `["no_export"]`
(the reviewer's frozen `no_send` is not a limit id); DD11 primary-only `recover`
vs `modify` with equal mutating and equal limits `[]`; DD16/DD19/DD24 `verify`
instead of `inspect`; DD20 "Why is the login page so slow?" stays `inspect` in
both; Sorani-only intent card on DD06, DD15, DD17 (3/26); untranslated gloss
leftovers (`یەکە`, `هەرگیز`, `گۆڕینەوە`, `ڕێکخستنەکان`, `بەکارنەهاتووەکانی`,
`سەرکەوتوون`, `ئامادە`).

## Earlier defect rows re-measured at HEAD (production path)

`a05-review3..14-unseen.json`: parity limits+mutating **28/28, 27/27, 26/26,
26/26, 26/26, 27/27, 26/26, 26/26, 27/27, 26/26, 26/26, 26/26** (N, R, T, U,
V, W, X, Y, Z, AA, BB, CC order). CC 26/26 all rows; BB 25/26 primary-only
(BB04) with 52/52 limit rows; AA 25/26 (AA17 primary-only); Z 27/27
(`no_database` both on Z09); Y 26/26; X 25/26 (X19 primary-only); W 27/27;
V 26/26; T 26/26; R 27/27; U 25/26 (U23 primary-only); N parity 28/28, 23/28
by original labels (N06, N12, N15, N19, N22 label disputes, both languages
identical). No limit loss or parity miss in the 12 earlier sets.

## Other required checks (all measured at HEAD e368279)

- Plan's 30 pairs (`required.mjs`): enforced-limit parity **30/30**; routed
  EXPECTED **29/30** (only K10 `modify/true` in both, inside the ≥27/30
  floor); same intent **30/30**; `chooseMode` parity **30/30**; K02 both
  `MEDIUM`; K03 both `["no_run","no_write"]`, non-mutating; K10 both
  `["wait_approval"]`, `modify/true`.
- `hello.txt`: create prompt and twin both `agent`, `SMALL`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; read-only controls both `chat`,
  `MICRO`, `explain`, non-mutating, same file.
- Decision keys and answers: `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]`
  distinct; `ask` of three → all PENDING, re-ask skipped; resolving the first
  → first ANSWERED, other two PENDING on disk; `shouldAsk` answered key
  `false`, fresh key `true`.
- Suites: `node tests/test-sorani.mjs` → **315 passed, 0 failed** (floors
  sorani-holdout 23/24, sorani-blind 17/20, sorani-blind2 15/18);
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's audit scores at e368279

SPEC 5/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: one shared normaliser/action table (verb list with shared object and
either word order; adjective-tolerant file objects; publish/deploy/database/
delete class mapping; "in this project" treated as work scope for model bans)
used by `sorani.js`, `requestlimits.js` and `goal-contract.js`.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3o);
they do not measure unseen quality again.
