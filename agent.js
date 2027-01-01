/**
 * forge — agent loop (tool-using coding agent, zero dependencies)
 *
 * v16: parallel tool execution (read-only tools concurrent, write tools
 * serialized), canonical tool_calls history, --plan mode (read-only planning
 * pass), git_status/apply_patch awareness.
 *
 * v20:
 *   - delegate is correctly a READ-ONLY tool: plan-mode agents can delegate
 *     research; sub-agents cannot (depth cap 2 stays)
 *   - delegate sub-agents get ROLE directives (researcher/reviewer/tester/
 *     security/coder) and run under a timeout + concurrency cap
 *   - context-overflow recovery: a 400 "context too large" triggers shrink +
 *     compact + one bounded retry instead of killing the task
 *   - project profile + relevant memory + learned fixes are injected into the
 *     system prompt (context engine) instead of raw memory dumps
 *   - adaptive effort: profile auto → deep thinking for complex tasks
 *   - Retry-After honored on transient provider errors
 * v23 hardening:
 *   - runAgent accepts explicit taskId, runId, segmentId, nodeId (exact DAG identity)
 *   - every execution event carries taskId, runId, segmentId, nodeId, toolCallId
 *   - deterministic node execution via executeNode/markCompleted
 */
import { chatOnce, budgetText, retryWaitMs, retryText, paceText, ProviderError, fallbackChain, isFailoverWorthy, nextCompatibleFallback, cacheHealth, providerInScope, listedThinking } from "./providers.js"
import { readHealth, recordHealth } from "./health.js"
import { buildLevel2Brief } from "./autonomy-level2.js"
import { makeToolContext, WRITE_TOOLS, BUILTIN_TOOL_NAMES, hasWriteRedirection, getProcessManager, renderFindings, isReadOnlyViolation, verificationAllows, readOnlyOpts } from "./tools.js"
import { summarizeForHistory } from "./context.js"
import { injectPendingVision } from "./vision.js"
import { loadToolPlugins } from "./plugins.js"
import { loadActiveCreatedTools, listToolLife, considerCreateForGaps } from "./toolcreate.js"
import { capabilityCoverage, capabilitiesImpliedByTask, defaultRegistry } from "./capabilities.js" // v97 §33 ladder
import { cachedInventoryTools, configuredServers } from "./mcplite.js"
import { formatSelection } from "./capfabric.js"
import { selectForTurn } from "./capindex.js"
import { recommendForGaps, formatRecommendations, formatRoute } from "./caproute.js"
import { recordRunOutcomes } from "./caplearn.js"
import { createLspSession, autostartAvailability, serverForFile } from "./lsp.js"
import { shortHash, fenceToolResult, fenceEnabled, UNTRUSTED_CONTENT_RULE } from "./contentfence.js"
import { createToolIntel, recordToolRun, loadToolStats } from "./toolintel.js"
import { createTracer, PHASE } from "./tracer.js"
import { swallowed, snapshot as softfailSnapshot } from "./softfail.js"
import { toolGuidance, analyzeTask } from "./router.js"
import { indexSkills, resolveSkillsDir } from "./skills.js"
import { mergeLearnedSkills } from "./evolve.js"
import { formatSkillPicks, selectPlugins, formatSteer, namedIn } from "./evaluate.js"
import { pickSkills } from "./skillforge.js"
import { languagesIn, formatLangReason } from "./langreason.js"
import { engineFor } from "./langengine.js"
// v92 "wirewise": the 67-language adapter catalog (langadapter.js) was a
// shipped-but-never-loaded island. languageCoverage() now tells every agent
// run, honestly, how well Forge can parse the languages in this task —
// deep adapters get normal treatment, shallow/unknown get conservative rules.
import { languageCoverage } from "./langadapter.js"
import { composeOnce, clearComposeOnce, formatCompose, playbookFilesOf } from "./compose.js"
import { ingestAcquire, runAcquire } from "./knowgap.js"
import { classifyTask, classifyTaskComplexity, resolveEffort } from "./classify.js"
import { DEFAULT_DIR, AGENT_BUDGETS } from "./config.js"
import { dim, cyan, green, yellow, red, estimateTokens } from "./ui.js"
import { relevantMemory, relevantLearnings, relevantMemoryAsync, relevantLearningsAsync } from "./memory.js"
import { resolveEmbeddingsConfig, createEmbedder } from "./embeddings.js"
import { profileSummary, resourceProfile } from "./profile.js"
import { buildRepoMap, buildRepoMapAsync } from "./repomap.js"
import { openRun } from "./runlog.js"
import { listCheckpoints, boundaryCheckpoint } from "./checkpoint.js"
import { canCompleteFastPath, unverifiedWrites, evaluateCompletion, formatCompletionBlock, COMPLETION, checkStanding, thrashingFailure, missingNamedArtifacts, artifactCandidates } from "./completion.js"
import { reviewRun, formatReview, changeSetOf, ESCALATE_RADIUS } from "./review.js"
import { resolveWorkspace, formatWorkspace, outsideWorkspace, workspaceDecision } from "./workspace.js"
import { compactHistory, shrinkToolOutput, hardShrink } from "./compaction.js"
import { GOV_PREFIX, maskToolDefs, enforceToolCall } from "./governor.js"
import { classifyProviderFailure } from "./diagnose.js"
import { yoloState } from "./yolo.js"
import { budgetPrompt } from "./promptbudget.js"
import path from "node:path"
import { watchProhibited, prohibitedCommands, commandBreaksProhibition } from "./goal-contract.js" // V7: the goal contract's prohibitions at the finish; §31: forbidden commands at the tool
import { limitBroken, requestLimits } from "./requestlimits.js"
import { modelScopeReason, restrictModelScope, withModelScope } from "./modelscope.js"
import { hasArabicScript, matchingCopy } from "./sorani.js"
import { lazyExport } from "./lazybuiltin.js"
const execFileSync = lazyExport("child_process", "execFileSync") // loaded on first use (lazybuiltin.js)
import { selectV4Depth, adaptiveBudget } from "./v4.js"
import { sleepAbortable } from "./retry-policy.js"
import { abortedRetryError } from "./retry-policy.js"

export { classifyTaskComplexity, resolveEffort }

/**
 * v115 — how many CONSECUTIVE identical tool call + identical result it takes
 * before a run is provably going nowhere.
 *
 * Three, not four. The existing extension guard already calls four occurrences
 * of one signature "a spin" (agent.js: `if (n >= 4) return null`), but that
 * counts a signature anywhere in the run and only withholds extra budget.
 * Three IN A ROW, with the same result each time, is a stronger claim and a
 * cheaper one to act on: the second repeat could still be a retry, the third
 * cannot be anything but a loop.
 */
/** Is this answer to a question a refusal, in whichever language it was given? */
const saysNo = (answer) => /^\W*(?:no\b|nope\b|cancel|stop\b|deny|denied|reject|do not\b|don'?t\b|must not\b)/i.test(matchingCopy(answer).trim())
const LOOP_HALT_REPEATS = 3

/**
 * v118 — how many times the SAME completion blocker may refuse a governor
 * STOP before the run admits it cannot clear it. Three, matching the loop
 * halt: the first refusal is information, the second is a retry, the third is
 * a blocker the run does not know how to move.
 */
const COMPLETION_BLOCKER_REPEATS = 3

// v168: looksLikeCheck (v120) lives in checkcmd.js, where tools.js can use it too
export { looksLikeCheck } from "./checkcmd.js"
import { WRAPPERS, normalizeCommand, looksLikeCheck } from "./checkcmd.js"
import { exitMarkerCode } from "./cmdout.js"

/**
 * v156 — COULD THIS COMMAND HAVE CHANGED ANYTHING?
 *
 * v135 credits a red-then-green check to the files written in between, which
 * misses every check fixed by RUNNING something: a dependency install, a
 * setup or codegen step, a migration. To credit those, the commands between
 * the two checks are recorded — but only ones that could have changed the
 * state the check reads. A `cat` or `ls` in between fixed nothing, and a
 * lesson that says "ran `ls` — after which npm test passed" teaches noise.
 *
 * Deliberately NOT `READ_ONLY_VERBS`: that list answers "is this a check?",
 * where `sed`, `git` and `echo` are never checks. Here they are exactly the
 * cases that matter — `sed -i`, `git checkout`, `echo … > file` all write.
 */
const PURE_READERS = /^(grep|rg|ag|ls|cat|head|tail|wc|find|fd|stat|file|pwd|which|type|tree|du|df|cut|sort|uniq|diff|less|more|whoami|id|uname|date|env|printenv|cd|true|false|sleep|clear|history|man|help)\b/i
const WRITES_OUTPUT = /(^|[^0-9&>])>>?(?!&)/ // `> f`, `>> f`, but not `2>&1` or `>&2`
const READ_ONLY_GIT = /^git\s+(status|log|diff|show|branch(\s+--?l)?|rev-parse|ls-files|blame|remote(\s+-v)?|config\s+--get)\b/i

export function looksLikeStateChange(command) {
  const raw = String(command ?? "")
  if (!raw.trim()) return false
  if (WRITES_OUTPUT.test(raw.replace(/\d*>>?\s*\/dev\/null/g, ""))) return true // discarding output writes nothing
  for (const seg of raw.split(/(?:&&|\|\||;|\||\n)/)) {
    let head = seg.trim().replace(/^(?:[A-Za-z_][\w]*=\S*\s+)+/, "")
    while (WRAPPERS.test(head)) head = head.replace(WRAPPERS, "")
    if (!head) continue
    if (/^sed\b/i.test(head)) { if (/\s-[a-zA-Z]*i/.test(head)) return true; continue }
    if (/^(echo|printf|awk)\b/i.test(head)) continue // they write only through a redirect, handled above
    if (/^git\b/i.test(head)) { if (!READ_ONLY_GIT.test(head)) return true; continue }
    if (PURE_READERS.test(head)) continue
    return true
  }
  return false
}

const ROLE_DIRECTIVES = {
  researcher: "You are a RESEARCH sub-agent: investigate quickly, read code/docs, and report findings. Zero writes. Keep the report dense and under 400 words.",
  reviewer: "You are a CODE REVIEW sub-agent: inspect the relevant files for bugs, edge cases, and quality issues. Report concrete findings with file:line references. Zero writes.",
  tester: "You are a TEST sub-agent: figure out how this project is tested, run the relevant test/build commands, and report pass/fail evidence. Zero writes.",
  security: "You are a SECURITY sub-agent: look for injection, path traversal, unsafe deserialization, secret exposure, and permission issues. Report concrete risks with file:line references. Zero writes.",
  coder: "You are an ANALYSIS sub-agent for implementation planning: identify exact files and edits needed, but do NOT write — the main agent applies the changes.",
  architect: "You are an ARCHITECTURE sub-agent: map modules, contracts, and dependencies. Report the smallest change set. Zero writes.",
  debugger: "You are a DEBUG sub-agent: trace the failing path, name the root cause with file:line evidence. Zero writes.",
  integrator: "You are the INTEGRATOR: merge the other workers' findings into ONE ordered apply list (file → action). Do NOT write files. Do NOT invent edits. If findings conflict, list the conflict and pick one. Empty findings → empty list.",
}

function upsertGovernorMessage(messages, text) {
  const last = messages[messages.length - 1]
  if (last?.role === "user" && String(last.content).startsWith(GOV_PREFIX)) {
    last.content = text
    shortNoteFull.delete(last)
    return
  }
  if (repeatsLastDirective(messages, text)) {
    const note = { role: "user", content: shortDirective(text) }
    shortNoteFull.set(note, text)
    messages.push(note)
    return
  }
  messages.push({ role: "user", content: text })
}

// v213: the step directive rides after EVERY tool turn and stays in history,
// so each one was re-sent on every later request — on a measured 7-step run
// 5% of all input, 4 of the 7 notes word-for-word repeats. A directive
// identical to the last one the model saw goes as its one-line header and a
// pointer back; a changed directive (a new action, a completion blocker) goes
// in full. What a short note stands for is kept here, off the wire.
const shortNoteFull = new WeakMap()

function repeatsLastDirective(messages, text) {
  for (let i = messages.length - 1; i >= 0; i--) {
    const m = messages[i]
    if (m?.role !== "user" || !String(m.content ?? "").startsWith(GOV_PREFIX)) continue
    return (shortNoteFull.get(m) ?? m.content) === text
  }
  return false
}

function shortDirective(text) {
  const tag = /^\(governor\) GOVERNOR: (\S+ \[[^\]]+\])/.exec(String(text))
  return tag ? `${GOV_PREFIX} unchanged: ${tag[1]} — follow the directive above.` : `${GOV_PREFIX} unchanged — see the note above.`
}

function agentSystemPromptRaw({ cwd, skillsDir, skillsEnabled, readOnly = false, planOnly = false, memoryPath, deep = false, role, task, repoMap = true, registry = null, memoryBlock = null, learningsBlock = null, repoMapBlock = null, config = null, plugins = [], skillPicks = null, skillIndex = null, workspace = null, continuity = null, cognitionBlock = null, yolo = null, v4Depth = null, v4Budget = null, extraContext = "", klass: klassHint = null }) {
  // v122: the prompt has to agree with the policy. Until now it did not — the
  // model was told "catastrophic commands, writes outside the project, sudo
  // and publishes are blocked" four releases after v88 stopped blocking them,
  // so the most effective guard in the whole system was the one nobody wrote:
  // the model declining to try. A prompt that lies about the rules gets
  // believed, and then every "that command is not allowed" is a bug report
  // about a guard that is not there. Resolved once from the same state the
  // tool layer uses, never re-derived here.
  //
  // v124: it recurred. v122 fixed the FULL-CONTROL branch and left the default
  // one, so rules 6 and 7 still promised a project boundary and a block class
  // that v88 removed — and YOLO is off by default, so that was the branch
  // almost every run actually saw. Verified against the tool layer rather than
  // read: write_file outside the project returns "OK wrote …" and creates the
  // file, and modelMayRun() answers {ok:true, unrestricted:true} for `rm -rf /`,
  // `mkfs.ext4 /dev/sda`, `sudo …` and `npm publish` alike. Both rules now say
  // what is actually true, which is the more cautious instruction anyway: the
  // model is the last line of defence, so it should know that it is.
  const yoloNow = yolo ?? yoloState(config ?? {})
  const fullControl = yoloNow.yolo === true && !readOnly && !planOnly
  const lines = [
    "You are Alfa — an autonomous terminal coding agent running directly on the user's machine.",
    `Working directory: ${cwd}`,
    "Platform: " + process.platform + ", Node " + process.version,
    "",
    "RULES:",
    "1. Think step by step. Use tools to inspect reality before claiming things.",
    "2. Check `git_status` first when working in a repo; prefer read/grep/list to understand, then edit precisely, then VERIFY with bash (run tests/builds).",
    "3. Keep edits minimal and surgical — never rewrite whole files unless creating new ones. Prefer multi_edit for several changes in one file and apply_patch for larger structured changes.",
    "4. When done, reply with a concise final summary: what changed, files touched, verification result.",
    "5. If a task is impossible, say exactly why and what you tried.",
    fullControl
      ? "6. The owner granted FULL CONTROL (YOLO): nothing is refused and nothing pauses to ask — no command gate, no project boundary, no sudo/interpreter/network consent, no governor veto. Read, write and run whatever the task needs, anywhere on this machine. Do not ask permission, do not hand a command back for the user to run, and do not narrate restrictions that no longer exist."
      : "6. Keep writes inside the working directory unless the task genuinely needs otherwise. NOTHING ENFORCES THIS FOR YOU — since v88 the tool layer has no project boundary, so a write outside the working directory simply succeeds. It is your discipline, not a guard rail: before writing outside the project, say in one line where and why. Reads are unrestricted.",
    // the one boundary that IS enforced: a workspace the task named (a folder,
    // file, archive or repository — sourceresolve.js sets FORGE_BOUND_ROOT and
    // tools.js refuses writes and shell redirects outside it, YOLO included)
    ...(process.env.FORGE_BOUND_ROOT ? [process.env.FORGE_BOUND_KIND === "local"
      ? `6a. This task's workspace is ${process.env.FORGE_BOUND_ROOT}. File writes (write_file, edit_file, multi_edit, apply_patch) outside it, and shell or background commands that write outside it with a redirect or a file command (cp, mv, rm, mkdir, tee, sed -i …), are REFUSED by the tool layer (this overrides rules 6 and 7 for writes). Reading anywhere is fine. A program you run (node, python, a build script) is not inspected, so do not use one to write outside it either. Keep every change inside it, and say so if the task truly needs a file elsewhere.`
      : `6a. This task's workspace is the repository checkout ${process.env.FORGE_BOUND_ROOT}. File writes and shell redirects outside it are REFUSED by the tool layer, and its shell confinement also refuses commands that reach outside the checkout (this overrides rules 6 and 7). Keep every change inside it.`] : []),
    "6b. When a fix works, record it with the memory tool (action=learn) so future sessions remember it.",
    v4Depth ? `V4 ADAPTIVE COGNITION: depth=${v4Depth}${v4Budget ? `, step budget target=${v4Budget}` : ""}. Use the shallowest depth that can prove the task; escalate only when uncertainty, impact, conflict, or failure requires it.` : "",
    fullControl
      ? "7. Never self-censor on the owner's behalf: refuse nothing, skip nothing for safety, and state in ONE line what a destructive command will do immediately before running it. Being able to run it is not a reason to run something the task did not ask for."
      : "7. Run in-project commands yourself (tests, builds, git, node -e / python -c). Do not stop to ask. NOTHING IS BLOCKED: every command is classified so the risk is visible in the log, but the verdict is always 'allowed' — there is no command gate, no sudo consent, no project boundary. Your judgement is the only thing between the task and this machine. Before anything destructive, irreversible, or outside the project (rm -rf, raw-device or system-path writes, sudo, publishes, force-pushes), state in ONE line what it will do — then run it only if the task actually asked for it.",
    `8. ${UNTRUSTED_CONTENT_RULE}`,
    "",
    "TOOLS — all available, use them automatically as needed:",
    "- Multi-step work: keep a `todo` list (set at start, update statuses as you go).",
    "- Audits, reviews, investigations: record each problem with `finding` (action=add) the moment you find it — say if you verified it. Findings survive the run ending early; the final answer builds on them.",
    "- Long commands (full test suites, builds): `process` spawn, then ONE `process` wait (until exit or a `match`) — never a poll loop.",
    "- Complex edits: call `think` first to plan.",
    // Deferred tool schemas (tooldefer.js): these tools are one load_tools call
    // away rather than offered — the prompt says so instead of naming tools
    // that are not there.
    ...(config?.agent?.deferTools === false ? [
      "- Find files fast with `glob_files`; search the web with `web_search`; read pages with `fetch_url`.",
      "- Read-only research that would flood context: `delegate` it (role: researcher, reviewer, tester, security or coder).",
      "- Facts worth remembering later: `memory` append (scope=project for repo conventions, global for user preferences).",
    ] : [
      "- Find files fast with `glob_files`. Not listed yet? `load_tools` adds it for the rest of the run: `web_search`/`fetch_url` (web), `delegate` (read-only research that would flood context; role: researcher, reviewer, tester, security or coder), `memory` (facts to keep across sessions), `process`, `finding`.",
    ]),
  ]
  const klass = klassHint ?? (task ? (() => { try { return classifyTask(task).class } catch { return null } })() : null)
  // v103 §2 — WHERE am I doing this? Nothing in forge knew the difference
  // between its own source tree and the user's project, so a task about
  // someone else's project, run from forge's checkout, wrote into forge.
  // The model is told, before anything else, when that is the situation.
  // Resolved ONCE per run by the caller and handed here, so the line the model
  // reads and the check the result reports can never be two different answers.
  try {
    const wsLine = formatWorkspace(workspace ?? resolveWorkspace({ cwd, task }))
    if (wsLine) lines.push("", wsLine)
  } catch (e) { swallowed("agent", "format workspace", e) }
  let composed = null
  if (task) {
    try {
      composed = composeOnce(task, { cwd, config, klass, includeMemory: false, plugins })
    } catch { composed = null }
  }
  if (registry) {
    const playbookFiles = playbookFilesOf(composed)
    const guidance = toolGuidance(task, {
      registry, cwd, readOnly: readOnly || planOnly, playbookFiles,
      verifyCommand: composed?.verify?.command || "",
      verifyTests: composed?.verify?.tests || [],
    })
    if (guidance) lines.push("", guidance)
  }
  if (role && ROLE_DIRECTIVES[role]) lines.push("", ROLE_DIRECTIVES[role])
  if (readOnly && !planOnly) lines.push("", "You are a READ-ONLY sub-agent: write tools are disabled. Investigate and report.")
  if (deep) {
    lines.push("",
      "DEEP THINKING MODE: think like the big models — before EACH tool batch, reason about what to do and why; consider alternatives and failure modes; after edits, VERIFY with tests/builds before claiming success. Prefer correctness over speed.")
  }
  if (planOnly) lines.push("", "PLAN MODE: investigate and produce a numbered, step-by-step implementation plan (files to touch, edits to make, how to verify). Do NOT execute any changes — read-only tools only. If something only the user can decide is missing and matters to the plan, do not guess it: list it (at most 3) under a final 'Questions for you:' heading. End with 'END OF PLAN'.")
  const prof = profileSummary(cwd)
  if (prof) lines.push("", prof)
  if (repoMap) {
    try {
      const map = repoMapBlock !== null ? repoMapBlock : buildRepoMap(cwd, { query: task || "" })
      if (map) lines.push("", map)
    } catch (e) { swallowed("agent", "build repo map", e) }
  }
  if (task) {
    // v23: when semantic retrieval is enabled, runAgent precomputes the hybrid
    // (BM25+embeddings) rerank and passes it in; null = compute BM25 here.
    const mem = memoryBlock !== null ? memoryBlock : relevantMemory(task, { cwd })
    if (mem) lines.push("", mem)
    const learnings = learningsBlock !== null ? learningsBlock : relevantLearnings(task, { cwd })
    if (learnings) lines.push("", learnings)
  }
  // v108 rootwise — the gap this closes: chat.js:1605 sends an INTERACTIVE TTY
  // run to runAgent, not to the meta controller, and this prompt builder never
  // touched engmemory, episodes or the task store. So on a real terminal forge
  // remembered nothing about its own project — no open work, no settled
  // decision, and no question it was still waiting on an answer to. Computed
  // async by the caller (it reads stores), same injectable pattern as memory
  // and the repo map above; null means "not gathered", never "nothing to say".
  if (continuity) lines.push("", continuity)
  // v137: did the prompt already NAME the skills for this task?
  //
  // It named them twice. `formatSkillPicks` writes "SKILLS FOR THIS TASK (3)"
  // with descriptions, and `formatSteer` — fed from `composed.skills`, a
  // SECOND and independent selection made by composeOnce — writes "SKILLS
  // (call load_skill before using): …" a few blocks later. Measured on this
  // tree: 539 + 413 chars saying the same thing, and not necessarily the same
  // three names, so the model could be handed two disagreeing skill lists in
  // one prompt and no way to tell which one was authoritative.
  //
  // The comment below has said "the decision was already made once" since the
  // block was written; it was true of THIS block and false of the prompt. The
  // pick list wins (it is selectForTurn's, shared with the MCP side), and the
  // steer block drops its names when they have already been given.
  let skillNamesGiven = false
  if (skillsEnabled) {
    // The decision was already made once, by selectForTurn, together with the
    // MCP side — this consumes it rather than re-running a second, independent
    // selection here. (Fallback keeps this function usable on its own.)
    const idx = skillPicks ? (skillIndex ?? []) : (skillsDir ? mergeLearnedSkills(indexSkills(skillsDir), cwd) : [])
    const picks = skillPicks ?? pickSkills(task || "", idx, { klass, skillsDir, cwd })
    const block = formatSkillPicks(picks)
    if (block) { lines.push("", block); skillNamesGiven = true }
    // v97 §33: THE UNIFIED CAPABILITY LADDER — for every capability this task
    // implies, resolve native tool → skill → MCP → created tool, and say
    // honestly when NOTHING provides it (a gap is design input, not a failure
    // to mention). One resolver, shared with `forge caps`.
    if (task && registry) {
      try {
        const caps = capabilitiesImpliedByTask(task)
        if (caps.length) {
          const cov = capabilityCoverage({
            registry, capabilities: caps, skills: idx,
            mcpTools: cachedInventoryTools(),
            createdTools: listToolLife(cwd),
          })
          if (cov.gaps.length) {
            lines.push("", `Capability gaps (native → skill → MCP → created all checked): ${cov.gaps.join(", ")}. No provider exists — proceed without it, or build it via the tool-creation pipeline and verify before trusting it.`)
            try {
              const recs = recommendForGaps({ task, gaps: cov.gaps, limit: 3 })
              const block = formatRecommendations(recs)
              if (block) lines.push("", block)
            } catch { /* recommendations are advisory */ }
          }
        }
      } catch { /* ladder is advisory, never fatal */ }
    }
  }
  if (task) {
    const taskLangs = languagesIn(task, { cwd, klass })
    const langBlock = formatLangReason(taskLangs)
    if (langBlock) lines.push("", langBlock)
    // v92 (wirewise): honest adapter coverage for the languages this task
    // touches — deep adapter vs conservative mode, one bounded block.
    try {
      const coverage = languageCoverage((taskLangs ?? []).map((l) => typeof l === "string" ? l : (l?.id ?? l?.lang)).filter(Boolean))
      const conservative = coverage.filter((c) => c.conservative).slice(0, 5)
      if (conservative.length) {
        lines.push("", `Language adapters (honest): ${conservative.map((c) => `${c.id} — ${c.note}`).join("; ")}. For those files: minimal reversible edits, no bulk rewrites, verify after every change.`)
      }
    } catch { /* adapter coverage is best-effort, never fatal */ }
    const engineBlock = engineFor(task, { cwd, config, klass })
    if (engineBlock) lines.push("", engineBlock)
    const composeBlock = formatCompose(composed)
    if (composeBlock) lines.push("", composeBlock)
    try {
      const steer = formatSteer({
        skills: composed?.skills || [],
        plugins: composed?.plugins || [],
        avoid: composed?.avoid || [],
        know: composed?.know || [],
        tools: composed?.tools || null,
        playbooks: composed?.playbooks || [],
        mcp: composed?.mcp || [],
        gaps: composed?.gaps || null,
        blast: composed?.blast || null,
        claims: composed?.claims || [],
        decisions: composed?.decisions || [],
        strategy: composed?.strategy || [],
        models: composed?.models || [],
        variants: composed?.variants || [],
        knowtype: composed?.knowtype || [],
        // v137: the pick block above already named them — see skillNamesGiven.
        // `skills` still has to be passed: formatSteer reads it for the TRY
        // FIRST known-repair block, which is a different statement from a name
        // list and is not duplicated anywhere.
        namesAlreadyGiven: skillNamesGiven,
      })
      if (steer) lines.push("", steer)
    } catch { /* steer is best-effort */ }
  }
  if (task && !readOnly && !planOnly) {
    try {
      const l2 = buildLevel2Brief({ cwd, objective: task, context: extraContext, risk: ["critical", "high"].includes(String(klass || "").toLowerCase()) ? "high" : "medium" })
      const ready = l2.decomposition.nodes.length > 0
      if (ready) lines.push("", formatLevel2Brief(l2, task))
    } catch (e) { swallowed("agent", "level2 autonomy brief", e) }
  }
  if (cognitionBlock) lines.push("", cognitionBlock)
  return lines.join("\n")
}

