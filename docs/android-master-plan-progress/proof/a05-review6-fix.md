# A05 owner fixes after the fifth independent review

Owner: Freebuff. Reviewed base: `2bde4752f480ec199e4fe46223f32ba2c99a3ef4`
(product code `446f157`; rejected in `review6-a05-audit.md`). Fix commit:
`17947a7d7bbc8880ad356a305e6cd184aa5edd10`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review6-a05-audit.md) | Root cause | Fix |
|---|---|---|
| U05 English loses `local_model` when the ban ends "for this work" | `localOnly` rejected any ban followed by "in/for/inside the/this …" | `requestlimits.js`: only a product noun after that phrase (app, site, page, program, project, game, feature, button, function, service, form, tool, product, plugin, extension, bot) turns it into a requirement on an app; "for this work" keeps the ban |
| U06 Sorani loses `wait_approval` | `چاوەڕێی` and `پەسەندکردنم` were unknown | `sorani.js`: wait for = چاوەڕێی چاوەڕوانی چاوەڕێ; my approval = پەسەندکردنم پەسەندکردنی |
| U07 Sorani gets false `no_commit` from "do not push …, only commit locally" | `prohibitedCommands` read "commit" after the comma; "commit locally" was not a change request | `goal-contract.js`: the negated clause ends at `, only/just/instead` (and the words only/just/instead); `sorani.js`: لە ناوخۆدا = locally; `intents.js`: `commit locally` counts as MODIFY |
| U12 Sorani loses `no_export` | `هەناردەی` (construct form) was not in LIGHT, and the light noun was not the last word before the verb | `sorani.js`: LIGHT export adds هەناردەی; in a "do" clause a light noun that opens the object becomes the verb ("do not export ZIP …") |
| U13 Sorani loses `no_write`; both read recover/mutating | "only read" was recognised only at the start of a sentence; the read-only rule knew English gerunds only | `requestlimits.js`: ", only read X and <action>" (explain, tell, check, report, show, answer, describe, summarise, inspect, verify, list, find, search) is read-only — "only read my own files" still limits the files only; `intents.js`: READ_ONLY_REQUEST adds `only read` when no change verb follows in that sentence |
| U04 Sorani `no_write` vs English `no_source_change` for "please don't touch it" | bare `دەستکاری مەکە` glosses "do not modify anything" and the "it" rule never saw an object | `requestlimits.js`: a bare "do not modify/change/edit/touch/alter anything" whose source has no word for "anything" (no هیچ/شتێک/anything), in a request that names a file and asks for no change, becomes `no_source_change` — like "Please do not edit it." |
| U02/U17/U20 primary only | `شکست دەهێنێت` unknown; "why … fail" and trailing "what?" not in EXPLAIN; `پشکنین بکە` not read as check | `sorani.js`: phrases شکست دەهێنێت = fails, شکست دەهێنن = fail; LIGHT check = پشکنین; `intents.js`: EXPLAIN adds `why … fails?` and `what ?` |

Files: `sorani.js`, `requestlimits.js`, `intents.js`, `goal-contract.js`,
`tests/test-sorani.mjs` (new section 3f, 185 → 206 assertions),
`CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 17947a7

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` (after section 3f was added) | 206 passed, 0 failed | 0 |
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

The product files at the focused run are identical to `17947a7`; only the test
file section 3f and `CHANGELOG.md` changed afterwards. The full fast lane was
not rerun at `17947a7`; it last ran at `957ba8d` (338/338, see
`a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review6-unseen.json` (U01–U26): every pair matches the reviewer's limits
  and mutating labels, except the three labels the reviewer itself withdrew
  (U08, U23, U24 — both languages agree non-mutating). Parity 25/26; the one
  difference is U23 primary (English `verify` from "build", Sorani `inspect`,
  both non-mutating, limits equal).
- `a05-review5-unseen.json` (T01–T26): parity 26/26, limits and mutating 26/26.
- `a05-review4-unseen.json` (R01–R27): parity 27/27 (50/54 rows against labels;
  R14 and R27 are the recorded label disputes with parity).
- `a05-review3-unseen.json` (N01–N28): parity 28/28.

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- The `intentcard` is still requested for some Sorani rows where English
  needs none (one extra model call, add-only).
- Older fixture parity gaps recorded in `a05-buffy-fix.md` are unchanged;
  sorani-blind2 stays at its floor 15/18 (C05, C08, C16 were already
  non-mutating before this pass; the fixture labels them mutating).
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `17947a7` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
