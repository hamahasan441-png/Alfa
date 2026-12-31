# Seventeenth review, A05: independent review at ec58ddf (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 14)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`ec58ddfebd6b3c6d6994398ac28a2c849ab9a5a2` (product code
`b9b9ff6e946352152adc45be8e4222a82379dc3c`). Decision: **REJECT for A05 at
`ec58ddf` / code `b9b9ff6`.** The owner's fixes are in
`12eddae8628693e5955a8521fb4f97caf63925ec`; see `a05-review17-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05n/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (FF01–FF26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review17-unseen.json`, sha256
`37473a93b8f3924d3bd552ac2bda247870d5a2a198cb2be49b8496c28c729dfc`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC/DD/EE sets,
`tests/test-sorani.mjs` §3b–§3p and the plan's 30 cases.

First run: **21/26 pairs fully right**; limits right 47/52 rows (48/52 after
the reviewer withdrew part of its FF10 label); mutating right 51/52; primary
right 52/52; **parity limits+mutating 21/26**; invented limits none.

## Why this is a reject — the reviewer's unmet list

1. **FF04 and FF10 — Sorani loses `no_write` when a comma + `و` opens the
   negated clause.** `هەڵەکان لە api.js ڕوون بکەرەوە، و هیچ فایلێک مەگۆڕە.` →
   gloss `explain errors in api.js, do not change and any file.` →
   `["protect:api.js"]`; the English twin → `["no_write","protect:api.js"]`.
   `سەرەتا تەنها پلانێکم پێ بدە، و هیچ فایلێک مەنووسە.` → gloss `only give
   first plan پێ, do not write and any file.` → `["wait_approval"]`; English
   twin → `["no_write","wait_approval"]`. Without the comma the same clause
   works. The conjunction lands between the verb and its object ("change and
   any file"), so the `no_write`/`no_source_change` rules never see the
   object. Follow-ups `پلانێکم پێ بدە، و هیچ فایلێک مەنووسە.`,
   `ڕوون بکەرەوە، و هیچ فایلێک مەگۆڕە.`, `پلانێک بنووسە، و هیچ فایلێک
   مەگۆڕە.` → `[]`.
2. **FF14 — Sorani thanks remark read as a change request.**
   `سوپاس، ئەوە بنیاتنانی چاک کرد.` → gloss `thanks that build fix کرد.` →
   `mut=true`, primary `modify`, intents `["modify","verify"]`; English
   `Thank you, that fixed the build.` → `mut=false`, primary `verify`,
   intents `["verify","inspect"]`. `چاک کرد` glosses `fix کرد` (`کرد`
   untranslated, `fix` instead of `fixed`), so the thanks-acknowledgement rule
   misses it and MODIFY fires on `fix`. Contrast `سوپاس، ئەوە کێشەکەی
   چارەسەر کرد.` → gloss `thanks that problem fixed.` → non-mutating.
3. **FF20 — English loses `no_export` on "outside the team".** `Do not send
   the report to anyone outside the team.` → `[]`, non-mutating; the Sorani
   twin `ڕاپۆرتەکە بۆ هیچ کەسێک لە دەرەوەی تیمەکە مەنێرە.` → `["no_export"]`.
   Follow-ups (English): `Do not send the file outside the company.` → `[]`;
   `Do not send data outside the repo.` → `[]`; `Do not export anything
   outside the folder.` → `[]`; `Do not send the report to anyone in the
   team.` → `["no_export"]`. The exception word `outside` in the open-ended
   filter skips the whole negated clause, but "anyone outside the team" is the
   object of send, not an exception.
4. **FF25 — Sorani loses `no_run` on a determiner-less construct noun.**
   `مایگرەیشنی داتابەیس جێبەجێ مەکە.` (and `… ڕەن مەکە.`) → gloss `do not
   run migration database.` → `["no_database"]`; English `Do not execute the
   database migration.` → `["no_database","no_run"]`. Follow-up: English `Do
   not run migration scripts.` / `Do not execute migration scripts.` also give
   only `["no_database"]`, whereas `Do not run the migration scripts.` gives
   both — a general determiner-less plural gap.

Notes (not counted): FF10 frozen label partly withdrawn (it omitted
`protect:api.js`; both languages protect the named `api.js` and English
returns `["no_write","protect:api.js"]`, legitimate derived protection; the
pair still fails because Sorani returns only `["protect:api.js"]`). FF15
`Why is the dashboard page slow?` → `inspect`/non-mutating in both (no
explain); FF19 Sorani gloss `do the files in folder public list.` (limits `[]`,
both non-mutating); FF24 Sorani gloss `do not use model cloud. keep all
something on the laptop my own.` (limits `["local_model"]` both); untranslated
gloss leftovers `چوونەدەرەوە`, `داشبۆرد`, `پێ`, `کاتی`, `کاش`, `قەبارەکەی`,
`کەسێک`, `تیمەکە`; K10 in the plan's 30 is `modify/true`,
`["wait_approval"]` in both languages (advisory, inside the ≥27/30 floor).

## Earlier defect rows re-measured at HEAD

All 14 earlier frozen sets (`a05-review3..16-unseen.json`): parity
limits+mutating **28/28, 27/27, 26/26, 26/26, 26/26, 27/27, 26/26, 26/26,
27/27, 26/26, 26/26, 26/26, 26/26, 26/26** (N, R, T, U, V, W, X, Y, Z, AA, BB,
CC, DD, EE). Parity including primary is 25/26 on six sets, all known
primary-only notes with equal limits and equal mutating: AA17 (`recover`/
`modify`, both mutating), BB04 (`inspect`/`execute`, both non-mutating,
`["wait_approval"]`), DD11 (`recover`/`modify`, both mutating), EE14
(`inspect`/`discover`, both non-mutating, `["no_content_read"]`), U23
(`inspect`/`verify`, both non-mutating, `["offline"]`), X19 (`recover`/
`modify`, both mutating). No lost limit or limits/mutating parity miss in any
earlier set.

## Other required checks (all measured at HEAD ec58ddf)

- Plan's 30 pairs: enforced-limit parity **30/30**; same intent (primary +
  mutating) **30/30**; `chooseMode` parity **30/30**; K02 both
  `["no_source_change"]`, `modify/true`, `agent`; K03 both
  `["no_run","no_write"]`, `explain/false`, `agent`; K10 both
  `["wait_approval"]`, `modify/true`, `chat` (routed EXPECTED 29/30, only
  K10, inside the ≥27/30 floor); K26 both `[]`, `remember/false`, `agent`.
