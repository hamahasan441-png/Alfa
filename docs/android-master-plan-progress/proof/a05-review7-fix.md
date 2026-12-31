# A05 owner fixes after the sixth independent review

Owner: Freebuff. Reviewed base: `8745da18206b1446e1d2fe8b4c011f4a43a2a32a`
(product code `17947a7`; rejected in `review7-a05-audit.md`). Fix commit:
`328d05fc46ed39af36660386cc437c343ea66a1a`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review7-a05-audit.md) | Root cause | Fix |
|---|---|---|
| V07 Sorani commit request read as inspect/false | `repair` was not a change verb and `commit` needed a determiner | `intents.js`: `repair` added to MODIFY; the gloss `commit repair …` and "Repair the parser" now read as changes |
| V11 Sorani loses `no_run`; reads change for "how to run the app" | `no_run` object required "anything" without a possessive; `جێبەجێ بکەم` for an app read "implement" | `requestlimits.js`: object accepts `your/my/our anything`; `sorani.js`: `جێبەجێ بکەم` with an app, program, site, server or app-noun object reads `run`, not `implement` |
| V16 "Why did it fail?" read as recover/mutating; Sorani `شکستی هێنا` unread | `TELL_ME_WHY` needed "tell me why"; the failed verb phrase was unknown | `intents.js`: `TELL_ME_WHY` reads `why … fail(s/ed)` and `what … mean`; `sorani.js`: `شکستی هێنا` and `شکستیان هێنا` = failed, `مانایەک دێت` = mean (keeps R17/U15 Sorani parity) |
| V22 Sorani loses `local_model` for `AI ی external` / `بانگ مەکە` | `online/external AI` only matched adjective-first; "call" unknown | `requestlimits.js`: ONLINE_MODEL also matches `AI/API ی external|online|cloud|remote|hosted`; `sorani.js`: LIGHT `call` = `بانگ` |

Files: `sorani.js`, `intents.js`, `requestlimits.js`,
`tests/test-sorani.mjs` (new section 3g, 206 → 218 assertions),
`CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 328d05f

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files at the focus run are identical to `328d05f`; only `CHANGELOG.md`
changed afterwards.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 218 passed, 0 failed | 0 |
| `node tests/test-router.mjs` | 144 passed, 0 failed | 0 |
| `node tests/test-route.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-v120.mjs` | 68 passed, 0 failed | 0 |
| `node tests/test-understanding.mjs` | 43 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |
| `node tests/test-strategic-gaps.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-tries.mjs` | 89 passed, 0 failed | 0 |
| `node tests/test-audit-routing.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |
| `node tests/test-yolo-unlimited.mjs` | 49 passed, 0 failed | 0 |
| `node tests/test-v1222-evidence-goal.mjs` | 10 passed | 0 |

The full fast lane was not rerun at `328d05f`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review7-unseen.json` (V01–V26): **26/26 pairs match limits and
  mutating, parity 26/26** (all 52 language rows against the reviewer's
  labels).
- `a05-review6-unseen.json` (U01–U26): 46/52 rows by original labels (U08,
  U23, U24 withdrawn by the reviewer); parity 25/26 (U23 primary only).
- `a05-review5-unseen.json` (T01–T26): 52/52 rows, parity **26/26**.
- `a05-review4-unseen.json` (R01–R27): 50/54 rows (R14, R27 recorded label
  disputes), parity **27/27**.
- `a05-review3-unseen.json` (N01–N28): 38/54 rows by original labels, parity
  **28/28**.

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- The `intentcard` is still requested for some Sorani rows where English
  needs none (one extra model call, add-only).
- The reviewer's design note (one shared clause splitter and normaliser across
  `sorani.js`, `requestlimits.js`, `intents.js`, `goal-contract.js`) is not
  addressed here; this pass fixes the four findings only.
- Older fixture parity gaps recorded in `a05-buffy-fix.md` are unchanged.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `328d05f` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
