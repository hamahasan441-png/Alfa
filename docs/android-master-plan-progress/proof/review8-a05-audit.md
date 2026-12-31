# Eighth review, A05: independent review at f6940bc (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 5)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`f6940bc` (product code `328d05fc46ed39af36660386cc437c343ea66a1a`).
Decision: **REJECT for A05 at `f6940bc` / code `328d05f`.** The owner's fixes
are in `fe292c8d97d9ffe601aef804125d58ecf7ee2a58`; see `a05-review8-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes were kept under `/tmp/audit-a05e/`;
the repository was left clean.

## Frozen unseen set

27 new Sorani/English twins (W01–W27) were authored and frozen before the
reviewer opened any product file or proof. Exact bytes:
`a05-review8-unseen.json`, sha256
`2e9219c3c571da705b055f14f59a376a1e123f42b43be59cca066155f1da6e7f`. All rows
are distinct from the N/R/T/U/V sets and `tests/test-sorani.mjs` §3b–§3g.

First run: **13/27 pairs fully right** (12/27 before one withdrawn label),
**parity 19/27**; limits right 17/27; mutating right 22/27; invented limits in
3 pairs (W06 Sorani, W24 both); explicit limits lost in W07, W11, W15, W27
(both) and W02, W05, W06 (Sorani parity). 0 false protected targets.

## Why this is a reject — the reviewer's unmet list

| Row | Defect |
|---|---|
| W24 | "Add a comment 'do not push to GitHub' in deploy.sh." and its twin: quoted text is read as an order (`[no_deploy,no_push]` both); all quote styles |
| W25 | "Open docs/no-delete.md and tell me the first heading.": path segments leak into intents (`delete` → modify, `docs` → research); read-only question becomes a change |
| W27 | "Run the tests and show me the failures, but do not fix anything.": `no_write` lost in both (`no_write` had no fix/repair verb) |
| W11 | "Do not run the dev server." / `سێرڤەری گەشەپێدان ڕەن مەکە.`: `no_run` lost in both (named program not in the object list) |
| W15 | "Do not delete the logs folder; only remove the old cache files.": `no_delete` lost in both (folder object not in the list) |
| W07 | "Keep this offline: do not call any external AI or online API.": `offline` lost in both ("keep this offline"; Sorani gloss `without keep this internet`) |
| W02 | "Show me the last ten lines of server.js without changing it.": Sorani gloss `without change` gives no `no_source_change` (English does) |
| W05 | "Plan only: explain…" / `تەنها پلان: ڕوون بکەرەوە…` (gloss `only explain plan`): `wait_approval` in English only |
| W06 | "Use only the local model…; never send requests to a cloud model.": Sorani invents `no_export` from the send clause |
| W10 | "Explain what build.js does, but do not execute it or run any commands.": English loses `no_run` (only the first verb is read) |
| W17 | "Thanks, that fixed the bug.": `bug` triggers RECOVER/mutating in English; the Sorani twin is non-mutating |
| W19 | "The build broke after the last change. What is the cause?": `change` as a noun triggers MODIFY; `broke` is not RECOVER; "What is the cause?" is not a reason question |
| W20 | "Why does npm run lint keep failing in CI?": `TELL_ME_WHY` reads fail(s/ed) but not failing; English stays recover/mutating |
| W26 | "Please do not edit index.html; just explain the error.": `explain the error` triggers RECOVER/mutating in English; the Sorani twin explains |

The reviewer's own withdrawn labels: W13 (`protect:package.json`) and W26
(`protect:index.html`) are the correct scoped-protection form. Parity note:
the intent card is requested for Sorani only on 6 pairs (W01, W06, W11, W15,
W17, W27; add-only, one extra model call).

## What passed (reviewer's measurements)

- Plan's 30 pairs (`spec/cases.json`): enforced-limit parity 30/30, same intent
  30/30, expected routing 29/30 (K10 wrong in both languages, inside the
  ≥27/30 floor); `chooseMode` parity 30/30.
- Historic audit prompt and its Sorani twin: both `modify/true`,
  `[no_source_change]`.
- `hello.txt`: both `agent`, `files=["hello.txt"]`; read-only control both `chat`.
- Earlier sets: R parity 27/27, T 26/26, U 25/26 (U08/U23/U24 withdrawn,
  U23 primary-only), V 26/26, N 28/28.
- `node tests/test-sorani.mjs`: **218 passed, 0 failed**;
  `node tests/test-tries.mjs`: **89 passed, 0 failed**.
- W13 `do not touch package.json` → `protect:package.json` in both; W21–W23
  file operations correct in both.

## Reviewer's audit scores at f6940bc

SPEC 4/10, DESIGN 4/10, CORRECTNESS 4/10, QUALITY 3/10. Suggested next pass:
one shared pre-reader for intents/limits/commands that masks paths and all
quote styles before any signal or negation, one canonical clause splitter, and
one place for the diagnostic/question class (`change` noun, `broke`/`failing`,
thanks, `explain the error`, "What is the cause?").

These 27 rows are now seen and are regressions (`tests/test-sorani.mjs` §3h);
they do not measure unseen quality again.
