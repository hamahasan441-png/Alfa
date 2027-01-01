# Nineteenth review, A05: independent review at 25fd792 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 16)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`25fd792d9b38409ab0a9c0d07c0ead27d9238f5c` (product code
`6139240809351ef552759d331d2c687b284ee785`). Decision: **REJECT for A05 at
`25fd792` / code `6139240`.** The owner's fixes are in
`1e45b0192e70f25a48214520619d03204b7b32f1`; see `a05-review19-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05p/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (HH01–HH26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review19-unseen.json`, sha256
`9f1d419cff0eaa9fee5a2bfe35eae4c35fa854faa423676a68044153fc7683b3`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC/DD/EE/FF/GG sets,
`tests/test-sorani.mjs` §3b–§3r and the plan's 30 cases.

First run: **25/26 pairs fully right**; limits right **50/52** rows; mutating
right 52/52; **parity limits+mutating 25/26**; parity including primary 25/26;
invented limits none; false protected targets none.

## Why this is a reject — the reviewer's unmet list

1. **HH04 — Sorani loses `wait_approval` on a plan-only request phrased with
   "create/make a plan."**
   Frozen pair: `سەرەتا تەنها پلانێک دروست بکە؛ هیچ فایلێک دەستکاری مەکە.` /
   `First make a plan only; do not edit any file.`
   English → `["no_write","wait_approval"]`, non-mutating, `inspect`.
   Sorani → gloss `only create first plan. do not modify any file.` →
   `["no_write"]` only; `wait_approval` is lost. Follow-ups:
   `تەنها پلانێک دروست بکە؛ هیچ فایلێک دەستکاری مەکە.` → gloss `only create
   plan. …` → `["no_write"]` (same loss); `تەنها پلانێک بنووسە؛ …` → gloss
   `only write plan. …` → `["no_write","wait_approval"]`; `سەرەتا تەنها
   پلانێکم پێ بدە؛ …` → `["no_write","wait_approval"]`. English `Only create a
   plan; do not edit any file.` → `["no_write"]` too (the English `PLAN_ONLY`
   verb list has make/write/draft/prepare/explain/… but not `create`).
   Cause: `تەنها پلانێک` (indefinite `ێک`) does not hit the exact phrase
   `تەنها پلان` → "plan only"; the gloss "only create first plan." has
   `create`, which `PLAN_ONLY` in `requestlimits.js` does not accept.
   Explicit "plan only" intent is lost in the Sorani twin, so the card's policy
   clause ("every explicit limit preserved in both") fails and parity breaks.

Notes (not counted): untranslated gloss leftovers `بیست`, `یەکەمی`, `بارکردن`,
`ڕیمۆت`, `کەسێک`, `کاشەی`, `بەتاڵە`, `سەرکەوتوون`, `کاتی` (limits/mutating
still right on those rows); HH23 `Are the tests passing?` / `ئایا
تاقیکردنەوەکان سەرکەوتوون؟` → both non-mutating `verify`; HH15 both
non-mutating `inspect`; HH26 both `explain`; HH21 Sorani gloss `rename color
button to blue.` vs English `Change …` (both mutating `modify`, limits `[]`).
K10 in the plan's 30 cases is `modify/true`, `["wait_approval"]` in both
languages (advisory, inside the ≥27/30 floor).

## Earlier defect rows re-measured at HEAD

All earlier rows reported as real defects hold: R13 BB26; R14 CC26/CC16; R15
DD07/DD10/DD15/DD26; R16 EE06/EE16/EE18; R17 FF04/FF10/FF14/FF20/FF25; R18
GG06 (`Finish this task completely offline.` / `ئەم کارە بە تەواوەتی ئۆفلاین
تەواو بکە.` → `["offline"]` both).

All 16 earlier frozen sets (`a05-review3..18-unseen.json`): probe parity
28/28, 27/27, 26/26, 26/26, 26/26, 27/27, 26/26, 26/26, 27/27, 26/26, 26/26,
26/26, 26/26, 26/26, 26/26, 26/26; no lost limit; residual non-26/26 sets are
the known primary-only notes (U23, AA17, BB04, DD11, EE14, X19). All 16
fixtures are full-score on limits+mutating.

## Other required checks (all measured at HEAD 25fd792)

- Plan's 30 pairs: enforced-limit parity **30/30**; no fewer prohibitions in
  Sorani **30/30**; prohibitions quoted in the user's words true; routed
  EXPECTED **29/30** (only K10 `modify/true` both languages, inside the ≥27/30
  floor); same intent **30/30**; `chooseMode` parity true; K02 class parity
  `MEDIUM`; K03 both non-mutating `["no_run","no_write"]`; K26 both `[]`,
  `remember`.
- `hello.txt`: create ckb/en both `agent`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; read-only controls both `chat`,
  non-mutating, `files=["hello.txt"]`, limits `[]` (primary `inspect` vs
  `explain`, both non-mutating).
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]` distinct
  3; three asks pending, re-ask skipped ("asked recently"); answering the
  first → ANSWERED, other two PENDING on disk; `shouldAsk` answered false,
  fresh true, other pending false; answer bound `نەخێر`.
- Suites: `node tests/test-sorani.mjs` → **388 passed, 0 failed** (exit 0);
  `node tests/test-tries.mjs` → **89 passed, 0 failed** (exit 0).

## Reviewer's audit scores at 25fd792

SPEC 6/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: one plan-only rule that accepts "plan only" / "only <write|make|create|
draft|prepare> [a|the|first] plan" in either order, and in `sorani.js` map
`تەنها پلان` with any noun ending (`پلانێک`, `پلانەکە`) plus a light verb
`دروست/نووسین` to "plan only" or "only make a plan".

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3s);
they do not measure unseen quality again.
