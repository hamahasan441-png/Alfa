# Twenty-second review, A05: independent review at a3e13fd (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 19)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`a3e13fd92c566ddf478352d1c7017e831ed2090a` (product code
`facca19542352bcc1807dc69d5848cb10e7e159f`). Decision: **REJECT for A05 at
`a3e13fd` / code `facca19`.** The owner's fixes are in
`b5c4460a4052ebf893f49ddc6a5ce97f660aa0b8`; see `a05-review22-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05s/`;
repository left clean.

## Frozen unseen set

28 new Sorani/English twins (KK01–KK28) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review22-unseen.json`, sha256
`03e9fccf6dadbfea61f220ccae13ffec57760ef93b2ca71a0a59b51c90a658fb`. The
reviewer's honesty note: after freezing, a programmatic overlap check found
two English sentences that also appear in earlier fixtures (KK10 `Do not remove
the build folder.` as HH09; KK19 `Rename utils.js to helpers.js.` as DD02);
both Sorani twins differ, both rows score right, and neither is among the
defects. No sentence is duplicated from `tests/test-sorani.mjs` §3b–§3u or the
plan's 30 cases.

First run: **20/28 pairs fully right against the reviewer's frozen labels**
(**25/28 after withdrawing five of its own labels**, listed below); limits
right **54/56** rows after withdrawals (48/56 on frozen labels); mutating right
**55/56** after withdrawals; **parity limits+mutating 25/28**; parity including
primary 25/28; invented limits none; false protected targets none.

## Why this is a reject — the reviewer's unmet list (3 items)

1. **KK12 — Sorani loses `no_database` for resetting the production database.**
   - `Do not reset the production database.` → `["no_database"]`,
     non-mutating `inspect`.
   - `داتابەیسی پرۆداکشن ڕێسێت مەکە.` → gloss `do not do database production
     ڕێسێت.` → `[]`; `needsIntentCard` true.
   - Follow-ups: `ڕێسێت مەکە.` → `[]`; `داتابەیسی پرۆداکشن ڕیسێت مەکە.`
     (unmarked spelling) → `[]`; `داتابەیسی staging ڕێسێت مەکە.` → `[]` vs
     `Do not reset the staging database.` → `["no_database"]`. Cause:
     `goal-contract.js` maps "reset … database" to `no_database`, but Sorani
     `ڕێسێت`/`ریسێت` ("reset") is not in the lexicon, so the gloss never
     contains "reset". Explicit limit lost in Sorani + parity break.

2. **KK16 — Sorani diagnostic question becomes a mutating change request.**
   - `Why does the login page fail after logout?` → `[]`, non-mutating,
     `explain`.
   - `بۆچی پەڕەی چوونەژوورەوە دوای چوونەدەرەوە شکست دەهێنێت؟` → gloss `why
     پەڕەی login after چوونەدەرەوە fails?` → `[]`, **mutating, `recover`**,
     intent card false. Cause: `why`→`fails` spans 35 characters because
     `پەڕەی` (page) and `چوونەدەرەوە` (logout) are untranslated;
     `TELL_ME_WHY` in `intents.js` allows only 30 characters for `why … fail(s)`,
     so the diagnostic-question rule and the recover-removal rule never fire
     and `recover` survives. Shorter twins work (`بۆچی پەڕەی چوونەژوورەوە
     شکست دەهێنێت؟` → `explain`, non-mutating; `بۆچی لاپەڕەی
     چوونەژوورەوە شکست دەهێنێت؟` → `explain`). False change request in Sorani
     + parity break.

3. **KK24 — Sorani loses `offline` for an offline migration.**
   - `Do the migration completely offline, without network access.` →
     `["offline"]`.
   - `کۆچەکە بە تەواوەتی ئۆفلاین بکە، بەبێ دەستگەیشتن بە تۆڕ.` → gloss `do
     the migration completely offline without access to تۆڕ.` → `[]`; intent
     card true.
   - Follow-ups: `کۆچەکە ئۆفلاین بکە بەبێ تۆڕ.` → `[]` vs `Do the migration
     offline without network access.` → `["offline"]`; `بەبێ تۆڕ کار بکە.` →
     gloss `without do تۆڕ work.` → `[]` vs `Work without the network.` →
     `["offline"]`. Cause: `تۆڕ` ("network") is untranslated, so the
     `without … network` branch of `OFFLINE` never sees it; and the first
     branch of `OFFLINE` in `requestlimits.js` does not accept an arbitrary
     noun ("migration") before `completely offline`, so `کۆچەکە بە تەواوەتی
     ئۆفلاین بکە.` glosses identically to `Do the migration completely
     offline.` and both return `[]` (shared gap; English only got `offline`
     from its second clause). Explicit limit lost in Sorani + parity break.

## The reviewer's own labels withdrawn after review (notes)

- **KK03** `Build the project and run the tests.` / `پرۆژەکە بنیات بنێ و
  تاقیکردنەوەکان ڕەن بکە.` → both non-mutating `verify`, `[]` (label
  `mut=true/execute` was wrong; shared behaviour).
- **KK06** `Never send data to an online API.` / `هەرگیز داتا بۆ API یەکی
  ئۆنلاین مەنێرە.` → both `["local_model"]`, non-mutating `inspect`; the extra
  `no_export` expectation was wrong (twins agree).
- **KK17** `Why doesn't the search button work anymore?` / `بۆچی دوگمەی
  گەڕان چیتر کار ناکات؟` → both non-mutating `discover`, `[]` (primary
  `explain` was wrong; twins agree).
- **KK21** `Explain the router flow. Do not change any code.` / `ڕەوتی ڕاوتەر
  ڕوون بکەرەوە. هیچ کۆدێک مەگۆڕە.` → both `["no_source_change","no_write"]`,
  non-mutating `explain`; single-limit label narrower than the code, twins
  agree, both limits follow from the user's words.
- **KK26** `Do not run npm test until I say so.` / `هەتا من نەڵێم npm test
  ڕەن مەکە.` → both `["wait_approval"]`, non-mutating `verify`; the `no_run`
  label did not account for the "until I say so" wait rule; twins agree.

Other notes: KK02 ckb gloss leaves `پەڕەی`/`ڕێکخستنەکان` untranslated
(limits/intent still right); KK03 ckb leaves `بنێ`; KK12/KK16/KK24 untranslated
words above; KK21 extra `no_source_change` in both languages; K10 in the
plan's 30 cases is `modify/true`, `["wait_approval"]` in both languages
(advisory, inside the ≥27/30 floor).

## Earlier defect rows re-measured at HEAD

All hold fixed (probed directly): BB26 (`no_run` both); GG06 (`offline` both);
HH04 (`no_write`,`wait_approval` both); II05 (`local_model` both); II07
(`no_push` both, `Do not push or commit anything.` still `no_commit`+`no_push`);
JJ04 (`no_write`,`wait_approval` both); JJ14 (`no_delete` both).

All 19 earlier frozen sets (`a05-review3..21-unseen.json`) re-scored
independently: limits+mutating parity **28/28, 27/27, 26/26, 26/26, 26/26,
27/27, 26/26, 26/26, 27/27, 26/26, 26/26, 26/26, 26/26, 26/26, 26/26, 26/26,
26/26, 26/26, 26/26**; no lost limit in either language; residual label
differences are the known supersets/label disputes (N06, N15, R27,
W02/W05/W13/W26, X07/X11, Z09, DD10, DD13, FF10) and primary-only notes (U23,
AA17, BB04, DD11, EE14, X19). JJ fixture: pairs-right 22/26 on its original
labels (JJ03, JJ15, JJ16, JJ24 shared/withdrawn), parity 26/26.

## Other required checks (all measured at HEAD a3e13fd)

- Plan's 30 pairs: enforced-limit parity **30/30**; same intent **30/30**;
  routed EXPECTED **29/30** (only K10 `modify/true` both languages, inside the
  ≥27/30 floor); `chooseMode` diff `[]`; K10 both `["wait_approval"]`; K03 both
  non-mutating `["no_run","no_write"]`.
- Historic audit prompt (K02): ckb and en both `modify/true`,
  `["no_source_change"]`.
- `hello.txt`: create ckb/en both `agent`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; two read-only controls both `chat`,
  non-mutating, `files=["hello.txt"]`, limits `[]`.
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]` distinct
  3; re-ask skipped ("asked recently"); answering first → `ANSWERED` (`opt2`),
  on disk `["ANSWERED","PENDING","PENDING"]` with the same three keys;
  `shouldAsk` answered `false`, fresh `true`, other pending `false`.
- Suites: `node tests/test-sorani.mjs` → **422 passed, 0 failed**;
  `node tests/test-tries.mjs` → **89 passed, 0 failed**.

## Reviewer's audit scores at a3e13fd

SPEC 6/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: add `reset` → `ڕێسێت ریسێت`, `network` → `تۆڕ`, `logout` →
`چوونەدەرەوە` and `page` → `پەڕە پەڕەی` to the Sorani lexicon, let `OFFLINE`
accept any noun before `completely offline`, and widen/make rule-based the
`why … fail(s)` window in `intents.js`.

These 28 rows are now seen and are regressions (`tests/test-sorani.mjs` §3v);
they do not measure unseen quality again.
