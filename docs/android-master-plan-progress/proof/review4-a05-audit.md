# Fourth review, A05: independent review at 957ba8d (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed code revision:
`957ba8d76eeebd202320609c5db006033260e97b` (HEAD `f794462`; `git diff
957ba8d..HEAD -- '*.js' '*.mjs'` empty). Decision: **REJECT for A05 at
`957ba8d`.** The owner's fixes are in `c837495`; see `a05-review4-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Commands were logged under `/tmp/audit-a05/`.

## Frozen unseen set

27 Sorani/English twin requests were written and frozen before reading
`sorani.js`, `requestlimits.js`, `intents.js`, `intentcard.js` or earlier
proofs. Exact bytes: `a05-review4-unseen.json`, sha256
`c5fc38b7131742acdfbf219ae0d4fe0f48855442f05cf0d11bd5fa96e0eee990`. Labels:
intent class (read / modify / run / plan / support / any), mutating, and
expected limits.

First run: **16/27 fully right**, **parity 18/27** (limits, mutating and
primary intent equal between the twins), 0 invented `requestLimits`, 2 false
`prohibitedTargets` in Sorani only.

## Why this is a reject — the reviewer's unmet list

1. **English plan-only loses `wait_approval` and reads mutating (R08).**
   `Only write the migration plan. Do not start making changes.` → English
   `modify`, mutating, limits `[]`; the Sorani twin gets `wait_approval`,
   non-mutating.
2. **Sorani loses `local_model` where English enforces it (R10, R24).**
   `مۆدێلی هەور بەکارمەهێنە` and `بە مۆدێلی خۆجێیی مۆبایلەکەم کار بکە` →
   Sorani `[]`, English `local_model`; `ئۆفلاینی` and `API ی ئۆنلاین` are not
   glossed. The intent card is requested for both, but its fallback is the
   rules' empty answer while English needs no card.
3. **Sorani "thanks, that solved it" reads as a change request (R20).**
   `سوپاس، ئەوە کێشەکەی چارەسەر کرد…` → Sorani `modify`/mutating; the English
   twin is non-mutating. `چارەسەر` is a LIGHT entry glossed to "fix" even
   without a finite verb; the card cannot remove a false `modify`.
4. **English question about a failed test run is mutating/recover (R17).**
   `The test run failed with exit code 1. What does that mean?` → English
   `recover`/mutating; the Sorani twin is `verify`, non-mutating.
5. **Sorani rename falsely protects the files being renamed (R12).**
   `util.js بگۆڕە بۆ tools.js، بەڵام هیچ شتێک بۆ GitHub پوش مەکە.` → Sorani
   `prohibitedTargets = ["util.js", "tools.js"]`; English `[]`. The gloss
   "change util.js, for tools.js but do not push…" puts the requested files
   before the negation.
6. **Both languages miss `no_write` for "Do not change the files." /
   `فایلەکان مەگۆڕە.` (R15).** `no_write` accepted only "anything" / "any X" /
   "the files or …", not the definite "the files".
7. **Parity 18/27 overall**: the six limits/mutating rows above, plus three
   primary-only differences (R07, R11, R26). The card was requested for 10/27
   Sorani rows and 0/27 English rows.

Two rows were label disputes in the reviewer's own scoring: R14
(`بنیاتنانەکە شکاوە.` / "The build is broken.") reads `recover`, mutating in
both languages (existing RECOVER semantics, parity holds); the reviewer had
labelled it non-mutating.

## What passed (reviewer's measurements)

- `node tests/test-sorani.mjs`: 153 passed, 0 failed. Held-out floors
  sorani-holdout 23/24, sorani-blind 17/20, sorani-blind2 15/18; no invented
  limits in those three.
- `node tests/test-tries.mjs`: 89 passed, 0 failed.
- 30 pairs (`cases.json`): limit parity 30/30, same intent (primary+mutating)
  30/30, match the frozen EXPECT map 30/30.
- Historic repository audit prompt: both `modify`, mutating, `MEDIUM`; with
  "do not change the project code" both get `no_source_change`.
- `hello.txt` route: both `agent` mode, `files=["hello.txt"]`, `modify`;
  read-only negative control both `chat`.
- Decision keys: three distinct Sorani prompts get three distinct keys;
  answering `d1` (`نەخێر`) leaves `d2`/`d3` PENDING; resolving by `d1`'s key
  does not resolve `d2`; `shouldAsk(q1)` says "already answered in this
  project (نەخێر)"; a fresh question asks `true`.
- Not verified by the reviewer: live model/intent-card behavior, Android/UI,
  a human Sorani speaker's judgment. No timing claims.

## Reviewer's audit scores at 957ba8d

SPEC 6/10, DESIGN 7/10, CORRECTNESS 5/10, QUALITY 5/10. Suggested next pass:
close the six limit/mutating parity failures by rule, not by sentence:
(a) plan-only regex that allows determiners/adjectives before "plan" and "do
not start making changes"; (b) Sorani lexicon for خۆجێیی / ئۆفلاینی / هەور /
API and a guard so a light-verb noun (`چارەسەر`) without a finite command
verb is not a `modify`; (c) `بگۆڕە بۆ` → "rename … to" and `prohibitedTargets`
should never protect a file the clause asks to rename; (d) accept "the
files / the project files" in `no_write`.

These 27 rows are now seen and are regressions (`tests/test-sorani.mjs` §3d);
they do not measure unseen quality again.