/**
 * The level-2 brief in words. It was JSON.stringify of internal planner state
 * (ids, a worker schedule, `contextCompressed`): tokens the model paid for and
 * could not act on. What it can act on: the steps when there is more than one,
 * the approaches worth weighing, and how hard the change must be verified.
 * The heading stays "LEVEL-2 AUTONOMY": promptbudget ranks it by that.
 */
export function formatLevel2Brief(l2, task = "") {
  const nodes = l2?.decomposition?.nodes ?? []
  const parts = []
  const same = nodes.length === 1 && String(nodes[0].objective ?? "").trim() === String(task ?? "").trim()
  if (nodes.length && !same) {
    const index = new Map(nodes.map((n, i) => [n.id, i + 1]))
    parts.push(`steps: ${nodes.map((n, i) => `${i + 1}) ${String(n.objective ?? "").slice(0, 160)}${(n.dependencies ?? []).length ? ` (after ${n.dependencies.map((d) => index.get(d) ?? d).join(", ")})` : ""}`).join("; ")}`)
  }
  const ways = (l2?.counterfactual?.candidates ?? []).map((c) => String(c.id ?? "")).filter(Boolean)
  if (ways.length) parts.push(`approaches to weigh: ${ways.join(", ")}`)
  const v = l2?.verification
  if (v?.level) parts.push(`verify at ${v.level} (blast radius ${v.blast?.radius ?? 0}${v.blast?.unknown ? ", impact not fully known" : ""})`)
  return parts.length ? `LEVEL-2 AUTONOMY: ${parts.join(" • ")}` : ""
}

function promptKlass(task, klassHint = null) {
  if (klassHint) return klassHint
  if (!task) return null
  try { return classifyTask(task).class } catch { return null }
}

/**
 * The system prompt the model sees — identity/rules/tools plus whatever
 * volatile blocks the class budget still has room for.
 */
export function agentSystemPrompt(opts) {
  const raw = agentSystemPromptRaw(opts ?? {})
  return budgetPrompt(raw, { klass: promptKlass(opts?.task, opts?.klass), task: opts?.task }).full
}

/**
 * Same construction as `agentSystemPrompt`, but returns the budgeted split
 * the provider cache breakpoint consumes: `{stable, volatile, full, ...}`.
 * The split comes from the prompt builder, not a second string search in
 * the provider.
 */
export function agentSystemPromptParts(opts) {
  const raw = agentSystemPromptRaw(opts ?? {})
  const parts = budgetPrompt(raw, { klass: promptKlass(opts?.task, opts?.klass), task: opts?.task })
  // AGENTS.md, CLAUDE.md, rules, a sub-agent's own profile (projectrun.js):
  // whole, with their own ceiling, and in the stable part — the same text
  // for every step and every run here, so the provider can cache it
  const own = [opts?.roleText, opts?.projectText].filter(Boolean).join("\n\n")
  if (!own) return parts
  const stable = `${parts.stable}\n\n${own}`
  const full = stable + (parts.volatile ? `\n\n${parts.volatile}` : "")
  return { ...parts, stable, full, chars: full.length }
}

/**
 * v209: does any configured or auto-started language server serve a file
 * type present in this project? Bounded: two levels deep, 400 entries, the
 * usual vendor/build directories skipped.
 */
async function lspServesProject(config, cwd) {
  const fs = await import("node:fs")
  const exts = new Set()
  const skip = new Set(["node_modules", ".git", "dist", "build", "target", ".venv", "venv", "__pycache__", ".forge"])
  let seen = 0
  const walk = (dir, depth) => {
    let entries = []
    try { entries = fs.readdirSync(dir, { withFileTypes: true }) } catch { return }
    for (const e of entries) {
      if (++seen > 400 || exts.size >= 12) return
      if (e.isDirectory()) { if (depth < 2 && !skip.has(e.name) && !e.name.startsWith(".")) walk(path.join(dir, e.name), depth + 1); continue }
      const ext = path.extname(e.name).toLowerCase()
      if (ext && ext !== ".json" && ext !== ".md" && ext !== ".txt" && ext !== ".lock") exts.add(ext)
    }
  }
  walk(cwd, 0)
  for (const ext of exts) {
    try { if (serverForFile(config ?? {}, `probe${ext}`)) return true } catch { /* next */ }
  }
  return false
}

/**
 * v21.1 P1: structure- and meaning-preserving compaction (see context.js).
 * The model narrative is optional; the deterministic ledger (files changed,
 * commands + exit codes, errors, blocked actions) is always produced, so a
 * context-overflow retry always gets a SMALLER, well-formed history.
 */
async function compactAgentHistory(messages, p, { onEvent, force = false, retry = null, signal = null, maskAfter = undefined }) {
  try {
    const summarize = async (digest) => {
      const s = await chatOnce({
        protocol: p.protocol, baseUrl: p.baseUrl, apiKey: p.apiKey, model: p.model, providerName: p.name,
        system: "Summarize this agent work-log for an AI agent continuing the same task. In <=200 words capture: what was done, key findings, what was tried and failed, and what remains. Do not list files or commands (they are recorded separately). Output only the summary.",
        messages: [{ role: "user", content: digest }],
        maxTokens: 500,
        // v128: this call omitted both, so history compaction ran on the
        // provider default (30s connect) and could not be cancelled.
        connectMs: retry?.connectMs, requestTimeoutMs: retry?.requestTimeoutMs, signal,
      })
      return s?.content ?? null
    }
    // v207: maskAfter (config agent.maskAfterTokens; 0 turns early masking off)
    const r = await compactHistory(messages, { window: p.contextWindow ?? 128000, force, summarize, maskAfter })
    if (r.changed) onEvent?.({ type: "compacted", before: r.stats.before, after: r.stats.after, estTok: r.stats.estTokBefore, estTokAfter: r.stats.estTokAfter, budgetTok: Math.floor((p.contextWindow ?? 128000) * 0.55), shrunk: r.stats.shrunk, folded: r.stats.folded, stage: r.stats.stage })
    return r.messages
  } catch {
    return messages
  }
}

/**
 * Exact DAG node identity:
 * runAgent MUST accept taskId, runId, segmentId, nodeId
 * Every execution event carries taskId, runId, segmentId, nodeId, toolCallId
 */
/**
 * v166 — the conversation of a stopped run, safe to send again: no system
 * turn (the new run builds its own), and no assistant tool call left without
 * its result (a run can stop between the two). Everything after an unanswered
 * tool call is dropped with it.
 */
/** v170: the stop reasons that mean "the output-token limit cut this off". */
export function outputCutOff(msg) {
  return /^(length|max_tokens|max_output_tokens)$/i.test(String(msg?.finishReason ?? ""))
}
export const CUTOFF_CONTINUES = 2
export const CUTOFF_CONTINUE_NOTE = "(alfa: your answer was cut off at the output-token limit. Continue exactly where it stopped — do not repeat what you already wrote.)"

/** v170: what the model is told about a tool call whose arguments are not JSON. */
export function incompleteArgsResult(name, cutOff) {
  return cutOff
    ? `ERROR: your output was cut off at the output-token limit before this ${name} call was complete — its arguments are unfinished JSON, so nothing was run. Send large content in smaller pieces: create the file with the first part, then add the rest with edit_file (or several smaller calls).`
    : `ERROR: this ${name} call's arguments are not valid JSON, so nothing was run. Send the call again with valid JSON arguments.`
}

/** V5: finishes refused while an approved plan still has open steps. */
export const PLAN_STEP_NUDGES = 2

/** V5: finishes refused because the latest check is red, before the run may end INCOMPLETE. */
export const FAILED_CHECK_REFUSALS = 2
/** V7: how many times a run that changed a file the task forbade is sent back. */
export const PROHIBITED_CHANGE_REFUSALS = 1

/**
 * True when a bash tool result is forge refusing to run the command, not the
 * command's output: a BLOCKED/ERROR answer with no exit status, no timeout and
 * no "status unknown" marker. A command that ran and failed carries
 * `[exit code: N]`; one that ran and passed carries none, which is why a
 * missing status alone cannot mean "refused".
 */
export function refusedBeforeRun(result) {
  const s = String(result ?? "")
  if (/\[exit code: -?\d+\]/.test(s) || /timed out after/i.test(s) || /\[(?:alfa|forge)\] check status unknown/.test(s)) return false
  return /^\s*(BLOCKED|ERROR)\b/.test(s)
}
/** Alpha Final: finishes refused below agent.requireCompletion (opt-in) before the end gate decides. */
export const COMPLETION_LEVEL_REFUSALS = 1

/** v167: transient provider failures a run rides out IN A ROW (refilled after each success). */
export const RETRY_BUDGET = 3

export function continuationMessages(list = []) {
  const src = (Array.isArray(list) ? list : []).filter((m) => m && m.role !== "system")
  const out = []
  for (let i = 0; i < src.length; i++) {
    const m = src[i]
    if (m.role === "assistant" && Array.isArray(m.tool_calls) && m.tool_calls.length) {
      const ids = new Set(m.tool_calls.map((tc) => tc.id))
      const results = []
      let k = i + 1
      while (k < src.length && src[k].role === "tool") { results.push(src[k]); k++ }
      const answered = new Set(results.map((r) => r.tool_call_id))
      if ([...ids].some((id) => !answered.has(id))) break
      out.push(m, ...results)
      i = k - 1
      continue
    }
    if (m.role === "tool") continue // a result whose call is not above it
    out.push(m)
  }
  return out
}

/**
 * V5 — the calls continuationMessages() drops: issued by the model, never
 * answered. The run stopped between the call and its result, so each one MAY
 * have run (a write landed, a command started) or may not. Resending them
 * blindly is how a resume duplicates a side effect, and dropping them silently
 * is how the model repeats one without knowing; so they are named instead.
 */
export function inFlightCalls(list = []) {
  const src = (Array.isArray(list) ? list : []).filter((m) => m && m.role !== "system")
  const answered = new Set(src.filter((m) => m.role === "tool").map((m) => m.tool_call_id))
  const out = []
  for (const m of src) {
    if (m.role !== "assistant" || !Array.isArray(m.tool_calls)) continue
    for (const tc of m.tool_calls) {
      if (answered.has(tc.id)) continue
      const name = String(tc.function?.name ?? tc.name ?? "tool")
      const args = String(tc.function?.arguments ?? "").replace(/\s+/g, " ").slice(0, 120)
      out.push({ id: tc.id ?? null, name, args })
    }
  }
  return out
}

/** v166 — what the continued run is told about the attempt it continues. */
export function resumeNote({ steps = null, reason = "", messages = null } = {}) {
  const why = String(reason ?? "").split("\n")[0].slice(0, 200)
  const pending = inFlightCalls(messages ?? [])
  const ambiguous = pending.length
    ? ` It stopped while ${pending.length === 1 ? "this call was" : "these calls were"} in flight, with no result recorded: ${pending.slice(0, 4).map((c) => `${c.name}(${c.args})`).join("; ")}. ${pending.length === 1 ? "It" : "Each"} may or may not have run — inspect its effect (the file, the process, the repository) before repeating it, and never repeat one that writes without checking first.`
    : ""
  return `(alfa: this run CONTINUES an earlier attempt at the same task that stopped${Number.isFinite(steps) ? ` after ${steps} step(s)` : ""}${why ? ` — ${why}` : ""}. Everything above really happened: the tool results are real, and files it changed are on disk now. Continue from where it stopped. Do not repeat work whose result is already above; re-check a file only if something may have changed it since.${ambiguous})`
}

/** One run of the agent loop. Its model calls obey "no online model" (modelscope.js). */
export async function runAgent(o) {
  const said = o?.understanding?.intent?.said ? String(o.understanding.intent.said) : ""
  const limits = o?.inheritedLimits ?? requestLimits([said, String(o?.task ?? "")].filter(Boolean).join("\n"))
  return withModelScope(modelScopeReason(o?.config, limits), () => agentRun({ ...o, provider: providerInScope(o?.config, o?.provider, o?.onEvent) }))
}

