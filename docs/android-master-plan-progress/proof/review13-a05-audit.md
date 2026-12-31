# Thirteenth review, A05: independent review at 77ff503 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 10)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`77ff503e8ec1593f9a17eac3f1116da34e88da5a` (product code
`77d3806a4e56e06a656588406b1b6de7e61dc903`). Decision: **REJECT for A05 at
`77ff503` / code `77d3806`.** The owner's fixes are in
`6c4c982e8eac14ee97f5c23ef837d4ea6216c748`; see `a05-review13-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05j/`;
the repository was left clean.

## Frozen unseen set

26 new Sorani/English twins (BB01–BB26) were written and frozen before the
reviewer opened any product or proof file. Exact bytes:
`a05-review13-unseen.json`, sha256
`fad6c50c06230302efad34bdf761a648d633648d9add9048eb82e775c044bc7c`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA sets, `tests/test-sorani.mjs`
§3b–§3l and the plan's 30 cases.

First run: **23/26 pairs fully right** by the frozen labels; **24/26** after
the reviewer withdrew its own BB05 primary label (both languages `verify`
from "build script"; limits right); parity limits+mutating **26/26**, parity
including primary 25/26; limits right 50/52 rows; mutating right 52/52;
primary right 49/52 (51/52 after the withdrawal); invented limits none; false
protected targets none. Sorani-only intent card on 6/26 pairs (BB06, BB18,
BB19, BB20, BB25, BB26; add-only, one extra model call).

## Why this is a reject — the reviewer's unmet list

1. **BB26 — `no_run` lost in BOTH languages for "do not run the linter".**
   `Do not run the linter on the whole repo.` → `requestLimits` `[]`,
   `prohibitedCommands` `[]`; `limitBroken([], "bash", { command: "npm run
   lint" })` → null. Sorani twin `لینتەرەکە لەسەر هەموو ڕیپۆکە ڕەن مەکە.`
   (gloss `do not run لینتەرەکە on all repository.`) → `[]`; both non-mutating,
   primary inspect. Follow-ups: `Do not run the linter.`, `Do not run the
   formatter.`, `Do not run the type checker.`, `Do not run eslint.`,
   `Do not run the linter or the formatter.` → all `[]`; by contrast `Do not
   run the dev server.`, `Do not run the tests.`, `Do not run the build.`,
   `Do not run the service.` → `["no_run"]`. Cause: `RULES.no_run`'s object is
   a hand-listed set of program nouns; linter, formatter, type checker and
   eslint are not in it.

Notes (not fatal): BB04 primary-only parity (`Before you start, wait for my
approval.` → `execute` from "start", Sorani `inspect`; both non-mutating,
same limit `["wait_approval"]`); BB05 withdrawn; BB13 and BB17 fine.

## Earlier defect rows re-measured at HEAD (production path)

| Fixture set | limits+mut parity | pairs fully right | remaining differences |
|---|---|---|---|
| N (28) | 28/28 | 23/28 | N06, N15 (documented corrected labels) |
| R (27) | 27/27 | 25/27 | R27 `no_export` vs old `no_send` dispute |
| T (26) | 26/26 | 26/26 | none |
| U (26) | 26/26 | 23/26 | U08/U23/U24 withdrawn labels; U23 primary note |
| V (26) | 26/26 | 26/26 | none |
| W (27) | 27/27 | 23/27 | W05 `wait_approval` both by design; W13/W26 `protect:`; W02 extra `no_source_change` both |
| X (26) | 26/26 | 23/26 | X07 subset; X11 both `no_source_change`; X19 primary-only |
| Y (26) | 26/26 | 25/26 | Y17 both primary research |
| Z (27) | 27/27 | 26/27 | Z09 `no_database` both (stricter class, agrees) |
| AA (26) | 26/26 | 24/26 | AA17 primary-only; AA09 ceiling both inspect |

No earlier set has a lost limit or a parity miss beyond the recorded
withdrawn/disputed rows. X06/X07, Y19, Z09/Z12/Z17, W24/W25/W26, V16/V22
re-probed OK.

## Other required checks (all measured at HEAD 77ff503)

- Plan's 30 pairs: enforced-limit parity **30/30**; same intent **30/30**;
  chooseMode parity **30/30**; routed EXPECTED **29/30** (K10 `modify/true`,
  `["wait_approval"]` in both languages against the fixture's `inspect/false`,
  inside the ≥27/30 floor); K02 both `modify/true`, `["no_source_change"]`,
  `MEDIUM`; K03 both `explain/false`, `["no_run","no_write"]`; K26 both
  `remember/false`.
- Historic audit prompt (K02): both `modify/true`, `["no_source_change"]`,
  `MEDIUM`, agent, no card. `hello.txt`: create prompt and twin both `agent`,
  `modify/true`, `files=["hello.txt"]`, limits `[]`; read-only controls both
  `chat`, non-mutating.
- Decision keys and answers: three distinct non-empty Sorani keys; `ask` of
  three all PENDING; resolving the first leaves the other two PENDING on
  disk; `shouldAsk` answered key refused, fresh key allowed, re-ask skipped.
- `node tests/test-sorani.mjs`: **291 passed, 0 failed**;
  `node tests/test-tries.mjs`: **89 passed, 0 failed**. Held-out floors:
  sorani-holdout 23/24, sorani-blind 17/20, sorani-blind2 15/18.

## Reviewer's audit scores at 77ff503

SPEC 5/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Suggested next pass:
one shared object-class table with a generic named-tool/program class under
`run`/`execute` ("the linter", "the formatter", "the type checker", "eslint",
"the dev server", "the tests", "the build", "npm test") instead of another noun
list; the shared pre-reader and K10 are advisory.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3m);
they do not measure unseen quality again.
