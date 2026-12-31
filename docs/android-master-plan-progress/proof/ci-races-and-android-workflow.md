# CI race corrections and repeatable Android host build

Owner Codex. Implementation revision 5d52894. Follow-up PR builds on #162.
No device acceptance or independent review is claimed here.

## Observed failure

Forge CI pull_request run 52985205025 on b9024d7 failed the test job.
The security, production-security and package/end-to-end jobs passed.

* queue-parallel passed 11 checks but missed the assertion that three writers
  overlapped. Each writer slept for only 60 ms while the next worktree was
  being created. Slower Git setup makes that observation inconclusive.
* mcp-reconnect passed 48 checks but checked for session_renewed after only
  observing the new session ID and an open stream. Initialization still had
  its initialized notification to complete.

The queue test now uses a shared barrier with a 5 s deadline. All three
writers must enter before any can write. A serial scheduler fails the barrier.
All worktree, content, merge and cleanup assertions remain.

The MCP fixture now holds the initialized notification response. It first
observes the new session and stream, verifies renewal is still unannounced,
then releases the response and waits for session_renewed. It requires exactly
one renewal event and retains the actual call on the new session. No transport
or queue implementation change was needed for these failures.

## Local checks

Linux x86_64. Run from the repository root with isolated fixture projects.

| Test | Node 24.22.3 | Node 20.20.2 |
|---|---|---|
| node tests/test-queue-parallel.mjs | 12 passed, exit 0 | Three consecutive runs, 12 passed each, exit 0 |
| node tests/test-mcp-reconnect.mjs | 53 passed, exit 0 | Three consecutive runs, 53 passed each, exit 0 |

## Android automation

.github/workflows/android-pilot.yml uses JDK 21, API 35 and Build Tools
35.0.0. It resolves verified dependencies, builds app and instrumentation
APKs and runs unit tests and lint. It then cleans outputs and repeats in
Gradle offline mode, compares the runtime inventory and checks permissions,
certificates and 16 KB alignment. APKs and reports are retained as an Actions
artifact for seven days. No release signing key is supplied.

The workflow compiles instrumentation tests and does not execute them on a
phone. B01 remains blocked on the device checks in android/README.md. Actions
results belong to the exact run revision and should be checked on the new PR.
