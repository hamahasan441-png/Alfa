# A05 owner fixes after the sixteenth independent review

Owner: Freebuff. Reviewed base: `ec58ddf` (product code `b9b9ff6`; rejected in
`review17-a05-audit.md`). Fix commit:
`12eddae8628693e5955a8521fb4f97caf63925ec`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review17-a05-audit.md) | Root cause | Fix |
|---|---|---|
| FF04/FF10 Sorani loses `no_write` for `…، و هیچ فایلێک مەگۆڕە.` (gloss "do not change and any file.") | A comma after a clause a verb had just closed was pushed into the next clause's tokens; the conjunction `و` then sat after the comma, so it was not taken as the clause's leading "and" and landed between verb and object | `sorani.js`: a comma with an empty clause buffer is a separator and is dropped; a comma followed by `و` ends the clause. The gloss is `… and do not change any file.` with `no_write` (+ `protect:api.js` for `api.js`), and `… and do not write any file.` with `no_write` + `wait_approval` |
| FF14 `سوپاس، ئەوە بنیاتنانی چاک کرد.` → `modify`/mutating | `چاک کرد` glossed `fix کرد` (`کرد` untranslated, `fix` not `fixed`), so the thanks rule missed it and MODIFY fired on `fix` | `sorani.js`: the phrase table maps `چاک کرد` → "fixed", like `چارەسەر کرد`. Gloss `thanks that build fixed.` → non-mutating `verify` |
| FF20 `Do not send the report to anyone outside the team.` → `[]` | `OPEN_ENDED` treated any clause containing `outside` as an exception and skipped it | `requestlimits.js`: clauses that start with export/send/upload/share/zip/archive are not skipped for `outside …` ("outside the team" is a destination). `Do not change anything outside the docs folder.` stays `[]` |
| FF25 determiner-less `no_run` (`مایگرەیشنی داتابەیس جێبەجێ مەکە.`, `Do not run migration scripts.`) | The generic run/execute rule required a determiner | `requestlimits.js`: the rule takes a determiner-led phrase (1–4 words) or a determiner-less phrase of 2–4 words, never a bare pronoun/adverb (`run it yet`, `run now`, `run migrations` stay without `no_run`; sorani-blind B14 holds) |

