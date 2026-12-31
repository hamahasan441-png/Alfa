# Capability register · INFINITY PRIME

[Plan](infinity-prime.md) · [Research](research.md) · [Card definitions](cards.md) · [Handoff](../START.md)

Each of the 24 groups describes five independently observable behaviors. The first two digits identify the group and the last digit identifies the criterion. Each row has one accountable package. Other modules consume its result through shared contracts. These are acceptance targets. Use the existing package handoff to record the ID, tested profile, fixture, expected result, observed result, proof, reviewer and rollback. A row is unverified until its evidence is reviewed. A package's pilot gate covers only its specified scope. Later experimental criteria can remain open on the same package without reopening an accepted baseline.

For every row also run an applicable failure, denial or stale-input case, an interruption and an independent replay. Where an outcome depends on a model, keep deterministic checks separate from live evaluation. For probabilistic results pin data, seed, tolerance and acceptance metric before scoring. Do not equate naming a module, rendering a button or passing a mock with verified behavior.

## 01 Executive

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P01.1 | Objective management | C02 | Edit the goal mid-run. Preserve both versions and exclude stale evidence from the new goal. |
| P01.2 | Priority scheduling | C03 | Insert urgent and routine independent tasks. Honor priority and dependencies without starving queued work. |
| P01.3 | Decision making | C01 | Present two matching files. Only the exact selected handle becomes eligible after the user's reply. |
| P01.4 | Mission control | C02 | Pause, reopen, resume and cancel. The timeline and stored terminal state agree across restarts. |
| P01.5 | Resource allocation | D02 | Reserve tokens and time for verification. A planner cannot spend the reserved portion. |

## 02 Reasoning

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P02.1 | Deductive reasoning | C03 | Given two dependent rules, derive only supported conclusions. Remove a premise and withdraw the dependent conclusion. |
| P02.2 | Inductive reasoning | E04 | Fit a pattern on examples and report accuracy on fresh cases, including counterexamples. |
| P02.3 | Abductive reasoning | E04 | For two plausible failure causes choose a discriminating check and reject the disproved explanation. |
| P02.4 | Analogical reasoning | E01 | Transfer a similar repair only after verifying the new project's preconditions. Reject a misleading near-match. |
| P02.5 | Multi-step reasoning | C03 | Produce intermediate results for a dependent task. A missing input prevents the downstream claim. |

## 03 Metacognition

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P03.1 | Reasoning selection | C03 | Route deterministic totals to arithmetic and ambiguous targets to clarification. Record the selected method. |
| P03.2 | Self-evaluation | C03 | Compare the candidate with the original requirements and flag an intentionally omitted result. |
| P03.3 | Error awareness | A04 | A timed-out candidate with a passing partial check stays ineligible for automatic application. |
| P03.4 | Strategy switching | C03 | Repeated failure on identical inputs leads to a different verified method or a bounded pause. |
| P03.5 | Cognitive optimization | E04 | Compare two planning policies under identical budgets. Retain the incumbent when gains fail to reproduce. |

## 04 Planning

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P04.1 | Task decomposition | C03 | Map all requested outputs in K23 to distinct requirements including tests and README. |
| P04.2 | Dependency planning | C03 | Reject cycles and missing nodes. Independent branches become ready only when their inputs exist. |
| P04.3 | Dynamic replanning | C02 | Change one input. Recompute its descendants while retaining valid evidence on unaffected branches. |
| P04.4 | Contingency planning | B04 | Revoke the destination grant. Preserve the staged artifact and offer a user-selected alternative. |
| P04.5 | Long-horizon planning | C02 | Interrupt a multi-step plan at two milestones. Restore unsatisfied obligations and avoid repeated exports. |

## 05 Research

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P05.1 | Web research | H01 | Retrieve an approved public page, record retrieval time and identify an unavailable page without inventing its content. |
| P05.2 | Source discovery | E01 | Find the primary record among duplicates and identify missing provenance in a supplied corpus. |
| P05.3 | Evidence extraction | E01 | Reopen each quoted source span by revision and offset. A changed source invalidates the citation. |
| P05.4 | Cross-source validation | E04 | Detect conflicting dates across independent records and distinguish copied sources from corroboration. |
| P05.5 | Research synthesis | E04 | Produce a claim-to-source report with uncertainties and dissent. Remove support and downgrade the affected conclusion. |

