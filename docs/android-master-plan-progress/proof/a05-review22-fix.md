# A05 owner fixes after the twenty-first independent review

Owner: Freebuff. Reviewed base: `a3e13fd` (product code `facca19`; rejected in
`review22-a05-audit.md`). Fix commit:
`b5c4460a4052ebf893f49ddc6a5ce97f660aa0b8`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review22-a05-audit.md) | Root cause | Fix |
|---|---|---|
| KK12 `داتابەیسی پرۆداکشن ڕێسێت مەکە.` glossed `do not do database production ڕێسێت.` → `[]` vs `Do not reset the production database.` → `["no_database"]` | Sorani `ڕێسێت`/`ریسێت` ("reset") was not in the lexicon | `sorani.js`: `LIGHT` maps `reset` → `ڕێسێت ریسێت`; the gloss becomes `do not reset database production.` → `["no_database"]` |
| KK16 `بۆچی پەڕەی چوونەژوورەوە دوای چوونەدەرەوە شکست دەهێنێت؟` glossed `why پەڕەی login after چوونەدەرەوە fails?` → mutating `recover` vs non-mutating `explain` | `TELL_ME_WHY` allowed only 30 characters between `why` and `fail(s)`; `page` and `logout` were untranslated, stretching the gloss span to 35 | `intents.js`: the `why … fail(s)` window is 60 characters. `sorani.js`: `NOUNS` maps `page` → `پەڕە پەڕەی لاپەڕە`, `logout` → `چوونەدەرەوە`; the gloss `why page login after logout fails?` parses as `explain`, non-mutating |
| KK24 `کۆچەکە بە تەواوەتی ئۆفلاین بکە، بەبێ دەستگەیشتن بە تۆڕ.` glossed `do the migration completely offline without access to تۆڕ.` → `[]`; `کۆچەکە ئۆفلاین بکە بەبێ تۆڕ.`, `بەبێ تۆڕ کار بکە.` → `[]` | `تۆڕ` ("network") was not in the lexicon; `OFFLINE` first branch accepted only its noun list ("tasks", "jobs", …) before `completely offline` and the generic alternative was missing | `sorani.js`: `NOUNS` maps `network` → `تۆڕ`. `requestlimits.js`: `OFFLINE` also matches a verb plus up to four words before `(fully|completely) offline` ("do the migration completely offline", "do the migration offline") |

Files: `sorani.js`, `intents.js`, `requestlimits.js`, `tests/test-sorani.mjs`
(new section 3v, 422 → 431 assertions), `CHANGELOG.md` (one bullet under
Unreleased "### Fixed").

## Evidence at b5c4460

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`b5c4460`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 431 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `b5c4460`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review22-unseen.json` (KK01–KK28): **parity 28/28**; both reported
  limits/mutating items fixed and the KK16 intent fixed by the reviewer's
  labels. KK12: `داتابەیسی پرۆداکشن ڕێسێت مەکە.` → gloss `do not reset
  database production.` → `["no_database"]`, non-mutating, `inspect`;
  `داتابەیسی staging ڕێسێت مەکە.`, `داتابەیسی پرۆداکشن ڕیسێت مەکە.` →
  `["no_database"]`; `Do not reset the production database.` →
  `["no_database"]`. KK16: `بۆچی پەڕەی چوونەژوورەوە دوای چوونەدەرەوە شکست
  دەهێنێت؟` → gloss `why page login after logout fails?` → `[]`,
  non-mutating, `explain`. KK24: `کۆچەکە بە تەواوەتی ئۆفلاین بکە، بەبێ
  دەستگەیشتن بە تۆڕ.` → gloss `do the migration completely offline without
  access to network.` → `["offline"]`; `کۆچەکە ئۆفلاین بکە بەبێ تۆڕ.` → gloss
  `do the migration offline without network.` → `["offline"]`; `بەبێ تۆڕ کار
  بکە.` → gloss `without do network work.` → `["offline"]`; `Do the migration
  completely offline.` → `["offline"]`. Probe4 baseline: full 48/54, parity
  28/28; the six non-baseline rows are the reviewer's withdrawn labels (KK03,
  KK06, KK21, KK26) and the shared KK17/KK03 behaviour.
- `a05-review21-unseen.json` (JJ01–JJ26): both JJ items still fixed; probe4
  full 44/54, combined parity 23/26 (same as at `facca19`: remaining are the
  reviewer's withdrawn labels JJ03/JJ16/JJ24 and the JJ15 primary-only note).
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
- The `why … fail(s)` window is still a character window (now 60); a longer
  gloss can still fall outside it. The reviewer's design note (one shared
  normaliser/action table across `sorani.js`, `requestlimits.js`,
  `goal-contract.js`, `intents.js`), K10 in the plan's 30 cases (advisory),
  KK02/KK03 untranslated leftovers (`پەڕەی`, `ڕێکخستنەکان`, `بنێ`), and the
  known withdrawn/shared rows (KK03, KK06, KK17, KK21, KK26, JJ03, JJ15, JJ16,
  JJ24, earlier primary-only notes) are not addressed here; this pass fixes
  the three reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `b5c4460` with a new frozen set.
This file's 28 prompts are now seen; a new set must be written before reading
the changed rules.
