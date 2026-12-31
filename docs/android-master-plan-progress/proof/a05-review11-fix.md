# A05 owner fixes after the tenth independent review

Owner: Freebuff. Reviewed base: `6132f26` (product code `0494374`; rejected in
`review11-a05-audit.md`). Fix commit:
`e6bc02e79d444a959d4715ad55f6fedde8e96dbe`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review11-a05-audit.md) | Root cause | Fix |
|---|---|---|
| Z12 "Commit nothing" / "Push nothing" loses the prohibition in English | `plainNegation`'s "`<verb>` nothing" rewrite listed ten verbs without commit/push, and `prohibitedCommands` needs a negation word | `requestlimits.js`: the rewrite also covers commit, push, merge, publish, deploy, upload, share, add, create, apply and execute, so "Commit nothing to this branch." reads "do not commit anything to this branch" and the commit/push rules fire (Sorani twin unchanged) |
| Z17 Sorani "do offline work" loses `offline` | OFFLINE required the verb before "offline" (`work offline`); the Sorani gloss order is "do offline work" | `requestlimits.js`: OFFLINE also reads `offline work/task(s)/mode/use/build/run`; "the offline model" stays a model phrase, not offline |
| Z09 Sorani `no_database` extra where English "execute" had none | The database prohibition's verb list had `run` but not `execute`; the Sorani gloss maps `جێبەجێ مەکە` to `run` under negation | `goal-contract.js`: the database prohibition reads `execute` like `run`, so "Do not execute the migration script." bans migrations as the Sorani twin and "Do not run …" already did |

Files: `requestlimits.js`, `goal-contract.js`, `tests/test-sorani.mjs` (new
section 3k, 275 → 285 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at e6bc02e

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`e6bc02e`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 285 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `e6bc02e`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review11-unseen.json` (Z01–Z27): **parity 27/27**; all 54 language rows
  agree on limits and mutating. 26/27 pairs match the fixture's labels exactly;
  Z09 now returns `["no_database","no_run"]` in both languages (the fixture
  label was `["no_run"]`; "Do not run the migration script." already returned
  `["no_database","no_run"]`). Reviewer follow-ups: `Commit nothing to this
  branch.`, `Commit nothing.`, `Commit nothing yet.` → `["no_commit"]`,
  `prohibitedCommands` `["commit"]`; `Push nothing to the remote.` →
  `["no_push"]`, `["push"]`; `ئۆفلاین کار بکە.`, `Work offline.`,
  `بێ ئینتەرنێت کار بکە.` → `["offline"]`; `Use the offline model.` → `[]`;
  `Do not execute the migration script.` and `سکریپتی مایگرەیشن جێبەجێ مەکە.`
  → `["no_database","no_run"]`, `prohibitedCommands` `["database"]`;
  `Do not execute the database script.` → `["no_database","no_run"]`.
- `a05-review10-unseen.json` (Y01–Y26): parity **26/26** (52/52 rows).
- `a05-review9-unseen.json` (X01–X26): parity 25/26; 50/54 rows (X19
  primary-only, X07 extra subset, both withdrawn by the reviewer).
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
  clause splitter across `sorani.js`, `requestlimits.js`, `intents.js`,
  `goal-contract.js`), folder protection for a not-yet-existing folder, the
  X19/Y17/Z09 label notes, and K10 in the plan's 30 cases are not addressed
  here; this pass fixes the reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `e6bc02e` with a new frozen set.
This file's 27 prompts are now seen; a new set must be written before reading
the changed rules.