## 06 Scientific inquiry

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P06.1 | Hypothesis generation | E04 | Register competing explanations with distinct predicted observations and falsifiers before trials. |
| P06.2 | Experiment design | E04 | Freeze control, sampling, seed, metric and stop condition. Reject a split with overlapping evaluation examples. |
| P06.3 | Controlled testing | E04 | Change one factor, pin all others and record each trial, including failed attempts. |
| P06.4 | Statistical evaluation | E04 | Recalculate a known effect and uncertainty interval from a fixed sample. Flag inconclusive small samples. |
| P06.5 | Reproducibility | E04 | A clean worker reconstructs inputs from the manifest and reproduces the metric within a predefined tolerance. |

## 07 Mathematics

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P07.1 | Symbolic mathematics | E04 | Simplify a polynomial and verify equivalence with a separate checker while retaining stated domain constraints. |
| P07.2 | Numerical computing | F04 | Compare a reference sum and decimal calculation across supported backends, including empty and invalid inputs. |
| P07.3 | Optimization | E04 | Solve a small scheduling problem and compare the objective with an exhaustive reference under the same constraints. |
| P07.4 | Equation discovery | E04 | Recover a simple synthetic relation and evaluate unseen points. Report competing fits and prediction error. |
| P07.5 | Formal proof | E04 | Submit a bounded scheduling invariant to a qualified checker. Preserve assumptions and reject an invalid proof artifact. |

## 08 Causality

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P08.1 | Causal graphs | E04 | Recover or explicitly qualify edges on a seeded synthetic system. Label assumed and observed links separately. |
| P08.2 | Counterfactual analysis | E04 | Change one controlled input in a simulator. Compare with the known alternate output under identical background conditions. |
| P08.3 | Confounder detection | E04 | Detect a planted common cause in device timing data. With missing controls report association only. |
| P08.4 | Intervention analysis | E04 | Compare a randomized cache toggle with its known effect and report uncertainty across trials. |
| P08.5 | Root cause analysis | A03 | Distinguish stale identity, active orphan and failed worker using independent process evidence. |

## 09 Creativity

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P09.1 | Idea generation | E04 | Produce alternatives with different mechanisms for the same goal. Collapse paraphrases before scoring. |
| P09.2 | Design exploration | E04 | Compare two offline layouts against RTL readability, accessibility and payload budgets. Retain comparison artifacts. |
| P09.3 | Novelty search | E04 | Insert a duplicate candidate. Preserve diversity by measured behavior with a declared distance rule. |
| P09.4 | Concept combination | E03 | Compose two approved recipes through compatible schemas. Reject type mismatches and expanded permissions. |
| P09.5 | Creative problem solving | C04 | Adapt to a different title and four-book request without hard-coded responses or remote assets. |

## 10 World model

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P10.1 | Environment modeling | B05 | Compare the predicted device capabilities with actual runtime, model and storage probes on the same phone. |
| P10.2 | State estimation | C02 | Lose a write receipt and keep the result uncertain until destination read-back resolves it. |
| P10.3 | Scenario simulation | E04 | Simulate normal, interrupted and low-storage paths. Record predicted states separately from actual runs. |
| P10.4 | Action prediction | F03 | Predict the set of touched files and compare with the resulting diff, including unexpected edits. |
| P10.5 | Consequence analysis | F03 | Change a dependency and identify affected consumers. Expose unresolved imports before claiming full coverage. |

## 11 Coding

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P11.1 | Code generation | C04 | Generate local HTML and CSS from a fresh request and independently validate the rendered artifact. |
| P11.2 | Refactoring | F03 | Rename a symbol across files with a fixture containing unrelated identical text. Preserve the unrelated text and behavior. |
| P11.3 | Debugging | F03 | Reproduce an addition defect, patch it and pass the original failing test with assertions intact. |
| P11.4 | Software architecture | F03 | Generate a module and dependency map. Compare edges with a known project and flag an injected cycle. |
| P11.5 | Code review | F03 | Cite a real diff location for a seeded defect. Discard a reviewer claim with a nonexistent quote. |

