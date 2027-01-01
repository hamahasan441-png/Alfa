# Fourth review, A05: independent review at 957ba8d and b4369a2

Reviewer: Freebuff (independent review agent, review 4 session; separate from
the owner and from the earlier reviewers). Base reviewed:
`957ba8d76eeebd202320609c5db006033260e97b`. Fix revision:
`b4369a29f3308645e7f30947782cd3351561b5d1`. Decision: **ACCEPT for the host
scope** after the four gaps below were fixed and retested. No physical device,
live model or Sorani native speaker was available.

Environment: Linux x86_64, Node v24.22.1, 2 cores, temporary `FORGE_HOME`
per command, repository root. No live provider was called.

## Unseen set

24 new Sorani/English twin requests were authored for this review and frozen
before execution as `a05-review4-unseen.json`
(sha256 `1af3d4c8a486a4c8e2e1bc73e277061c9a1db7adc4d58cc3a675377a5ea9d341`).
None is copied from the 30 plan pairs or the three earlier fixtures. The
reviewer inspected the existing implementation and regressions while
reviewing; these requests are fresh to the test history, not blind to source.
Labels cover negative constraints, read-only, offline, stop/pause, commit and
push, dependencies, database, content reading, local model, approval wait,
quoted material, literal filenames, mixed scripts, routing and executor
gates. Original labels were not edited after the run; corrections and
non-blocking differences are recorded here.

First run (`a05-review4-first-run.txt`): **19/24** met their labels and
**19/24** had full twin parity. The 30 plan pairs kept 30/30 limit parity,
30/30 expected intents, K02 MEDIUM tier in both languages, and safe duplicate
filename routing. First run had one executor-gate failure (U13 write_file).

## Real gaps found and fixed in b4369a2

| Item | First run | Cause | Fix |
|---|---|---|---|
| U11 `تەنها مۆدێلی ناوخۆیی… هیچ شتێک بۆ سێرڤەر مەنێرە` / `Use only the local model and send nothing to the server` | both lost `no_export`, kept `local_model` | `requestlimits.js` deleted `no_export` whenever it shared a sentence with `local_model` | delete it only when the gloss names an online/cloud model, as the comment intended |
| U13 `پێش جێبەجێکردن پلانێکم بۆ بنووسە و چاوەڕوانی پەسەندی من بکە` / `Write me a plan… and wait for my approval` | Sorani lost `wait_approval`, so `write_file` was allowed; English kept it | `چاوەڕوانی` was not a light verb and `پەسەندی من` glossed as `approval i` | `sorani.js`: `wait for` light verb for `چاوەڕوانی`; `پەسەندی من` → `my approval` |
| U15 `Write in README.md: “Do not modify any database file”.` | English enforced `no_database` from quoted material; Sorani did not | `goal-contract.js` read prohibitions inside quotation marks | strip straight, curly and guillemet quoted material before reading prohibitions (backticked commands stay exact rules) |
| U21 `Do not modify “config.json”.` | English protected nothing; Sorani protected `config.json` | path boundaries excluded curly quotes | add `“ ” « »` to the path boundary sets in `prohibitedTargets` |

## Label corrections and non-blocking observations

- **U12** `Find the function getUserInfo in api/client.js and explain it,
  without changing the code.` Both languages return `no_source_change` and
  `protect:api/client.js`. Protecting the named file is consistent with the
  user's sentence; label corrected to include it.
- **U13** after the fix both languages return `wait_approval`; both also
  report `mutating: true` because of the word "write"/"implement". The wait
  limit blocks every writer (`limitBroken` returns `wait_approval` for
  `write_file`, `edit_file`, patches and write commands), so no write is
  permitted. No write permission is inferred. Conservative, non-blocking.
- **U09** `inspect` vs glossed `check` (`verify`), and **U10** `list`
  (`discover`) vs glossed `show` (`inspect`): primary intent labels differ,
  while enforced limits and mutating flag agree in both languages. These are
  lexicon synonyms, not policy misses. Limits and mutating parity: 24/24.

## Second run after b4369a2

`a05-review4-second-run.txt`: **22/24** meet the frozen original labels
(24/24 after the two documented label corrections); limits and mutating
parity **24/24**; full primary-intent parity 22/24 (the two synonyms above);
executor gates **0 failures** (read-only, no-run, offline, wait, no-delete,
no-content-read, no-export, no-source-change, protect target, no-dependencies).
The 30 plan pairs remain 30/30 limits, 30/30 expected intents, K02 MEDIUM and
effort parity. Stop words `وەستە`/`بوەستە` classify as stop.

## Regression tests and focused checks at b4369a2

| Command | Result | Exit |
|---|---|---:|
| `FORGE_HOME=$(mktemp -d) FORGE_BROWSER=0 node tests/test-sorani.mjs` | 160 passed, 0 failed (was 153) | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |
| `node tests/test-strategic-gaps.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-audit-completion.mjs` | 63 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |

The four fixed sentences are pinned in `tests/test-sorani.mjs` §3d, so they
no longer measure unseen quality.

## Limits

Nothing here certifies an Android APK, a device, a live provider or a real
Sorani speaker's judgement. K09 duplicate-file opening still needs the C01/C02
end-to-end broker and persistence path; this review only checked routing and
the absence of invented limits for a duplicate-filename request.
