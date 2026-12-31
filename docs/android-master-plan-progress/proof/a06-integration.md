# A06 host follow-up

Revision 3b86147, Linux x86_64, Node 24.22.3. Status BLOCKED pending
independent A04 and A05 review and the final one-revision matrix.

## Integration and corrections

The initial 82-case bench completed 82/82 after recognizing Docker I/O
flags. The enlarged 83-case run follows below. Do not mix the denominators.

    FORGE_FAST=1 FORGE_TEST_CONCURRENCY=4 npm test

Requested concurrency four, effective three. This run overlapped Android
builds and ongoing edits. Exit 1, 569.04 seconds. There were 341 passing
suites of 343. Both failures were investigated and rerun from tests/ with
temporary FORGE_HOME. No threshold or assertion was relaxed.

* v89 exceeded two timing budgets under load. 200 traversals took 1227 ms
  against 1000 ms, boot took 794 ms against 400 ms. After the integrated
  run, node test-v89.mjs passed 33/33 in 1.37 s with exit 0. Respective
  timings were 163 ms and 128 ms.
* benchsuite requires at least one reproducible open programme case. The
  old Docker fixture now passes, leaving timing as the only possible miss.
  Reproduced the separate K09 ambiguity from the plan in both languages.
  Added an exercised router benchmark with explicit-path controls and kept
  the original Docker command and ID unchanged. node test-benchsuite.mjs
  passed 50/50 in 147.65 s, exit 0, including the open-case guard. This
  confirms the benchmark exposes the gap. It does not resolve K09.

The full run began before the question prompt, filename and benchmark
edits were final. See a04-a05-host.md for focused reruns. There has been
no single green run of the complete revised tree.

## Final checks

    node forge.js bench --json
    (cd tests && node test-clean-room-package.mjs)

Benchmark exit 0 in 28.75 seconds, 82/83, no guard regressions. Capability
24/24, discipline 16/16, programme 42/43. Boot 107 ms on this run. No
speed baseline file. No live provider. The sole open case was K09. With
inbox/notes.txt and archive/notes.txt known, the router proposes read_file
for the bare name in both languages instead of asking the person to choose.
No tool executed in this fixture. Explicit inbox/notes.txt selected the
correct path. Future work must also bind the reply to its task, check
target identity again and handle cancellation and restart.

Clean package install 30/30, exit 0 in 6.15 seconds. An earlier invocation
from the repository root failed because that suite resolves its parent as
the package directory. The correct invocation above was repeated.

Additional host checks with scripted providers and isolated homes

| node tests/test-...mjs | Passed | Exit | Seconds |
|---|---:|---:|---:|
| providers | 59 | 0 | 0.48 |
| provider-honesty | 23 | 0 | 8.60 |
| model-scope | 60 | 0 | 29.70 |

The model-scope fixture also demonstrated that a bare npm test loading the
changed code can complete while an unrelated green suite cannot. No user
provider settings were changed or live model benchmark run. The two shell
suites, full release matrix and physical Android checks are outside these
results. Retain the earlier evidence for its own revision only.