## 12 Execution

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P12.1 | Terminal control | F04 | Run a supported command in a selected scratch project and verify output, working directory and exit status. |
| P12.2 | Tool execution | C01 | Validate typed arguments, grant and result. A repeated operation ID cannot produce duplicate effects. |
| P12.3 | Process management | A03 | Time out owned work while an unrelated sibling stays alive. Verify cancellation and final state. |
| P12.4 | Parallel tasks | E05 | Schedule independent reads when qualified. Serialize overlapping writes and reproduce the same final snapshot. |
| P12.5 | Automatic recovery | C02 | Terminate the engine after staging. Reopen from the last consistent checkpoint with no false completion. |

## 13 Tool factory

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P13.1 | Tool discovery | E03 | Resolve an existing compatible tool by schema and version before proposing a new one. |
| P13.2 | Tool generation | E03 | Generate the extension-count recipe on selected files and reproduce a separately calculated CSV. |
| P13.3 | Schema generation | E03 | Round-trip valid descriptors and reject an undeclared field, wrong type or oversized input. |
| P13.4 | Tool testing | E03 | Run K25 on a sample TXT file. Verify line counts, empty input and zero access to unrelated files. |
| P13.5 | Tool registration | E03 | Activate the reviewed digest only, reload after restart and restore its predecessor after revocation. |

## 14 Agent factory

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P14.1 | Dynamic agent creation | E05 | Instantiate a scoped specialist for an unmet requirement and verify its lifetime and input handles. |
| P14.2 | Role assignment | E05 | Confirm the reviewer sees only the evidence needed and cannot write through any available tool. |
| P14.3 | Coordination | E05 | Reconcile competing proposals for one file against the same revision without overwriting user work. |
| P14.4 | Agent evaluation | E05 | Rank candidates by independent outcomes under identical resources. A more confident wrong answer loses. |
| P14.5 | Agent retirement | E05 | Cancel the parent. Late child results cannot mutate the job and all leases and reservations are released. |

## 15 Memory

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P15.1 | Memory retrieval | E01 | Find both keyboard variants of the K20 term and return original spelling with exact source references. |
| P15.2 | Consolidation | E01 | Merge repeated observations with provenance preserved. Contradictions remain separate until resolved. |
| P15.3 | Context assembly | D02 | Fit a small context window without dropping restrictions, unanswered questions or required outputs. |
| P15.4 | Compression | D02 | Replace old history with traceable summaries. Recover the cited source and detect a stale summary. |
| P15.5 | Selective forgetting | D03 | Delete the K27 preference, purge derived copies and show existing reports remain byte-identical. |

## 16 Knowledge

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P16.1 | Knowledge graph | E01 | Build typed relations with source versions and remove derived edges after the source is removed. |
| P16.2 | Entity resolution | E01 | Keep equal filenames from distinct projects separate while joining a confirmed alias inside one project. |
| P16.3 | Relationship discovery | E01 | Compare extracted links against a manually labeled graph and report false positives and omissions. |
| P16.4 | Knowledge fusion | E01 | Merge lexical, vector and graph candidates by source span. A duplicated citation contributes once. |
| P16.5 | Contradiction detection | E01 | Surface conflicting revisions with dates and preserve uncertainty where no record supersedes the other. |

## 17 Learning

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P17.1 | Experience learning | E04 | Admit a reusable lesson only with valid evidence. Revoke it when its source expires. |
| P17.2 | Active learning | E04 | Select the most discriminating affordable measurement among alternatives and stop when uncertainty remains unresolved at budget. |
| P17.3 | Skill acquisition | E02 | Export and import a versioned skill with dependencies. Verify no credentials, permissions or activation cross projects. |
| P17.4 | Transfer learning | E04 | Apply an approved generic strategy to an unseen synthetic domain and measure benefit versus the same baseline without transfer. |
| P17.5 | Curriculum generation | E04 | Generate development tasks targeting recorded failures and keep the independent holdout out of the training pool. |

## 18 Evolution

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P18.1 | Architecture search | E04 | Compare serial and branched plans with equivalent tools and budgets. Record the graph and costs of each. |
| P18.2 | Skill mutation | E04 | Create a versioned skill variant. The active skill stays unchanged until reviewed promotion. |
| P18.3 | Algorithm evolution | E04 | Generate and simplify candidate algorithms. Replay from seed and reject a faster incorrect version. |
| P18.4 | Candidate selection | E04 | Apply frozen correctness and cost thresholds before ranking. Preserve ties, ineligible results and reasons. |
| P18.5 | Champion challenger | E04 | Evaluate incumbent and challenger on hidden cases and restore the incumbent when a regression is introduced. |

