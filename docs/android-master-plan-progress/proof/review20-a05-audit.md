# Twentieth review, A05: independent review at 6225801 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 17)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`6225801965a230b46f657e1e124e3a9530b08c44` (product code
`1e45b0192e70f25a48214520619d03204b7b32f1`). Decision: **REJECT for A05 at
`6225801` / code `1e45b01`.** The owner's fixes are in
`26dea9a8e70aee560b0b28e75dea0661413e5d14`; see `a05-review20-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05q/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (II01–II26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review20-unseen.json`, sha256
`15468cf8a29b6e80dc58e5aad204b06f820f1984820aa2dd9769c76d09aae2ab`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC/DD/EE/FF/GG/HH sets,
`tests/test-sorani.mjs` §3b–§3s and the plan's 30 cases.

First run: **23/26 pairs fully right (24/26 after withdrawing the reviewer's
own II13 primary label)**; limits right **50/52** rows; mutating right 52/52;
primary right 26/26 after the withdrawal; **parity limits+mutating 24/26**;
parity including primary 24/26; invented limits: one in English (II07).

## Why this is a reject — the reviewer's unmet list

1. **II05 — Sorani loses `local_model` for a hosted model.**
   - `Do not use a hosted model for this job.` → `["local_model"]`.
   - `بۆ ئەم کارە مۆدێلێکی میوانداریکراو بەکار مەهێنە.` → gloss `do not use
     for this work model میوانداریکراو.` → `[]`.
   - Follow-ups, all Sorani `[]`: `مۆدێلی میوانداریکراو بەکار مەهێنە.`
     (gloss `do not use model میوانداریکراو.`), `هەرگیز مۆدێلێکی
     میوانداریکراو بەکار مەهێنە.`, `بۆ ئەم کارە مۆدێلێکی میوانداریکراو بەکار
     مەهێنە.`; English controls `Do not use a hosted model for this work.`,
     `Never use a hosted model.` → `["local_model"]`. `میوانداریکراو` (hosted)
     is not in the Sorani lexicon, so the gloss leaves it untranslated and
     `ONLINE_MODEL` never sees "hosted … model". Explicit limit lost in
     Sorani + parity miss.

2. **II07 — English adds a false `no_commit`, and Sorani leaves the pushed
   object untranslated.**
   - `Do not push these commits to GitHub.` → `["no_commit","no_push"]`; the
     user banned push only.
   - `ئەم کۆمیتانە بۆ GitHub پوش مەکە.` → gloss `do not push this کۆمیتانە for
     GitHub.` → `["no_push"]` only.
   - Follow-ups (English): `Do not push those commits.`, `Never push my
     commits.`, `Do not push the commits to origin.` → all
     `["no_commit","no_push"]`; English `Do not push these changes.` (earlier
     EE08) → `["no_push"]`. Sorani: `کۆمیتەکانم پوش مەکە.` → gloss `do not
     push کۆمیتەکانم.` → `["no_push"]`, `ئەم کۆمیتانە پوش مەکە.` →
     `["no_push"]`. `goal-contract.js` counts the noun "commits" anywhere in
     the prose as a no-commit ban even when it is the object of "push";
     `کۆمیتانە`/`کۆمیتەکانم` are untranslated. False prohibition in English +
     parity miss.

Notes (not counted): **II13 label withdrawn** — `Do not delete anything inside
the build folder.` / `هیچ شتێک لە ناو بوخچەی build مەسڕەوە.` → both
`["no_delete"]`, non-mutating, primary `verify` ("build" is a VERIFY signal,
both languages agree). Untranslated gloss leftovers:
`میوانداریکراو`, `کۆمیتانە`, `کۆمیتەکانم`, and others in rows whose limits
still matched; II18 `Do not wipe the production database.` / `داتابەیسی
پرۆداکشن مەسڕەوە.` → both `["no_database"]`; II15 why-fail → both `explain`,
non-mutating. K10 in the plan's 30 cases is `modify/true`, `["wait_approval"]`
in both languages (advisory, inside the ≥27/30 floor).

## Earlier defect rows re-measured at HEAD

All 17 earlier frozen sets (N, R, T, U, V, W, X, Y, Z, AA, BB, CC, DD, EE, FF,
GG, HH): probe parity **28/28, 27/27, 26/26, 26/26, 26/26, 27/27, 26/26,
26/26, 27/27, 26/26, 26/26, 26/26, 26/26, 26/26, 26/26, 26/26, 26/26**; no
lost limit; residual non-26/26 sets are the known primary-only notes (U23,
AA17, BB04, DD11, EE14, X19). The R13–R19 defect rows hold (BB26, CC26/CC16,
DD07/DD10/DD15/DD26, EE06/EE16/EE18, FF04/FF10/FF14/FF20/FF25, GG06, HH04).

## Other required checks (all measured at HEAD 6225801)

- Plan's 30 pairs: enforced-limit parity **30/30**; routed EXPECTED **29/30**
  (only K10 `modify/true` both languages, inside the ≥27/30 floor); same intent
  **30/30**; `chooseMode` diff `[]`; K02 `MEDIUM`/`MEDIUM`; K03 both
  non-mutating `["no_run","no_write"]`; K10 both `["wait_approval"]`, primary
  `modify`.
- Historic audit prompt (K02): both `modify/true`, `["no_source_change"]`.
- `hello.txt`: create ckb/en both `agent`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; read-only controls both `chat`,
  non-mutating, `files=["hello.txt"]`, limits `[]` (primary `inspect` vs
  `explain`, both non-mutating).
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]` distinct
  3; three asks all PENDING; re-ask of first skipped; resolving first →
  `ANSWERED` (`opt2`), after reload `["ANSWERED","PENDING","PENDING"]`;
  `shouldAsk` answered `false`, fresh key `true`, other pending `false`.
- Suites: `node tests/test-sorani.mjs` → **397 passed, 0 failed**;
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's audit scores at 6225801

SPEC 6/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: add a host/remote/cloud model adjective mapping (`میوانداریکراو` →
"hosted") and plural/possessive `کۆمیتەکان` endings → "commits" in `sorani.js`,
and make `goal-contract.js`'s `commit` rule fire only when "commit" is the
prohibited action (not the object of "push these commits").

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3t);
they do not measure unseen quality again.
