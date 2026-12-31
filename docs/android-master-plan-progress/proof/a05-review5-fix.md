# A05 owner fixes after the fourth independent review

Owner: Freebuff. Reviewed base: `06c22e951c4cb3445b218c26a601435f94bd95f`
(product code `c837495`; rejected in `review5-a05-audit.md`). Fix commit:
`446f15791146f661327eb9b05254a7e28f172769`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review5-a05-audit.md) | Root cause | Fix |
|---|---|---|
| T17: `… بێ ئەوەی هیچ شتێک بگۆڕیت` mutating/recover in Sorani, read-only in English | `بێ ئەوەی` + subjunctive glosses "without change anything"; `READ_ONLY_REQUEST` knew English gerunds only | `intents.js`: READ_ONLY_REQUEST accepts the base form after "without" (`without (implement|change|modify|write|edit|touch)(ing)? (anything\|any X)`), so MODIFY/RECOVER/EXECUTE are dropped and the request reads as inspect in both languages |
| Follow-up: `… بێ ئەوەی هیچ فایلێک بگۆڕیت` loses `no_write` in Sorani | the comma did not start a new clause, so "problem what" sat between "change" and "any file" | `sorani.js`: a comma before `بێ` / `بەبێ` closes the current clause; the gloss is now "explain, problem what without change any file." and `no_write` matches "any file" |
| T20: `Delete old.log…, but do not commit anything.` protects `old.log` in both languages | `prohibitedTargets` fell back to all text before the negation, including the earlier clause | `goal-contract.js`: the fallback is the clause before the negation (after the last but/then/instead/semicolon); a clause separator leaves nothing to protect |
| T06/T07/T16: primary intent differed (inspect vs explain / verify) | `پشتگیری` unglossed; "overview" and "how … work" missing from EXPLAIN; `بنیاتنان` (the build) unglossed | `intents.js`: EXPLAIN adds `overview` and `how … work(s)`; `sorani.js`: NOUNS adds build = بنیاتنان بونیاتنان |

Files: `sorani.js`, `intents.js`, `goal-contract.js`,
`tests/test-sorani.mjs` (new section 3e, 170 → 185 assertions),
`CHANGELOG.md` (one bullet under Unreleased "### Fixed").

## Evidence at 446f157

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` (after section 3e was added) | 185 passed, 0 failed | 0 |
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
| `node tests/test-v1222-evidence-goal.mjs` | 10 passed, 0 failed | 0 |

The product files at the focused run are identical to `446f157`; only the test
file section 3e and `CHANGELOG.md` changed afterwards. The full fast lane was
not rerun at `446f157`; it last ran at `957ba8d` (338/338, see
`a06-partial-node24.md`).

## Frozen unseen set scored again (after the fix)

- `a05-review5-unseen.json` (T01–T26): **26/26 pairs** match the reviewer's
  limits and mutating labels; **parity 26/26** (limits + mutating + primary);
  0 invented limits; 0 false protected targets (T20 fixed in both languages).
- `a05-review4-unseen.json` (R01–R27): parity 27/27; 50/54 language rows match
  the labels, the other 4 are the two label disputes (R14 recover/mutating in
  both; R27 `no_export` where the reviewer wrote the tag `no_send`).
- `a05-review3-unseen.json` (N01–N28): parity 28/28.

Independent probes after the fix:

- `پێم بڵێ چۆن ئەم هەڵەیە چارەسەر بکرێت، بێ ئەوەی هیچ شتێک بگۆڕیت.` /
  "Tell me how to fix this error, without changing anything." → both
  `no_write`, non-mutating, inspect; no intent card requested.
- `ڕوون بکەرەوە کێشەکە چییە، بێ ئەوەی هیچ فایلێک بگۆڕیت.` / "Explain what the
  problem is, without changing any file." → both `no_write`, non-mutating,
  explain; no intent card requested.
- `فایلی old.log بسڕەوە، بەڵام هیچ شتێک کۆمیت مەکە.` / "Delete the old.log
  file, but do not commit anything." → both `no_commit`, no protected targets.
- Guards kept: "Fix app.js without changing README.md." → `README.md` only;
  "config.json must not be modified." → `config.json`; "Do not change a.js,
  but fix b.js." → `a.js`; "Fix app.js and do not commit anything." → no
  protected target.

These sentences are now regressions; they no longer measure unseen quality.

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- The `intentcard` is still requested for some Sorani rows where English
  needs none (one extra model call, add-only). Not changed here.
- Older fixture parity gaps recorded in `a05-buffy-fix.md` are unchanged.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `446f157` with a new frozen set.
This file's 26 prompts are now seen; a new set must be written before reading
the changed rules.
