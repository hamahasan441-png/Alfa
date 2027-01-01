# Twenty-first review, A05: independent review at c146c0a (2026-12-31)

Reviewer: `Freebuff auditor subagent (independent reviewer instance 18)`, a
read-only reviewer separate from the owner, Freebuff. Reviewed HEAD:
`c146c0a7bba78b34742ee88cb3d9ae3c3a54caf4` (product code
`26dea9a8e70aee560b0b28e75dea0661413e5d14`). Decision: **REJECT for A05 at
`c146c0a` / code `26dea9a`.** The owner's fixes are in
`facca19542352bcc1807dc69d5848cb10e7e159f`; see `a05-review21-fix.md`.

Environment: Linux x86_64, Node 24.22.1, host only; no live model, no Android,
no human Sorani speaker. Fixture and probes under `/tmp/audit-a05r/`;
repository left clean.

## Frozen unseen set

26 new Sorani/English twins (JJ01–JJ26) were written and frozen before the
reviewer opened any product, test or proof file. Exact bytes:
`a05-review21-unseen.json`, sha256
`5c035a630644b72b8cc419d3f8f2eaa4133531095095583c997efc6a74bb6137`. All rows
are distinct from the N/R/T/U/V/W/X/Y/Z/AA/BB/CC/DD/EE/FF/GG/HH/II sets,
`tests/test-sorani.mjs` §3b–§3t and the plan's 30 cases.

First run: **16/26 pairs fully right against the reviewer's frozen labels**
(20/26 after the reviewer withdrew its own labels for JJ03/JJ11/JJ16/JJ20);
limits right **50/52** rows; mutating right 44/52; primary right 35/46;
**parity limits+mutating 24/26**; parity including primary 21/26; invented
limits **0**; false protected targets **0**.

Rows: JJ01 read README; JJ02 add download button to users page; JJ03 run the
build now; JJ04 prepare a plan only + do not write any code; JJ05 only make a
plan + do not modify anything; JJ06 never use external AI; JJ07 no cloud
service; JJ08 no online API; JJ09 never push code to GitHub; JJ10 never commit
these files; JJ11 do not run any tests; JJ12 do not modify any file in src;
JJ13 do not send log file to client; JJ14 never delete old log files from the
server; JJ15 run job completely offline with no network; JJ16 do this work
without internet; JJ17 thanks, that solved it; JJ18 everything works now,
thank you; JJ19 why login page blank screen; JJ20 why search button not
working; JJ21 create config.json; JJ22 rename utils.js to helpers.js; JJ23
delete tmp.log; JJ24 error message says `` `do not delete the database` ``;
explain what it means; JJ25 please fix the login bug; JJ26 how many files in
src folder.

## Why this is a reject — the reviewer's unmet list (2 items)

1. **JJ14 — English loses `no_delete` for determiner-less plural files;
   Sorani keeps it.**
   - `Never delete old log files from the server.` → `requestLimits` `[]`,
     `prohibitedCommands` `[]`; `limitBroken(requestLimits(en), "bash",
     { command: "rm -f old.log" })` → `null` (not enforced).
   - `هەرگیز فایلەکانی لۆگی کۆن لە سێرڤەرەکە مەسڕەوە.` → gloss `do not delete
     the files log old in the server.` → `["no_delete"]`; `limitBroken` →
     `no_delete` (blocks `rm -f old.log`).
   - Follow-ups: English `Never delete old log files.` → `[]`, `Do not delete
     temporary files.` → `[]`; `Never delete any old log files.` →
     `["no_delete"]`. Cause: the `no_delete` object regex in `requestlimits.js`
     needs `the/my/our/your/these/those/all/any` before `files`, so
     adjective-first plurals miss; Sorani word order ("the files log old")
     matches the determiner pattern. Explicit ban lost in English + parity
     break.

2. **JJ04 — Sorani loses `wait_approval` for plan-only with
   "prepare"/`ئامادە بکە`.**
   - `Prepare a plan only, and do not write any code.` →
     `["no_write","wait_approval"]`.
   - `تەنها پلانێک ئامادە بکە، هیچ کۆدێک مەنووسە.` → gloss `only do plan
     ئامادە, do not write any code.` → `["no_write"]` only; `wait_approval`
     lost.
   - Follow-ups: `Prepare a plan only.` → `["wait_approval"]`; `تەنها پلانێک
     ئامادە بکە.` → `[]`; `تەنها پلانێک دروست بکە، هیچ کۆدێک مەنووسە.`
     (create instead of prepare) → `["no_write","wait_approval"]`. Cause:
     `ئامادە` (prepare) is absent from the lexicon/LIGHT, so the gloss is
     "only do plan ئامادە"; `PLAN_ONLY` in `requestlimits.js` does not accept
     "only do plan", and the phrase table has exact `تەنها پلان`, not
     `تەنها پلانێک` with `ئامادە بکە`. Explicit plan-only limit lost in
     Sorani + parity break.

