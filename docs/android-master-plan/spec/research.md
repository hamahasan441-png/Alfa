# Research, memory and evolution

[Engineering plan](infinity-prime.md) · [Capability register](capabilities.md) · [Mobile contract](contracts.md)

Use the same job journal, grants, inference adapters, verification and budgets as ordinary work. The tags below identify views, strategies or producers. They add acceptance detail to the 38 cards without creating separate progress queues. Treat advanced discovery and self-improvement as experiments until their measured results reproduce.

## Project memory

E01 supplies a shared store and indexes. C02 retains operational state for recovery. D03 owns retention, access, migration and forgetting. E04 owns learning decisions. A record carries project, stable ID, kind, source handle and version, creation and observation times, expiry, user scope, evidence links, uncertainty and replacement history. Keep project context across model changes. Never reuse an earlier model's KV cache after a model, tokenizer or template change.

| ID | View | What to keep and how to invalidate it |
|---|---|---|
| M01 | Working | Current goal, pending inputs and budget. Rebuild from the job journal on resume. |
| M02 | Episodic | Action, observed result and outcome of each attempt. Separate retries from the original occurrence. |
| M03 | Semantic | Claims tied to source spans and dates. Supersede stale facts when their source changes. |
| M04 | Procedural | Reproducible sequences with prerequisites and known failures. Revalidate after runtime changes. |
| M05 | Project | Revision, manifest, file graph and decisions. Reindex changed files and affected dependents only. |
| M06 | Causal | Proposed causes, evidence, confounders and disproof. Preserve observed association separately from causal inference. |
| M07 | Failure | Error fingerprint, failed approach and conditions. Retry only after a material input or strategy change. |
| M08 | Predictive | Timestamped forecasts and later outcomes. Keep the forecast immutable when calibrating. |
| M09 | Skill | Reviewed asset IDs, versions, compatibility and rollback pointer. Invalidate dependent runs on revocation. |
| M10 | Preference | Explicit choices scoped to a project or a user-selected broader scope. Forget a preference without deleting unrelated work. |
| M11 | Evidence | Reopenable proof handles, digests and requirement IDs. Flag missing or mismatched proof. |
| M12 | Meta memory | Retrieval quality, lesson applicability and strategy outcomes. Discount obsolete environments and trace back to source records. |

**Retrieval flow.** Filter project, authorization, revision and expiry before ranking. Start with SQLite text search and BM25. Compare an optional local embedding index to that baseline. Add time, symbol and graph queries only where they improve held-out retrieval. Deduplicate by source revision and span, rerank for relevance and diversity and reserve context for unresolved requirements. Keep original strings beside normalized tokens. Include long files, conflicting revisions and a similarly named private project in regression tests. Measure hit rate at a specified rank, citation accuracy, cross-project leakage, token cost and latency.

**Forgetting and restoration.** A user correction supersedes the fact and invalidates dependent summaries. Deleting a source removes derived chunks, graph edges, embeddings and caches. Reconcile deletion records on restore so old backups cannot revive forgotten preferences. Keep non-content audit markers only as allowed by retention settings. Test K20, K26 and K27 after restart and after a model switch.

## Ten methods available to the planner

Select the simplest qualified method that yields the requested evidence within budget. A combination must explain the input, output and independent check for each step. The same executor invokes every method. A missing solver, model or dataset leaves that part unavailable.

| ID | Method | Use and check |
|---|---|---|
| I01 | Neural | Generate a structured response, classify a request or process selected media. Validate the output schema and check factual claims independently. |
| I02 | Symbolic | Apply explicit rules or a solver to constraints. Save assumptions and a checkable witness or counterexample. |
| I03 | Evolutionary | Generate variants, mutate, combine and simplify. Score correctness before novelty using equal trial budgets. |
| I04 | Bayesian | Update a stated prior with observed evidence or select a trial by expected improvement. Compare calibration with a simple baseline. |
| I05 | Causal | Distinguish observation, intervention and counterfactual. Record identification assumptions and missing controls. |
| I06 | Mathematical | Use numerical methods, symbolic regression, optimization and proof checkers on supported tasks. Cross-check boundary conditions. |
| I07 | Reinforcement learning | In a bounded simulator compare a feedback-driven policy with a fixed policy on unseen episodes. Isolate evaluation rewards and preserve baseline weights. |
| I08 | Swarm intelligence | Compare independent specialist proposals with one writer and a read-only verifier. Measure added value versus a single route. |
| I09 | World model | Predict state transitions in a snapshot or simulator, execute an authorized step and measure divergence. Label predictions as simulated. |
| I10 | Meta intelligence | Choose the next method from measured success, uncertainty, costs and compatibility. Retain the user's manual choice and explain deviations. |

## Eight factories

Use a single versioned artifact registry. Store the source request, parent versions, authoring method, schemas, required verbs, compatible profiles, tests, digests and rollback pointer. Look up existing compatible artifacts by behavior and version before generating a candidate. Resolve equivalent proposals to one entry and preserve their provenance. A role is a temporary assignment against a profile. No permanent process per role is needed.

| ID | Producer | Owning card | First deliverable and rejection test |
|---|---|---|---|
| FCT01 | Agent | E05 | A scoped reader and an independent reviewer. Revoke both when the parent stops. |
| FCT02 | Tool | E03 | A declarative file-summary recipe. Reject an undeclared operation, wrong result or changed digest. |
| FCT03 | Skill | E02 | A portable playbook and metadata. Round-trip with no automatic activation or inherited secrets. |
| FCT04 | Algorithm | E04 | A candidate local ranking function. Reject a faster variant that loses required matches. |
| FCT05 | Workflow | E03 | A reusable graph of approved steps. Reject a cycle, incompatible edge or new privilege. |
| FCT06 | Architecture | E04 | A candidate strategy graph with a different order of checks. Reject lost checkpoints and inconsistent obligations. |
| FCT07 | Benchmark | E04 | Additional fixtures for observed failure modes. Keep official evaluation data sealed and immutable during scoring. |
| FCT08 | Model laboratory | G01 | A measured model and runtime profile. Trial compression or a small derived model only on permitted data with a separate digest, rights record and regression suite. |

