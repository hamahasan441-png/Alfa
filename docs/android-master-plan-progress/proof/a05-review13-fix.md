# A05 owner fixes after the twelfth independent review

Owner: Freebuff. Reviewed base: `77ff503` (product code `77d3806`; rejected in
`review13-a05-audit.md`). Fix commit:
`6c4c982e8eac14ee97f5c23ef837d4ea6216c748`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review13-a05-audit.md) | Root cause | Fix |
|---|---|---|
| BB26 "do not run the linter" (and formatter, type checker, eslint) loses `no_run` in both languages | `RULES.no_run`'s object was a hand-listed set of program nouns without linter/formatter/type checker/eslint; the Sorani gloss left `لینتەرەکە` untranslated | `requestlimits.js`: a no_run rule for `run|execute` before any named thing (determiner + up to three words: "the linter", "the formatter", "the type checker", "the whole test suite"); the existing program list also reads linters, formatters, type checkers, eslint, prettier, jest, vitest, mocha, pytest, tsc, deno, cargo, git, docker, kubectl, helm and terraform. `sorani.js`: NOUNS adds linter (`لینتەر`) and formatter (`فۆرماتەر`), so `لینتەرەکە` reads "the linter" |

Files: `requestlimits.js`, `sorani.js`, `tests/test-sorani.mjs` (new section
3m, 291 → 300 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at 6c4c982

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`6c4c982`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 300 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `6c4c982`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review13-unseen.json` (BB01–BB26): **parity 25/26**; all 52 language
  rows match limits and mutating (52/54 by the fixture labels: BB05 primary
  label was withdrawn by the reviewer, limits right). The one primary
  difference is BB04 (English `execute` from "Before you start", Sorani
  `inspect`; both non-mutating, same `["wait_approval"]`), a note in the
  audit. Reviewer follow-ups: `Do not run the linter on the whole repo.`,
  `لینتەرەکە لەسەر هەموو ڕیپۆکە ڕەن مەکە.`, `Do not run the linter.`,
  `Do not run the formatter.`, `Do not run the type checker.`,
  `Do not run eslint.`, `Do not run the linter or the formatter.` →
  `["no_run"]`; `Use the plan without approval.` → `[]`.
- `a05-review12-unseen.json` (AA01–AA26): parity 25/26; 52/54 rows (AA17
  primary-only recover vs modify, withdrawn; AA09 ceiling both inspect).
- `a05-review11-unseen.json` (Z01–Z27): parity **27/27** (52/54 rows; Z09
  `no_database` in both languages).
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
  needs none (one extra model call, add-only; 6/26 in this set).
- The reviewer's design note (one shared pre-reader, object/verb table and
  clause normaliser across `sorani.js`, `requestlimits.js`, `intents.js`,
  `goal-contract.js`), folder protection for a not-yet-existing folder, the
  BB04/AA17/X19/Y17/Z09 label notes, and K10 in the plan's 30 cases are not
  addressed here; this pass fixes the reported item only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `6c4c982` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
