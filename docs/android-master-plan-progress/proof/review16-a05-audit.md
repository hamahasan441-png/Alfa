# Sixteenth review, A05: independent review at a76ead6 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 13)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`a76ead6220df8e73be6d3ae4fc80496051ae7be1` (product code
`5daedb277ab6f42c55997f394b9bf4ab607fe07b`). Decision: **REJECT for A05 at
`a76ead6` / code `5daedb2`.** The owner's fixes are in
`b9b9ff6e946352152adc45be8e4222a82379dc3c`; see `a05-review16-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05m/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (EE01–EE26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review16-unseen.json`, sha256
`a14b5aa9f21439a8aad0cfd6e6f2958b81d6d65c37f059c7741973907723d0f3`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC/DD sets,
`tests/test-sorani.mjs` §3b–§3o and the plan's 30 cases.

First run: **22/26 pairs fully right**; limits right **50/52** rows; mutating
right 50/52; **parity limits+mutating 24/26**; parity including primary 24/26;
invented limits none; false protected targets none.

## Why this is a reject — the reviewer's unmet list

1. **EE06 — Sorani loses `offline` when the scope comes first.**
   `Work without internet for this task.` → `["offline"]`.
   `بۆ ئەم کارە بەبێ ئینتەرنێت کار بکە.` → gloss `without do for this work
   internet work.` → `[]`. Follow-ups: `بەبێ ئینتەرنێت کار بکە.` → gloss
   `without do internet work.` → `["offline"]`; `بەبێ ئینتەرنێت ئەم کارە بکە.`
   → `["offline"]`. The leading `بۆ ئەم کارە` adds four words between "without"
   and "internet", past the 0–3 word window of the `OFFLINE` without-pattern.
2. **EE16 — both languages read a why-not-work question as a change request.**
   `Why doesn't the login page work after the update?` → `mut=true`,
   primary `modify`, intents `["modify"]`, limits `[]`;
   `بۆچی پەڕەی چوونەژوورەوە دوای ئەپدەیت کار ناکات؟` → gloss `why پەڕەی login
   after update does not work?` → same. Follow-ups: `Why doesn't the app work
   after the update?`, `Why doesn't it work after the update?`,
   `بۆچی ئەپەکە دوای ئەپدەیت کار ناکات؟` → all `modify/mut=true`;
   `Why is the app not working after the update?` → `recover/mut=true` with
   intents `["recover","modify"]`. The noun `update` fires the MODIFY signal,
   `doesn't work` is not an intent signal when a subject stands between the
   words, and the why-question rule required RECOVER with no MODIFY.
3. **EE18 — Sorani loses `local_model` for an external API with the
   indefinite enclitic.** `Keep this offline and do not call any external
   API.` → `["local_model","offline"]`; `ئەمە ئۆفلاین بهێڵە و هیچ API یەکی
   دەرەکی بانگ مەکە.` → gloss `keep this offline and do not call any API یەکی
   external.` → `["offline"]` only. Follow-ups: `هیچ API یەکی دەرەکی بانگ
   مەکە.` → `[]`; `API یەکی دەرەکی بەکار مەهێنە.` → `[]`; English `Do not call
   any external API.` → `["local_model"]`. `یەکی` is untranslated and the
   noun–adjective order (`API … دەرەکی`) does not match `ONLINE_MODEL`.

Notes (not counted): EE24 `In README.md, explain what \`npm run build\` does.`
and twin → both `verify`, non-mutating, limits `[]` (both agree; label was
`explain`, a primary-only note like BB04/AA17/X19); EE14 fine (limit right
both); `پەڕەی` is an untranslated gloss leftover.

## Earlier defect rows re-measured at HEAD

`a05-review3..15-unseen.json`: parity limits+mutating **28/28, 27/27, 26/26,
26/26, 26/26, 27/27, 26/26, 26/26, 27/27, 26/26, 26/26, 26/26, 26/26** (N, R,
T, U, V, W, X, Y, Z, AA, BB, CC, DD order). No lost limits or parity miss in
the 13 earlier sets: BB 26/26 limits (52/52 rows), primary-only BB04; AA 26/26
limits, primary-only AA17; Z 27/27 (`no_database` both on Z09); X primary-only
X19; CC 26/26 all rows; DD 26/26 limits+mutating (DD07 now
`["no_commit","no_push"]`, DD10 both `["no_database","no_delete"]`, DD15
`["local_model"]` both, DD26 both `["local_model","offline"]`; DD11/DD16/DD19/
DD20 primary-only notes, DD13 withdrawn label). N: 52/56 by original labels
(known label disputes), 50/56 mutating, 28/28 parity.

## Other required checks (all measured at HEAD a76ead6)

- Plan's 30 pairs: enforced-limit parity **30/30**; routed EXPECTED **29/30**
  (only K10 `modify/true` both languages, inside the ≥27/30 floor); same
  intent **30/30**; `chooseMode` parity **30/30**; K02 both `MEDIUM`,
  `["no_source_change"]`, mutating; K03 both `["no_run","no_write"]`,
  non-mutating; K10 both `["wait_approval"]`.
- `hello.txt`: ckb create prompt and English twin both `agent`,
  `modify/true`, `files=["hello.txt"]`, limits `[]`; read-only controls both
  `chat`, `inspect`, non-mutating, limits `[]`.
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]`; ask of
  three → all PENDING, re-ask skipped; `answerDecision` on the first →
  ANSWERED, other two remain PENDING after `reload()`; `shouldAsk` answered
  `false`, fresh key `true`.
- Suites: `node tests/test-sorani.mjs` → **333 passed, 0 failed** (floors
  sorani-holdout 23/24, sorani-blind 17/20, sorani-blind2 15/18);
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's audit scores at a76ead6

SPEC 5/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: one shared Sorani normaliser/action table (noun + indefinite enclitic +
adjective → English order; leading adjuncts around `without`) and one
diagnostic why-question rule applied before MODIFY keyword matches unless an
explicit imperative is present.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3p);
they do not measure unseen quality again.
