# Alfa Android · Master plan 1.0

**پلانی ئەلفا بۆ ئەندرۆید** لە [وەشانی سۆرانیی PDF](Alfa.pdf) دەست پێ بکە. بۆ گەڕان لە پاکێجەکانی کار و تاقیکردنەوەکان، [وەشانی HTML](Alfa.html) دابەزێنە و لە وێبگەڕ بیکەرەوە.

This directory contains a planning snapshot based on `af0fa8b`. The Android app and device acceptance results are still pending. The prototype goal is to import a local GGUF, use a Sorani prompt to create a static bookshop site, preview it offline and verify an exported ZIP.

- [Implementation handoff](START.md) and [38 work packages](spec/cards.md)
- [Mobile contract](spec/contracts.md), [integration map](spec/roadmap.md) and [CLI migration notes](spec/runtime.md)
- [Acceptance gates](spec/acceptance.md), [30 bilingual cases](spec/cases.json) and [dependency review](spec/sources.md)

## Clarification and user control

For the Android implementation, make the current goal, constraints and pending question visible. When a missing answer could change the target or cause an external effect, pause the affected action. Ask one concrete question in the user's language. Retain the answer against the current task and resume only the intended action. A clarification does not extend an access grant.

For example, [K09](spec/cases.json) supplies two files with the same name. Ask which one to open, offer both relative paths and a cancel option, and open neither until the user decides. On restart restore the question. If the selected file changed, revalidate before proceeding. Check K10–K14 for planning, pause, resume, cancel and denial. A question about publishing in K30 never authorizes a push.

### Additional Sorani regressions for A05, C01 and C02

The following checks cover gaps observed at `af0fa8b`. Keep them separate from the 30 paired evaluation cases.

- **Route the same request consistently.** In web Auto, `لە پڕۆژەکەدا فایلێک بە ناوی hello.txt دروست بکە.` selected chat while its English equivalent selected agent. Verify both select a file task, preserve the literal name, and still enforce the same authorization. Test a read-only question as a negative control.
- **Preserve separate decisions.** The current ASCII-only key normalization can reduce unrelated Sorani prompts to the same `governor-intent-` key. In an isolated fixture, answer the first question negatively and issue a different one. The second must remain unanswered. Bind replies to the project, task, goal revision and unique decision ID. Keep Unicode in any secondary lookup. Reject old replies, ambiguous matches and cancelled approvals. A skipped prompt never grants consent.
- **Carry the answer through replanning.** Run each case on the interactive CLI and each supported UI. Show the original question after restart, persist the exact answer, revalidate the target and apply it once. A response to an unrelated chat turn must leave the pending action untouched.

## Using the snapshot

Copy this directory outside the product checkout for a working ledger. From that copy run the following with Python 3.9 or newer.

```sh
python3 check.py
python3 test_plan.py
```

The initial eligible package is A01. The checker validates progress records and proof references. It does not execute product tests or certify an APK. Files under `evidence/` are historical probes and candidate patches. Review them before use. The repository copy of `SHA256SUMS` covers the plan assets including this index.
