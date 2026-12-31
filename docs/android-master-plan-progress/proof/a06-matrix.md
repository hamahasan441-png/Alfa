# A06: one commit, every lane

Commit `24f0a90`, fresh clones, same host as A01, suites four at a time.

| Lane | Result |
|---|---|
| Fast lane, Node 20 | 342 of 342 |
| Fast lane, Node 22 | 342 of 342 |
| Fast lane, Node 24 | 342 of 342 |
| Clean-room package (pack, install into an empty tree) | 30 of 30 |
| End-to-end CLI with a mock provider | 256 of 256 |
| Security suites with security ON (5) | all passed |
| Production security contract | passed |
| `forge.js bench` | exit 0; one known-open programme case, `docker-unknown-option-check` |
| Single-file build check | passed |
| `agent-benchmark.js` | NOT RUN: no live provider is configured |

Suites marked "left processes running; ended" passed, and the runner then ended
a child they had left behind.

## Start-up time, kept apart from the functional results

`forge version`, 20 runs per cell, old and new alternating, machine idle.

| Node | `7fc2bad` median | `06df041` median |
|---|---|---|
| 20 | 150 ms | 146 ms |
| 22 | 71 ms | 71 ms |
| 24 | 81 ms | 80 ms |

One earlier run on Node 20 missed the 400 ms boot budget (420 ms) while four
suites shared the machine. It did not repeat.

## Open

- GitHub's runner uses Ubuntu 26.04, where a renamed copy of `sleep` does not
  run. That broke one fixture in `test-process-owner.mjs`; the commit after
  `24f0a90` replaces the fixture and changes no product code.
- A bare `npm test` counts as a regression test and does not satisfy the
  orchestrator's request for a focused test. `--auto` can therefore end WAITING
  on a finished medium-risk change. This was so before and is unchanged.
