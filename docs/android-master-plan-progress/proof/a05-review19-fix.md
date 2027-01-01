# A05 owner fixes after the eighteenth independent review

Owner: Freebuff. Reviewed base: `25fd792` (product code `6139240`; rejected in
`review19-a05-audit.md`). Fix commit:
`1e45b0192e70f25a48214520619d03204b7b32f1`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review19-a05-audit.md) | Root cause | Fix |
|---|---|---|
| HH04 `سەرەتا تەنها پلانێک دروست بکە؛ هیچ فایلێک دەستکاری مەکە.` (gloss "only create first plan. do not modify any file.") and English `Only create a plan; …` lose `wait_approval` | `PLAN_ONLY` in `requestlimits.js` accepted `make`/`write`/`draft`/`prepare`/`explain`/… but not `create`; the Sorani indefinite `پلانێک` glosses "plan" and the verb `دروست بکە` glosses "create", giving "only create first plan." which the rule did not match | `requestlimits.js`: `PLAN_ONLY` accepts `create` in both the `only create a plan` form and the `only <verb> … plan` list ("only create first plan", "only create plan") |

Files: `requestlimits.js`, `tests/test-sorani.mjs` (new section 3s, 388 → 397
assertions), `CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 1e45b01

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`1e45b01`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 397 passed, 0 failed | 0 |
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
17/20, sorani-blind2 15/18.

The full fast lane was not rerun at `1e45b01`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review19-unseen.json` (HH01–HH26): **parity 26/26**, all 52 rows right
  by the reviewer's frozen labels (52/54 by probe4's baseline). HH04:
  `سەرەتا تەنها پلانێک دروست بکە؛ هیچ فایلێک دەستکاری مەکە.` → gloss `only
  create first plan. do not modify any file.` → `["no_write","wait_approval"]`,
  non-mutating, `inspect`; `First make a plan only; do not edit any file.` →
  `["no_write","wait_approval"]`, non-mutating, `inspect`. Follow-ups:
  `تەنها پلانێک دروست بکە؛ …`, `تەنها پلانێک بنووسە؛ …`, `سەرەتا تەنها
  پلانێکم پێ بدە؛ …`, `Only create a plan; do not edit any file.`, `Only
  create a plan.`, `Only write a plan.` → `wait_approval` present.
- `a05-review18-unseen.json` (GG01–GG26): parity **26/26** (52/54 rows).
- `a05-review17-unseen.json` (FF01–FF26): parity **26/26** (52/54 rows).
- `a05-review16-unseen.json` (EE01–EE26): probe parity 25/26; all 52 rows have
  limits and mutating right; EE14 primary-only (`inspect` vs `discover`, both
  non-mutating, `["no_content_read"]`).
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
- The phrase table still does not map `تەنها پلان` with noun endings directly;
  the gloss "only create first plan." reaches `PLAN_ONLY` through its English
  words instead.
- The reviewer's design note (one shared normaliser/action table across
  `sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`), K10 in
  the plan's 30 cases (advisory), HH21 "rename color button" gloss note, the
  earlier primary-only notes (AA17, BB04, DD11, EE14, U23, X19) and
  untranslated gloss leftovers (`بیست`, `یەکەمی`, `بارکردن`, `ڕیمۆت`,
  `کەسێک`, `کاشەی`, `بەتاڵە`, `سەرکەوتوون`, `کاتی`, `پێ`, `یەکی`, `تیمەکە`
  and older ones) are not addressed here; this pass fixes the one reported
  item only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `1e45b01` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
