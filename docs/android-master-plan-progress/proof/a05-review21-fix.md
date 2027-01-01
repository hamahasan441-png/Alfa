# A05 owner fixes after the twentieth independent review

Owner: Freebuff. Reviewed base: `c146c0a` (product code `26dea9a`; rejected in
`review21-a05-audit.md`). Fix commit:
`facca19542352bcc1807dc69d5848cb10e7e159f`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review21-a05-audit.md) | Root cause | Fix |
|---|---|---|
| JJ14 `Never delete old log files from the server.` → `[]` while Sorani `هەرگیز فایلەکانی لۆگی کۆن لە سێرڤەرەکە مەسڕەوە.` → `["no_delete"]`; follow-ups `Never delete old log files.`, `Do not delete temporary files.` → `[]` | the `no_delete` object in `requestlimits.js` required a determiner (`the/my/our/your/these/those/all/any`) before `files`, so adjective-first plurals missed | `requestlimits.js`: the `no_delete` object also accepts one to three determiner-less words before `files` (`(?:[\p{L}\p{N}_-]+\s+){1,3}files?\b`); "Do not delete files." still matches through the existing `files` alternative, and a bare single noun without `files` is not added |
| JJ04 `تەنها پلانێک ئامادە بکە، هیچ کۆدێک مەنووسە.` glossed `only do plan ئامادە, do not write any code.` → `["no_write"]` only; `تەنها پلانێک ئامادە بکە.` → `[]` | `ئامادە` (prepare) was not in the Sorani lexicon/LIGHT, so the gloss left it untranslated and `بکە` glossed "do" | `sorani.js`: `LIGHT` maps `prepare` → `ئامادە`; the gloss becomes `only prepare plan, do not write any code.` / `only prepare plan.`, which `PLAN_ONLY` reads as `wait_approval` |

Files: `requestlimits.js`, `sorani.js`, `tests/test-sorani.mjs` (new section
3u, 410 → 422 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at facca19

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`facca19`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 422 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `facca19`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review21-unseen.json` (JJ01–JJ26): both reported items fixed. JJ14
  `Never delete old log files from the server.` → `["no_delete"]`;
  `هەرگیز فایلەکانی لۆگی کۆن لە سێرڤەرەکە مەسڕەوە.` → `["no_delete"]`;
  `Never delete old log files.`, `Do not delete temporary files.`,
  `Do not delete old backup files.` → `["no_delete"]`. JJ04
  `تەنها پلانێک ئامادە بکە، هیچ کۆدێک مەنووسە.` → gloss `only prepare plan,
  do not write any code.` → `["no_write","wait_approval"]`, non-mutating,
  `inspect`; `Prepare a plan only, and do not write any code.` →
  `["no_write","wait_approval"]`; `تەنها پلانێک ئامادە بکە.` → gloss `only
  prepare plan.` → `["wait_approval"]`; `Prepare a plan only.` →
  `["wait_approval"]`. All 26 twins now agree on limits and mutating (the
  remaining probe4 differences are the reviewer's withdrawn labels JJ03,
  JJ16, JJ24 and the JJ15 primary-only note: EN `execute` vs CKB `inspect`,
  both non-mutating, `["offline"]`; probe4 baseline: full 44/54, combined
  parity 23/26).
- `a05-review20-unseen.json` (II01–II26): parity **26/26** (52/54 rows).
- `a05-review19-unseen.json` (HH01–HH26): parity **26/26** (52/54 rows).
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
- The reviewer's design note (one shared normaliser/action table across
  `sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`), K10 in
  the plan's 30 cases (advisory), JJ15/JJ19/JJ25 primary-only differences,
  JJ24 shared quoted-error misread (both `recover`/mutating, limits `[]`),
  JJ03/JJ11/JJ16/JJ20 withdrawn labels and untranslated gloss leftovers
  (`تۆڕ`, `پەڕەی`, `بەتاڵ`, `دەڵێت` and older ones) are not addressed here;
  this pass fixes the two reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `facca19` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