Follow the [extension lifecycle](contracts.md) for all executable assets. Generate into an inactive private area, test in isolation, record independent review, enable the exact version for the selected project, monitor and reverse on regressions. A code-generating agent can return source for review even when device execution is unavailable. Neither a generated tool nor an experimental strategy can grant itself authority, replace its evaluator, change a selected model's weights or install its own APK.

## Eight feedback loops

Each loop receives the previous result, consumes the same root budget and writes an observation before considering another step. A parent cancellation or exhausted budget stops all descendants. Never create an unbounded retry path by starting a new loop.

| ID | Loop | Trigger, action and stop rule |
|---|---|---|
| L01 | Micro | On a typed transient error retry only an idempotent step within the remaining allowance. Reconcile uncertain effects before retry. |
| L02 | Reasoning | On contradiction compare a different explanation against evidence. Stop at agreement, unresolved ambiguity or the repair bound. |
| L03 | Task | On a missing obligation replan only its dependent nodes. Stop at verification, explicit pause, impossible target or exhausted budget. |
| L04 | Memory | After a verified result consolidate scoped records, preserve provenance and process expiry. Finish once the index matches the new revision. |
| L05 | Skill | On a recurring solved problem propose a versioned skill. Stop after review, rejection or insufficient examples. |
| L06 | Discovery | On a research question select a falsifiable trial, log its result and update the hypothesis graph. Stop on sufficient evidence, stagnation or budget. |
| L07 | Evolution | Once enough comparable runs exist, challenge the incumbent on held-out tasks. Keep it when evidence is weak or any mandatory gate regresses. |
| L08 | Meta evolution | Evaluate a proposed change to the improvement procedure on a separate cohort. Stop after the predeclared comparison. A new evaluator version needs independent review before a future run. |

G04 can schedule opt-in idle replay of approved, de-identified examples under user-selected power and thermal conditions. Maintain a trigger ID, resource ceiling, cancel action, expiry and execution history. Repeated triggers resume the same logical work. No automatic external calls, publication or silent model updates follow from idle replay.

## Laboratory run protocol

1. **Register a question.** Capture immutable baseline, input rights, dataset version, task population, allowed resources, objective, failure conditions, comparison metric, practical improvement threshold and when to stop. Store seed, data split and evaluator version before looking at outcomes.
2. **Choose a trial.** Link hypotheses to their parents, predicted evidence, alternatives, cost and disproof conditions. Use active learning or expected information gain where measured. Keep a simple control and include negative cases. A proposal can use program synthesis, symbolic regression, Bayesian optimization, diversity search or Monte Carlo simulation when the method fits.
3. **Run on clean snapshots.** Hold tools, model profile, context and budget constant for a fair comparison. Track calls, elapsed active time, memory, failure class and artifact digests for every trial. Label live, recorded, scripted and synthetic runs separately. For time-dependent inputs train on past observations, walk forward, exclude overlap and preserve an untouched final period.
4. **Evaluate.** Recalculate outcomes from primary artifacts with a separate oracle. Log sample count, effect size, uncertainty, multiple comparisons and failure distribution. Measure factual correctness, citation traceability, task completion, regressions, latency and resource cost. Include abandoned and failed attempts in the appropriate denominators. A trusted independent reviewer controls hidden cases.
5. **Decide.** An eligible candidate must pass all mandatory gates and reproduce an improvement under the predeclared rule on fresh tasks. Prefer the less costly equivalent only if the declared decision rule allows it. A tie, small sample, unexplained discrepancy, privacy regression or invalid benchmark leaves the incumbent active. Report negative and inconclusive results. Never claim novelty solely from generation.
6. **Reproduce and reverse.** Rerun using the manifest in a clean environment. Review the change, dependencies and result. Keep the prior version reachable. Exercise rollback, revoke derived automation and invalidate affected caches and evidence. Source changes remain reviewable diffs in the normal build process.

### First three laboratory evaluations

| Question | Controlled comparison | Independent observation |
|---|---|---|
| Does retrieval help Sorani? | Lexical baseline versus hybrid ranking on hidden spelling variants and similarly named projects. | Labeled source rank, exact citations, wrong-project hits, memory peak and time. Reject any source leakage. |
| Does the critic improve completion? | Identical K23 variants with a seeded omission, correct control and unsupported quote. Compare rules-only with a qualified critic under the same total budget. | Inspect files and test results. Count repairs, false alarms, missed obligations, calls and cost. No automated weakening of assertions. |
| Can a new tool save work? | Compare manual aggregation with the E03 CSV recipe on fresh folders including Kurdish filenames and empty inputs. | Independent enumeration, deterministic output, denied reads, interrupted runs, repeated work and version reversal. |

### Evaluation portfolio

Start with the project's own CLI, bilingual, recovery, tool, device and cost suites. Use SWE-bench for repair, Terminal-Bench for shell tasks, GAIA for multi-tool work, ARC-AGI for novel puzzles and LongMemEval for memory only when the corresponding licensed data and official harness are available. Record exact version, task IDs, verified score, omissions and budget. Keep adaptations labeled as local evaluations. Never infer Android readiness from a workstation benchmark. The independent [device and release gates](acceptance.md) remain decisive.
