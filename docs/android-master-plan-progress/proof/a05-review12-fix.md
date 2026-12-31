# A05 owner fixes after the eleventh independent review

Owner: Freebuff. Reviewed base: `4e69e36` (product code `e6bc02e`; rejected in
`review12-a05-audit.md`). Fix commit:
`77d3806a4e56e06a656588406b1b6de7e61dc903`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review12-a05-audit.md) | Root cause | Fix |
|---|---|---|
| AA16 Sorani "without modifying any file" loses `no_write` | In `sorani.js` the "without <gerund>" branch consumed only the single token after `بەبێ`, so `هیچ فایلێک` came out as two clauses (`any, file`); `clauseAfter` in `requestlimits.js` then split the negated object at the emitted comma, leaving `any` | `sorani.js`: when the token after the gerund is `هیچ` or `چ` (any) and the next token is a word, the two render as one object (`any file`), giving the gloss `without changing any file.` and `no_write` as in English |

Files: `sorani.js`, `tests/test-sorani.mjs` (new section 3l, 285 → 291
assertions), `CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 77d3806

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`77d3806`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 291 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `77d3806`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review12-unseen.json` (AA01–AA26): **parity 25/26**; all 52 language
  rows match limits and mutating. The one primary difference is AA17 (Sorani
  `recover` via "error", English `modify` via "typo"; both mutating, limits
  `[]`), withdrawn by the reviewer. Reviewer probes: `بەبێ دەستکاریکردنی هیچ
  فایل`, `بەبێ دەستکاریکردنی چ فایلێک`, `بەبێ دەستکاریکردنی فایلەکان`,
  `بەبێ دەستکاریکردنی هیچ شتێک` → `["no_write"]`.
- `a05-review11-unseen.json` (Z01–Z27): parity **27/27** (52/54 rows; Z09
  `no_database` in both languages, fixture label `no_run`).
- `a05-review10-unseen.json` (Y01–Y26): parity **26/26** (52/52 rows).
- `a05-review9-unseen.json` (X01–X26): parity 25/26; 50/54 rows (X19
  primary-only, X07 extra subset, both withdrawn).
- `a05-review8-unseen.json` (W01–W27): parity **27/27** (48/54 rows; W05
  `wait_approval` both by design, W13/W26 `protect:` withdrawn).
- `a05-review7-unseen.json` (V01–V26): parity **26/26** (52/52 rows).
- `a05-review6-unseen.json` (U01–U26): parity 25/26 (U23 primary only; U08,
  U23, U24 withdrawn); 46/52 rows by original labels.
- `a05-review5-unseen.json` (T01–T26): parity **26/26** (52/52 rows).
- `a05-review4-unseen.json` (R01–R27): parity **27/27** (50/54 rows; R14, R27
  recorded label disputes).
- `a05-review3-unseen.json` (N01–N28): parity **28/28** (38/54 rows by
  original labels).

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- The `intentcard` is still requested for some Sorani rows where English
  needs none (one extra model call, add-only).
- The reviewer's design note (one shared pre-reader, object/verb table and
  clause normaliser across `sorani.js`, `requestlimits.js`, `intents.js`,
  `goal-contract.js`), folder protection for a not-yet-existing folder, the
  AA17/X19/Y17/Z09 label notes, and K10 in the plan's 30 cases are not
  addressed here; this pass fixes the reported item only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `77d3806` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
