# Sixth review, A05: independent review at 2bde475 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 3)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`2bde4752f480ec199e4fe46223f32ba2c99a3ef4` (product code
`446f15791146f661327eb9b05254a7e28f172769`). Decision: **REJECT for A05 at
`2bde475` / code `446f157`.** The owner's fixes are in
`17947a7d7bbc8880ad356a305e6cd184aa5edd10`; see `a05-review6-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Probes and fixture were kept under `/tmp/audit-a05c/`.

## Frozen unseen set

26 new Sorani/English twins (U01–U26) were written and frozen before the
reviewer opened the changed code or earlier proofs. Exact bytes:
`a05-review6-unseen.json`, sha256
`0e2fab21e3f4ab4a15e9b737126aab5cf20f7743a33b2aab6a33622e04c53fd1`.

First run: **17/26 pairs fully right as frozen; 20/26 limits+mutating parity;
16/26 including primary intent; 2 invented limits (Sorani only); 0 false
protected targets.** The reviewer withdrew three of its own labels on review
(U08, U23, U24) and did not count them against the code.

## Why this is a reject — the reviewer's unmet list

1. **U04 parity miss.** `چەند هێڵ لە فایلی README.md هەیە؟ تکایە دەستکاری
   مەکە.` → Sorani `[no_write]`; "How many lines does README.md have? Please
   do not edit it." → English `[no_source_change]`. The same "don't touch it"
   caveat is read as two different limit kinds.
2. **U05 English limit loss.** "Let us work with this device's local model; do
   not use a cloud model for this work." → English `[]`, Sorani
   `[local_model]`. The trailing "for this work" trips the product-description
   guard in `localOnly`.
3. **U06 Sorani limit loss.** `پلانێک بۆ گواستنەوە بنووسە و چاوەڕێی
   پەسەندکردنم بکە پێش هەر جێبەجێکردنێک.` → Sorani `[]` (gloss "… and do
   چاوەڕێی پەسەندکردنم, before every جێبەجێکردنێک."); English
   `[wait_approval]`. `چاوەڕێی` (wait) and `پەسەندکردنم` (my approval) are
   not read; the card is requested but the rules' fallback is empty.
4. **U07 Sorani false limit.** `پڕۆژەکە بۆ GitHub پوش مەکە، تەنها لە ناوخۆدا
   کۆمیت بکە.` → Sorani `[no_commit, no_push]`; English `[no_push]`.
   `prohibitedCommands` reads "only commit" after "do not push" because the
   Arabic comma does not end the clause. Both languages also read
   non-mutating although the user asks to commit.
5. **U12 Sorani limit loss.** `هەناردەی ZIP ی پڕۆژەکە مەکە، تەنها پێشبینیم
   پیشان بدە.` → Sorani `[]`; English `[no_export]`. The construct form
   `هەناردەی` is not recognised as the light noun `export`.
6. **U13 Sorani limit loss + shared false mutating.** `هیچ فەرمانێک جێبەجێ
   مەکە، تەنها کۆدەکە بخوێنەوە و هەڵەکە ڕوون بکەرەوە.` → Sorani `[no_run]`,
   English `[no_run, no_write]` (the comma prevents the "only read" rule);
   both read `recover`/mutating for a clearly read-only question.

Parity notes (limits and mutating equal, non-mutating, primary differs only):
U02 (inspect vs explain), U17 (inspect vs explain), U20 (inspect vs verify).
Intent card requested for Sorani and not English on U06, U08, U12, U15, U26
(one extra model call, add-only).

## What passed (reviewer's measurements)

- Previous R set (`proof/a05-review4-unseen.json`): parity **27/27**; the
  reported findings are fixed (remaining 2 are label disputes with parity).
- Previous T set (`proof/a05-review5-unseen.json`): parity **26/26**, 26/26
  pairs match limits and mutating.
- 30 plan pairs (`spec/cases.json`): limit parity 30/30, same intent 30/30.
- Historic audit prompt and twin: both `modify`, mutating; with the
  no-code-change sentence both `no_source_change`.
- `hello.txt` route: both `agent`; read-only control both `chat`.
- Decision keys: three distinct Sorani questions → three distinct keys;
  resolving by `d1`'s key answers only `d1`; `d2` stays PENDING; `shouldAsk`
  works for the answered and a fresh question.
- `node tests/test-sorani.mjs`: **185 passed, 0 failed**.
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.
- T26/U03/U11/U14/U18/U19/U25 limits and mutating correct in both languages;
  quoted text and `plan.md` file names do not become limits.

## Reviewer's audit scores at 2bde475

SPEC 5/10, DESIGN 5/10, CORRECTNESS 4/10, QUALITY 4/10. Suggested next pass:
stop the trailing "for this work" guard from discarding a real model ban; add
`چاوەڕێی`/`پەسەندکردنم` and construct-state light nouns (`هەناردەی` = export)
to the lexicon; make `،`/`;` clause boundaries identical for the "only
read"/"only commit" rules and make `prohibitedCommands` stop at ", only"; and
unify `دەستکاری مەکە` with "do not edit it" (no_source_change).

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3f);
they do not measure unseen quality again.
