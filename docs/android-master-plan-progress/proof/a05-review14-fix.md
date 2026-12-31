# A05 owner fixes after the thirteenth independent review

Owner: Freebuff. Reviewed base: `efe8d2c` (product code `6c4c982`; rejected in
`review14-a05-audit.md`). Fix commit:
`ada5df9781816b306349e9258d708338d9b960de`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review14-a05-audit.md) | Root cause | Fix |
|---|---|---|
| CC26 `سکریپتی بڵاوکردنەوە جێبەجێ مەکە.` loses `no_deploy` (gloss "script publication") | The noun `بڵاوکردنەوە` glossed as "publication", which matches neither the publish nor the deploy rule in `goal-contract.js` | `sorani.js`: `بڵاوکردنەوە` reads "deploy" (the word the existing V16 twin "The deploy script exited with code 1" already uses for it; `دیپلۆی` also reads "deploy"). English "publishing script" already gives `no_publish`+`no_run` |
| CC16 "Why did the server crash at startup?" / `بۆچی سێرڤەرەکە لە دەستپێکردن تێکچوو؟` were `recover`/mutating | `TELL_ME_WHY` in `intents.js` only recognised why + `fail`; `دەستپێکردن` was untranslated | `intents.js`: a why-question before `crash(es|ed|ing)`, `broken`, `broke`, `stop(ped) working`, `not working`, `doesn't work` (within 40 chars) moves `recover` to `explain` when there is no `MODIFY`; `sorani.js`: `دەستپێکردن` reads "startup". A plain statement "The server crashed at startup." stays `inspect`/non-mutating |

Files: `sorani.js`, `intents.js`, `tests/test-sorani.mjs` (new section 3n,
300 → 315 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at ada5df9

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`ada5df9`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 315 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `ada5df9`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review14-unseen.json` (CC01–CC26): **parity 26/26**, all 52 language
  rows right by the reviewer's frozen labels (52/54 by probe4's baseline).
  CC26: `سکریپتی بڵاوکردنەوە جێبەجێ مەکە.` → gloss `do not run script
  deploy.` → `["no_deploy","no_run"]`, same as English; `Do not execute the
  publishing script.` → `["no_publish","no_run"]`. CC16 and follow-ups:
  `Why did the server crash at startup?`, `Why did the app crash?`, `Why did
  it crash?`, `بۆچی سێرڤەرەکە لە دەستپێکردن تێکچوو؟`, `بۆچی ئەپەکە تێکچوو؟`,
  `بۆچی تێکچوو؟` → `[]`, non-mutating, `explain`; `The server crashed at
  startup.` → `[]`, non-mutating, `inspect`; `Why does the build fail?` →
  non-mutating (primary `verify`, both languages agree).
- `a05-review13-unseen.json` (BB01–BB26): parity 25/26; 52/54 rows (BB04
  primary-only `execute` vs `inspect`, both non-mutating, `["wait_approval"]`;
  BB05 withdrawn).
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
- `بڵاوکردنەوە` now glosses "deploy" (documented; the existing V16 twin calls
  the same script "the deploy script"). A Sorani sentence using the noun for
  package publication would now get the deploy rule, not the publish rule;
  the gerund form `بەبێ بڵاوکردنەوە` ("without publishing") still reads
  "publishing" and keeps `no_publish` in English.
- English "Do not execute the release script." gives only `["no_run"]` (the
  deploy rule needs `release to prod/production`); no Sorani twin of it was in
  the frozen set.
- The reviewer's design note (one shared pre-reader, object/verb/action table
  and clause normaliser across `sorani.js`, `requestlimits.js`, `intents.js`,
  `goal-contract.js`), the BB04/AA17/X19/Y17/Z09 primary-only notes, K10 in
  the plan's 30 cases, and `Why does the build fail?` having primary `verify`
  (both languages, non-mutating, `explain` also present) are not addressed
  here; this pass fixes the two reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `ada5df9` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
