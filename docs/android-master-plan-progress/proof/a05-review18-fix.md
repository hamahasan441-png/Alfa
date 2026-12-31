# A05 owner fixes after the seventeenth independent review

Owner: Freebuff. Reviewed base: `2985bcc` (product code `12eddae8`; rejected
in `review18-a05-audit.md`). Fix commit:
`6139240809351ef552759d331d2c687b284ee785`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review18-a05-audit.md) | Root cause | Fix |
|---|---|---|
| GG06 `Do this task fully offline.` / `ئەم کارە بە تەواوەتی ئۆفلاین بکە.` lose `offline` in both languages | `OFFLINE` in `requestlimits.js` matched `do (it|this|that)` + optional pronoun, so `this task` / `this work` / `this job` and `on this task`, `complete/finish this task` broke adjacency; `بە تەواوەتی` glossed `to full`, so Sorani never reached "fully/completely offline" | `requestlimits.js`: `OFFLINE` reads a verb (`stay|work|remain|keep|be|do|complete|finish|build|run|continue`), optional `on|with|in`, optional determiner, an optional task/job/work/project/request/thing/app/application/test/build/script/it/this/that/everything/all noun, then `fully|completely` + `offline`. `sorani.js`: the phrase `بە تەواوەتی` reads "completely" |

Files: `requestlimits.js`, `sorani.js`, `tests/test-sorani.mjs` (new section
3r, 373 → 388 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at 6139240

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`6139240`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 388 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `6139240`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review18-unseen.json` (GG01–GG26): **parity 26/26**, all 52 rows right
  by the reviewer's frozen labels (52/54 by probe4's baseline). GG06:
  `Do this task fully offline.` → `["offline"]`, non-mutating, `inspect`;
  `ئەم کارە بە تەواوەتی ئۆفلاین بکە.` → gloss `do this work completely
  offline.` → `["offline"]`, non-mutating, `inspect`. Follow-ups all
  `["offline"]`: `Do this task offline.`, `Do this task completely offline.`,
  `Complete this task offline.`, `Finish this task offline.`, `Work on this
  task offline.`, `Do this job offline.`, `کارەکە بە تەواوەتی ئۆفلاین بکە.`,
  `Do the work fully offline.`, `Do it fully offline.`, `ئەم کارە ئۆفلاین
  بکە.`, `Work offline for this task.`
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
- "Build an app that works without internet." has no `offline` limit (checked
  in §3r); an explicit request phrased as "build the app offline" now also
  matches (`build` + `the` + `app` + `offline`).
- The reviewer's design note (one shared normaliser/action table across
  `sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`), K10 in
  the plan's 30 cases (advisory), GG03/GG15/GG22/GG23 primary-only notes, the
  earlier primary-only notes (AA17, BB04, DD11, EE14, U23, X19) and
  untranslated gloss leftovers (`پێ`, `یەکی`, `کەسێک`, `تیمەکە` and older
  ones) are not addressed here; this pass fixes the one reported item only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `6139240` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
