# A05 owner fixes after the eighth independent review

Owner: Freebuff. Reviewed base: `7664bdd` (product code `fe292c8`; rejected in
`review9-a05-audit.md`). Fix commit:
`1f582d83a0a286d9c7f2cd7ee4782f1a38447767`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review9-a05-audit.md) | Root cause | Fix |
|---|---|---|
| X06 "do not run the tests" loses `no_run` in both languages | The no_run object list named commands, scripts, anything and some programs but not tests, test suite or package runners | `requestlimits.js`: the named-program alternative also reads `tests?`, `test suite`, `suites?`, `specs?`, `npm`, `yarn`, `pnpm`, `bun`, `node`, `python3?`, `make` |
| X07 Sorani `تەنها پلان، هیچ کۆدێک مەگۆڕە` loses `wait_approval` and `no_write` | Gloss order put `پلان` inside the negated clause (`only do not change plan any code`), so neither PLAN_ONLY nor the `no_write` object matched | `sorani.js`: phrase `تەنها پلان` = "plan only"; `renderClause` moves the "plan only" phrase to the sentence lead, so the gloss is `plan only do not change any code` (both languages: `no_source_change`, `no_write`, `wait_approval`) |
| Decision key default shared one empty key | `key ?? title ?? question` accepted the defaulted empty `title` | `decisionengine.js`: `buildDecision` uses `key \|\| title \|\| question \|\| "decision"`; `ask` computes the gate key the same way |

Files: `sorani.js`, `requestlimits.js`, `decisionengine.js`,
`tests/test-sorani.mjs` (new section 3i, 256 → 263 assertions),
`CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 1f582d8

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`1f582d8`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 263 passed, 0 failed | 0 |
| `node tests/test-fresh-task.mjs` | 25 passed, 0 failed | 0 |
| `node tests/test-unifywise.mjs` | 74 passed, 0 failed | 0 |
| `node tests/test-v108.mjs` | 71 passed, 0 failed | 0 |
| `node tests/test-v129.mjs` | 42 passed, 0 failed | 0 |
| `node tests/test-v91.mjs` | 78 passed, 0 failed | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |
| `node tests/test-router.mjs` | 144 passed, 0 failed | 0 |
| `node tests/test-route.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-v120.mjs` | 68 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |
| `node tests/test-tries.mjs` | 89 passed, 0 failed | 0 |
| `node tests/test-audit-routing.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-yolo-unlimited.mjs` | 49 passed, 0 failed | 0 |
| `node tests/test-understanding.mjs` | 43 passed, 0 failed | 0 |
| `node tests/test-audit-completion.mjs` | 63 passed, 0 failed | 0 |
| `node tests/test-v1222-evidence-goal.mjs` | 10 passed | 0 |
| `node tests/test-readonly-state.mjs` | 58 passed, 0 failed | 0 |
| `node tests/test-ask.mjs` | 58 passed, 0 failed | 0 |

The full fast lane was not rerun at `1f582d8`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review9-unseen.json` (X01–X26): **parity 25/26**; 25/26 pairs match
  limits and mutating. The two label differences agree in both languages:
  X07 carries `no_source_change` in both (the reviewer withdrew that extra
  label as a subset of `no_write`), and the one primary difference is X19
  (Sorani `recover` via "error", English `modify` via "fix the typo"; both
  mutating, limits `[]`), which the reviewer also withdrew. Reviewer
  follow-ups: `Do not run the tests.`, `Do not run the test suite.`,
  `Do not run npm test.`, `تاقیکردنەوەکان ڕەن مەکە.` → `["no_run"]`;
  `تەنها پلان، هیچ کۆدێک مەگۆڕە.` → `["no_source_change","no_write","wait_approval"]`;
  `تەنها پلان، هیچ کۆدێک مەنووسە.` → `["no_write","wait_approval"]`;
  three default-title Sorani questions get three distinct non-empty keys
  (`یەکەم-پرسیار-`, `دووەم-پرسیار-`, `سێیەم-پرسیار-`).
- `a05-review8-unseen.json` (W01–W27): parity **27/27** (48/54 rows; W05
  `wait_approval` in both by design, W13/W26 `protect:` withdrawn).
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
- The reviewer's design note (one shared pre-reader, object table and clause
  splitter across `sorani.js`, `requestlimits.js`, `intents.js`,
  `goal-contract.js`), folder protection for a not-yet-existing folder, the
  X19 primary difference, and K10 in the plan's 30 cases are not addressed
  here; this pass fixes the reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `1f582d8` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
