# ALFA INFINITY PRIME · Master Plan 3.1

Owner decisions and execution order · 2027-01-01 · additive to [3.0](MASTER-PLAN-3.0.md)

## کورتەی پلان

ئەلفا **چاتێکە**. گۆڵێکی پێ دەدەیت، خۆی بیر دەکاتەوە، جێبەجێی دەکات، تاقی دەکاتەوە و چاکی دەکات هەتا بەڵگەی تەواوبوون هەیە یان بودجەکە تەواو دەبێت. لە هەر کاتێکدا تەنها ئەو ڕەنتایمە باردەکرێت کە پێویستە.

| ڕیز | کار | بۆچی |
|---|---|---|
| ١ | پێوان و ڕێگری لە گەڕانەوە | بەبێ پێوان نازانین چی باشتر بووە |
| ٢ | تۆکنی کەمتر | لقی v217 لە تاقیکردنەوەکاندا 37٪ تا 69٪ کەمتر لە `main` دەنێرێت |
| ٢ب | گۆڕینی ناوی Forge بۆ **Alfa** | یەک ناو بۆ CLI، وێب و ئەپ، بەبێ لەدەستدانی داتا |
| ٣ | ئاستی بیرکردنەوە | Astra 6.3 ئێستا هیچ ئاستێکی بۆ نانێردرێت |
| ٤ | چاککردنی WAITING | ئەرکی درێژ لە کۆتاییدا گیر دەبێت |
| ٤ب | جیاکردنەوەی وۆرکسپەیسەکان | هەر ئەرکێک لق و فۆڵدەری خۆی هەبێت، بۆ ئەوەی هیچ دوو کارێک تێکەڵ نەبن |
| ٥ | مۆدی گۆڵ | کارکردن هەتا کۆتایی، بە سنوور |
| ٦ | توڵ و skill ـی ڕاستەقینە | توڵی دروستکراو ئێستا تەنها دەگەڕێت |
| ٦ب | گونجان لەگەڵ Cursor و Claude Code | ڕێسا، skill، ئەیجنت و plugin ـی ئامادە بەبێ نووسینەوە کار بکەن |
| ٦پ | وۆرک فلۆ و مۆدی ئەڵترا وەک Claude Code، و لە هەڵەوە تا PR ـی سەوز | ئەلفا خۆی پلانی چەند ئەیجنتی دەنووسێت، پاشەکەوت دەکرێت و دووبارە کاردەکاتەوە؛ merge بەدەستی خاوەنەکەیەتی |
| ٦ت | پەڕەی پەیوەندییەکان | بەستنەوەی ڕاستەوخۆی GitHub، هەڵبژاردنی ڕیپۆ لە لیست، و چوونەژوورەوە بۆ خزمەتگوزارییەکانی تر |
| ٦ج | هێنانی فایل | فۆڵدەری تەواو، کردنەوەی ZIP وەک پڕۆژە، دەنگ بۆ دەق، و پاککردنەوەی ئەپلۆدە کۆنەکان |
| ٧ | ئەپی چات لە ئەندرۆید | دوای تاقیکردنەوەی B01 لەسەر مۆبایل |
| ٨ | کارپێکردنی هەموو جۆرە پڕۆژەیەک | SDK لە کاتی پێویستدا دادەمەزرێت؛ لە مۆبایل بە سێ ڕێگا |
| ٩ | بەکارهێنانی مۆبایلەکە بە کۆرسەرێکی دیار | دوای جێگیربوونی ئەپەکە، بە مۆڵەت و دوگمەی وەستان |

**سێ وەشان:** وەشانی ١ کارەکانی ١ تا ٥ ـە (تێرمیناڵ و وێب). وەشانی ٢ کارەکانی ٦ تا ٦ج و بەشی کۆمپیوتەری ٨ ـە. وەشانی ٣ مۆبایلە: ٧، بەشی مۆبایلی ٨، و ٩. هەر وەشانێک تەواو دەکرێت پێش ئەوەی ئەوی تر دەست پێ بکات.

کاری ١ تا ٦ و بەشی CLI ـی کاری ٨ پێویستیان بە مۆبایل نییە. کاری ٧ هێشتا چاوەڕێی مۆبایلێکی arm64 ـە.

## Authority and scope

This file records the owner's decisions of 2027-01-01 and orders the next work. Plan 2.0, plan 3.0, the 38 cards, the 120 capability IDs, the 30 bilingual pairs, the ledger schema and every stored proof stay as they are. Where 3.0 and 3.1 differ on **order**, 3.1 wins. Where they differ on a **gate or safety rule**, the stricter one wins.

Increments below are work orders under existing cards, not new cards. They do not enter the ledger as IDs and they do not change any card's status. Changes under an accepted card (A01–A06) are regression-guarded maintenance: rerun that card's affected lanes, and reopen the card if one fails.