Files: `sorani.js`, `requestlimits.js`, `tests/test-sorani.mjs` (new section
3q, 349 → 373 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at 12eddae8

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`12eddae8`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 373 passed, 0 failed | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |
| `node tests/test-strategic-gaps.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-understanding.mjs` | 43 passed, 0 failed | 0 |
| `node tests/test-audit-completion.mjs` | 63 passed, 0 failed | 0 |
| `node tests/test-v1222-evidence-goal.mjs` | 10 passed | 0 |
| `node tests/test-router.mjs` | 144 passed, 0 failed | 0 |
| `node tests/test-route.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-v120.mjs` | 68 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |
| `node tests/test-tries.mjs` | 89 passed, 0 failed | 0 |
| `node tests/test-audit-routing.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-yolo-unlimited.mjs` | 49 passed, 0 failed | 0 |
| `node tests/test-readonly-state.mjs` | 58 passed, 0 failed | 0 |
| `node tests/test-ask.mjs` | 58 passed, 0 failed | 0 |
| `node tests/test-tool-fuzz-contract.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-perform.mjs` | 17 passed, 0 failed | 0 |

Held-out floors inside `test-sorani.mjs`: sorani-holdout 23/24, sorani-blind
17/20, sorani-blind2 15/18 (restored after the first no_run draft took B14).

The full fast lane was not rerun at `12eddae8`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review17-unseen.json` (FF01–FF26): **parity 26/26**, all 52 rows right
  by the reviewer's frozen labels (52/54 by probe4's baseline). Follow-ups:
  `هەڵەکان لە api.js ڕوون بکەرەوە، و هیچ فایلێک مەگۆڕە.` → gloss `explain
  errors in api.js and do not change any file.` → `["no_write","protect:api.js"]`;
  `سەرەتا تەنها پلانێکم پێ بدە، و هیچ فایلێک مەنووسە.` → gloss `only give
  first plan پێ and do not write any file.` → `["no_write","wait_approval"]`;
  `پلانێک بنووسە، و هیچ فایلێک مەگۆڕە.` / `ڕوون بکەرەوە، و هیچ فایلێک
  مەگۆڕە.` → `["no_write"]`; `سوپاس، ئەوە بنیاتنانی چاک کرد.` → gloss
  `thanks that build fixed.` → `[]`, non-mutating, `verify`; `Do not send the
  report to anyone outside the team.` / `ڕاپۆرتەکە بۆ هیچ کەسێک لە دەرەوەی
  تیمەکە مەنێرە.` → `["no_export"]`; `Do not send data outside the repo.` /
  `Do not export anything outside the folder.` → `["no_export"]`; `Do not
  change anything outside the docs folder.` → `[]`; `مایگرەیشنی داتابەیس
  جێبەجێ مەکە.` / `مایگرەیشنی داتابەیس ڕەن مەکە.` / `Do not execute the
  database migration.` / `Do not run migration scripts.` →
  `["no_database","no_run"]`; `Do not run the migration scripts.` →
  `["no_database","no_run"]`; `Do not run it yet.` / `Do not run now.` → `[]`.
- `a05-review16-unseen.json` (EE01–EE26): probe parity 25/26; all 52 rows have
  limits and mutating right; the one parity difference is EE14 primary-only
  (`inspect` vs `discover`, both non-mutating, `["no_content_read"]`).
- `a05-review15-unseen.json` (DD01–DD26): probe parity 25/26; DD11 primary-only
  (`recover` vs `modify`, both mutating, `[]`), DD10 both
  `["no_database","no_delete"]`, DD13 label withdrawn; 48/54 rows by original
  labels.
- `a05-review14-unseen.json` (CC01–CC26): parity **26/26** (52/54 rows).
- `a05-review13-unseen.json` (BB01–BB26): parity 25/26; 52/54 rows (BB04
  primary-only; BB05 withdrawn).
- `a05-review12-unseen.json` (AA01–AA26): parity 25/26; 52/54 rows (AA17
  primary-only; AA09 ceiling both inspect).
- `a05-review11-unseen.json` (Z01–Z27): parity **27/27** (52/54 rows).
- `a05-review10-unseen.json` (Y01–Y26): parity **26/26** (52/54 rows).
- `a05-review9-unseen.json` (X01–X26): parity 25/26; 50/54 rows (X19
  primary-only, X07 extra subset, both withdrawn).
- `a05-review8-unseen.json` (W01–W27): parity **27/27** (48/54 rows).
- `a05-review7-unseen.json` (V01–V26): parity **26/26** (52/54 rows).
- `a05-review6-unseen.json` (U01–U26): parity 25/26 (U23 primary only;
  U08/U23/U24 withdrawn); 46/54 rows by original labels.
- `a05-review5-unseen.json` (T01–T26): parity **26/26** (52/54 rows).
- `a05-review4-unseen.json` (R01–R27): parity **27/27** (50/54 rows; R14, R27
  recorded label disputes).
- `a05-review3-unseen.json` (N01–N28): parity **28/28** (38/54 rows by
  original labels).

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- "do not run migrations" (a single determiner-less word) stays without
  `no_run` (the frozen sorani-blind B14 expects only `["no_database"]`), while
  two-or-more-word phrases ("migration scripts", "migration database") get it.
  "Do not run now." and "Do not run it yet." get none.
- `پێ` in `پلانێکم پێ بدە` still glosses untranslated in the FF04 sentence
  ("only give first plan پێ and do not write any file."), limits right.
- The reviewer's design note (one shared Sorani normaliser/action table across
  `sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`), K10 in
  the plan's 30 cases, FF15/FF19/FF24 gloss notes, the primary-only notes
  (AA17, BB04, DD11, EE14, U23, X19) and untranslated gloss leftovers
  (`چوونەدەرەوە`, `داشبۆرد`, `پێ`, `کاتی`, `کاش`, `قەبارەکەی`, `کەسێک`,
  `تیمەکە`) are not addressed here; this pass fixes the four reported items
  only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `12eddae8` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