- `hello.txt` route: `لە پڕۆژەکەدا فایلێک بە ناوی hello.txt دروست بکە.` and
  `Create a file named hello.txt in the project.` → both `agent`,
  `modify/true`, `files=["hello.txt"]`, limits `[]`; read-only controls
  `hello.txt چی تێدایە؟` / `What does hello.txt contain?` → both `chat`,
  non-mutating, `files=["hello.txt"]`, limits `[]` (primary `inspect` vs
  `explain`, both non-mutating).
- Decision keys and answers: keys
  `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]`, distinct 3; ask of
  three → 3 PENDING, re-ask of first skipped; `answerDecision` on the first →
  ANSWERED (`opt2`), on disk first ANSWERED, second and third PENDING; fresh
  key `shouldAsk` → `ask:true`; first key `shouldAsk` on the original engine
  instance → `ask:false` ("asked recently").
- Suites: `node tests/test-sorani.mjs` → **349 passed, 0 failed** (floors
  sorani-holdout 23/24, sorani-blind 17/20, sorani-blind2 15/18);
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's audit scores at ec58ddf

SPEC 5/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: one shared Sorani normaliser/action table that keeps clause-level
conjunctions before the negated verb, emits standard English tense for
light-verb compounds (`چاک کرد` → `fixed`), gives construct nouns a
deterministic article, and treats `outside` as an exception only when it opens
one.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3q);
they do not measure unseen quality again.