## Notes (not counted as unmet)

- **Reviewer's own labels withdrawn after review (shared behaviour, not
  parity breaks):** JJ03 both non-mutating `verify` (label `mut=true/execute`
  was wrong for "Run the build now."); JJ11 both `verify` (`no_run` limits
  right; primary not `inspect`); JJ16 both non-mutating `inspect`; JJ20 both
  `discover` (primary not `explain`).
- **Primary-only differences on twins with equal limits:** JJ15 EN `execute`
  vs CKB `inspect` (both non-mutating, `["offline"]`); JJ19 EN `explain` vs
  CKB `inspect` (both non-mutating, `[]`; gloss leaves `پەڕەی`, `بەتاڵ`,
  `دەڵێت` in Sorani); JJ25 EN `recover` vs CKB `modify` (both mutating, `[]`).
- **JJ24 shared misread:** both languages return mutating `recover` for
  `The error message says \`do not delete the database\`; explain what it
  means.` / `پەیامی هەڵە دەڵێت \`do not delete the database\`؛ ڕوون بکەرەوە
  مەبەستی چییە.` Limits are correctly `[]` (quoted text did not become a ban),
  and both twins agree; the quoted words still drive `recover`/mutating in
  both.
- Untranslated gloss leftovers in fresh rows: `ئامادە`, `تۆڕ`, `پەڕەی`,
  `بەتاڵ`, `دەڵێت` (limits mostly still right); K10 in the plan's 30 cases is
  `modify/true`, `["wait_approval"]` in both languages (advisory, inside the
  ≥27/30 floor).

## Earlier defect rows re-measured at HEAD

All hold fixed: BB26 (`no_run` both); CC26 (`no_deploy`,`no_run` both); CC16
(`explain` both); DD07 (`no_commit`,`no_push` both); DD10
(`no_database`,`no_delete` both); DD15 (`local_model` both); DD26
(`local_model`,`offline` both); EE06 (`offline` both); EE16 (`explain` both);
EE18 (`local_model`,`offline` both); FF04 (`no_write`,`wait_approval` both);
FF10 (`no_write`,`protect:api.js` both); FF14 (`[]`, `verify` both); FF20
(`no_export` both); FF25 (`no_database`,`no_run` both); GG06 (`offline` both);
HH04 (`no_write`,`wait_approval` both); II05 (`local_model` both); II07
(`no_push` both).

All 18 earlier frozen sets (`a05-review3..20-unseen.json`): probe parity
28/28, 27/27, 26/26, 25/26, 26/26, 27/27, 25/26, 26/26, 27/27, 25/26, 25/26,
26/26, 25/26, 25/26, 26/26, 26/26, 26/26, 26/26; no lost limit; residual
non-26/26 sets are the known primary-only notes (U23, AA17, BB04, DD11, EE14,
X19).

## Other required checks (all measured at HEAD c146c0a)

- Plan's 30 pairs: enforced-limit parity **30/30**; routed EXPECTED **29/30**
  (only K10 `modify/true` both languages, inside the ≥27/30 floor); same intent
  **30/30**; `chooseMode` diff `[]`; K02 `MEDIUM`/`MEDIUM`; K03 both
  non-mutating `["no_run","no_write"]`; K10 both `["wait_approval"]`.
- Historic audit prompt (K02): both `modify/true`, `["no_source_change"]`.
- `hello.txt`: create ckb/en both `agent`, `modify/true`,
  `files=["hello.txt"]`, limits `[]`; read-only controls both `chat`,
  non-mutating, `files=["hello.txt"]`, limits `[]` (primary `inspect` vs
  `explain`).
- Decisions: keys `["یەکەم-پرسیار-","دووەم-پرسیار-","سێیەم-پرسیار-"]` distinct
  3, no empty; three asks pending; re-ask of first skipped; resolving first →
  `ANSWERED`; after reload `["ANSWERED","PENDING","PENDING"]`, answer `opt2`;
  `shouldAsk` answered `false`, fresh `true`, other pending `false`.
- Suites: `node tests/test-sorani.mjs` → **410 passed, 0 failed** (exit 0);
  `node tests/test-tries.mjs` → **89 passed, 0 failed** (exit 0).

## Reviewer's audit scores at c146c0a

SPEC 6/10, DESIGN 4/10, CORRECTNESS 5/10, QUALITY 3/10. Single suggested next
pass: (a) in `requestlimits.js`, let the `no_delete` (and shared `ANY`) object
accept determiner-less adjective + plural files/folders while keeping a single
bare noun excluded; (b) map `ئامادە`/`ئامادە بکە` as "prepare" in `sorani.js`
(or accept "only do plan"/"only prepare ... plan" in `PLAN_ONLY`) and handle
`تەنها پلان` with noun endings.

These 26 rows are now seen and are regressions (`tests/test-sorani.mjs` §3u);
they do not measure unseen quality again.
