# A05 owner fixes after the seventh independent review

Owner: Freebuff. Reviewed base: `f6940bc` (product code `328d05f`; rejected in
`review8-a05-audit.md`). Fix commit:
`fe292c8d97d9ffe601aef804125d58ecf7ee2a58`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review8-a05-audit.md) | Root cause | Fix |
|---|---|---|
| W24 quoted text read as an order | Only double/curly quotes were masked (and not in `prohibitedCommands`); Sorani tokenized single-quoted words; backticked text reached the push/commit/deploy checks | `requestlimits.js`: exported `maskQuoted` (backtick, double, curly, single after a boundary, curly single) used on every sentence; `goal-contract.js`: `prohibitedCommands` masks quotes and keeps a backtick only after run/execute/invoke/use/call, and reads the semantic classes on prose without backticks; `prohibitedTargets`/`prohibitedFolders` mask single quotes too; `sorani.js`: single-quoted spans are one token |
| W25 paths leak into intents | FILE_RE and slash paths were not masked before signals | `intents.js`: `own` blanks FILE_RE matches, slash paths and single-quoted spans; signals, READ_ONLY_REQUEST, TELL_ME_WHY and recovery rules read `own` |
| W27 `do not fix anything` gives no `no_write` | `fix`/`repair` were not no_write verbs | `requestlimits.js`: `fix|repair` added to no_write |
| W11 `do not run the dev server` gives no `no_run` | The object list had commands/scripts/anything, not named programs | `requestlimits.js`: no_run object also reads server/app/site/website/daemon/watcher/process/service/preview/backend/frontend/build with an optional word before ("the dev server") |
| W15 `do not delete the logs folder` gives no `no_delete` | Folder objects were not in the no_delete object | `requestlimits.js`: no_delete object reads folders/directories/dirs |
| W07 `Keep this offline` loses offline | OFFLINE needed "stay/work/keep offline" with nothing between; `without … internet` allowed one word between | `requestlimits.js`: "keep this offline" and up to three words between without and internet/network/net/connection/web |
| W02 Sorani `without change` gives no `no_source_change` | The "it" rule needed an object after change | `requestlimits.js`: a bare change/modify/edit/touch/alter clause with no other change asked is no_source_change |
| W05 `only explain plan` lacks `wait_approval` | PLAN_ONLY read "plan only" and "only (write/make) plan" | `requestlimits.js`: PLAN_ONLY adds "only explain/tell/describe/show/give/outline/write/make/draft/prepare … plan" |
| W06 Sorani invents `no_export` from "send … to a cloud model" | Cleanup compared sentence phrases with the earlier local-model sentence; a clause about an online model still added no_export | `requestlimits.js`: a no_export clause that names an ONLINE_MODEL (or a sentence with one that also rules out online models) is skipped; "send nothing to the cloud" still gives both limits |
| W10 `do not execute it or run any commands` loses `no_run` in English | Only the first verb of a negated clause was read | `requestlimits.js`: each verb phrase of a negated clause (split at "or"/"and") is tried for verb+object |
| W17 "Thanks, that fixed the bug." reads recover/mutating | `bug` triggered RECOVER; no acknowledgment rule | `intents.js`: ACK ("thanks/thank you/thx/cheers … fixed/solved/resolved/works/working/helped/done") drops MODIFY/RECOVER/EXECUTE and leaves inspect; "Thanks, that fixed the bug. Please update the docs." is still a change; `sorani.js`: thanks, `چارەسەر کرد` = fixed |
| W19 noun `change` triggers MODIFY; `broke` not RECOVER; "What is the cause?" not a question about a failure | MODIFY matched any `change`; RECOVER had `broken` not `broke`; TELL_ME_WHY lacked the what-is-the-cause form | `intents.js`: MODIFY `change` has a negative lookbehind for determiners (the/last/latest/recent/this/that/any/no/every/each/one/of); RECOVER adds `broke`; TELL_ME_WHY reads `what … (mean|cause|reason)`; `sorani.js`: `گۆڕانکاری کۆتایی` = last change, `هۆکارەکەی چییە` = what is the cause |
| W20 `why … failing` stays recover | TELL_ME_WHY read `fail(?:s|ed)?` | `intents.js`: `fail(?:s|ed|ing)?` |
| W26 `explain the error` reads recover/mutating in English | RECOVER from "error" stayed unless the edit ban named a generic object | `intents.js`: "explain … error/bug/exception/issue/problem/warning/failure" drops RECOVER when no change is asked, and ensures EXPLAIN |

Files: `sorani.js`, `intents.js`, `requestlimits.js`, `goal-contract.js`,
`tests/test-sorani.mjs` (new section 3h, 218 → 256 assertions),
`CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at fe292c8

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files at the focused runs are identical to `fe292c8`; only
`CHANGELOG.md` changed afterwards.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 256 passed, 0 failed | 0 |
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
| `node tests/test-tool-fuzz-contract.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-perform.mjs` | 17 passed, 0 failed | 0 |
| `node tests/test-ask.mjs` | 58 passed, 0 failed | 0 |

The full fast lane was not rerun at `fe292c8`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review8-unseen.json` (W01–W27): **parity 27/27**; 24/27 pairs match the
  fixture's limits and mutating exactly. The 3 others agree in both languages:
  W05 is `wait_approval` in both languages by design (the fixture label lists
  only `no_write`), W13 and W26 carry the `protect:` entry the reviewer counted
  as the correct scoped-protection form. Reviewer follow-up probes:
  `Add a comment 'do not push to GitHub' in notes.md.` and the backtick
  variant → no command ban; `Add a note in deploy.sh.` → none;
  `Do not run \`make deploy\`.` → `cmd:make deploy`;
  `Deploy the app, but do not push to GitHub.` → `push`;
  `Open docs/guide.md and tell me the first heading.` → inspect/false;
  `Do not fix anything.` → no_write; `Keep this offline.` → offline.
- `a05-review7-unseen.json` (V01–V26): parity **26/26** (52/52 rows).
- `a05-review6-unseen.json` (U01–U26): parity 25/26 (U23 primary only; U08,
  U23, U24 withdrawn by the reviewer); 46/52 rows by original labels.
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
- The reviewer's design note (one shared pre-reader and clause splitter across
  `sorani.js`, `requestlimits.js`, `intents.js`, `goal-contract.js`), folder
  protection for a not-yet-existing folder, and K10 in the plan's 30 cases)
  is not addressed here; this pass fixes the findings only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `fe292c8` with a new frozen set.
This file's 27 prompts are now seen; a new set must be written before reading
the changed rules.
