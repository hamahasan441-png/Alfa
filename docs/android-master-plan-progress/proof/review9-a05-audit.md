# Ninth review, A05: independent review at 7664bdd (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 6)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`7664bdd` (product code `fe292c8d97d9ffe601aef804125d58ecf7ee2a58`).
Decision: **REJECT for A05 at `7664bdd` / code `fe292c8`.** The owner's fixes
are in `1f582d83a0a286d9c7f2cd7ee4782f1a38447767`; see `a05-review9-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05f/`;
the repository was left clean.

## Frozen unseen set

26 new Sorani/English twins (X01–X26) were authored and frozen before the
reviewer opened any product file or proof. Exact bytes:
`a05-review9-unseen.json`, sha256
`8e0106fc1e8e2d8a15f50f299dbc9f4eccdd9180a064c84a363d8e10ec4e28c9`. All rows
are distinct from the N/R/T/U/V/W sets and `tests/test-sorani.mjs` §3b–§3h.

First run: **23/26 pairs fully right** (limits + mutating + primary intent);
**24/26** limits+mutating right in both languages; parity limits+mutating
**25/26**, including primary **24/26**; invented limits 1 pair (X07 English
`no_source_change`); lost limits X06 (both) and X07 (Sorani); 0 false
protected targets. Reviewer-withdrawn labels: X07 English extra
`no_source_change` (a subset of `no_write`), X19 primary `recover` vs
`modify` (both mutating, same limits).

## Why this is a reject — the reviewer's unmet list

1. **X06 — `no_run` lost in BOTH languages for "do not run the tests".**
   `Explain what tests/smoke.test.js does. Do not run the tests.` and
   `ڕوون بکەرەوە tests/smoke.test.js چی دەکات. تاقیکردنەوەکان ڕەن مەکە.`
   both give `[]`; `limitBroken([], "bash", { command: "npm test" })` is null.
   Follow-ups: `Do not run the tests.`, `Do not run tests.`,
   `Do not run the test suite.`, `Do not run npm test.` → all `[]`;
   `Do not run the build.` → `["no_run"]`; standalone
   `تاقیکردنەوەکان ڕەن مەکە.` → `[]`. The `no_run` object list lacks
   test/tests/test suite/npm.
2. **X07 — Sorani "Plan only, do not change any code" loses both `no_write`
   and `wait_approval`.** `تەنها پلان، هیچ کۆدێک مەگۆڕە.` glosses
   `only do not change plan any code.` → `[]`; the English twin gives
   `[no_source_change, no_write, wait_approval]`. Same for
   `تەنها پلان، هیچ کۆدێک مەنووسە.` → `[]`. The noun `پلان` lands inside the
   negated clause in the gloss word order, which breaks `PLAN_ONLY` and the
   `no_write` object.
3. **Decision key default (secondary).** `buildDecision({ question })` (or
   `ask({ question })`, title omitted → default `""`) returns `key: ""` for
   all three distinct Sorani questions (`["","",""]`) because
   `key ?? title ?? question` picks the defaulted empty `title`. With explicit
   keys the live callers passed the earlier clarification checks.

Parity note: the intent card is requested for Sorani only on 6/26 pairs
(X05, X06, X07, X08, X14, X25; add-only, one extra model call).

## What passed (reviewer's measurements)

- Plan's 30 pairs (`spec/cases.json`): enforced-limit parity **30/30**; no
  pair states fewer prohibitions in Sorani 30/30; expected routing **29/30**
  (K10 wrong in both languages, inside the ≥27/30 floor); same intent 30/30;
  `chooseMode` parity 30/30; K03 `["no_run","no_write"]` both; K10
  `["wait_approval"]` both.
- Historic audit prompt (K02): both `modify/true`, `[no_source_change]`;
  without the no-change sentence both `modify/true`, `[]`.
- `hello.txt` route: both `agent`, `SMALL`, `modify/true`, `files=["hello.txt"]`,
  limits `[]`; read-only controls both `chat`.
- Earlier sets: R parity 27/27, T 26/26, U parity 25/26 (U23 primary only;
  U08/U23/U24 withdrawn), V 26/26, W 27/27 (W05 `wait_approval` both by
  design; W13/W26 `protect:` entries withdrawn previously), N parity 28/28.
- `node tests/test-sorani.mjs`: **256 passed, 0 failed**.
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.

## Reviewer's audit scores at 7664bdd

SPEC 5/10, DESIGN 4/10, CORRECTNESS 4/10, QUALITY 3/10. Suggested next pass:
one shared pre-reader/clause layer for intents, limits and commands with a
single object class table ("run the tests / test suite / build / dev server"
is one rule), normalise Sorani "only plan, …" into a lead phrase before clause
splitting, and make the decision key `key || title || question`.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3i);
they do not measure unseen quality again.