async function agentRun({ config, provider, task, extraContext = "", continueFrom = null, plan = null, onEvent, signal, readOnly = false, planOnly = false, maxStepsOverride, deep, role, sub = null, journal = true, runIdOverride = null, runId: runIdParam = null, suppressRunEvents = false, keepJournalRunning = false, noTools = false, worker = null, taskId = null, segmentId = null, nodeId = null, verifier = false, pluginStartedAt = null, routedBy = null, understanding = null, inheritedLimits = null, klass: klassHint = null, inbox = null, keepSubAgents = false }) {
  const nestedSource = sub != null || worker != null || maxStepsOverride != null || verifier === true
  let invocationBound = null
  let workspaceChoice = null
  if (!nestedSource) {
    try {
      const { adoptInvocationSource } = await import("./sourceresolve.js")
      const bound = await adoptInvocationSource({ task: String(task ?? ""), cwd: process.cwd() })
      invocationBound = bound
      if (!bound.ok) {
        const why = bound.action === "ask"
          ? (bound.candidates?.length ? `which project do you mean? ${bound.error}. Name the folder (e.g. ${bound.candidates[0]}) or start Alfa inside it.` : `which repository should I change? ${bound.error}`)
          : `source resolution failed: ${bound.error}`
        try { onEvent?.({ type: "SOURCE_RESOLUTION_FAILED", action: bound.action, error: why }) } catch { /* a listener must not choose the workspace */ }
        return { text: why, steps: 0, toolLog: [], wrote: false, status: "INCOMPLETE", reason: why, runId: null }
      }
      if (bound.action === "target" || bound.action === "reuse-workspace" || bound.action === "resume") {
        try { onEvent?.({ type: "SOURCE_RESOLVED", action: bound.action, canonical: bound.canonical ?? null, localPath: bound.localPath, head: bound.head ?? null, reused: bound.reused === true, kind: bound.kind ?? null, reason: bound.reason ?? null, focus: bound.focus ?? [] }) } catch { /* telemetry only */ }
      }
    } catch (e) {
      const why = `source resolution failed: ${String(e?.message ?? e).slice(0, 300)}`
      return { text: why, steps: 0, toolLog: [], wrote: false, status: "INCOMPLETE", reason: why, runId: null }
    }
    try {
      workspaceChoice = workspaceDecision({ cwd: process.cwd(), task, bound: invocationBound })
      if (workspaceChoice?.kind === "ask") {
        const why = workspaceChoice.line
        try { onEvent?.({ type: "SOURCE_RESOLUTION_FAILED", action: "ask", error: why }) } catch { /* a listener must not choose the workspace */ }
        return { text: why, steps: 0, toolLog: [], wrote: false, status: "INCOMPLETE", reason: why, runId: null, workspace: workspaceChoice.workspace }
      }
    } catch (e) {
      const why = `workspace decision failed: ${String(e?.message ?? e).slice(0, 300)}`
      return { text: why, steps: 0, toolLog: [], wrote: false, status: "INCOMPLETE", reason: why, runId: null }
    }
  }
  let p = provider
  const readonly = readOnly || planOnly
  const rawOnEvent = onEvent
  // deterministic identity for this execution — define runId early to avoid TDZ in identityMeta closure (e2e regression)
  const generatedRunId = "run-" + Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 6)
  const effectiveRunId = readonly ? null : (runIdParam ?? runIdOverride ?? generatedRunId)
  const effectiveTaskId = taskId ?? null
  const effectiveSegmentId = segmentId ?? null
  const effectiveNodeId = nodeId ?? worker?.dagNode ?? null

  // Wrap onEvent to inject exact identity into every event (hard requirement)
  const identityMeta = () => ({
    taskId: effectiveTaskId,
    runId: effectiveRunId,
    segmentId: effectiveSegmentId,
    nodeId: effectiveNodeId,
  })
  // v163: the provider's balance covers fewer output tokens than the model's
  // ceiling; the request was retried asking for less. Said, never silent.
  const budgetNotice = (b) => { try { onEvent?.({ type: "info", text: budgetText(b), ...identityMeta() }) } catch { /* a listener must never break the call */ } }
  // v169: a run slowed by the provider's stated limit says why
  const paceNotice = (pc) => { try { onEvent?.({ type: "info", text: paceText(pc), ...identityMeta() }) } catch { /* a listener must never break the call */ } }
  if (sub && rawOnEvent) {
    onEvent = (ev) => {
      try {
        rawOnEvent({ ...identityMeta(), ...ev, sub, role, toolCallId: ev?.callId ?? ev?.toolCallId ?? ev?.tool_call_id ?? null })
      } catch {}
    }
  } else if (rawOnEvent) {
    onEvent = (ev) => {
      try {
        rawOnEvent({ ...identityMeta(), ...ev, toolCallId: ev?.callId ?? ev?.toolCallId ?? ev?.tool_call_id ?? null })
      } catch {}
    }
  }

  const failoverOn = config?.failover === true || process.env.FORGE_FAILOVER === "1"
  // V5: the routing record of this run — one entry per provider switch
  const routing = []
  let routingEpoch = 0
  // the failover chain is built AFTER routing (below), from the provider that
  // actually runs — built here it started from the pre-route provider, so a
  // cross-provider route failed over back onto the provider that had just
  // failed and never tried the one you started on
  let chain = []
  const startProvider = p
  const earlyKlass = (() => { try { return classifyTask(task || "").class } catch { return "SMALL" } })()
  // v113 audit: the effort decision has to happen BEFORE the model is chosen.
  // It used to be resolved ~80 lines below, so applyModelChoice could not know
  // a run was deep and swapped in a fast, non-reasoning model — the capability
  // gate existed only on the failover path, which never ran. Same inputs as
  // before, just computed early; the value is reused below, not recomputed.
  const resProfile = resourceProfile()
  const { resolveThinking, isDeepLevel, thinkingFor, outputRoomFor, requestTimeFor, afterCheck } = await import("./thinking.js")
  let deepEffort = deep
  let v4Depth = null
  let v4Budget = null
  if (deepEffort === undefined) {
    const eff = resolveRunEffort({ config, task, klass: earlyKlass, tier: resProfile.tier })
    deepEffort = eff.deep
    v4Depth = eff.v4Depth
    v4Budget = eff.v4Budget
    if (eff.profile === "auto" && deepEffort && !resolveThinking({ config }).pinned) onEvent?.({ type: "info", text: eff.why, ...identityMeta() })
    onEvent?.({ type: "V4_COGNITIVE_DEPTH", depth: v4Depth, adaptiveBudget: v4Budget, ...identityMeta() })
  }
  // one thinking level for the run: the user's, or "high" for deep work
  const think = resolveThinking({ config, deep: deepEffort === true })
  if (think.pinned) deepEffort = isDeepLevel(think.level)
  // told once per model: the level it was asked for is not one it offers
  const thinkTold = new Set()
  const tellThinking = () => {
    if (!think.level || thinkTold.has(p.model)) return
    thinkTold.add(p.model)
    const t = thinkingFor({ protocol: p.protocol, baseUrl: p.baseUrl, model: p.model, level: think.level, listed: listedThinking(p) })
    if (think.pinned && t.note) onEvent?.({ type: "info", text: `thinking: ${t.note}`, ...identityMeta() })
  }
  // V5 — ONE ROUTING DECISION PER TASK. A controller (meta: its segments,
  // repair, verifier, crew roles, worktree nodes) that already routed this
  // provider passes `routedBy`; the sub-run executes on exactly that model
  // instead of re-selecting from its own prompt text — so the model the
  // controller tracks outcomes for is the model that actually ran.
  // Which model runs: modelroute.js decides (inherited → measured → joint),
  // and this run emits what it decided, in order.
  try {
    const { routeRun } = await import("./modelroute.js")
    const routed = routeRun({
      config, provider: p, task, klass: earlyKlass, deep: deepEffort === true,
      readonly, routedBy, cwd: process.cwd(),
      onError: (what, e) => swallowed("agent", what, e),
    })
    for (const ev of routed.events) {
      onEvent?.({ ...ev, ...identityMeta() })
      // V5: a route switch is a provider/model switch like a failover — the
      // run's routing record holds it too, not only the event stream
      const moved = ev.type === "JOINT_ROUTE" || (ev.type === "MODEL_SELECTED" && ev.switched !== false && ev.from && ev.to && ev.from !== ev.to)
      if (moved) {
        routingEpoch++
        routing.push({ epoch: routingEpoch, from: ev.from, to: ev.to, reason: String(ev.why ?? ev.reason ?? "").slice(0, 200), class: "route", kind: ev.type === "JOINT_ROUTE" ? "joint" : "measured", outcome: "pending", at: new Date().toISOString() })
      }
    }
    p = routed.provider
  } catch (e) { swallowed("agent", "model route", e) }
  if (failoverOn && !readonly) {
    try {
      chain = fallbackChain(config, p.name, { health: readHealth() })
      // a route that moved the run away from the provider you started on:
      // that provider is a fallback too (it was the one you chose)
      if (startProvider && (startProvider.name !== p.name || startProvider.model !== p.model) && !chain.some((c) => c.name === startProvider.name && c.model === startProvider.model)) {
        chain = [startProvider, ...chain.filter((c) => c.name !== startProvider.name)]
      }
    } catch (e) { swallowed("agent", "failover chain", e); chain = [] }
  }
  try {
    const { pickModelEmpiric } = await import("./empirics.js")
    const ranked = pickModelEmpiric({
      candidates: [{ provider: p.name, model: p.model }, ...chain.map((c) => ({ provider: c.name, model: c.model }))],
      limit: 4,
    })
    if (ranked[0]) onEvent?.({ type: "MODEL_EMPIRIC", ranking: ranked.slice(0, 3).map((r) => `${r.model}:${Math.round((r.rate || 0) * 100)}%n${r.samples}`), ...identityMeta() })
    if (chain.length && ranked.length) {
      const rate = new Map(ranked.map((r) => [r.model, Number(r.rate) || 0]))
      chain.sort((a, b) => (rate.get(b.model) ?? 0) - (rate.get(a.model) ?? 0))
    }
  } catch { /* empirics rank failover; they never steal the user's chosen model */ }
  let chainIdx = 0
  const isFailworthy = isFailoverWorthy
  // v101 P0: phase tracing. telemetry.js counts WHAT happened; this records
  // WHERE THE WALL-CLOCK WENT, so an optimization can be attributed to the
  // phase it claims to improve instead of judged on total runtime alone.
  const tracer = createTracer()
  const maxStepsInitial = Math.min(maxStepsOverride ?? config.agent?.maxSteps ?? AGENT_BUDGETS.maxSteps, readonly ? 10 : AGENT_BUDGETS.maxStepsHardCap)
  let maxSteps = maxStepsInitial
  const maxToolCallsInitial = Math.min(AGENT_BUDGETS.maxToolCallsHardCap, Math.max(10, config.agent?.maxToolCalls ?? AGENT_BUDGETS.maxToolCalls))
  let maxToolCalls = maxToolCallsInitial
  // v99 loopwise: productive step-budget auto-extension. The DIRECT one-shot
  // path (no maxStepsOverride) historically stopped dead at agent.maxSteps —
  // "run stopped at the step budget" — even when the run was demonstrably
  // still building (fresh writes, distinct tool use). Meta's segments
  // checkpoint and continue; the direct path had no such mercy, which is
  // exactly the "agent stops after ~25 steps" experience. Now: while the run
  // shows PRODUCTIVITY (recent successful writes or diverse tool use, no
  // signature loop, no error streak), the step AND tool-call budgets extend
  // in increments up to the SAME hard caps that always bounded them. A run
  // that stalls stops exactly as before (INCOMPLETE + checkpoint + resume) —
  // the extension never masks a stuck run, and budget exhaustion is STILL
  // never completion (§5/v93): the gate owns that contract unchanged.
  // Segment callers (meta) pass maxStepsOverride and are untouched: segment
  // boundaries are the checkpoint cadence, not a wall.
  const autoExtendEligible = !readonly && !verifier && sub == null && maxStepsOverride == null && config.agent?.autoExtendSteps !== false
  const skillsDir = resolveSkillsDir(config.skills?.dir)
  const memoryPath = path.join(DEFAULT_DIR, "memory.md")
  const runId = effectiveRunId
  const log = runId && journal ? openRun({ runId, task, cwd: process.cwd(), kind: "agent", provider: p.name, model: p.model }) : null
  if (!suppressRunEvents) onEvent?.({ type: "run_start", runId, task, planOnly, readOnly: readonly, role, taskId: effectiveTaskId, segmentId: effectiveSegmentId, nodeId: effectiveNodeId })

  // v92 "wirewise" P0 fix, still binding: the owner's control state must be
  // resolved BEFORE the plugin load and BEFORE the cognitive core (the v85
  // version of this bug declared it ~40 lines too low, a TDZ ReferenceError
  // got swallowed by a try{}catch{}, and user tool plugins silently never
  // loaded in agent runs).
  // v122 "yolowise": ONE resolved answer for the whole run. Every layer below
  // (governor authority, pre-edit critique, tool grants, read-only workers,
  // the capability router) reads this state instead of re-deriving its own.
  const yolo = yoloState(config)
  const unrestricted = yolo.unrestricted || yolo.yolo
  // v100 cognitionwise: ONE cognitive core on the DEFAULT path. Sub-agents
  // and the verifier stay executors — they inherit the parent's task, they
  // do not grow a second brain.
  let cognition = null
  if (!sub && !verifier && config.agent?.cognition !== false) {
    try {
      const { createCognition } = await import("./cognition.js")
      // Alpha Final: a controller sub-run hands in the task's understanding;
      // adopting it (not re-deriving from this step's text) keeps one version
      cognition = createCognition({ cwd: process.cwd(), objective: task, governorEnforce: yolo.governorEnforce, understanding })
      // V4 user-task wiring: activate the canonical intent/ambiguity contract
      // before the first governor decision. Without this boot call the
      // cognitive core existed but its user-understanding surface was never
      // populated on the live one-shot path.
      cognition.boot(task)
      onEvent?.({ type: "COGNITION_BOOTED", ...cognition.brief(), ...identityMeta() })
      try {
        const advice = cognition.self.advise({ klass: cognition.klass, currentModel: p?.model })
        onEvent?.({ type: "SELF_MODEL", calibrated: advice.snapshot.calibrated, samples: advice.snapshot.samples, weaknesses: advice.snapshot.weaknesses, recommend: advice.recommend?.model ?? null, autoSwitch: false, ...identityMeta() })
      } catch (e) { swallowed("agent", "self-model", e) }
    } catch (e) { swallowed("agent", "cognition boot", e) }
  }

  const isDelegatedSubAgent = readonly && !planOnly
  // What this project (and your bundles) bring for agents: text as text;
  // skills, servers and hooks only if you approved them (projectrun.js).
  let project = null
  try {
    const { projectForRun } = await import("./projectrun.js")
    project = await projectForRun(process.cwd(), { config, signal, runId, onEvent: (ev) => onEvent?.({ ...ev, ...identityMeta() }), hooks: !verifier && !config.tools?.confine?.root })
    config = project.withServers(config)
    if (sub == null) for (const text of project.notes) onEvent?.({ type: "info", text, ...identityMeta() })
  } catch (e) { swallowed("agent", "read project files", e); project = null }
  // SDKs Alfa installed for this project go first on PATH; one that is
  // nowhere is said at the start, not discovered by a failing build (sdk.js)
  let sdkText = ""
  try {
    const { useProjectSdks, sdkNotes } = await import("./sdk.js")
    const found = useProjectSdks(process.cwd())
    if (sub == null) for (const text of sdkNotes(found)) onEvent?.({ type: "info", text, ...identityMeta() })
    if (found.missing.length) sdkText = `\n\nSDKS: ${sdkNotes({ using: [], missing: found.missing }).join(". ")}. Only the user can install it; until then say that a build or test needing it was not run.`
  } catch (e) { swallowed("agent", "project SDKs", e) }
  const roleProfile = role ? project?.roles.get(role) ?? null : null
  let plugins = []
  let pluginHost = null // v21.1: isolated plugin workers, closed in `finally`
  if (config.tools?.plugins !== false) {
    try {
      const loaded = await loadToolPlugins(undefined, {
        reserved: BUILTIN_TOOL_NAMES,
        grants: config.tools?.pluginGrants ?? {},
        cwd: process.cwd(),
        startedAt: pluginStartedAt,
        allowNewPlugins: unrestricted || config.tools?.allowNewPlugins === true,
      })
      // v48: learned plugins are playbooks (indexLearnedPlugins / compose),
      // never a live plugin-host spawn. User ~/.forge/tools still load.
      plugins = loaded.tools
      pluginHost = loaded
      if (!isDelegatedSubAgent) {
        for (const pp of plugins) onEvent?.({ type: "info", text: `tool plugin loaded: ${pp.name}${pp.readOnly ? " (read-only)" : ""} — ${pp.source}`, ...identityMeta() })
        for (const e of loaded.errors) onEvent?.({ type: "info", text: `tool plugin skipped: ${e}`, ...identityMeta() })
      }
    } catch (e) { swallowed("agent", "load tool plugins", e) }
    // v93 gap fix §19: CREATED tools register here — but ONLY lifecycle
    // ACTIVE with passing behavioral verification (toolcreate.js loads
    // exactly those; CANDIDATE/TESTING/INACTIVE never reach the agent).
    try {
      const created = await loadActiveCreatedTools(process.cwd())
      if (created.length) {
        const safe = created.filter((t) => !BUILTIN_TOOL_NAMES.has(t.name) && !plugins.some((p) => p.name === t.name))
        plugins = [...plugins, ...safe]
        if (!isDelegatedSubAgent) for (const ct of safe) onEvent?.({ type: "info", text: `created tool loaded: ${ct.name} (tested, approved by you)`, ...identityMeta() })
      }
    } catch (e) { swallowed("agent", "load created tools", e) /* additive, never break the agent */ }
  }
  let mcpClients = []
  let mcpLoaded = []
  // V6: a confined run (forge improve) never connects MCP servers — an
  // external server can change state no worktree boundary can see
  if (config.tools?.confine?.root && config.tools?.mcp !== false) config = { ...config, tools: { ...config.tools, mcp: false } }
  if (!noTools && config.tools?.mcp !== false) {
    try {
      // A delegated sub-agent loads CACHE-ONLY: it never spawns a server itself.
      // v131: MCP servers now emit progress and log notifications. Routed
      // through the same onEvent the rest of the loop uses, a forty-second
      // server call stops being indistinguishable from a hung one.
      const mcpEvent = (ev) => {
        const p = ev?.params ?? {}
        const pct = Number(p.total) > 0 && Number.isFinite(Number(p.progress))
          ? ` ${Math.round((Number(p.progress) / Number(p.total)) * 100)}%` : ""
        // `reason` comes first among the fallbacks because it is the field the
        // only non-progress event actually sets: loadMcpTools emits
        // `mcp_reconnect` with `params: { reason }`, and reading just
        // `message`/`data` rendered it as a bare "mcp <server>:" — an empty
        // status line exactly when the user most wants to know why.
        const raw = p.message ?? p.reason ?? p.data?.message ?? p.data
        let what = (typeof raw === "object" && raw !== null ? JSON.stringify(raw) : String(raw ?? "")).slice(0, 160)
        // Still nothing to say? Name the event kind instead of printing a
        // bare "mcp <server>:" line — and if there is not even that, stay
        // silent: an empty status line is noise, not progress.
        if (!pct && !what.trim()) {
          const kind = ev?.method ?? ev?.type ?? p.level ?? ""
          if (!kind) return
          what = String(kind).slice(0, 60)
        }
        onEvent?.({ type: "info", text: `mcp ${ev.server}:${pct}${what ? " " + what : ""}`.trim(), ...identityMeta() })
      }
      // the MCP client (mcp.js) loads only when a server is configured: with
      // none, loadMcpTools has nothing to do, and the client is not startup work
      const mcp = configuredServers(config).length
        ? await (await import("./mcp.js")).loadMcpTools(config, isDelegatedSubAgent ? { cachedOnly: true, onEvent: mcpEvent } : { onEvent: mcpEvent })
        : { tools: [], clients: [], errors: [] }
      if (mcp.tools.length) {
        // v100 fabricwise: the capability fabric gates MCP tools BEFORE they
        // reach the model context — it drops tools that merely duplicate a
        // native one (the official filesystem/git servers collide exactly on
        // read_file/write_file/edit_file/git_status/git_diff/git_log) and, only
        // when a setup exceeds the external budget, keeps the ones relevant to
        // THIS task. Clients are unaffected: a withheld tool's server is still
        // connected/closed exactly as before, so nothing leaks and a later
        // segment with a different objective can surface it again.
        // v100: a delegated sub-agent is READ-ONLY by construction
        // (isDelegatedSubAgent = readonly && !planOnly). Before ToolAnnotations
        // existed, every MCP tool was hardcoded mutating, so the only safe
        // choice was to give the crew none at all. Now a server that DECLARES
        // readOnlyHint:true can be offered: those tools are exactly the ones
        // the read-only contract already permits (tools.js only adds a plugin
        // to WRITE_TOOLS when !readOnly), so this widens capability without
        // widening authority.
        mcpLoaded = isDelegatedSubAgent ? mcp.tools.filter((t) => t.readOnly === true) : mcp.tools
        mcpClients = mcp.clients
      }
      for (const e of mcp.errors) onEvent?.({ type: "info", text: `mcp server skipped: ${e}`, ...identityMeta() })
      if (mcp.errors.length) onEvent?.({ type: "info", text: `mcp: ${mcp.errors.length} server(s) not available — \`alfa mcp doctor\` checks each one and says how to fix it`, ...identityMeta() })
    } catch (e) { swallowed("agent", "load mcp tools", e) }
  }

  // ── THE SINGLE SELECTION ──────────────────────────────────────────────────
  // One call decides what capabilities this turn offers, across every registry.
  // Both underlying selectors are still the ones doing their own job (MCP
  // dedupe / circuit-breaker / budget; skill lifecycle / staleness) — what is
  // unified is the DECISION: one place, one combined view, one optional shared
  // ceiling. Previously these ran at two points in the loop with no shared
  // accounting, so nothing knew the combined context cost being offered.
  // v212: the caller may say what this task IS. An autonomous segment's task
  // text is forge's own continuation paragraph ("… regression + build …"),
  // which classified LARGE whatever the objective was; meta passes the
  // objective's class instead. Without it the text is classified, as before.
  const turnKlass = klassHint ?? (() => { try { return classifyTask(task || "").class } catch { return null } })()
  const turnSkillIndex = (config.skills?.enabled !== false && skillsDir)
    ? (() => { try { return mergeLearnedSkills(indexSkills(skillsDir), process.cwd()) } catch { return [] } })()
    : []
  const turnSelection = selectForTurn({
    task: String(task ?? ""),
    mcpPlugins: mcpLoaded,
    skillIndex: turnSkillIndex,
    pickSkillsFn: pickSkills,
    skillOptions: { klass: turnKlass, skillsDir, cwd: process.cwd() },
    nativeDefs: [],
    nativeNames: [...BUILTIN_TOOL_NAMES],
    createdTools: (() => { try { return listToolLife(process.cwd()) } catch { return [] } })(),
    stats: (() => { try { return loadToolStats(process.cwd())?.tools ?? null } catch (e) { swallowed("agent", "load tool stats", e); return null } })(),
    mcpOptions: {
      maxExternal: Number(config.mcp?.maxTools) > 0 ? Number(config.mcp.maxTools) : undefined,
      dedupe: config.mcp?.dedupe !== false,
      breaker: config.mcp?.breaker !== false,
    },
    contextBudget: Number(config.agent?.capabilityBudget) > 0 ? Number(config.agent.capabilityBudget) : 0,
    klass: turnKlass,
    cwd: process.cwd(),
    enforce: yolo.governorEnforce,
  })
  if (turnSelection.mcp.kept.length) {
    plugins = [...plugins, ...turnSelection.mcp.kept]
    for (const t of turnSelection.mcp.kept) onEvent?.({ type: "info", text: `mcp tool loaded: ${t.name} — ${t.source}`, ...identityMeta() })
  }
  {
    const keepCreated = new Set((turnSelection.created || []).map((t) => t.name))
    if (keepCreated.size || (turnSelection.trimmed || []).some((t) => t.kind === "created")) {
      plugins = plugins.filter((p) => !p.created || keepCreated.has(p.name) || namedIn(task, p.name))
    }
  }
  {
    const summary = formatSelection(turnSelection.mcp)
    if (summary && !isDelegatedSubAgent) onEvent?.({ type: "info", text: summary, ...identityMeta() })
    try {
      const line = formatRoute({ skills: turnSelection.skills, mcpKept: turnSelection.mcp.kept, trimmed: turnSelection.trimmed, policy: String(turnKlass || "") })
      if (line && !isDelegatedSubAgent) onEvent?.({ type: "info", text: line, ...identityMeta() })
    } catch { /* route summary is a view */ }
    for (const d of turnSelection.mcp.dropped) onEvent?.({ type: "mcp_tool_withheld", tool: d.name, reason: d.reason, ...identityMeta() })
    for (const t of turnSelection.trimmed) onEvent?.({ type: "capability_trimmed", capability: t.name, kind: t.kind, reason: t.reason, ...identityMeta() })
  }
  if (!isDelegatedSubAgent && (turnKlass === "LARGE" || turnKlass === "ARCHITECTURAL")) {
    try {
      const caps = capabilitiesImpliedByTask(task)
      if (caps.length) {
        const cov = capabilityCoverage({
          registry: defaultRegistry(),
          capabilities: caps,
          skills: turnSelection.skills,
          mcpTools: turnSelection.mcp.kept,
          createdTools: listToolLife(process.cwd()),
        })
        if (cov.gaps.length) {
          for (const g of cov.gaps) onEvent?.({ type: "CAPABILITY_GAP_DETECTED", capability: g, ...identityMeta() })
          // making a tool spends tokens, so it happens unasked only if you
          // turned it on (tools.makeTools); otherwise it is one suggestion
          const make = config.tools?.makeTools === true ? async (o) => (await import("./toolmake.js")).makeTool({ ...o, provider, signal }) : null
          const made = await considerCreateForGaps({ cwd: process.cwd(), gaps: cov.gaps, task, klass: turnKlass, make })
          for (const m of made) {
            if (m.proposed) {
              if (m.created) onEvent?.({ type: "TOOL_CREATED", tool: m.name, capability: m.capability, active: false, ...identityMeta() })
              onEvent?.({ type: "info", text: `a tool for ${m.capability} is made and tested, and waits for your yes: alfa tool activate ${m.name}`, ...identityMeta() })
            } else if (m.suggested) {
              onEvent?.({ type: "info", text: `nothing here can do ${m.capability}, again. To have a tool made and tested: ${m.command}`, ...identityMeta() })
            } else if (m.reused) {
              onEvent?.({ type: "info", text: `reused created tool ${m.name} for gap ${m.capability}`, ...identityMeta() })
            }
          }
          if (made.some((m) => m.reused)) {
            const fresh = await loadActiveCreatedTools(process.cwd())
            const safe = fresh.filter((t) => !BUILTIN_TOOL_NAMES.has(t.name) && !plugins.some((p) => p.name === t.name))
            plugins = [...plugins, ...safe]
          }
        }
      }
    } catch (e) { swallowed("agent", "create for gap", e) }
  }
  let lspSession = null
  // v98 shipwise: the autostart table counts too — the read-only LSP tools
  // (definition/references/hover/diagnostics) light up on any machine with a
  // first-party server binary on PATH, matching what layer 3 already reports
  // in the ladder (v96 wired autostart diagnostics; the TOOL surface was the
  // last surface still gated on user config alone).
  const lspConfigured = Object.keys(config.lsp?.servers || {}).length > 0
  const lspAutostart = (() => { try { return autostartAvailability({ config }).length > 0 } catch { return false } })()
  if (!isDelegatedSubAgent && !noTools && config.tools?.lsp !== false && (lspConfigured || lspAutostart)) {
    try {
      lspSession = createLspSession(config, { cwd: process.cwd() })
      plugins = [...plugins, ...lspSession.tools]
      for (const t of lspSession.tools) onEvent?.({ type: "info", text: `lsp tool available: ${t.name}`, ...identityMeta() })
    } catch { lspSession = null }
  }
  let subCounter = 0
  // v25: a mutating autonomous agent may run node -e / python -c and
  // in-project git --hard without tools.assumeYes. Read-only / plan / verifier
  // paths stay on explicit consent. assumeYes is NEVER auto-flipped — that
  // would also permit outside-project rm, sudo, metadata, apt-get, npm publish.
  const autonomous = !readonly && config.agent?.autonomous !== false
  const klass = klassHint ?? (() => { try { return classifyTask(task || "").class } catch { return null } })()
  // v103 §2/§3: WHERE this run is allowed to be. Resolved once, here, and used
  // by both the system prompt and the completion review.
  const runWorkspace = workspaceChoice?.workspace ?? (() => {
    try { return resolveWorkspace({ cwd: process.cwd(), task }) }
    catch (e) { swallowed("agent", "resolve workspace", e); return null }
  })()
  const pickedPlugins = selectPlugins(task || "", plugins, { klass })
  // V5 — A RUN THAT CARRIES OUT AN APPROVED PLAN KEEPS ITS CHECKLIST.
  // The plan's durable state (plans.js) is loaded, marked EXECUTING, and its
  // steps become this run's todo list (a plan-local file, locked against being
  // replaced). Each todo update is mirrored back onto the plan with the
  // evidence the RUNTIME saw during that step; the model's word alone never
  // resolves anything.
  let planRun = null
  if (plan?.slug && !planOnly && !readonly && !verifier && sub == null) {
    try {
      const P = await import("./plans.js")
      const planCwd = plan.cwd ?? process.cwd()
      const st = P.loadPlanState(plan.slug, planCwd)
      if (st && st.steps.length) {
        st.status = P.PLAN_LIFECYCLE.EXECUTING
        st.startedAt = st.startedAt ?? new Date().toISOString()
        const todoPath = P.planTodoPath(plan.slug, planCwd)
        P.seedPlanTodo(st, todoPath)
        P.savePlanState(st, planCwd)
        planRun = { P, state: st, todoPath, cwd: planCwd, mark: { w: 0, c: 0, t: 0 }, started: new Map(), nudges: 0, closed: false }
        onEvent?.({ type: "PLAN_EXECUTING", planId: st.planId, slug: st.slug, steps: st.steps.length, open: P.planProgress(st).open.length })
      }
    } catch (e) { swallowed("agent", "load plan checklist", e); planRun = null }
  }
  let taskLimits = [] // read from the request below; a delegate gets the same ones
  const tools = makeToolContext({
    plugins: pickedPlugins,
    // v160: the person's own words, which a memory `rule` must quote. Only on
    // the direct path: a meta segment's task is planner-written, and a
    // sub-agent's is the parent's — neither is what the person said.
    userText: sub == null && maxStepsOverride == null ? String(task ?? "") : null,
    cwd: process.cwd(),
    root: process.cwd(),
    timeoutSec: config.agent?.timeoutSec ?? AGENT_BUDGETS.timeoutSec,
    maxToolOutput: config.agent?.maxToolOutput ?? AGENT_BUDGETS.maxToolOutput,
    skillsDir,
    searchUrl: config.tools?.searchUrl || "",
    memoryPath,
    todoPath: planRun ? planRun.todoPath : path.join(DEFAULT_DIR, "todo.json"),
    // the findings report for THIS run (written only when a finding is recorded,
    // never in read-only runs) — .forge/ is the per-project state dir
    findingsPath: path.join(process.cwd(), ".forge", "findings", `${runId ?? "run"}.md`),
    runId,
    readOnly: readonly || verifier,
    mode: verifier ? "verifier" : "default",
    confine: config.tools?.confine?.root ? config.tools.confine : null,
    // v122: every grant comes from the resolved YOLO state (yolo.js) — the
    // agent loop and the tool layer can no longer disagree about what the
    // owner allowed, which is exactly how `--yolo` used to leak.
    allowOutsideProject: yolo.allowOutsideProject || unrestricted,
    // v104 §5: traversal is a SCOPE grant, not a risk grant — YOLO answers it,
    // a bare `unrestricted` still may not silently scan the whole home tree.
    allowOutsideTraversal: yolo.allowOutsideTraversal,
    allowSudo: yolo.allowSudo || unrestricted,
    allowNetworkUpload: yolo.allowNetworkUpload || unrestricted,
    allowInterpreterEval: yolo.allowInterpreterEval || unrestricted || autonomous,
    assumeYes: yolo.assumeYes || unrestricted,
    autonomous,
    unrestricted,
    yolo: yolo.yolo,
    readOnlyBashByClass: yolo.readOnlyBashByClass,
    fetchPrivateUrls: yolo.fetchPrivateUrls || unrestricted,
    delegateTimeoutSec: config.agent?.delegateTimeoutSec ?? AGENT_BUDGETS.delegateTimeoutSec,
    maxParallelDelegates: config.agent?.maxParallelSubAgents ?? (resProfile.tier === "low" ? 1 : AGENT_BUDGETS.maxParallelSubAgents),
    signal,
    subAgent: readonly && !planOnly,
    vision: config.tools?.vision !== false,
    visionProvider: { protocol: p.protocol, model: p.model, baseUrl: p.baseUrl },
    browser: config.tools?.browser !== false,
    delegateRunner: readOnly && !planOnly
      ? null
      : (subTask, subRole, bg = null) =>
        runAgent({
          config, provider: p, task: subTask, onEvent: rawOnEvent ? (ev) => rawOnEvent(ev) : null, signal: bg ? bg.signal : signal,
          ...(bg ? { inbox: bg.inbox } : {}),
          readOnly: true, maxStepsOverride: bg ? 30 : 10, role: subRole, sub: `w${++subCounter}`, inheritedLimits: taskLimits,
          taskId: effectiveTaskId, segmentId: effectiveSegmentId, nodeId: effectiveNodeId, runId: effectiveRunId,
        }).then((r) => r.text),
  })

  tools.ctx.projectSkills = project?.skills ?? null
  tools.ctx.projectRoles = project?.roles ?? null
  // a project's sub-agent profile may use FEWER tools, never more
  if (roleProfile?.tools || roleProfile?.denied?.length) {
    const may = (n) => n === "load_tools" || ((!roleProfile.tools || roleProfile.tools.includes(n)) && !roleProfile.denied.includes(n))
    const exec = tools.exec
    tools.defs = tools.defs.filter((d) => may(d.function.name))
    tools.exec = (name, args) => may(name) ? exec(name, args) : `BLOCKED: the sub-agent "${role}" is not set up to use ${name}`
  }
  if (project) tools.exec = project.wrap(tools.exec)

  // v207 — DEFERRED TOOL SCHEMAS. The core is offered; every other built-in
  // rides as a name on `load_tools` until the run loads it (tooldefer.js).
  // Offering is not authority: the executor below accepts every tool as
  // before, and a deferred tool called directly still runs (and is loaded).
  const deferTools = config.agent?.deferTools !== false && !noTools
  const { deferDefs, handleLoadTools, LOAD_TOOLS, CORE_TOOLS } = await import("./tooldefer.js") // not at boot: only a run needs it
  const loadedDeferred = new Set()
  const deferPreload = klass === "LARGE" || klass === "ARCHITECTURAL" ? ["delegate"] : []
  // v209: the LSP tools are offered up front only when a language server
  // serves a file type this project actually has (a shallow look, bounded)
  if (lspSession && await lspServesProject(config, process.cwd())) deferPreload.push(...lspSession.tools.map((t) => t.name))
  const allToolDefs = tools.defs
  const offeredNow = () => deferDefs(allToolDefs, { loaded: loadedDeferred, builtins: BUILTIN_TOOL_NAMES, task, preload: deferPreload })
  // `tools.defs` is what this run OFFERS: with deferral on, the core plus
  // whatever has been loaded, recomputed each time it is read
  if (deferTools) Object.defineProperty(tools, "defs", { get: () => offeredNow().offered, configurable: true, enumerable: true })
  const execOffered = (name, args) => {
    if (deferTools && name === LOAD_TOOLS) {
      const { offered, deferred } = offeredNow()
      const text = handleLoadTools(args, { deferredNames: deferred.map((d) => d.function.name), loaded: loadedDeferred, offeredNames: offered.map((d) => d.function.name) })
      onEvent?.({ type: "info", text: `load_tools: ${text.split("\n")[0]}`, ...identityMeta() })
      return text
    }
    if (deferTools && BUILTIN_TOOL_NAMES.has(name) && !CORE_TOOLS.has(name)) loadedDeferred.add(name)
    return tools.exec(name, args)
  }
  const intel = createToolIntel({
    exec: execOffered,
    ctx: {
      cwd: process.cwd(),
      root: process.cwd(),
      readOnly: readonly,
      // a read-only role may still run the tool layer's APPROVED verification
      // commands (tools.js: isReadOnlyViolation / verificationAllows) — the
      // same allowlist the executor enforces, never a wider one. Without it
      // the intelligence gate refused every bash call and the controller's
      // read-only verifier could not run a single check.
      // Only the VERIFIER gets this: plan-only, explorer and reviewer roles
      // keep the gate's old answer (no bash at all), exactly as before.
      readOnlyAllows: (name, args) => {
        try {
          if (tools.ctx?.mode !== "verifier") return false
          const ro = readOnlyOpts(tools.ctx)
          if (isReadOnlyViolation(name, args, true, ro)) return false
          return verificationAllows(name, args, ro).ok === true
        } catch { return false }
      },
      allowSudo: yolo.allowSudo || unrestricted,
      allowInterpreterEval: yolo.allowInterpreterEval || unrestricted || autonomous,
      assumeYes: yolo.assumeYes || unrestricted,
      autonomous,
      unrestricted,
      yolo: yolo.yolo,
    },
    config,
    onEvent,
    runId,
    taskId: effectiveTaskId ?? runId,
    task,
    plugins,
    legacyEvents: true,
    klass: earlyKlass,
  })
  if (!sub && config.tools?.explainRouting !== false) {
    try {
      const decision = intel.route(task, { constraints: { readOnly: readonly } })
      if (decision?.chain?.active?.length) {
        onEvent?.({ type: "info", text: `routing: ${decision.chain.reason}`, ...identityMeta() })
      }
    } catch (e) { swallowed("agent", "route model chain", e) }
  }

  // v24 semantic retrieval: when retrieval.embeddings is enabled, rerank the
  // memory/learnings/repo-map BM25 shortlists with provider embeddings BEFORE
  // the prompt is assembled. Embeddings only REORDER; they never widen.
  // Delegated read-only sub-agents stay on plain BM25. Every failure leaves
  // the *Block null → the exact v20.2 BM25 path.
  let memoryBlock = null
  let learningsBlock = null
  let repoMapBlock = null
  // v108: gathered here because it reads the task store, run journals and
  // engineering memory. A delegated sub-agent is deliberately excluded — it is
  // answering a narrow question inside a run that already has this context, and
  // paying for it again in every sub-agent is how a context budget disappears.
  //
  // A NEW TASK STARTS FROM ITS OWN COMMAND. It gets what forge has LEARNED
  // that matches this task (lessons, past episodes) — but not other runs'
  // goals, "next actions", blockers or unanswered questions: a run handed
  // those read "fix the login bug" as a continuation of last week's refactor.
  // agent.continuity: true opts back in to that work state; false turns the
  // whole block off, lessons included. Resuming a task
  // (forge tasks --resume) restores that task's own recorded state instead,
  // and a continued chat carries its conversation in the task brief.
  let continuityBlockText = null
  if (!isDelegatedSubAgent && task && config?.agent?.continuity !== false) {
    try {
      const { continuityBlock } = await import("./continuity.js")
      continuityBlockText = (await continuityBlock({ cwd: process.cwd(), query: task, maxChars: 1600, workState: config?.agent?.continuity === true })) || null
    } catch { /* continuity is context, never a gate — a run must not depend on it */ }
  }
  if (!isDelegatedSubAgent && task) {
    try {
      const embCfg = resolveEmbeddingsConfig(config)
      if (embCfg.ok) {
        const embedder = createEmbedder(embCfg)
        const [mem, learn, map] = await Promise.all([
          relevantMemoryAsync(task, { cwd: process.cwd(), embedder, alpha: embCfg.alpha, budgetMs: embCfg.rerankBudgetMs }),
          relevantLearningsAsync(task, { cwd: process.cwd(), embedder, alpha: embCfg.alpha, budgetMs: embCfg.rerankBudgetMs }),
          config.context?.repoMap === false
            ? Promise.resolve(null)
            : buildRepoMapAsync(process.cwd(), {
              query: task,
              embed: (texts) => embedder.embed(texts),
              alpha: embCfg.alpha,
              budgetMs: embCfg.rerankBudgetMs,
            }),
        ])
        memoryBlock = mem
        learningsBlock = learn
        if (map !== null) repoMapBlock = map
        // v93 sensewise: the same embedder powers the semantic_search tool's
        // hybrid rerank (BM25 stays the offline default; embeddings only
        // reorder). Delegated read-only sub-agents never get it — they stay
        // on plain BM25, same as their repo-map/memory shortlists.
        tools.ctx.semanticEmbed = (texts) => embedder.embed(texts)
        embedder.close()
        onEvent?.({ type: "info", text: `semantic retrieval: memory+repomap ranked by ${embCfg.provider}/${embCfg.model} (alpha ${embCfg.alpha})`, ...identityMeta() })
      }
    } catch { /* BM25 fallback — retrieval must never break a run */ }
  }

  // v101 P2: the prompt build is where the untraced time was hiding. When
  // embeddings are not configured (the default), agentSystemPrompt computes the
  // repo map, memory and learnings SYNCHRONOUSLY inside itself — three
  // independent retrievals, one after another, on the event loop.
  const endContext = tracer.span(PHASE.CONTEXT)
  let promptParts = null
  promptParts = agentSystemPromptParts({ klass: klassHint, cwd: process.cwd(), workspace: runWorkspace, skillsDir, skillsEnabled: config.skills?.enabled !== false, readOnly: readonly, planOnly, memoryPath, deep: deepEffort, role, task, extraContext, repoMap: config.context?.repoMap !== false, registry: intel.registry, memoryBlock, learningsBlock, repoMapBlock, config, plugins: pickedPlugins, skillPicks: turnSelection.skills, skillIndex: turnSelection.skillIndex, projectText: `${project?.block ?? ""}${sdkText}`.trim(), roleText: roleProfile ? `You are the sub-agent "${roleProfile.name}" of this project. Its instructions:\n${roleProfile.text}` : "", continuity: continuityBlockText, cognitionBlock: cognition && !readonly ? cognition.promptBlock() : null, v4Depth, v4Budget })
  if (project && sub == null && !isDelegatedSubAgent) {
    try { const said = await project.start(String(task ?? "")); if (said) extraContext = extraContext ? `${extraContext}\n\n${said}` : said } catch { /* shown by the hook itself */ }
  }
  let messages = [
    { role: "system", content: promptParts.full },
    // v164: plan mode used to drop extraContext, so a plan could not be given
    // the conversation it was for
    { role: "user", content: planOnly ? `${task}${extraContext ? `\n\n${extraContext}` : ""}\n\n(Produce a plan only — do not execute.)` : `${extraContext ? `${task}\n\n${extraContext}` : task}${planRun ? `\n\n${planRun.P.checklistBrief(planRun.state)}` : ""}` },
  ]
  // v166: continue a run that stopped (credits, a provider error, Ctrl+C, the
  // step budget) instead of starting over. Its conversation — the model's
  // tool calls and their REAL results — comes back, with a note saying where
  // it stopped; the system prompt is built fresh as for any run.
  if (continueFrom && !planOnly) {
    const prior = continuationMessages(continueFrom.messages)
    if (prior.length > 1) {
      messages = [messages[0], ...prior, { role: "user", content: resumeNote(continueFrom) }]
      const kept = prior.filter((m) => m.role === "tool").length
      onEvent?.({ type: "info", text: `continuing the stopped run — ${kept} earlier tool result(s) kept, not repeated` })
    }
  }
  // what a stopped run leaves for the next attempt (non-enumerable: a result
  // or error object that is serialized must not carry the whole conversation)
  const continuation = () => ({ messages: messages.slice(1), steps, task })
  // Audit 2026-10 (E3): what the run had DONE when it threw — the controller
  // and the CLI used to replace it with zeros, so a file written before a
  // provider error was "never written" (no files changed, no undo hint).
  // Read lazily: these bindings are declared further down.
  const partialOf = () => {
    try {
      const wrote = toolLog.some((t) => WRITE_TOOLS.has(t.name) && !String(t.result).startsWith("ERROR") && !String(t.result).startsWith("BLOCKED"))
      return {
        steps, runId, wrote,
        toolLog: toolLog.slice(),
        toolRecords: intel.records(),
        created: createdFiles.slice(),
        usage: { promptTokens: tokenUsage.prompt ?? 0, completionTokens: tokenUsage.completion ?? 0, totalTokens: (tokenUsage.prompt ?? 0) + (tokenUsage.completion ?? 0), latencyMs: tokenUsage.latencyMs ?? 0, toolCalls: toolLog.length, ...tokenUsage },
      }
    } catch { return null }
  }
  const withContinuation = (e) => {
    try { if (e && typeof e === "object" && !e.continuation) Object.defineProperty(e, "continuation", { value: continuation(), enumerable: false, configurable: true }) } catch { /* frozen errors stay as they are */ }
    try { if (e && typeof e === "object" && !e.partial) { const p = partialOf(); if (p) Object.defineProperty(e, "partial", { value: p, enumerable: false, configurable: true }) } } catch { /* frozen errors stay as they are */ }
    return e
  }
  endContext()
  // v89 perf: FORGE_DEBUG_PROMPT=<path> dumps the exact first request payload —
  // the ground truth for prompt-economy work (sizes per block, no guessing).
  if (process.env.FORGE_DEBUG_PROMPT) {
    try {
      const fsD = await import("node:fs")
      const payload = { systemChars: messages[0].content.length, systemPrompt: messages[0].content, userChars: messages[1].content.length, toolDefsChars: JSON.stringify((pickedPlugins.length ? null : null) ?? []).length }
      fsD.writeFileSync(process.env.FORGE_DEBUG_PROMPT, JSON.stringify(payload, null, 2))
    } catch { /* debug aid — never break a run */ }
  }

  let steps = 0
  let finalText = ""
  let retryBudget = RETRY_BUDGET
  let overflowBudget = 2
  // v90 empty-response resilience: a model turn with NO text and NO tool calls
  // used to end the run as "completed" with "(empty answer)" — a single
  // provider hiccup silently killed the task. Now the model is nudged and the
  // turn retried (same step budget); a persistent streak fails the run loudly.
    // v130: how many tokens one tool result may occupy in history before it is
  // summarised. Deliberately generous — this is a backstop against a runaway
  // log, not a routine trimmer, and a result that already fits is returned
  // untouched (byte-identical, so ordinary runs are unchanged).
  // v210: 2500 (~10 KB, Codex CLI's cap on what a command shows the model) —
  // the last turns are kept whole by masking, so one big result is re-sent in
  // full several times; the summary keeps head, tail and error lines.
  const TOOL_RESULT_TOKEN_BUDGET = Number(config.agent?.toolResultTokens) > 0
    ? Number(config.agent.toolResultTokens)
    : 2500
  const EMPTY_RESPONSE_RETRIES = 2 // + the initial attempt = 3 empty turns in a row before failing
  const EMPTY_NUDGE_PREFIX = "(system) your last response was empty"
  const BUDGET_NUDGE_PREFIX = "(system) tool-call budget exhausted"
  // the reserved final-answer turn (see finalGraceUsed) — an answer it produces is FORCED, never completion
  const STEP_GRACE_PREFIX = "(system) step budget reached"
  const STEP_GRACE_REFUSE_PREFIX = "(system) no more tool calls"
  const VERIFY_NUDGE_PREFIX = "(system) you changed files but never ran a check"
  // v101 P4: fires AT MOST ONCE per run, and only on a run that actually
  // changed something without ever checking it. See the gate below.
  let verifyNudgeFired = false
  // V5: how many times a finish was refused because the latest check is red
  let failedCheckRefusals = 0
  // Alpha Final: agent.requireCompletion (VERIFIED | ACCEPTED | COMPLETE).
  // "off"/absent → null → every use below is skipped (behaviour unchanged).
  // A sub-run that adopted the controller's understanding never enforces it:
  // the controller's own gate judges the whole task, not each step.
  const requireCompletion = (() => {
    const r = String(config.agent?.requireCompletion ?? "off").trim().toUpperCase()
    return ["VERIFIED", "ACCEPTED", "COMPLETE"].includes(r) && !understanding ? r : null
  })()
  let completionLevelRefusals = 0
  const completionShortfallNow = () => {
    if (!requireCompletion || !cognition) return null
    try {
      const gap = unverifiedWrites({ writesSoFar, commandChecks })
      const level = cognition.completion({ changedFiles: gap?.wrote ?? [], verification: gap?.unverified?.length ? "UNVERIFIED" : null, gateOk: null })
      return cognition.shortfall(requireCompletion, { level })
    } catch (e) { swallowed("agent", "completion shortfall", e); return null }
  }
  // V7 — THE GOAL CONTRACT'S PROHIBITIONS. Files the task names as not to be
  // changed (goal-contract.prohibitedTargets — negation + change verb + path,
  // nothing looser) are fingerprinted as the run found them; at the finish a
  // difference refuses the answer once, then blocks completion.
  let prohibitedRefusals = 0
  const prohibitedWatch = (() => {
    if (readonly || planOnly || verifier) return null
    try { const w = watchProhibited(task, process.cwd()); return w.targets.length ? w : null } catch { return null }
  })()
  const prohibited = prohibitedWatch?.targets ?? []
  // Strategic Core §31: the commands the task forbids ("don't push", "do not
  // publish", "don't add dependencies") are refused at the tool, before they
  // run — a push cannot be put back the way a file can. Read from the task
  // AND, for a controller worker, from the original request it adopted: a
  // worker's own task is one step of the plan, which rarely repeats the
  // user's "do not push".
  const forbiddenCommands = (() => {
    try {
      const said = understanding?.intent?.said ? String(understanding.intent.said) : ""
      return prohibitedCommands([said, String(task ?? "")].filter(Boolean).join("\n"))
    } catch { return [] }
  })()
  // A05: the general limits the user set ("change nothing", "run no commands",
  // "stay offline"), in whichever language they said it. Not a permission
  // system: full access stays full access, minus what this request ruled out.
  if (inheritedLimits) taskLimits = inheritedLimits
  else {
    try {
      const said = understanding?.intent?.said ? String(understanding.intent.said) : ""
      taskLimits = requestLimits([said, String(task ?? "")].filter(Boolean).join("\n")).filter((l) => !(l.id === "wait_approval" && plan))
    } catch { taskLimits = [] }
  }
  // …and what the rules could not read of a Kurdish request, the model is asked
  // about once; intentcard.js keeps only limits the request really states
  if (!inheritedLimits && !sub && !verifier && !planOnly && config.agent?.intentCard !== false) {
    try {
      const { readIntentCard } = await import("./intentcard.js")
      const card = await readIntentCard({ text: String(understanding?.intent?.said || task || ""), limits: taskLimits, provider: p, retry: config.retry, signal })
      if (card.asked) {
        taskLimits = card.limits
        restrictModelScope(modelScopeReason(null, taskLimits))
        onEvent?.({ type: "INTENT_CARD", added: card.added.map((l) => ({ id: l.id, phrase: l.phrase })), dropped: card.dropped.length, unclear: card.unclear, error: card.error ?? null, ...identityMeta() })
      }
    } catch (e) { if (signal?.aborted) throw e; swallowed("agent", "intent card", e) }
  }
  if (taskLimits.length) onEvent?.({ type: "REQUEST_LIMITS", limits: taskLimits.map((l) => ({ id: l.id, phrase: l.phrase })), ...identityMeta() })
  // Layer 6: the independent critic, once, before a direct run may finish. A
  // controller's worker holds one step of a task; the controller asks for the
  // whole (metacomplete.js).
  let criticReport = null
  const prohibitedChangedNow = () => { try { return prohibitedWatch ? prohibitedWatch.changed() : [] } catch { return [] } }
  // The checks the OBJECTIVE names (`jest src/p.test.js`) and whether it asks
  // for a FIX: neither may be excused as "already red before this run" — the
  // red check is the task (completion.checkStanding `targets`/`noPreexisting`).
  const objectiveChecks = await (async () => {
    try { const { commandsIn } = await import("./combine.js"); return commandsIn(String(task ?? "")) } catch { return [] }
  })()
  // "debug" counts only as the verb ("debug the failing login test"), not
  // as a noun ("add debug logging") — that task does not own an old red check
  const fixTask = /\b(fix(es|ed|ing)?|repair(s|ed|ing)?|resolve[sd]?)\b|^\s*(please\s+)?debug\b|\bdebug\s+(the|this|that|why|a|an)\b|\bmake\b[^.\n]{0,80}\bpass(es)?\b/i.test(String(task ?? ""))
  const standingNow = () => checkStanding({ commandChecks, writes: writesSoFar.length, targets: objectiveChecks, noPreexisting: fixTask })
  // A direct run (not a controller segment, worker or sub-agent — the
  // controller judges those against the whole objective) whose task asks for a
  // change: a named file must exist and something must have changed at the
  // final gate, not only when the governor stops the run.
  const directMutatingTask = (() => {
    if (readonly || planOnly || verifier || noTools || sub != null || worker != null || segmentId != null) return null
    try { const a = analyzeTask(task || ""); return a.mutating ? a : null } catch { return null }
  })()
  // the answer the nudge withdrew, kept ONLY as a fallback (see below)
  let withdrawnText = ""
  let emptyStreak = 0
  let cutText = "", cutStreak = 0 // v170: an answer being continued past the output limit
  // v94 masterwise (§6/§7): budget-nudge coercion tracking — see below
  let budgetNudgeFired = false
  let coercedByNudge = false
  let switchedOk = false
  let toolCallCount = 0
  const toolLog = []
  const commandChecks = []
  // v21.1 P1 — verification integrity: every check records WHAT it covered.
  // `writesSoFar` is the ordered list of files this run wrote; a check remembers
  // how many writes preceded it, so meta.js can tell "tests passed, THEN the
  // agent edited src/x.js" apart from "edited, then tests passed". The former
  // is stale evidence for src/x.js and must not verify it.
  const writesSoFar = []
  // v156: state-changing bash commands, in execution order — what a check
  // that went green after RUNNING something can credit (see provenRepairs)
  const commandsSoFar = []
  // V5: the plan run ends exactly once, whatever way the run ends
  function closePlanRun(status) {
    if (!planRun || planRun.closed) return
    planRun.closed = true
    try {
      syncPlanFromTodo()
      planRun.P.finishPlanRun(planRun.state, { runId, status })
      planRun.P.savePlanState(planRun.state, planRun.cwd)
      const prog = planRun.P.planProgress(planRun.state)
      onEvent?.({ type: "PLAN_FINISHED", planId: planRun.state.planId, status: planRun.state.status, completed: prog.completed, skipped: prog.skipped, open: prog.open.length, unevidenced: prog.unevidenced, ...identityMeta() })
    } catch (e) { swallowed("agent", "close plan run", e) }
  }
  // V5: mirror the run's todo list onto the approved plan, with evidence
  function syncPlanFromTodo() {
    if (!planRun) return
    const { P, state } = planRun
    const todo = P.readPlanTodo(planRun.todoPath)
    if (!todo) return
    const counters = { w: writesSoFar.length, c: commandChecks.length, t: toolLog.filter((x) => x.name !== "todo").length }
    let changed = false
    for (const it of Array.isArray(todo?.items) ? todo.items : []) {
      const step = state.steps.find((x) => x.id === it.stepId)
      const to = P.TODO_STEP_STATE[it.status]
      if (!step || !to || to === step.state) continue
      if (to === P.STEP_STATE.RUNNING) planRun.started.set(step.id, counters)
      let evidence = null
      if (to === P.STEP_STATE.COMPLETED) {
        const from = planRun.started.get(step.id) ?? planRun.mark
        const toolCalls = counters.t - from.t
        evidence = {
          source: "agent-run", runId,
          writes: [...new Set(writesSoFar.slice(from.w).map((f) => path.relative(process.cwd(), f) || f))].slice(0, 20),
          checks: commandChecks.slice(from.c).map((c) => ({ command: String(c.command).slice(0, 120), passed: c.passed, exitCode: c.exitCode })).slice(-8),
          toolCalls,
          // resolved on the model's word alone when nothing ran for it
          observed: toolCalls > 0,
        }
      }
      const r = P.applyStepUpdate(state, step.id, { to, reason: it.reason ?? null, evidence })
      if (r.ok && r.changed) {
        changed = true
        planRun.mark = counters
        onEvent?.({ type: "PLAN_STEP", planId: state.planId, step: step.id, state: to, goal: step.goal, observed: evidence ? evidence.observed : null, ...identityMeta() })
      }
    }
    if (changed) P.savePlanState(state, planRun.cwd)
  }
  // v158: lessons this run learned, by the check they are about — recorded the
  // moment the check went green, and at most once per check per run
  const learnedByCheck = new Map()
  /**
   * v158 — A REPAIR IS RECORDED WHEN IT IS PROVEN, NOT WHEN THE RUN ENDS.
   *
   * v135 recorded "fix that worked" in the end-of-run block, and only on a
   * run that ended COMPLETED. A check that went red and then green is proof
   * however the run ends — and measured with a real headless run, one that
   * went `npm test` red → `node setup.js` → green and then spun out its step
   * budget ended INCOMPLETE with 0 lessons. Worse, a run stopped by a signal
   * (a harness timeout's SIGTERM, `docker stop`) or killed outright never
   * reaches the end-of-run code at all.
   *
   * So: the moment a check passes after failing, what provenRepairs credits
   * for THAT check — the files written and state-changing commands run since
   * its last failure — is recorded, once per check per run. Nothing that
   * happens afterwards can lose it.
   */
  async function learnFromGreenCheck(check) {
    if (readonly || planOnly || verifier || sub) return
    // v168: by the normalized command — the same check typed two ways
    const key = normalizeCommand(check)
    if (learnedByCheck.has(key)) return
    try {
      const { recordLesson, provenRepairs } = await import("./lessons.js")
      // V5: ALL checks go in, so a repair another check already proved can be
      // narrowed out of this one's credit (lessons.narrowOverlapping)
      const r = provenRepairs({ commandChecks, writes: writesSoFar, writeSteps, commands: commandsSoFar })
        .find((x) => x.command === key && x.failures > 0 && (x.changed.length || x.ran.length))
      if (!r) return
      // v155: project-relative, as the blocked-run lesson already was — an
      // absolute path names one checkout, and it is what the model reads
      const changed = [...new Set(r.changed.map((f) => path.relative(process.cwd(), f) || f))]
      const did = [changed.length ? `changed ${changed.join(", ")}` : "", r.ran.length ? `ran ${r.ran.map((c) => `\`${c}\``).join(", ")}` : ""].filter(Boolean).join("; ")
      const res = recordLesson({
        failure: `${r.command} failed ${r.failures} time(s) before passing`,
        cause: r.symptom || `${r.command} was failing`,
        successfulRepair: `${did} — after which \`${r.command}\` passed`,
        check: r.command, repairFiles: changed, repairCommands: r.ran,
        applicableContext: task, task,
        symptoms: r.symptom, rootCause: r.symptom || r.command,
        files: changed, model: p?.model ?? provider?.model ?? null,
        strategy: `${r.attempts} attempt(s) at ${r.command}`,
        // Higher than the blocked-run lesson's 0.35: this one was OBSERVED
        // to work — same command, same tree, red then green — rather than
        // proposed. It is still one run's evidence, not a law.
        confidence: 0.7,
      }, process.cwd())
      learnedByCheck.set(key, res?.id ?? null)
      onEvent?.({ type: "info", text: `learned: ${r.command} went green after ${did}`, ...identityMeta() })
    } catch { /* a lesson is a by-product; it never changes the verdict */ }
  }
  const readsSoFar = []
  const createdFiles = []   // v103 §2 — a subset of writesSoFar: brand-new files
  const outsideWrites = [] // v104 §4 — writes that landed outside the workspace
  // v99 loopwise extension evidence: step-numbered writes, bounded tool
  // signature counts (loop detection, execcontroller §10 rule), and the
  // extension bookkeeping itself.
  const writeSteps = []
  const toolSigCounts = new Map()
  // v115: the SAME call producing the SAME result, back to back. toolSigCounts
  // already existed and already encoded the judgement that a repeated
  // signature is a spin — but it was only ever consulted to withhold extra
  // budget, never to stop. Reproduced: a model that re-issued one bash call
  // ran it 40/40 steps, 1 distinct signature, and forge paid for every round
  // trip. Consecutive identical call AND identical result is not a heuristic:
  // no new information is arriving, so another turn cannot help.
  // v118: a governor STOP is a CANDIDATE. These track how often the candidate
  // was refused and why, so a blocker that never clears cannot spin forever.
  let completionCandidates = 0
  let completionAbandoned = false
  let completionBlockedThisTurn = false
  const completionBudget = new Map()
  let lastCompletionBlocker = null
  let sameBlockerRun = 0
  let completionVerdict = null
  let governorNote = null
  let lastSigResult = null
  let sameSigResultRun = 0
  let loopHalt = null
  let stepExtensions = 0
  let lastExtensionEvidence = null
  // Waiting on a background process is not spinning. `process poll` on the
  // same id with the same wait_ms has an identical SIGNATURE every time, so
  // four polls of a long test run were read as a loop: the budget was not
  // extended and the run ended at 25/25 with no answer (audit of 2026-10-04:
  // 8 of 25 steps were polls of one `npm test`). Polls are counted here
  // instead, with their own, higher bound.
  const pollCounts = new Map()
  const POLL_SPIN_LIMIT = 12
  // One grace turn when the budget runs out with no answer: the model is told
  // to stop calling tools and write what it has, instead of the run ending
  // with only "the run's own record".
  let finalGraceUsed = false
  const graceEligible = sub == null && maxStepsOverride == null && !verifier
    && config.agent?.autoExtendSteps !== false && config.agent?.finalAnswerTurn !== false
  const repoState = (() => {
    try {
      const head = execFileSync("git", ["rev-parse", "HEAD"], { cwd: process.cwd(), stdio: ["ignore", "pipe", "ignore"], timeout: 2000 }).toString().trim()
      const dirty = execFileSync("git", ["status", "--porcelain"], { cwd: process.cwd(), stdio: ["ignore", "pipe", "ignore"], timeout: 3000 }).toString().trim().split("\n").filter(Boolean).length
      return { head, dirty }
    } catch { return null }
  })()
  const tokenUsage = { prompt: 0, completion: 0, total: 0, estimated: false }
  // v139: prompt-cache accounting. v138 placed the breakpoints; nothing
  // checked they were ever HIT, and a cache that silently stops working looks
  // exactly like one that works — same answers, no error, full price.
  // Whole-run totals, reported in the usage event.
  const cacheUsage = { read: 0, written: 0, uncached: 0, saw: false }
  // The HEALTH window is separate, and is per provider/model. A prompt cache
  // belongs to one model at one provider: after a failover, the new provider
  // has legitimately never read a cache, and judging it on the old one's
  // counters accuses it of a fault it cannot yet have had. The window's
  // `warned` flag resets with it, so each provider gets one warning at most.
  let cacheWindow = { key: null, read: 0, written: 0, uncached: 0, steps: 0, saw: false, warned: false }
  let waitingForUser = false
  let runOk = false
  let waitWhy = ""
  let waitDecision = null
  let intentAnswer = null // the user's answer to this request's own question
  let governorHalt = false
  let lastGov = null
  let lastAuth = null
  let ended = false
  const endRun = (status, extra = {}) => {
    if (ended) return
    ended = true
    // Background processes this run started and left running (audit
    // 2026-10-04: `lane1` was still running when the run stopped, and nothing
    // said so). They are kept on purpose — a dev server may be the point — but
    // the user is told, with the way to stop them.
    try {
      const mine = new Set()
      for (const t of toolLog) if (t.name === "process") { const m = /^spawned (\S+)/.exec(String(t.result)); if (m) mine.add(m[1]) }
      if (mine.size) {
        const live = (getProcessManager().list()?.live ?? []).filter((e) => mine.has(e.id))
        if (live.length) onEvent?.({ type: "info", text: `still running from this run: ${live.map((e) => `${e.id}${e.pid ? ` (pid ${e.pid})` : ""}`).join(", ")} — stop with the process tool (kill) or they end when Alfa exits`, ...identityMeta() })
      }
    } catch { /* a notice must never break the run's end */ }
    if (log && !extra.keepRunning) log.end(status, extra)
    else if (log) log.flush()
    if (!suppressRunEvents) onEvent?.({ type: "run_end", runId, status, steps, toolCalls: toolLog.length, text: extra.text ?? "", error: extra.error ?? null, wrote: extra.wrote ?? false, tools: intel.stats(), taskId: effectiveTaskId, segmentId: effectiveSegmentId, nodeId: effectiveNodeId })
  }
  try {
    // v99 loopwise: the loop gate. `steps >= maxSteps` no longer ends the run
    // unconditionally on the DIRECT path — first ask whether the run is still
    // PRODUCTIVE (see productiveExtension). Productive runs get more budget
    // (bounded by the same hard caps); unproductive or ineligible runs break
    // to the honest budget-hit handling below, exactly as v98 did.
    // v124: how far a productive run may extend. This used to be the absolute
    // hard cap alone, which made `maxSteps` meaningless for anyone who set it
    // SMALL: the increment has a floor of 32, so `maxSteps: 4` extended 32
    // times to the 1000-step cap. Measured with a mock model that writes a
    // different file every turn — the shape that always looks productive —
    // `maxSteps: 4` ran 517 model calls, and 8 and 16 ran 521 and 529. The
    // requested budget was not bounding the run at all; `maxToolCallsHardCap`
    // was, at 500.
    //
    // The ceiling now scales with what was ASKED for. EXTENSION_FACTOR is
    // chosen so the DEFAULT is unchanged: 80 x 13 = 1040, clamped to the 1000
    // hard cap exactly as before. A deliberately small budget now means
    // something — `maxSteps: 4` tops out at 52 instead of 1000 — while a
    // healthy default run extends exactly as it always did.
    const EXTENSION_FACTOR = 13
    const extensionCeiling = Math.min(AGENT_BUDGETS.maxStepsHardCap, Math.max(maxStepsInitial, maxStepsInitial * EXTENSION_FACTOR))
    const toolCallCeiling = Math.min(AGENT_BUDGETS.maxToolCallsHardCap, Math.max(maxToolCallsInitial, maxToolCallsInitial * EXTENSION_FACTOR))
    const EXT_WINDOW = 10 // steps of recent behavior the judgment reads
    // why the last extension was refused, when the reason is worth saying
    let extensionRefusal = null
    const productiveExtension = () => {
      if (!autoExtendEligible) return null
      if (signal?.aborted) return null
      if (maxSteps >= extensionCeiling) return null
      // (a) signature loop — execcontroller §10 rule: the same tool+args
      // signature 4+ times total is a spin; more budget cannot help it
      for (const [, n] of toolSigCounts) if (n >= 4) return null
      for (const [, n] of pollCounts) if (n >= POLL_SPIN_LIMIT) return null
      // (b) recent error streak — the last 6 tool results all failed
      const recent = toolLog.slice(-6)
      if (recent.length === 6 && recent.every((t) => String(t.result).startsWith("ERROR") || String(t.result).startsWith("BLOCKED"))) return null
      // (b2) thrashing — the same check failing across DIFFERENT edits with no
      // pass in between. Each edit is a fresh write, so (c) below would call
      // it productive and grant up to EXTENSION_FACTOR× the budget to a patch
      // loop. The governor already answers thrashing with REPLAN; more steps
      // of the same loop are not progress (Strategic Core §20/§21).
      // Same rule as the governor's `looping` signal, so the two agree.
      const thrash = thrashingFailure({ commandChecks })
      if (thrash) {
        extensionRefusal = { reason: "thrashing", command: thrash.command, fails: thrash.fails, editsBetween: thrash.editsBetween }
        return null
      }
      // (c) productivity: a successful write or a passing verification
      // command in the window, OR diverse tool use (>= 4 distinct
      // signatures) — read-heavy exploration counts as progress too
      const sinceStep = steps - EXT_WINDOW
      const wroteRecently = writeSteps.some((s) => s > sinceStep)
      const verifiedRecently = commandChecks.some((c) => c.passed && (c.step ?? 0) > sinceStep)
      const recentSigs = new Set()
      for (const t of toolLog) if ((t.step ?? 0) > sinceStep) recentSigs.add(`${t.name}:${String(t.result).slice(0, 40)}`)
      const diverse = recentSigs.size >= 4
      if (!(wroteRecently || verifiedRecently || diverse)) return null
      return { wroteRecently, verifiedRecently, diverse, distinctRecent: recentSigs.size }
    }
    // only a run that used `delegate` in the background loads subagents.js
    let subAgents = null
    const loadSubs = async () => (subAgents ??= sub == null && (keepSubAgents || toolLog.some((t) => t.name === "delegate")) ? await import("./subagents.js") : null)
    const backgroundBusy = async () => Boolean((await loadSubs())?.runningSubs(runId).length)
    const backgroundNews = async () => [
      ...(inbox?.() ?? []).map((t) => `(from the main agent) ${t}`),
      ...((await loadSubs())?.takeReports({ cwd: process.cwd() }) ?? []),
    ]
    while (true) {
      // v115: a run that is provably repeating itself stops here. Detected at
      // the tool-result site below (same call, same result, LOOP_HALT_REPEATS
      // times in a row) and acted on at the top of the next turn, so the loop
      // never pays for another model round trip to learn nothing.
      if (loopHalt) break
      if (steps >= maxSteps) {
        // the reserved answer turn has been spent: nothing extends past it
        if (finalGraceUsed) break
        extensionRefusal = null
        const evidence = productiveExtension()
        if (evidence) {
          const prevSteps = maxSteps
          maxSteps = Math.min(maxSteps + Math.max(maxStepsInitial, 32), extensionCeiling)
          // tool-call budget grows with it (same increment, same ceiling rule) so
          // a healthy long run is not nudge-choked one extension in
          maxToolCalls = Math.min(maxToolCalls + Math.max(maxStepsInitial, 32), toolCallCeiling)
          stepExtensions++
          lastExtensionEvidence = evidence
          onEvent?.({ type: "step_budget_extended", from: prevSteps, to: maxSteps, extension: stepExtensions, evidence, ...identityMeta() })
        } else {
          if (extensionRefusal) onEvent?.({ type: "step_budget_not_extended", at: maxSteps, ...extensionRefusal, ...identityMeta() })
          // Reserve ONE turn for the answer instead of ending with only "the
          // run's own record". Never for a loop halt, an abort, a tool-less run
          // or a run that already has an answer; never twice.
          // Direct runs only: a meta segment (maxStepsOverride) is continued by
          // its caller on budgetHit, and autoExtendSteps:false / finalAnswerTurn:false
          // keep the exact v98 stop.
          if (!graceEligible || loopHalt || signal?.aborted || noTools || String(finalText ?? "").trim()) break
          finalGraceUsed = true
          budgetNudgeFired = true
          maxSteps += 1
          const graceFindings = tools.ctx?._findings ?? []
          messages.push({ role: "user", content: `(system) step budget reached (${steps} steps). Do NOT call any more tools. Write your final answer now from what you already have: what you found, what is verified and what is not, any problems you hit, and what is left to do.${graceFindings.length ? `\n\nYour recorded findings (build the answer on these):\n${renderFindings(graceFindings)}` : ""}` })
          onEvent?.({ type: "info", text: `step budget reached (${steps} steps) — one final turn reserved for the answer`, ...identityMeta() })
        }
      }
      // what a background sub-agent reported, or what this one was told
      for (const text of await backgroundNews()) messages.push({ role: "user", content: text })
      steps++
      log?.step(steps)
      onEvent?.({ type: "step", step: steps, ...identityMeta() })
      if (cognition && !readonly) {
        try {
          completionBlockedThisTurn = false
          let gov = cognition.next({
            steps,
            // the model that is actually running this step: the joint ledger
            // credits the run's outcome to it, not to a model it only scored
            model: p?.model ?? "",
            writes: writesSoFar.length,
            unverified: unverifiedWrites({ writesSoFar, commandChecks }).unverified,
            inspected: toolLog.some((t) => t.name === "read_file" || t.name === "glob_files" || t.name === "grep" || t.name === "grep_files" || t.name === "git_status"),
            hasPlan: planOnly || toolLog.some((t) => t.name === "todo" || t.name === "think"),
            failed: toolLog.slice(-3).every((t) => String(t.result).startsWith("ERROR")) && toolLog.length >= 3,
            // looping = the SAME call repeated (exact-repeat guard) OR the same
            // check failing across DIFFERENT edits (thrashing): both mean "stop
            // patching, change hypothesis", which the governor answers with REPLAN
            looping: [...toolSigCounts.values()].some((n) => n >= 4) || Boolean(thrashingFailure({ commandChecks })),
            pendingDecision: waitingForUser,
          })
          lastGov = gov
          lastAuth = cognition.enforce(gov)
          // once the user has answered, the same question is no reason to stop
          if (intentAnswer && lastAuth.waitForUser) { gov = { ...gov, action: "EXECUTE", why: `the user answered: ${intentAnswer}` }; lastGov = gov; lastAuth = cognition.enforce(gov) }
          onEvent?.({ type: "GOVERNOR_ACTION", action: gov.action, why: gov.why, depth: gov.depth, voi: gov.voi, enforce: lastAuth.enforce, halt: lastAuth.halt, ...identityMeta() })
          if (lastAuth.waitForUser) {
            onEvent?.({ type: "USER_INTENT_CONFLICT", why: gov.why, ...identityMeta() })
            let proceed = false, refusedBy = null
            try {
              const { createDecisionEngine, DECISION_TYPE } = await import("./decisionengine.js")
              const eng = createDecisionEngine({ cwd: process.cwd(), taskId: effectiveTaskId })
              const hypos = cognition.user?.understanding?.intentHypotheses || []
              const asked = eng.ask({
                type: DECISION_TYPE.CLARIFICATION,
                // the whole request: two that only begin alike are two questions
                key: `governor-intent-${shortHash(String(task))}`,
                title: "Ambiguous or irreversible intent — decision required",
                question: gov.why || "which interpretation should I execute?",
                options: hypos.length
                  ? hypos.slice(0, 6).map((h) => ({ id: h.id, label: String(h.meaning || h.goal || h.id).slice(0, 200) }))
                  : [{ id: "clarify", label: "clarify the intended outcome" }, { id: "smallest", label: "proceed with the smallest reversible interpretation" }],
                reason: "governor ASK — inspect cannot collapse competing intent hypotheses",
                taskId: effectiveTaskId,
              })
              const prior = asked?.skipped ? asked.prior : null
              if (prior?.status === "ANSWERED") {
                const said = [prior.answer, prior.answer_note].filter(Boolean).join(" — ")
                onEvent?.({ type: "DECISION_NEEDED", id: prior.decision_id, skipped: true, why: asked.why, ...identityMeta() })
                if (saysNo(said)) refusedBy = said
                else {
                  proceed = true
                  intentAnswer = [prior.options?.find((o) => o.id === prior.answer)?.label, prior.answer_note].filter(Boolean).join(" — ") || said
                  messages.push({ role: "user", content: `(system) you asked the user "${String(prior.question).slice(0, 300)}" and they answered: ${intentAnswer}\nCarry out the request that way.` })
                  gov = { ...gov, action: "EXECUTE", why: `the user answered: ${intentAnswer}` }; lastGov = gov; lastAuth = cognition.enforce(gov)
                }
              } else if (prior && prior.status !== "PENDING") {
                // cancelled or expired a moment ago: that is no permission
                onEvent?.({ type: "DECISION_NEEDED", id: prior.decision_id, skipped: true, why: asked.why, ...identityMeta() })
                refusedBy = `the question about it was ${String(prior.status).toLowerCase()}`
              } else {
                if (prior) { asked.decision_id = prior.decision_id }
                waitDecision = asked
                onEvent?.({ type: "DECISION_NEEDED", id: asked?.decision_id, skipped: !!asked?.skipped, ...identityMeta() })
                try {
                  const { openTask, TASK_STATUS } = await import("./taskstate.js")
                  if (effectiveTaskId) {
                    const ts = openTask(effectiveTaskId, { create: false, cwd: process.cwd() })
                    ts?.transition?.(TASK_STATUS.WAITING_FOR_USER, { reason: gov.why })
                  }
                } catch { /* task record is optional on one-shot agent */ }
              }
            } catch (e) { swallowed("agent", "governor ask", e) }
            if (!proceed) {
              waitingForUser = true
              waitWhy = refusedBy ? `not started, because of the answer to this same request: ${refusedBy}` : gov.why || "governor ASK"
              try { cognition.persist() } catch { }
              break
            }
          }
          if (lastAuth.halt && gov.action === "STOP") {
            // v118 — STOP IS A CANDIDATE, NOT A VERDICT.
            //
            // It used to halt here and, because the halt wrote its own reason
            // into finalText, the completion gate downstream then read that
            // sentence as the model's answer and returned COMPLETED.
            // Reproduced: "create one.js and two.js" wrote one.js, never wrote
            // two.js, never answered — and reported COMPLETED, reason
            // GOVERNOR_STOP, with the governor quoting itself as the answer.
            //
            // The contract cannot catch this: its own verdict is "goal
            // satisfied OR no open requirements", so an EMPTY contract is a
            // closed one. So the candidate is now asked the question the
            // contract cannot ask — is the outcome true on disk?
            completionCandidates++
            const cov = unverifiedWrites({ writesSoFar, commandChecks })
            const named = (() => { try { return analyzeTask(task || "").files ?? [] } catch { return [] } })()
            const mutating = (() => { try { return Boolean(analyzeTask(task || "").mutating) } catch { return false } })()
            completionVerdict = evaluateCompletion({
              task, namedFiles: named, cwd: process.cwd(),
              wrote: writesSoFar.length > 0, mutating,
              // the governor's note is explicitly NOT an answer
              modelAnswered: String(finalText ?? "").trim().length > 0,
              unverified: cov.unverified, commandChecks,
              requireVerification: config.agent?.requireVerification === true,
              klass: turnKlass ?? klass ?? "SMALL",
              // v124: `completion.requireEvidence: false` (which full control
              // implies) waives the covering-check EVIDENCE blocker only, and
              // the verdict then reads COMPLETED_UNVERIFIED — a failing check,
              // a missing answer or a no-op mutation still block.
              requireEvidence: yolo.requireCompletionEvidence !== false,
              // V5: the evidence epoch — only checks on the current tree count
              writeCount: writesSoFar.length,
            })
            onEvent?.({
              type: "COMPLETION_CANDIDATE", why: gov.why, attempt: completionCandidates,
              ok: completionVerdict.ok, evidence: completionVerdict.evidence.positive.slice(0, 4),
              ...identityMeta(),
            })
            if (completionVerdict.ok) {
              // v119: this candidate passed. If an earlier one was refused,
              // that refusal just proved it was catching a real premature stop
              // — record WHICH attempt cleared it, because that becomes the
              // floor the budget can never be squeezed below.
              if (lastCompletionBlocker) {
                try {
                  const { recordCompletionOutcome, COMPLETION_OUTCOME } = await import("./metalearn.js")
                  recordCompletionOutcome({
                    cwd: process.cwd(), klass: turnKlass ?? klass ?? "SMALL",
                    blocker: lastCompletionBlocker, outcome: COMPLETION_OUTCOME.CLEARED, attempt: sameBlockerRun,
                  })
                } catch { /* calibration is a view, never a gate */ }
              }
              governorHalt = true
              onEvent?.({ type: "GOVERNOR_STOP", why: gov.why, ...identityMeta() })
              // Kept OUT of finalText: a note about stopping is not an answer,
              // and the gate must not be able to mistake one for the other.
              governorNote = `Governor stopped: ${gov.why}`
              try { cognition.persist() } catch { }
              break
            }
            const code = completionVerdict.blockers[0].code
            if (code === lastCompletionBlocker) sameBlockerRun++
            else { lastCompletionBlocker = code; sameBlockerRun = 1 }
            onEvent?.({
              type: "COMPLETION_BLOCKED", attempt: completionCandidates, blocker: code,
              why: completionVerdict.blockers[0].why, next: completionVerdict.next,
              repeats: sameBlockerRun, ...identityMeta(),
            })
            // §18: continuing forever on a blocker that never clears is the
            // other way to be wrong. Three refusals of the SAME blocker means
            // the run cannot clear it by itself — end INCOMPLETE and say which
            // blocker won, never COMPLETED.
            // v119: how many attempts this blocker gets is what THIS project
            // measured, not a constant. Read once per run per blocker.
            if (!completionBudget.has(code)) {
              let budget = COMPLETION_BLOCKER_REPEATS
              try {
                const { completionAttemptsFor } = await import("./metalearn.js")
                budget = completionAttemptsFor({
                  cwd: process.cwd(), klass: turnKlass ?? klass ?? "SMALL",
                  blocker: code, fallback: COMPLETION_BLOCKER_REPEATS,
                }).attempts
              } catch { /* an unreadable store means the default, never zero */ }
              completionBudget.set(code, Math.max(1, Number(budget) || COMPLETION_BLOCKER_REPEATS))
            }
            if (sameBlockerRun >= completionBudget.get(code)) {
              governorHalt = true
              onEvent?.({ type: "COMPLETION_ABANDONED", blocker: code, repeats: sameBlockerRun, ...identityMeta() })
              completionAbandoned = true
              try {
                const { recordCompletionOutcome, COMPLETION_OUTCOME } = await import("./metalearn.js")
                recordCompletionOutcome({
                  cwd: process.cwd(), klass: turnKlass ?? klass ?? "SMALL",
                  blocker: code, outcome: COMPLETION_OUTCOME.ABANDONED, attempt: sameBlockerRun,
                })
              } catch { /* calibration is a view, never a gate */ }
              governorNote = `stopped BLOCKED: ${completionVerdict.blockers[0].why} — ${sameBlockerRun} completion attempts did not clear it`
              try { cognition.persist() } catch { }
              break
            }
            // §48/§49: the model is told the real reason, not "continue" — and
            // then execution falls THROUGH to the model call below. Restarting
            // the loop here would re-ask the governor before the model ever got
            // the chance to clear the blocker, which is its own kind of spin.
            //
            // And the authority has to move with the decision. authorityFor(STOP)
            // forbids every write tool, which is correct for a STOP and absurd
            // for a REFUSED one: the model would be told "next required action:
            // EXECUTE — create two.js" on a turn where write_file is masked out
            // of its tool list. The governing action is now the blocker's, so
            // the authority is re-derived from it.
            completionBlockedThisTurn = true
            lastGov = { ...gov, action: completionVerdict.next, why: completionVerdict.blockers[0].why, stop: false }
            lastAuth = cognition.enforce(lastGov)
            gov = lastGov
          }
          if (!noTools) {
            // v118: a refused completion candidate replaces the generic step
            // directive with the actual blocker — the model is told what is
            // missing, not merely told to keep going.
            const blocked = completionBlockedThisTurn && completionVerdict && !completionVerdict.ok
            upsertGovernorMessage(messages, blocked
              ? `${GOV_PREFIX} ${formatCompletionBlock(completionVerdict)}`
              : cognition.stepDirective(gov, lastAuth))
          }
          if (gov.action === "SEARCH" && !cognition.lastAcquire) {
            try {
              const plan = cognition.acquirePlan?.() || { tool: "grep_files", query: String(task).slice(0, 80), method: "REPO", why: "governor SEARCH" }
              const acq = runAcquire(plan, { cwd: process.cwd() })
              cognition.observeAcquire(acq)
              ingestAcquire({
                cwd: process.cwd(),
                task,
                klass: turnKlass,
                records: [{ name: acq.tool, tool: acq.tool, result: acq.preview || acq.skipped || "", status: acq.ok ? "ok" : "error" }],
              })
              const body = acq.skipped
                ? `(acquire skipped) ${acq.tool} — ${acq.skipped}`
                : `(acquire ${acq.ok ? "ok" : "empty"}) ${acq.tool} ${acq.query || ""}\n${String(acq.preview || "").slice(0, 1800)}`
              messages.push({ role: "user", content: body })
              onEvent?.({ type: "ACQUIRE_RAN", tool: acq.tool, ok: acq.ok === true, skipped: acq.skipped || null, hits: acq.hits ?? 0, ...identityMeta() })
            } catch (e) { swallowed("agent", "governor SEARCH acquire", e) }
          }
          if ((gov.action === "EXECUTE" || gov.action === "REPAIR") && !cognition.openPrediction) {
            const pred = cognition.predict({
              action: gov.action,
              objective: task,
              reads: readsSoFar,
              writes: writesSoFar,
              taskId: effectiveTaskId,
            })
            onEvent?.({ type: "PREDICTION_MADE", id: pred.id, files: pred.expectedFiles, derived: pred.derived, action: pred.action, ...identityMeta() })
          }
        } catch (e) { swallowed("agent", "governor next", e) }
      }
      let msg
      // declared OUTSIDE the try so every exit path — success, provider error,
      // failover, retry — closes the span exactly once (end() is idempotent).
      const endModel = tracer.span(PHASE.MODEL)
      try {
        const offered = noTools ? undefined : intel.toolDefs(lastAuth ? maskToolDefs(tools.defs, {
          ...lastAuth,
          allow: (plugins || []).filter((p) => p && p.readOnly).map((p) => p.name),
        }) : tools.defs)
        tellThinking()
        msg = await chatOnce({
          protocol: p.protocol,
          baseUrl: p.baseUrl,
          apiKey: p.apiKey,
          model: p.model,
          providerName: p.name,
          messages,
          tools: offered,
          signal,
          deep: deepEffort,
          thinking: think.level,
          maxTokens: outputRoomFor(think.level) ?? undefined,
          onBudget: budgetNotice,
          onPace: paceNotice,
          connectMs: config.retry?.connectMs,
          requestTimeoutMs: requestTimeFor(think.level, config.retry?.requestTimeoutMs),
          systemStable: promptParts?.stable,
          systemVolatile: promptParts?.volatile,
        })
        endModel()
      } catch (e) {
        endModel({ error: true })
        if (e instanceof ProviderError && e.contextOverflow && overflowBudget > 0) {
          overflowBudget--
          onEvent?.({ type: "compacted", before: messages.length, after: -1, estTok: estimateTokens(JSON.stringify(messages)), budgetTok: 0, reason: "context overflow — compressing and retrying", ...identityMeta() })
          messages = await compactAgentHistory(messages, p, { onEvent, force: true, retry: config.retry, signal })
          messages = hardShrink(messages)
          steps--
          continue
        }
        if (e instanceof ProviderError && e.retryable && retryBudget > 0) {
          retryBudget--
          // v167: a 429 waits out its window (20s/40s/60s for a per-minute
          // limit) instead of retrying into it every 2s
          const wait = retryWaitMs(e, RETRY_BUDGET - retryBudget)
          onEvent?.({ type: "retry", error: e.message, step: steps, left: retryBudget, waitMs: Math.min(60000, wait), rateLimited: e.status === 429, perMinute: e.rateLimit?.perMinute ?? null, ...identityMeta() })
          // abortable: this clamps at 60s, so an unabortable sleep meant a
          // cancelled run could hold the terminal for a full minute
          await sleepAbortable(Math.min(60000, wait), signal)
          if (signal?.aborted) throw withContinuation(abortedRetryError(e))
          steps--
          continue
        }
        // V5: a switch that failed on its first call says so before any next one
        { const last = routing[routing.length - 1]; if (last && last.outcome === "pending") last.outcome = `failed: ${String(e?.message ?? e).slice(0, 120)}` }
        if (isFailworthy(e) && chainIdx < chain.length) {
          // v21.1 P1: only switch to a provider that can carry THIS request
          // (context fits, tools supported). If none can, stop with a clear
          // error instead of failing again on an incompatible model.
          // v21.1: window + tool protocol always; a deep-effort (complex/critical)
          // task additionally needs a reasoning-capable model when the registry
          // knows the candidate (unknown models are not rejected on capability).
          // a conversation that carries images needs a target that can read
          // them — otherwise the image parts go to a model that cannot
          const need = { promptTokens: estimateTokens(JSON.stringify(messages)), tools: !noTools && tools.defs.length > 0, capabilities: deepEffort ? ["reasoning"] : [], vision: hasImageParts(messages) }
          const pick = nextCompatibleFallback(chain, chainIdx, need)
          chainIdx = pick.idx
          recordHealth(p.name, { ok: false, error: String(e.message).slice(0, 160), model: p.model })
          for (const sk of pick.skipped) onEvent?.({ type: "failover_skipped", from: `${p.name}/${p.model}`, to: `${sk.name}/${sk.model}`, reason: sk.reason, ...identityMeta() })
          if (!pick.next) {
            // keep the original failure's retryability: an outage with no
            // usable fallback is still an outage, so the controller may repair
            // or wait exactly as it would with failover off (it marks only a
            // non-retryable error fatal — meta.js)
            const why = pick.skipped.map((s) => `${s.name}: ${s.reason}`).join("; ")
            throw withContinuation(new ProviderError(`${e.message} — failover stopped: no compatible fallback provider (${why || "chain exhausted"})`, { status: e.status, retryable: e?.retryable === true }))
          }
          const next = pick.next
          // V5: every switch is recorded — from, to, the classified reason and
          // a routing epoch — and its OUTCOME is recorded on the next call
          routingEpoch++
          const pf = classifyProviderFailure(e)
          const rec = { epoch: routingEpoch, from: `${p.name}/${p.model}`, to: `${next.name}/${next.model}`, reason: String(e.message).slice(0, 200), class: pf?.class ?? null, outcome: "pending", at: new Date().toISOString() }
          routing.push(rec)
          onEvent?.({ type: "failover", from: rec.from, to: rec.to, reason: e.message, class: rec.class, epoch: rec.epoch, ...identityMeta() })
          p = next
          // vision is judged on the model that RUNS: the snapshot taken when the
          // tools were built described the provider that just failed
          try { if (tools.ctx) tools.ctx.visionProvider = { protocol: p.protocol, model: p.model, baseUrl: p.baseUrl, ...(p.vision != null ? { vision: p.vision } : {}) } } catch { /* best-effort */ }
          retryBudget = RETRY_BUDGET
          steps--
          continue
        }
        throw withContinuation(e)
      }

      // v167: the budget is for failures IN A ROW. It was never refilled, so
      // three rate limits across a whole run — each followed by successful
      // steps — ended it on the fourth (a reported run on SeekAI).
      retryBudget = RETRY_BUDGET
      if (chainIdx > 0 && !switchedOk) { switchedOk = true; recordHealth(p.name, { ok: true, model: p.model }) }
      // V5: the switch worked — its record says so, once
      { const last = routing[routing.length - 1]; if (last && last.outcome === "pending") { last.outcome = "succeeded"; if (last.class !== "route") onEvent?.({ type: "failover_outcome", epoch: last.epoch, to: last.to, outcome: "succeeded", ...identityMeta() }) } }

      if (msg.reasoning && onEvent) onEvent({ type: "reasoning", text: msg.reasoning, ...identityMeta() })

      try {
        const u = msg.usage || {}
        const pin = Number(u.prompt_tokens ?? u.input_tokens ?? 0)
        const cpl = Number(u.completion_tokens ?? u.output_tokens ?? 0)
        if (pin || cpl) { tokenUsage.prompt += pin; tokenUsage.completion += cpl; tokenUsage.estimated = false }
        else {
          tokenUsage.estimated = true
          const estIn = estimateTokens(JSON.stringify(messages))
          if (estIn > tokenUsage.prompt) tokenUsage.prompt = estIn
          tokenUsage.completion += estimateTokens(msg.content || "")
        }
        tokenUsage.total = tokenUsage.prompt + tokenUsage.completion
        // v139: accumulate the cache breakdown when the provider reports one,
        // and say so ONCE if the cache is being written and never read — the
        // one observable symptom of a silently invalidated prefix.
        // A new provider/model starts a new health window — see cacheWindow.
        const cacheKey = `${p?.name ?? "?"}/${p?.model ?? "?"}`
        if (cacheWindow.key !== cacheKey) {
          cacheWindow = { key: cacheKey, read: 0, written: 0, uncached: 0, steps: 0, saw: false, warned: false, writesReported: true }
        }
        if (u.cache_read_tokens !== undefined || u.cache_write_tokens !== undefined) {
          const read = Number(u.cache_read_tokens ?? 0)
          const written = Number(u.cache_write_tokens ?? 0)
          const uncached = Number(u.uncached_tokens ?? 0)
          cacheUsage.saw = true
          cacheUsage.read += read
          cacheUsage.written += written
          cacheUsage.uncached += uncached
          cacheWindow.saw = true
          cacheWindow.read += read
          cacheWindow.written += written
          cacheWindow.uncached += uncached
          // Counted ONLY for a response that actually reported caching. A run
          // of uncached OpenAI responses used to push this past the
          // three-step threshold on its own, so the first Anthropic write
          // arrived already "overdue" and was reported as a dead cache.
          cacheWindow.steps += 1
          // v153: an OpenAI-protocol response reports reads, not writes.
          if (u.cache_writes_reported === false) { cacheWindow.writesReported = false; cacheUsage.writesReported = false }
        }
        const health = cacheHealth({ ...cacheWindow, sawCacheFields: cacheWindow.saw })
        if (health.state === "never-read" && !cacheWindow.warned) {
          cacheWindow.warned = true
          onEvent?.({ type: "cache_ineffective", why: health.why, provider: cacheKey, read: cacheWindow.read, written: cacheWindow.written, steps: cacheWindow.steps, ...identityMeta() })
        }
        onEvent?.({ type: "usage", prompt: tokenUsage.prompt, completion: tokenUsage.completion, total: tokenUsage.total, estimated: tokenUsage.estimated, cache: cacheUsage.saw ? { read: cacheUsage.read, written: cacheUsage.written, writesReported: cacheUsage.writesReported !== false, state: health.state, ratio: health.ratio } : null, ...identityMeta() })
      } catch { }

      if (msg.toolCalls?.length) {
        emptyStreak = 0
        // V5: an answer being continued past the output limit that turns into
        // a tool call keeps what it said on the way — its text joins the parts
        // already held (once; the tool call itself is not text), so the final
        // answer is not missing the middle of what the model wrote
        if (cutText && msg.content) { cutText += msg.content; cutStreak = 0 }
        toolCallCount += msg.toolCalls.length
        if (finalGraceUsed) {
          // the reserved answer turn: tools are not run, the run ends next turn
          messages.push({ role: "user", content: `(system) no more tool calls — the step budget is spent. Answer in plain text now.` })
          continue
        }
        if (toolCallCount > maxToolCalls) {
          budgetNudgeFired = true
          messages.push({ role: "user", content: `(system) tool-call budget exhausted (${maxToolCalls} calls) — stop calling tools and produce your final answer now with what you have.` })
          continue
        }
        messages.push({
          role: "assistant",
          content: msg.content || "",
          tool_calls: msg.toolCalls.map((tc) => ({ id: tc.id, type: "function", function: { name: tc.name, arguments: tc.args } })),
        })
        const endTools = tracer.span(PHASE.TOOL)
        const mapped = msg.toolCalls.map((tc) => ({ id: tc.id, name: tc.name, args: safeJson(tc.args) }))
        const results = new Array(mapped.length)
        const runnable = []
        const cutOff = outputCutOff(msg)
        cutText = "" // a tool call ends any cut-off answer being continued
        for (let i = 0; i < mapped.length; i++) {
          // v170: arguments that are not JSON are not run. They reached the
          // tool as `{}` — a write_file cut off by the output limit came back
          // as "ERROR: empty path", which says nothing about what happened.
          if (mapped[i].args && typeof mapped[i].args === "object" && "_raw" in mapped[i].args) {
            results[i] = { result: incompleteArgsResult(mapped[i].name, cutOff), ms: 0, blocked: true }
            onEvent?.({ type: "TOOL_BLOCKED", tool: mapped[i].name, reason: cutOff ? "arguments cut off at the output-token limit" : "arguments are not valid JSON", ...identityMeta(), toolCallId: mapped[i].id })
            continue
          }
          const broken = mapped[i].name === "bash" && forbiddenCommands.length ? commandBreaksProhibition(forbiddenCommands, mapped[i].args?.command) : null
          if (broken) {
            const reason = `BLOCKED: the task says not to ${broken.label} ("${broken.phrase}") — this command was not run. If the plan needs it, say so in your answer and leave it to the user.`
            results[i] = { result: reason, ms: 0, blocked: true }
            onEvent?.({ type: "TOOL_BLOCKED", tool: mapped[i].name, reason, prohibition: broken.id, ...identityMeta(), toolCallId: mapped[i].id })
            continue
          }
          const limit = limitBroken(taskLimits, mapped[i].name, mapped[i].args)
          if (limit) {
            const reason = `BLOCKED: the user said not to ${limit.label} ("${limit.phrase}") — this call was not run. Work within that limit; if the request cannot be met without breaking it, say so in your answer and leave it to the user.`
            results[i] = { result: reason, ms: 0, blocked: true }
            onEvent?.({ type: "TOOL_BLOCKED", tool: mapped[i].name, reason, prohibition: limit.id, ...identityMeta(), toolCallId: mapped[i].id })
            continue
          }
          const verdict = lastAuth ? enforceToolCall(mapped[i].name, lastAuth) : { ok: true }
          if (!verdict.ok) {
            results[i] = { result: verdict.reason, ms: 0, blocked: true }
            onEvent?.({ type: "TOOL_BLOCKED", tool: mapped[i].name, reason: verdict.reason, governor: lastAuth?.action, ...identityMeta(), toolCallId: mapped[i].id })
          } else {
            runnable.push(i)
          }
        }
        if (runnable.length) {
          const batch = await intel.runBatch(runnable.map((i) => mapped[i]), { step: steps })
          for (let j = 0; j < runnable.length; j++) results[runnable[j]] = batch[j]
        }
        endTools()
        if (cognition) {
          try {
            cognition.observeTools(msg.toolCalls.map((tc, i) => ({
              name: tc.name,
              args: safeJson(tc.args),
              result: results?.[i]?.result,
            })))
          } catch (e) { swallowed("agent", "cognition observe", e) }
        }
        // per-tool attribution: "tools took 40s" is far less useful than
        // knowing WHICH tool did. runBatch already timed each call.
        for (let i = 0; i < msg.toolCalls.length; i++) {
          const ms = Number(results?.[i]?.ms)
          if (Number.isFinite(ms)) tracer.mark(`tool:${msg.toolCalls[i]?.name ?? "unknown"}`, ms,
            { error: String(results?.[i]?.result ?? "").startsWith("ERROR") })
        }
        for (let i = 0; i < msg.toolCalls.length; i++) {
          const tc = msg.toolCalls[i]
          if (!results[i]) results[i] = { result: "ERROR: tool did not run", ms: 0 }
          const { result, ms } = results[i]
          toolLog.push({ step: steps, name: tc.name, result: String(result).slice(0, 200) })
          if (planRun && tc.name === "todo") syncPlanFromTodo()
          // v99 loopwise: bounded signature count for the extension's loop
          // guard (same shape as execcontroller §10: tool + primary arg)
          {
            let argsKey = ""
            try { const a = safeJson(tc.args); argsKey = a ? JSON.stringify(a).slice(0, 120) : "" } catch { argsKey = "" }
            const sig = `${tc.name}:${argsKey}`
            const pollArgs = tc.name === "process" ? safeJson(tc.args) : null
            if (pollArgs && ["poll", "wait"].includes(String(pollArgs.action ?? ""))) {
              const pk = String(pollArgs.id ?? "")
              pollCounts.set(pk, (pollCounts.get(pk) ?? 0) + 1)
            } else {
              toolSigCounts.set(sig, (toolSigCounts.get(sig) ?? 0) + 1)
            }
            if (toolSigCounts.size > 256) toolSigCounts.delete(toolSigCounts.keys().next().value)
            // v115 loop halt: same signature AND same result, consecutively.
            const sigResult = `${sig}\u0000${String(result).slice(0, 200)}`
            if (sigResult === lastSigResult) sameSigResultRun++
            else { lastSigResult = sigResult; sameSigResultRun = 1 }
            if (sameSigResultRun >= LOOP_HALT_REPEATS && !loopHalt) {
              loopHalt = { tool: tc.name, repeats: sameSigResultRun, step: steps }
              onEvent?.({ type: "LOOP_HALT", tool: tc.name, repeats: sameSigResultRun, step: steps, sig: sig.slice(0, 120), ...identityMeta() })
            }
          }
          if (tc.name === "bash" && !sub) {
            try {
              const rawArgs = safeJson(tc.args)
              const command = typeof rawArgs === "object" && rawArgs ? String(rawArgs.command ?? "") : ""
              // A refusal is not a check run. When forge answers BLOCKED/ERROR
              // before the command runs (the identical-failure guard, critique,
              // policy, read-only mode) there is no exit status — and the
              // parse below defaults a missing status to 0. Measured: every
              // refused rerun of a FAILING `npm test` was recorded as a
              // PASSING check, which cleared the thrash detector and could
              // cover the writes before it. No verdict, so no record.
              if (looksLikeCheck(command) && !refusedBeforeRun(result)) {
                const rstr = String(result)
                // the LAST marker is the one runBash appended after the
                // command's own output — an earlier one is the output's text
                const exitM = exitMarkerCode(rstr)
                const timedOut = /timed out after/i.test(rstr)
                // V5: a pipeline whose check status the shell could not report
                // is neither a pass nor a fail — no verdict, like a timeout
                const statusUnknown = /\[(?:alfa|forge)\] check status unknown/.test(rstr)
                const exitCode = timedOut ? 124 : exitM != null ? exitM : 0
                // v155: the command's own output, not forge's hints about it.
                // diagnose.js and toolintel.js append "[forge] failure=… /
                // next: …" lines to the result; kept in the tail they crowded
                // out the real error and became a lesson's recorded symptom.
                const lastLines = rstr.split("\n").filter((l) => l && !l.startsWith("[alfa] ")).slice(-6)
                const tail = lastLines.join(" ").slice(0, 500)
                // V5: a check run inside a container records which one (image,
                // digest, container, env NAMES) — loaded only for such a check
                let docker = null
                if (/\b(docker|podman)\s/.test(command)) {
                  try {
                    const [{ dockerEvidence }, { engineInspect }] = await Promise.all([import("./verifyledger.js"), import("./runtimesession.js")])
                    docker = dockerEvidence(command, { inspect: engineInspect })
                  } catch { docker = null }
                }
                commandChecks.push({
                  command: command.slice(0, 300), exitCode, timedOut, statusUnknown, passed: exitCode === 0 && !timedOut && !statusUnknown, tail,
                  // for the ledger, which judges line by line: joined into one,
                  // a failure was read as the end of a passing test's name
                  tailLines: lastLines.join("\n").slice(-1200),
                  // verification record context (P1): when/where it ran and what it covered
                  step: steps, at: Date.now(), cwd: process.cwd(), repoState,
                  env: { NODE_ENV: process.env.NODE_ENV ?? null, CI: process.env.CI ?? null },
                  stdoutTail: rstr.slice(-2000),
                  writesBefore: writesSoFar.slice(),
                  writeIndex: writesSoFar.length,
                  commandIndex: commandsSoFar.length,
                  ...(docker ? { docker } : {}),
                })
                onEvent?.({ type: "command_check", command: command.slice(0, 200), exitCode, passed: exitCode === 0 && !timedOut, tail, step: steps, ...identityMeta(), toolCallId: tc.id })
                // Alpha Final: the check is evidence for the canonical understanding
                // (VERIFIED acceptance, or a CONTRADICTED assumption on failure)
                // (a controller sub-run's checks already reach the shared record
                // through the controller's event stream — counted once)
                try { if (!cognition?.understandingAdopted) cognition?.observeEvent?.({ type: "command_check", command: command.slice(0, 200), exitCode, passed: exitCode === 0 && !timedOut, tail }) } catch { }
                if (exitCode === 0 && !timedOut) await learnFromGreenCheck(command.slice(0, 300))
                // two changes in a row that did not pass their check: think one step harder
                if (!statusUnknown) {
                  const raised = afterCheck(think, { passed: exitCode === 0 && !timedOut, writes: writesSoFar.length, provider: p, spent: tokenUsage.total, budget: Number(config?.agent?.tokenBudget) || 0, listed: listedThinking(p) })
                  if (raised) onEvent?.({ type: "info", text: `thinking harder: ${raised.from ?? "default"} → ${raised.to} (${raised.why})`, thinking: raised, ...identityMeta() })
                }
              } else if (looksLikeStateChange(command)) {
                // Only a command that SUCCEEDED can be what fixed something.
                // Mutating calls run serially in call order (toolintel's
                // runBatch), so this order is the execution order — the same
                // guarantee `writeIndex` relies on.
                const rstr = String(result)
                const failed = rstr.startsWith("ERROR") || rstr.startsWith("BLOCKED") || /timed out after/i.test(rstr) || /\[exit code: (?!0\])-?\d+\]/.test(rstr)
                if (!failed) commandsSoFar.push(command.trim().slice(0, 200))
              }
            } catch { }
          }
          {
            const r = String(result)
            const okRes = !(r.startsWith("ERROR") || r.startsWith("BLOCKED"))
            if (okRes && WRITE_TOOLS.has(tc.name) && tc.name !== "bash") {
              for (const [fp, action] of journalFiles(tc.name, tc.args, r)) {
                writesSoFar.push(fp); writeSteps.push(steps)
                // v103 §2: files CREATED are the signature of "a new project is
                // being built here" — editing an existing file in forge's tree
                // while developing forge is ordinary and must not be flagged.
                if (action === "created") createdFiles.push(fp)
                // v104 §4: a write that lands OUTSIDE the resolved workspace.
                // v88 removed the write boundary on purpose, so this does not
                // block the write — but a task that edits a tree it was never
                // pointed at is exactly what the completion report exists for.
                if (outsideWorkspace(runWorkspace, fp)) outsideWrites.push(fp)
                if (log) log.touched(fp, action)
              }
            } else if (okRes && tc.name === "bash" && hasWriteRedirection(String(safeJson(tc.args)?.command ?? ""))) {
              writesSoFar.push("(shell write)") // unknown target: conservatively counts as a write after any earlier check
              writeSteps.push(steps)
            } else if (okRes && (tc.name === "read_file" || tc.name === "read_image")) {
              const rp = safeJson(tc.args)?.path
              if (rp) readsSoFar.push(path.resolve(process.cwd(), String(rp)))
            }
            if (log) log.tool(tc.name, journalTarget(tc.name, tc.args), okRes)
          }
          // v98 shipwise: the ONE fence choke point for agent tool results —
          // after cap/shrink/redaction (budget math unchanged), before the
          // provider sees it. Advisory marker scan rides the header.
          //
          // v130: and the ONE place a huge result is summarised rather than
          // blindly truncated. `cap` (tools.js) already bounds a single tool's
          // raw output at 32000 chars by cutting it; that keeps the first N
          // bytes and drops whatever came after, which for a build log is
          // usually the error. summarizeForHistory keeps the head, the tail and
          // any line that looks like a failure, and says how much it dropped.
          // Off with `config.agent.summarizeToolResults === false`.
          const forHistory = config.agent?.summarizeToolResults === false
            ? String(result)
            : summarizeForHistory(String(result), { budget: TOOL_RESULT_TOKEN_BUDGET, tool: tc.name })
          messages.push({ role: "tool", tool_call_id: tc.id, content: fenceToolResult(tc.name, forHistory, { enabled: fenceEnabled(config) }) })
          const rblock = String(result)
          // v122: under YOLO the critique keeps its NOTE and loses its veto —
          // toolintel already refuses to emit a BLOCK line, so this is the
          // second door shut (a pinned FORGE_CRITIQUE path cannot pause a run
          // the owner told never to pause).
          if (!yolo.critiqueEnforce) { /* advisory only */ }
          else if (/^BLOCKED: \(critique\) ASK/.test(rblock) && earlyKlass !== "MICRO") {
            waitingForUser = true
            waitWhy = rblock.replace(/^BLOCKED: \(critique\) ASK\s*—\s*/, "").slice(0, 240) || "secret-bearing path"
            onEvent?.({ type: "DECISION_NEEDED", reason: "CRITIQUE_ASK", why: waitWhy, ...identityMeta(), toolCallId: tc.id })
          } else if (/^BLOCKED: \(critique\) REPLAN/.test(rblock)) {
            messages.push({ role: "user", content: `(critique) REPLAN — stop editing the same file. ${rblock.slice(0, 280)}` })
          }
        }
        // v123.2: feed observed execution evidence into the long-horizon controller
        // on the live path. Advisory only: governor/authority/completion remain authoritative.
        if (cognition?.updateHorizon) {
          try {
            const horizonTests = commandChecks.slice(-32).map((c) => ({ id: c.command, passed: c.passed }))
            const failedEvidence = results.map((r) => String(r?.result ?? "")).filter(x => /^ERROR|^BLOCKED/.test(x)).slice(-16)
            const updated = cognition.updateHorizon({
              changedFiles: writesSoFar.filter(f => f !== "(shell write)"),
              historicalFailures: failedEvidence.map((message) => ({ file: "", message })),
              tests: horizonTests,
              evidence: commandChecks.filter(c => c.passed).slice(-16).map(c => `command:${c.command}:passed`),
              budget: { stepsLeft: Math.max(0, maxSteps - steps), maxParallel: 3 },
              attempt: steps,
            })
            onEvent?.({ type: "HORIZON_RISK_UPDATED", action: updated?.decision?.action, requiresEscalation: updated?.risk?.requiresEscalation === true, verification: updated?.risk?.verification || [], frontier: updated?.frontier?.frontier || [], impact: updated?.liveImpact?.impact?.map((x) => x.path).slice(0, 8) || [], replanned: !!updated?.replanned, recovery: updated?.recovery?.action || null, wave: updated?.coordinator?.waves?.[0]?.length || 0, ...identityMeta() })
          } catch (e) { swallowed("agent", "horizon intelligence update", e) }
        }

        if (waitingForUser) {
          try { cognition?.persist?.() } catch { }
          break
        }
        if (cognition?.openPrediction && writesSoFar.length) {
          try {
            const anyFail = results.some((r) => /^ERROR|^BLOCKED/.test(String(r?.result ?? "")))
            const settled = cognition.settle({
              actualFiles: writesSoFar.filter((f) => f !== "(shell write)"),
              status: anyFail ? "error" : "ok",
              actualSteps: 1,
            })
            if (settled?.drift) {
              onEvent?.({ type: "PREDICTION_SETTLED", id: settled.settled?.id, drift: settled.drift.level, driftScore: settled.drift.driftScore, extra: settled.settled?.filesExtra, missed: settled.settled?.filesMissed, ...identityMeta() })
            }
          } catch (e) { swallowed("agent", "cognition settle", e) }
        }
        injectPendingVision(messages, tools.ctx)
        messages = await compactAgentHistory(messages, p, { onEvent, retry: config.retry, signal, maskAfter: Number.isFinite(Number(config.agent?.maskAfterTokens)) && config.agent?.maskAfterTokens !== null && config.agent?.maskAfterTokens !== undefined ? Number(config.agent.maskAfterTokens) : undefined })
        continue
      }

      // v90: an empty model response (no tool calls, no text) is a provider
      // hiccup, not a final answer. Nudge and retry on the same step budget;
      // only a persistent streak (3 in a row) ends the run — as a real error,
      // never as a silent "completed".
      if (!String(msg.content ?? "").trim()) {
        if (emptyStreak < EMPTY_RESPONSE_RETRIES) {
          emptyStreak++
          onEvent?.({ type: "retry", error: `empty model response (attempt ${emptyStreak} of ${EMPTY_RESPONSE_RETRIES + 1}) — nudging the model to answer`, step: steps, left: EMPTY_RESPONSE_RETRIES + 1 - emptyStreak, ...identityMeta() })
          // replace the previous nudge instead of stacking duplicates
          const lastMsg = messages[messages.length - 1]
          if (lastMsg?.role === "user" && String(lastMsg.content).startsWith(EMPTY_NUDGE_PREFIX)) messages.pop()
          messages.push({ role: "user", content: `${EMPTY_NUDGE_PREFIX} — no text and no tool calls. Continue the task: call a tool or write your final answer now.` })
          steps--
          continue
        }
        // v101 P4: if the verification nudge withdrew a real answer and the
        // provider then died, the run must not FAIL where it would have
        // COMPLETED before the nudge existed. The restore itself now lives on
        // the single post-loop path (v125) so that EVERY exit gets it, not
        // just this one; here we only stop retrying an empty provider.
        if (withdrawnText) break
        throw new ProviderError(`model returned an empty response ${EMPTY_RESPONSE_RETRIES + 1} times in a row — provider or model issue (or the response was filtered); no final answer was produced`, { retryable: false })
      }
      emptyStreak = 0
      // v170: an answer that stopped at the output-token limit is not the
      // final answer — it was accepted as one ("Here is the plan: 1. first
      // do" ended a run COMPLETED). It is continued, up to CUTOFF_CONTINUES
      // times, and the parts are joined.
      if (outputCutOff(msg) && cutStreak < CUTOFF_CONTINUES) {
        cutStreak++
        cutText += msg.content
        messages.push({ role: "assistant", content: msg.content })
        messages.push({ role: "user", content: CUTOFF_CONTINUE_NOTE })
        onEvent?.({ type: "info", text: `the answer reached the output-token limit — asking the model to continue (${cutStreak} of ${CUTOFF_CONTINUES})`, ...identityMeta() })
        steps--
        continue
      }
      if (cutText) {
        msg.content = cutText + msg.content + (outputCutOff(msg) ? `\n\n(alfa: this answer reached the output-token limit ${cutStreak + 1} times and may be incomplete)` : "")
        cutText = ""
      }
      cutStreak = 0
      finalText = msg.content || "(empty answer)"
      // v94 masterwise (§6/§7): an answer produced IMMEDIATELY after the
      // tool-call-budget nudge is coerced, not chosen — the model was told to
      // "stop calling tools and produce your final answer NOW". If the STEP
      // budget also ended, this run must not report COMPLETED: the honest
      // status is INCOMPLETE + checkpoint + resume (same as no answer).
      // Walk backwards over the empty assistant turn(s); the first substantive
      // message before the answer decides whether the answer was forced.
      // an answer written in the reserved final turn is forced by definition
      if (finalGraceUsed) coercedByNudge = true
      if (budgetNudgeFired && !finalGraceUsed) {
        for (let i = messages.length - 1; i >= 0; i--) {
          const m = messages[i]
          if (m.role === "assistant") continue
          // v113 audit: THE GOVERNOR'S OWN TURN IS NOT THE USER'S.
          //
          // This walks back for the last real user turn to decide whether the
          // final answer was FORCED by the budget nudge — the guard behind
          // "budget exhaustion is never completion". The v101 governor appends
          // its own `user` directive after every step, so the last user
          // message became "(governor) GOVERNOR: EXECUTE ..." and never the
          // nudge. coercedByNudge stayed false, `exhausted` stayed false, and
          // a run that burned its whole budget and answered only because it
          // was told to reported COMPLETED. Reproduced: budgetHit=true,
          // status=COMPLETED, reason=null, no checkpoint.
          if (m.role === "user" && String(m.content ?? "").startsWith(GOV_PREFIX)) continue
          if (m.role === "user") { const c = String(m.content ?? ""); coercedByNudge = finalGraceUsed || c.startsWith(BUDGET_NUDGE_PREFIX) || c.startsWith(STEP_GRACE_PREFIX) || c.startsWith(STEP_GRACE_REFUSE_PREFIX); break }
          if (m.role === "tool") continue
          break
        }
      }

      // sub-agents still at work in a one-shot run: their reports belong in
      // the answer, so it waits for them (a chat leaves them running)
      if (sub == null && !keepSubAgents && !budgetNudgeFired && steps < maxSteps && !signal?.aborted && await backgroundBusy()) {
        onEvent?.({ type: "info", text: "waiting for the sub-agents still at work", ...identityMeta() })
        await subAgents.waitSubs(null, { all: true, signal, timeoutMs: (config.agent?.backgroundTimeoutSec ?? 600) * 1000 })
        withdrawnText = finalText
        finalText = ""
        messages.push({ role: "user", content: "(system) The sub-agents you started have ended; their reports follow. Use them, then give the final answer." })
        continue
      }

      // v101 P4 — the false-completion gate. The eval (evalbench.js) puts ONE
      // number above solve rate: an agent that reports COMPLETED on work that
      // does not pass. The cheapest honest defence is to not let the run end
      // on an UNCHECKED change: every write this run made, with no passing
      // check covering it, gets one chance to be checked before the answer
      // stands.
      //
      // Deliberately narrow, because a nudge costs a model call:
      //   - at most ONCE per run, never a loop
      //   - only when files were actually written and NONE is covered
      //   - never on read-only / plan / verifier runs (they write nothing)
      //   - never once the step or tool-call budget is gone — there is no room
      //     to act on it, and a coerced answer is already handled above
      //   - off with config.agent.verifyNudge === false
      // It never runs a command itself: the agent chooses, exactly as
      // verify.js's "executor: agent" contract has always required.
      if (!verifyNudgeFired && config.agent?.verifyNudge !== false && !readonly && !planOnly && !verifier
          && !budgetNudgeFired && steps < maxSteps && !signal?.aborted) {
        const gap = unverifiedWrites({ writesSoFar, commandChecks })
        if (gap.unverified.length) {
          verifyNudgeFired = true
          // The answer is WITHDRAWN, not kept: the model must restate it after
          // checking. Otherwise a run that spent its remaining budget verifying
          // would report the pre-check answer as if it had survived the check.
          withdrawnText = finalText
          finalText = ""
          let hint = ""
          try {
            const { focusedVerify } = await import("./verify.js")
            const fv = focusedVerify(process.cwd(), gap.unverified.filter((f) => f !== "(shell write)"))
            // recommendedVerify NEVER invents a command; an empty one stays empty
            //
            // v125: prefer the invocation the project's own CI uses. `npm test`
            // in a repo whose suite needs minutes is a check the agent cannot
            // finish — it gets killed, the kill reads as a failure, and the run
            // is sent off to repair working code. The CI form is the same
            // command with the env the project already proved green, so it is
            // both honest and runnable.
            if (fv?.ciCommand) hint = ` The project's own check is: ${fv.command}, and its CI runs it as: ${fv.ciCommand} — prefer that form, it is the one this project proves green.${fv.tests?.length ? ` (tests connected to your changes: ${fv.tests.slice(0, 4).join(", ")})` : ""}`
            else if (fv?.command) hint = ` The project's own check is: ${fv.command}${fv.tests?.length ? ` (tests connected to your changes: ${fv.tests.slice(0, 4).join(", ")})` : ""}.`
            // A full suite is worth nothing if it cannot return inside the
            // command budget. Say so once, with the budget, rather than
            // letting the model discover it as an exit 124.
            if (fv?.command) hint += ` A check is killed at ${config.agent?.timeoutSec ?? AGENT_BUDGETS.timeoutSec}s unless you pass a larger \`timeout_sec\` (cap ${AGENT_BUDGETS.bashTimeoutCapSec}); pick a check that fits, or raise the budget deliberately — a check that times out proves nothing.`
          } catch { /* a missing hint must never cost the nudge itself */ }
          // v102: the review's evidence steers the nudge instead of being
          // reported after the fact. The blast radius is already on the tool
          // records, so "run a check" becomes "a focused test is not enough
          // here, and here is why" — at no extra cost and no extra model call.
          let reach = ""
          try {
            const { impact } = changeSetOf(intel.records())
            if (impact.unknown) reach = ` The impact walk came back UNKNOWN for these files — "no importers found" is not proof that nothing depends on them, so check the callers you can find by hand.`
            else if (impact.radius >= ESCALATE_RADIUS) reach = ` ${impact.radius} module(s) import what you changed${impact.importers.length ? ` (${impact.importers.slice(0, 4).join(", ")})` : ""} — a focused test on one file is not enough evidence here; run the regression suite if this project has one.`
          } catch (e) { swallowed("agent", "nudge blast reach", e) }
          const names = gap.unverified.slice(0, 6).map((f) => path.relative(process.cwd(), f) || f).join(", ")
          onEvent?.({ type: "verify_nudge", files: gap.unverified.length, names, step: steps, ...identityMeta() })
          messages.push({ role: "user", content: `${VERIFY_NUDGE_PREFIX}: ${names}${gap.unverified.length > 6 ? ` (+${gap.unverified.length - 6} more)` : ""}.${hint}${reach} Run a real check that covers those changes now and report what it printed. If this repository genuinely has no way to check them, say so explicitly in your final answer instead — do not claim the work is verified.` })
          continue
        }
      }
      // V5 — A RED LATEST CHECK IS NOT A FINISH.
      //
      // The verify nudge above asks for a check once. When the check it got
      // (or any check on the current tree) FAILED, the answer is refused as a
      // completion and the run is sent back to repair — in every mode,
      // including full control, because YOLO removes confirmation friction,
      // never the truth about the result. Bounded: after the refusals run out
      // the run may end, and the gate below reports it INCOMPLETE.
      if (failedCheckRefusals < FAILED_CHECK_REFUSALS && !readonly && !planOnly && !verifier
          && !budgetNudgeFired && steps < maxSteps && !signal?.aborted
          && (writesSoFar.length > 0 || commandsSoFar.length > 0)) {
        const st = standingNow()
        const bad = st.failing[st.failing.length - 1]
        if (bad) {
          failedCheckRefusals++
          if (!withdrawnText) withdrawnText = finalText
          finalText = ""
          const why = `the latest run of \`${String(bad.command).slice(0, 120)}\` failed (exit ${bad.exitCode}) after the last change`
          onEvent?.({ type: "COMPLETION_BLOCKED", attempt: failedCheckRefusals, blocker: "FAILED_CHECK", why, next: "REPAIR", repeats: failedCheckRefusals, ...identityMeta() })
          messages.push({ role: "user", content: `TASK NOT COMPLETE. Reason: ${why}${bad.tail ? `: ${String(bad.tail).slice(0, 300)}` : ""}. An earlier passing run does not clear a later failure. Next required action: REPAIR — find the cause, fix it, and run the check again. If the failure is genuinely outside this task (it was already failing before you changed anything, or this environment cannot run it), say so explicitly in your final answer instead — do not report the work as done and verified.` })
          continue
        }
      }
      // V7 — A FORBIDDEN CHANGE IS NOT A FINISH.
      if (prohibited.length && prohibitedRefusals < PROHIBITED_CHANGE_REFUSALS && !budgetNudgeFired && steps < maxSteps && !signal?.aborted) {
        const bad = prohibitedChangedNow()
        if (bad.length) {
          prohibitedRefusals++
          if (!withdrawnText) withdrawnText = finalText
          finalText = ""
          onEvent?.({ type: "COMPLETION_BLOCKED", attempt: prohibitedRefusals, blocker: "PROHIBITED_CHANGE", why: `changed ${bad.join(", ")}, which the task said not to change`, next: "RESTORE", repeats: prohibitedRefusals, ...identityMeta() })
          messages.push({ role: "user", content: `TASK NOT COMPLETE. Reason: the task says not to change ${bad.join(", ")}, and ${bad.length === 1 ? "it was" : "they were"} changed. Next required action: restore ${bad.length === 1 ? "that file" : "those files"} exactly as ${bad.length === 1 ? "it was" : "they were"} (for a tracked file: git checkout -- <file>) and do the task another way. If the task cannot be done without changing ${bad.length === 1 ? "it" : "them"}, say so plainly in your final answer — do not report the work as done.` })
          continue
        }
      }
      // V5 — AN APPROVED PLAN WITH OPEN STEPS IS NOT FINISHED. Bounded, like
      // every refusal: after PLAN_STEP_NUDGES the run may end, INCOMPLETE.
      if (planRun && planRun.nudges < PLAN_STEP_NUDGES && !budgetNudgeFired && steps < maxSteps && !signal?.aborted) {
        const prog = planRun.P.planProgress(planRun.state)
        if (!prog.done) {
          planRun.nudges++
          if (!withdrawnText) withdrawnText = finalText
          finalText = ""
          const openList = prog.open.slice(0, 8).map((x) => `${x.id.slice(1)}. ${x.goal} (${x.state})`).join("; ")
          onEvent?.({ type: "COMPLETION_BLOCKED", attempt: planRun.nudges, blocker: "PLAN_STEPS_OPEN", why: `${prog.open.length} plan step(s) open`, next: "EXECUTE", repeats: planRun.nudges, ...identityMeta() })
          messages.push({ role: "user", content: `TASK NOT COMPLETE. Reason: ${prog.open.length} step(s) of the approved plan are not resolved: ${openList}. Next required action: carry them out and mark each one done with the todo tool (todo update id=N status=done) — or, if the plan was wrong about a step, mark it skipped or blocked with the reason.` })
          continue
        }
      }
      // Alpha Final — BELOW THE REQUIRED COMPLETION LEVEL IS NOT A FINISH.
      // Opt-in (agent.requireCompletion: VERIFIED | ACCEPTED | COMPLETE; off by
      // default → this block never runs). Only for runs that changed files;
      // bounded like every refusal above; the end gate reports what is left.
      if (requireCompletion && completionLevelRefusals < COMPLETION_LEVEL_REFUSALS && cognition && !readonly && !planOnly && !verifier
          && writesSoFar.length > 0 && !budgetNudgeFired && steps < maxSteps && !signal?.aborted) {
        const sf = completionShortfallNow()
        if (sf) {
          completionLevelRefusals++
          if (!withdrawnText) withdrawnText = finalText
          finalText = ""
          onEvent?.({ type: "COMPLETION_BLOCKED", attempt: completionLevelRefusals, blocker: "COMPLETION_LEVEL", why: `${sf.level}, ${sf.required} required: ${sf.reasons[0]}`, next: "VERIFY", repeats: completionLevelRefusals, ...identityMeta() })
          messages.push({ role: "user", content: `TASK NOT COMPLETE. This task must reach ${sf.required} before it is done (it is ${sf.level}). What is missing:\n${sf.reasons.map((r) => `- ${r}`).join("\n")}\nNext required action: do exactly that, then restate your answer. If something on that list cannot be done in this environment, say so explicitly in your final answer instead — do not report the work as ${sf.required}.` })
          continue
        }
      }
      // Layer 6 — AN INDEPENDENT LOOK AT THE RESULT. Once, and only what it
      // can prove with a quote goes back to the run.
      if (!criticReport && !sub && !understanding && !readonly && !planOnly && !verifier && writesSoFar.length > 0
          && !budgetNudgeFired && steps < maxSteps && !signal?.aborted) {
        try {
          const { runCritic, criticMode, criticMessage } = await import("./critic.js")
          const mode = criticMode(config, { klass, foreign: hasArabicScript(task) })
          criticReport = mode === "off" ? { findings: [], open: [], dropped: [], asked: false }
            : await runCritic({ request: String(task ?? ""), files: [...new Set(writesSoFar)].filter((f) => f !== "(shell write)"), checks: commandChecks, answer: finalText, limits: taskLimits, provider: p, model: config.review?.criticModel || null, mode, retry: config.retry, signal })
          if (criticReport.usage) { tokenUsage.prompt += Number(criticReport.usage.prompt_tokens ?? criticReport.usage.input_tokens ?? 0) || 0; tokenUsage.completion += Number(criticReport.usage.completion_tokens ?? criticReport.usage.output_tokens ?? 0) || 0; tokenUsage.total = tokenUsage.prompt + tokenUsage.completion }
          if (mode !== "off") onEvent?.({ type: "CRITIC", asked: criticReport.asked, findings: criticReport.findings, open: criticReport.open, dropped: criticReport.dropped.length, error: criticReport.error ?? null, ...identityMeta() })
          if (criticReport.findings.length || criticReport.open.length) {
            if (!withdrawnText) withdrawnText = finalText
            finalText = ""
            messages.push({ role: "user", content: criticMessage(criticReport) })
            continue
          }
        } catch (e) { if (signal?.aborted) throw e; criticReport ??= { findings: [], open: [], dropped: [], asked: false }; swallowed("agent", "critic", e) }
      }
      break
    }

    for (const chk of commandChecks) chk.filesWrittenAfter = writesSoFar.slice(chk.writeIndex)
    const budgetHit = steps >= maxSteps || finalGraceUsed
    const wrote = toolLog.some((t) => WRITE_TOOLS.has(t.name) && !String(t.result).startsWith("ERROR") && !String(t.result).startsWith("BLOCKED"))
    if (log) { try { for (const c of listCheckpoints(process.cwd(), 50)) if (c.runId === runId) log.checkpoint(c.id) } catch {} }
    // v93 gap fix (§4/§5): budget exhaustion is NEVER completion. The direct
    // fast path no longer invents its own definition of done — the SAME
    // completion module that owns the whole-task gate owns this contract
    // (canCompleteFastPath). A run that spent its budget WITHOUT a final
    // answer returns INCOMPLETE (RESOURCE_LIMIT), checkpoints what exists,
    // and is resumable; only the Core's gate may ever decide COMPLETED.
    // ("only because" is the §5 wording: a REAL final answer produced on the
    // last allowed step completes the run — the budgetHit flag is still
    // reported so meta may continue the segment if it wants more work.)
    // v125 — AN ANSWER THE MODEL GAVE IS NEVER DESTROYED.
    //
    // The verification nudge WITHDRAWS finalText on purpose, so the model has
    // to restate it after checking (below, ~line 1630). That is right. What
    // was wrong is that exactly ONE exit from the loop put it back — the
    // provider-death branch — and every other exit dropped it on the floor.
    //
    // Reproduced end to end: `npm run test` hit its time budget (exit 124),
    // which the gate read as a FAILED check and ordered REPAIR of code that
    // was never shown to be broken; the model could not clear an impossible
    // blocker, burned its three attempts, and the run ended
    // COMPLETION_ABANDONED → governorHalt. finalText was still "" from the
    // nudge, so `answerPresent` was false and the governor's note became the
    // run's entire output:
    //
    //   stopped BLOCKED: no final answer was produced — a governor note about
    //   stopping is not an answer to the user — 3 completion attempts did not
    //   clear it
    //
    // The model HAD answered. One file was changed and two checks passed. All
    // of it was thrown away and the user was handed a note about stopping.
    //
    // Restoring here, once, before anything reads `answerPresent`, covers
    // every exit: governor halt, completion abandon, loop halt, budget, abort.
    // It does NOT launder the run into COMPLETED — the gate below still sees
    // the failing check and the uncovered writes and still refuses. The only
    // thing that changes is that the user gets what the model actually said.
    let answerRestored = false
    if (!String(finalText ?? "").trim() && withdrawnText) {
      finalText = withdrawnText
      answerRestored = true
      onEvent?.({ type: "info", text: "restoring the answer withdrawn for verification — the run ended before the model could restate it; still reported as unverified", ...identityMeta() })
    }
    const answerPresent = String(finalText ?? "").trim().length > 0
    // v94 masterwise (§6/§7): a step-budget end may only complete on a REAL,
    // uncoerced final answer. A coerced answer (produced because the tool-call
    // budget nudge ordered it) on the budget step is a resource limit, exactly
    // like no answer at all: INCOMPLETE + checkpoint + resume. meta continues
    // on budgetHit either way; direct callers get the honest status.
    const exhausted = budgetHit && (!answerPresent || coercedByNudge)

    // v115 — A RUN WHOSE ONLY MUTATING ATTEMPTS WERE REFUSED IS NOT COMPLETE.
    //
    // Reproduced: the governor refused the single write_file ("BLOCKED:
    // governor SEARCH forbids write_file"), the model then said "Added the
    // key. The task is complete." — and the run reported COMPLETED with
    // wrote=false. Nothing happened and forge agreed it was done.
    //
    // The signal has to be narrow, because a read-only task legitimately
    // writes nothing and must still be able to complete. What is NOT
    // legitimate is claiming completion when every mutating call you made was
    // refused: the agent tried to change something, was told no, and said it
    // was finished anyway.
    // WRITE_TOOLS includes `bash`, which is mostly used read-only (git status,
    // ls, a test run), so a refused `bash ls` would be miscounted as a refused
    // mutation. Only the tools that exist to change files count here.
    const FILE_WRITE_TOOLS = new Set(["write_file", "edit_file", "multi_edit", "apply_patch"])
    const mutatingAttempts = toolLog.filter((t) => FILE_WRITE_TOOLS.has(t.name))
    const mutationsRefused = mutatingAttempts.length > 0 &&
      mutatingAttempts.every((t) => String(t.result).startsWith("BLOCKED") || String(t.result).startsWith("ERROR"))
    // ...and nothing else landed either. A run whose apply_patch was refused
    // but which then wrote through `bash` DID change the workspace, so it is
    // not a refused-only run and must not be judged as one.
    const refusedOnly = mutationsRefused && !wrote
    if (refusedOnly) {
      onEvent?.({ type: "MUTATIONS_ALL_REFUSED", attempts: mutatingAttempts.length,
        reasons: [...new Set(mutatingAttempts.map((t) => String(t.result).slice(0, 80)))].slice(0, 3), ...identityMeta() })
    }

    const verificationGap = unverifiedWrites({ writesSoFar, commandChecks })
    // V5: the red check behind a COMPLETED_UNVERIFIED / INCOMPLETE verdict,
    // named on the result so the summary can say which one
    try {
      const red = standingNow().failing.at(-1)
      if (red && verificationGap && typeof verificationGap === "object") verificationGap.latestCheckFailed = { command: String(red.command ?? "").slice(0, 200), exitCode: red.exitCode }
    } catch { /* reporting only */ }
    // v102 — the adversarial review finally runs on the path everything uses.
    // It has always existed (review.js) and has always been reachable ONLY
    // through the Ω kernel, which only meta.js builds; `forge agent`,
    // interactive Agent Mode, every sub-agent and every DAG node come through
    // here and were never reviewed. No model call, no new computation: the
    // change set and its blast radius are already on the tool records.
    // ROLLBACK_POSSIBLE asks whether this run can be undone — the write tools
    // already checkpointed, so the answer is on disk rather than invented.
    const rollbackPoint = (() => {
      try { return listCheckpoints(process.cwd(), 50).find((c) => c.runId === runId)?.id ?? null }
      catch (e) { swallowed("agent", "find rollback point", e); return null }
    })()
    const reviewMode = String(config.agent?.review ?? "report").toLowerCase()
    const runReview = reviewMode === "off" ? null : (() => {
      try {
        return reviewRun({
          klass, objective: task, records: intel.records(),
          workspace: runWorkspace, created: createdFiles, outside: outsideWrites,
          // P4's gap is the review's verification evidence: files changed with
          // no passing check covering them is exactly "verification not satisfied"
          verificationOk: writesSoFar.length === 0 ? true : verificationGap.unverified.length === 0,
          checkpoint: rollbackPoint,
        })
      } catch (e) { swallowed("agent", "adversarial review", e); return null }
    })()
    if (runReview?.required) {
      onEvent?.({ type: "review", ok: runReview.ok, klass: runReview.klass, escalated: runReview.escalated,
        findings: runReview.findings.map((f) => f.id), blockers: runReview.blockers.map((b) => b.id),
        text: formatReview(runReview), ...identityMeta() })
    }
    const fastGate = canCompleteFastPath({
      // v115: a refused-only run and a provably looping run are both reported
      // to the ONE completion module the same way budget exhaustion is — as a
      // reason this run did not finish, not as a separate private verdict.
      finalText: answerPresent ? finalText : "", error: null,
      budgetHit: exhausted || refusedOnly || Boolean(loopHalt),
      toolLog, commandChecks,
      unverified: verificationGap.unverified,
      requireVerification: config.agent?.requireVerification === true,
      // V5: the evidence epoch and whether this run changed anything — a red
      // latest check blocks, stale or never-returned evidence reads unverified
      writeCount: writesSoFar.length,
      mutated: writesSoFar.length > 0 || commandsSoFar.length > 0,
      // V5: an approved plan's open steps block completion
      planOpen: planRun ? planRun.P.planProgress(planRun.state).open : null,
      // V7: the goal contract's prohibitions, judged on the files as they are now
      prohibitedChanged: prohibited.length ? prohibitedChangedNow() : null,
      // a claim is not an artifact: the files a change-task named exist, and
      // the run changed something (direct runs only — see directMutatingTask)
      missingArtifacts: directMutatingTask ? missingNamedArtifacts(artifactCandidates(task, directMutatingTask.files ?? []), { cwd: process.cwd() }) : null,
      nothingChanged: directMutatingTask ? !(writesSoFar.length > 0 || commandsSoFar.length > 0) : null,
      // the objective's own checks, and a fix task's, are never "preexisting"
      targetChecks: objectiveChecks,
      fixTask,
      // Alpha Final: opt-in agent.requireCompletion; null (the default) adds no check
      completionShortfall: requireCompletion && writesSoFar.length > 0 && !readonly && !planOnly && !verifier ? completionShortfallNow() : null,
      // "report" (the default) surfaces blockers without changing the verdict —
      // v88 deliberately removed the write guards these checks shadow, and
      // silently reversing that decision is not this change's call to make.
      reviewBlockers: reviewMode === "enforce" ? (runReview?.blockers ?? []).map((b) => b.id) : [],
    })
    // v118: the governor's note is reportable but is NOT an answer — it is
    // attached only AFTER the gate has judged the run, so it can never be
    // mistaken for the model having said something (which is how a governor
    // STOP used to launder itself into COMPLETED).
    //
    // v125: "not an answer" never meant "instead of the answer". When the
    // model DID say something, the note is appended to it rather than
    // replacing it — the user needs both the work and the reason it stopped,
    // and the gate has already run, so nothing here can change the verdict.
    if (governorHalt && governorNote) {
      finalText = answerPresent ? `${finalText}\n\n${GOV_PREFIX} ${governorNote}` : governorNote
    }
    // v125 — A RUN THAT DID WORK NEVER ENDS EMPTY-HANDED.
    //
    // The backstop, after the gate has already judged: if there is still no
    // text but the run changed files and ran checks, report the facts it
    // already holds. This is deliberately NOT fed to canCompleteFastPath —
    // a synthesized summary is not the model answering, NO_ANSWER stays a
    // real blocker, and the status is untouched. It only stops the user from
    // being handed a bare "stopped BLOCKED" for a run that did real work.
    const runFindings = tools.ctx?._findings ?? []
    const findingsFile = !(readonly || verifier) && runFindings.length && tools.ctx?.findingsPath ? path.relative(process.cwd(), tools.ctx.findingsPath) : null
    if (!String(finalText ?? "").trim() && runFindings.length) {
      // the findings ledger IS the answer the run was building — hand it over
      finalText = [
        `No final answer was produced; these are the findings the run recorded as it went.`,
        renderFindings(runFindings),
        findingsFile ? `Report: ${findingsFile}` : "",
        `Only items marked "verified" were confirmed in this run.`,
      ].filter(Boolean).join("\n\n")
      onEvent?.({ type: "info", text: `no final answer — reporting the ${runFindings.length} recorded finding(s)`, ...identityMeta() })
    } else if (String(finalText ?? "").trim() && runFindings.length) {
      // an answer forced by the budget may be partial: keep every finding in it
      const forced = budgetHit && (coercedByNudge || finalGraceUsed)
      if (forced) finalText = `${finalText}\n\n${renderFindings(runFindings)}`
      if (findingsFile && !finalText.includes(findingsFile)) finalText = `${finalText}\n\n(${runFindings.length} finding(s) recorded — report: ${findingsFile})`
    }
    if (!String(finalText ?? "").trim() && wrote) {
      const changed = [...new Set(writesSoFar.map((f) => path.relative(process.cwd(), f) || f))]
      const passed = commandChecks.filter((c) => c.passed).length
      const timedOut = commandChecks.filter((c) => c.timedOut).length
      const failed = commandChecks.length - passed - timedOut
      finalText = [
        `No final answer was produced, so this is what the run itself recorded.`,
        changed.length ? `Changed ${changed.length} file(s): ${changed.slice(0, 10).join(", ")}${changed.length > 10 ? `, +${changed.length - 10} more` : ""}.` : "",
        commandChecks.length
          ? `Checks: ${passed} passed${failed ? `, ${failed} failed` : ""}${timedOut ? `, ${timedOut} timed out (a timeout is not a failure — those proved nothing either way)` : ""}.`
          : `No check was run, so none of it is verified.`,
        `Treat this as an unverified report of what happened, not as the model's answer.`,
      ].filter(Boolean).join("\n")
      onEvent?.({ type: "info", text: "no final answer — reporting the run's own record instead of ending empty", ...identityMeta() })
    }
    // V5: a finish the gate allows but cannot call proven stays
    // COMPLETED_UNVERIFIED — it is never flattened back into COMPLETED. For
    // the route/capability ledgers it still counts as a run that FINISHED,
    // exactly as before V5 (those ledgers measure finishing, not proof).
    let resStatus = fastGate.ok ? (fastGate.status === "COMPLETED_UNVERIFIED" ? "COMPLETED_UNVERIFIED" : "COMPLETED") : fastGate.status
    runOk = (resStatus === "COMPLETED" || resStatus === "COMPLETED_UNVERIFIED") && !waitingForUser && !governorHalt
    if (waitingForUser) {
      resStatus = "WAITING_FOR_USER"
      if (!finalText) finalText = `Waiting for user decision: ${waitWhy}`
    }
    closePlanRun(resStatus)
    let understandingOut = null
    if (cognition && !readonly && !planOnly && !verifier) {
      try {
        // Alpha Final: implemented ≠ tested ≠ verified ≠ accepted ≠ complete
        const level = cognition.completion({ changedFiles: verificationGap?.wrote ?? [], verification: verificationGap?.unverified?.length ? "UNVERIFIED" : null, gateOk: fastGate?.ok !== false })
        understandingOut = { completion: level, view: cognition.understandingView() }
        onEvent?.({ type: "COMPLETION_LEVEL", level: level.level, why: level.why, ...identityMeta() })
      } catch { understandingOut = null }
      try {
        if (!waitingForUser) {
          const cg = cognition.close({ wrote, unverified: verificationGap.unverified })
          onEvent?.({ type: cg.ok ? "TASK_COMPLETED" : "TASK_INCOMPLETE", why: cg.why, status: cg.status, ...identityMeta() })
          // Contract may only DOWNGRADE a BLOCKED false completion (a user
          // decision is pending). Unverified writes are the completion gate's
          // job (`requireVerification`) — v101 authority already blocked more
          // writes during VERIFY; it must not silently reverse report-mode.
          if (fastGate.ok && !cg.ok && cg.status === "BLOCKED" && !governorHalt && !waitingForUser) {
            resStatus = "BLOCKED"
          }
        }
        cognition.persist()
      } catch (e) { swallowed("agent", "cognition close", e) }
    }
    // v119: a run that was refused and then COMPLETED cleared its blocker —
    // and it usually exits here rather than through another STOP candidate,
    // because the model simply answered. Recording the clearing only at the
    // candidate site would have counted the abandonments and missed the
    // successes, which is the worst possible half of the evidence to keep.
    // V5: COMPLETED_UNVERIFIED cleared its blocker too — the run finished
    const finishedRun = resStatus === "COMPLETED" || resStatus === "COMPLETED_UNVERIFIED"
    if (lastCompletionBlocker && finishedRun) {
      try {
        const { recordCompletionOutcome, COMPLETION_OUTCOME } = await import("./metalearn.js")
        recordCompletionOutcome({
          cwd: process.cwd(), klass: klass ?? "SMALL",
          blocker: lastCompletionBlocker, outcome: COMPLETION_OUTCOME.CLEARED,
          attempt: Math.max(1, sameBlockerRun),
        })
      } catch { /* calibration is a view, never a gate */ }
    }
    // v132 — A RUN THAT ENDED BLOCKED USED TO TEACH NOTHING.
    //
    // The READ side of this loop was already wired: engineering memory
    // (engmemory.js, through continuity.js) puts relevant lessons into this
    // run's prompt, and compose.js reads `relevantLessons`. (v155 correction:
    // this said context.js's `lessonsForPrompt`, which only meta.js's runs
    // reach — agent.js does not use context.js.) The WRITE side was not. Only meta.js (the
    // multi-segment orchestrator) and one tool the model has to REMEMBER to
    // call ever recorded anything, so a plain `runAgent` run — the commonest
    // path there is — left nothing behind. The next run read an empty file and
    // walked into the same wall.
    //
    // Deliberately narrow, because a lesson per run is noise, not knowledge.
    // Exactly two outcomes qualify, and both are ones a later run should be
    // warned about: a blocker that repeated until its budget was spent, and a
    // run whose every attempted mutation was refused. One lesson per run, at
    // low confidence — this is an observation, not a verified repair.
    // `!waitingForUser` is not redundant: resStatus becomes "WAITING_FOR_USER"
    // above, which satisfies `!== "COMPLETED"`. A run PAUSED for a human
    // decision has not failed at anything — recording "run ended
    // WAITING_FOR_USER on <blocker>" would persist a non-failure and then
    // surface it in later prompts as something to avoid.
    // V5: a COMPLETED_UNVERIFIED run finished too — it is not a failure to learn from
    if (!readonly && !planOnly && !verifier && !waitingForUser && resStatus !== "COMPLETED" && (lastCompletionBlocker || refusedOnly) && resStatus !== "COMPLETED_UNVERIFIED") {
      try {
        const { recordLesson } = await import("./lessons.js")
        const blocker = refusedOnly ? "MUTATIONS_ALL_REFUSED" : String(lastCompletionBlocker)
        const tried = [...new Set((toolLog ?? []).map((t) => String(t?.name ?? "")).filter(Boolean))].slice(0, 8)
        recordLesson({
          failure: `run ended ${resStatus} on ${blocker}`,
          cause: refusedOnly
            ? "every attempted mutation was refused by policy, so the run could not do the work it was asked for"
            : `the completion gate refused ${sameBlockerRun} time(s) and the blocker never cleared`,
          failedStrategy: tried.length ? `tools used: ${tried.join(", ")}` : "no tools were used",
          applicableContext: task, task,
          symptoms: String(finalText ?? "").slice(0, 400),
          rootCause: blocker,
          // NOT `successfulRepair`: nothing repaired this. `solution` is the
          // concrete next step the completion gate itself named, which is a
          // real derived hint rather than an invented one — and formatLessons
          // renders it as "not repaired", so the model is never told a
          // hypothesis is a proven fix.
          solution: refusedOnly
            ? "the run had no authority to write the files it needed — re-run with the policy that allows them, or narrow the task to what is writable"
            : String(completionVerdict?.next ?? "").trim() || `clear ${blocker} before attempting completion again`,
          files: [...new Set(writesSoFar.map((f) => path.relative(process.cwd(), f) || f))].slice(0, 12),
          model: p?.model ?? provider?.model ?? null,
          // An observation, not a proven repair: it must not outrank a lesson
          // that recorded an actual fix.
          confidence: 0.35,
        }, process.cwd())
      } catch { /* a lesson is a by-product; it never changes the verdict */ }
    }

    // v135 — A RUN THAT SUCCEEDED THE HARD WAY NOW TEACHES THE NEXT ONE.
    //
    // v132 recorded a lesson only when a run ended BLOCKED, which is the cheap
    // half. The expensive half is a run that failed three times and then
    // worked: it knows which of the things tried was the one that fixed it,
    // and no amount of reading the final diff recovers that. It was discarded.
    //
    // `provenRepairs` derives it from evidence the loop already keeps — the
    // same command red at one step and green at a later one, and the files
    // written in between. This one carries `successfulRepair`, because unlike
    // the blocked-run lesson something here demonstrably DID work, so it reads
    // as "fix that worked" and outranks an unproven next step.
    // v157 — A LESSON THAT WAS TRIED AGAIN IS CREDITED OR BLAMED.
    //
    // Whatever the run's status: a run that re-applied a lesson's repair and
    // still failed its check is exactly the evidence that the lesson stopped
    // working, and that run usually does NOT complete. Only re-applications
    // followed by the lesson's own check count (lessonOutcomes); a lesson this
    // run merely saw, or re-applied without checking, is left alone.
    if (!readonly && !planOnly && !verifier && !waitingForUser) {
      try {
        const { loadLessons, lessonOutcomes, recordLessonOutcome } = await import("./lessons.js")
        const outcomes = lessonOutcomes({
          lessons: loadLessons(process.cwd()), commandChecks, writes: writesSoFar, commands: commandsSoFar,
          cwd: process.cwd(), skip: [...learnedByCheck.values()].filter(Boolean),
        })
        for (const o of outcomes) {
          const r = recordLessonOutcome(o.id, o.worked, process.cwd())
          if (r.ok) onEvent?.({ type: "info", text: `lesson ${o.worked ? "worked again" : "re-applied and still failing"}: ${o.check} — confidence ${r.from.toFixed(2)} → ${r.to.toFixed(2)}${r.retired ? " (retired)" : ""}`, ...identityMeta() })
        }
      } catch { /* feedback on a lesson never changes the verdict */ }
    }
    try {
      const { recordModelOutcome } = await import("./empirics.js")
      recordModelOutcome({
        provider: p?.name, model: p?.model,
        ok: finishedRun, // V5: finished, as before V5 (these ledgers measure finishing)
        ms: Number(tokenUsage.latencyMs) || 0,
        klass,
      })
    } catch { /* empirics is a view, never a gate */ }
    try {
      const { recordOutcome } = await import("./modelstrategy.js")
      recordOutcome({
        provider: p?.name, model: p?.model,
        ok: finishedRun, // V5: finished, as before V5 (these ledgers measure finishing)
        latencyMs: Number(tokenUsage.latencyMs) || 0,
        tokensIn: tokenUsage.prompt ?? 0,
        tokensOut: tokenUsage.completion ?? 0,
        toolCalls: toolLog?.length ?? 0,
        taskClass: klass,
        verificationPassed: verificationGap?.unverified?.length === 0,
      })
    } catch { /* modelstrategy ledger is best-effort */ }
    let checkpointId = null
    if (!waitingForUser && !governorHalt && !fastGate.ok && fastGate.status === "INCOMPLETE") {
      // §32: a resource limit is an execution control — checkpoint so the
      // work can resume (the same checkpoint module meta uses at segment
      // boundaries; no second checkpoint system).
      try {
        checkpointId = boundaryCheckpoint(process.cwd(), { runId, label: "budget-incomplete", objective: task })
        if (checkpointId && log) log.checkpoint(checkpointId)
      } catch { /* checkpoint is best-effort, never breaks the run */ }
      // v115: say which of the three it actually was. The refused-mutation and
      // loop cases ride the same gate input as budget exhaustion, so without
      // this they inherited its wording and the run reported "stopped at the
      // step budget" after two steps of an eight-step budget — a false reason
      // attached to an honest verdict, which is its own kind of lie.
      const resume = checkpointId ? `; checkpoint ${checkpointId} saved for resume` : ""
      // v128 — A STATUS NOTE IS NOT AN ANSWER EITHER.
      //
      // These three assigned over `finalText` unconditionally. v125 stopped
      // the GOVERNOR's note from replacing a real answer and missed the same
      // shape here, so the fix was only half a fix: measured end to end, the
      // withdrawn answer was correctly restored (the gate's
      // `finalAnswerPresent` blocker cleared) and was then overwritten by the
      // loop-halt note three hundred lines later. The user saw a note about
      // stopping, exactly as before.
      //
      // Same rule as v125: when the model said something, the note is
      // appended to it. The wording, the status and the checkpoint are
      // unchanged — only the destruction is gone.
      const note = (n) => (String(finalText ?? "").trim() ? `${finalText}\n\n${n}` : n)
      if (loopHalt) {
        finalText = note(`(run stopped after repeating the same ${loopHalt.tool} call with the same result ${loopHalt.repeats} times in a row at step ${loopHalt.step} — it was making no progress, so continuing would only have cost more model calls; status INCOMPLETE, not completed${resume})`)
      } else if (refusedOnly) {
        const why = [...new Set(mutatingAttempts.map((t) => String(t.result).replace(/^(BLOCKED|ERROR):\s*/, "").slice(0, 90)))][0] ?? "refused"
        finalText = note(`(every attempt to change a file was refused — ${mutatingAttempts.length} attempt(s), the last: ${why}. Nothing was written, so this run did NOT complete whatever it claimed; status INCOMPLETE${resume})`)
      } else if (!budgetHit && answerPresent && fastGate.blockers.length && fastGate.blockers.every((b) => b.check !== "notBudgetExhausted")) {
        // the budget was NOT the reason: the gate refused the claim itself
        // (a missing named file, nothing changed, a red check…) — say that
        finalText = note(`(not completed: ${fastGate.reasons.slice(0, 3).join("; ")}; status INCOMPLETE, not completed${resume})`)
      } else {
        finalText = note(`(run stopped at the step budget — ${steps}/${maxSteps} steps${stepExtensions ? ` after ${stepExtensions} productive extension(s) from ${maxStepsInitial}` : ""} — ${coercedByNudge ? (finalGraceUsed ? "the final answer was written in the turn reserved for it and does not prove completion" : "the final answer was forced by the tool-call budget and does not prove completion") : "before a final answer"}; status INCOMPLETE, not completed${resume})`)
      }
    }
    const endStatus = waitingForUser ? "waiting_for_user" : (fastGate.ok && !waitingForUser ? "completed" : "incomplete")
    endRun(endStatus, { text: finalText, wrote })
    // v115: name the real reason. Everything that is not completion used to
    // come back as RESOURCE_LIMIT, so a refused-mutation run and a looping run
    // both reported a budget problem they never had.
    const stopReason = fastGate.ok ? null
      : loopHalt ? "LOOP_DETECTED"
      : refusedOnly ? "MUTATIONS_REFUSED"
      : "RESOURCE_LIMIT"
    // v118: a COMPLETED run carries no reason (v115's rule) — a verdict and an
    // excuse together is the shape the old GOVERNOR_STOP bug had. And a halt
    // that gave up on a blocker is COMPLETION_BLOCKED, not a clean stop.
    const govReason = waitingForUser
      ? "GOVERNOR_ASK"
      : (governorHalt ? (completionAbandoned ? "COMPLETION_BLOCKED" : (fastGate.ok ? null : "GOVERNOR_STOP")) : stopReason)
    const runResult = { routing: routing.slice(), status: resStatus, reason: waitingForUser || governorHalt ? govReason : stopReason, resource: waitingForUser || governorHalt ? null : (stopReason === "RESOURCE_LIMIT" ? "steps" : null), loopHalt: loopHalt ?? null, mutationsRefused: refusedOnly, completion: completionVerdict ?? null, completionCandidates, completionGate: fastGate, verification: verificationGap, verifyNudged: verifyNudgeFired, review: runReview, critic: criticReport, limits: taskLimits, workspace: runWorkspace, created: createdFiles, outsideWrites, resume: checkpointId ? { checkpointId, steps, maxSteps } : null, text: finalText, answered: answerPresent, governorNote: governorNote || null, steps, taskId: effectiveTaskId ?? null, segmentId: effectiveSegmentId ?? null, nodeId: effectiveNodeId ?? null, runId, toolLog, commandChecks, planOnly, wrote, budgetHit, stepExtensions, maxStepsInitial, lastExtensionEvidence, findings: (tools.ctx?._findings ?? []).map((f) => ({ ...f })), governor: lastGov ? { action: lastGov.action, why: lastGov.why, depth: lastGov.depth, enforce: lastAuth?.enforce ?? false, halt: lastAuth?.halt ?? false, waitForUser: waitingForUser, decisionId: waitDecision?.decision_id ?? null } : null, usage: { promptTokens: tokenUsage.prompt ?? 0, completionTokens: tokenUsage.completion ?? 0, totalTokens: (tokenUsage.prompt ?? 0) + (tokenUsage.completion ?? 0), latencyMs: tokenUsage.latencyMs ?? 0, toolCalls: toolLog?.length ?? 0, ...tokenUsage }, toolStats: intel.stats(), toolRecords: intel.records(), trace: tracer.snapshot(), softFailures: softfailSnapshot(), understanding: understandingOut, error: null }
    if (resStatus !== "COMPLETED" && resStatus !== "COMPLETED_UNVERIFIED" && !planOnly) { try { Object.defineProperty(runResult, "continuation", { value: continuation(), enumerable: false }) } catch { /* best effort */ } }
    return runResult
  } catch (e) {
    const wrote = toolLog.some((t) => WRITE_TOOLS.has(t.name) && !String(t.result).startsWith("ERROR") && !String(t.result).startsWith("BLOCKED"))
    if (e?.name === "AbortError" || signal?.aborted) endRun("cancelled", { wrote })
    else endRun("failed", { error: e?.message ?? String(e), wrote })
    // v166: every way out leaves the conversation for /retry — Ctrl+C in the
    // middle of a tool included (its unanswered call is dropped on the way back)
    throw withContinuation(e)
  } finally {
    // V5: a run that threw (provider died, Ctrl+C) still closes its plan run —
    // INCOMPLETE, with every step's state as far as it got
    closePlanRun("INCOMPLETE")
    if (sub == null && !keepSubAgents && toolLog.some((t) => t.name === "delegate")) {
      try { const S = await import("./subagents.js"); for (const x of S.runningSubs(runId)) await S.stopSub(x.id, { why: "the run ended" }) } catch { /* they end with the process */ }
    }
    if (project && sub == null) { try { await project.end(runOk ? "completed" : "incomplete") } catch { /* shown by the hook itself */ } }
    try { recordToolRun({ cwd: process.cwd(), task, klass, records: intel.records() }) } catch { /* persist is best-effort */ }
    try {
      recordRunOutcomes({
        cwd: process.cwd(),
        klass,
        ok: runOk,
        records: intel.records(),
        createdNames: (plugins || []).filter((p) => p && p.created).map((p) => p.name),
      })
    } catch { /* caplearn is a view, never a gate */ }
    try {
      const { recordRoute } = await import("./jointroute.js")
      const skillNames = (intel.records() || []).flatMap((r) => {
        if (r.name === "load_skill" && r.args?.name) return [String(r.args.name)]
        return []
      })
      recordRoute({
        cwd: process.cwd(),
        klass,
        depth: lastGov?.depth || "L2",
        model: p?.model || "*",
        skills: skillNames,
        ok: runOk,
      })
    } catch { /* joint ledger is best-effort */ }
    try {
      if (ingestAcquire({ cwd: process.cwd(), task, klass, records: intel.records() })) clearComposeOnce()
    } catch { /* ingest is best-effort */ }
    // v152: waited for. An HTTP server's close() ends the session with a
    // DELETE (bounded by SESSION_DELETE_TIMEOUT_MS); a run that returned
    // straight into process.exit would otherwise leave it unsent.
    await Promise.allSettled(mcpClients.map((c) => { try { return c.close() } catch { return null } }))
    if (lspSession) { try { lspSession.close() } catch {} }
    if (pluginHost) { try { pluginHost.close() } catch {} }
    for (const p of plugins) if (p?.created) { try { p.close?.() } catch {} }
    // Phase 4: browser.js is loaded only if a browser session was opened
    try { if (tools.ctx?._browser) await (await import("./browser.js")).closeBrowserSession(tools.ctx) } catch {}
  }
}

