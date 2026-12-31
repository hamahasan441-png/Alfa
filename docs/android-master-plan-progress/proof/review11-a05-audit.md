# Eleventh review, A05: independent review at 6132f26 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 8)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`6132f26` (product code `04943749a16495943277bafa055d5fcc44e070d2`).
Decision: **REJECT for A05 at `6132f26` / code `0494374`.** The owner's fixes
are in `e6bc02e79d444a959d4715ad55f6fedde8e96dbe`; see `a05-review11-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05h/`;
the repository was left clean.

## Frozen unseen set

27 new Sorani/English twins (Z01–Z27) were written and frozen before the
reviewer opened any product file or proof. Exact bytes:
`a05-review11-unseen.json`, sha256
`b625b47fcad3942125eb1530163bff220f269f6179d8ed478698b737977fee27`. All rows
are distinct from the N/R/T/U/V/W/X/Y sets, `tests/test-sorani.mjs` §3b–§3j
and the plan's 30 cases.

First run: **24/27 pairs fully right** (limits + mutating + primary); **51/54**
language rows match limits and mutating; parity limits+mutating **24/27**,
including primary 24/27; mutating right 54/54 rows; primary right 54/54 rows;
0 false protected targets; extra limit 1 pair (Z09 Sorani `no_database`); lost
limits Z12 (English `no_commit`) and Z17 (Sorani `offline`). Intent card
requested for Sorani only on 2/27 pairs (Z02, Z26; add-only). No labels
withdrawn.

## Why this is a reject — the reviewer's unmet list

1. **Z12 — English "Commit nothing" / "Push nothing" loses the prohibition.**
   `Commit nothing to this branch.` → limits `[]`, `prohibitedCommands` `[]`;
   the Sorani twin `هیچ شتێک بۆ ئەم لقە کۆمیت مەکە.` → `["no_commit"]`, rule
   `commit`. `commandBreaksProhibition(prohibitedCommands("Commit nothing to
   this branch."), "git commit -m x")` is null; the Sorani twin blocks it.
   Follow-ups: `Commit nothing.` → `[]`; `Commit nothing yet.` → `[]`;
   `Push nothing to the remote.` → `[]` (`git push` allowed). Cause:
   `plainNegation`'s "nothing" rewrite covered change/modify/edit/touch/write/
   delete/remove/run/install/send/export only, and `prohibitedCommands` needs
   a negation word.
2. **Z17 — Sorani "work offline" loses `offline`.** `Use only the local model
   and work offline.` → `["local_model","offline"]`; the twin `تەنها مۆدێلی
   ناوخۆیی بەکاربهێنە و ئۆفلاین کار بکە.` glosses `only use model local and do
   offline work.` → `["local_model"]`. Follow-ups: `ئۆفلاین کار بکە.` → `[]`
   (gloss `do offline work.`); `Work offline.` → `["offline"]`;
   `بێ ئینتەرنێت کار بکە.` → `["offline"]`. `limitBroken(…, "web_search", {})`
   is `offline` for English and null for Sorani; OFFLINE needs the verb before
   `offline`, while `renderClause` puts the noun before the verb.
3. **Z09 — Sorani invents `no_database` where its English twin does not
   (execute vs run).** `Do not execute the migration script.` → `["no_run"]`;
   the twin `سکریپتی مایگرەیشن جێبەجێ مەکە.` glosses `do not run script
   migration.` → `["no_database","no_run"]`, rule `database`. Follow-ups:
   `Do not run the migration script.` (English) → `["no_database","no_run"]`;
   `Do not execute the database script.` → `["no_run"]`. So "execute" gets no
   `no_database` in English while the identical Sorani `جێبەجێ مەکە` maps to
   `run` under negation and does.

## What passed (measured at HEAD 6132f26)

- Plan's 30 pairs (`spec/cases.json`): enforced-limit parity **30/30**, same
  intent **30/30**, `chooseMode` parity **30/30**; K10 `modify/true`,
  `["wait_approval"]` in both languages against the fixture's plan-only
  expectation (both agree; inside the ≥27/30 floor); K02 both `modify/true`,
  `["no_source_change"]`.
- Historic audit prompt (K02): both `modify/true`, `[no_source_change]`;
  `hello.txt`: both `agent`, `files=["hello.txt"]`, limits `[]`; read-only
  control both `chat`, non-mutating.
- Decision keys and answers: default-title Sorani questions → three distinct
  non-empty keys; explicit keys distinct; `ask` skips a re-ask; answering the
  first leaves the other two PENDING and records the answer only on the first.
- Earlier sets (regressions only): N parity 28/28 (38/54), R 27/27 (50/54),
  T 26/26 (52/54), U 25/26 (46/54), V 26/26 (52/54), W 27/27 (48/54),
  X 25/26 (50/54), Y 26/26 (52/54). X06/X07, Y19 and W24/W25/W26 re-probed OK.
- `node tests/test-sorani.mjs`: **275 passed, 0 failed**;
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.

## Reviewer's audit scores at 6132f26

SPEC 5/10, DESIGN 4/10, CORRECTNESS 4/10, QUALITY 3/10. Suggested next pass:
a generic `<action verb> nothing → do not <verb> anything` rewrite for the
commit/push rules, OFFLINE accepting "offline" in either order, and one
execute/run verb set shared by the Sorani gloss and the database rules.

These 27 rows are now seen and are regressions (`tests/test-sorani.mjs` §3k);
they do not measure unseen quality again.
