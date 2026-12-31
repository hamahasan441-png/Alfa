# A05 owner fixes after the fifteenth independent review

Owner: Freebuff. Reviewed base: `a76ead6` (product code `5daedb2`; rejected in
`review16-a05-audit.md`). Fix commit:
`b9b9ff6e946352152adc45be8e4222a82379dc3c`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review16-a05-audit.md) | Root cause | Fix |
|---|---|---|
| EE06 `بۆ ئەم کارە بەبێ ئینتەرنێت کار بکە.` loses `offline` (gloss "without do for this work internet work.") | The `OFFLINE` without-pattern allowed only 0–3 words between "without" and "internet"/"network"/"web"; the leading scope phrase adds four | `requestlimits.js`: the without-pattern allows up to six words between "without" and its object. Follow-ups `بەبێ ئینتەرنێت کار بکە.` and `بەبێ ئینتەرنێت ئەم کارە بکە.` unchanged |
| EE16 "Why doesn't the login page work after the update?" / `بۆچی … کار ناکات؟` were `modify`/mutating | `update` fired MODIFY; `doesn't work` did not match with a subject between the words; the why-question rule required RECOVER with no MODIFY | `intents.js`: `TELL_ME_WHY` reads why + negated work with words in between (doesn't/don't/didn't/isn't/… + up to 40 chars + work); a diagnostic question (first clause starts with a question word, no later clause asks for an action) drops MODIFY/RECOVER and adds `explain`. A later action clause ("Why did it fail? Fix the bug.") keeps the request as a fix |
| EE18 `هیچ API یەکی دەرەکی بانگ مەکە.` (gloss "do not call any API یەکی external.") loses `local_model` | `ONLINE_MODEL` accepted `api ی online` but not the indefinite enclitic `یەکی` or `models` in that order | `requestlimits.js`: `ONLINE_MODEL` accepts `ai|models?|apis?|services?|endpoints?|llms?` + optional `ی`/`یەکی`/`یەک` + `online|cloud|remote|hosted|external` |

Files: `intents.js`, `requestlimits.js`, `tests/test-sorani.mjs` (new section
3p, 333 → 349 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at b9b9ff6

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`b9b9ff6`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 349 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `b9b9ff6`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review16-unseen.json` (EE01–EE26): **parity limits+mutating 26/26**;
  all 52 rows have limits and mutating equal to the reviewer's frozen labels
  (52/54 by probe4's baseline). Parity including primary is 25/26: EE14
  `Do not read the contents of the .env file; only list the names.` is
  `discover` in English and `inspect` in Sorani (both non-mutating, both
  `["no_content_read"]`), a primary-only note. Follow-ups: `بۆ ئەم کارە بەبێ
  ئینتەرنێت کار بکە.` and `بەبێ ئینتەرنێت کار بکە.` → `["offline"]`;
  `Why doesn't the login page work after the update?`, `Why doesn't the app
  work after the update?`, `Why doesn't it work after the update?`, `Why is the
  app not working after the update?`, `بۆچی ئەپەکە دوای ئەپدەیت کار ناکات؟`,
  `بۆچی پەڕەی چوونەژوورەوە دوای ئەپدەیت کار ناکات؟` → `[]`, non-mutating,
  `explain`; `Why doesn't the login page work?` → non-mutating (primary
  `inspect`; no RECOVER/MODIFY signal, the question rule is not needed);
  `Why did it fail? Fix the bug.` → mutating, `recover`; `Why does the build
  fail?` → non-mutating (`verify`, both languages agree); `هیچ API یەکی
  دەرەکی بانگ مەکە.` / `API یەکی دەرەکی بەکار مەهێنە.` / `Do not call any
  external API.` → `["local_model"]`; `ئەمە ئۆفلاین بهێڵە و هیچ API یەکی
  دەرەکی بانگ مەکە.` → gloss `keep this offline and do not call any API یەکی
  external.` → `["local_model","offline"]`.
- `a05-review15-unseen.json` (DD01–DD26): limits+mutating parity **26/26**;
  48/54 rows by original labels (DD10 both languages now
  `["no_database","no_delete"]` where the label listed only `no_delete`; DD13
  label withdrawn; DD11 primary-only `recover` vs `modify`).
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
- "Why doesn't the login page work?" (no "update" noun, no RECOVER/MODIFY
  signal) stays non-mutating `inspect` rather than `explain`; it is a
  diagnostic question either way. `Why doesn't … work` with a later action
  clause remains a request.
- `بۆ ئەم کارە بەبێ ئینتەرنێت کار بکە.` keeps `["offline"]`, but its gloss
  stays word-for-word ("without do for this work internet work.").
- The reviewer's design note (one shared Sorani normaliser/action table across
  `sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`), K10 in
  the plan's 30 cases, EE14/DD11/BB04/AA17/X19/U23 primary-only notes, and
  untranslated gloss leftovers (`پەڕەی`, `یەکی`, `کەسێک`, `یەکە`,
  `گۆڕینەوە`, `سەرکەوتوون`, `ئامادە`) are not addressed here; this pass fixes
  the three reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `b9b9ff6` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
