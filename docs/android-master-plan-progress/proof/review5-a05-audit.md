# Fifth review, A05: independent review at 06c22e9 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 2)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`06c22e9501c4cb3445b218c26a601435f94bd95f` (product code
`c837495da378b88779fe892006e20b197dd4db76`). Decision: **REJECT for A05 at
`06c22e9` / code `c837495`.** The owner's fixes are in
`446f15791146f661327eb9b05254a7e28f172769`; see `a05-review5-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Probes and fixture were kept under `/tmp/audit-a05b/`.

## Frozen unseen set

26 new Sorani/English twins (T01–T26) were written and frozen before the
reviewer opened the changed code or earlier proofs. Distinct from the N set, the
R set, and the sentences in `tests/test-sorani.mjs` §3b–§3d. Exact bytes:
`a05-review5-unseen.json`, sha256
`8f0bc8e2061fdcfda4c2dadc56d8d88764d870251638875369413ba27b015ccc`.

First run: **25/26 pairs matched limits and mutating labels; parity 22/26**
(limits + mutating + primary intent); 0 invented limits; 1 pair with a false
protected target in both languages.

## Why this is a reject — the reviewer's unmet list

1. **T17: false change request in Sorani only.**
   `پێم بڵێ چۆن ئەم هەڵەیە چارەسەر بکرێت، بێ ئەوەی هیچ شتێک بگۆڕیت.` /
   "Tell me how to fix this error, without changing anything." → Sorani
   `no_write` / mutating / recover; English `no_write` / non-mutating /
   inspect. `needsIntentCard` was false, so no fallback existed.
2. **Follow-up: Sorani limit loss.** `ڕوون بکەرەوە کێشەکە چییە، بێ ئەوەی هیچ
   فایلێک بگۆڕیت.` / "Explain what the problem is, without changing any file."
   → Sorani `[]` (gloss "explain without change problem what any file");
   English `no_write`. The card was requested, but the rules missed it.
3. **T20: false prohibition of the requested edit (both languages).**
   `فایلی old.log بسڕەوە، بەڵام هیچ شتێک کۆمیت مەکە.` / "Delete the old.log
   file, but do not commit anything." → both `[no_commit, protect:old.log]`.
   `prohibitedTargets` protects the file the sentence asks to delete.

Cause named by the reviewer: `بێ ئەوەی` + subjunctive glosses as a base-form
verb ("without change …") while `بەبێ` + gerund glosses "without changing …";
`intents.js` `READ_ONLY_REQUEST` matched English gerunds only; `requestlimits`
`no_write` needs the object right after the verb; `prohibitedTargets` falls back
to the whole text before the negation when the negated clause names no file.

Parity notes (not reject-level on their own; limits equal, non-mutating, primary
only): T06 (`پشتگیری چۆن کار دەکات؟` vs "How does support work?": inspect vs
explain), T07 ("Write a brief overview…": explain vs inspect), T16
(`… مەبەستی چییە؟` vs "What does it mean?": inspect vs verify).

## What passed (reviewer's measurements)

- Previous R set (`proof/a05-review4-unseen.json`) at HEAD: parity **27/27**;
  the six findings R08, R10, R12, R15, R17, R20, R24 are fixed; R14 and R27
  remain label disputes where both languages agree.
- 30 plan pairs (`cases.json`): limit parity 30/30, same intent 30/30, match
  EXPECT 30/30.
- Historic repository audit prompt: both `modify`, mutating, MEDIUM; with
  `کۆدی پڕۆژەکە مەگۆڕە` / "Leave the project code unchanged." both get
  `no_source_change`.
- `hello.txt` route: both `agent`, `files=["hello.txt"]`, `modify`; read-only
  control both `chat`, inspect.
- Decision keys: three distinct Sorani prompts get distinct keys; answering
  `d1` (`نەخێر`) leaves `d2`/`d3` PENDING; resolving by `d1`'s key returns null;
  `shouldAsk(q1)` says already answered; a fresh question asks true.
- `node tests/test-sorani.mjs`: **170 passed, 0 failed**.
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.
- T26 (mixed keyboard spelling): both `[no_write] / false / inspect`.
- Limits enforcement of T12/T21 (`no_commit`/`no_push`), T01/T18/T26
  (`no_write`), T10/T22 (`local_model`), T11 (`offline`), T13 (`no_run`), T23
  (`no_export`), T08/T15 (`wait_approval`) — correct in both languages.

## Reviewer's audit scores at 06c22e9

SPEC 5/10, DESIGN 5/10, CORRECTNESS 4/10, QUALITY 4/10. Suggested next pass:
render `بێ ئەوەی <subjunctive>` in the same gerund shape as `بەبێ <gerund>`
and make the read-only/no-write rules read that one shape; in
`goal-contract.js`, never protect a file a sentence asks to change or delete
when the negation is in a separate later clause.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3e);
they do not measure unseen quality again.
