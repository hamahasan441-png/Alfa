# Work item and profile

- Card / owner / reviewer / timestamp / exact product revision
- Approved scope / deliberate exclusions / dependent pass records
- Inputs and decision record / candidate considered / rationale / remaining assumptions
- Target hardware, OS, SDK, runtime, model and artifact digests where applicable
- Original acceptance criterion and observable negative example
- Commands, exit codes, timings, skips, logs, proof paths relative to ledger and SHA-256
- Actual result for each requested behavior including contradictions and unavailable capabilities
- Changed files, privacy/cost impact, compatibility and migration impact
- Rollback exercised, retained data and last known good state
- Status, gaps, independent reviewer outcome, exact next test or safe action

For each proof item in progress.json use an object shaped like
`{"path":"runs/A01/baseline.md","sha256":"<64 lowercase hex characters>"}`.
Keep the evidence immutable. The review should verify its contents against the source and card, not merely its hash.
