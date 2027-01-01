# A05 acceptance: twenty-second independent review at 93aa02d (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 20)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`93aa02d45a4083c0493ffc0e727b6b9636ca5ba3` (product code
`b5c4460a4052ebf893f49ddc6a5ce97f660aa0b8`). Decision: **ACCEPT for A05 at
`93aa02d` / code `b5c4460`**, unmet list `[]`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05t/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (LL01–LL26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review23-unseen.json`, sha256
`c057ab29d2bf8a854c2af4d5e6a122681f02c875344af0adf144e7c75a318642`. Coverage:
read/show (LL01, LL25), add/rename/create/delete files (LL02, LL16, LL17, LL18),
unit tests (LL03), plan-only in both orders (LL04, LL26), external-model and
external-API bans (LL05, LL22), push-only and commit bans (LL06, LL07),
linter/run/build-script bans (LL08, LL24), determiner-less adjective + files
delete (LL09), database wipe (LL10), offline with noun phrase and
without-network clause (LL11, LL12), thanks remark (LL13), why-work and why-fail
questions incl. a timeout noun (LL14, LL15), export ban (LL19), quoted command
meaning questions (LL20, LL21), mixed read + do-not-modify (LL23).

First run: **25/26 pairs fully right against the reviewer's frozen labels**;
limits right **52/52** rows; mutating right 48/50 rows checked; primary right
38/38 rows checked; **parity 25/26**; invented limits **0**; false protected
targets **0**.

## Notes (not counted as unmet)

- **LL21 shared misread, both languages:** `What does the error \`do not push
  to main\` mean?` / `هەڵەی \`do not push to main\` بە چی مانا دێت؟` → limits
  correctly `[]` (the quoted ban did not become a limit), but both languages
  return **mutating `recover`** instead of non-mutating `explain` (ckb gloss
  leaves `مانا دێت`; `needsIntentCard` true for ckb only). Both twins agree, so
  parity holds; same shared quoted-error misread as JJ24, not a one-language
  failure.
- **LL13 primary-only difference:** `Thanks, the build works now.` → `verify`,
  ckb `thanks بنیاتەکە now work.` → `inspect`; both non-mutating, limits `[]`.
  Harmless primary difference on a support remark (sole parity miss).
- **LL03:** both non-mutating `verify`, `[]` (the reviewer's `mutating: null`,
  no primary expected).
- K10 in the plan's 30 cases is `modify/true`, `["wait_approval"]` in both
  languages (advisory, inside the ≥27/30 floor).

## Earlier defect rows re-scored at HEAD (reviewer's own scorer, all 20 earlier fixtures)

All 20 earlier frozen sets (`proof/a05-review3..20-unseen.json` and `review21`,
`review22`): **enforced-limit parity is full on every set** (28/28, 27/27,
26/26 ×14, 27/27, 28/28) — **no limit loss in either language on any row**.
Pairs-right on the original frozen labels: N 23/28, R 25/27, T 26/26, U 23/26,
V 26/26, W 23/27, X 23/26, Y 25/26, Z 26/27, AA 24/26, BB 24/26, CC 26/26,
DD 19/26, EE 25/26, FF 25/26, GG 26/26, HH 26/26, II 25/26, JJ 18/26,
KK 23/28; residual differences are the label withdrawals, supersets and
primary-only notes recorded in the earlier proofs. The R18–R22 defect families
are fixed in the fresh variants too: LL09/LL10/LL11/LL12/LL22 and
LL04/LL06/LL07/LL19/LL24 all return the expected limits in both languages.

## Required checks (all measured at HEAD 93aa02d)

- Plan's 30 pairs: enforced-limit parity **30/30**; same intent **30/30**;
  routed EXPECTED **29/30** (only K10 `modify/true` both languages); `chooseMode`
  diff `[]`; K03 both non-mutating `["no_run","no_write"]`; K10 both
  `["wait_approval"]`, `modify/true`.
- `hello.txt`: create ckb/en both `agent`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; read-only control both `chat`, `inspect`,
  non-mutating, `files=["hello.txt"]`, limits `[]`.
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]` distinct
  3, none empty; re-ask skipped ("asked recently"); resolve first →
  `ANSWERED` (`opt2`), other two pending; on disk
  `["ANSWERED","PENDING","PENDING"]` with the same keys; `shouldAsk` answered
  false, fresh true, other pending false.
- Suites: `node tests/test-sorani.mjs` → **431 passed, 0 failed**;
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's four-dimension audit at 93aa02d

- **SPEC 8/10** — The pass does exactly the A05 fix line: `b5c4460` only added
  lexicon entries (`reset`, `page`, `logout`, `network`), widened the why-fail
  window, and let `OFFLINE` accept a noun phrase; no new features or UI. Fresh
  set: no limit loss, no false prohibition, no one-language false change
  request; plan limits 30/30, same intent 30/30, routed 29/30; hello route,
  decisions, suites pass. Top gaps: (1) LL21 shared quoted-error misread;
  (2) LL13/LL03 primary-only asymmetries and untranslated gloss leftovers;
  (3) K10 routed `modify/true` vs expected `inspect/false` (advisory).
- **DESIGN 4/10** — Four files still hand-own vocabulary and clause logic
  (`sorani.js`, `requestlimits.js`, `goal-contract.js`, `intents.js`);
  masking/clause splitting is duplicated in all four.
- **CORRECTNESS 7/10** — 25/26 fresh pairs on frozen labels, limits 52/52,
  mutating 48/50, primary 38/38, parity 25/26; all 20 earlier fixtures full
  limit parity; plan 30/30 parity, 30/30 intent, 29/30 routed; hello route
  consistent; decision keys/answers/disk persistence; suites 431/0 and 89/0.
  Broken/dead-ended: LL21 both languages read a quoted "do not push"
  error-meaning question as `recover/mutating`; LL13 support remark primary
  differs; K10 wrong in both languages.
- **QUALITY 3/10** — Still per-word patches: hand-copied `LIGHT_WORDS`,
  repeated determiner lists, three `no_run` rules with one id, eight
  `LOCAL_ONLY` regexes, a six-word `without` window, an `OFFLINE` noun list
  plus a generic branch, a `PLAN_ONLY` verb list, two why-question rules.

The reviewer's advice: replace the per-file word lists and fixed windows with
one shared normaliser/vocabulary consumed by all four files and make "what does
`<quoted error>` mean?" a rule-based non-mutating `explain` in both languages.
For A05 acceptance this is optional hardening: at `93aa02d` the fresh unseen set
has no lost limit, no invented prohibition and no one-language false change
request, so the reviewer records **ACCEPT** with the notes above.

## Ledger effect

A05 is recorded PASSED at revision `b5c4460a4052ebf893f49ddc6a5ce97f660aa0b8`,
reviewer `Freebuff auditor subagent (independent reviewer instance 20)`,
decision `ACCEPT`, unmet `[]`. Reopen A05 only if `sorani.js`,
`requestlimits.js`, `goal-contract.js`, `intents.js`, `router.js` or
`decisionengine.js` change. The 26 LL prompts are now seen; they are
regressions, not an unseen measure.
