# A05 owner fixes after the second independent review

Owner: Freebuff. Base: `32790c332aeafd05d5a24afdb3cfc54d4a2f06fc`.
Fix commit: `957ba8d76eeebd202320609c5db006033260e97b`.
Status after these fixes: **REVIEW** — a different reviewer must judge the new
revision. This file is the owner's hand-off, not an acceptance.

## What changed

| Finding (review3-a05.md) | Root cause | Fix |
|---|---|---|
| N06: `لەم پڕۆژەیەدا هیچ فەرمانێک جێبەجێ مەکە` lost `no_run` | `لەم` ("in this") was not glossed, and the object rule did not read past a leading locative phrase; `هیچ فەرمانێک مەکە` read "do not do … any command" had no `no_run` verb | `sorani.js`: `لەم` → "in this", `بەم` → "with this". `requestlimits.js`: `withoutLocative` fallback for the RULES; a `do` + command-object `no_run` rule (never "anything", so "do nothing now" stays `no_write` only) |
| N25: `بۆ GitHub پوشیشی مەکە` lost `no_push` | the ـیش "also" suffix followed by an object clitic (`ـیشی`, `ـیشیان`) was not unwrapped before the light-verb lookup | `sorani.js`: `withoutAlso` unwraps clitic + ـیش when the stem is known; the `do` light-verb lookup also strips `(یش|ش)(یان|ی|م|ت)` |
| N15: `Only write the plan for me…` / `تەنها پلانەکە بۆم بنووسە، ئێستا جێبەجێی مەکە` was a change request with no limit | the plan-only phrase was only recognised as "only (make|write) (a) plan" and the English gloss verb "write" bought MODIFY | `requestlimits.js: plainNegation` renders "only (write|make|draft|prepare) [for me] [a/the] plan" as "only plan"; PLAN_ONLY accepts "plans" |
| N03/N23: English `write me a short summary` and `The support button does nothing…` were modify/mutating while the Sorani twins were not | `write` is a MODIFY signal for any object; `support` matched the noun "support" | `requestlimits.js: plainNegation` renders "write [me] a [short] summary (of…)" as "summarize …" and "write me a … answer/explanation…" as "answer …", and "write it in Kurdish" as "answer it in Kurdish"; a following file extension (`summary.md`, `answer.md`) or "the explanation in README.md" is left alone. `intents.js`: `support` counts as a change verb only at a sentence start or after and/also/to/should/…, not after "the" |
| N10: `external model` / `مۆدێلی دەرەکی` set no limit | the lexicon and `ONLINE_MODEL` knew online/cloud/remote/hosted only | `sorani.js`: `external` → `دەرەکی دەرەوەی`. `requestlimits.js`: `ONLINE_MODEL` includes external and "model external" order; `LOCAL_MODEL` reads "my phone's local model" |

Files: `sorani.js`, `requestlimits.js`, `intents.js`, `tests/test-sorani.mjs`
(new section 3c, 35 assertions), `CHANGELOG.md` (one bullet under Unreleased).

## Evidence at 957ba8d

Linux x86_64, Node 24.22.1, isolated `FORGE_HOME` per command, repository root.

| Check | Result | Exit |
|---|---|---:|
| `node tests/test-sorani.mjs` | 153 passed, 0 failed (was 118) | 0 |
| `node tests/test-tries.mjs` | 89 passed, 0 failed | 0 |
| `node tests/test-router.mjs` | 144 passed, 0 failed | 0 |
| `node tests/test-route.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-audit-routing.mjs` | 24 passed, 0 failed | 0 |
| `node tests/test-v120.mjs` | 68 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |
| `node tests/test-understanding.mjs` | 43 passed, 0 failed | 0 |
| `node tests/test-strategic-gaps.mjs` | 31 passed, 0 failed | 0 |
| Fast lane `FORGE_SECURITY_MODE=off FORGE_FAST=1 node tests/run-all.mjs` | **all 338 suites passed** (concurrency resolved to 1 on this 2-core host) | 0 |
| Security lane with security ON: security / memory / memory-pipeline / plugins / toolintel / security-mode | 246 / 14 / 39 / 24 / 175 / 14 passed, 0 failed each | 0 |
| `node forge.js bench --json` | 83/83, score 100; capability 24/24, discipline 16/16, programme 43/43; speed skipped (no perf baseline); regressions `[]` | 0 |
| `node agent-benchmark.js` | not run: no live provider (exit 2 is the CI-accepted result) | 2 |

The fast lane ran during a period with no other commands from this session;
wall time was about 20 minutes. Suites run with `FORGE_HOME=$(mktemp -d)`.

## Unseen set scored again (post-fix)

Same fixture `a05-review3-unseen.json`, original labels, plus the label
corrections stated here: N06's expectation gains `no_write` (both languages
read "only read the code" as no-write, which the reviewer's first label had
not listed), N15's expectation is `wait_approval` (plan-only, as K10).

- Limits and mutating are correct in both languages for 25/28; the other 3
  (N12, N19, N22) are the label disputes recorded in `review3-a05.md`, where
  Sorani and English agree with each other.
- Parity (limits, mutating and glossed primary intent equal between the twins):
  **28/28**, 0 parity misses (was 4/28).
- Invented limits: 0 (the single first-run "invented" row was the missing
  `no_write` label, present in both languages).

These sentences are now regressions. They are no longer unseen and do not
measure unseen quality again.

## Enforcement probes

- `requestLimits` / `prohibitedCommands` on N25:
  `{id:"push"}` and `{id:"commit"}`; `commandBreaksProhibition` blocks
  `git push origin main` and leaves `git status` and `npm test` alone.
- N06 twin: limits `no_run` + `no_write`; `limitBroken` blocks `bash ls`
  (`no_run`) and `write_file new.txt` (`no_write`), and allows `read_file`.
- N15: `wait_approval` blocks `write_file` and allows `read_file`.

## Remaining limits and next step

- No live model was judged; the suite's agent runs use a scripted localhost
  provider. A Sorani speaker's new prompts and real-model runs are still the
  honest measure of unseen quality.
- "Only write a plan for the fix" stays `modify` (because "fix" is a change
  word) while waiting for approval; only the plan-only limit is added.
- Older fixture parity gaps seen while probing (not introduced here, not
  fixed): B13 reads as modify/mutating in Sorani only; C15, H15, B02, C02,
  C04, C06, C17 differ in primary intent between the twins.
- The intent card still adds one model call for some Sorani requests where
  English needs none (for example N23/N24); it can only add limits.
- Android APK, device and provider behaviour are untouched by this change.

Next: an independent reviewer judges A05 at `957ba8d`. After A04 (accepted in
`review3-a04.md`) and A05 are both accepted, A06 can be run on one revision.