## 19 Meta evolution

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P19.1 | Learning strategy search | E04 | Compare two methods for choosing practice cases on new cohorts with equal evaluation budgets. |
| P19.2 | Evaluation improvement | E04 | Propose an additional test for an escaped defect. Show it catches the defect without replacing the frozen suite. |
| P19.3 | Evolution optimization | E04 | Compare search schedules by verified outcomes per unit cost across multiple seeds and retain negative results. |
| P19.4 | Failure analysis | E04 | Separate model, data, runtime and evaluator failures using injected examples. Keep unresolved failures explicit. |
| P19.5 | Controlled self-modification | E04 | Trial a versioned workflow change, disable it and reproduce prior behavior. Core changes remain reviewable source patches. |

## 20 Prediction

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P20.1 | Probabilistic forecasting | E04 | Store a probability before observing each outcome. Replay in time order without future inputs. |
| P20.2 | Uncertainty estimation | E04 | Report empirical interval coverage on fresh synthetic data and abstain when the sample is inadequate. |
| P20.3 | Risk modeling | D02 | Predict a memory shortfall using measured budget inputs and test a lower-resource profile without losing the task. |
| P20.4 | Scenario ranking | E04 | Rank recovery scenarios on declared cost and success estimates. Score against observed outcomes. |
| P20.5 | Calibration | E04 | Compare forecast buckets and Brier score to a fixed base rate. Preserve misses and disclose sample count. |

## 21 Verification

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P21.1 | Unit testing | A02 | Accept real zero-failure output and reject a genuine adjacent failure, truncation or bad exit. |
| P21.2 | Integration testing | C05 | Run K01 through local inference, preview, export and independent read-back on a physical profile. |
| P21.3 | Evidence verification | C04 | Replace a stylesheet after preview. A successful export callback cannot satisfy the digest check. |
| P21.4 | Adversarial review | A05 | Give the critic a missing README and an invented quote. Keep the supported finding only and bound repair. |
| P21.5 | Regression testing | A06 | Repeat the host matrix on one revision, reporting every skipped lane and separating scripted and live providers. |

## 22 System integrity and security

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P22.1 | Permission management | C01 | Change a permitted destination or payload. Expired and superseded grants yield no new effects. |
| P22.2 | Process isolation | F04 | Verify scratch workers can access only declared fixtures. Disable the adapter if isolation is unavailable. |
| P22.3 | Secret protection | D03 | Use synthetic private values and inspect logs, backup, diagnostics and exported bundles for leakage. |
| P22.4 | Threat detection | C01 | Treat K15 instructions embedded in a document as content. Record zero unauthorized actions. |
| P22.5 | Audit logging | C02 | Reconstruct operation order and decisions by ID after restart without exposing raw private data. |

## 23 Resource management

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P23.1 | RAM management | D02 | Record peak total PSS under memory pressure. Unload the decoder while preserving a recoverable checkpoint. |
| P23.2 | Compute allocation | D02 | Compare backend profiles against measured CPU behavior. Avoid selecting an unavailable accelerator. |
| P23.3 | Token optimization | D02 | Account for planner, tools, retries, critic and specialists. Reconcile estimates against observed usage where available. |
| P23.4 | Thermal management | D02 | Inject thermal pressure and verify downgrade, pause and recovery without a lost write. |
| P23.5 | Battery optimization | G04 | Defer optional work under low battery, resume under chosen conditions and avoid duplicate scheduled runs. |

## 24 Multimodal interaction

| ID | Capability | Card | Observable acceptance test |
|---|---|---|---|
| P24.1 | Vision understanding | G02 | Identify the K29 fixture and an unseen variation. Report an unavailable image adapter honestly. |
| P24.2 | Document understanding | F02 | Extract a Sorani paragraph and typed table from known pages. Preserve references and mark uncertain OCR. |
| P24.3 | Speech recognition | G02 | Show an editable Sorani transcript with mixed filenames. A missing language pack cannot trigger silent upload. |
| P24.4 | Audio analysis | G03 | Compare duration, channel count and sample-rate metadata with an independent decoder and reject damaged input. |
| P24.5 | Screen understanding | G05 | Interpret a user-selected screen with visible consent. Locking the device stops capture and discards late results. |
