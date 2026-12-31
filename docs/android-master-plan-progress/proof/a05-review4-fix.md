# A05 owner fixes after the third independent review

Owner: Freebuff. Reviewed base: `957ba8d76eeebd202320609c5db006033260e97b`
(rejected in `review4-a05-audit.md`). Fix commit:
`c837495da378b88779fe892006e20b197dd4db76`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review4-a05-audit.md) | Root cause | Fix |
|---|---|---|
| R08 English plan-only loses `wait_approval`, reads mutating | `plainNegation` rewrote only "only write a/the [short\|detailed] plan"; "the migration plan" and "do not start making changes" missed | `requestlimits.js`: plan rewrite accepts up to three modifier words before "plan" (stops at and/or/to/for/of/with/in/on/then); the make-changes rewrite accepts "do not start/begin making changes" → "do not change anything" |
| R10/R24 Sorani loses `local_model` | `خۆجێیی`, `ئۆفلاینی`, `هەور` were not glossed | `sorani.js`: local = … خۆجێیی خۆجێی; offline = ئۆفلاین ئۆفلاینی; cloud = کلاود هەوری هەور |
| R20 Sorani "thanks, that solved it" reads as change | `چارەسەر` (LIGHT "fix") glossed "fix" as a bare noun; `نەمەوێت` ("I do not want") unknown, so "change" stood unnegated | `sorani.js`: چارەسەر is a NOUNS entry ("solution") read before the LIGHT fallback; نەمەوێت/نەمەوێ = "do not want" and moves to the clause lead |
| R17 English "The test run failed… What does that mean?" is recover/mutating | only "tell/show me why" counted as a request for the reason | `intents.js`: `what does/do that/this/it mean` joins TELL_ME_WHY (drops RECOVER when no MODIFY survives) |
| R12 Sorani rename protects the files being renamed | `بگۆڕە بۆ` glossed "change … for …" (the destination opened a new clause); "change" plus a negation is a prohibited-target sentence | `sorani.js`: `change`/`rename` + following `بۆ` renders `<verb> X to Y` (rename); "rename" is not in prohibitedTargets' change verbs, so nothing is protected |
| R15 both languages miss `no_write` for "Do not change the files." | ANY accepted "anything / any X / the files or …" only | `requestlimits.js`: ANY adds plural "files" with an optional the/these/those/all/my/our/your |
| R07/R11/R26 primary only: explanation / which files / understand | English EXPLAIN lacked "explanation"; DISCOVER had "which file" only; تێبگەم unknown | `intents.js`: `explanation` in EXPLAIN, `which files?` in DISCOVER; `sorani.js`: تێبگەم/تێبگە/تێبگەیت/تێبگەن = understand |
| R08 Sorani lost the `no_write` half of "do not start making changes" | `دەست بە گۆڕانکاری مەکە` glossed "do not modify دەست to" (idiom words stayed in the object) | `sorani.js`: the دەست بە idiom is dropped when the clause already reads "modify", so it becomes "do not modify anything" |

Files: `sorani.js`, `requestlimits.js`, `intents.js`, `tests/test-sorani.mjs`
(new section 3d, 153 → 170 assertions), `CHANGELOG.md` (one bullet under
Unreleased "### Fixed").

## Evidence at c837495

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 170 passed, 0 failed | 0 |
| `node tests/test-router.mjs` | 144 passed, 0 failed | 0 |
| `node tests/test-route.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-v120.mjs` | 68 passed, 0 failed | 0 |
| `node tests/test-understanding.mjs` | 43 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |
| `node tests/test-strategic-gaps.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-tries.mjs` | 89 passed, 0 failed | 0 |
| `node tests/test-audit-routing.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |

The full fast lane was not rerun at `c837495`; it ran at the previous code
revision `957ba8d` (all 338 suites passed, recorded in
`a06-partial-node24.md`). The suites most likely to change are the ten above.

## Frozen unseen set scored again (after the fix)

Same `a05-review4-unseen.json`, labels unchanged.

- Fully right by the reviewer's labels: **25/27 pairs** (50/54 language rows).
  The two remaining are label disputes where both languages agree:
  R14 `بنیاتنانەکە شکاوە.` / "The build is broken." is recover + mutating
  (existing RECOVER semantics); R27 `… مەینێرە و بار مەکە` / "…do not send or
  upload it anywhere." sets `no_export` in both, where the reviewer wrote the
  tag `no_send` (not a limit id in this code).
- Parity (limits, mutating, primary intent equal between the twins):
  **27/27** (was 18/27). Invented limits: 0. False protected targets: 0
  (was 2, Sorani only).
- R17's primary is `verify` in both languages with mutating false (the
  reviewer's class "read" allows verify/explain/inspect).

These sentences are now regressions; they no longer measure unseen quality.

## Remaining limits and next step

- No live model was judged; host-only checks. A Sorani speaker's new prompts
  and real-model runs remain the honest unseen measure.
- R24's second sentence `هەرگیز API ی ئۆنلاین بانگ مەکە` is still only partly
  glossed ("do not do هەرگیز API ی online بانگ"); the first sentence carries
  `local_model` in both languages, so parity holds. The same for R10's first
  sentence.
- The intent card is still requested for some Sorani rows where English
  needs none (one extra model call, add-only). Not changed here.
- Older fixture parity gaps recorded in `a05-buffy-fix.md` are unchanged.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `c837495` with a new frozen set.
This file's 27 prompts are now seen; a new set must be written before reading
the changed rules.
