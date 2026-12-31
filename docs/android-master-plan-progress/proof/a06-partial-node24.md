# A06 partial matrix at 957ba8d (Node 24 fast lane only)

Owner: Freebuff. Revision: `957ba8d76eeebd202320609c5db006033260e97b`.
This is **partial evidence for A06, not an A06 acceptance**. A06 still needs
A05 accepted by an independent reviewer and one clean matrix covering the
package, end-to-end, security and release lanes on the final revision.

Environment as logged by `tests/run-all.mjs`:
`machine: 2 core(s), 3584MB available, tier low → concurrency 1`.
Linux x86_64, Node v24.22.1, clean working tree at the commit above.

| Lane / command | Result | Exit |
|---|---|---:|
| Fast lane: `FORGE_SECURITY_MODE=off FORGE_FAST=1 node tests/run-all.mjs` | all 338 suite(s) passed, no suite failed or timed out | 0 |
| Security ON: `test-security` / `test-memory` / `test-memory-pipeline` / `test-plugins` / `test-toolintel` / `test-security-mode` | 246 / 14 / 39 / 24 / 175 / 14 passed, 0 failed | 0 |
| `node forge.js bench --json` | 83/83, score 100; capability 24/24, discipline 16/16, programme 43/43; speed skipped (no `perf-baseline.json`); regressions `[]` | 0 |
| `node agent-benchmark.js` | no live provider configured; exit 2 (the CI-accepted outcome) | 2 |

Not run here: Node 20 and Node 22 lanes, `tests/test-clean-room-package.mjs`,
`tests/e2e-forge.sh`, `build:single`, `forge perf`, any live provider, the
Android Gradle build and any device check. The full suite ran with
`FORGE_FAST=1`, which skips the two bash suites by design. No timing claim is
made: this 2-core host is not the A01/A06 baseline host.
