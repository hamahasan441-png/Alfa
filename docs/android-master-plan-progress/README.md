# Progress on the Android master plan

This folder holds the working ledger and proof for the [ALFA INFINITY PRIME plan](../android-master-plan/).
[Resume from the existing work](../android-master-plan/START.md). The 1.0 ledger schema and card IDs remain valid under plan 2.0.

    python3 docs/android-master-plan/check.py docs/android-master-plan-progress/progress.json

- A01 to A03 passed the host review. A04 and A05 await independent review of the revised implementation. A06 awaits those decisions and a fresh integrated matrix.
- B01 has a private debug APK. Device testing and independent review are pending. See the [pilot build and device instructions](../../android/README.md).
- No phone or live model was involved in this follow-up.

| Card | Evidence |
|---|---|
| A01 | [baseline](proof/a01-baseline.md) |
| A05 | [routing and limits](proof/a05-routing.md) |
| A02, A03, A04 | [before and after](proof/a02-a04-before-after.txt), [matrix](proof/a06-matrix.md) |
| A06 | [matrix](proof/a06-matrix.md) |
| Reviews | [A01 to A04](proof/review1-a01-a04.md), [A05](proof/review1-a05.md) |


## Follow-up evidence after PR 161

- [A01 baseline reconciliation](proof/review2-baseline.md)
- [A02 and A03 independent host checks](proof/review2-host.md)
- [A04 and A05 changes and controls](proof/a04-a05-host.md)
- [A06 suite failures, reruns and open K09 benchmark](proof/a06-integration.md)
- [B01 build, hashes and outstanding device gate](proof/b01-host.md)

- [K09 routing, executor gate and benchmark follow-up](proof/k09-routing-followup.md)

- [CI queue/MCP race corrections and Android build workflow](proof/ci-races-and-android-workflow.md)
- [B01 private documents and unresolved device checks](proof/b01-documents.md)
- [B01 format matrix and byte-for-byte export checks](proof/b01-text-formats.md)
- [B01 project isolation and ZIP round trips](proof/b01-projects.md)
