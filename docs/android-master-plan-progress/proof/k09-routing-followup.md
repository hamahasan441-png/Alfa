# Duplicate filename routing and benchmark follow-up

Implementation revision 7a691f3, owner Codex. This is a partial K09 increment
for the host CLI and requires independent review. It does not close C01 or C02.

When discovery knows inbox/notes.txt and archive/notes.txt, a request to read
notes.txt now returns a clarification with both exact paths and no active tool
step. The question uses Sorani for a Sorani task. Explicit inbox/notes.txt and
./notes.txt remain explicit. Repeated reports of one path do not create an
ambiguity. With no discovered candidates, ordinary routing remains available.

The tool intelligence gate also checks discovered basenames before read_file
and read_image. A fixture records discovery, tries the ambiguous read, checks
that the executor receives no read, then submits an explicit path. The question
and both choices appear in the blocked result. The ordinary task model receives
that result through the existing pipeline.

This increment does not bind a subsequent explicit path to a particular user
answer. Persistent questions, stale replies, task revisions, cancellation and
restart still require the C01/C02 decision lifecycle. Discovery is bounded by
the existing history window. Tools outside this gate and undiscovered duplicate
paths require separate coverage.

## Benchmark accounting

The existing K09 benchmark now passes for both languages. Its original inputs
and explicit-path controls were retained. No replacement failing case was added.
Previously the benchmark tests required some actual product feature to remain
broken and the score to stay below 100. This made a completed implementation
fail CI. The scorer now has a pure summarizeSuite function used by runSuite.
Deterministic fixtures verify all-green results, programme failures, failures
in each guard lane and skipped lanes. The live programme run must account for
every fixture and every unresolved result. Completed cases stay in the suite.
Timing thresholds and all product acceptance assertions remain unchanged.

## Checks

Linux x86_64, Node 24.22.3. Commands ran from the repository root with separate
temporary FORGE_HOME directories, except v29 and route ran from tests/.

| Command | Passed | Failed |
|---|---:|---:|
| node tests/test-router.mjs | 144 | 0 |
| node tests/test-toolintel.mjs | 175 | 0 |
| node tests/test-benchsuite.mjs | 68 | 0 |
| node tests/test-route.mjs | 31 | 0 |
| node tests/test-v29.mjs | 64 | 0 |

No Android code changed in this increment. APK evidence remains tied to the
previous binary. No live provider or device was used.

Final node forge.js bench --json returned exit 0 with 83/83 passed and 0 unresolved programme cases. Guard regressions []. This measures the registered host cases. It does not certify the full product.

The Sorani regression suite also passed 118/118 after this change.