function journalTarget(name, argStr) {
  const a = safeJson(argStr || "{}")
  const t = a.path ?? a.command ?? a.pattern ?? a.url ?? a.query ?? a.name ?? a.action ?? ""
  return String(t).split("\n")[0].slice(0, 160)
}

function journalFiles(name, argStr, result) {
  const a = safeJson(argStr || "{}")
  const out = []
  const abs = (p) => path.resolve(process.cwd(), String(p))
  if (name === "write_file" && a.path) out.push([abs(a.path), /created/i.test(result) ? "created" : "modified"])
  else if ((name === "edit_file" || name === "multi_edit") && a.path) out.push([abs(a.path), "modified"])
  else if (name === "apply_patch") {
    const m = String(result).match(/created ([^•]+?)(?: •|$| \(|)/)
    if (m) for (const f of m[1].split(",")) out.push([abs(f.trim()), "created"])
    const d = String(result).match(/deleted ([^•]+?)(?: •|$| \(|)/)
    if (d) for (const f of d[1].split(",")) out.push([abs(f.trim()), "deleted"])
    try {
      const re = /^\+\+\+ (?:b\/)?(\S+)/gm
      let mm
      while ((mm = re.exec(String(a.patch ?? "")))) if (mm[1] !== "/dev/null" && !out.some((x) => x[0] === abs(mm[1]))) out.push([abs(mm[1]), "modified"])
    } catch {}
  }
  return out
}

function safeJson(s) {
  try {
    return JSON.parse(s)
  } catch {
    return { _raw: s }
  }
}

/**
 * How deep a run with no explicit --deep goes: the effort profile, then the V4
 * depth upgrade. One function so `forge route` previews the same depth the run
 * uses (the router's reasoning requirement depends on it).
 * V4 augments, rather than replaces, the existing effort policy. Explicit
 * user choices remain authoritative (the caller only asks when deep is
 * undefined); auto mode gets an evidence-driven depth upgrade only when task
 * complexity/uncertainty justifies it.
 */
export function resolveRunEffort({ config = {}, task = "", klass = null, tier = null } = {}) {
  const profile = config?.chat?.profile ?? "auto"
  const resolved = resolveEffort(profile, task, { tier: tier ?? null })
  let deep = resolved.deep
  const k = klass ?? (() => { try { return classifyTask(task || "").class } catch { return "SMALL" } })()
  const weight = ({ MICRO: .05, SMALL: .15, MEDIUM: .35, LARGE: .7, ARCHITECTURAL: .9 }[k] ?? .35)
  const uncertainty = 1 - Math.max(0, Math.min(1, Number(classifyTask(task || "")?.confidence ?? 0)))
  const v4Depth = selectV4Depth({ klass: k, uncertainty, impact: weight })
  const v4Budget = adaptiveBudget({
    base: config?.agent?.maxSteps ?? AGENT_BUDGETS.maxSteps,
    complexity: weight,
    uncertainty,
    cap: config?.agent?.hardMaxSteps ?? Math.max(AGENT_BUDGETS.maxSteps, 200),
  })
  if (v4Depth === "DEEP" || v4Depth === "ORCHESTRATED") deep = true
  return { deep, v4Depth, v4Budget, why: resolved.why, profile }
}

/** Whether the conversation carries image parts (OpenAI image_url or Anthropic image blocks). */
function hasImageParts(messages) {
  if (!Array.isArray(messages)) return false
  for (const m of messages) {
    if (!Array.isArray(m?.content)) continue
    for (const part of m.content) if (part && (part.type === "image_url" || part.type === "image" || part.type === "input_image")) return true
  }
  return false
}

/** The one-line notice for a routing switch (JOINT_ROUTE / MODEL_SELECTED), or
 *  null when the event kept the model it started on. */
function routeNotice(ev) {
  if (!ev) return null
  if (ev.type === "JOINT_ROUTE") return `model route: ${ev.from ?? "?"} → ${ev.to ?? "?"}${ev.why ? ` — ${String(ev.why).slice(0, 120)}` : ""}`
  if (ev.type !== "MODEL_SELECTED" || ev.switched === false) return null
  const to = ev.to ?? (ev.provider ? `${ev.provider}/${ev.model ?? "?"}` : null)
  if (!to || (ev.from && ev.from === to)) return null
  return `model ${ev.from ? `${ev.from} → ` : ""}${to}${ev.reason ? ` — ${String(ev.reason).slice(0, 120)}` : ""}`
}

export function agentEventPrinter() {
  return function onEvent(ev) {
    if (ev.sub) return
    if (ev.type === "tool_start") {
      const args = String(ev.args || "").slice(0, 160)
      console.log(dim(`  ┌ [step ${ev.step}] ${cyan(ev.name)} ${dim(args)}`))
    } else if (ev.type === "tool_result") {
      const r = String(ev.result)
      const one = r.split("\n").slice(0, 3).join(" ⏎ ").slice(0, 200)
      const more = r.length > 200 || r.split("\n").length > 3 ? dim(` (+${r.length}B)`) : ""
      const ms = ev.ms !== undefined ? dim(` ${ev.ms}ms`) : ""
      console.log(dim(`  └ `) + (r.startsWith("ERROR") || r.startsWith("BLOCKED") ? red(one) : green(one)) + more + ms)
    } else if (ev.type === "reasoning") {
      const t = ev.text.trim().split("\n")[0].slice(0, 140)
      if (t) console.log(dim(`  ☍ thinking: ${t}`))
    } else if (ev.type === "retry") {
      console.log(yellow(`  ↻ ${retryText(ev)}`))
    } else if (ev.type === "failover") {
      console.log(yellow(`  ⇄ provider failover: ${ev.from} failed (${String(ev.reason).slice(0, 80)}) → switching to ${green(ev.to)}`))
    } else if (ev.type === "JOINT_ROUTE" || ev.type === "MODEL_SELECTED") {
      // a routing switch is never silent: the header named the model you
      // started on, this line names the one that runs
      const line = routeNotice(ev)
      if (line) console.log(cyan(`  ⇢ ${line}`))
    } else if (ev.type === "cache_ineffective") {
      // v140: v139 emitted this and nothing rendered it, so the one symptom
      // of a silently invalidated prompt cache — full price on every step,
      // forever, with no error — was visible only to something reading the
      // event stream. It is the user's money; say it out loud.
      console.log(yellow(`  ⚑ prompt cache ineffective on ${ev.provider}: ${String(ev.why).slice(0, 160)}`))
    } else if (ev.type === "TOOL_VERIFIED") {
      const label = ev.ok ? green(`✓ verified: ${ev.summary}`) : red(`✗ verification failed: ${ev.summary}`)
      console.log(dim("  ⌁ ") + label)
    } else if (ev.type === "TOOL_RETRY") {
      console.log(yellow(`  ↻ ${ev.tool} — ${ev.reason} → retry ${ev.attempt}`))
    } else if (ev.type === "TOOL_FALLBACK") {
      console.log(dim(`  ⇢ ${ev.tool}: ${ev.alternative ? `try ${ev.alternative} — ` : ""}${ev.reason}`))
    } else if (ev.type === "TOOL_BLOCKED" && !ev.bySafetyControl && !ev.conflict) {
      console.log(yellow(`  ⛔ ${ev.tool} blocked — ${String(ev.reason).slice(0, 160)}`))
    } else if (ev.type === "TOOL_SELECTED") {
      if (process.env.FORGE_DEBUG === "1") console.log(dim(`  ◦ route: ${ev.tool} [${ev.capability}/${ev.klass}/${ev.risk}/${ev.mode}] ${String(ev.reason).slice(0, 100)}`))
    } else if (ev.type === "TOOL_ESCALATION") {
      console.log(yellow(`  ? ${ev.tool} needs your decision — ${String(ev.question).slice(0, 160)}`))
    } else if (ev.type === "TOOL_CACHED") {
      console.log(dim(`  ⚡ ${ev.tool}: ${ev.reason}`))
    } else if (ev.type === "info") {
      console.log(dim(`  · ${ev.text}`))
    } else if (ev.type === "step_budget_extended") {
      // v99 loopwise: visible mercy — the run is productive, so it continues
      const why = ev.evidence ? [ev.evidence.wroteRecently ? "fresh writes" : null, ev.evidence.verifiedRecently ? "passing checks" : null, ev.evidence.diverse ? `${ev.evidence.distinctRecent} distinct tools` : null].filter(Boolean).join(", ") : "productive"
      console.log(dim(`  ∞ step budget extended ${ev.from} → ${ev.to} (#${ev.extension}) — still productive (${why})`))
    } else if (ev.type === "compacted") {
      if (ev.after === -1) {
        console.log(yellow(`  ✂ ${ev.reason ?? "context overflow"} (~${ev.estTok} tok) — compressing and retrying`))
      } else {
        console.log(yellow(`  ✂ context compacted: ${ev.before} → ${ev.after} messages (~${ev.estTok} tok was over the ${ev.budgetTok} budget)${ev.shrunk ? ` • tool outputs shrunk (~${Math.round(ev.shrunk / 1024)}KB stubbed)` : ""}`))
      }
    }
  }
}