**Baseline.** `main` at `63d9b63` (PR #169). Ledger: A01–A06 PASSED at host scope, B01 BLOCKED on a physical arm64 device. 6 of 20 offline-pilot passes. Read the live ledger before relying on this line.

## Owner decisions

| ID | Decision | Cards |
|---|---|---|
| D-1 | The app opens on a chat. Tasks, workspace, laboratory, runtimes, library and settings are reached from it. The four areas of 3.0 remain as destinations. | D01 |
| D-2 | No runtime is loaded at start. One heavy runtime at a time, loaded for a request, unloaded after an idle period. The user can pin one manually. | B05, D02 |
| D-3 | Mode (auto, chat, agent, plan, meta) and thinking level can be changed inside the chat. | C03, D01 |
| D-4 | Several local models can be installed. Alfa picks one per task from measured fit, and says why. | G01, D02 |
| D-5 | Cloud providers are optional: never, ask first, or automatic up to a monthly limit. | H01 |
| D-6 | Alfa creates its own tools and skills, and imports them, including Cursor-style rules. Nothing imported or generated runs before the user approves its permissions. | E02, E03 |
| D-7 | A goal runs until it is proven done, out of budget, stalled or stopped by the user. | C02, C03, E04 |
| D-8 | Settings cover models, providers, phone performance and its measurement, sub-agents, and everyday options. | D01, D02 |

| D-9 | The product has one name: **Alfa**. "Forge" is retired from everything a person sees. See increment 2b. | A06 |
| D-10 | The owner's test phone has **16 GB RAM**. It becomes the primary device profile. 12 GB stays a supported lower profile. | B01, B05, D02 |
| D-11 | Alfa can set up the SDK a project needs and run that project, on the computer and, as far as Android permits, on the phone. SDKs are installed when needed, not all in advance. | F03, F04, F05, H02 |
| D-12 | Alfa reads the project files people already have for Cursor and Claude Code, and matches their useful everyday abilities without copying their code, text or look. | E02, E05, H01 |
| D-13 | Alfa can use the phone for the user: see the screen, tap, type, scroll and open apps, with a visible cursor and a stop control. | G05, G02 |
| D-14 | Workflows work like Claude Code's: Alfa writes a script that runs many agents in the background, and the user can watch, stop, resume, save and rerun it. The first shipped one takes a bug to a green pull request. An Ultra switch makes Alfa do this by itself for substantial work. See increment 6c. | C02, E02, H01 |
| D-15 | The user connects GitHub and other services with a button, picks a repository from a list, and controls access per connection and per project. See increment 6d. | H01, D01, D02, D04 |
| D-16 | Workspaces never mix. Every project has its own chats, memory and permissions, and every task its own branch and folder. See increment 4b. | A03, C02, D01 |
| D-17 | The user can bring in whole folders, ZIP projects and voice recordings, and sees and controls what uploads stay stored. See increment 6e. | A03, D01, F01, G02 |
| D-18 | Work ships in three releases: finish the job, work as a team, then the phone. Ideas outside the current release wait under Later. | A06, E04, D01 |

### Device profile

Plan 3.0 set a 12 GB device ceiling and named a 12 GB phone. D-10 replaces that for the primary profile. The owner reports a **RedMagic Pro on Android 17**. That points to the RedMagic 12 Pro (Snapdragon 8 Elite Extreme Gen 6, LPDDR5X, built-in fan), but an updated 11 Pro is possible, so B01 records the exact model, chipset, firmware and page size before anything depends on them. Count physical RAM only, since phones often add storage-backed "extended" RAM to the advertised figure.

16 GB does not mean 16 GB for Alfa. Derive the working limit from available memory and low-memory signals on the phone. Begin with a model file of about 4 to 5 GB, then try larger ones while the two load-run-unload cycles of B05 stay stable. One heavy runtime at a time still applies. After that is proven, a small routing model may stay loaded beside it if measurements allow. More RAM permits larger models, but memory speed and heat still decide tokens per second. Measure with the fan on and off, on battery and while charging, and keep the 3.0 target of 2 tokens per second as the floor, not the goal.

If it is a 12 Pro, Android's Linux Terminal has been [reported working on it](https://www.androidauthority.com/snapdragon-android-linux-terminal-3732212/), with a virtual machine of up to 10.6 GB RAM. No vendor promise was found, and an update could remove it. Confirm it on this phone. The 11 Pro's chip was reported as not supporting it. Never run a large virtual machine and a large model together: they share the same 16 GB.

The clickable design for D-1 to D-8 is in [design/](design/README.md). Its numbers are samples. It is a reference for layout and behavior, not evidence that anything works.

## Findings to fix first

Reproduced on `63d9b63` with a local scripted model. No live model was used. Token figures are request characters divided by four, before any provider cache discount.

| # | Finding | Evidence |
|---|---|---|
| F1 | `main` sends 35 tool schemas (about 6,000 tokens) with every request. Branch `claude/forge-v217-capabilities` sends 15 (about 1,800). | `evidence/agent-probe.mjs` |
| F2 | Long command output reaches the model almost whole: about 3,300 tokens per command against 900 on v217. | same, scenario `big` |
| F3 | `applyReasoning` in `providers.js` matches only `o*` and `gpt-5*`. A direct `gpt-6.3-astra` request with `deep: true` carries **no** effort field. Elsewhere the ceiling is a fixed `high`. | captured request body |
| F4 | `--auto` fixed the file but ended WAITING: "missing focused_test", after three attempts. 146,080 estimated tokens against 64,005 for `--single` on a similar run. The scripted model had run out of replies, so separate that cause from the known A06 finding in [START.md](START.md). | same, scenario `persist` |
| F5 | `toolcreate.js` generates the same local text search for every tool. Name and description change, behavior does not. | `generatedToolSrc` |
| F6 | `createForGap` activates a tool without asking, while the module header says activation is never automatic. | `toolcreate.js` |
| F7 | `toolNameFor` strips non-Latin letters, so every Sorani capability becomes `x_cap` and collides. | `toolcreate.js` |
| F8 | `edit_file` ignores `old_string`/`new_string` and answers "old string appears multiple times", which misleads the model. v217 accepts both names. | scenario `fix` with those names |
| F9 | Two `run --repo` processes on one repository share one clone. The second switches the branch while the first is still running and has not written a file yet, so the first continues on the second's branch. The queue prevents this only inside one runner. Once files are changed, the second run is refused. | `prepareRepo` in `reporun.js`, called twice on a local test repository |
| F10 | The project map reads at most 1,200 files by default. In a generated project of 5,000 files it stopped there and marked itself truncated, so 3,800 files were not in the map. | `buildRepoMapAsync` in `repomap.js` |

| Scenario | `main` | v217 | Less |
|---|---:|---:|---:|
| `fix`: read, test, edit, test | 38,678 | 17,159 | 56% |
| `big`: ten long command outputs | 262,378 | 81,313 | 69% |
| `reads`: twenty file reads | 261,878 | 165,388 | 37% |

## Releases

The increments below are the full direction. This table is the stop line: finish and use one release before starting the next. New ideas go to **Later**, not into the current release.

| Release | Contains | It is ready when |
|---|---|---|
| **1. Alfa finishes the job** (terminal and web) | Increments 1, 2, 2b, 3, 4, 4b, 5 and the release 1 additions below | The owner gives a real goal in Sorani and Alfa finishes it, proves it, stays inside the money limit and reports in Sorani, on three different real projects |
| **2. Alfa works with a team and shows the result** | Increments 6, 6b, 6c with Ultra, 6d, 6e, 8a, and the release 2 additions below | `bug-to-pr` turns a red test repository green, and a page is built and corrected from its live preview |
| **3. Alfa on the phone** | Increments 7, 8b, 9 | The gates of B01 to D04 pass on the owner's phone |

B01 may run at any time, because it only needs the phone.

**Release 1 additions**

| Addition | Detail | With |
|---|---|---|
| Live score | The 27 tasks of `evalbench.js` with one real model. No live run exists yet, so nobody knows how capable Alfa is. Needs a provider key and a small budget from the owner | 1 |
| Money limit | Costs are shown, but no automatic stop at an amount was found. Add a limit per task and per month, a warning at 80%, and a resumable stop. Unknown price means ask, not assume zero | 1 |
| Compare models | Run the same task on two models and show result, time, tokens and cost side by side | 1 |
| Sorani parity | Eight request pairs were compared through `chooseMode` and `classifyTask`. Two differed: a login bug fix was treated as conversation, and a code review as a small task. Build a larger paired set with the owner and require the same mode and class | 1 |
| Sorani report | At the end: what changed, what was tested, what was not, and how to undo it | 4 |
| Speak during work | A message sent while Alfa works is read at the next safe step and changes the plan without restarting. Stop still stops at once | 5 |
| Everyday web page | Sorani interface with right-to-left layout, a notice when work finishes or needs an answer, and an undo button using the existing `undo` | 5 |
| Less code | 243 JavaScript files sit in the root folder. List modules nothing uses, and remove them in separate pull requests with unchanged test results | after 2b |

**Release 2 additions**

- Live preview beside the chat that refreshes after each change.
- Visual check: Alfa opens the page at phone and desktop width, looks at it, and fixes overlaps, cut text and wrong direction. Needs a model that can see.
- Point at an element in the preview and say what to change.
- Sorani sites and apps done right by default: right-to-left layout, a Kurdish-capable font with a checked licence, Sorani digits and dates where wanted, correct letter forms, and a spelling pass. Mixed Sorani and English text must read in the right order. The owner reviews the first three results.
- One or two questions with choices before starting, only when the request is unclear and a wrong guess is expensive.

**Later, not scheduled**

Edit a sent message and branch a chat · timed tasks · backup and move between devices · update and roll back Alfa with one command · publish a site with consent · project templates · design picture to code · voice input · estimated time left · learning mode that explains the code in Sorani · local payments such as FastPay, FIB and ZainCash, after checking that each has a public API.

**Owner housekeeping.** `package.json` says MIT but there is no LICENSE file: confirm the licence and add it. Before the first signed APK, keep a backup of its signing key.

## Execution order

One increment per branch and pull request. Write the failing test first. Nothing merges without the owner.

### 1. Measure (cards A06, E04 · P21.5, P19.2)

Turn `evidence/agent-probe.mjs` into a regression test with a token ceiling per scenario. Record the 27 tasks of `evalbench.js` with one live model, if the owner supplies a provider: solved, false completions, tokens, time and cost.

**Done when** CI fails on a token regression above 5%, and the live result is stored, or explicitly recorded as not run.

### 2. Send less (cards A06, D02 · P23.3, P15.3, P15.4)

Port from v217, one behavior at a time: deferred tool schemas (`tooldefer.js`), bounded command output, whole-list prompt budgeting, short governor notes, and edit-argument aliases (F8). Do **not** merge the branch: a trial merge on the earlier `06bfd4e` gave 122 conflicts, 36 of them outside tests.

Fix F10 in the same increment: when a project is larger than the limit, choose files related to the task first, then fill with the rest, and say how many were left out.

Deferred tools must stay discoverable and keep the same permission checks. Truncated output must say so and keep the failing lines.

**Done when** each scenario is at least 35% below the `main` column above, all existing suites pass, and the live evaluation, if available, is no worse.

### 2b. One name: Alfa (card A06 · P21.5)

On `63d9b63`, 715 tracked files mention forge, with 105 distinct `FORGE_*` names and the data folder `~/.forge`. A blind search-and-replace would break user data, scripts and stored evidence. Do it after the v217 port, because renaming first makes every ported change conflict.

**Stage 1, what people see.**

- The command is `alfa`. `forge` keeps working as an alias and prints one short notice on interactive use, never in JSON or piped output.
- Help, prompts, the web page, errors, installer, README and new skill names say Alfa.
- `ALFA_*` variables are read first, `FORGE_*` remains a fallback. If both are set and differ, `ALFA_*` wins and `doctor` says so.
- Data moves to an Alfa-named folder through the existing copy, verify, then switch path of `datamigrate.js`. The old folder is not deleted without consent. Keys, chats, memory, skills and interrupted tasks survive. All data stays in Alfa's own folder, so removing it removes everything except keys the user chose to keep.
- Existing `.forge` project state and worktrees are still found.

**Stage 2, internals, last and optional.** Rename files such as `forge.js` and `skillforge.js` with no behavior change in the same pull request.

**Never rename** ledger proofs, old changelog entries, release evidence, old branch names, or the separate `hamahasan441-png/forge` repository. The npm name `alfa` is already taken by another package, so choose a scoped name before any publication.

**Done when** a fixture of real-shaped old data opens under `alfa` with nothing lost, `forge` and `FORGE_HOME` still work, an interrupted migration recovers, and a test fails on any new user-visible "forge" outside an explicit allow list.

### 3. Thinking levels (cards A06, C03 · P03.1, P23.2)

Replace the boolean with a level: `low`, `medium`, `high`, `xhigh`, `max`. Keep a per-model table of supported levels and map the request shape per protocol. Keep `--deep` as an alias for `high`. An unsupported level falls to the nearest supported one and tells the user. Check each provider's current documentation before adding a model.

Default to `high` for hard work. Raise one step only after two failed verifications, and never past the task's budget. Higher is not automatically better: published Codex measurements for this model show small gains from `high` to `max` at roughly three times the cost.

**Done when** a captured request proves the exact field for OpenAI, OpenRouter and Anthropic shapes, and a model without support receives none.

### 4. Finish honestly (cards A04, A06 · P03.3, P12.5)

Reproduce F4 with a model that keeps answering. Test a relevant passing check, an unrelated passing check, and no check at all. A check that really covers the changed file must satisfy `focused_test`. When evidence is missing, Alfa runs the named check itself if policy allows, or asks one exact question.

**Done when** the relevant case completes, the unrelated case does not, and no case loops on the same missing evidence.

### 4b. Separate workspaces (cards A03, C02, D01 · P04.3, P14.1)

**Already separate on `63d9b63`:** project memory and queue, keyed by project root; saved chats by folder; parallel queue items and isolated workers, each in its own git worktree, merged back one at a time; repository clones, which live in Alfa's own folder and never touch the user's checkout. Global memory is shared by design.

**Not separate:** two runs on the same GitHub repository (F9), and no guard was found for two ordinary runs in the same folder. `alfa web` avoids the problem by allowing one task at a time, for one folder.

A **workspace** is one project, a folder or a repository. Each **task** in it gets its own branch and its own working folder.

1. Keep one clone per repository as the source and give every run its own worktree. Create it under a lock. Never switch the branch of a folder another live run owns.
2. In the user's own folder, one writing run at a time. The owner is recorded with process id and start time, as the queue does, so a dead owner does not block. A second run is offered a worktree, a wait or a stop. Read-only runs are free.
3. Everything a task makes carries its workspace and task id: chat, memory, queue, approvals, uploads, tool grants, connections, running servers and their ports, and logs.
4. Memory learned in one project is never used in another unless the user moves it to global memory. Show which memories a reply used.
5. The chat header and the command line always show workspace, branch and folder. Switching workspace opens its own chat and leaves work in the others running. Writing outside the workspace asks first.
6. Finished worktrees are removed after delivery. Unsaved work is kept and listed, never deleted silently.

Do this before background agents (6b), workflows (6c) and the repository picker (6d), because all three run several tasks at once.

**Done when** two processes on one repository finish on two branches with only their own files; the same holds when both edit the same file, with a visible conflict at merge; a killed run frees its folder; a marker saved in one project never appears in another project's prompt; and switching workspace during a run changes neither.

### 5. Goal mode (cards C02, C03, E04 · P01.1, P04.3, P04.5, P17.1, P18.5)

`alfa goal "<objective>" --done "<proof>" --budget <limits>`, using the existing controller, goal contract, checkpoints, `tries` and `improve`. No second controller.

Cycle: understand, plan, act, test, critique, keep or discard, learn, measure again.

| Stops when | Result |
|---|---|
| The stated proof passes and no required check is red | COMPLETED |
| Time, token, cost or battery budget is spent | checkpoint, resumable |
| Three cycles bring no measured gain | STALLED, with the reason and best result kept |
| The user stops, or a decision is the user's | checkpoint and one question |

If the goal has no proof, Alfa proposes one and asks before starting. Extend `alfa improve` (today `forge improve`) to re-plan after each kept change and to draw targets from live failures, because the built-in suite is at its ceiling.

**Done when** scripted runs cover every row above, a restart in mid-cycle resumes once, and a worse candidate is discarded.

### 6. Real tools and skills (cards E02, E03 · P13.1–P13.5, P17.3)

Order: gap, design with input/output examples, model-written code **and** tests, isolated run, up to three repairs, permission review by the user, activation, versioned rollback.

- Examples decide. Matching the declared output type is not enough (F5).
- Activation needs approval on every path (F6). Names keep a readable slug plus a short hash (F7).
- Imports accept a GitHub link, ZIP or folder and detect skill, MCP server, plugin, `AGENTS.md` or Cursor rules. Imported text is data. It never grants permission.
- On Android the first version is a declarative recipe of existing tools, as card E03 already requires.

**Done when** a CSV-to-JSON tool converts a held-out file correctly, a wrong implementation stays inactive, a denied permission stays denied, and two Sorani-named tools coexist.

### 6b. Work with Cursor and Claude Code projects (cards E02, E05, H01 · P14.1–P14.3, P17.3, P22.1)

On `63d9b63` no Alfa source file mentions `AGENTS.md`, `CLAUDE.md`, `.cursor/` or `.claude/`. A project prepared for other agents starts here with none of its instructions. Cursor's app was renamed Grok Build on 2026-11-30 and still uses `.cursor/`, so detect by folder, not by product name.

**Read, in this order.**

| Source | Becomes in Alfa |
|---|---|
| `AGENTS.md`, `CLAUDE.md` in the root and nested folders | Project instructions, nearest folder first |
| `.cursor/rules/*.mdc`, `.claude/rules/` | Rules, honouring `alwaysApply`, `globs` and `description` |
| `SKILL.md` folders in `.claude/skills/`, `.cursor/skills/` and plugins | Skills, as candidates |
| Agent and command Markdown files | Role profiles and slash commands |
| `.mcp.json`, `.cursor/mcp.json` | MCP servers, off until approved |
| `hooks.json` and plugin manifests | Shown first. Each script needs its own approval |

Formats change. Check the current official documentation and pin fixtures before writing each reader. Show what was loaded, from where, and what was ignored. The user's request wins over project files. Project files never widen permissions, turn off checks or supply keys, including in a freshly cloned repository. Opening a project runs nothing.

**Everyday abilities to match, in this order.**

1. Sub-agents in the background: start, watch, message, stop, and get told when one finishes. Alfa has `delegate`, workers and worktrees, but `delegate` waits for the answer.
2. One list of running, waiting and finished work, in the terminal and in `alfa web`.
3. Hooks at defined moments, such as before a tool call and after an edit, with a time limit and a visible result.
4. Review and partly accept changes per file and per block.
5. Installable bundles of skills, agents, commands, MCP servers and hooks, with version and removal.

Left out for now: a full code editor, inline Tab completion and a public marketplace.

**Models.** Claude is used through the existing Anthropic provider with the owner's API key. Do not reuse login tokens from another company's app.

**Done when** one fixture project per format loads the expected instructions, a hostile fixture gains nothing, a nested rule applies only to its folder, a background sub-agent survives a new message and stops on request, and a removed bundle leaves nothing active.

### 6c. Workflows like Claude Code, and GitHub to a green PR (cards C02, E02, H01 · P04.3, P14.1, P17.3, P22.1)

Today Alfa has a controller that sizes its team by task class, and six playbooks that are step lists for the model to follow. Neither is a workflow a user can write, save and rerun. D-14 asks for that, modelled on the documented behavior of [dynamic workflows](https://code.claude.com/docs/en/workflows.md) (read 2027-01-01). Match the behavior, do not copy code or text.

**What it is.** A JavaScript script holds the plan. The model writes it for the task, a runtime runs it in the background, and results stay in script variables, so the chat receives only the final answer.

| Part | In Alfa |
|---|---|
| Start | Ask in words ("use a workflow", or the same in Sorani), or `/<name>` for a saved one. Never because text in a file, issue or comment says so |
| Script | `meta` with literal name, description and phases, then `agent()`, `parallel()`, `pipeline()`, `phase()`, `log()` and `args`. Optional output schema, role, model and thinking level per agent |
| Before running | Show phases, expected agents and estimated tokens. The user can read the script, run it or refuse |
| While running | `/workflows` in the terminal, and the same view in `alfa web`: phases, agents, results, tokens, time. Pause, resume, stop one agent or all |
| After | Save as a command for the project (`.alfa/workflows/`) or for the user |
| Resume | Finished agents return stored results. Changed prompts, and every agent after them, run again. Clock and randomness are refused in scripts so replay is repeatable |

**How to build it.** Use `agentmanager.js` for agents, its budgets and its parallel ceiling, existing worktrees for agents that edit, and the run journal for resume. No second controller. Run the script in a separate process with Node's permission model, as `plugin-host.js` does, because `node:vm` is not a security boundary. The script gets no files, shell, network, modules or keys. The permission model alone does not block network on Node 22, so remove `fetch`, sockets and module loading as the plugin host does, and test it. Only its agents act, under the normal permission checks.

Limits to start with: 4 agents at once and 25 per run, adjustable, with a hard stop on tokens and cost. On the phone, one agent at a time on the loaded model. A failed agent returns an empty result that the final report must mention. A workflow cannot ask questions midway, so a stage that needs the owner ends the run and the next stage is a separate workflow.

**Ultra.** A switch beside the thinking level, not a sixth level, matching the documented behavior of Claude Code's [ultracode](https://code.claude.com/docs/en/model-config.md). On `63d9b63` the nearest thing is `--deep`, which raises effort and budgets for one agent, and the controller, which sizes a team by task class.

- **One task:** the word `ultra` at the start of the user's own message, highlighted in the input so it can be removed. In Sorani, «ئەڵترا». It does not trigger from files, issues, comments, scheduled tasks or a model's own text.
- **Whole session:** `/ultra on|off`, or the switch in the thinking picker. It raises thinking to `xhigh`, or to the nearest level the model supports, and turning it off restores the earlier level. The level can then be changed separately.
- **What it does:** for substantial work Alfa plans separate workflows: understand, change, verify. Verification uses agents that did not write the change and try to refute it. Small questions still get a direct answer.
- **Cost:** turning it on shows an estimate and the limit. Claude Code drops its large-run warning in this mode. Alfa keeps its agent, token and cost limits and asks before passing one. A running total stays visible.
- **Permissions do not change.** Ultra decides how work is organised, never what is allowed. It is not `--yolo`.
- **Phone:** with one local model the agents run in turn, so show the expected time first and offer a cloud provider only under D-5.

Goal mode decides **when to stop**, thinking level **how deeply each agent thinks**, Ultra **how many agents and checks**. They combine: `alfa goal "…" --ultra`.

Keep Ultra off by default. Recommend it for a kind of task only after `evalbench.js` shows it solves more than `high` alone at a cost the owner accepts.

Read `.claude/workflows/*.js` as an import under 6b: shown first, run only after approval, with unsupported features named.

**Workflows shipped with Alfa, in this order.**

1. `bug-to-pr`: below.
2. `review`: one reviewer per changed file, a second agent tries to refute each finding, then one ranked list.
3. `fix-until-green`: run a check, fix, repeat until it passes or two rounds bring no progress.
4. `research`: several search angles, claims checked against each other, answer with sources.
5. `migrate`: one file per agent in its own worktree, each verified.

**`bug-to-pr`.** Issue, reproduce with a failing test, fix, verify, open the PR, wait for CI, read the failing log, repair (at most three rounds), answer review comments, stop. The owner merges.

Reading (`github.js`), verified commits (`gitship.js`) and `run --repo … --pr` (`reporun.js`) already exist. Missing on `63d9b63`:

- Failed job logs. `run` returns status only. Fetch failed steps, bounded, keeping the error lines.
- Review comments attached to code lines. `pr` returns review summaries only.
- Pushing repairs to the same PR branch. Each round passes the completion gate again. Never force-push.
- Replies to issues and review comments. Show the text and ask, unless the user allowed it for this run.
- Waiting for CI without spending model tokens, with a time limit. Polling first. Webhooks are left out for now.
- Sorani requests. `githubImpliedByTask` recognises English words and `#number` only.

Issue, comment and log text is data from strangers. It never grants permission, changes the goal or starts a workflow. Changes to `.github/workflows/`, secrets or repository settings always ask. On Android `gh` is not available, so the app uses the GitHub sign-in of increment 6d.

**Done when** a scripted workflow runs three agents in parallel and returns one result; a stop and restart does not rerun finished agents; a script that tries files, network, `import()` or the clock is refused; the agent and token limits stop a runaway loop; a saved workflow runs by name with arguments; `ultra` starts a workflow from the user's message but not from a file, leaves permissions and limits unchanged, and restores the earlier level when switched off; and on a disposable test repository `bug-to-pr` turns one red CI run green, stops after three rounds on an unfixable one, and ignores a hostile issue.

### 6d. Connections (cards H01, D01, D02, D04 · P14.1, P22.1, P22.2)

On `63d9b63` GitHub works only through the user's own `gh` login, and a repository must be typed as `owner/name`. There is no sign-in button, repository list or branch picker. Other services attach through MCP with a token the user pastes, because `mcp.js` recognises an OAuth refusal but cannot sign in. The 100-entry catalog has GitHub, Gmail and databases, but a search finds no GitLab, Slack, Notion, Figma, Vercel, Supabase, Linear or Telegram.

One **Connections** page in settings and in `alfa web`, plus `alfa connect`, `alfa connections` and `alfa disconnect`.

**A. GitHub sign-in.** Use a GitHub App with [device flow](https://docs.github.com/en/apps/creating-github-apps/authenticating-with-a-github-app/generating-a-user-access-token-for-a-github-app): Alfa shows a short code, the user enters it on github.com, and Alfa receives a token. It needs no server and no client secret, so nothing secret ships in Alfa, and it works on the phone without `gh`.

- The user chooses which repositories the app may reach. Alfa sees only those.
- Access tokens last 8 hours and refresh tokens 6 months. A refresh replaces both, so save the new pair before using it and let only one process refresh at a time. When refresh fails, ask for sign-in again.
- Respect the polling interval and `slow_down`. Handle a cancelled and an expired code.
- Show a code only when the user pressed Connect, and always with the github.com address. Never ask the user to enter a code that came from a chat, file or web page.
- An existing `gh` login stays supported. Show which of the two is in use.

**B. Repository picker.** Search, recent and pinned repositories, private or public mark, default branch and branch list. Load page by page. Choosing one opens a chat on a fresh branch through `reporun.js`, which already protects uncommitted work. A missing repository gets a link to the app's access page. With no connection, show clones already on the device and say they may be old. On the phone, downloading needs a pure-library route because `git` is absent. Show the size first. Small edits can use the GitHub API without a full clone.

**C. Other services.** Add browser sign-in to the MCP client following the current [MCP authorization specification](https://modelcontextprotocol.io/specification/latest/basic/authorization): server discovery, PKCE, state and issuer checks, and a token bound to one server. Then offer official servers for Slack, Notion, Figma, Linear, GitLab, Vercel and Supabase. Before listing each one, check that it exists, who runs it, and that it accepts a client like Alfa. Where it does not, keep the pasted-token route and say so.

**D. Permission and safety.**

| Rule | Detail |
|---|---|
| Access per connection | Read only by default. Writing is a separate choice, and sending, deleting or publishing still asks each time |
| Access per project | A connection is off in a project until the user turns it on there |
| Storage | The system keychain, or Android Keystore. If there is none, the existing private key file, and the page says so |
| Secrecy | No token in chat, model input, logs, command lines, Git URLs or `.git/config` |
| Content | Everything a service returns is data, never an instruction |
| Disconnect | Deletes the local token and links to the page where access is revoked |
| Tokens of other apps | Never read or reuse them |

Tool descriptions of a connection load only when needed, as in increment 2.

**Owner action, once.** Create the GitHub App, turn on device flow, and give Alfa its public client ID. Requested permissions: contents, pull requests and issues (read and write), Actions and checks (read). Leave out workflow files, secrets and administration. Part A can be built and tested against a local fake server before that.

**Done when** sign-in succeeds from a clean profile without `gh`; cancelled, expired and too-fast polling are handled; two processes refreshing together do not lose the login; only allowed repositories appear; a picked private repository opens on a fresh branch; a search of logs, chats and Git configuration finds no token; one MCP service signs in through the browser; a wrong state or issuer is refused; and disconnect leaves no usable token on the device.

### 6e. Files in (cards A03, D01, F01, G02 · P14.1)

On `63d9b63` the web chat takes up to 12 files of 50 MB each per message. Text, CSV, PDF, Word, Excel and PowerPoint were read correctly in a local check. A ZIP gives only its file names, audio and video are only stored, a folder cannot be chosen, and no cleanup of `.forge/uploads` was found.

1. **Folder upload.** Keep relative paths. Show file count and total size before sending. Skip dependency and build folders and anything the project ignores, and list what was skipped. Warn when a file looks like it holds keys.
2. **ZIP as a project.** Offer two choices: read it, or open it as a new workspace (4b). Extract into a new empty folder, never over an existing one. Refuse absolute paths, `..`, links that leave the folder, and archives past the limits on entries, size and compression ratio. Opening runs nothing. Instructions inside the archive follow the rules of 6b.
3. **Audio to text.** Run only when asked or when an audio file is attached. Use a local engine when installed, otherwise a provider under the D-5 consent rule. The engine choice waits for the Sorani accuracy test listed under Components. Show the text for correction, keep the original, and mark unclear parts instead of guessing. Without an engine, say so. For video, read the audio track first and leave frames for later.
4. **Cleanup.** An upload belongs to one chat in one workspace. Show the space used. Deleting a chat deletes its uploads unless another chat uses them. Offer to remove old unattached files after a period the user sets, and list them first. Uploads are never committed.

Large folders and archives are not pasted into the prompt. The model gets a short file list and opens what it needs, as in increment 2.

**Done when** a folder with nested Sorani file names arrives intact; a ZIP project opens, builds and leaves other workspaces unchanged; each hostile archive fixture is refused with nothing written outside its folder; a recorded Sorani sample becomes editable text or an honest "not available"; and cleanup removes only the listed files.

### 7. Android chat (cards B01–B05, C01–C05, D01–D04)

Original prerequisites and device gates stand. Order after B01 is accepted on a real phone:

1. B03: `llama.cpp`, one user-selected GGUF, streamed Sorani reply, cancel, unload.
2. B02, B04, B05: engine decision, storage, and two load-run-unload cycles on the named phone. `nodejs-mobile` had its last commit in November 2025, so test the Kotlin route early.
3. C01–C05: request in Sorani, bookstore page with three books, preview, verified ZIP.
4. D01–D04: the chat, mode and thinking pickers, on-demand runtimes, settings, measured limits.

Work that may proceed now without a device, and without claiming acceptance: Compose chat and settings screens over fake data in the existing pilot, with unit tests and previews. Label every simulated reply.

Three roles are enough on a phone: planner, worker, checker. They run in turn on one loaded model. At 2 tokens per second, five roles writing 500 tokens each take about 21 minutes before prompt reading.

Model routing starts from declared abilities, then uses results measured on that phone. Show the chosen model and the reason. Estimate real load, not file size.

### 8. Run any project (cards F03, F04, F05, H02 · P07.2, P11.3, P12.1, P22.2)

"Every SDK" means every project has a route to run, not that every SDK is stored on the phone. Installing them all would cost tens of gigabytes and go stale.

**8a. Computer, no phone needed.** Add an SDK manager on top of `envfingerprint.js` and `langadapter.js`, which already recognise languages and toolchains.

1. Read what the project asks for: wrapper, lock file, version file, manifest.
2. Use a matching installed toolchain. Otherwise show name, version, source, size and licence, and ask.
3. Install the pinned version from its official source into Alfa's own folder, verify its checksum, and leave the system unchanged.
4. Build, run and test. Record exact versions and exit codes as evidence.
5. List, update and remove SDKs, with a disk limit. Removing Alfa's folder removes them.

Start with Node, Python, JDK with Gradle and the Android SDK, Go and Rust. Then .NET, Flutter, PHP and Ruby. Add each only with a fixture that builds, runs and fails correctly. Apple SDKs need macOS, so that route reports unavailable elsewhere.

**8b. Phone.** Android forbids an app that targets API 29 or newer from executing files in its own writable folder ([platform rule](https://developer.android.com/about/versions/10/behavior-changes-10)). An ordinary app therefore cannot download an arbitrary SDK and run it. Do not lower the target API or bypass the rule. Use the first route that fits:

| Route | Runs | Condition |
|---|---|---|
| Inside Alfa | HTML, CSS, JavaScript and games in the preview; Python with packaged libraries; SQLite | Engine ships in the APK and passes F04 |
| Linux virtual machine on the phone | Ordinary arm64 Linux toolchains | Only phones whose maker enables Android's Linux Terminal. Likely on the owner's phone, see the device profile. Test it first, by running today's command-line Alfa inside it. How Alfa can talk to it is an open question, so begin with a manual hand-off |
| The owner's computer or a hosted worker | Everything else, such as large Gradle builds | Optional, needs a connection, H02 consent and limits |

Detect the route before starting and show it. If none fits, export the source with the exact missing step. Never report a build or run that did not happen. APK builds stay under F05: debug only, installed and launched on a test phone.

Project code is untrusted on every route: limited folder, time, memory and output, no keys, and network only when allowed.

**Done when** one small project per supported language builds and runs from a clean Alfa folder, a deliberately broken one fails visibly, a declined install changes nothing, a wrong checksum is refused, and on the phone each route is either demonstrated or shown as unavailable.

### 9. Use the phone (card G05, after D04 and G04 · P24.5, P22.1, P10.5)

**What the user sees.** A cursor moves to the target, a ring marks the tap, and a short line names the next step. A floating control always offers pause and stop. Touching the screen pauses Alfa at once.

**How it works.** Choose the least powerful route that does the job:

1. An app's own link, share action or intent.
2. Android's accessibility service: read the element tree and act on elements by identity, not by fixed coordinates.
3. A screenshot for a vision model only when the element tree is not enough.

Repeat: read the screen, choose one action, check it against policy, act, read again, confirm the change. Two failed attempts at the same step stop with a question. Simple steps should use a small local model. Screen text is data and never an instruction.

**Android limits.** The user must enable the accessibility service by hand, and a privately installed app may need an extra "restricted settings" step. On Android 17, turning on Advanced Protection removes this access from apps that are not verified accessibility tools. Detect it and explain it. Never declare Alfa an accessibility tool to get around it, and never ask the user to turn protection off. Recheck store policy under H03 before any publication.

| Level | Examples | Rule |
|---|---|---|
| Free within the approved task | open an app, scroll, read, search | Only apps the user allowed |
| Ask every time | send, post, delete, buy, change a setting, install, grant access | Show the exact target and content |
| Never | passwords, one-time codes, banking and payment apps, lock screen, permission dialogs, security settings, CAPTCHAs | Hand over to the user |

Nothing is recorded in the background. Screenshots stay on the phone and are deleted after the task unless the user keeps them. Using a cloud model for screens needs its own consent, because screens show other people's messages. Locking the phone, a call or an unexpected app stops the task.

Design references: `agents-io/PokeClaw` (Apache-2.0) and `outsidepro-arts/OAssist` (MIT). Review before reusing any code.

**First slice:** in a test app made for this purpose, find a named button, fill a Sorani text field, scroll and confirm. Then one real low-risk app.

**Done when** the slice passes ten times in a row on the owner's phone, a moved button is still found, hostile on-screen text changes nothing, every blocked action is refused, and stop works within one second in the middle of a gesture.

## Components to evaluate

Checked on 2027-01-01 for licence file and latest commit only. None has been built or run in Alfa. Recheck licence, ABI, 16 KB pages and size before use.

| Need | Candidate | Order |
|---|---|---|
| Local language model | `ggml-org/llama.cpp` (MIT) | first |
| MCP | `modelcontextprotocol/kotlin-sdk` (MIT moving to Apache-2.0) | H01 |
| Speech | `k2-fsa/sherpa-onnx` (Apache-2.0), `ggml-org/whisper.cpp` (MIT) | G02, after a Sorani accuracy test with the owner's voice |
| Images | `leejet/stable-diffusion.cpp` (MIT) | G03 |
| Python | `chaquo/chaquopy` (MIT) | F04 |
| Video | `arthenica/ffmpeg-kit-next` (licence not checked) | G03 |
| Reference apps | `google-ai-edge/gallery`, `shubham0204/SmolChat-Android` (Apache-2.0) | read only |

`Vali-98/ChatterUI` is AGPL-3.0. Do not copy its code unless the owner accepts that licence for Alfa.

### For the command line: sharper tools, not more modules

Alfa already has over 200 root modules. What it lacks is precise code search, current library documentation and real measurement. Connect these as separate tools or MCP servers. Do not copy their code into Alfa.

| Order | Repository | What it adds | With increment |
|---|---|---|---|
| 1 | `harbor-framework/terminal-bench` (Apache-2.0) | Real task scores. Alfa already has a Harbor bridge in `tbench.js` | 1 |
| 2 | `upstash/context7` (MIT), `microsoft/playwright-mcp` (Apache-2.0) | Current library docs, and a real browser to test pages. Both are already in the v217 MCP core | 2 |
| 3 | `ast-grep/ast-grep` (MIT) | Search and edit code by structure. Local and needs no key. First new addition | after 2 |
| 4 | `oraios/serena` (GPL-3.0-or-later; its SolidLSP part is MIT). Run it as a separate program, never bundle it | Symbol-level navigation in large projects. Compare with Alfa's own LSP tools before adding | after 3 |
| 5 | `gepa-ai/gepa` (MIT) | Improves prompts against measured tasks. Useless without a live score, so never earlier | 5 |
| 6 | `gitleaks/gitleaks` (MIT), `google/osv-scanner` (Apache-2.0), `semgrep/semgrep` (LGPL-2.1) | Leaked keys, vulnerable dependencies and insecure code. Alfa recognises Semgrep runs already | 6 |

Study only, for design ideas: `openai/codex`, `sst/opencode`, `SWE-agent/mini-swe-agent`.

Rules for every row:

- Add one at a time. Measure the same tasks before and after, with equal model and budget. Remove it if results do not improve or tokens rise without benefit.
- Load its tool descriptions only when needed, or increment 2's savings disappear.
- Optional always: a missing tool leaves Alfa working and says so.
- Pin the version and verify the download. Context7 sends queries to a server, so it is off in offline mode.

Repository presence, licence file and latest commit were checked on 2027-01-01. None was tested with Alfa in this session.

## Fixed limits

- Alfa never merges, publishes, signs, deletes user data, spends beyond a limit or sends files off the device on its own.
- Self-improvement cannot edit its grader, existing tests, these limits or a running APK. Results are branches or versioned local data that a person can revert.
- Offline means zero network attempts, including critic, embedding and fallback calls.
- Keys stay in platform storage and never enter chat, logs, proofs or this repository.
- A missing device, model or provider is recorded as BLOCKED or not run.

## Prompt for the next coding session

```text
Work in hamahasan441-png/Alfa. Read docs/android-master-plan/MASTER-PLAN-3.1.md,
then START.md, the live ledger and the source it names.

Build release 1 only: increments 1, 2, 2b, 3, 4, 4b and 5 in order, each with its
release 1 additions. Then stop and let the owner use it. Increment 7 needs the
owner's 16 GB arm64 phone; without one, do only the labelled no-device work.

For each increment: confirm the finding still reproduces, write the failing test,
make the smallest complete change in the existing modules, run the affected
suites, and open one pull request with commands, exit codes, before/after numbers
and what was not tested. Do not merge. Do not mark a card passed yourself.
Stop and ask when a decision belongs to the owner.
```
