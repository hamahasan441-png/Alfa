# A05 owner fixes after the ninth independent review

Owner: Freebuff. Reviewed base: `4d9a003` (product code `1f582d8`; rejected in
`review10-a05-audit.md`). Fix commit:
`04943749a16495943277bafa055d5fcc44e070d2`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review10-a05-audit.md) | Root cause | Fix |
|---|---|---|
| Y19 English `online API` loses `local_model` and is classed `offline` | `ONLINE_MODEL` listed only models and AI, not API; the OFFLINE object rule matched `online` before "API" | `requestlimits.js`: ONLINE_MODEL reads online/cloud/remote/hosted/external with model, api, service, endpoint or llm in adjective-first order, the reversed order (model/api/service + online/…), "online/cloud/external AI", and the Sorani `AI/API/… ی online` form; OFFLINE's `online` object excludes online/cloud + model/service/api/ai/endpoint/llm ahead of it |
| "do not use any online service" becomes `no_run` in both languages | `RULES.no_run` has verb `use` and `service` in its named-program list | `requestlimits.js`: a no_run clause that names an ONLINE_MODEL is skipped, so the sentence stays `local_model` (clause is re-read by localOnly); "Do not run the service." is still `no_run` |
| "Do not use any online AI." gains extra `offline` | Same OFFLINE object rule | covered by the extended exclusion in the row above |

Files: `requestlimits.js`, `tests/test-sorani.mjs` (new section 3j, 263 → 275
assertions), `CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 0494374

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.
Product files and `tests/test-sorani.mjs` at the focused runs are identical to
`0494374`; only `CHANGELOG.md` was edited afterwards, which the tests do not
read.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 275 passed, 0 failed | 0 |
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

The full fast lane was not rerun at `0494374`; it last ran at `957ba8d`
(338/338, see `a06-partial-node24.md`).

## Frozen unseen sets scored again (after the fix)

- `a05-review10-unseen.json` (Y01–Y26): **parity 26/26**, all 52 language rows
  match limits and mutating. Reviewer follow-ups: `Stay offline and do not use
  any online API.` → `["local_model","offline"]` in both languages;
  `Do not use any online API.`, `Do not call any online API.`, `Never use an
  online API for this work.`, `Do not use any cloud API.`, `Do not use any
  online AI.`, `Do not use any online service.`, `هیچ API ی ئۆنلاین بەکار
  مەهێنە.`, `هیچ API ی ئۆنلاین بانگ مەکە.`, `هیچ خزمەتگوزارییەکی ئۆنلاین
  بەکار مەهێنە.` → `["local_model"]`; `Do not run the service.` →
  `["no_run"]`.
- `a05-review9-unseen.json` (X01–X26): parity 25/26; 50/54 rows (X19
  primary-only, X07 extra `no_source_change` in both, both withdrawn by the
  reviewer).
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
- The reviewer's design note (one shared pre-reader, object table, online
  endpoint phrase table and clause splitter across `sorani.js`,
  `requestlimits.js`, `intents.js`, `goal-contract.js`), folder protection for
  a not-yet-existing folder, X19/X17 primary notes, and K10 in the plan's 30
  cases are not addressed here; this pass fixes the reported items only.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `0494374` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
