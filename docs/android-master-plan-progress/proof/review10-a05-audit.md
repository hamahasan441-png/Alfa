# Tenth review, A05: independent review at 4d9a003 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 7)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`4d9a003` (product code `1f582d83a0a286d9c7f2cd7ee4782f1a38447767`).
Decision: **REJECT for A05 at `4d9a003` / code `1f582d8`.** The owner's fixes
are in `04943749a16495943277bafa055d5fcc44e070d2`; see `a05-review10-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05g/`;
the repository was left clean.

## Frozen unseen set

26 new Sorani/English twins (Y01–Y26) were authored and frozen before the
reviewer opened any product file or proof. Exact bytes:
`a05-review10-unseen.json`, sha256
`e5c542966d97c3fd95967ce6f8870e91f3658e7ee941885b4ee11cecb2edde0b`. All rows
are distinct from the N/R/T/U/V/W/X sets, `tests/test-sorani.mjs` §3b–§3i and
the plan's 30 cases.

First run: **24/26 pairs fully right** (limits + mutating + primary); limits
right 51/52 language rows; mutating right 52/52; parity limits+mutating
**25/26**, including primary 25/26; invented limits 0; lost limit 1 pair (Y19
English); 0 false protected targets. Y17 is a mutual label note: both languages
give `primary=research` because "docs" fires the RESEARCH signal (limits
`["no_content_read"]`, non-mutating both). Card requests: Sorani only on 3/26
pairs (Y06, Y08, Y12; add-only, one extra model call).

## Why this is a reject — the reviewer's unmet list

1. **Y19 — English loses `local_model` and misreads the limit class for
   "online API".** `Stay offline and do not use any online API.` → requestLimits
   `["offline"]`; the Sorani twin `ئۆفلاین بمێنەوە و هیچ API ی ئۆنلاین بەکار
   مەهێنە.` → `["local_model","offline"]`. `ONLINE_MODEL` had no "online API" /
   "cloud API", and the OFFLINE object rule matched `online` (only excluding
   "model"/"service"), so "online API" was classified offline. Follow-ups:
   `Do not use any online API.` → `["offline"]`; `Do not call any online API.` →
   `[]`; `Never use an online API for this work.` → `[]`;
   `Do not use any cloud API.` → `[]`; the Sorani `هیچ API ی ئۆنلاین بەکار
   مەهێنە.` and `… بانگ مەکە.` → `["local_model"]`.
2. **Follow-up (both languages): "do not use any online service" becomes
   `no_run`.** `Do not use any online service.` and `هیچ خزمەتگوزارییەکی
   ئۆنلاین بەکار مەهێنە.` → `["no_run"]`: `RULES.no_run` has verb
   `run|execute|use` and `service` sits in its named-program list, so the ban
   is recorded as "must not run any command" (blocks `bash ls`) and neither
   `local_model` nor `offline` is kept.
3. **Related over-classification:** `Do not use any online AI.` →
   `["offline","local_model"]` (extra `offline` from the OFFLINE object rule).

Earlier findings re-probed at HEAD and fixed: X06 (`no_run` both), X07
(plan-only both `["no_source_change","no_write","wait_approval"]`), W24/W25/W26/
W17/W19/W07, V16/V22.

## What else passed (measured at HEAD 4d9a003)

- Plan's 30 pairs (`spec/cases.json`): enforced-limit parity **30/30**, same
  intent **30/30**, `chooseMode` parity **30/30**, expected routing **29/30**
  (K10 is `modify/true` in both languages against the fixture's plan-only
  expectation; still inside the ≥27/30 floor). K02 both `modify/true`
  `["no_source_change"]`; K03 both `explain/false` `["no_run","no_write"]`;
  K10 both `["wait_approval"]`.
- Historic audit prompt (K02): both `modify/true`, `[no_source_change]`,
  `MEDIUM`. `hello.txt`: both `agent`, `files=["hello.txt"]`; read-only control
  both `chat`, non-mutating.
- Decision keys: default-title Sorani questions → three distinct non-empty
  keys; explicit keys distinct; answer-binding covered by `test-sorani` §8.
- Earlier sets: N parity 28/28 (38/54 rows), R 27/27 (50/54), T 26/26 (52/54),
  U 25/26 (46/54; U08/U23/U24 withdrawn, U23 primary only), V 26/26 (52/54),
  W 27/27 (48/54; W05 both, W13/W26 `protect:` withdrawn), X 25/26 (50/54; X19
  primary-only, X07 extra subset both languages).
- `node tests/test-sorani.mjs`: **263 passed, 0 failed**;
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.

## Reviewer's audit scores at 4d9a003

SPEC 5/10, DESIGN 4/10, CORRECTNESS 4/10, QUALITY 3/10. Suggested next pass:
one online-endpoint phrase table (`(online|cloud|remote|hosted|external) +
(model|ai|api|service)` plus reversed and `X ی Y` forms) shared by the
local-model rule, the offline object rule and the no_run object list; the
design notes (shared pre-reader/clause splitter, duplicated masking) and K10
are advisory.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3j);
they do not measure unseen quality again.
