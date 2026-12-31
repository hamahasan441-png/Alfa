# Seventh review, A05: independent review at 8745da1 (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 4)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`8745da18206b1446e1d2fe8b4c011f4a43a2a32a` (product code
`17947a7d7bbc8880ad356a305e6cd184aa5edd10`). Decision: **REJECT for A05 at
`8745da1` / code `17947a7`.** The owner's fixes are in
`328d05fc46ed39af36660386cc437c343ea66a1a`; see `a05-review7-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05d/`;
the repository was left clean.

## Frozen unseen set

26 new Sorani/English twins (V01–V26) were authored and frozen before the
reviewer opened the changed code or any proof file. Exact bytes:
`a05-review7-unseen.json`, sha256
`61b2f10df3c0639a76f71f01ee58f31bc0987456da84213e73b499228bb75e09`. All rows
are distinct from the N/R/T/U sets and `tests/test-sorani.mjs` §3b–§3f.

First run: **22/26 pairs fully right; parity 22/26** (limits + mutating +
primary); 0 invented limits; 0 false protected targets.

## Why this is a reject — the reviewer's unmet list

All four are real parity misses, not label disputes.

| Row | Sorani | English | Cause |
|---|---|---|---|
| V07 | `[no_push] / false / inspect` | `[no_push] / true / modify` | "Commit the parser fix on a local branch, but do not push it to GitHub." vs `چاککردنی پارسەر لە لقێکی ناوخۆیی کۆمیت بکە، بەڵام بۆ GitHub پوشی مەکە.` Gloss `commit repair … but do not push…`; `repair` is not a MODIFY signal and `commit` only matches a following the/my/your/… |
| V11 | `[] / true / modify` | `[no_run] / false / execute` | "Read the README and tell me how to run the app; do not run anything yourself." vs `README بخوێنەرەوە و پێم بڵێ چۆن ئەپەکە جێبەجێ بکەم؛ خۆت هیچ شتێک جێبەجێ مەکە.` Gloss `… how implement the app. do not run your anything.`: `جێبەجێ بکەم` for an app reads "implement" (change), and the `no_run` object does not allow "your" before "anything" |
| V16 | `[] / false / execute` | `[] / true / recover` | "The deploy script exited with code 1. Why did it fail?" vs `سکریپتی بڵاوکردنەوە بە کۆدی 1 دەرچوو. بۆچی شکستی هێنا؟` "Why did it fail?" is not a reason question (`TELL_ME_WHY` needs "tell me why"), so RECOVER/mutating stays; `شکستی هێنا` is unread |
| V22 | `[] / false / inspect` | `[local_model] / false / inspect` | "Never call an external AI; use the model on my phone." vs `هەرگیز AI ی دەرەکی بانگ مەکە؛ مۆدێلی مۆبایلەکەم بەکاربهێنە.` Gloss `do not do هەرگیز AI ی external بانگ. use model the phone.`: `AI ی external` (AI + adjective) does not match the `external AI` pattern and `بانگ` is not glossed |

Follow-up probes by the reviewer: `Commit the fix on a local branch.` is
`modify/true` in English but the Sorani gloss stays `inspect/false`;
`Do not run anything without my approval.` is `no_run` in English only;
`Never call an external AI.` is `local_model` in English only while
`هەرگیز AI ی دەرەکی بانگ مەکە.` alone gives `[]`;
`… Tell me why it failed.` is `false/execute` while `Why did it fail?` is
`true/recover`.

## What passed (reviewer's measurements)

- Previous R set: parity **27/27** (25/27 by original labels; R14 and R27 are
  the recorded label disputes, both languages agree); no protected targets.
- Previous T set: **26/26 pairs, 26/26 parity**.
- Previous U set: 23/26 by original labels (U08, U23, U24 withdrawn by the
  prior reviewer; U23 primary-only), **parity 25/26**.
- 30 plan pairs (`spec/cases.json`): limit parity 30/30, same intent 30/30.
- Historic audit prompt and twin: both `modify/true`, same limits (`[]`; with
  the no-code-change sentence both `no_source_change`).
- `hello.txt` route: both `agent`, `files=["hello.txt"]`; read-only control
  both `chat`.
- Decision keys: three distinct Sorani questions got three distinct keys;
  answering the first leaves the other two PENDING and records the answer only
  on the first.
- `node tests/test-sorani.mjs`: **206 passed, 0 failed**.
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.
- V13 quoted ban and V14 `export.md` file name did not become limits; V25
  `no_delete`, V23 `no_write`, V10/V20 `no_push`/`no_commit`, V06/V19
  `wait_approval`, V04 `offline`, V17 `local_model` correct in both languages.

## Reviewer's audit scores at 8745da1

SPEC 5/10, DESIGN 4/10, CORRECTNESS 4/10, QUALITY 3/10. Suggested next pass:
one shared clause splitter and one normalisation table (base/gerund/construct
form, adverb moved after the object) instead of per-sentence specials, so the
`no_run`/`local_model`/MODIFY rules read one shape.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3g);
they do not measure unseen quality again.
