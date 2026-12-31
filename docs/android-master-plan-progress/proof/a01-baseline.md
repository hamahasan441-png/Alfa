# A01: the starting point

| | |
|---|---|
| Commit | `7fc2bad` on `claude/pensive-goldberg-ugdacz` |
| Audit's commit | `af0fa8b`. The difference to `7fc2bad` is 27 documentation files and no code |
| Uncommitted files | none. The runs used fresh clones |
| Host | Ubuntu 24.04.5 LTS, Linux 6.18.44, x86_64 container, 4 cores, 15 GiB memory |
| Node | 20.20.2, 22.24.0 and 24.24.0 |
| Command | `node tests/run-all.mjs`, four suites at a time; `FORGE_FAST=1` for the fast lane |
| Offline | no local language model and no live provider. The suites use scripted providers on localhost |
| Java / Gradle | Java 21, Gradle in `/opt/gradle` |
| Android SDK, adb, phone | none. Nothing in this record is a device result |
| Browser | Chromium for the Node 22 run, none for 20 and 24 |

## Results before any change

| Node | Passed | Failed | Lane |
|---|---|---|---|
| 20 | 339 | 0 | fast lane |
| 22 | 340 | `hardening`, `v97` | full suite |
| 24 | 338 | `controller-convergence` | fast lane |

The fast lane leaves out `e2e`, `cleanroom` and `cleanroom-pkg`; the full
suite on Node 22 ran them.

Per-suite results: `a01-baseline-node20.txt`, `-node22.txt`, `-node24.txt`.

- `hardening` (1 check): caused by this measurement, which put HOME under `/tmp`. With an ordinary HOME it is 162/162.
- `v97`: a browser it opened was never closed, so it ran until its timeout. A02.
- `controller-convergence`: a green `node --test` run printed with the spec reporter was read as a failure, so a finished task went into repair. A02.

## Against the plan's historical audit

The audit lists three failing suites, 80 of 82 benchmark cases, and five probe
results (`evidence/measure.json`, `spec/runtime.md`).

| Audit | Here | Why |
|---|---|---|
| `v97` | same | same defect |
| `controller-convergence` | on Node 24 only | the reporter's output format differs between Node versions |
| `audit-recovery` | passed on 20, 22 and 24 | not reproduced. The plan points at an exited worker that nobody reaps; whether that happens depends on the host's init process. Reproduced by the reviewer with `unshare -p`, where process 1 never reaps: 60 of 62 on the baseline, 62 of 62 after A03 |
| benchmark 80 of 82 | 81 of 82 | `docker-unknown-option-check` is open in both. `boot-budget` (120 ms) passed here and is a stopwatch: it depends on the machine and its load |
| `ℹ fail 0` read as a failure | same | `a01-probes.json`. A02 |
| audit-to-PDF request: Sorani SMALL, English MEDIUM | same | `a01-probes.json`. A05 |
| a timed-out attempt with a passing check counts as passed | same | the A04 tests fail on the baseline, `a02-a04-before-after.txt` |
| `--memory-reservation` hides a test command | same | the benchmark's example at the time. A04 |

`a01-probes.json` is the output of the plan's own `evidence/probes.mjs` on `7fc2bad`.

## Risks

Blocking: no phone, so B05 and C05 onward cannot pass.
Optional: the candidate patches in the plan's `evidence/` were read as input and not applied as they are.

## Amended

The first independent review (`review1-a01-a04.md`) found this record incomplete.
The exact versions, the benchmark, the probes, the skipped suites and the
`unshare` reproduction were added on 2026-12-31. The benchmark and the probes
were run then, on a clean clone of `7fc2bad`; the per-suite results are the
original ones.
