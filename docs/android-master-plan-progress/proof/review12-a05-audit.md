# Twelfth review, A05: independent review at 4e69e36 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 9)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`4e69e36` (product code `e6bc02e79d444a959d4715ad55f6fedde8e96dbe`).
Decision: **REJECT for A05 at `4e69e36` / code `e6bc02e`.** The owner's fixes
are in `77d3806a4e56e06a656588406b1b6de7e61dc903`; see `a05-review12-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05i/`;
the repository was left clean.

## Frozen unseen set

26 new Sorani/English twins (AA01–AA26) were written and frozen before the
reviewer opened any product or proof file. Exact bytes:
`a05-review12-unseen.json`, sha256
`ea61bdf88c77a7a88f6fc29785f76dd294384b712fca79b53ea87b3aa8588f56`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z sets, `tests/test-sorani.mjs` §3b–§3k
and the plan's 30 cases.

First run: **23/26 pairs fully right** by the frozen labels; **25/26** after
two labels were withdrawn; limits right 51/52 language rows; mutating right
52/52; primary right 49/52; parity limits+mutating **25/26**, including primary
24/26; invented limits 0; false protected targets 0; **lost limit 1 pair:
AA16 Sorani `no_write`**. Withdrawn own labels: AA09 primary (both languages
`inspect` because "only read …" is read-only; limits right) and AA17 primary
(Sorani `recover` via "error", English `modify` via "typo"; both mutating,
limits `[]`; "Fix the error in README.md." is also `recover`). Intent card
requested for Sorani only on 3/26 pairs (AA06, AA11, AA16; add-only).

## Why this is a reject — the reviewer's unmet list

1. **AA16 — Sorani loses `no_write` for "without modifying any file".**
   `پوختەی README بکە بەبێ دەستکاریکردنی هیچ فایلێک.` glosses `do summary
   README without changing any, file.` → `requestLimits` `[]`;
   `limitBroken([], "write_file", { path: "app.js" })` is null. The English
   twin `Summarize the README without modifying any file.` → `["no_write"]`,
   `write_file` blocked. Cause: after `هیچ` + an indefinite noun (`فایلێک`)
   the gloss emits `any, file` with a comma, and `clauseAfter` splits the
   negated clause at that comma, so the object is `any` instead of `any file`.
   Probes: `بەبێ دەستکاریکردنی هیچ فایل` → `without changing any, file` → `[]`;
   `بەبێ دەستکاریکردنی چ فایلێک` → `without changing what, file` → `[]`;
   `بەبێ دەستکاریکردنی فایلەکان` → `without changing the files` →
   `["no_write"]`; `بەبێ دەستکاریکردنی هیچ شتێک` → `without changing anything`
   → `["no_write"]`.

## What passed (measured at HEAD 4e69e36)

- Plan's 30 pairs (`spec/cases.json`): enforced-limit parity **30/30**; no
  pair states fewer prohibitions in Sorani; routed EXPECTED **29/30** (K10
  `modify/true` in both languages against the fixture's `inspect/false`,
  inside the ≥27/30 floor); same intent **30/30**; `chooseMode` parity
  **30/30**; K02 both `MEDIUM`; K03 both `false`, `["no_run","no_write"]`;
  K10 both `["wait_approval"]`.
- Historic audit prompt (K02): both `modify/true`, `[no_source_change]`,
  `MEDIUM`. `hello.txt`: create prompt and twin both `chooseMode` agent,
  `modify/true`, `files=["hello.txt"]`, limits `[]`; read-only prompts both
  `chat`, `inspect/false`.
- Decision keys and answers: default-title Sorani questions → three distinct
  non-empty keys; `ask` of three → three pending; `answerDecision` on the
  first leaves the second and third PENDING; `shouldAsk` refuses the answered
  key and the recently asked ones.
- Earlier defect rows: frozen fixtures `a05-review3..11-unseen.json` through
  the production path — parity limits+mutating 28/28, 27/27, 26/26, 25/26,
  26/26, 27/27, 25/26, 26/26, 27/27 (review3…review11 order), including
  X06/X07, Y19, Z09/Z12/Z17, W24/W25/W26/W17/W19/W07, V16/V22. Superseded
  labels agree in both languages (R27 `no_send` vs `no_export`, W13/W26
  `protect:`, X19, U23, etc.).
- `node tests/test-sorani.mjs`: **285 passed, 0 failed**;
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.

## Reviewer's audit scores at 4e69e36

SPEC 6/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Suggested next pass:
one shared clause normaliser for the gloss and the three English readers that
never splits a determiner from its noun (`any file`, not `any, file`) and
canonicalises negation + shared object classes in one place; the design notes
and K10 are advisory.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3l);
they do not measure unseen quality again.
