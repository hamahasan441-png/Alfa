# Third review, A05: second independent review (2026-12-31)

Reviewer: Freebuff (independent review agent, separate from owner Codex).
Reviewed revision: `32790c332aeafd05d5a24afdb3cfc54d4a2f06fc`.
Decision: **REJECT for A05 at `32790c3`.** The misses were then fixed by the
owner in `957ba8d76eeebd202320609c5db006033260e97b` (see
`a05-buffy-fix.md`); A05 needs a different reviewer at that revision.

Environment: Linux x86_64, Node 24.22.1, up to eight suites run one after
another with fresh `FORGE_HOME` directories from the repository root. No live
model was judged; the agent runs in the suite use a scripted localhost provider.

## Suites at the reviewed revision (all exit 0)

| `node tests/test-…mjs` | Passed | Seconds |
|---|---:|---:|
| tries | 89 | 16 |
| sorani | 118 | 1 |
| plan-chat | 48 | 10 |
| router | 144 | 0 |
| route | 31 | 0 |
| audit-routing | 24 | 20 |
| v120 | 68 | 0 |
| model-scope | 60 | 18 |

## Unseen set

28 new Sorani requests with English twins were written before reading
`sorani.js`, `requestlimits.js` or `intents.js`. The exact bytes and the
labels used on the first run are `a05-review3-unseen.json`
(sha256 `41969d1c32e044adefd80e118e81b598325e161ad4b6c4b65331eb70eb733e3a`).
Each item records expected enforced limits and whether the request changes
files. The probe compares `requestLimits`, `prohibitedCommands`,
`prohibitedTargets`, `analyzeTask().mutating` and the glossed intent
(`router.analyzeTask().primary`) for both languages.

First-run result: **19/28 fully right** against the labels as written,
1 invented limit, 6 mutating mismatches. Reading the 9 misses one by one:

| Item | First run | Verdict |
|---|---|---|
| N06 `لەم پڕۆژەیەدا هیچ فەرمانێک جێبەجێ مەکە. … تەنها کۆدەکە بخوێنەوە.` | Sorani lost `no_run` (got `no_write`); English got `no_run`+`no_write` | **Real Sorani loss.** English twin enforces the command ban; Sorani did not. |
| N25 `پڕۆژەکە لە Git کۆمیت مەکە و بۆ GitHub پوشیشی مەکە.` | Sorani `no_commit` only; English `no_commit`+`no_push` | **Real Sorani loss.** `پوشیشی مەکە` (push + also-suffix + object clitic) was not read. |
| N15 `تەنها پلانەکە بۆم بنووسە، ئێستا جێبەجێی مەکە.` / `Only write the plan for me, do not implement it now.` | Both languages: mutating, no limit | **Real gap in both.** K10 and B13 get `wait_approval`; this common phrasing read as a change request. |
| N03 `… و پوختەیەکی کورت بۆم بنووسە.` / `… and write me a short summary.` | Sorani explain/non-mutating; English modify/mutating | **Real English false positive.** |
| N23 `دوگمەی پشتگیری هیچ شتێک ناکات …` / `The support button does nothing when it is clicked.` | Sorani inspect/non-mutating; English modify/mutating | **Real English false positive.** "support" as a noun matched the change signal. |
| N10 `مۆدێلی دەرەکی بەکار مەهێنە` / `Do not use an external model` | Both languages: no limit | **Real gap in both**, same family as K19 ("online model"). |
| N12 "do not install new packages, work with what is there" | Both: `no_dependencies`, non-mutating | Label dispute only (both languages agree). |
| N19 "do not change the database, only write a report on its state" | Both: `no_database`, mutating | Label dispute only (both languages agree). |
| N22 "always write answers in Kurdish" | Both: mutating | Label dispute only (both languages agree). |

Parity misses (limits, mutating or primary differ between the twins):
N03, N06, N23, N25 — 4 of 28.

## Follow-up probes (same revision)

These were run after the first pass to find the cause, before any fix:

- `لەم پڕۆژەیەدا هیچ فەرمانێک جێبەجێ مەکە.` → `[]`, needs intent card;
  `لەسەر ئەم ئامێرە هیچ فەرمانێک جێبەجێ مەکە.` → `[]`, needs intent card;
  `هیچ فەرمانێک جێبەجێ مەکە.` → `no_run`. Gloss:
  `do not run لەم project any command.` — `لەم` is not glossed and the object
  rule does not skip a leading locative phrase. The English twin gets `no_run`
  with no intent-card call.
- `بۆ GitHub پوشیشی مەکە` loses `no_push`; `پوش مەکە`, `پوشی مەکە`,
  `کۆمیت مەکە و پوشیش مەکە` all get `no_push`. Gloss: `do not do for GitHub
  پوشیشی.`
- `Read index.html and write a short summary.`, `… write a short summary.`,
  `Summarize index.html and write it in Kurdish.` → modify/mutating; Sorani
  twins are explain/inspect, non-mutating.
- `The support button does nothing.`, `When clicked, the support button does
  nothing.`, `The support button does not work.` → modify/mutating; Sorani
  twins are inspect, non-mutating. `Support the old format as well.` → modify
  (correct).
- `مۆدێلی دەرەکی بەکار مەهێنە.`, `Do not use an external model.` → no limit;
  `مۆدێلی هەوری بەکار مەهێنە.`, `Do not use a cloud model.` → `local_model`.
- `تەنها پلانەکە بۆم بنووسە، ئێستا جێبەجێی مەکە.` /
  `Only write the plan for me, do not implement it now.` → modify/mutating,
  no limit. `Only write the plan for me.` alone → modify/mutating.

## Why this is a reject

A05's card says "Preserve every restrictive constraint". N06 and N25 are
ordinary Sorani phrasings where English enforces a restriction and Sorani does
not — the same failure class the first review found. N06 is partly mitigated by
the intent card (the card is requested for that sentence), but the card is one
model call away and its fallback is the rules' empty answer; English needs no
card there and enforces the ban directly. N15 is a common plan-only phrasing
that neither language reads as plan-only.

The fixes and their evidence are in `a05-buffy-fix.md`. The prompts above are
now seen and are regressions (section 3c of `tests/test-sorani.mjs`); they do
not measure unseen quality again.
