# A06: one commit, every lane

Commit `fe0f0d5`, fresh clones, same host as A01, suites four at a time.

| Lane | Result |
|---|---|
| Fast lane, Node 20 | 343 of 343 |
| Fast lane, Node 22 | 343 of 343 |
| Fast lane, Node 24 | 343 of 343 |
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

| Node | `7fc2bad` median | `fe0f0d5` median |
|---|---|---|
| 20.20.2 | 100 ms | 103 ms |
| 22.24.0 | 50 ms | 53 ms |
| 24.24.0 | 59 ms | 59 ms |

## Open

- `docker-unknown-option-check`: after a `docker run` option it does not know,
  the CLI does not recognize the test command. The list of options is a list.
- `memory.js`, `securefs.js`, `worktree.js` and `runtimesession.js` still judge
  a lock's owner by its process number alone.
- A child that calls `setsid` leaves the group that a timeout ends.
- In `--tries`, an old or empty file with the requested name counts as delivered.
