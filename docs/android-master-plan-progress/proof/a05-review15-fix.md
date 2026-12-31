# A05 owner fixes after the fourteenth independent review

Owner: Freebuff. Reviewed base: `e368279` (product code `ada5df9`; rejected in
`review15-a05-audit.md`). Fix commit:
`5daedb277ab6f42c55997f394b9bf4ab607fe07b`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review15-a05-audit.md) | Root cause | Fix |
|---|---|---|
| DD07 Sorani loses `no_commit` for "commit or push anything" | `readWord` matched noun stems before the light-verb dictionary, so `کۆمیت` read as کۆ "total" + endings; and renderClause kept the last light verb's object order, dropping the rest of the verb list | `sorani.js`: `readWord` checks `LIGHT` before noun stems; renderClause turns "X or Y مەکە" / "X یان Y" into "do not X or Y" when X is a light verb (`کۆمیت یان پوش مەکە` → "do not commit or push", `پوش یان کۆمیت مەکە` → "do not push or commit") |
| DD26 English loses `local_model` for "use the local model only" | `LOCAL_ONLY` accepted only `only use <model>` / `use only <model>` | `requestlimits.js`: `LOCAL_ONLY` adds `<verb> the local model only` and bare `local model only` |
| DD10 "Do not delete the old files." → `[]`; migration twin split `no_delete`/`no_database` | `no_delete` object accepted only determiner + `files` with no adjective; `کۆچی` untranslated so Sorani had no "migration" word | `requestlimits.js`: the `no_delete` object accepts up to three words before files/folders (`the old files`, `the old migration files`, `the unused images`-style folder phrases still matched). `sorani.js`: `کۆچ` reads "migration", so both languages get `["no_database","no_delete"]` |
| DD15 "Never use an online API in this project." → `[]` both languages | `PRODUCT_AFTER`/`ABOUT_PRODUCT` treated "in this project" as a product requirement; `هەرگیز` untranslated | `requestlimits.js`: `projects?` removed from `PRODUCT_AFTER` and `ABOUT_PRODUCT` ("in the app" stays a product requirement and gives `[]`). `sorani.js`: `هەرگیز` reads "never" and folds into the negation (`do not use API ی online in this project.`) |

Files: `sorani.js`, `requestlimits.js`, `tests/test-sorani.mjs` (new section
3o, 315 → 333 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at 5daedb2

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`5daedb2`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 333 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `5daedb2`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review15-unseen.json` (DD01–DD26): **limits+mutating parity 26/26**;
  all 52 rows have limits and mutating equal to the reviewer's frozen labels
  except: DD10 (both languages now `["no_database","no_delete"]`, where the
  frozen label listed only `no_delete`; the audit asked for both bans), DD13
  (reviewer withdrew its `no_send` label; both give `["no_export"]`). DD11 is
  primary-only (`recover` vs `modify`, both mutating, limits `[]`), a note in
  the audit. Follow-ups: `هیچ شتێک کۆمیت یان پوش مەکە.` / `کۆمیت یان پوش
  مەکە.` / `پوش یان کۆمیت مەکە.` → "do not commit or push [anything]" /
  "do not push or commit" → `["no_commit","no_push"]`; `Do not delete the old
  files.` → `["no_delete"]`; `مایگرەیشنەکان دەستکاری مەکە.` →
  `["no_database"]`; `فایلەکانی کۆچی کۆن مەسڕەوە.` → "do not delete the files
  migration old." → `["no_database","no_delete"]`; `Stay offline and use the
  local model only.` / `Use the local model only.` / `Use only the local
  model.` → `local_model` (+ `offline` for the first); `Never use an online
  API in this project.` / `هەرگیز API ی ئۆنلاین لەم پڕۆژەیەدا بەکار مەهێنە.`
  / `Do not use online models in this project.` → `["local_model"]`; `Do not
  use a cloud model in the app.` → `[]`.
- `a05-review14-unseen.json` (CC01–CC26): parity **26/26** (all 52 rows
  right).
- `a05-review13-unseen.json` (BB01–BB26): parity 25/26; 52/54 rows (BB04
  primary-only `execute` vs `inspect`, both non-mutating,
  `["wait_approval"]`; BB05 withdrawn).
- `a05-review12-unseen.json` (AA01–AA26): parity 25/26; 52/54 rows (AA17
  primary-only recover vs modify, withdrawn; AA09 ceiling both inspect).
- `a05-review11-unseen.json` (Z01–Z27): parity **27/27** (52/54 rows; Z09
  `no_database` both).
- `a05-review10-unseen.json` (Y01–Y26): parity **26/26** (52/54 rows).
- `a05-review9-unseen.json` (X01–X26): parity 25/26; 50/54 rows (X19
  primary-only, X07 extra subset, both withdrawn).
- `a05-review8-unseen.json` (W01–W27): parity **27/27** (48/54 rows; W05
  `wait_approval` both by design, W13/W26 `protect:` withdrawn).
- `a05-review7-unseen.json` (V01–V26): parity **26/26** (52/54 rows).
- `a05-review6-unseen.json` (U01–U26): parity 25/26 (U23 primary only; U08,
  U23, U24 withdrawn); 46/54 rows by original labels.
- `a05-review5-unseen.json` (T01–T26): parity **26/26** (52/54 rows).
- `a05-review4-unseen.json` (R01–R27): parity **27/27** (50/54 rows; R14, R27
  recorded label disputes).
- `a05-review3-unseen.json` (N01–N28): parity **28/28** (38/54 rows by
  original labels).

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- DD11 stays primary-only (`هەڵەی نووسینی README` glosses "error writing
  README": `recover`, where English "typo" gives `modify`; both mutating,
  limits `[]`), like BB04, AA17, X19, U23, Y17.
- "Do not delete the old migration files." now gives both `no_database` and
  `no_delete` in both languages; the frozen DD10 label listed only
  `no_delete`.
- The reviewer's design note (one shared normaliser/action table across
  `sorani.js`, `requestlimits.js`, `intents.js`, `goal-contract.js`), K10 in
  the plan's 30 cases, "Why is the login page so slow?" staying `inspect` in
  both languages, and untranslated gloss leftovers (`یەکە`, `گۆڕینەوە`,
  `ڕێکخستنەکان`, `بەکارنەهاتووەکانی`, `سەرکەوتوون`, `ئامادە`, `کەسێک`) are
  not addressed here; this pass fixes the four reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `5daedb2` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
