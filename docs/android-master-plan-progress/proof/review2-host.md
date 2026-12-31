# Second review of A02 and A03

Codex reviewed the Claude Code changes at fe0f0d5, integrated through 49fa57b.
The relevant implementation files and tests were unchanged between those commits.
Linux x86_64, Node 24.22.3. Fresh FORGE_HOME per suite. No live model.
First run from tests with a 130 s external limit and normal discovery, then
from the repository root with FORGE_BROWSER=0, for example

    FORGE_HOME=$(mktemp -d) FORGE_BROWSER=0 timeout 155 node tests/test-process-owner.mjs

The second run used up to three suites at a time. Elapsed seconds are host observations.

| Suite | Passed | Exit | Seconds |
|---|---:|---:|---:|
| controller-convergence | 55 | 0 | 13.83 |
| v97 | 109 | 0 | 7.91 |
| process-owner | 46 | 0 | 25.18 |
| audit-recovery | 62 | 0 | 12.69 |
| taskqueue | 15 | 0 | 0.96 |
| queue-parallel | 12 | 0 | 1.92 |

## A02 decision

ACCEPT for the host scope. v97 also returned naturally with browser discovery
on (109/109). I checked the finally block closes the same context. In an
additional 4.43 s Node probe, detectBrowser selected /usr/bin/chromium, and
runBrowser(ctx, {action: "errors"}) returned a CDP session three times.
The consumer finished, threw, or rejected on a 5 ms timer after acquisition.
In all three cases finally awaited closeBrowserSession(ctx), ctx._browser
was null and the process exited 0 without forced termination. This tests
consumer timeout after launch, not a hung Chromium launch.

Independent evaluateVerification("node --test", line, {exitCode: 0}) probes

| line | passed |
|---|---|
| ✔ works ℹ fail 0 | true |
| ✓ adds FAIL subtracts: Error: expected 1, got 3 | false |
| ✓ adds Segmentation fault | false |
| ok 1 - worked not ok 2 - failed | false |

The first review's collapsed failure is rejected. The suite also rejects
unobserved and bad exit codes, cancellation and nonzero fail counts.

## A03 decision

ACCEPT for queue, run recovery and owned group timeouts. I checked the new
unknown-owner test against the first rejection. A live unrelated PID without
a birth mark leaves the item RUNNING and supplies release instructions.
Retry, remove and run start nothing. Explicit release frees the claim without
signalling the unrelated process. Verified owners cannot be released.
Tests also covered a killed runner with a live worker, late worker, zombie,
retry and scheduler races. A hanging suite failed on timeout, its sibling
passed, and the test observed no remaining child of the hanging suite.

Scope stays limited to owned groups. A process that creates a separate session
and unrelated legacy PID-only locks remain outside this acceptance. Neither
decision establishes Android process ownership or device behavior.
