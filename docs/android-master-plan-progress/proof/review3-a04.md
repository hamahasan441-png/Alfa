# Third review, A04 (2026-12-31)

Reviewer: Freebuff (independent review agent, separate from owner Codex).
Decision: **ACCEPT for A04**, host scope only.

Reconciled at `957ba8d76eeebd202320609c5db006033260e97b`. `git log
7892997..957ba8d -- tries.js checkcmd.js completion.js` is empty: the A04
implementation reviewed at `7892997` is byte-identical in the reviewed tree.
Linux x86_64, Node 24.22.1, isolated `FORGE_HOME`. No live model, no device.

## What was checked

- Read `tries.js`, `checkcmd.js` (`dockerInvocation`, `looksLikeCheck`) and
  `tests/test-tries.mjs`. Ranking (`attemptPassed`, `pickWinner`) is separate
  from applying (`applyEligibility`); `runTries` applies only a winner whose
  `apply.ok` is true, after re-checking `checkoutState`, through `mergeBack`.
- Ran the suite at the reviewed revision:
  `FORGE_HOME=$(mktemp -d) timeout 170 node tests/test-tries.mjs`
  → **89 passed, 0 failed**, exit 0. (The full fast lane at `957ba8d` also
  includes this suite.)
- Independent probes of `applyEligibility` / `pickWinner` (script kept out of
  the tree; reproduced below) and of `looksLikeCheck` / `dockerInvocation`.

## A04 acceptance items

| Item | Observation |
|---|---|
| Timeout with a passing partial check leaves the tree unchanged | Suite §6b `late`: clean tree, winner 1, `applied.applied=false`, `held=true`, patch kept. Code: `TIMED_OUT` returns `no(...)` before any apply. |
| Missing/old/empty explicit output is not applied | Suite §6b `stale`, `empty`, `stale-list`, `unicode-missing`: held; `missingDeliverables` requires the named output in the captured patch and a nonempty regular file. |
| No check yields unverified | `no check, COMPLETED` → `ok=true, verified=false`; unusable check that passed → `true/false`; unusable check that failed → `false/false`; no check at all marks `COMPLETED_UNVERIFIED` and the report says UNVERIFIED. |
| Complete attempt with full evidence applies exactly once | Suite §2: attempt 2 wins, attempt 3 never runs, checkout holds the change, one `mergeBack`. Suite §6b `nodocs`: attempt 1 held, attempt 2 applied whole with `verified=true`. |
| Non-zero/crashed process after a COMPLETED result is not applied | Independent probe: `COMPLETED` with exit 1 → `false/false`; exit null → `false/false`; `NO_RESULT`, `WAITING`, `ABORTED`, `TIMED_OUT`, errored attempt → `false/false` each. |
| Stale checkout while attempts ran | Suite §6b `moved*`: held, not applied, not verified, reason names the changed checkout. |
| Eligible apply decision table | 13 independent rows all matched the documented table (12 in the suite). |

## Container check (negative examples)

`dockerInvocation` was probed with the separate-value and `=` forms. All 16
definite rows matched; the `=` form of an unknown option is a deliberate
null case (`--unknown=x` consumes only its own value, so the image and command
positions are certain).

| Command | Recognized as check | `certain` | image / inner command |
|---|---:|---:|---|
| `docker run --rm --blkio-weight 500 node:20 npm test` | true | true | node:20 / npm test |
| `docker run --blkio-weight=500 node:20 npm test` | true | true | node:20 / npm test |
| `docker run --rm -m 1g --memory-reservation 512m node:20 npm test` | true | true | node:20 / npm test |
| `docker run --memory-reservation=512m node:20 npm test` | true | true | node:20 / npm test |
| `docker run --cpus 2 --env FOO=bar -p 8080:80 node:20 npm test` | true | true | node:20 / npm test |
| `docker run -it --rm --name probe node:20 npm test` | true | true | node:20 / npm test |
| `docker run --gpus all --shm-size 2g node:20 npm test` | true | true | node:20 / npm test |
| `sudo docker run --rm --device-read-bps /dev/sda:1mb node:20 npm test` | true | true | node:20 / npm test |
| `docker run --unknown-flag x node:20 npm test` | false | false | conservative |
| `docker run --unknown-flag node:20 npm test` | false | false | conservative |
| `docker run --memory-reservation npm test` | false | true | test / none |
| `docker run --blkio-weight 500 node:20 node server.js` | false | true | node:20 / node server.js |
| `docker run --blkio-weight 500 node:20 cat test.log` | false | true | node:20 / cat test.log |
| `docker run --blkio-weight=500 node:20 cat test.log` | false | true | node:20 / cat test.log |
| `docker pull node:20`, `docker logs test` | false | false | not run/exec |
| `docker run --rm --unknown=x node:20 npm test` | true | true | node:20 / npm test |

## Limits of this acceptance

- Host only: no physical or emulated device, no live model, no Android effect.
- `--tries` in `--parallel` still needs a clean checkout (TODO.md); each
  attempt sees HEAD plus the seed only.
- The Docker option list is a bounded list; a new option this parser does not
  know with a separate value is treated conservatively (`certain: false`), as
  designed.
- A04 acceptance alone does not pass A06; A06 still needs A05 accepted and one
  full matrix on one revision.
