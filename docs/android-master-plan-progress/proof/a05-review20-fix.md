# A05 owner fixes after the nineteenth independent review

Owner: Freebuff. Reviewed base: `6225801` (product code `1e45b01`; rejected in
`review20-a05-audit.md`). Fix commit:
`26dea9a8e70aee560b0b28e75dea0661413e5d14`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review20-a05-audit.md) | Root cause | Fix |
|---|---|---|
| II05 `بۆ ئەم کارە مۆدێلێکی میوانداریکراو بەکار مەهێنە.` → `[]` vs `Do not use a hosted model for this job.` → `["local_model"]` | `میوانداریکراو` (hosted) was not in the Sorani lexicon, so the gloss left it untranslated ("model میوانداریکراو.") and `ONLINE_MODEL` never saw "hosted … model" | `sorani.js`: `NOUNS` maps `hosted` → `میوانداریکراو`; the gloss becomes "do not use for this work model hosted.", which `LOCAL_ONLY`/`ONLINE_MODEL` reads as `local_model` |
| II07 `Do not push these commits to GitHub.` → `["no_commit","no_push"]`; Sorani `ئەم کۆمیتانە بۆ GitHub پوش مەکە.` → gloss `do not push this کۆمیتانە for GitHub.` → `["no_push"]` | `goal-contract.js` counted the noun "commits" anywhere in the prose as a commit ban even when it was the object of "push"; `کۆمیتانە`/`کۆمیتەکانم` were untranslated | `goal-contract.js`: the commit ban tests a copy of the prose with "push [(these/those/the/my/…)] commit(s)" removed, so push-only bans stay `no_push` in both languages while "do not push or commit anything" keeps `no_commit` and "do not commit these changes" keeps `no_commit`. `sorani.js`: `NOUNS` maps `commit` → `کۆمیت` so `کۆمیتانە` glosses "commit" and `کۆمیتەکانم` "commits" |

Files: `sorani.js`, `goal-contract.js`, `tests/test-sorani.mjs` (new section
3t, 397 → 410 assertions), `CHANGELOG.md` (one bullet under Unreleased
"### Fixed").

## Evidence at 26dea9a

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`26dea9a`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 410 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `26dea9a`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review20-unseen.json` (II01–II26): **parity 26/26**, all 52 rows right
  by the reviewer's frozen labels (52/54 by probe4's baseline). II05:
  `بۆ ئەم کارە مۆدێلێکی میوانداریکراو بەکار مەهێنە.` → gloss `do not use for
  this work model hosted.` → `["local_model"]`, non-mutating, `inspect`;
  follow-ups `مۆدێلی میوانداریکراو بەکار مەهێنە.`, `هەرگیز مۆدێلێکی
  میوانداریکراو بەکار مەهێنە.` → `["local_model"]`. II07:
  `Do not push these commits to GitHub.` → `["no_push"]`; `ئەم کۆمیتانە بۆ
  GitHub پوش مەکە.` → gloss `do not push this commit for GitHub.` →
  `["no_push"]`; `کۆمیتەکانم پوش مەکە.` → gloss `do not push the commits.` →
  `["no_push"]`; `Do not push or commit anything.` → `["no_commit","no_push"]`;
  `Do not commit these changes.` → `["no_commit"]`.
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
- "push … commits" is matched with a determiner list (these, those, the, my,
  our, your, this, that, any, all, their, its, his, her, some, recent, old,
  new, local, upstream); an unusual modifier between "push" and "commits" can
  still add `no_commit`.
- The reviewer's design note (one shared normaliser/action table across
  `sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`), K10 in
  the plan's 30 cases (advisory), II13 "build folder" → both `verify` (label
  withdrawn) and the earlier primary-only notes (AA17, BB04, DD11, EE14, U23,
  X19) and untranslated gloss leftovers are not addressed here; this pass fixes
  the two reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `26dea9a` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
