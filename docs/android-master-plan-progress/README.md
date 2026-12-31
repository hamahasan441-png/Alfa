# Progress on the Android master plan

The plan in `../android-master-plan` stays as it was published. This folder is
the working copy of its ledger, with the evidence.

    python3 docs/android-master-plan/check.py docs/android-master-plan-progress/progress.json

- **A01** is ready for review. **A02 to A06** are implemented and tested, and
  recorded as BLOCKED because the ledger opens them only after A01 is accepted.
- Nothing is PASSED. That takes a reviewer other than the implementer.
- No phone was involved in any result here.

| Card | Evidence |
|---|---|
| A01 | [baseline](proof/a01-baseline.md) |
| A05 | [routing and limits](proof/a05-routing.md) |
| A02, A03, A04, A06 | [matrix](proof/a06-matrix.md) |
