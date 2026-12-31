# A04 and A05 change handoff

Owner Codex. Joint host revision 7892997 on top of PR 161. Both cards
require a different reviewer. Linux x86_64, Node 24.22.3, isolated temporary
FORGE_HOME, up to three suites concurrently from the repository root.

    FORGE_HOME=$(mktemp -d) timeout 155 node tests/test-tries.mjs

Repeat with the following test basenames. Wall times include concurrent work.

| Test | Passed | Exit | Seconds |
|---|---:|---:|---:|
| tries | 89 | 0 | 41.42 |
| sorani | 118 | 0 | 5.74 |
| plan-chat | 48 | 0 | 17.06 |
| router | 133 | 0 | 0.29 |
| route | 31 | 0 | 0.09 |
| audit-routing | 24 | 0 | 14.33 |
| v120 | 68 | 0 | 0.37 |

## A04

Before the change both old README.md and an empty replacement applied when
the only passing test checked add.js. The Docker classifier missed the
separate --blkio-weight value. All three red examples are now regression
tests. The original Docker fixture and its ID are retained.

| Observation | Result |
|---|---|
| Passing partial check with timeout, missing output, old or empty explicit output | Keep patch, no automatic application |
| Missing result, bad child exit, stale checkout | Keep patch, no verified application |
| Explicit input, negated update | No proof of a change to that input required |
| Output list, Kurdish path | Require each explicit output in the captured patch and a nonempty regular file |
| Eligible completed winner with usable green check | Apply once with verification |
| Eligible completed winner without a discriminating check | Application remains unverified |

These heuristics do not prove the semantic contents of a file. Ambiguous
language, moves and removals retain the existing conservative candidate
rules. Docker flag arity remains bounded. An unknown option with a possible
separate value cannot certify a passing check. Revert the affected commits
if an earlier input is incorrectly treated as a required output.

## A05

The original 30 pairs have 30 expected intent matches and 30 matching limit
sets. That does not prove execution. The three historical extra sets scored
23/24, 17/20 and 15/18 fully correct. H18 is checked explicitly. The live
paths in these tests use localhost scripted responses, without a remote model.

| Additional example | Before | Now |
|---|---|---|
| تەنها فایلەکان بخوێنەوە و دەستکارییان مەکە. | no limit | no_write, including new files |
| دەستکاریی مەکە. | no limit | no_write |
| تەنها بیخوێنەوە و هیچی مەگۆڕە. | no limit | no_write |
| پرسیارەکان بۆ بەکارهێنەر with Arabic and Persian list numbers | empty | both original questions |
| Enter on a question | started the proposed work | stays pending, no agent call in a pseudo-terminal |

These examples are now training regressions. Reserve new prompts for
independent scoring. English approval after a fully answered plan retains
the existing default. Explicit start commands are separate. No end-to-end
guarantee exists for stale answers across project changes or app restarts.
Route K09 against two known paths before any read. The new programme case
records this gap independently of parsing and must be repeated at C01/C02.
