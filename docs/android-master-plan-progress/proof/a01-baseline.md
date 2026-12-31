# A01: the starting point

| | |
|---|---|
| Commit | `7fc2bad` on `claude/pensive-goldberg-ugdacz` |
| Host | Linux container, 4 cores, 15 GiB memory |
| Node | 22.24.0 (default), plus 20 and 24 from npm |
| Java / Gradle | Java 21, Gradle in `/opt/gradle` |
| Android SDK, adb, phone | none. Nothing in this record is a device result |
| Browser | Chromium for the Node 22 run, none for 20 and 24 |

## Results before any change

| Node | Passed | Failed | Lane |
|---|---|---|---|
| 20 | 339 | 0 | fast lane |
| 22 | 340 | `hardening`, `v97` | full suite |
| 24 | 338 | `controller-convergence` | fast lane |

Per-suite results: `a01-baseline-node20.txt`, `-node22.txt`, `-node24.txt`.

- `hardening` (1 check): caused by this measurement, which put HOME under `/tmp`. With an ordinary HOME it is 162/162.
- `v97`: a browser it opened was never closed, so it ran until its timeout. A02.
- `controller-convergence`: a green `node --test` run printed with the spec reporter was read as a failure, so a finished task went into repair. A02.

## Against the plan's historical audit

The audit lists three failures: `audit-recovery`, `controller-convergence`, `v97`.

| Audit | Here | Why |
|---|---|---|
| `v97` | same | same defect |
| `controller-convergence` | on Node 24 only | the reporter's output format differs between Node versions |
| `audit-recovery` | passed on 20, 22 and 24 | not reproduced. The plan points at an exited worker that nobody reaps; whether that happens depends on the host's init process. A03 covers the case with its own fixtures instead of relying on the host |

## Risks

Blocking: no phone, so B05 and C05 onward cannot pass. No independent reviewer yet, so nothing can be recorded as PASSED.
Optional: the candidate patches in the plan's `evidence/` were read as input and not applied as they are.
