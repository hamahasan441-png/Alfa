#!/usr/bin/env node
/**
 * forge — standalone terminal AI agent (zero dependencies, Node >= 18)
 *
 * Runs DIRECTLY against AI providers — no localhost server required.
 *
 *   forge                      AutoPick best model (zero questions) → chat, all tools ON
 *   forge --pick               the classic model chooser (Enter = default, ✓/FREE badges)
 *   forge ask "question"       one-shot answer (pipes: echo q | forge ask)
 *   forge chat -m "hi"         one-shot chat        --continue resumes last session
 *   forge chat --think <level> how hard to think: low|medium|high|xhigh|max|auto (--deep = high)
 *   forge agent "fix the bug"  autonomous coding agent with tools (--deep = deep think)
 *   forge agent --plan "task"  read-only plan first, confirm, then execute
 *   forge undo                 restore files changed by the last tool edit
 *   forge onboard              re-run the setup wizard
 *   forge doctor               config + connectivity + latency check (--tools = self-test tools)
 *   forge sessions             list saved conversations
 *   forge config show|path|get|set|unset
 *   forge use <provider>       switch active provider
 *   forge models|providers|skills [name]
 *
 * In chat: type Linux commands (ls, git status, …) — they EXECUTE in the chat
 * like a real terminal; `!` forces. /deep toggles deep thinking.
 *
 * Install anywhere:  cd cli/forge && npm i -g .
 */
import fs from "node:fs"
import path from "node:path"
import { loadConfig, saveConfig, safeView, maskKey, USER_CONFIG_PATH, DEFAULT_DIR, getPath, setPath, pushRecentModel, AGENT_BUDGETS, defaultConfig } from "./config.js"
import { loadPrices, findPrice, priceUsage } from "./prices.js"
import { legacyDataDir, readMoved, ENV_ADOPTED } from "./datadir.js"
import { yoloState, formatYolo } from "./yolo.js" // v122: one resolved full-control state, one command that shows it
import { CATALOG, getCatalog, envKeyFor, listModels, probe, isFreeModelId, buildProvider } from "./providers.js"
import { readModelCache, writeModelCache, freeFromCache } from "./modelcache.js"
import { resourceProfile, loadProfile } from "./profile.js"
// v19 performance: onboard.js (readline + probing — the heaviest module) is
// loaded LAZILY, only when a wizard/menu path actually runs.
const loadOnboard = () => import("./onboard.js")
// v89 performance: the interactive surfaces load LAZILY too. chat.js pulls a
// ~38-module graph (terminal, uistate, render, editor, markdown, compaction,
// vision, browser…), agent.js its own ~28 — `forge version|models|sessions|
// config|use|doctor` must not pay ~110ms of module compile for a REPL they
// never open. Loaded once per invocation inside the branch that needs them.
const loadChat = () => import("./chat.js")
const loadAgent = () => import("./agent.js")
const loadAgentView = () => import("./agentview.js")
const loadToolsMod = () => import("./tools.js")
const loadCapabilities = () => import("./capabilities.js")
const loadRouter = () => import("./router.js")
const loadPlugins = () => import("./plugins.js")
const loadExtend = () => import("./extend.js")
import { readHealth, recordHealth } from "./health.js"
// v140: osc.js shipped at v136 with four emitters and ONE caller
// (terminal.js, for the window title). The rest — hyperlinks, the desktop
// toast, the OSC 133 shell marks — were dead code. These are the callers.
//
// Loaded LAZILY, for the reason netlazy.js exists: measured at 3ms to
// import, and the only things that need it are the end of a completed agent
// run. An eager import put that 3ms on `forge --help` and every other
// command that will never emit an OSC byte.
let _osc = null
const loadOsc = async () => (_osc ??= await import("./osc.js"))

/** How long a run has to be before nobody is still watching it finish.
 *  A toast under this is noise printed on top of output already on screen. */
const UNATTENDED_RUN_MS = 30_000
import { resolveSkillsDir, indexSkills, loadSkill, checkSkills } from "./skills.js"
import { resolveShell } from "./sysshell.js" // v94 knowwise: Termux-safe shell reporting
import { lastSessionFile, listSessions, findSession, searchSessions } from "./sessions.js"
import { bold, dim, cyan, green, yellow, red, magenta, info, ok, warn, err, renderMarkdown } from "./ui.js"
import { VERSION } from "./version.js"
import { memoryEntries, appendMemory, forgetMemory, clearMemory, pruneMemory, memoryPathFor, provenanceClass } from "./memory.js"
import { savePlan, listPlans, readPlan, recordPlan, loadPlanState, planProgress, PLAN_LIFECYCLE } from "./plans.js"

// v17 global safety net — a crash can NEVER again be silent (the v16 wizard
// gap-error on Termux). Local handlers catch the normal paths; these two catch
// everything that escapes and print a friendly, actionable message.
process.on("unhandledRejection", (e) => {
  err(`unexpected error: ${e?.message ?? String(e)}`)
  console.error(dim(`  run ${cyan("alfa doctor")} to diagnose • if this persists: https://github.com/hamahasan441-png/Alfa/issues`))
  process.exit(1)
})
process.on("uncaughtException", (e) => {
  err(`unexpected error: ${e?.message ?? String(e)}`)
  console.error(dim(`  run ${cyan("alfa doctor")} to diagnose • if this persists: https://github.com/hamahasan441-png/Alfa/issues`))
  process.exit(1)
})

// boolean flags that must NOT consume the following positional argument
const BOOLEAN_FLAGS = new Set(["remove-old", "plan", "deep", "auto", "single", "stop-on-fail", "open", "pr", "json", "stream", "no-color", "version", "help", "continue", "all", "list", "yolo", "safe", "no-yolo", "new", "headless", "keep-tries"])
// V5: flags that may be given more than once; every value is kept, in order
const MULTI_FLAGS = new Set(["mcp-config", "in", "out"])

function parseArgs(argv) {
  const positional = [], flags = {}
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i]
    if (a === "--") { positional.push(...argv.slice(i + 1)); break }
    if (a.startsWith("--")) {
      const key = a.slice(2).split("=")[0]
      const eq = a.includes("=") ? a.slice(a.indexOf("=") + 1) : undefined
      const set = (v) => {
        if (MULTI_FLAGS.has(key) && flags[key] !== undefined) flags[key] = [...(Array.isArray(flags[key]) ? flags[key] : [flags[key]]), v]
        else flags[key] = v
      }
      if (eq !== undefined) { set(coerce(eq)); continue }
      const next = argv[i + 1]
      if (!BOOLEAN_FLAGS.has(key) && next !== undefined && !next.startsWith("--")) { set(next); i++ }
      else set(true)
    } else positional.push(a)
  }
  return { positional, flags }
}

const { positional, flags } = parseArgs(process.argv.slice(2))
if (flags["no-color"] || !process.stdout.isTTY) process.env.NO_COLOR = "1"

// v20.2 (P2-6): machine-readable output. `--json` on data commands prints one
// JSON document and nothing else, so forge can be scripted.
const JSON_OUT = flags.json === true || flags.json === "true"

// v97 unifiedwise (§4): --source <path|zip|url|git-url> — local-first source
// resolution shared by chat/agent/ask. A repository named in the task is
// cloned or reused and becomes the working directory BEFORE any tool runs.
// An explicit --source wins over that URL. Failure stops; the launch
// directory is never a silent fallback.
async function bindInvocationSource(taskText = "") {
  const { adoptInvocationSource, formatSource } = await import("./sourceresolve.js")
  const r = await adoptInvocationSource({
    explicit: flags.source ? String(flags.source) : null,
    task: taskText ?? "",
    cwd: process.cwd(),
  })
  if (!r.ok) return r
  if (r.action === "explicit" || flags.source) process.env.FORGE_SOURCE_LOCK = "explicit"
  else if (r.action === "resume") process.env.FORGE_SOURCE_LOCK = "resume"
  else if (r.action === "target" || r.action === "reuse-workspace") process.env.FORGE_SOURCE_LOCK = "bound"
  if (r.action === "explicit" || r.action === "target" || r.action === "reuse-workspace" || r.action === "resume") {
    console.log(dim(r.resolution ? formatSource(r.resolution) : r.kind === "local" ? `workspace: ${r.reason}` : `source: ${r.action}`))
    const bits = [
      r.canonical ? `repository: ${r.canonical}` : null,
      r.focus?.length ? `focus: ${r.focus.join(", ")}` : null,
      r.branch ? `branch: ${r.branch}` : null,
      r.subdir ? `subdir: ${r.subdir}` : null,
      r.head ? `head: ${String(r.head).slice(0, 12)}` : null,
      `workspace: ${r.localPath}`,
      r.reused ? "reused" : null,
    ].filter(Boolean)
    if (bits.length) console.log(dim(`  ${bits.join(" • ")}`))
  }
  return r
}

function sourceFailureText(r) {
  if (r?.action === "ask") return `which repository should I change? ${r.error} Name one repository, or pass --source <path-or-url>.`
  return `source resolution failed: ${r?.error || "unknown error"} — nothing was changed in the current directory.`
}

// v96 unifywise: ONE download runner (the skill/tool variants were copy-paste
// twins differing only in module bindings and three strings — the same
// pipeline must never live twice). Output is byte-identical to the previous
// per-kind functions.
async function runDownloads(kind, urls) {
  const mod = await import("./skilldl.js")
  const { SKILL_LIFE } = await import("./evolve.js")
  const isSkill = kind === "skill"
  const api = {
    // v100: skills route by SOURCE (local zip/folder/SKILL.md or URL), so
    // `forge skill download ./pack.zip` works instead of "invalid URL".
    download: isSkill ? mod.acquireSkills : mod.downloadTools,
    list: isSkill ? mod.listDownloads : mod.listToolDownloads,
    dir: isSkill ? mod.skillDownloadsDir : mod.toolDownloadsDir,
    header: isSkill ? "skill downloads" : "tool downloads",
    hint: isSkill ? `alfa skill download <https-url | local zip/folder/SKILL.md>` : `Alfa ${kind} download <https-url>`,
    note: isSkill ? "DOWNLOAD ≠ VERIFY. Candidates are not trusted." : "DOWNLOAD ≠ VERIFY. Candidates are not live tools.",
  }
  const list = (urls || []).map((u) => String(u || "").trim()).filter(Boolean)
  if (!list.length) {
    const have = api.list()
    if (JSON_OUT) { emitJson({ dir: api.dir(), downloads: have }); return 0 }
    console.log(bold(api.header) + dim(`  (${have.length}) — ${api.dir()}`))
    if (!have.length) {
      console.log(dim(`  none yet — ${api.hint}`))
      return 0
    }
    for (const r of have) {
      const life = r.lifecycle || SKILL_LIFE.CANDIDATE
      console.log(`  ${cyan((r.skillName || r.id).padEnd(28))} ${life}  ${dim(r.status || "")}  ${dim(r.sourceUrl || "")}`)
    }
    console.log(dim(`  ${api.note}`))
    return 0
  }
  const results = await api.download(list, JSON_OUT ? {} : {
    onProgress: (p) => {
      if (p.phase === "start") process.stderr.write(dim(`  download start ${p.url}\n`))
      else if (p.phase === "read" && p.received) {
        const tot = p.total ? `${p.received}/${p.total}` : `${p.received} B`
        const pct = p.pct == null ? "" : ` ${p.pct}%`
        process.stderr.write(dim(`  download ${tot}${pct}\n`))
      }
    },
  })
  if (JSON_OUT) {
    emitJson({ results: results.map((r) => ({ ok: r.ok, error: r.error || null, reused: r.reused || false, record: r.record || null })) })
  } else {
    for (const r of results) {
      if (r.ok) {
        console.log(mod.formatDownloadReport(r))
        const rec = r.record || {}
        console.log(dim(`  ${rec.filename || ""}  sha256=${String(rec.sha256 || "").slice(0, 12)}…  ${rec.size ?? 0} B`))
        console.log()
      } else {
        err(mod.formatDownloadReport(r).trim())
      }
    }
  }
  return results.every((r) => r.ok) ? 0 : 1
}

async function runSkillDownload(urls) { return runDownloads("skill", urls) }
async function runToolDownload(urls) { return runDownloads("tool", urls) }

async function runVerify(kind, names) {
  const { verifySkills, verifyTools, formatVerifyReport } = await import("./skilldl.js")
  const list = (names || []).map((n) => String(n || "").trim()).filter(Boolean)
  if (!list.length) {
    err(`usage: alfa ${kind} verify <name> [<name>…] | all`)
    return 1
  }
  const results = kind === "tool" ? verifyTools(list) : verifySkills(list)
  if (!results.length) {
    if (JSON_OUT) { emitJson({ kind, results: [] }); return 0 }
    console.log(dim(`no ${kind} candidates to verify — download first`))
    return 0
  }
  if (JSON_OUT) { emitJson({ kind, results }); return results.every((r) => r.ok) ? 0 : 1 }
  console.log(formatVerifyReport(results, kind === "tool" ? "TOOL" : "SKILL"))
  return results.every((r) => r.ok) ? 0 : 1
}

async function runLearn(names) {
  const { learnSkill, formatLearnReport } = await import("./skilldl.js")
  const list = (names || []).map((n) => String(n || "").trim()).filter(Boolean)
  if (!list.length) {
    err("usage: alfa skill learn <name> [<name>…]")
    return 1
  }
  const results = list.map((n) => learnSkill(n))
  if (JSON_OUT) { emitJson({ results }); return results.every((r) => r.ok) ? 0 : 1 }
  for (const r of results) {
    if (r.ok) console.log(formatLearnReport(r))
    else err(formatLearnReport(r).trim())
  }
  return results.every((r) => r.ok) ? 0 : 1
}

async function runTtl(args) {
  const { setSkillTtl, getSkillTtl, formatTtlReport } = await import("./skilldl.js")
  const name = String(args?.[0] || "").trim()
  const raw = args?.[1]
  if (!name) {
    err("usage: alfa skill ttl <name> [<ms>]")
    return 1
  }
  const r = raw == null || raw === "" ? getSkillTtl(name) : setSkillTtl(name, raw)
  if (JSON_OUT) { emitJson(r); return r.ok ? 0 : 1 }
  if (r.ok) console.log(formatTtlReport(r).trimEnd())
  else err(formatTtlReport(r).trim())
  return r.ok ? 0 : 1
}

function emitJson(obj) { console.log(JSON.stringify(obj, null, 2)) }

// `only` names a provider/model explicitly (forge eval --compare). The CLI's
// --key/--base-url flags belong to the configured provider, so they are not
// applied to it — one contender's key must never be sent to another's host.
function resolveProvider(config, only = null) {
  const f = only ? {} : flags
  const name = only?.provider || f.provider || config.activeProvider || CATALOG.find((c) => c.name !== "custom" && (config.providers[c.name]?.apiKey || (c.envKey && process.env[c.envKey])))?.name || ""
  if (!name) return null
  const cat = getCatalog(name)
  if (!cat && !config.providers[name]) return null
  const conf = config.providers[name] || {}
  const protocol = cat?.protocol ?? conf.protocol ?? "openai"
  const baseUrl = f["base-url"] || conf.baseUrl || cat?.baseUrl || ""
  const apiKey = f.key || conf.apiKey || envKeyFor(name) || ""
  const model = only?.model || f.model || conf.model || cat?.models?.[0] || ""
  // An explicit choice is authoritative: modelroute.js treats a pinned
  // provider as your lock (rank 2) — measured/joint routing never replaces it
  // (failover still may, under failover consent).
  const pinned = only?.model ? "--compare" : f.model ? "--model" : f.provider ? "--provider" : null
  return { name, label: cat?.label ?? name, protocol, baseUrl, apiKey, model, contextWindow: conf.contextWindow ?? cat?.contextWindow ?? 128000, keyUrl: cat?.keyUrl ?? "", ...(pinned ? { pinned } : {}) }
}

/** v17 SmartStart (v19: only via --pick): bare `forge` asks ONE light question
 *  — which working model to use (Enter = default, type any id to switch, ✓
 *  badges from the health cache, FREE badges from the model cache) — then
 *  drops into chat with all 31 tools (v94c toolwise + finding) + skills ON. Non-TTY never prompts. */
async function smartStart(cfg, p) {
  if (!process.stdin.isTTY) return p
  const conf = cfg.providers?.[p.name] ?? {}
  const cat = getCatalog(p.name)
  const recents = (Array.isArray(conf.models) ? conf.models : []).filter(Boolean)
  const defaults = (cat?.models ?? []).filter(Boolean)
  const freeIds = freeFromCache(p.name).map((m) => m.id)
  const others = [...new Set([...recents, ...defaults, ...freeIds])].filter((m) => m !== p.model)
  if (!others.length) return p
  const health = readHealth()[p.name]
  console.log()
  console.log(bold(`Working models — ${p.name}`) + dim("  (Enter = keep default • number or any model id to switch)"))
  const tagFor = (m) => {
    const tags = []
    if (health?.ok && health?.model === m) tags.push(green("✓ tested"))
    if (freeIds.includes(m)) tags.push(green("FREE"))
    return tags.length ? `   ${tags.join(" ")}` : ""
  }
  console.log(`  ${green("●")} ${bold(p.model)} ${dim("(default)")}${health?.ok && health?.model === p.model ? green("   ✓ tested") : ""}`)
  others.forEach((m, i) => console.log(`  ${bold(String(i + 1).padStart(2))}. ${m}${tagFor(m)}`))
  // v142: one implementation (ask.js). Unchanged behaviour on a terminal;
  // on a pipe this used to open a readline nobody would ever answer.
  const { askUser } = await import("./ask.js")
  const a = await askUser(bold("model [Enter = default] "))
  if (!a) return p
  const n = parseInt(a, 10)
  const model = !Number.isNaN(n) && n >= 1 && n <= others.length ? others[n - 1] : a
  if (model === p.model) return p
  p.model = model
  p.pinned = "--pick" // chosen by hand: routing keeps it (modelroute.js lock)
  cfg.providers[p.name] = { ...(cfg.providers[p.name] || {}), model }
  pushRecentModel(cfg, p.name, model)
  saveConfig(cfg)
  ok(`model → ${bold(model)}`)
  return p
}

/** v19 AutoPick: ZERO questions. Picks the best working model for the active
 *  provider: your configured default → health-tested → best cached FREE model
 *  → catalog default. One dim notice says what and why. `--pick` gets the
 *  classic chooser instead. Non-TTY never prompts (unchanged). */
function autoPick(cfg, p) {
  const conf = cfg.providers?.[p.name] ?? {}
  const cat = getCatalog(p.name)
  const health = readHealth()[p.name]
  let why = ""
  if (!flags.model && !conf.model) {
    if (health?.ok && health?.model) { p.model = health.model; why = "tested ✓" }
    else {
      const free = freeFromCache(p.name)[0]
      if (free?.id) { p.model = free.id; why = "best free" }
      else if (!p.model && cat?.models?.[0]) { p.model = cat.models[0]; why = "default" }
    }
  } else if (health?.ok && health?.model === p.model) why = "tested ✓"
  else if (conf.model) why = "your default"
  else if (flags.model) why = "--model flag"
  console.log(dim(`auto-picked ${bold(p.model || "(none)")} (${why || "configured"}) — ${cyan("--pick")}${dim(" to choose manually")}`))
  return p
}

function needProvider(config) {
  const p = resolveProvider(config)
  if (p && p.baseUrl && (p.apiKey || p.name === "ollama")) return p
  if (process.stdin.isTTY && !flags.json) {
    err("no provider configured yet — starting onboarding…")
    return null
  }
  // Env auto-detect hint
  const envHit = CATALOG.find((c) => c.envKey && process.env[c.envKey])
  err("no provider configured. Fix with ONE of:")
  console.error(dim(`
  1) wizard:            ${cyan("alfa onboard")}
  2) config file:       ${cyan(`$EDITOR ${USER_CONFIG_PATH}`)}
     {
       "activeProvider": "openai",
       "providers": { "openai": { "apiKey": "sk-...", "baseUrl": "https://api.openai.com/v1", "model": "gpt-4o-mini" } }
     }
  3) commands:          ${cyan("alfa config set providers.openai.apiKey sk-...")}
  4) environment:       ${cyan("OPENAI_API_KEY=sk-... alfa config set activeProvider openai")}`))
  if (envHit) console.error(dim(`  (detected ${envHit.envKey} in env — just run: ${cyan(`alfa config set activeProvider ${envHit.name}`)})`))
  // forge now keeps its data in its own folder: keys an older forge saved in
  // ~/.forge are not lost, just not read until they are moved
  try {
    const legacyCfg = path.join(legacyDataDir(), "config.json")
    if (path.resolve(legacyCfg) !== path.resolve(USER_CONFIG_PATH) && fs.existsSync(legacyCfg) && readMoved(DEFAULT_DIR)?.state !== "done") {
      console.error(dim(`  (an older Alfa's settings and API keys are in ${legacyCfg} — move them with: ${cyan("alfa data migrate")})`))
    }
  } catch { /* a hint only */ }
  process.exit(1)
}

/** v149: the machine-readable outcome of `forge agent --result-json FILE`. */
const AGENT_RESULT_SCHEMA = "forge.agent-result/1"

/**
 * Token totals for the result file. `inputTokens` is ALL input the provider
 * billed, cache reads and writes included (providers.js normalizes Anthropic's
 * split that way); the cache fields break it down when the provider said.
 */
function agentUsage(ev, u) {
  const input = Number(ev?.prompt ?? u?.promptTokens ?? 0)
  const output = Number(ev?.completion ?? u?.completionTokens ?? 0)
  return {
    inputTokens: input,
    outputTokens: output,
    cacheReadTokens: ev?.cache ? Number(ev.cache.read ?? 0) : null,
    // v153: null, not 0, when the provider does not report writes at all
    // (the OpenAI protocol) — 0 would claim nothing was written.
    cacheWriteTokens: ev?.cache && ev.cache.writesReported !== false ? Number(ev.cache.written ?? 0) : null,
    estimated: Boolean(ev?.estimated ?? u?.estimated ?? false),
  }
}

/** The run's cost from the price table, or null with why. Never throws. */
function agentCost(out) {
  try {
    const table = loadPrices()
    const price = findPrice(table, { provider: out.provider, model: out.model })
    if (!price) return { costUsd: null, costBasis: { priced: false, why: table.entries.size ? "no price for this model" : "no price table" } }
    const { usd, why } = priceUsage(out.usage, price)
    return { costUsd: usd, costBasis: { priced: usd != null, key: price.key, asOf: price.asOf, why } }
  } catch (e) {
    return { costUsd: null, costBasis: { priced: false, why: `price table unreadable: ${e?.message ?? e}` } }
  }
}

function writeAgentResult(file, fields) {
  if (!file) return
  const out = {
    schema: AGENT_RESULT_SCHEMA, forge: VERSION,
    provider: null, model: null, status: "ERROR", reason: null, steps: 0, toolCalls: 0,
    elapsedMs: 0, usage: agentUsage(null, null), wrote: false,
    // A cost comes only from YOUR price table (prices.js); a cost forge
    // cannot know is null with the reason beside it, never a guess.
    costUsd: null, costBasis: null,
    error: null, exitCode: 1,
    ...fields,
  }
  if (out.costUsd == null) Object.assign(out, agentCost(out))
  // Written to a temp file and renamed into place. A result read by another
  // process at an arbitrary moment — Harbor downloads it the instant a
  // timeout fires, and v151 writes it throughout the run — must never be
  // caught half-written: rename is atomic, a partial JSON is not.
  const tmp = `${file}.${process.pid}.tmp`
  try {
    fs.mkdirSync(path.dirname(file), { recursive: true })
    fs.writeFileSync(tmp, JSON.stringify(out, null, 1) + "\n")
    fs.renameSync(tmp, file)
  } catch (e) {
    try { fs.rmSync(tmp, { force: true }) } catch { /* nothing to clean */ }
    console.error(`could not write --result-json ${file}: ${e?.message ?? e}`)
  }
}

/**
 * Why a headless run cannot reach its provider, or null. resolveProvider()
 * returns an object even when the key is empty, so "resolved" is not
 * "usable": without this check a missing key surfaced as a 401 from the real
 * provider, after the harness had already paid for a container.
 */
function headlessKeyProblem(config) {
  const rp = resolveProvider(config)
  if (!rp) return `headless: unknown provider "${flags.provider}" — see: alfa providers`
  const envKey = getCatalog(rp.name)?.envKey
  if (!rp.apiKey && envKey) return `headless: no API key for ${rp.name} — set ${envKey} in the environment or pass --key`
  return null
}

async function onboardIfMissing(config) {
  if (resolveProvider(config)) return config
  const { runOnboarding } = await loadOnboard()
  return await runOnboarding(config)
}

const cmd = (positional[0] || "").toLowerCase()

async function main() {
  const { config, ignored: ignoredConfig } = loadConfig(flags.config ? String(flags.config) : undefined)
  // v21.1: say so when a project's forge.config.json tried to widen a security
  // boundary or launch servers — never silently, never honoured
  for (const line of ignoredConfig || []) console.error(`\x1b[33m⚠ ${line}\x1b[0m`)

  // v87: --yolo = FULL CONTROL for this process — every guard off, no
  // permission pauses. tools.autoApprove already defaults ON; this flag is
  // the one-command way to force it (and unrestricted + assumeYes) anywhere.
  // v122 "yolowise": FORGE_YOLO is the ONE switch every layer reads (yolo.js),
  // so the flag now also takes the governor's tool veto, the pre-edit
  // critique's BLOCK, the capability-risk ceiling, the traversal scope grant
  // and the read-only worker's command allowlist — the five layers --yolo used
  // to leave running, which is why "I passed --yolo and it still refused".
  if (flags.yolo === true) {
    process.env.FORGE_YOLO = "1"
    process.env.FORGE_UNRESTRICTED = "1"
    process.env.FORGE_ASSUME_YES = "1"
    process.env.FORGE_AUTO_APPROVE = "1"
  }
  if (flags.safe === true || flags["no-yolo"] === true) {
    process.env.FORGE_YOLO = "0"
    process.env.FORGE_AUTO_APPROVE = "0"
  }

  if (flags.version || flags.v || cmd === "version") {
    console.log(`Alfa v${VERSION} (node ${process.version})`)
    return
  }
  if (cmd === "help" || flags.help || flags.h) { printHelp(); return }

  // A `forge queue` child claims its item before doing any work. If the item
  // was interrupted or restarted meanwhile, this process would be the SECOND
  // agent on it — it stops here (taskqueue.claimWorkerItem).
  if (process.env.FORGE_QUEUE_CLAIM && (cmd === "agent" || cmd === "run")) {
    const { claimWorkerItem } = await import("./taskqueue.js")
    const claim = claimWorkerItem()
    if (claim && !claim.ok) { err(claim.why); process.exit(3); return }
  }

  // V5: housekeeping, at most once a day — project state whose project
  // directory is gone (owner known, idle, no unfinished task). Only on the
  // commands that run work; never a reason to fail one.
  if (["", "chat", "agent", "ask", "resume"].includes(cmd)) {
    try { const { maybePruneProjects } = await import("./memory.js"); maybePruneProjects() } catch { /* best-effort */ }
  }

  // v20: --profile fast|balanced|deep|auto — persisted before chat starts
  if (typeof flags.profile === "string" && /^[a-z]+$/i.test(flags.profile)) {
    const valid = ["fast", "balanced", "deep", "auto"]
    if (valid.includes(flags.profile.toLowerCase())) {
      config.chat = { ...(config.chat || {}), profile: flags.profile.toLowerCase() }
      saveConfig(config)
    } else {
      err(`unknown profile "${flags.profile}" — use: ${valid.join(" | ")}`)
      process.exit(1)
      return
    }
  }

  // --think <level> for this run; --deep is the same as --think high. Set in
  // the environment so attempts and background workers run at the same level.
  if (flags.think !== undefined) {
    const { parseLevel, isDeepLevel, THINKING_LEVELS } = await import("./thinking.js")
    const level = parseLevel(flags.think)
    if (!level) {
      err(`unknown thinking level "${flags.think === true ? "" : String(flags.think).slice(0, 40)}" — use: ${THINKING_LEVELS.join(" | ")} | auto`)
      process.exit(2)
      return
    }
    process.env.FORGE_THINKING = level
    if (isDeepLevel(level)) flags.deep = true // routing and planning follow the level
  } else if (flags.deep === true) process.env.FORGE_THINKING = "high"

  switch (cmd) {
    case "": {
      let cfg = await onboardIfMissing(config)
      let p = needProvider(cfg)
      // v16 fix (audit A1): onboarding already ran above — if there is still no
      // usable provider, guide instead of running the wizard a second time.
      if (!p) { return }
      // v19 AutoPick: zero questions — best working model, straight into chat.
      // --pick brings back the v17 chooser.
      p = flags.pick ? await smartStart(cfg, p) : autoPick(cfg, p)
      const { runChat } = await loadChat()
      await runChat({ config: cfg, provider: p, oneShot: null, deep: flags.deep === true ? true : undefined })
      return
    }
    case "onboard": {
      const { runOnboarding } = await loadOnboard()
      await runOnboarding(config)
      return
    }
    case "chat": {
      const cfg = await onboardIfMissing(config)
      let p = needProvider(cfg)
      if (!p) return // v20 fix: wizard aborted — smartStart(null) used to crash
      const msg = flags.m ?? flags.message ?? (positional[1] ? positional.slice(1).join(" ") : null)
      const resume = flags.continue === true || flags.resume === true ? lastSessionFile() : (typeof flags.resume === "string" ? findSession(flags.resume) : null)
      if (typeof flags.resume === "string" && !resume) { err(`no session matches "${flags.resume}" — try: alfa sessions`); process.exit(1); return }
      const bound = await bindInvocationSource(msg || "")
      if (!bound.ok) { err(sourceFailureText(bound)); process.exit(1); return }
      // v19: interactive chat without a message uses AutoPick too (--pick = chooser)
      if (!msg && !resume) p = flags.pick && process.stdin.isTTY ? await smartStart(cfg, p) : autoPick(cfg, p)
      const { runChat } = await loadChat()
      await runChat({ config: cfg, provider: p, oneShot: msg, resumeFile: resume, deep: flags.deep === true ? true : undefined, fresh: flags.new === true })
      return
    }
    case "replay": {
      // v97 §56/§88: replay a run/task from the RECORDED ledgers (run journal,
      // events ledger, task record) — goal → state → action → decision →
      // evidence → result. Read-only; required for debugging Forge itself.
      const { resolveReplayTarget, buildReplay, formatReplay } = await import("./replay.js")
      const { listRuns } = await import("./runlog.js")
      const target = resolveReplayTarget(positional[1], { cwd: process.cwd(), last: flags.last === true })
      if (!target) {
        const runs = listRuns({ cwd: process.cwd(), max: 5 })
        if (!runs.length) { info("no runs yet in this directory — run `alfa agent \"<task>\"` first"); return }
        err(`no run/task matches "${positional[1] ?? ""}" — recent runs:`)
        for (const r of runs) console.log(dim(`  ${r.runId}  ${String(r.task ?? "").slice(0, 60)} (${r.status})`))
        process.exit(1)
        return
      }
      const r = buildReplay({ runId: target.runId ?? null, taskId: target.taskId ?? null, cwd: process.cwd() })
      if (JSON_OUT) { emitJson(r); return }
      if (!r.timeline.length) { info(`nothing recorded for ${target.runId ? `run ${target.runId}` : `task ${target.taskId}`}`); return }
      console.log(formatReplay(r))
      return
    }
    case "source": {
      // v97 §4: inspect/record the resolved source — read-only unless a path
      // to an archive/URL is given (then it materializes into ~/.forge/sources).
      const input = positional[1] ?? null
      const { resolveSource, readSourceRecord, activateSource, formatSource } = await import("./sourceresolve.js")
      if (!input) {
        const rec = readSourceRecord(process.cwd())
        if (!rec) { info("no source record for this directory yet — it is created on the first run with --source, or by `alfa source <path|zip|url>`"); return }
        if (JSON_OUT) { console.log(JSON.stringify(rec, null, 2)); return }
        ok(`source record for ${process.cwd()}`)
        console.log(dim(`  type: ${rec.sourceType} • authority: ${rec.authority}`))
        if (rec.origin) console.log(dim(`  origin: ${rec.origin}`))
        if (rec.localPath) console.log(dim(`  local: ${rec.localPath}`))
        if (rec.archivePath) console.log(dim(`  archive: ${rec.archivePath}`))
        if (rec.reason) console.log(dim(`  why: ${rec.reason}`))
        if (rec.conflict) console.log(dim(`  conflict: ${rec.conflict.candidates.join(" vs ")} → winner ${rec.conflict.winner} (${rec.conflict.why})`))
        return
      }
      const r = await activateSource(input, { cwd: process.cwd() })
      if (!r.ok) { err(`source resolution failed: ${r.error}`); process.exit(1); return }
      if (JSON_OUT) { console.log(JSON.stringify({ ok: true, resolution: { ...r.resolution, extract: undefined }, localPath: r.localPath, record: r.record }, null, 2)); return }
      ok(`resolved source: ${r.resolution.sourceType}`)
      console.log(dim(formatSource(r.resolution)))
      if (r.localPath) console.log(dim(`  local project: ${r.localPath}`))
      return
    }
    case "cognition": {
      const { createCognition, loadCognition, cognitionPath } = await import("./cognition.js")
      const sub = (positional[1] || "show").toLowerCase()
      const obj = positional.slice(sub === "show" || sub === "status" || sub === "path" ? 2 : 1).join(" ")
      if (sub === "path") {
        console.log(cognitionPath(process.cwd()))
        return
      }
      const existing = loadCognition(process.cwd())
      const cog = obj ? createCognition({ cwd: process.cwd(), objective: obj }) : (existing || createCognition({ cwd: process.cwd() }))
      if (obj) cog.persist()
      const snap = cog.snapshot()
      if (JSON_OUT) { emitJson({ brief: cog.brief(), contract: snap.contract, user: snap.user, lastAction: snap.lastAction, events: snap.events }); return }
      const b = cog.brief()
      ok(`cognition v${snap.cognitionVersion}  schema ${snap.stateSchema}`)
      console.log(dim(`  klass: ${b.klass || "—"} • authority: ${b.authority || "—"} • intent hypotheses: ${b.intentHypotheses}`))
      if (b.intent) console.log(dim(`  intent v1: ${b.intent}`))
      if (b.lastAction) console.log(dim(`  governor: ${b.lastAction}${b.enforce ? " [enforced]" : ""}${b.halt ? " [halt]" : ""}`))
      const u = snap.user?.understanding
      if (u?.intentHypotheses?.length) {
        console.log(dim("  competing interpretations:"))
        for (const h of u.intentHypotheses) console.log(dim(`    ${h.id} ${h.confidence.toFixed(2)}  ${h.meaning}`))
      }
      if (u?.ambiguities?.length) console.log(dim(`  ambiguities: ${u.ambiguities.join("; ")}`))
      const cl = snap.contract?.closure
      if (cl) console.log(dim(`  closure: ${cl.ok ? "closable" : "open"}  verify=${cl.verification}`))
      const gov = cog.next({ steps: 0, writes: 0, unverified: [], inspected: false, hasPlan: false })
      const auth = cog.enforce(gov)
      console.log(dim(`  next: ${gov.action} — ${gov.why}`))
      console.log(dim(`  authority: enforce=${auth.enforce} halt=${auth.halt} hideWrites=${auth.hideWrites}`))
      if (b.drift) console.log(dim(`  last drift: ${b.drift}`))
      try {
        const self = cog.self?.snapshot?.() || {}
        console.log(dim(`  self: calibrated=${!!self.calibrated} n=${self.samples ?? 0}${self.note ? ` (${self.note})` : ""}`))
        if (self.weaknesses?.length) console.log(dim(`  self fails: ${self.weaknesses[0]}`))
      } catch { /* self-model is a view */ }
      try {
        const { filesMentionedIn } = await import("./prediction.js")
        const mentioned = filesMentionedIn(obj || b.intent || "")
        if (mentioned.length) console.log(dim(`  predicted files (from intent): ${mentioned.slice(0, 6).join(", ")}`))
      } catch { /* prediction view */ }
      console.log(dim(`  store: ${cognitionPath(process.cwd())}`))
      return
    }
    case "resume": {
      // v20: forge resume [n|id] — restore a session (messages + cwd + usage)
      const cfg = await onboardIfMissing(config)
      const p = needProvider(cfg)
      if (!p) return
      const ref = positional[1]
      const file = ref ? findSession(ref) : lastSessionFile()
      if (!file) { err(ref ? `no session matches "${ref}" — try: alfa sessions` : "no saved sessions yet"); process.exit(1); return }
      const { runChat } = await loadChat()
      await runChat({ config: cfg, provider: p, resumeFile: file, deep: flags.deep === true ? true : undefined })
      return
    }
    case "ask": {
      const cfg = await onboardIfMissing(config)
      const p = needProvider(cfg)
      if (!p) return // v20 fix: null-provider crash guard (wizard aborted)
      let msg = flags.m ?? flags.message ?? positional.slice(1).join(" ")
      if (!msg && !process.stdin.isTTY) {
        // echo "question" | forge ask
        const raw = fs.readFileSync(0, "utf8").trim()
        if (raw) msg = raw
      }
      if (!msg) { err('usage: alfa ask "question"   (or: echo question | alfa ask)'); process.exit(1); return }
      const bound = await bindInvocationSource(msg)
      if (!bound.ok) { err(sourceFailureText(bound)); process.exit(1); return }
      const { runChat } = await loadChat()
      await runChat({ config: cfg, provider: p, oneShot: msg, deep: flags.deep === true ? true : undefined })
      return
    }
    case "supervise": {
      // The supervisor is deliberately outside the Forge child. SIGKILL cannot
      // be handled by Forge, so recovery must be owned by this parent process.
      const childArgs = positional.slice(1)
      if (!childArgs.length) {
        err('usage: alfa supervise agent "<task>" [--deep]  (or: alfa supervise -- agent "<task>")')
        process.exit(1)
        return
      }
      const { supervise } = await import("./supervisor.js")
      const result = await supervise(childArgs, { cwd: process.cwd() })
      if (JSON_OUT) { emitJson(result); return }
      if (result.ok) {
        if (result.restarts) console.log(dim(`supervisor: Alfa recovered after ${result.restarts} restart(s)`))
        return
      }
      err(`supervisor: Alfa stopped after ${result.restarts} restart(s) — last=${result.reason}`)
      process.exit(1)
      return
    }
    case "agent": {
      // v149: the contract a benchmark harness (Terminal-Bench via Harbor)
      // drives forge by. Headless never prompts and never onboards — a wizard
      // waiting on a stdin that is /dev/null is a hang the harness can only
      // time out, and a timeout scores as the agent failing the task.
      const headless = flags.headless === true
      const resultFile = typeof flags["result-json"] === "string" ? path.resolve(String(flags["result-json"])) : null
      const tStart = Date.now()
      if (flags["max-steps"] !== undefined) {
        const n = Number(flags["max-steps"])
        if (!Number.isInteger(n) || n < 1 || n > AGENT_BUDGETS.maxStepsHardCap) {
          err(`--max-steps must be an integer from 1 to ${AGENT_BUDGETS.maxStepsHardCap}`)
          writeAgentResult(resultFile, { status: "ERROR", error: "invalid --max-steps", exitCode: 2, elapsedMs: 0 })
          process.exit(2); return
        }
        config.agent = { ...(config.agent ?? {}), maxSteps: n }
      }
      // v154: a harness hands this run its MCP servers. Read now, relative to
      // where forge was invoked (before --cwd moves it), so a bad file stops
      // the run before anything else happens; merged into the run's config
      // below, after onboarding, so no save can write them to the user's.
      let runMcp = null
      if (flags["mcp-config"] !== undefined) {
        // V5: several files are merged, in order. The same server name in two
        // files is refused — which one was meant is not forge's to guess.
        const given = Array.isArray(flags["mcp-config"]) ? flags["mcp-config"] : [flags["mcp-config"]]
        runMcp = { servers: {}, skipped: [] }
        const from = {}
        for (const g of given) {
          const file = typeof g === "string" ? path.resolve(String(g)) : null
          try {
            if (!file) throw new Error("needs a file")
            const { parseRunMcpConfig } = await import("./mcp.js")
            const one = parseRunMcpConfig(fs.readFileSync(file, "utf8"))
            for (const [name, spec] of Object.entries(one.servers)) {
              if (from[name]) throw new Error(`server "${name}" is also defined in ${from[name]} — rename one of them`)
              from[name] = file
              runMcp.servers[name] = spec
            }
            runMcp.skipped.push(...one.skipped)
          } catch (e) {
            const why = `--mcp-config ${file ?? ""}: ${String(e?.code === "ENOENT" ? "no such file" : e?.message ?? e)}`.replace(/ +:/, ":")
            err(why)
            writeAgentResult(resultFile, { status: "ERROR", error: why, exitCode: 2, elapsedMs: Date.now() - tStart })
            process.exit(2); return
          }
        }
        for (const s of runMcp.skipped) warn(`--mcp-config: server "${s.name}" skipped — ${s.reason}`)
      }
      if (headless) {
        // Explicit, never inferred. Without --provider, resolution takes the
        // first catalog entry whose key happens to be in the environment — and
        // measured, in a container that carried a GITHUB_TOKEN (every CI job
        // does) that was github-models: the run went to a model nobody asked
        // for, and a benchmark would have filed the score under it.
        const missing = [typeof flags.provider === "string" ? null : "--provider", typeof flags.model === "string" ? null : "--model"].filter(Boolean)
        const why = missing.length
          ? `headless: ${missing.join(" and ")} required — a harness run must name the model it is scoring, never inherit one from whatever key is in the environment`
          : headlessKeyProblem(config)
        if (why) {
          err(why)
          writeAgentResult(resultFile, { status: "ERROR", error: why, exitCode: 2, elapsedMs: Date.now() - tStart })
          process.exit(2); return
        }
      }
      let cfg = headless ? config : await onboardIfMissing(config)
      const p = needProvider(cfg)
      if (!p) return // v20 fix: null-provider crash guard (wizard aborted)
      if (runMcp) {
        const { withRunMcpServers } = await import("./mcp.js")
        cfg = withRunMcpServers(cfg, runMcp.servers)
      }
      const task = positional.slice(1).join(" ") || (typeof flags.task === "string" ? flags.task : "") || (typeof flags.plan === "string" ? flags.plan : "")
      if (!task) {
        err('usage: alfa agent "<task>"   (or: alfa agent --plan "<task>")')
        writeAgentResult(resultFile, { status: "ERROR", error: "no task given", exitCode: 1, elapsedMs: 0, provider: p.name, model: p.model })
        process.exit(1); return
      }
      if (headless && flags.plan !== undefined) {
        // Plan mode ends by asking whether to execute; headless cannot answer,
        // and a harness asked for the task done, not planned.
        err("headless: --plan needs a person to approve the plan — run without --plan")
        writeAgentResult(resultFile, { status: "ERROR", error: "--plan is not headless", exitCode: 2, elapsedMs: 0, provider: p.name, model: p.model })
        process.exit(2); return
      }
      const invokedFrom = process.cwd()
      if (flags.cwd) process.chdir(path.resolve(String(flags.cwd)))
      const sourceBound = await bindInvocationSource(task)
      if (!sourceBound.ok) {
        const why = sourceFailureText(sourceBound)
        err(why)
        writeAgentResult(resultFile, { status: "ERROR", error: why, exitCode: 1, elapsedMs: Date.now() - tStart, provider: p.name, model: p.model })
        process.exit(1); return
      }
      const planMode = flags.plan !== undefined
      // --tries N: N attempts, each a real `forge agent` in its own worktree;
      // the check decides which one lands in your checkout (tries.js).
      // FORGE_TRIES_CHILD is an attempt itself, which never starts tries.
      {
        const { parseTries } = await import("./tries.js")
        const triesOpt = parseTries(flags.tries ?? cfg.agent?.tries)
        if (triesOpt.error) {
          err(triesOpt.error)
          writeAgentResult(resultFile, { status: "ERROR", error: triesOpt.error, exitCode: 2, elapsedMs: 0, provider: p.name, model: p.model })
          process.exit(2); return
        }
        if (triesOpt.n > 1 && process.env.FORGE_TRIES_CHILD !== "1") {
          const stop = (why) => { err(why); writeAgentResult(resultFile, { status: "ERROR", error: why, exitCode: 2, elapsedMs: Date.now() - tStart, provider: p.name, model: p.model }); process.exit(2) }
          if (planMode) return stop("--tries runs the task several times and --plan only plans it — use one or the other")
          const atOnce = flags.parallel !== undefined ? Number(flags.parallel) : 1
          if (!Number.isInteger(atOnce) || atOnce < 1 || atOnce > triesOpt.n) return stop(`--parallel must be a whole number from 1 to ${triesOpt.n} (the number of tries)`)
          if (flags.check !== undefined && (typeof flags.check !== "string" || !flags.check.trim())) return stop('--check needs a command, e.g. --check "npm test"')
          // each attempt runs on the model this one would: the same config and
          // data folder, plus exactly the model flags you gave
          const pass = []
          if (typeof flags.provider === "string") pass.push("--provider", flags.provider)
          if (typeof flags.model === "string") pass.push("--model", flags.model)
          if (flags["max-steps"] !== undefined) pass.push("--max-steps", String(flags["max-steps"]))
          if (flags.think !== undefined) pass.push("--think", String(flags.think))
          for (const b of ["deep", "single", "auto", "headless"]) if (flags[b] === true) pass.push(`--${b}`)
          for (const m of [].concat(flags["mcp-config"] ?? [])) if (typeof m === "string") pass.push("--mcp-config", path.resolve(invokedFrom, m))
          const { runTries, formatTries, spawnAttempt, attemptPassed } = await import("./tries.js")
          const { detectTestCommand } = await import("./router.js")
          console.log(dim(`alfa agent — ${bold(task)}`))
          console.log(dim(`cwd: ${process.cwd()} • provider: ${p.name}/${p.model} • ${triesOpt.n} tries${atOnce > 1 ? `, ${atOnce} at a time` : ", one at a time until one passes"}`))
          if (sourceBound.canonical) console.log(dim(`  repository: ${sourceBound.canonical}${sourceBound.branch ? ` @ ${sourceBound.branch}` : ""}${sourceBound.head ? ` • ${String(sourceBound.head).slice(0, 12)}` : ""}`))
          const ac = new AbortController()
          const onInt = () => ac.abort()
          process.once("SIGINT", onInt)
          const r = await runTries({
            cwd: process.cwd(), task, tries: triesOpt.n, parallel: atOnce,
            check: typeof flags.check === "string" ? flags.check : (typeof cfg.agent?.triesCheck === "string" ? cfg.agent.triesCheck : null),
            keep: flags["keep-tries"] === true, dataDir: DEFAULT_DIR, signal: ac.signal,
            detectCheck: (c) => detectTestCommand(c),
            runAttempt: ({ cwd, resultFile: rf, logFile }) => spawnAttempt({ forgeEntry: process.argv[1], task, args: pass, cwd, resultFile: rf, logFile, signal: ac.signal }),
            onProgress: (ev) => {
              if (ev.type === "baseline-end" && !ev.usable) console.log(dim(`  · the check already passes before any attempt — it cannot tell attempts apart`))
              else if (ev.type === "attempt-start") console.log(dim(`  · attempt ${ev.n}/${ev.tries} running…`))
              else if (ev.type === "attempt-end") console.log(`  ${ev.passed ? green("✓") : yellow("✗")} attempt ${ev.n}: ${ev.attempt.error ? ev.attempt.error : `agent ${ev.attempt.agent?.status ?? "?"}${ev.attempt.check ? ` • check ${ev.attempt.check.ok ? "passed" : "failed"}` : ""}`}`)
            },
          })
          process.removeListener("SIGINT", onInt)
          if (!r.ok) return stop(r.reason)
          const s = r.summary
          console.log()
          console.log(formatTries(s))
          const won = s.winner != null && s.applied?.ok !== false
          const sum = (f) => s.attempts.reduce((t, a) => t + (Number(a.agent?.[f]) || 0), 0)
          const costs = s.attempts.map((a) => a.agent?.costUsd)
          const priced = costs.length > 0 && costs.every((c) => typeof c === "number")
          writeAgentResult(resultFile, {
            provider: p.name, model: p.model,
            status: won ? (s.verified ? "COMPLETED" : "COMPLETED_UNVERIFIED") : "INCOMPLETE",
            reason: won ? null : (s.winner != null ? `attempt ${s.winner} passed but ${s.applied?.held ? "was not" : "could not be"} applied: ${s.applied?.reason}` : "no attempt passed"),
            steps: sum("steps"), toolCalls: sum("toolCalls"), elapsedMs: Date.now() - tStart,
            wrote: Boolean(s.applied?.applied),
            costUsd: priced ? costs.reduce((a, b) => a + b, 0) : null,
            costBasis: priced ? { priced: true, why: "sum of every attempt" } : { priced: false, why: "not every attempt could be priced" },
            tries: { count: s.tries, run: s.attempts.length, winner: s.winner, check: s.check, checkUsable: s.checkUsable, passed: s.attempts.filter((a) => attemptPassed(a, { checkUsable: s.checkUsable })).map((a) => a.n), summary: path.join(s.store, "summary.json") },
            error: null, exitCode: won ? 0 : 1,
          })
          process.exitCode = won ? 0 : 1
          return
        }
      }
      // ALFA orchestrator-by-default: one rule decides single loop vs
      // orchestrator (runmode.js). Explicit flags/env/config still win.
      const { chooseRunMode } = await import("./runmode.js")
      const runMode = chooseRunMode({ task, config: cfg, flags, env: process.env, planOnly: planMode, headless })
      console.log(dim(`alfa agent — ${bold(task)}${flags.deep === true ? "  " + green("DEEP") : ""}`))
      console.log(dim(`cwd: ${process.cwd()} • provider: ${p.name}/${p.model} • maxSteps: ${cfg.agent?.maxSteps ?? AGENT_BUDGETS.maxSteps}${planMode ? " • PLAN MODE (read-only)" : ""}`))
      if (sourceBound.canonical) console.log(dim(`  repository: ${sourceBound.canonical}${sourceBound.branch ? ` @ ${sourceBound.branch}` : ""}${sourceBound.head ? ` • ${String(sourceBound.head).slice(0, 12)}` : ""}`))
      if (!planMode) console.log(dim(`mode: ${runMode.mode === "meta" ? cyan("orchestrator") : "single loop"} — ${runMode.why}`))
      // v103 §2: said BEFORE the work, not after it. Running from forge's own
      // checkout on a task that never mentions forge is the case where the
      // agent would otherwise build the user's project inside forge itself.
      try {
        const { resolveWorkspace } = await import("./workspace.js")
        const ws = resolveWorkspace({ cwd: process.cwd(), task })
        if (ws.conflict) {
          warn(`this directory is Alfa's OWN source tree — "${task.slice(0, 48)}${task.length > 48 ? "…" : ""}" does not look like a task about Alfa`)
          console.log(dim(`  if the project lives elsewhere, stop and re-run there (or pass ${cyan("--cwd <dir>")}); new files created here will be flagged`))
        } else if (ws.targetIsForge && ws.selfTargeted) {
          console.log(dim(`  working on Alfa itself — edits here change the agent's own code`))
        }
      } catch { /* the warning is additive; never block a run on it */ }
      console.log()
      const t0 = Date.now()
      // v20.4: in a terminal the run is rendered from UI state (live dock,
      // honest Ctrl+C); piped runs keep the classic line printer verbatim.
      const { createAgentConsole } = await loadAgentView()
      const { runAgent } = await loadAgent()
      const con = await createAgentConsole({ provider: p.name, model: p.model, cwd: process.cwd(), planOnly: planMode })
      // The last usage event carries the cache split runAgent's return value
      // does not; the result file reports what the run actually cost.
      let lastUsage = null
      // v151: the live count, for the result file written WHILE the run is
      // going. Measured through Harbor at v150: a task that hit its agent
      // timeout after 21 steps was reported with no tokens and no metadata —
      // Harbor cancels the exec from outside and reads the logs; forge never
      // got a signal, and the result file it only wrote at the end did not
      // exist yet. So the file is kept current from the first step.
      let liveSteps = 0, liveTools = 0
      // the model that RUNS: the header above names the one the run starts
      // on; a routing switch or a failover moves it, and the result says so
      let liveModel = null
      const resultOf = (r, extra = {}) => ({
        provider: liveModel ? liveModel.slice(0, liveModel.indexOf("/")) : p.name,
        model: liveModel ? liveModel.slice(liveModel.indexOf("/") + 1) : p.model,
        status: r?.taskStatus ?? r?.status ?? "COMPLETED",
        reason: r?.reason ?? null,
        steps: r?.steps ?? liveSteps,
        toolCalls: r?.toolCallsTotal ?? r?.toolLog?.length ?? liveTools,
        elapsedMs: Date.now() - tStart,
        usage: agentUsage(lastUsage, r?.usage),
        wrote: Boolean(r?.wrote),
        ...extra,
      })
      // RUNNING: the run had not ended when this was written. If it is the
      // last thing on disk, the run was cut off — by a timeout, a kill, a
      // container going away — and these are the numbers it had reached.
      let finalWritten = false
      const checkpoint = () => { if (!finalWritten) writeAgentResult(resultFile, resultOf(null, { status: "RUNNING", error: null, exitCode: null })) }
      const onRunEvent = (ev) => {
        if (ev?.type === "usage") { lastUsage = ev; checkpoint() }
        else if (ev?.type === "step") liveSteps = Math.max(liveSteps, Number(ev.step) || 0)
        else if (ev?.type === "tool_result") { liveTools += 1; checkpoint() }
        else if (!ev?.sub && (ev?.type === "JOINT_ROUTE" || ev?.type === "failover" || (ev?.type === "MODEL_SELECTED" && ev.switched !== false))) {
          const to = ev.type === "MODEL_SELECTED" && ev.provider && ev.model ? `${ev.provider}/${ev.model}` : String(ev.to ?? "")
          if (to.indexOf("/") > 0) liveModel = to
        }
        con.onEvent(ev)
      }
      // A signal CAN be answered, and a harness that sends one before killing
      // (GNU timeout, a CI cancel, `docker stop` on PID 1) should get a final
      // ABORTED record rather than a RUNNING one. SIGINT only headless: in a
      // terminal, Ctrl+C belongs to the console, whose abort already lands in
      // the ABORTED branch below.
      //
      // Audit 2026-10 (E1): trapped with or without --result-json. A signal's
      // default action ends node without running its exit hooks, and the
      // command in flight lives in its own process group — it survived forge.
      // So: abort the run first (the same abort Ctrl+C sends, which kills the
      // command), then exit by hand so tools.js's exit hook reaches anything
      // left. SIGINT too whenever there is no terminal console to own it.
      const SIGNALS = { SIGHUP: 1, SIGINT: 2, SIGTERM: 15 }
      const onSignal = (sig) => {
        const code = 128 + SIGNALS[sig]
        try { con.abort?.() } catch { /* exiting regardless */ }
        if (!finalWritten) {
          finalWritten = true
          writeAgentResult(resultFile, resultOf(null, { status: "ABORTED", reason: `signal ${sig}`, error: null, exitCode: code }))
        }
        process.exit(code)
      }
      const trapped = !con.tty || headless ? ["SIGTERM", "SIGHUP", "SIGINT"] : ["SIGTERM", "SIGHUP"]
      for (const sig of trapped) process.once(sig, onSignal)
      const finalResult = (fields) => {
        finalWritten = true
        for (const sig of trapped) process.removeListener(sig, onSignal)
        writeAgentResult(resultFile, fields)
      }
      if (planMode) {
        // v16 plan mode: read-only planning pass first, then optional execution
        let res
        try { res = await runAgent({ config: cfg, provider: p, task, onEvent: onRunEvent, planOnly: true, deep: flags.deep === true ? true : undefined, signal: con.signal }) }
        catch (e) { con.stop(); throw e }
        // v20.2 P1-9: persist the plan so it can be reviewed and executed later
        const saved = savePlan(task, res.text, process.cwd())
        // V5: the plan also gets its durable checklist state (DRAFT until applied)
        if (saved.ok) { try { recordPlan({ slug: saved.slug, objective: task, text: res.text, cwd: process.cwd() }) } catch { /* the plan text is saved either way */ } }
        if (con.tty) con.finish(res, { elapsedMs: Date.now() - t0, planOnly: true, savedPlan: saved.ok ? `${path.relative(process.cwd(), saved.file)}  (alfa plan apply ${saved.slug} to execute later)` : null })
        else {
          console.log()
          console.log(bold(cyan("── plan " + "─".repeat(54))))
          console.log(renderMarkdown(res.text))
          console.log(dim(`  ${res.steps} steps • ${res.toolLog.length} tool calls • ${((Date.now() - t0) / 1000).toFixed(1)}s`))
          if (saved.ok) console.log(dim(`  saved → ${path.relative(process.cwd(), saved.file)}  (${cyan("alfa plan apply " + saved.slug)} to execute later)`))
        }
        // v151: a plan that stops here ends the run — the progressive result
        // file must not be left saying RUNNING about a run that exited cleanly.
        const planOnlyResult = () => finalResult(resultOf(res, { status: "PLAN_ONLY", error: null, exitCode: 0 }))
        if (!process.stdin.isTTY) {
          warn("plan mode: non-interactive — not executing (re-run without --plan to execute)")
          planOnlyResult()
          con.stop()
          return
        }
        const a = String((await con.ask(bold("execute this plan now? [y/N] "))) ?? "").trim().toLowerCase()
        if (a !== "y" && a !== "yes") { planOnlyResult(); con.stop(); warn("plan not executed"); return }
        if (!con.tty) console.log()
      }
      let res
      // Phase 4: ONE entry point (runtask.js) runs the mode chosen above —
      // the single loop, or the full controller lifecycle through the ∞ Core
      // (segments, DAG, model chain, workers, verification ledger, repair,
      // recovery) — and returns one result shape for the printers below.
      const { runTask, exitCodeOf } = await import("./runtask.js")
      try {
        const { createForgeCore } = runMode.mode === "meta" ? await import("./core.js") : {}
        res = (await runTask({ task, config: cfg, provider: p, runAgent, createForgeCore, mode: runMode.mode, onEvent: onRunEvent, signal: con.signal, deep: flags.deep === true ? true : undefined })).res
      }
      catch (e) {
        // the user's Ctrl+C wins: an error that surfaces after the abort (a
        // provider failure rethrown out of its retry backoff) is still ABORTED
        const aborted = e?.name === "AbortError" || con.signal?.aborted === true
        // Audit 2026-10 (E3): what the run did before it stopped (files
        // written, tool calls, tokens) rides on the error — a crash after a
        // write must still report the write, and how to undo it.
        const part = e?.result ?? e?.partial ?? null
        finalResult(resultOf(part, { status: aborted ? "ABORTED" : "ERROR", error: String(e?.message ?? e).slice(0, 2000), exitCode: aborted ? 130 : 1 }))
        if (con.tty) { con.finish(null, aborted ? { aborted: true } : { error: e?.message ?? String(e) }); con.stop(); process.exit(aborted ? 130 : 1) }
        if (part?.wrote && part?.runId) console.log(dim(`  undo this whole run: ${cyan("alfa undo --run")}`))
        throw e
      }
      // Written before the human summary: a harness that kills the process
      // the moment it is done reading stdout still gets the file. Exit 0 means
      // the run reached an end — COMPLETED or INCOMPLETE alike. Whether the
      // task was actually solved is the verifier's call, never the agent's.
      // Audit 2026-10 (E2): …except a controller run that ended FAILED (1) —
      // its exception had been turned into a return value, so a run that
      // never got past its provider error exited 0. The code comes from the
      // canonical status (runtask.exitCodeOf); the single loop keeps its codes.
      const runExit = exitCodeOf(res)
      finalResult(resultOf(res, { error: res?.error ?? null, exitCode: runExit }))
      if (runExit !== 0) process.exitCode = runExit
      if (con.tty) { con.finish(res, { elapsedMs: Date.now() - t0 }); con.stop() }
      else if (res.taskStatus) {
        // meta-controller autonomous run: segment-based summary
        console.log()
        console.log(bold(green("── result " + "─".repeat(50))))
        console.log(renderMarkdown(res.text))
        console.log(dim(`  ${res.steps} segment(s) • ${res.toolCallsTotal ?? 0} tool calls${res.repairs ? ` • ${res.repairs} repair(s)` : ""} • ${((Date.now() - t0) / 1000).toFixed(1)}s • ${res.taskStatus}`))
        if (res.error) console.log(yellow(`  error: ${String(res.error).slice(0, 300)}`))
        if (res.verification && res.wrote) console.log(dim(`  verification: ${res.verification.ok ? green("passed") : yellow(res.verification.reason)}`))
        if (res.wrote && res.runId) console.log(dim(`  undo this whole run: ${cyan("alfa undo --run")}`))
      }
      else {
        console.log()
        console.log(bold(res.status === "INCOMPLETE" ? yellow("── result (INCOMPLETE) " + "─".repeat(37)) : green("── result " + "─".repeat(50))))
        console.log(renderMarkdown(res.text))
        console.log(dim(`  ${res.steps} steps • ${res.toolLog.length} tool calls • ${((Date.now() - t0) / 1000).toFixed(1)}s`))
        // v93 gap fix: the one-shot fast path reports the honest completion
        // status from the ONE completion contract — budget exhaustion is
        // INCOMPLETE, checkpointed and resumable, never "completed".
        if (res.status && res.status !== "COMPLETED") console.log(yellow(`  status: ${res.status}${res.reason ? ` (${res.reason})` : ""}${res.resume ? ` — checkpoint ${res.resume.checkpointId} saved; the task can resume` : ""}`))
        // v101 P4: a change nobody checked is the shape a false completion
        // takes. Say it on the run that produced it, not in a log.
        if (res.verification?.unverified?.length) {
          // v140: these are the files the user most wants to OPEN, so they
          // are the obvious first hyperlink. fileLink returns the plain label
          // whenever the terminal cannot do OSC 8, so nothing is lost.
          const { fileLink } = await loadOsc()
          const names = res.verification.unverified.slice(0, 3)
            .map((f) => fileLink(path.resolve(f), path.relative(process.cwd(), f) || f))
            .join(", ")
          console.log(yellow(`  unverified: ${res.verification.unverified.length} changed file(s) — no passing test/build check covers them — ${names}${res.verification.unverified.length > 3 ? ` (+${res.verification.unverified.length - 3} more)` : ""}`) + dim("  (the per-edit ✓ above is syntax, not a test)"))
        } else if (res.verification?.checksPassing) console.log(dim(`  verified: ${res.verification.checksPassing} passing check(s) cover ${res.verification.wrote.length} changed file(s)`))
        else if (res.verification?.checksRun) console.log(yellow(`  checks ran but none passed (${res.verification.checksRun})`))
        if (res.verification?.latestCheckFailed) console.log(yellow(`  latest check failed: ${res.verification.latestCheckFailed.command} (exit ${res.verification.latestCheckFailed.exitCode ?? "?"})`))
        // Alpha Final: implemented ≠ tested ≠ verified ≠ accepted ≠ complete
        if (res.understanding?.completion?.level && res.understanding.completion.level !== "NOT_STARTED") console.log(dim(`  completion: ${res.understanding.completion.level} — ${res.understanding.completion.why}`))
        // v102: the adversarial review now runs on this path too. Blockers are
        // shown loudly; findings are advisory and stay on one line.
        if (res.review?.required) {
          const ids = (l) => l.map((x) => x.id).join(", ")
          if (res.review.blockers?.length) console.log(red(`  review: BLOCKED — ${ids(res.review.blockers)}`) + dim(`  ${res.review.blockers[0].detail}`))
          if (res.review.findings?.length) console.log(yellow(`  review: ${res.review.findings.length} finding(s) — ${ids(res.review.findings)}`) + dim(`  ${res.review.findings[0].detail}`))
          if (res.review.escalated) console.log(dim(`  (reviewed because the change set was wide — ${res.review.files.length} file(s) — not because the task text said so)`))
          if (!res.review.blockers?.length && !res.review.findings?.length) console.log(dim(`  review: clean (${res.review.checks.length} checks)`))
        }
        if (res.wrote && res.runId) console.log(dim(`  undo this whole run: ${cyan("alfa undo --run")}`))
      }
      if (!headless) await notifyIfUnattended(res, t0, task)
      debugRunSummary(res)
      return
    }
    case "undo": {
      // v16: restore the newest checkpoint recorded for this directory.
      // v20.2: --run restores the whole last agent run atomically.
      const { restoreLast, restoreRun, listCheckpoints } = await import("./checkpoint.js")
      if (flags.run !== undefined) {
        let runId = typeof flags.run === "string" ? flags.run : null
        if (runId) {
          // v20.4: accept the short RUN-XXXX id shown in the UI
          const { resolveRunId } = await import("./runlog.js")
          const full = resolveRunId(process.cwd(), runId)
          if (!full) { err(`unknown run "${runId}" — Alfa checkpoints or /tasks list the ids`); process.exit(1); return }
          runId = full
        }
        const r = restoreRun(process.cwd(), runId)
        if (r) {
          ok(`restored ${r.files} file(s) across ${r.checkpoints} checkpoint(s) from run ${r.runId}`)
          for (const n of r.notes ?? []) console.log(dim(`  · ${n}`))
          // v20.4: the run journal (/tasks) should reflect the rollback
          try { const { markRun } = await import("./runlog.js"); markRun(r.runId, "undone", { note: "rolled back with alfa undo --run" }) } catch {}
        } else {
          warn(runId ? `no restorable checkpoints for run ${runId}` : "no restorable agent-run checkpoints for this directory")
        }
        return
      }
      const r = restoreLast(process.cwd())
      if (r) {
        ok(`restored ${r.files} file(s) from checkpoint ${r.id}`)
        for (const n of r.notes ?? []) console.log(dim(`  · ${n}`))
      } else {
        // v115: a boundary checkpoint holds no file content — it is a resume
        // marker for an INCOMPLETE run. Counting those as "restorable but
        // consumed" told the user undo had eaten snapshots that never existed.
        const all = listCheckpoints(process.cwd(), 99)
        const markers = all.filter((c) => !c.files?.length).length
        const snapshots = all.length - markers
        if (snapshots) warn(`no restorable checkpoint (all ${snapshots} consumed or from other directories)`)
        else if (markers) warn(`no file snapshots left to undo — ${markers} resume checkpoint(s) hold no file content (see: alfa tasks)`)
        else warn("no checkpoints yet — files are snapshotted automatically before every write/edit/patch")
      }
      return
    }
    case "run": {
      // Phase 7 — repo to pull request: clone (or fetch) the GitHub repo, work
      // on a fresh branch, run the task on the controller, deliver through
      // gitship. --pr pushes and opens the PR with your own gh (reporun.js).
      const spec = typeof flags.repo === "string" ? flags.repo : ""
      const task = positional.slice(1).join(" ") || (typeof flags.task === "string" ? flags.task : "")
      if (!spec || !task) { err('usage: alfa run --repo <owner/name> [--base <branch>] [--branch <name>] [--pr] "<task>"'); process.exit(1); return }
      const cfg = await onboardIfMissing(config)
      const p = needProvider(cfg)
      if (!p) return
      const { runOnRepo, parseRepoSpec } = await import("./reporun.js")
      if (!parseRepoSpec(spec)) { err(`not a GitHub repository: "${spec}" — use owner/name`); process.exit(1); return }
      const { runTask, exitCodeOf } = await import("./runtask.js")
      const { createForgeCore } = await import("./core.js")
      const { runAgent } = await loadAgent()
      const { createAgentConsole } = await loadAgentView()
      const wantPr = flags.pr === true
      // Phase 8: --result-json, so `forge queue` can run repo items
      const resultFile = typeof flags["result-json"] === "string" ? path.resolve(String(flags["result-json"])) : null
      const tRun = Date.now()
      console.log(dim(`alfa run — ${bold(task)}`))
      console.log(dim(`repo: ${spec}${flags.base ? ` · base ${flags.base}` : ""} · provider: ${p.name}/${p.model} · delivery: commit${wantPr ? " + push + PR (--pr)" : " on the work branch (add --pr to push and open a PR)"}`))
      const con = await createAgentConsole({ provider: p.name, model: p.model, cwd: process.cwd() })
      const t0 = Date.now()
      let out
      try {
        out = await runOnRepo({
          spec, task, home: DEFAULT_DIR, base: typeof flags.base === "string" ? flags.base : null,
          branch: typeof flags.branch === "string" ? flags.branch : null, pr: wantPr,
          config: cfg, provider: p, runTask, createForgeCore, runAgent, onEvent: con.onEvent, signal: con.signal,
        })
      } catch (e) {
        // a cancelled controller run is an AbortError (runtask.js): the same
        // ABORTED record and exit 130 `forge agent` gives a cancel
        if (e?.name === "AbortError") {
          writeAgentResult(resultFile, { status: "ABORTED", error: String(e?.message ?? e).slice(0, 2000), exitCode: 130, elapsedMs: Date.now() - tRun, provider: p.name, model: p.model, wrote: Boolean(e?.result?.wrote), steps: e?.result?.steps ?? 0 })
          if (con.tty) { con.finish(null, { aborted: true }); con.stop() }
          process.exit(130)
          return
        }
        if (con.tty) { con.finish(null, { error: e?.message ?? String(e) }); con.stop() }
        throw e
      }
      if (!out.ok) {
        writeAgentResult(resultFile, { status: "ERROR", error: out.reason, exitCode: 1, elapsedMs: Date.now() - tRun, provider: p.name, model: p.model })
        if (con.tty) con.stop(); err(out.reason); process.exit(1); return
      }
      const dl = out.delivery
      const runExit = exitCodeOf(out.res)
      if (runExit) process.exitCode = runExit
      writeAgentResult(resultFile, {
        status: String(out.res?.taskStatus ?? "COMPLETED"), reason: out.res?.reason ?? null, error: out.res?.error ?? null, exitCode: runExit, elapsedMs: Date.now() - tRun,
        provider: p.name, model: p.model, wrote: Boolean(out.res?.wrote), steps: out.res?.steps ?? 0,
        repo: { slug: spec, dir: out.dir, branch: out.branch, base: out.base, committed: Boolean(dl?.committed), sha: dl?.sha ?? null, pushed: Boolean(dl?.pushed), pr: dl?.pr ?? null, reason: dl?.committed ? null : (dl?.reason ?? null) },
      })
      if (con.tty) { con.finish(out.res, { elapsedMs: Date.now() - t0 }); con.stop() }
      else { console.log(); console.log(renderMarkdown(out.res?.text ?? "")) }
      console.log()
      console.log(`  ${bold("repo")}    ${out.dir}${out.cloned ? dim(" (cloned)") : ""}`)
      console.log(`  ${bold("branch")}  ${out.branch} ${dim(`from origin/${out.base}`)}`)
      console.log(`  ${bold("status")}  ${out.res?.taskStatus === "COMPLETED" ? green("COMPLETED") : yellow(String(out.res?.taskStatus ?? "?"))}`)
      const d = out.delivery
      if (d?.committed) {
        console.log(`  ${bold("commit")}  ${d.sha ?? "?"} · ${d.files.length} file(s)${d.pushed ? green(" · pushed") : ""}`)
        if (d.pr) console.log(`  ${bold("PR")}      ${green(d.pr)}`)
        else if (wantPr) console.log(yellow(`  PR not opened — ${String(d.text ?? "").slice(0, 160)}`))
        else console.log(dim(`  push and open a PR: cd ${out.dir} && git push -u origin ${out.branch} && gh pr create --base ${out.base}`))
      } else console.log(yellow(`  nothing delivered — ${d?.reason ?? "the task did not reach the completion gate"}`))
      return
    }
    case "web": {
      // Phase 6 — a local workspace page: plan, activity, answer, changes and
      // the queue, live. 127.0.0.1 only, per-launch token (web.js).
      const cfg = await onboardIfMissing(config)
      const p0 = needProvider(cfg)
      if (!p0) return
      // the model in use: Settings in the page can change it while it runs
      let pNow = p0
      const providerRef = { get: () => pNow, set: (np) => { pNow = np } }
      const { createWebServer } = await import("./web.js")
      const { runTask } = await import("./runtask.js")
      const { createWebChat, gitStatusMap } = await import("./webchat.js")
      const { createWebSettings } = await import("./websettings.js")
      const { appHtml } = await import("./webui.js")
      const { streamChatResilient } = await import("./providers.js")
      const Q = await import("./taskqueue.js")
      const { withThinking } = await import("./thinking.js")
      const agentTurn = async ({ task, mode = null, thinking = null, onEvent, signal, onWorkspace = null }) => {
        const { adoptInvocationSource } = await import("./sourceresolve.js")
        const bound = await adoptInvocationSource({ task, cwd: process.cwd() })
        if (!bound.ok) {
          const why = bound.action === "ask"
            ? (bound.candidates?.length ? `which project do you mean? ${bound.error}. Name the folder.` : `which repository should I change? ${bound.error} Name one repository, or pass a single repository URL.`)
            : `source resolution failed: ${bound.error} — nothing was changed in the current directory.`
          return { mode: mode || "single", why, class: null, res: { text: why, steps: 0, toolLog: [], wrote: false, status: "INCOMPLETE", taskStatus: "FAILED", error: why }, meta: null }
        }
        // the page snapshots changes where the run will actually work
        try { await onWorkspace?.(bound.localPath ?? process.cwd(), bound.action === "cwd" ? null : bound.reason) } catch { /* the page's bookkeeping never blocks the run */ }
        const { runAgent } = await loadAgent()
        const { chooseRunMode } = await import("./runmode.js")
        const chosen = mode ?? chooseRunMode({ task, config: cfg, env: process.env }).mode
        const { createForgeCore } = chosen === "meta" ? await import("./core.js") : {}
        // keep the binding for this turn (as chat does): the run must not
        // re-resolve from inside the new folder and lose why it is there
        const lockPrev = process.env.FORGE_SOURCE_LOCK
        const bindNow = bound.action === "target" || bound.action === "reuse-workspace" || bound.action === "explicit"
        if (bindNow) process.env.FORGE_SOURCE_LOCK = "bound"
        try {
          return await runTask({ task, config: withThinking(cfg, thinking), provider: pNow, runAgent, createForgeCore, mode: chosen, onEvent, signal })
        } finally {
          if (bindNow) { if (lockPrev) process.env.FORGE_SOURCE_LOCK = lockPrev; else delete process.env.FORGE_SOURCE_LOCK }
        }
      }
      const projRoot = process.cwd()
      const projQueue = Q.queuePath(projRoot)
      const portWanted = flags.port !== undefined ? Number(flags.port) : 0
      if (flags.port !== undefined && (!Number.isInteger(portWanted) || portWanted < 0 || portWanted > 65535)) { err("--port must be a whole number from 0 to 65535"); process.exit(2); return }
      const web = createWebServer({
        cwd: process.cwd(),
        info: { provider: p0.name, model: p0.model, version: VERSION },
        run: ({ task, mode, onEvent, signal }) => agentTurn({ task, mode, onEvent, signal }),
        // the chat app at / (the workspace page moves to /workspace)
        chat: createWebChat({
          config: cfg, cwd: process.cwd(), getProvider: () => pNow, stream: streamChatResilient,
          systemPrompt: async (c, opts) => (await loadChat()).chatSystemPrompt(c, opts),
          runAgentTurn: ({ task, thinking, onEvent, signal, onWorkspace }) => agentTurn({ task, thinking, onEvent, signal, onWorkspace }),
          gitStatus: gitStatusMap,
        }),
        settings: createWebSettings({ config: cfg, providerRef, version: VERSION }),
        appHtml,
        // Phase 8: a GitHub repo run (its own clone + work branch; --pr opt-in)
        runRepo: async ({ task, repo, base, pr, onEvent, signal, onPrepared }) => {
          const { runAgent } = await loadAgent()
          const { createForgeCore } = await import("./core.js")
          const { runOnRepo } = await import("./reporun.js")
          return runOnRepo({ spec: repo, task, home: DEFAULT_DIR, base, pr, config: cfg, provider: pNow, runTask, createForgeCore, runAgent, onEvent, onPrepared, signal })
        },
        // the queue is this project's, pinned now: a repo run chdirs into its
        // clone while it works, and the queue must not follow it there
        queue: {
          list: () => { try { Q.reconcileQueue({ file: projQueue }) } catch { } return Q.readQueue({ file: projQueue }) },
          add: (task, opts) => Q.addItem(task, { ...opts, file: projQueue }),
          runAll: ({ parallel, onItem }) => Q.runQueue({ file: projQueue, root: projRoot, parallel, onItem, runItem: (item, ctx) => Q.spawnAgentItem(item, { cwd: projRoot, ...ctx, stdio: "ignore" }) }),
        },
      })
      try { await web.listen(portWanted) } catch (e) { err(`could not listen on 127.0.0.1:${portWanted} — ${e?.code ?? e?.message ?? e}`); process.exit(1); return }
      ok(`alfa web — ${bold(web.url)}`)
      console.log(dim(`  127.0.0.1 only · the link carries this session's token — don't share it · Ctrl+C stops`))
      console.log(dim(`  project: ${process.cwd()} · ${p0.name}/${p0.model} · chat at /, workspace at /workspace`))
      if (flags.open === true) { try { const { openInBrowser } = await import("./openurl.js"); openInBrowser(web.url) } catch { warn("could not open a browser — copy the link above") } }
      await new Promise((resolve) => { const stop = () => { web.close().then(resolve) }; process.once("SIGINT", stop); process.once("SIGTERM", stop) })
      return
    }
    case "route": {
      // forge route "<task>": which model each part of a run would use, and
      // why — the one router (modelroute.js), asked without running anything
      const p = needProvider(config)
      if (!p) { process.exitCode = 1; return }
      const task = positional.slice(1).join(" ").trim()
      if (!task) { err('usage: alfa route "<task>"   (which model would run it, and why)'); process.exitCode = 1; return }
      const { routeRun, routeController, routeRole, ROUTE_ORDER } = await import("./modelroute.js")
      const { classifyTask } = await import("./classify.js")
      const { buildProvider } = await import("./providers.js")
      let klass = null
      try { klass = classifyTask(task).class } catch { klass = null }
      // the SAME inputs the run uses: its depth (--deep, else the effort
      // profile + V4 upgrade, as agent.js resolves it) and the device tier —
      // without them the preview could name a model the run never uses
      const rp = resourceProfile()
      const { resolveRunEffort } = await loadAgent()
      const { resolveThinking, isDeepLevel } = await import("./thinking.js")
      const chosen = resolveThinking({ config })
      const deepFlag = chosen.pinned ? isDeepLevel(chosen.level) : flags.deep === true
      const runDeep = chosen.pinned ? deepFlag : deepFlag || resolveRunEffort({ config, task, klass, tier: rp.tier }).deep === true
      const run = routeRun({ config, provider: p, task, klass, deep: runDeep, cwd: process.cwd() })
      const ctl = routeController({ config, provider: p, task, deep: deepFlag, resources: { tier: rp.tier ?? null, burst: rp.burst === true } })
      const roles = []
      for (const role of ["explorer", "coder", "debugger", "reviewer", "tester"]) {
        const r = await routeRole({ config, provider: ctl.provider, role, task, build: async (c, n) => { const b = buildProvider(c, n); return b && b.model ? b : null } })
        roles.push({ role, provider: r.provider?.name ?? null, model: r.provider?.model ?? null, trace: r.trace })
      }
      const at = (x) => `${x?.name ?? "?"}/${x?.model ?? "?"}`
      if (flags.json) {
        console.log(JSON.stringify({ task, klass, start: at(p), order: ROUTE_ORDER, deep: { single: runDeep, orchestrator: deepFlag }, tier: rp.tier ?? null, single: { model: at(run.provider), trace: run.trace }, orchestrator: { model: at(ctl.provider), trace: [...ctl.notices, ...ctl.trace] }, roles }, null, 2))
        return
      }
      console.log(`${bold("alfa route")} — ${task}${klass ? dim(`  (${klass})`) : ""}`)
      console.log(dim(`you start on ${at(p)}${p.pinned ? ` (chosen with ${p.pinned}: locked)` : ""} • decided in this order: ${ROUTE_ORDER.join(" > ")}${runDeep ? " • deep" : ""}${rp.tier ? ` • tier ${rp.tier}` : ""}`))
      console.log()
      console.log(`${bold("single loop")}   → ${cyan(at(run.provider))}`)
      for (const l of run.trace.filter((x) => !x.startsWith("→"))) console.log(dim(`    ${l}`))
      console.log(`${bold("orchestrator")}  → ${cyan(at(ctl.provider))}`)
      for (const l of [...ctl.notices, ...ctl.trace]) console.log(dim(`    ${l}`))
      console.log(bold("worker roles"))
      for (const r of roles) console.log(`    ${r.role.padEnd(9)} → ${r.provider}/${r.model}  ${dim(r.trace.at(-1) ?? "")}`)
      return
    }
    case "chain": {
      // Phase 2 — the model chain: which model plans, works, codes and
      // reviews, and which ones take over when one fails (chain.js).
      const C = await import("./chain.js")
      const { buildProvider } = await import("./providers.js")
      const sub = positional[1] ?? "show"
      const save = () => { saveConfig(config); }
      if (sub === "set") {
        const slot = positional[2], value = positional.slice(3).join(" ").trim()
        if (slot === "fallback") {
          const list = value.split(",").map((x) => x.trim()).filter(Boolean)
          const bad = list.filter((x) => !C.parseSpec(x))
          if (!list.length || bad.length) { err(`usage: alfa chain set fallback <provider/model>[,<provider/model>…]${bad.length ? ` — not provider/model: ${bad.join(", ")}` : ""}`); process.exit(1); return }
          config.chain = { ...(config.chain ?? {}), fallback: list }
        } else {
          if (!C.CHAIN_SLOTS.includes(slot) || !C.parseSpec(value)) { err(`usage: alfa chain set <${C.CHAIN_SLOTS.join("|")}|fallback> <provider/model>`); process.exit(1); return }
          config.chain = { ...(config.chain ?? {}), [slot]: value }
        }
        save()
        ok(`chain.${slot} = ${slot === "fallback" ? config.chain.fallback.join(", ") : value}  (saved to ${USER_CONFIG_PATH})`)
        return
      }
      if (sub === "unset") {
        const slot = positional[2]
        if (!config.chain || !(slot in config.chain)) { err(`chain.${slot ?? "?"} is not set`); process.exit(1); return }
        const next = { ...config.chain }; delete next[slot]; config.chain = next
        save(); ok(`chain.${slot} removed`)
        return
      }
      if (sub === "clear") { config.chain = {}; save(); ok("model chain cleared — roles are routed automatically again"); return }
      if (sub === "show" || sub === "test") {
        const problems = C.validateChain(config)
        const rows = C.describeChain(config, buildProvider)
        let probes = null
        if (sub === "test") {
          const { probe } = await import("./providers.js")
          probes = {}
          const uniq = new Map()
          for (const r of rows) for (const s of r.specs) if (s.usable && !uniq.has(s.spec)) uniq.set(s.spec, C.parseSpec(s.spec))
          for (const [label, spec] of uniq) {
            const { provider: pv } = C.providerForSpec(config, spec, buildProvider)
            probes[label] = pv ? await probe({ protocol: pv.protocol, baseUrl: pv.baseUrl, apiKey: pv.apiKey, model: pv.model }) : { ok: false, error: "not usable" }
          }
        }
        if (JSON_OUT) { emitJson({ chain: config.chain ?? null, configured: C.hasChain(config), problems, slots: rows, probes }); return }
        if (!C.hasChain(config)) {
          info("no model chain set — every role is routed automatically (crew router)")
          console.log(dim(`  set one: ${cyan("alfa chain set planner anthropic/claude-sonnet-5")}  ·  ${cyan("alfa chain set fallback groq/llama-3.3-70b-versatile")}`))
          return
        }
        console.log(bold("model chain") + dim("  (tried in order; a provider failure moves the step to the next model)"))
        for (const r of rows) {
          if (!r.specs.length) { console.log(`  ${r.slot.padEnd(9)} ${dim("automatic (crew router), then fallbacks")}`); continue }
          const parts = r.specs.map((x) => {
            const pr = probes?.[x.spec]
            const mark = !x.usable ? red("✗") : pr ? (pr.ok ? green(`✓ ${pr.ms}ms`) : red(`✗ ${String(pr.error ?? pr.status).slice(0, 40)}`)) : green("·")
            return `${x.spec}${x.from !== r.slot ? dim(` (${x.from})`) : ""} ${mark}`
          })
          console.log(`  ${r.slot.padEnd(9)} ${parts.join(dim("  →  "))}`)
          for (const x of r.specs) if (!x.usable) console.log(dim(`            ${x.spec}: ${x.why}`))
        }
        for (const p2 of problems) warn(p2)
        if (sub === "show") console.log(dim(`  check each model answers: ${cyan("alfa chain test")}`))
        return
      }
      err(`unknown chain command "${sub}" — use: show, set, unset, clear, test`)
      process.exit(1)
      return
    }
    case "queue": {
      // ALFA task queue (taskqueue.js): line tasks up, run them one after
      // another, unattended. Each item is a full `forge agent` child run.
      const Q = await import("./taskqueue.js")
      const sub = positional[1] ?? "list"
      const rest = positional.slice(2).join(" ")
      const fmtItem = (it, i) => {
        const st = it.status
        const col = st === "COMPLETED" ? green(st) : st === "PENDING" ? cyan(st) : st === "RUNNING" ? yellow(st) : /FAIL|ERROR|ABORT|INTERRUPT/.test(st) ? red(st) : yellow(st)
        const mode = (it.mode !== "auto" ? dim(` [${it.mode}]`) : "") + (it.repo ? dim(` → ${it.repo}${it.pr ? " +PR" : ""}`) : "")
        const took = it.result?.elapsedMs != null ? dim(` ${(it.result.elapsedMs / 1000).toFixed(0)}s`) : ""
        return `  ${String(i + 1).padStart(2)}. ${col.padEnd(22)} ${String(it.task).split("\n")[0].slice(0, 64)}${mode}${took}${dim(`  ${it.id}`)}`
      }
      if (sub === "add") {
        const task = rest || (typeof flags.task === "string" ? flags.task : "")
        if (!task) { err('usage: alfa queue add [--single|--auto] [--repo owner/name [--base B] [--pr]] "<task>"'); process.exit(1); return }
        const mode = flags.single === true ? "single" : flags.auto === true ? "meta" : "auto"
        try {
          const it = Q.addItem(task, { mode, repo: typeof flags.repo === "string" ? flags.repo : null, base: typeof flags.base === "string" ? flags.base : null, pr: flags.pr === true })
          if (JSON_OUT) { emitJson({ item: it }); return }
          ok(`queued #${it.position}: ${task.slice(0, 70)}${mode !== "auto" ? dim(` [${mode}]`) : ""}${it.repo ? dim(` → ${it.repo}${it.base ? `@${it.base}` : ""}${it.pr ? " +PR" : ""}`) : ""}`)
          console.log(dim(`  run the queue: ${cyan("alfa queue run")}`))
        } catch (e) { err(String(e?.message ?? e)); process.exit(1) }
        return
      }
      if (sub === "list" || sub === "ls") {
        Q.reconcileQueue()
        const q = Q.readQueue()
        if (JSON_OUT) { emitJson({ queue: q }); return }
        if (!q.items.length) { info(`the queue is empty — add a task: ${cyan('alfa queue add "<task>"')}`); return }
        const pending = q.items.filter((it) => it.status === "PENDING").length
        console.log(bold("queue") + dim(`  ${q.items.length} item(s) • ${pending} pending${q.runner ? ` • runner pid ${q.runner.pid}` : ""}`))
        q.items.forEach((it, i) => {
          console.log(fmtItem(it, i))
          if (it.unverified) console.log(yellow(`      ${it.unverified}`))
          else if (it.result?.reason || it.result?.error || it.note) console.log(dim(`      ${String(it.result?.reason || it.result?.error || it.note).slice(0, 100)}`))
        })
        return
      }
      if (sub === "remove" || sub === "rm") {
        const r = Q.removeItem(rest)
        if (!r.ok) { err(r.why); process.exit(1); return }
        ok(`removed: ${r.item.task.slice(0, 70)}`)
        return
      }
      if (sub === "release") {
        const r = Q.releaseItem(rest)
        if (!r.ok) { err(r.why); process.exit(1); return }
        if (r.runner) { ok(`the queue is free again (it was held by process ${r.runner})`); return }
        ok(`released: ${r.item.task.slice(0, 70)} — run it again with: ${cyan(`alfa queue retry ${r.item.id}`)}`)
        return
      }
      if (sub === "retry") {
        const r = Q.retryItem(rest)
        if (!r.ok) { err(r.why); process.exit(1); return }
        ok(`back in the queue: ${r.item.task.slice(0, 70)}`)
        return
      }
      if (sub === "clear") {
        const r = Q.clearQueue({ all: flags.all === true })
        ok(`removed ${r.removed} ${flags.all === true ? "item(s) (running items stay)" : "finished item(s)"}`)
        return
      }
      if (sub === "run") {
        const cfg = await onboardIfMissing(config)
        if (!needProvider(cfg)) return
        const max = flags.max !== undefined ? Number(flags.max) : Infinity
        if (flags.max !== undefined && (!Number.isInteger(max) || max < 1)) { err("--max must be a whole number from 1"); process.exit(2); return }
        // Phase 5: --parallel N runs N items at once, each in its own git worktree
        const parallel = flags.parallel !== undefined ? Number(flags.parallel) : 1
        if (flags.parallel !== undefined && (!Number.isInteger(parallel) || parallel < 1 || parallel > Q.MAX_PARALLEL)) { err(`--parallel must be a whole number from 1 to ${Q.MAX_PARALLEL}`); process.exit(2); return }
        if (parallel > 1 && !JSON_OUT) {
          const { safeSpawnConcurrency } = await import("./profile.js")
          const fits = safeSpawnConcurrency()
          if (parallel > fits) warn(`--parallel ${parallel} is more than this machine comfortably runs (${fits}) — items may slow each other down`)
          console.log(dim(`  parallel: ${parallel} at once, each in its own git worktree; changes merge back one at a time`))
        }
        const ac = new AbortController()
        const onInt = () => ac.abort()
        process.once("SIGINT", onInt)
        const t0 = Date.now()
        let res
        try {
          res = await Q.runQueue({
            stopOnFail: flags["stop-on-fail"] === true, max, parallel, signal: ac.signal,
            onItem: ({ phase, item, position, pending }) => {
              if (phase === "start") console.log("\n" + bold(cyan(`── queue #${position} `)) + bold(item.task.slice(0, 70)) + dim(`  (${pending} more after this)`))
              else {
                const mg = item.result?.merge
                const mergeNote = !mg ? "" : mg.merge === "merged" ? green(`  merged ${mg.files?.length ?? 0} file(s)`) : mg.merge === "nothing" ? dim("  no changes") : yellow(`  ${mg.merge}${mg.patch ? ` — patch: ${mg.patch}` : ""}`)
                console.log(dim(`── queue #${position} → `) + (item.status === "COMPLETED" ? green(item.status) : yellow(item.status)) + mergeNote + (item.result?.reason ? dim(`  ${String(item.result.reason).slice(0, 80)}`) : ""))
              }
            },
          })
        } finally { process.removeListener("SIGINT", onInt) }
        if (res.refused) { err(res.refused); process.exit(1); return }
        if (JSON_OUT) { emitJson(res); return }
        console.log()
        if (!res.ran.length) { info("nothing pending in the queue"); return }
        const okN = res.ran.filter((it) => /^COMPLETED/.test(it.status)).length
        console.log(bold(`queue: ${res.ran.length} run • ${okN} completed • ${res.ran.length - okN} not completed`) + dim(` • ${((Date.now() - t0) / 1000).toFixed(0)}s`))
        if (res.stopped) console.log(yellow(`  ${res.stopped}`))
        console.log(dim(`  details: ${cyan("alfa queue")} • one task's record: ${cyan("alfa tasks")}`))
        return
      }
      err(`unknown queue command "${sub}" — use: add, list, run, remove, retry, release, clear`)
      process.exit(1)
      return
    }
    case "tasks": {
      // v21: inspect the autonomous task-state engine. `forge tasks` lists
      // recent tasks (--json for machine output); `forge tasks --resume <id>`
      // reconciles an interrupted task and continues it via the meta controller.
      const { listTasks, readTask, taskResumeRefusal } = await import("./taskstate.js")
      const { detectInterrupted } = await import("./recovery.js")
      if (typeof flags.resume === "string") {
        const rec = readTask(flags.resume)
        if (!rec) { err(`no task matches "${flags.resume}" — try: alfa tasks`); process.exit(1); return }
        // R1: never resume a finished task, nor one another live process owns
        const refusal = taskResumeRefusal(rec)
        if (refusal) { err(refusal); process.exit(1); return }
        // v108: `p` and `cfg` were never declared in this case block (every
        // sibling declares its own), so this threw "ReferenceError: p is not
        // defined" for every VALID task id — the guard above masked it for
        // unknown ids, so it failed precisely when the command was meant to
        // work. Reproduced before the fix: `forge tasks --resume <id>` printed
        // "✗ p is not defined" and exited 1. The documented way to resume an
        // interrupted task had never once reached a model.
        const cfg = await onboardIfMissing(config)
        const p = needProvider(cfg)
        if (!p) return
        // v91: resume runs through the ∞ Core (world model + episodes + bus).
        // Phase 4: through the one entry point — a resume is always the controller.
        const { createForgeCore } = await import("./core.js")
        const { runTask } = await import("./runtask.js")
        const { createAgentConsole } = await loadAgentView()
        const con = await createAgentConsole({ provider: p.name, model: p.model, cwd: process.cwd() })
        if (rec.cwd && path.resolve(rec.cwd) !== process.cwd()) {
          let resumeDir = false
          try { resumeDir = fs.statSync(rec.cwd).isDirectory() } catch { resumeDir = false }
          if (!resumeDir) {
            err(`the resumed workspace does not exist (${rec.cwd}) — not falling back to ${process.cwd()}`)
            process.exit(1); return
          }
          process.chdir(rec.cwd)
          process.env.FORGE_SOURCE_LOCK = "resume"
          console.log(dim(`  workspace: ${process.cwd()} (the directory this task was started in)`))
        }
        const t0 = Date.now()
        // a supervised restart resumes with the flags the crashed run had
        // (supervisor.js): --deep shapes the run, --result-json is how the
        // harness that started it reads the outcome
        const resumeResultFile = typeof flags["result-json"] === "string" ? path.resolve(String(flags["result-json"])) : null
        const resumeResult = (fields) => writeAgentResult(resumeResultFile, { provider: p.name, model: p.model, elapsedMs: Date.now() - t0, taskId: rec.task_id, ...fields })
        try {
          const { meta: m, res: r } = await runTask({ task: rec.objective, config: cfg, provider: p, createForgeCore, resumeTaskId: rec.task_id, onEvent: con.onEvent, signal: con.signal, deep: flags.deep === true ? true : undefined })
          {
            const { exitCodeOf } = await import("./runtask.js")
            resumeResult({ status: String(m?.status ?? r?.taskStatus ?? "COMPLETED"), steps: m?.segments ?? 0, wrote: Boolean(r?.wrote), error: r?.error ?? null, exitCode: exitCodeOf(r) })
          }
          if (con.tty) { con.finish({ text: m.text, steps: m.segments, toolLog: [] }, { elapsedMs: Date.now() - t0 }); con.stop() }
          else {
            console.log()
            console.log(bold(green("── resumed task " + "─".repeat(48))))
            console.log(renderMarkdown(m.text))
            console.log(dim(`  ${m.segments} segment(s) • ${m.repairs} repair(s) • ${m.status}`))
            if (r?.error) console.log(yellow(`  error: ${String(r.error).slice(0, 300)}`))
          }
          // the same exit code `forge agent` gives the same status (runtask.exitCodeOf)
          const { exitCodeOf } = await import("./runtask.js")
          if (exitCodeOf(r)) process.exitCode = exitCodeOf(r)
        } catch (e) {
          // a cancel is an AbortError on both engines now (runtask.js)
          const aborted = e?.name === "AbortError"
          resumeResult({ status: aborted ? "ABORTED" : "ERROR", error: String(e?.message ?? e).slice(0, 2000), exitCode: aborted ? 130 : 1, wrote: Boolean(e?.result?.wrote ?? e?.partial?.wrote) })
          if (con.tty) { con.finish(null, aborted ? { aborted: true } : { error: e?.message ?? String(e) }); con.stop(); process.exit(aborted ? 130 : 1) }
          throw e
        }
        return
      }
      if (typeof flags.show === "string") {
        // V6: one task, explained from its durable record alone — the goal and
        // every reinterpretation, plan state, model and routing epoch, budget
        // use, recent evidence, the recovery ladder, structured failures with
        // their certainty, and why it stopped. No model call, no inference.
        const rec = readTask(flags.show)
        if (!rec) { err(`no task matches "${flags.show}" — try: alfa tasks`); process.exit(1); return }
        if (JSON_OUT) { emitJson({ task: rec }); return }
        const line = (k, v) => console.log(`  ${k.padEnd(13)} ${v}`)
        console.log(bold(`task ${rec.task_id}`) + dim(`  ${rec.status}`))
        const g = rec.goal
        line("goal", String(g?.original ?? rec.objective ?? "").split("\n")[0].slice(0, 100))
        if (g?.interpretations?.length) {
          // what the interpretation ADDS to the original (it is append-only)
          const added = String(g.interpretation ?? "").startsWith(String(g.original ?? "")) ? String(g.interpretation).slice(String(g.original).length).trim() : String(g.interpretation ?? "")
          for (const l of added.split("\n").filter(Boolean).slice(0, 3)) line("now also", l.slice(0, 100))
          for (const r of g.interpretations.slice(-3)) console.log(dim(`    v${r.version} ${r.reason}${r.affected_steps?.length ? ` · affects ${r.affected_steps.join(", ")}` : ""}`))
        }
        // Alpha Final: the task's canonical understanding, as it stood (its
        // whole-sentence prohibitions replace the goal contract's fragments)
        const und = rec.understanding
        const mustNot = und?.items?.filter((x) => x.kind === "prohibition").map((x) => x.text) ?? []
        if (mustNot.length) line("must not", mustNot.slice(0, 3).join(" · ").slice(0, 100))
        else if (g?.prohibited?.length) line("must not", g.prohibited.slice(0, 3).join(" · ").slice(0, 100))
        if (und?.items) {
          const n = (t) => und.items.filter((x) => x.type === t).length
          line("understood", `${und.items.length} item(s) · ${n("EXPLICIT")} explicit · ${n("INFERRED") + n("ASSUMED")} inferred/assumed · ${n("VERIFIED")} verified · ${n("CONTRADICTED")} contradicted`)
          if (und.intent?.means && und.intent.means !== und.intent.said) line("means", String(und.intent.means).slice(0, 100))
          for (const q of und.items.filter((x) => (x.kind === "question" || x.kind === "ambiguity") && x.type !== "VERIFIED").slice(0, 2)) line("open question", String(q.text).slice(0, 100))
          for (const c of (und.corrections ?? []).slice(-2)) line("corrected", String(c.why).slice(0, 100))
          for (const d of (und.decisions ?? []).slice(-2)) line("decided", `${d.decision}${d.reason ? ` — ${String(d.reason).slice(0, 70)}` : ""}`)
          if (und.completion?.level) line("completion", `${und.completion.level} — ${String(und.completion.why ?? "").slice(0, 90)}`)
        }
        if (g?.acceptance?.length) line("acceptance", g.acceptance.slice(0, 3).join(" · ").slice(0, 100))
        const nodes = rec.dag?.nodes ?? []
        if (nodes.length) {
          const done = nodes.filter((n) => /^completed$/i.test(n.status ?? "")).length
          line("plan", `${done}/${nodes.length} node(s) completed${rec.node_id ? ` · current ${rec.node_id}` : ""}`)
        }
        line("model", `${rec.provider_used ?? "?"}/${rec.model_used ?? "?"} · routing epoch ${rec.routing_epoch ?? 0}`)
        const u = rec.resource_usage ?? {}
        line("budget", `${rec.segment_count ?? 0} segment(s) · ${u.tool_calls ?? 0} tool call(s) · ${(u.tokens_in ?? 0) + (u.tokens_out ?? 0)} tokens · ${rec.repair_count ?? 0} repair(s) · ${rec.retry_count ?? 0} retr${(rec.retry_count ?? 0) === 1 ? "y" : "ies"}`)
        const ev = (rec.verification_results ?? []).slice(-3)
        for (const v of ev) line("evidence", `${v.passed ? green("pass") : red("FAIL")} ${String(v.command ?? v.type ?? "").slice(0, 70)}${v.exitCode != null ? ` (exit ${v.exitCode})` : ""}`)
        for (const r of (rec.recovery_log ?? []).slice(-5)) line(`recovery L${r.level}`, `${r.kind}: ${String(r.reason).slice(0, 60)}${r.outcome ? ` → ${String(r.outcome).slice(0, 40)}` : ""}`)
        for (const f of (rec.failures ?? []).slice(-3)) line("failure", `${f.errorClass} [${f.certainty}] ${String(f.likelyCause ?? f.observed ?? "").slice(0, 70)}`)
        if (rec.next_action) line("next", String(rec.next_action).slice(0, 100))
        const lastTransition = (rec.decisions ?? []).slice(-1)[0]
        if (lastTransition) line("last decision", `${lastTransition.kind}: ${String(lastTransition.detail).slice(0, 80)}`)
        return
      }
      const cwd = flags.all === true ? null : process.cwd()
      const tasks = listTasks({ cwd, max: 30 })
      if (JSON_OUT) { emitJson({ tasks }); return }
      if (!tasks.length) { info("no tasks recorded in this directory yet (autonomous agent runs create them)"); return }
      console.log(bold("tasks") + dim("  (most recent first)"))
      for (const t of tasks.slice(0, 20)) {
        const statusColored = t.status === "COMPLETED" ? green(t.status) : t.status === "FAILED" ? red(t.status) : t.status === "CANCELLED" ? dim(t.status) : yellow(t.status)
        const when = new Date(t.updated_at || t.created_at).toISOString().replace("T", " ").slice(0, 16)
        console.log(`  ${statusColored.padEnd(14)} ${dim(when)} seg=${String(t.segment_count ?? 0).padStart(2)} repair=${String(t.repair_count ?? 0).padStart(2)}  ${String(t.objective ?? "").slice(0, 60)}`)
        console.log(dim(`    ${t.task_id}  • ${t.provider_used ?? "?"}/${t.model_used ?? "?"}`))
      }
      const interrupted = detectInterrupted({ cwd: process.cwd() })
      const nInterrupted = interrupted.tasks.length + interrupted.runs.length
      if (nInterrupted) warn(`${nInterrupted} interrupted run(s) detected — alfa tasks --resume <id> continues one (start Alfa in this dir for the recovery prompt)`)
      return
    }
    case "doctor": {
      console.log(bold("alfa doctor"))
      // environment (v16 self-check; v20: full platform + resource view)
      const nodeMajor = Number(process.versions.node.split(".")[0])
      console.log(`  node:      ${nodeMajor >= 18 ? green(process.version + " ok") : red(process.version + " — Alfa needs Node >= 18")}`)
      // both names set and not the same: ALFA_* is the one in use
      for (const name of ENV_ADOPTED.differ) console.log(`  env:       ${yellow(`ALFA_${name} and FORGE_${name} are both set and differ — ALFA_${name} is used`)}`)
      const res = resourceProfile()
      console.log(`  platform:  ${process.platform} ${process.arch} • ${res.cores} cores • ${Math.round(res.totalMB / 1024 * 10) / 10}GB RAM (${res.freeMB}MB free) ${dim("tier " + res.tier)}`)
      let gitOk = false
      try { (await import("node:child_process")).execFileSync("git", ["--version"], { stdio: "ignore" }); gitOk = true } catch {}
      console.log(`  terminal:  ${process.stdout.isTTY ? `${process.stdout.columns || "?"}x${process.stdout.rows || "?"} TTY` : "non-TTY (piped)"} • shell ${(() => { const sh = resolveShell(); return `${sh} ${fs.existsSync(sh) ? green("ok") : yellow("missing — set ALFA_SHELL")}` })()} • git ${gitOk ? green("ok") : yellow("missing")}`)
      // config
      const src = flags.config ? String(flags.config) : USER_CONFIG_PATH
      let writable = false
      try { fs.mkdirSync(path.dirname(src), { recursive: true }); fs.accessSync(path.dirname(src), fs.constants.W_OK); writable = true } catch {}
      console.log(`  config:    ${fs.existsSync(src) ? green("found") : yellow("missing")} ${dim(src)} ${writable ? green("(writable)") : red("(directory NOT writable)")}`)
      const checkDir = (label, d) => {
        try {
          fs.mkdirSync(d, { recursive: true })
          fs.accessSync(d, fs.constants.W_OK)
          console.log(`  ${label.padEnd(10)} ${green("writable")} ${dim(d)}`)
        } catch {
          console.log(`  ${label.padEnd(10)} ${red("NOT writable")} ${dim(d)}`)
        }
      }
      checkDir("sessions", path.join(DEFAULT_DIR, "sessions"))
      checkDir("state", path.join(DEFAULT_DIR, "checkpoints"))
      const dir = resolveSkillsDir(config.skills?.dir)
      const idx = dir ? indexSkills(dir) : []
      console.log(`  skills:    ${idx.length ? green(`${idx.length} indexed`) : yellow("none")} ${dim(dir ?? "")} ${config.skills?.enabled === false ? yellow("(disabled)") : ""}`)
      // v120: a config written by an older forge keeps that version's defaults
      // alive forever. A real run spent ~60s on two 30s connect guards because
      // `retry.connectMs` was still 30000 — the default before it became 8000.
      // Nothing is changed here; a stale value is simply made to announce
      // itself instead of silently costing time on every unreachable provider.
      try {
        const shipped = defaultConfig().retry ?? {}
        const mine = config.retry ?? {}
        const stale = Object.entries(shipped)
          .filter(([k, v]) => typeof v === "number" && typeof mine[k] === "number" && mine[k] > v * 2)
          .map(([k, v]) => `${k}=${mine[k]} (shipped ${v})`)
        console.log(`  retry:     ${stale.length ? yellow(`${stale.length} setting(s) well above the shipped default`) : green("at or near defaults")}`)
        for (const line of stale) console.log(`             ${dim(line)} — from an older Alfa; delete it to take the current default`)
      } catch { /* doctor never fails on a view */ }
      // v124: the same stale-config shape, on the switch that decides whether
      // forge asks permission at all. YOLO ships ON, but the derivation is
      // `unrestricted && autoApprove` and `forge config set` persists the whole
      // merged object — so a config written before v85 keeps `unrestricted:
      // false` alive forever and every layer quietly goes back to refusing.
      // Reported here because "why is it still blocking me?" should be
      // answerable without reading yolo.js.
      try {
        const y = yoloState(config)
        if (y.yolo) {
          console.log(`  control:   ${green("YOLO on — nothing refuses, nothing pauses")}${y.pinnedOn?.length ? yellow(` • ${y.pinnedOn.join(", ")} pinned to "always"`) : ""}`)
          if (y.pinnedOn?.length) console.log(`             ${dim(`that layer still vetoes despite YOLO — release it with: ${y.fix}`)}`)
        } else {
          console.log(`  control:   ${yellow(`YOLO off — held off by ${y.blockedBy.join(", ") || y.source}`)}`)
          console.log(`             ${dim("this ships ON; a saved config is keeping an older default alive")}`)
          if (y.fix) console.log(`             ${dim(`turn it back on: ${y.fix}`)}`)
        }
      } catch { /* doctor never fails on a view */ }
      const prof = loadProfile(process.cwd())
      const langList = [...new Set((prof.langs ?? []).map((l) => l.ext))].slice(0, 4).join("/")
      console.log(`  project:   ${langList || prof.packageManager ? green(`${langList || "detected"}${prof.git?.branch ? " on " + prof.git.branch : ""}${prof.scripts?.test ? " • " + prof.scripts.test : ""}`) : dim("not a code project (plain folder)")} ${dim(prof.cached ? "(cached)" : "(fresh)")}`)
      // v17: provider/context line with the tested badge from the health cache
      const pDoc = resolveProvider(config)
      if (pDoc) {
        const h = readHealth()[pDoc.name]
        const tested = h?.ok ? green(`✓ tested ${h.ms ?? "?"}ms`) : yellow("not tested yet (alfa doctor probes)")
        console.log(`  provider:  ${bold(pDoc.name)}/${pDoc.model || "?"} ${dim(`context ~${Math.round((pDoc.contextWindow || 128000) / 1000)}k tok`)} ${tested}`)
      }
      // v20.5: the capability registry must agree with the shipped safety
      // classification — a drift here would mis-route or mis-gate a tool.
      {
        const { createRegistry, checkWriteClassification } = await loadCapabilities()
        const { BUILTIN_TOOL_NAMES } = await loadToolsMod()
        const regDoc = createRegistry({ config })
        const problems = checkWriteClassification(regDoc)
        const unregistered = [...BUILTIN_TOOL_NAMES].filter((n) => !regDoc.has(n))
        const line = problems.length || unregistered.length
          ? red(`${problems.length + unregistered.length} problem(s)`) + dim(` ${[...problems, ...unregistered.map((n) => `${n}: not in the capability registry`)].slice(0, 3).join(" • ")}`)
          : green(`${regDoc.size()} tools, classification matches tools.js`)
        console.log(`  ${dim("registry:")}  ${line}`)
      }
      if (flags.tools) {
        const { selfTestTools } = await loadToolsMod()
        const results = await selfTestTools({ searchUrl: config.tools?.searchUrl || "", memoryPath: path.join(DEFAULT_DIR, "memory.md"), todoPath: path.join(DEFAULT_DIR, "todo.json") })
        let okN = 0, skipN = 0, failN = 0
        for (const r of results) {
          const tag = r.ok === null ? yellow("skip") : r.ok ? green("ok") : red("FAIL")
          if (r.ok === true) okN++
          else if (r.ok === null) skipN++
          else failN++
          console.log(`  ${dim("tool").padEnd(10)} ${r.name.padEnd(12)} ${tag} ${dim(String(r.ms) + "ms")} ${dim(r.note ?? "")}`)
        }
        const { toolCount } = await loadToolsMod()
      console.log(failN === 0 ? `  ${dim("tools:")} ${green(`${okN} ok`)}, ${skipN} skipped, ${failN} failed  ${dim(`(${toolCount()} total)`)}` : `  ${dim("tools:")} ${red(`${failN} FAILED`)}, ${okN} ok, ${skipN} skipped`)
        if (!flags.all) return
      }
      // providers
      const targets = []
      if (flags.all) {
        for (const [name, conf] of Object.entries(config.providers || {})) {
          if (!conf.baseUrl) continue
          const cat = getCatalog(name)
          targets.push({ name, protocol: cat?.protocol ?? "openai", baseUrl: conf.baseUrl, apiKey: conf.apiKey, model: conf.model || cat?.models?.[0] || "unknown" })
        }
        // v86 auto strategy: env-keyed catalog providers are probeable too —
        // a green probe here is what puts them FIRST in the failover chain.
        for (const c of CATALOG) {
          if (!c.envKey || !process.env[c.envKey] || !c.baseUrl) continue
          if (targets.some((t) => t.name === c.name)) continue
          targets.push({ name: c.name, protocol: c.protocol, baseUrl: config.providers?.[c.name]?.baseUrl || c.baseUrl, apiKey: config.providers?.[c.name]?.apiKey || process.env[c.envKey] || "", model: config.providers?.[c.name]?.model || c.models?.[0] || "unknown" })
        }
      } else {
        const p = resolveProvider(config)
        if (p) targets.push(p)
      }
      if (!targets.length) { warn("no providers to probe — configure one first"); return }
      console.log()
      // v20.0.1: count probe results — a failing probe must NOT end with a "✓"
      let probeOk = 0, probeFail = 0
      const failedNames = []
      for (const t of targets) {
        process.stdout.write(`  ${bold(t.name.padEnd(15))} ${dim((t.model || "?").padEnd(28))} `)
        const r = await probe({ protocol: t.protocol, baseUrl: t.baseUrl, apiKey: t.apiKey, model: t.model })
        if (r.ok) {
          probeOk++
          console.log(green(`ok  ${r.ms}ms`))
          recordHealth(t.name, { ok: true, ms: r.ms, model: t.model, baseUrl: t.baseUrl }) // v17: feeds the ✓ tested badge
        } else {
          probeFail++
          failedNames.push(t.name)
          console.log(red(`fail ${r.ms}ms  ${r.status ? "HTTP " + r.status + " " : ""}${r.error ?? ""}`))
          recordHealth(t.name, { ok: false, model: t.model, baseUrl: t.baseUrl })
          const cat = getCatalog(t.name)
          if (cat?.keyUrl && (r.status === 401 || r.status === 403)) console.log(dim(`         get a valid key: ${cat.keyUrl}`))
          if (r.status === 404) console.log(dim(`         check the model id (${cyan("alfa models")}) and providers.${t.name}.baseUrl`))
        }
      }
      console.log()
      // v20.0.1: honest exit line — "✓ doctor done" used to print even when
      // every provider probe had just failed.
      if (probeFail === 0) ok(`doctor done — ${probeOk} provider probe(s) ok`)
      else err(`doctor done — ${probeFail}/${probeOk + probeFail} provider probe(s) FAILED (${[...new Set(failedNames)].join(", ")}) — fix with: alfa config set providers.<name>.apiKey <KEY>`)
      return
    }
    case "use": {
      const name = positional[1]
      if (!name || (!getCatalog(name) && !config.providers[name])) {
        err(`unknown provider "${name}". available: ${CATALOG.map((c) => c.name).join(", ")} + any in config`)
        process.exit(1); return
      }
      config.activeProvider = name
      if (!config.providers[name]) config.providers[name] = { apiKey: "", baseUrl: getCatalog(name)?.baseUrl ?? "", model: getCatalog(name)?.models?.[0] ?? "" }
      // v17: forge use <provider> --model <id> — switch AND set model in one line
      const m = typeof flags.model === "string" && flags.model.trim() ? flags.model.trim() : ""
      if (m) { config.providers[name].model = m; pushRecentModel(config, name, m) }
      saveConfig(config)
      const p = resolveProvider(config)
      ok(`active provider → ${bold(name)} ${dim(`(${p.model} @ ${p.baseUrl})`)}`)
      if (!p.apiKey && name !== "ollama") warn(`no API key for ${name} yet — set it: ${cyan(`alfa config set providers.${name}.apiKey <KEY>`)}${getCatalog(name)?.keyUrl ? dim(`  (get one: ${getCatalog(name).keyUrl})`) : ""}`)
      return
    }
    case "config": {
      // v17: bare `forge config` on a TTY opens the interactive hub —
      // add provider (→ model → key), switch, set model, set key, show, probe.
      const sub0 = positional[1] || ""
      // TTY opens the interactive hub; FORGE_MENU=1 forces it for piped scripts
      if (!sub0 && (process.stdin.isTTY || process.env.FORGE_MENU === "1")) {
        const { runConfigMenu } = await loadOnboard()
        await runConfigMenu(config)
        return
      }
      const sub = sub0 || "show"
      if (sub === "path") { console.log(USER_CONFIG_PATH); return }
      if (sub === "show") { console.log(JSON.stringify(safeView(config), null, 2)); return }
      if (sub === "get") {
        const key = positional[2]
        if (!key) { err("usage: alfa config get <path.to.key>"); process.exit(1); return }
        const v = getPath(config, key)
        // v20.0.1: objects/arrays printed as JSON, not "[object Object]";
        // secret-ish keys stay masked either way.
        if (/apikey|token/i.test(key)) { console.log(maskKey(v)); return }
        if (v === undefined) { console.log("(unset)"); return }
        console.log(typeof v === "object" && v !== null ? JSON.stringify(v, null, 2) : String(v))
        return
      }
      if (sub === "set") {
        const key = positional[2], value = positional.slice(3).join(" ")
        if (!key || value === undefined) { err("usage: alfa config set <path.to.key> <value>"); process.exit(1); return }
        setPath(config, key, coerce(value))
        saveConfig(config)
        const masked = /apikey|token|key/i.test(key) ? maskKey(value) : value
        // an API key goes to the keys file (datadir.js), everything else to config.json
        const { KEYS_PATH } = await import("./config.js")
        ok(`${key} = ${masked}  (saved to ${KEYS_PATH && /(^|\.)apiKey$/.test(key) ? KEYS_PATH : USER_CONFIG_PATH})`)
        // v171: a typo'd key used to be saved silently and then do nothing
        try { const { configKeyWarning } = await import("./config.js"); const w = configKeyWarning(key); if (w) warn(w) } catch { /* advice only */ }
        return
      }
      if (sub === "unset") {
        const key = positional[2]
        if (!key) { err("usage: alfa config unset <path.to.key>"); process.exit(1); return }
        setPath(config, key, undefined)
        saveConfig(config)
        ok(`${key} removed`)
        return
      }
      err(`unknown: alfa config ${sub} (show|path|get|set|unset)`); process.exit(1); return
    }
    // v122 "yolowise": the control state is a SYSTEM, so it gets one command
    // that shows the whole thing. Before this, "did my --yolo take?" was
    // unanswerable from the CLI — the booleans lived in four files and the
    // only honest report was a refusal 40 steps into a run.
    case "yolo": {
      const sub = (positional[1] || "status").toLowerCase()
      if (sub === "on" || sub === "off") {
        const on = sub === "on"
        config.tools = { ...(config.tools || {}), yolo: on }
        if (on) {
          config.tools.unrestricted = true
          config.tools.autoApprove = true
          config.tools.assumeYes = true
        }
        // v124: "run everything" and "inside what" are orthogonal questions.
        // The jail is only ever armed when the owner asks for it by name, so
        // flipping full control on can never silently start a sandbox.
        if (flags.sandbox === true) {
          config.sandbox = { ...(config.sandbox || {}), enabled: on }
        }
        const p = saveConfig(config)
        console.log(`${bold(`tools.yolo = ${on}`)}  ${dim(`(saved to ${p})`)}`)
        console.log(on
          ? "  every layer that can refuse, pause or freeze is now off; the classification, the directive and the critique NOTE all stay visible."
          : "  the governor, the pre-edit critique, the risk ceiling and the scope grants are back in charge (the shell still never refuses — that has been v88 policy since).")
        if (flags.sandbox === true) {
          console.log(`  ${bold(`sandbox.enabled = ${on}`)}  ${dim("(alfa yolo --sandbox: run everything, inside a jail)")}`)
        }
        console.log(dim("  run `alfa yolo` to see the resolved state; --yolo forces it for one process without saving."))
        return
      }
      if (sub !== "status" && sub !== "show") {
        err("usage: alfa yolo [on|off|status]")
        process.exit(1)
        return
      }
      const st = yoloState(config)
      for (const line of formatYolo(st).split("\n")) console.log(line)
      console.log(dim(`\noverride for one process: ${st.yolo ? "alfa --safe …" : "alfa --yolo …"}   env: ALFA_YOLO=0|1`))
      console.log(dim(`pin one layer without touching the rest: alfa config set governor.enforce ${st.governorEnforce ? "\"never\"" : "\"always\""}  ·  alfa config set critique.enforce ${st.critiqueEnforce ? "\"never\"" : "\"always\""}`))
      return
    }
    case "models": {
      // v18: `forge models [provider] [--free]` — list for ANY provider (no
      // need to switch first); --free shows only free models with context
      // sizes; live fetches refresh ~/.forge/models-cache.json for offline
      // use and SmartStart FREE badges.
      const nameArg = positional[1]
      let t = null
      if (nameArg && nameArg !== "list") {
        const cat = getCatalog(nameArg)
        const conf = config.providers?.[nameArg] || {}
        if (!cat && !conf.baseUrl) {
          err(`unknown provider "${nameArg}". available: ${CATALOG.map((c) => c.name).join(", ")} + any in config`)
          process.exit(1); return
        }
        t = { name: nameArg, protocol: cat?.protocol ?? conf.protocol ?? "openai", baseUrl: conf.baseUrl || cat?.baseUrl || "", apiKey: conf.apiKey || envKeyFor(nameArg) || "", cat }
      } else {
        const p = resolveProvider(config)
        if (!p) { err("configure a provider first: alfa onboard"); process.exit(1); return }
        t = { name: p.name, protocol: p.protocol, baseUrl: p.baseUrl, apiKey: p.apiKey, cat: getCatalog(p.name) }
      }
      if (!t.baseUrl) { err(`no baseUrl known for ${t.name} — set it: alfa config set providers.${t.name}.baseUrl <url>`); process.exit(1); return }
      const activeModel = config.providers?.[t.name]?.model || t.cat?.models?.[0] || ""
      if (!JSON_OUT) info(`fetching models from ${t.name} (${t.baseUrl})…`)
      const { models, live, warning, entries } = await listModels({ protocol: t.protocol, baseUrl: t.baseUrl, apiKey: t.apiKey, catalog: t.cat, extraModels: config.providers?.[t.name]?.models })
      if (live && entries?.length) writeModelCache(t.name, entries)
      const metaById = new Map((entries || []).map((e) => [e.id, e]))
      let listed = models
      if (!live) {
        const cached = readModelCache(t.name)
        if (cached?.entries?.length) {
          warn(`${warning ?? "offline"} — using cached list (${new Date(cached.ts).toISOString().slice(0, 16).replace("T", " ")})`)
          listed = cached.entries.map((e) => e.id)
          for (const e of cached.entries) metaById.set(e.id, e)
        } else if (warning) {
          warn(`live list failed: ${warning} — built-in suggestions:`)
        }
      }
      if (JSON_OUT) {
        const rows = listed
          .filter((m) => flags.free !== true || isFreeModelId(m, metaById.get(m)))
          .map((m) => { const e = metaById.get(m); return { id: m, free: isFreeModelId(m, e), context: e?.context ?? null, active: m === activeModel } })
        emitJson({ provider: t.name, live: !!live, count: rows.length, models: rows })
        return
      }
      if (flags.free === true) {
        const shown = listed
          .filter((m) => isFreeModelId(m, metaById.get(m)))
          .sort((a, b) => (metaById.get(b)?.context ?? 0) - (metaById.get(a)?.context ?? 0))
        if (!shown.length) {
          warn(`no free models detected for ${t.name} — on OpenRouter free ids end with ":free"; on APInex they start with "free/" (see: alfa models ${t.name})`)
          return
        }
        console.log(bold(`free models — ${t.name}`) + dim(live ? "  (live)" : "  (cached)"))
        for (const m of shown) {
          const e = metaById.get(m)
          const ctx = e?.context ? dim(`   ~${Math.round(e.context / 1000)}k tok`) : ""
          const nm = e?.name ? dim(`   ${e.name}`) : ""
          console.log(`${m === activeModel ? green("● ") : "  "}${green("FREE")} ${m}${ctx}${nm}`)
        }
        console.log(dim(`${shown.length} free model(s) — set one: alfa use ${t.name} --model <id>`))
        return
      }
      for (const m of listed) {
        const e = metaById.get(m)
        const freeTag = isFreeModelId(m, e) ? green("FREE ") : ""
        const ctxTag = e?.context ? dim(`  ~${Math.round(e.context / 1000)}k`) : ""
        console.log((m === activeModel ? green("● ") : "  ") + freeTag + m + (m === activeModel ? dim("  (active)") : "") + ctxTag)
      }
      console.log(dim(live ? `${listed.length} models (live)` : `${listed.length} suggestions (offline)`))
      return
    }
    case "provider": {
      // v86: first-class custom providers. `forge provider add` registers any
      // OpenAI-compatible endpoint under its own name (not the shared
      // "custom" slot), auto-discovers its model list, probes it and records
      // health — after which autopick, failover, doctor and `forge use` treat
      // it exactly like a built-in.
      const sub = (positional[1] || "").toLowerCase()
      if (sub === "add" || sub === "register") {
        const name = (positional[2] || "").trim().toLowerCase()
        const baseUrl = (positional[3] || flags["base-url"] || "").trim().replace(/\/$/, "")
        if (!name || !/^[a-z0-9][a-z0-9._-]{0,30}$/.test(name)) { err("usage: alfa provider add <name> <baseUrl> [--model m] [--key k] [--protocol openai|anthropic]"); process.exit(1); return }
        if (!baseUrl || !/^https?:\/\//.test(baseUrl)) { err(`usage: alfa provider add ${name} <https://base-url>  (got "${baseUrl || ""}")`); process.exit(1); return }
        if (getCatalog(name)) { err(`"${name}" is a built-in provider — configure it with: alfa config set providers.${name}.apiKey <KEY>`); process.exit(1); return }
        const apiKey = flags.key ? String(flags.key) : (config.providers[name]?.apiKey || "")
        const protocol = flags.protocol ? String(flags.protocol) : (config.providers[name]?.protocol || "openai")
        let model = flags.model ? String(flags.model) : (config.providers[name]?.model || "")
        const entry = { apiKey, baseUrl, protocol }
        // auto-discover: with no --model, ask the endpoint for its model list
        // and keep the first chat-sounding id. Best-effort — a gateway without
        // /models still registers; you just set the model yourself.
        let discovered = []
        if (!model) {
          try {
            process.stdout.write(`  discovering models on ${baseUrl} … `)
            const { entries, models, live } = await listModels({ protocol, baseUrl, apiKey })
            discovered = live ? (entries.length ? entries.map((e) => e.id) : models) : []
            const skip = /^(embed|whisper|tts|dall-e|image|rerank|moderation)/i
            model = discovered.find((id) => !skip.test(id)) || discovered[0] || ""
            console.log(model ? green(`${discovered.length} found — using ${model}`) : yellow("no /models endpoint — set --model"))
          } catch { console.log(yellow("unreachable during discovery — registered anyway")) }
        }
        if (model) entry.model = model
        if (discovered.length) entry.models = discovered.slice(0, 64)
        config.providers[name] = entry
        if (!config.activeProvider) config.activeProvider = name
        saveConfig(config)
        ok(`${name} → ${baseUrl}${model ? dim(`  model ${model}`) : ""}${!config.providers[name].apiKey ? yellow("  (no key yet — alfa provider set-key " + name + " <KEY>") : ""}`)
        // probe immediately so the ✓ tested badge and failover ordering work
        try {
          const r = await probe({ protocol, baseUrl, apiKey, model: model || undefined })
          recordHealth(name, { ok: !!r.ok, ms: r.ms, model, baseUrl })
          console.log(r.ok ? dim(`  probe: ok ${r.ms}ms`) : dim(`  probe: ${r.status ? "HTTP " + r.status + " " : ""}${r.error ?? "fail"} ${r.ms}ms`))
        } catch {}
        console.log(dim(`  switch to it: ${cyan(`alfa use ${name}`)}`))
        return
      }
      if (sub === "remove" || sub === "rm") {
        const name = (positional[2] || "").trim().toLowerCase()
        if (!name || !config.providers[name]) { err(`no such configured provider: ${name || "(none)"}`); process.exit(1); return }
        if (getCatalog(name)) { err(`${name} is built-in — it stays in the catalog; use "alfa config unset providers.${name}" to clear its settings`); process.exit(1); return }
        delete config.providers[name]
        if (config.activeProvider === name) config.activeProvider = ""
        saveConfig(config)
        ok(`${name} removed`)
        return
      }
      if (sub === "set-key" || sub === "key") {
        const name = (positional[2] || "").trim().toLowerCase()
        const key = positional.slice(3).join(" ")
        if (!name || !key || !config.providers[name]) { err("usage: alfa provider set-key <name> <KEY>"); process.exit(1); return }
        config.providers[name].apiKey = key
        saveConfig(config)
        ok(`apiKey for ${name} = ${maskKey(key)}  (saved to ${USER_CONFIG_PATH})`)
        return
      }
      if (sub === "test" || sub === "probe") {
        const names = positional[2] ? [positional[2].toLowerCase()] : Object.keys(config.providers || {})
        if (!names.length) { warn("no providers configured"); return }
        let okN = 0
        for (const name of names) {
          const p = buildProvider(config, name)
          if (!p) { err(`${name}: not usable (no baseUrl or missing key)`); continue }
          process.stdout.write(`  ${bold(name.padEnd(15))} ${dim((p.model || "?").padEnd(28))} `)
          const r = await probe({ protocol: p.protocol, baseUrl: p.baseUrl, apiKey: p.apiKey, model: p.model })
          recordHealth(name, { ok: !!r.ok, ms: r.ms, model: p.model, baseUrl: p.baseUrl })
          if (r.ok) { okN++; console.log(green(`ok  ${r.ms}ms`)) }
          else console.log(red(`fail ${r.ms}ms  ${r.status ? "HTTP " + r.status + " " : ""}${r.error ?? ""}`))
        }
        console.log(dim(`  ${okN}/${names.length} probe(s) ok — health feeds failover ordering (fastest first)`))
        return
      }
      if (sub === "list" || sub === "") { /* list == `forge providers` */ }
      else { err(`unknown: alfa provider ${sub} (add|remove|set-key|test|list)`); process.exit(1); return }
      console.log(bold("providers  (✓ = key set, ● = active)"))
      for (const c of CATALOG) {
        const set = config.providers[c.name]?.apiKey || (c.envKey && process.env[c.envKey])
        const active = config.activeProvider === c.name ? green(" ●") : ""
        console.log(`  ${bold(c.name.padEnd(15))} ${dim(c.label.padEnd(26))} ${set ? green("✓") : dim("·")}${active}`)
      }
      for (const [name, conf] of Object.entries(config.providers || {})) {
        if (getCatalog(name)) continue
        const active = config.activeProvider === name ? green(" ●") : ""
        console.log(`  ${bold(name.padEnd(15))} ${dim(String(conf.baseUrl || "custom").padEnd(26))} ${conf.apiKey ? green("✓") : dim("·")}${active}`)
      }
      return
    }
    case "providers": {
      console.log(bold("providers  (✓ = key set, ● = active)"))
      for (const c of CATALOG) {
        const set = config.providers[c.name]?.apiKey || (c.envKey && process.env[c.envKey])
        const active = config.activeProvider === c.name ? green(" ●") : ""
        console.log(`  ${bold(c.name.padEnd(15))} ${dim(c.label.padEnd(26))} ${set ? green("✓") : dim("·")}${active}`)
      }
      for (const [name, conf] of Object.entries(config.providers || {})) {
        if (getCatalog(name)) continue
        const active = config.activeProvider === name ? green(" ●") : ""
        console.log(`  ${bold(name.padEnd(15))} ${dim(String(conf.baseUrl || "custom").padEnd(26))} ${conf.apiKey ? green("✓") : dim("·")}${active}`)
      }
      return
    }
    case "sessions": {
      // v20.2 (P1-6): --search "text" finds sessions by title/summary/content
      const query = typeof flags.search === "string" ? flags.search
        : (flags.search === true ? positional.slice(1).join(" ") : "")
      if (flags.search !== undefined) {
        if (!query) { err('usage: alfa sessions --search "text"'); process.exit(1); return }
        const hits = searchSessions(query)
        if (JSON_OUT) { emitJson({ query, count: hits.length, sessions: hits }); return }
        if (!hits.length) { warn(`no sessions match "${query}"`); return }
        console.log(bold(`sessions matching "${query}" (${hits.length})`))
        hits.forEach((s, i) => {
          const age = Math.round((Date.now() - (s.ts || Date.now())) / 60000)
          const ageStr = age < 60 ? `${age}m ago` : `${Math.round(age / 60)}h ago`
          console.log(`  ${bold(String(i + 1).padStart(2))}. ${dim(s.id)}  ${cyan((s.provider || "?") + "/" + (s.model || "?"))}  ${dim(`${s.turns} turns • ${ageStr}`)}${s.title ? dim("  " + s.title.slice(0, 40)) : ""}`)
          if (s.snippet) console.log(dim(`      …${s.snippet}…`))
        })
        console.log(dim("  resume a match: alfa resume <id>"))
        return
      }
      const listed = listSessions(JSON_OUT ? 999 : 15)
      if (JSON_OUT) { emitJson({ count: listed.length, sessions: listed }); return }
      if (!listed.length) { warn("no saved sessions yet — they are auto-saved as you chat"); return }
      console.log(bold(`sessions (${listed.length} newest) — ${path.join(DEFAULT_DIR, "sessions")}`))
      listed.forEach((s, i) => {
        const age = Math.round((Date.now() - (s.ts || Date.now())) / 60000)
        const ageStr = age < 60 ? `${age}m ago` : `${Math.round(age / 60)}h ago`
        const title = s.title ? dim(`  ${s.title.slice(0, 44)}`) : ""
        console.log(`  ${bold(String(i + 1).padStart(2))}. ${dim(s.id ?? s.file)}  ${cyan((s.provider || "?") + "/" + (s.model || "?"))}  ${dim(`${s.turns} turns • ${ageStr}`)}${title}`)
      })
      console.log(dim("  resume: alfa resume <n|id>  •  search: alfa sessions --search \"text\"  •  last: alfa chat --continue"))
      return
    }
    case "skill": {
      const sub = (positional[1] || "").toLowerCase()
      // v99 loopwise: local skill search + curated GitHub skill-repo
      // recommendations — discovery used to be prompt-name-only.
      if (sub === "search") {
        const query = positional.slice(2).join(" ").trim()
        if (!query) { err("usage: alfa skill search <query>"); process.exit(1); return }
        const { indexSkills, resolveSkillsDir } = await import("./skills.js")
        const { searchSkills } = await import("./skillregistry.js")
        const dir = resolveSkillsDir(config.skills?.dir)
        const idx = indexSkills(dir)
        const results = searchSkills(query, idx)
        if (JSON_OUT) { emitJson({ query, dir, results }); return }
        console.log(bold(`Skill search — "${query}" (${results.length} match(es) in ${idx.length} indexed)`))
        for (const r of results) console.log(`  ${green(String(Math.round(r.score)).padStart(3))}  ${cyan(r.name.padEnd(28))} ${dim(String(r.desc ?? "").slice(0, 70))}`)
        if (!results.length) console.log(dim("  (nothing matched — try: alfa skill recommend <topic>)"))
        else console.log(dim("  agents load these by name via the load_skill tool; verify: alfa skills --check"))
        return
      }
      if (sub === "recommend") {
        const query = positional.slice(2).join(" ").trim()
        const { recommendRepos, githubSearchUrl } = await import("./skillregistry.js")
        const repos = recommendRepos(query)
        if (JSON_OUT) { emitJson({ query, repos, webSearch: githubSearchUrl(query) }); return }
        console.log(bold(`Recommended skill repos${query ? ` for "${query}"` : ""} — curated, best-known`))
        for (const r of repos) {
          console.log(`\n  ${cyan(r.repo)}${r.score ? dim(`  (match ${r.score})`) : ""}`)
          console.log(dim(`      ${r.desc}`))
          for (const e of r.examples) console.log(`      ${green("•")} ${e.name.padEnd(24)} ${dim(e.url)}`)
        }
        console.log(`\n  ${dim("download one:")} alfa skill download <raw-SKILL.md-url>`)
        console.log(`  ${dim("find more on the web:")} ${githubSearchUrl(query)}`)
        console.log(dim("  downloads are SSRF-guarded and go through verify → activate before an agent can use them"))
        return
      }
      if (!sub || sub === "list" || sub === "downloads") {
        const code = await runSkillDownload([])
        if (code) process.exit(code)
        return
      }
      if (sub === "download") {
        const code = await runSkillDownload(positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (sub === "verify") {
        const code = await runVerify("skill", positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (sub === "learn") {
        const code = await runLearn(positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (sub === "ttl") {
        const code = await runTtl(positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (sub === "promote" || sub === "rollback") {
        const name = positional[2]
        if (!name) { err(`usage: alfa skill ${sub} <name>`); process.exit(1); return }
        const { promoteSkill, rollbackSkill } = await import("./evolve.js")
        const r = sub === "promote" ? promoteSkill(process.cwd(), name) : rollbackSkill(process.cwd(), name)
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(sub === "promote"
          ? `promoted ${r.name} → ACTIVE${r.predecessor ? ` (superseded ${r.predecessor})` : ""}`
          : `rolled back ${r.name} → SUPERSEDED, restored ${r.restored}`)
        return
      }
      if (sub === "autopromote") {
        const name = positional[2]
        if (!name) { err("usage: alfa skill autopromote <name>"); process.exit(1); return }
        const { autoPromote } = await import("./promote.js")
        const r = autoPromote(name, { cwd: process.cwd() })
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error || "gates failed"); process.exit(1); return }
        ok(`auto-promoted ${r.name} → ACTIVE${r.already ? " (already)" : ""}`)
        return
      }
      if (sub === "caps") {
        const name = positional[2]
        if (!name) { err("usage: alfa skill caps <name>"); process.exit(1); return }
        const { extractCapabilities } = await import("./caps.js")
        const { skillMdPath, readDownloadedSkill } = await import("./skilldl.js")
        const { readLearnedSkill } = await import("./evolve.js")
        let md = readDownloadedSkill(name) || readLearnedSkill(process.cwd(), name)
        if (!md) {
          try { md = fs.readFileSync(skillMdPath(name), "utf8") } catch { md = "" }
        }
        const r = extractCapabilities(md, { name })
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        console.log(bold(`caps ${r.identity || name}`))
        for (const c of r.capabilities) console.log(`  • ${c}`)
        if (r.workflow) console.log(dim(`  workflow: ${String(r.workflow).slice(0, 160)}`))
        return
      }
      if (sub === "ingest") {
        const src = positional[2]
        if (!src) { err("usage: alfa skill ingest <zip|folder|SKILL.md | https-url>"); process.exit(1); return }
        const { acquireSkills, formatDownloadReport } = await import("./skilldl.js")
        const [r] = await acquireSkills([src])
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        console.log(formatDownloadReport(r))
        return
      }
      if (sub === "evidence") {
        const name = positional[2]
        if (!name) { err("usage: alfa skill evidence <name>"); process.exit(1); return }
        const { readSkillEvidence, evidenceIsFresh } = await import("./skilldl.js")
        const ev = readSkillEvidence(name)
        if (!ev) { err(`no evidence for "${name}"`); process.exit(1); return }
        const fresh = evidenceIsFresh(name)
        if (JSON_OUT) { emitJson({ name, fresh, evidence: ev }); return }
        console.log(bold(`evidence ${name}`) + dim(`  ${fresh ? "fresh" : "stale/missing fingerprint"}`))
        console.log(`  kind: ${ev.kind}  v${ev.evidenceVersion || ev.v || 1}  ok=${ev.ok === true}`)
        if (ev.sourceFingerprint) console.log(`  fingerprint: ${String(ev.sourceFingerprint).slice(0, 16)}…`)
        for (const r of ev.results || []) {
          console.log(`  ${r.status || (r.ok ? "PASS" : "FAIL")}  ${r.cmd || ""}`)
        }
        return
      }
      if (sub === "benchmark") {
        const name = positional[2]
        if (!name) { err("usage: alfa skill benchmark <name>"); process.exit(1); return }
        const { benchmarkSkill } = await import("./skilldl.js")
        const r = benchmarkSkill(name)
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        const m = r.metrics || {}
        console.log(bold(`benchmark ${r.name}`) + dim(`  ${r.kind}`))
        if (m.status === "UNKNOWN") console.log(dim(`  ${r.reason || "UNKNOWN — not invented"}`))
        else {
          console.log(`  successRate ${m.successRate}  failureRate ${m.failureRate}  medianMs ${m.medianDurationMs}`)
          console.log(dim("  tokens/interventions UNKNOWN unless measured"))
        }
        return
      }
      if (sub === "variant") {
        const skill = positional[2]
        const strat = positional[3]
        if (!skill || !strat) { err("usage: alfa skill variant <name> <strategy>"); process.exit(1); return }
        const { variantFromSkill } = await import("./variant.js")
        const r = variantFromSkill(process.cwd(), skill, strat)
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(`variant ${r.name}  ${r.strategy} v${r.version}  ${r.lifecycle}${r.reused ? " (reused)" : ""}`)
        return
      }
      err(`unknown: alfa skill ${sub} — use: alfa skill download <https-url | local zip/folder/SKILL.md> | alfa skill verify <name|all> | alfa skill learn <name> | alfa skill ttl <name> [<ms>] | alfa skill promote <name> | alfa skill rollback <name> | alfa skill ingest <zip|folder|SKILL.md|url> | alfa skill evidence <name> | alfa skill benchmark <name> | alfa skill variant <name> <strategy> | alfa skill autopromote <name> | alfa skill caps <name>`)
      process.exit(1)
      return
    }
    case "tool": {
      const sub = (positional[1] || "").toLowerCase()
      if (!sub || sub === "list" || sub === "downloads") {
        const code = await runToolDownload([])
        if (code) process.exit(code)
        return
      }
      if (sub === "download") {
        const code = await runToolDownload(positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (sub === "verify") {
        const code = await runVerify("tool", positional.slice(2))
        if (code) process.exit(code)
        return
      }
      // v97 §35: the created-tool lifecycle, wired. design/implement/verify/
      // activate exist since v93 — these commands make them REACHABLE without
      // a test harness. An unverified tool is NEVER activated (the module
      // itself enforces that; the CLI just exposes the pipeline).
      if (sub === "life" || sub === "created") {
        const { listToolLife } = await import("./toolcreate.js")
        const list = listToolLife(process.cwd())
        if (JSON_OUT) { emitJson({ tools: list }); return }
        if (!list.length) { info('no created tools yet — have one made: alfa tool make "<what it should do>"'); return }
        console.log(bold(`created tools (${list.length})`))
        for (const t of list) {
          console.log(`  ${t.lifecycle === "ACTIVE" ? green("●") : t.verified ? cyan("◆") : yellow("○")} ${cyan(t.name.padEnd(28))} ${dim(`${t.lifecycle}${t.verified ? " • verified" : ""}`)} ${dim(String(t.description ?? "").slice(0, 60))}`)
        }
        return
      }
      // making, trying and approving a tool (toolmake.js, toolcreate.js).
      // Approval needs a person at a terminal: there is no flag for it, so an
      // agent running this command cannot approve its own tool.
      if (["make", "create", "activate", "deactivate", "rollback", "test", "show"].includes(sub)) {
        const tc = await import("./toolcreate.js")
        const { makeTool, formatTool } = await import("./toolmake.js")
        const { canAsk, confirmUser } = await import("./ask.js")
        const cwd = process.cwd()
        const stop = (r) => { const why = r.reason ?? (r.blocked ?? []).join("; "); if (JSON_OUT) emitJson(r); else err(why || `${sub} failed`); process.exit(1) }
        const keyOf = (name) => Object.keys(tc.loadToolLife(cwd).tools).find((k) => k.startsWith(`${name}@`)) ?? name
        const approve = async (key) => {
          const rec = tc.readToolRecord(cwd, key)
          if (!rec) return stop({ ok: false, blocked: [`no tool named ${key} — alfa tool life lists them`] })
          const needs = tc.needsOf(rec)
          if (!JSON_OUT) console.log("\n" + formatTool(rec, needs))
          if (rec.verification?.passed !== true) return stop({ ok: false, blocked: ["it did not pass its examples, so it cannot be used"] })
          if (JSON_OUT || !canAsk()) {
            if (sub === "activate") return stop({ ok: false, needsApproval: true, blocked: [`a person has to approve this at a terminal: alfa tool activate ${rec.name}`] })
            info(`it waits for your yes: alfa tool activate ${rec.name}`); return
          }
          console.log(dim(`  code     ${path.join(tc.toolFolder(cwd), rec.file)}`))
          if (!(await confirmUser("Use this tool in this project?"))) { tc.refuseTool(cwd, key); info("not used. To change your mind: alfa tool activate " + rec.name); return }
          const allow = []
          for (const n of needs) if (await confirmUser(`Allow it to ${n.text}?${rec.denied?.[n.id] ? " (you said no before)" : ""}`)) allow.push(n.id)
          const r = tc.activateTool(cwd, key, { approved: true, allow })
          if (!r.ok) return stop(r)
          ok(`${r.name} v${r.version ?? rec.version} is ready; Alfa can use it from the next message`)
        }
        if (sub === "make" || sub === "create") {
          const want = (sub === "create" && positional[3] ? positional[3] : positional.slice(2).join(" ")).trim()
          const name = sub === "create" && positional[3] ? positional[2] : typeof flags.name === "string" ? flags.name : null
          if (!want) return stop({ ok: false, reason: 'usage: alfa tool make "<what it should do>" [--in <file> --out <file with the right answer>]... [--name <name>]' })
          const ins = [].concat(flags.in ?? []), outs = [].concat(flags.out ?? []), examples = []
          if (ins.length !== outs.length || [...ins, ...outs].some((f) => typeof f !== "string")) return stop({ ok: false, reason: "give --in and --out in pairs: an input file and the file with its right answer" })
          try {
            for (const [i, f] of ins.entries()) {
              const text = fs.readFileSync(outs[i], "utf8")
              let expect = text
              if (/\.json$/i.test(outs[i])) expect = JSON.parse(text)
              examples.push({ files: { [path.basename(f)]: fs.readFileSync(f, "utf8") }, expect })
            }
          } catch (e) { return stop({ ok: false, reason: `could not read the example: ${e?.message ?? e}` }) }
          const p = needProvider(await onboardIfMissing(config))
          if (!p) return
          const id = name ?? tc.toolNameFor(want)
          const r = await makeTool({
            cwd, want, name: id, examples, provider: p, replace: tc.readToolRecord(cwd, id)?.lifecycle === "ACTIVE",
            onEvent: JSON_OUT ? null : (e) => console.log(dim(`  · ${e.type === "design" ? "designing it, with examples" : e.type === "code" ? "writing the code" : e.type === "repair" ? `repair ${e.n}` : e.ok ? "every example is right" : `${(e.evidence?.examples ?? []).filter((x) => !x.passed).length || "some"} example(s) wrong`}…`)),
          })
          if (!r.ok) return stop(r)
          if (JSON_OUT) { emitJson({ ok: true, name: r.name, version: r.version, lifecycle: r.lifecycle, attempts: r.attempts, file: r.file, next: `alfa tool activate ${r.name}` }); return }
          await approve(r.key)
          return
        }
        const name = positional[2]
        if (!name) return stop({ ok: false, reason: `usage: alfa tool ${sub} <name>` })
        if (sub === "activate") { await approve(keyOf(name)); return }
        if (sub === "show") { const rec = tc.readToolRecord(cwd, keyOf(name)); if (!rec) return stop({ ok: false, blocked: [`no tool named ${name}`] }); if (JSON_OUT) emitJson(rec); else console.log(formatTool(rec, tc.needsOf(rec))); return }
        const r = sub === "deactivate" ? tc.deactivateTool(cwd, name) : sub === "rollback" ? tc.rollbackTool(cwd, name) : await tc.verifyTool(cwd, keyOf(name))
        if (!r.ok && sub !== "test") return stop(r)
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (sub === "test") { const rec = tc.readToolRecord(cwd, keyOf(name)); if (!rec) return stop(r); console.log(formatTool(rec, tc.needsOf(rec))); if (!r.ok) process.exit(1); return }
        ok(sub === "rollback" ? `${name} is back at v${r.version} (was v${r.from})` : `${name} is off`)
        return
      }
      err(`unknown: alfa tool ${sub} — use: alfa tool download <https-url> | alfa tool verify <name|all> | alfa tool life | alfa tool make "<what it should do>" | alfa tool show|test|activate|deactivate|rollback <name>`)
      process.exit(1)
      return
    }
    case "caps": {
      // v97 §33: the unified capability ladder, user-facing. Resolves one
      // capability across native tools → skills → MCP → created tools and says
      // honestly when nothing provides it.
      const cap = positional[1]
      if (!cap) { err('usage: alfa caps <capability>   (e.g. alfa caps test_execution)'); process.exit(1); return }
      const { createRegistry, capabilityLadder, capabilityCoverage, capabilitiesImpliedByTask, CAPABILITY } = await import("./capabilities.js")
      const { indexSkills, resolveSkillsDir } = await import("./skills.js")
      const { mergeLearnedSkills } = await import("./evolve.js")
      const { cachedInventoryTools } = await import("./mcp.js")
      const { listToolLife } = await import("./toolcreate.js")
      const reg = createRegistry({ config })
      const idx = (() => {
        try { const dir = resolveSkillsDir(config.skills?.dir); return dir ? mergeLearnedSkills(indexSkills(dir), process.cwd()) : [] } catch { return [] }
      })()
      const mcpTools = cachedInventoryTools()
      const created = listToolLife(process.cwd())
      const ladder = capabilityLadder({ registry: reg, capability: cap, skills: idx, mcpTools, createdTools: created })
      if (JSON_OUT) { emitJson(ladder); return }
      console.log(bold(`capability: ${cap}`))
      for (const t of ladder.tiers) {
        const label = { native: "1. native tools", skill: "2. skills", mcp: "3. MCP", created: "4. created tools" }[t.source]
        if (t.items.length) {
          console.log(`  ${green("✓")} ${label}`)
          for (const i of t.items.slice(0, 4)) console.log(dim(`     ${i.name}${i.server ? ` (${i.server})` : ""}${i.risk ? ` risk=${i.risk}` : ""}${i.verified === true ? " • verified" : ""}`))
        } else {
          console.log(`  ${dim("·")} ${dim(label + " — none")}`)
        }
      }
      if (ladder.gap) {
        console.log(yellow(`  ✗ GAP: ${ladder.recommendation}`))
        console.log(dim("  known capabilities: " + Object.values(CAPABILITY).join(", ")))
      } else {
        ok(ladder.recommendation)
      }
      return
    }
    case "skills": {
      if (positional[1] === "download") {
        const code = await runSkillDownload(positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (positional[1] === "verify") {
        const code = await runVerify("skill", positional.slice(2))
        if (code) process.exit(code)
        return
      }
      if (positional[1] === "learn") {
        const code = await runLearn(positional.slice(2))
        if (code) process.exit(code)
        return
      }
      const { indexVerifiedSkills, readDownloadedSkill } = await import("./skilldl.js")
      const extra = indexVerifiedSkills()
      const dir = resolveSkillsDir(config.skills?.dir)
      if (!dir && !extra.length) { err("no skills directory found (looked in ./skills, repo root, <data>/skills)"); process.exit(1); return }
      // v20.2 (P2-5): forge skills --check | forge skills check — validate all skills
      if (flags.check !== undefined || positional[1] === "check") {
        if (!dir) { err("no skills directory found"); process.exit(1); return }
        const rep = checkSkills(dir)
        if (JSON_OUT) { emitJson({ dir, ...rep, downloads: extra }); process.exit(rep.failed ? 1 : 0); return }
        console.log(bold(`skill check (${rep.total}) — ${dir}`))
        for (const s of rep.skills) {
          if (s.ok) console.log(`  ${green("✓")} ${cyan(s.name.padEnd(30))} ${dim(s.sizeKB + " KB")}`)
          else {
            console.log(`  ${red("✗")} ${cyan(s.name.padEnd(30))} ${dim(s.sizeKB + " KB")}`)
            for (const iss of s.issues) console.log(`      ${red("•")} ${iss}`)
          }
        }
        if (extra.length) {
          console.log(dim(`  ${extra.length} verified download(s) — alfa skill verify already passed`))
          for (const s of extra) console.log(`  ${green("✓")} ${cyan((s.name || "").padEnd(30))} ${dim("verified download")}`)
        }
        if (rep.failed) { err(`${rep.failed} of ${rep.total} skill(s) have issues`); process.exit(1); return }
        ok(`all ${rep.total} skills valid`)
        return
      }
      const sub = positional[1]
      if (sub && sub !== "list") {
        const md = (dir ? loadSkill(dir, sub) : null) || readDownloadedSkill(sub)
        if (!md) { err(`skill "${sub}" not found`); process.exit(1); return }
        console.log(md)
        return
      }
      const idx = dir ? indexSkills(dir) : []
      if (JSON_OUT) { emitJson({ dir, skills: idx, downloads: extra }); return }
      console.log(bold(`skills (${idx.length})`) + (dir ? dim(`  — ${dir}`) : ""))
      for (const s of idx) console.log(`  ${cyan(s.name.padEnd(32))} ${dim(s.desc)}`)
      if (extra.length) {
        console.log(dim(`verified downloads (${extra.length}) — load_skill / alfa skills <name>`))
        for (const s of extra) console.log(`  ${cyan((s.name || "").padEnd(32))} ${dim((s.desc || "verified download").slice(0, 60))}`)
      }
      return
    }
    case "plan": {
      // forge plan [list] | show <n|slug> | apply <n|slug>
      const sub = (positional[1] || "list").toLowerCase()
      if (sub === "list") {
        const plans = listPlans(process.cwd())
        if (!plans.length) { warn('no saved plans yet — run: alfa agent --plan "task"'); return }
        console.log(bold(`plans (${plans.length}) — ${path.relative(process.cwd(), path.dirname(plans[0].file))}`))
        plans.forEach((pl, i) => {
          const age = Math.round((Date.now() - pl.mtime) / 60000)
          const ageStr = age < 60 ? `${age}m ago` : `${Math.round(age / 60)}h ago`
          // V5: lifecycle and checklist progress, from the plan's durable state
          const st = loadPlanState(pl.slug, process.cwd())
          const prog = st ? planProgress(st) : null
          const stateStr = st ? `  ${st.status}${prog.total ? ` ${prog.completed + prog.skipped}/${prog.total}` : ""}` : ""
          console.log(`  ${bold(String(i + 1).padStart(2))}. ${cyan(pl.slug)}  ${dim(ageStr)}${stateStr ? dim(stateStr) : ""}${pl.title ? "  " + dim(pl.title.slice(0, 50)) : ""}`)
        })
        console.log(dim("  show: alfa plan show <n|slug>  •  execute: alfa plan apply <n|slug>"))
        return
      }
      if (sub === "show") {
        const r = readPlan(positional[2], process.cwd())
        if (!r.ok) { err(r.error); process.exit(1); return }
        console.log(renderMarkdown(r.text))
        // V5: the checklist as the runtime recorded it
        const st = loadPlanState(r.slug, process.cwd())
        if (st?.steps?.length) {
          const prog = planProgress(st)
          console.log(bold(`checklist — ${st.status}, ${prog.completed + prog.skipped}/${prog.total} resolved`) + dim(`  (${st.planId})`))
          for (const [i, x] of st.steps.entries()) {
            const mark = x.state === "COMPLETED" ? green("[x]") : x.state === "SKIPPED_WITH_REASON" ? dim("[-]") : x.state === "FAILED" || x.state === "BLOCKED" ? red("[!]") : x.state === "RUNNING" ? yellow("[~]") : "[ ]"
            console.log(`  ${mark} ${i + 1}. ${x.goal}${x.reason ? dim(` — ${x.reason}`) : ""}${x.state === "COMPLETED" && x.evidence && x.evidence.observed === false ? dim("  (no tool activity recorded for it)") : ""}`)
          }
        }
        return
      }
      if (sub === "apply") {
        const r = readPlan(positional[2], process.cwd())
        if (!r.ok) { err(r.error); process.exit(1); return }
        const cfg = await onboardIfMissing(config)
        const p = needProvider(cfg)
        if (!p) return
        if (flags.cwd) process.chdir(path.resolve(String(flags.cwd)))
        const task = `Execute the following implementation plan step by step. Verify each step (run tests/builds) before moving on, and keep edits minimal.\n\n${r.text}`
        const bound = await bindInvocationSource(task)
        if (!bound.ok) { err(sourceFailureText(bound)); process.exit(1); return }
        console.log(dim(`alfa plan apply — ${bold(r.slug)} • provider: ${p.name}/${p.model}`))
        console.log()
        const t0 = Date.now()
        const { createAgentConsole } = await loadAgentView()
        const { runAgent } = await loadAgent()
        const con = await createAgentConsole({ provider: p.name, model: p.model, cwd: process.cwd() })
        // V5: applying a plan approves it, and the run carries it out as a
        // checklist the runtime tracks (and the completion gate enforces)
        let planRef = null
        try { const st = recordPlan({ slug: r.slug, text: r.text, status: PLAN_LIFECYCLE.APPROVED, cwd: process.cwd() }); if (st?.steps?.length) planRef = { slug: r.slug, cwd: process.cwd() } } catch { planRef = null }
        let res
        try { res = await runAgent({ config: cfg, provider: p, task, plan: planRef, onEvent: con.onEvent, deep: flags.deep === true ? true : undefined, signal: con.signal }) }
        catch (e) {
          if (con.tty) { con.finish(null, e?.name === "AbortError" ? { aborted: true } : { error: e?.message ?? String(e) }); con.stop(); process.exit(e?.name === "AbortError" ? 130 : 1) }
          throw e
        }
        if (con.tty) { con.finish(res, { elapsedMs: Date.now() - t0 }); con.stop() }
        else {
          console.log()
          console.log(bold(green("── result " + "─".repeat(50))))
          console.log(renderMarkdown(res.text))
          console.log(dim(`  ${res.steps} steps • ${res.toolLog.length} tool calls • ${((Date.now() - t0) / 1000).toFixed(1)}s`))
          if (res.wrote && res.runId) console.log(dim(`  undo this whole run: ${cyan("alfa undo --run")}`))
        }
        if (planRef) {
          const st = loadPlanState(r.slug, process.cwd())
          if (st) { const prog = planProgress(st); console.log(dim(`  plan ${r.slug}: ${st.status} — ${prog.completed + prog.skipped}/${prog.total} step(s) resolved${prog.open.length ? `; open: ${prog.open.map((x) => x.id.slice(1)).join(", ")} (alfa plan apply ${r.slug} continues it)` : ""}`)) }
        }
        await notifyIfUnattended(res, t0, task)
        debugRunSummary(res)
        return
      }
      err(`unknown: alfa plan ${sub} — use list | show <n|slug> | apply <n|slug>`)
      process.exit(1)
      return
    }
    case "memory": {
      // forge memory [list] | add <text> | forget <n> | clear | prune
      //   --project = the current project's tier (default: global)
      //   --all     = both tiers (list only)
      const sub = (positional[1] || "list").toLowerCase()
      const tier = flags.project ? "project" : "global"
      const cwd = process.cwd()
      const showTier = (t) => {
        const entries = memoryEntries(t, cwd)
        console.log(bold(`${t} memory`) + dim(`  (${entries.length}) — ${memoryPathFor(t, cwd)}`))
        if (!entries.length) { console.log(dim("  (empty)")); return }
        entries.forEach((e, i) => {
          const text = e.text.replace(/\n\s*/g, " ⏎ ")
          // V5: the provenance CLASS, including for an entry that has none
          const prov = dim(`  [${provenanceClass(e.provenance)}${e.provenance?.source ? `:${e.provenance.source}` : ""}${e.provenance?.at ? " " + e.provenance.at.slice(0, 10) : ""}]`)
          console.log(`  ${bold(String(i + 1).padStart(3))}. ${text.slice(0, 100)}${text.length > 100 ? dim("…") : ""}${prov}`)
        })
      }
      if (sub === "list") {
        if (JSON_OUT) {
          // entries stay plain strings (v20 contract); provenance is a parallel array
          const dump = (t) => memoryEntries(t, cwd).map((e) => e.text)
          const prov = (t) => memoryEntries(t, cwd).map((e) => e.provenance ?? null)
          emitJson(flags.all ? { global: dump("global"), project: dump("project"), provenance: { global: prov("global"), project: prov("project") } } : { tier, entries: dump(tier), provenance: prov(tier) })
          return
        }
        if (flags.all) { showTier("global"); console.log(); showTier("project") }
        else showTier(tier)
        console.log(dim("  add: alfa memory add \"note\" [--project]  •  remove: alfa memory forget <n>  •  clear: alfa memory clear"))
        return
      }
      if (sub === "add") {
        const text = positional.slice(2).join(" ").trim() || (typeof flags.text === "string" ? flags.text : "")
        if (!text) { err('nothing to add — alfa memory add "your note" [--project]'); process.exit(1); return }
        const r = appendMemory(tier, text, cwd, { source: "cli" })
        if (!r.ok) { err(`could not save: ${r.error}`); process.exit(1); return }
        ok(r.deduped ? `already in ${tier} memory (no duplicate added)` : `saved to ${tier} memory`)
        return
      }
      if (sub === "forget") {
        const r = forgetMemory(tier, positional[2], cwd)
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(`forgot from ${tier} memory: ${String(r.removed).slice(0, 80)}`)
        return
      }
      if (sub === "clear") {
        const r = clearMemory(tier, cwd)
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(`cleared ${tier} memory (${r.removed} entr${r.removed === 1 ? "y" : "ies"} removed)`)
        return
      }
      if (sub === "prune") {
        const r = pruneMemory(tier, cwd)
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(r.removed ? `pruned ${r.removed} oldest entr${r.removed === 1 ? "y" : "ies"} from ${tier} memory` : `${tier} memory already within limit`)
        return
      }
      if (sub === "consolidate") {
        const { consolidateMemory } = await import("./memory.js")
        const { consolidateLessons } = await import("./lessons.js")
        const mem = consolidateMemory(tier, cwd)
        const les = consolidateLessons(cwd)
        if (JSON_OUT) { emitJson({ memory: mem, lessons: les }); return }
        ok(`memory ${mem.before}→${mem.after}  lessons ${les.before}→${les.after} (provenance kept)`)
        return
      }
      err(`unknown: alfa memory ${sub} — use list | add | forget <n> | clear | prune | consolidate`)
      process.exit(1)
      return
    }
    case "data": {
      // forge data [status] | gaps | reset gaps | prune [--dry-run] | migrate [--remove-old]
      // Inspect the Forge-owned data root (FORGE_HOME, else forge's own
      // folder — datadir.js). Never walks the user project. Does not invent a
      // second store.
      const { dataStatus, formatDataStatus, loadGapStats, clearGapStats, gapStatsPath } = await import("./knowgap.js")
      const cwd = process.cwd()
      const sub = (positional[1] || "status").toLowerCase()
      if (sub === "status") {
        const s = dataStatus(cwd)
        if (JSON_OUT) { emitJson(s); return }
        console.log(formatDataStatus(s))
        console.log(dim("  gaps: alfa data gaps  •  reset gaps: alfa data reset gaps"))
        return
      }
      if (sub === "gaps") {
        const g = loadGapStats(cwd)
        const domains = Object.values(g.domains || {})
        if (JSON_OUT) { emitJson({ project: g, count: domains.length }); return }
        if (!domains.length) {
          console.log(dim("no gap assessments stored for this project"))
          return
        }
        console.log(bold(`knowgap`) + dim(`  (${domains.length}) — ${gapStatsPath(cwd)}`))
        for (const d of domains.sort((a, b) => (b.lastSeen ?? 0) - (a.lastSeen ?? 0)).slice(0, 16)) {
          console.log(`  ${bold(d.id)}  ${d.impact || "?"}  ${d.status || "?"}  ${dim(d.lifecycle || "")}  ${dim(d.evidence || "")}`)
        }
        return
      }
      if (sub === "migrate") {
        // move an older forge's ~/.forge into forge's own data folder, and its
        // API keys into the keys file (datamigrate.js)
        const { migrateLegacyData, formatMigration } = await import("./datamigrate.js")
        const { legacyDataDir, legacyKeysFilePath } = await import("./datadir.js")
        const { KEYS_PATH } = await import("./config.js")
        let r
        try { r = migrateLegacyData({ from: legacyDataDir(), to: DEFAULT_DIR, keysFile: KEYS_PATH, oldKeysFile: legacyKeysFilePath(), removeOld: flags["remove-old"] === true }) }
        catch (e) { err(`migrate failed: ${e?.message ?? e}`); process.exit(1); return }
        if (JSON_OUT) { emitJson(r); return }
        console.log(formatMigration(r))
        if (r.conflicts.length) process.exitCode = 1
        return
      }
      if (sub === "prune") {
        // V5: project state whose project directory is gone (owner known,
        // idle, no unfinished task) — the same pass forge runs once a day
        const { pruneProjects, PROJECT_IDLE_DAYS } = await import("./memory.js")
        const dry = flags["dry-run"] === true
        const r = pruneProjects({ dryRun: dry })
        if (JSON_OUT) { emitJson(r); return }
        console.log(bold(`project state${dry ? " (dry run)" : ""}`) + dim(`  ${r.pruned.length} ${dry ? "would be " : ""}removed · ${r.kept} kept · ${r.unknownOwner} with no recorded owner (kept) · ${r.protected.length} protected by an unfinished task`))
        for (const x of r.pruned) console.log(`  ${dry ? "would remove" : "removed"} ${dim(x.dir)}  ${dim(`(${x.root} is gone, idle > ${PROJECT_IDLE_DAYS}d)`)}`)
        for (const x of r.protected) console.log(`  kept ${dim(x.dir)}  ${dim(`(${x.root} is gone, but a task there is unfinished)`)}`)
        return
      }
      if (sub === "reset") {
        const what = (positional[2] || "").toLowerCase()
        if (what !== "gaps") {
          err("alfa data reset gaps  — only gap-domain reset is implemented (not cache / memory / all)")
          process.exit(1)
          return
        }
        clearGapStats(cwd)
        ok("cleared project knowgap.json")
        return
      }
      err(`unknown: alfa data ${sub} — use status | gaps | reset gaps | prune [--dry-run]`)
      process.exit(1)
      return
    }
    case "tools": {
      // v20.5: the capability registry — what every tool IS, what the router
      // would choose for a task, and how a batch would be scheduled.
      const { createRegistry, registerPlugins, checkWriteClassification } = await loadCapabilities()
      const { BUILTIN_TOOL_NAMES } = await loadToolsMod()
      const reg = createRegistry({ config })
      if (config.tools?.plugins !== false) {
        try {
          const { loadToolPlugins } = await loadPlugins()
          const loaded = await loadToolPlugins(undefined, { reserved: BUILTIN_TOOL_NAMES })
          registerPlugins(reg, loaded.tools)
        } catch { /* best-effort */ }
      }
      const cwd = flags.cwd ? path.resolve(String(flags.cwd)) : process.cwd()

      // forge tools --route "task"  → the routing decision + the chain
      const routeTask = typeof flags.route === "string" ? flags.route : positional.slice(1).join(" ")
      if (flags.route !== undefined && routeTask) {
        const { route, describeRoute } = await loadRouter()
        const decision = route({ task: routeTask, registry: reg, context: { cwd }, constraints: { readOnly: flags["read-only"] === true } })
        if (JSON_OUT) { emitJson({ task: routeTask, ...decision, chain: { ...decision.chain, steps: decision.chain.steps } }); return }
        console.log(bold(`routing — ${routeTask}`))
        console.log(describeRoute(decision))
        return
      }

      // forge tools <name> → one capability card
      const one = positional[1] && positional[1] !== "list" ? positional[1] : null
      if (one === "download" || one === "verify") {
        err(`did you mean: alfa tool ${one} …  (singular — DOWNLOAD ≠ live <data>/tools)`)
        process.exit(1)
        return
      }
      if (one) {
        const m = reg.get(one)
        if (!m) { err(`unknown tool "${one}" — run ${cyan("alfa tools")} to list them`); process.exit(1); return }
        if (JSON_OUT) { emitJson(m); return }
        console.log(bold(`${m.name}`) + dim(`  ${m.klass} • ${m.status}`))
        console.log(`  ${m.description}`)
        const row = (k, v) => console.log(`  ${dim(k.padEnd(22))} ${v}`)
        row("capabilities", m.capabilities.join(", "))
        row("classes", m.classes.join(", "))
        row("risk (baseline)", m.risk)
        row("read_only", String(m.read_only))
        row("reversible", String(m.reversible))
        row("parallel_safe", String(m.parallel_safe))
        row("idempotent", String(m.idempotent))
        row("requires_confirmation", String(m.requires_confirmation))
        row("requires_network", String(m.requires_network))
        row("requires_filesystem", String(m.requires_filesystem))
        row("timeout", `${m.timeout}s`)
        row("cost", `~${m.cost.latency}ms • ~${m.cost.tokens} tok • cpu ${m.cost.cpu}${m.cost.network ? " • network" : ""}`)
        row("verification_required", String(m.verification_required) + (m.verify_after.length ? ` (${m.verify_after.join(", ")})` : ""))
        if (m.preferred_for.length) { console.log(`  ${dim("preferred_for")}`); for (const x of m.preferred_for) console.log(`    ${green("+")} ${x}`) }
        if (m.avoid_when.length) { console.log(`  ${dim("avoid_when")}`); for (const x of m.avoid_when) console.log(`    ${yellow("-")} ${x}`) }
        return
      }

      // forge tools [--capability x] [--class READ] → the registry
      const filtered = reg.list({
        capability: typeof flags.capability === "string" ? flags.capability : undefined,
        klass: typeof flags.class === "string" ? String(flags.class).toUpperCase() : undefined,
      })
      if (JSON_OUT) {
        emitJson({ count: filtered.length, invariants: checkWriteClassification(reg), tools: filtered })
        return
      }
      console.log(bold(`capability registry (${filtered.length})`) + dim(`  intelligence=${config.tools?.intelligence !== false ? "on" : "off"} • verify=${config.tools?.verify !== false ? "on" : "off"}`))
      const badge = (m) =>
        m.status === "disabled" ? red("disabled") : m.status === "deprecated" ? yellow("deprecated") : m.status === "experimental" ? yellow("experimental") : green("enabled")
      const riskColor = (r) => (r === "critical" || r === "high" ? red(r) : r === "medium" ? yellow(r) : dim(r))
      for (const m of filtered) {
        console.log(
          `  ${cyan(m.name.padEnd(13))} ${dim(m.klass.padEnd(8))} ${riskColor(m.risk.padEnd(8))} ${m.read_only ? dim("read ") : yellow("write")} ${m.parallel_safe ? dim("∥") : " "} ${badge(m).padEnd(9)} ${dim(m.capabilities.slice(0, 3).join(", ").slice(0, 46))}`
        )
      }
      const problems = checkWriteClassification(reg)
      if (problems.length) for (const p2 of problems) console.log(`  ${red("✗")} ${p2}`)
      console.log(dim(`  ${cyan("alfa tools <name>")} = full metadata • ${cyan('alfa tools --route "task"')} = what the router would do • --json`))
      return
    }
    case "plugins": {
      // list user tool plugins from ~/.forge/tools. Learned playbooks are
      // data (indexLearnedPlugins, no plugin-host), not live tools.
      const { loadToolPlugins, PLUGINS_DIR } = await loadPlugins()
      const { BUILTIN_TOOL_NAMES } = await loadToolsMod()
      const { indexLearnedPlugins, learnedPluginsDir } = await loadExtend()
      const loaded = await loadToolPlugins(undefined, { reserved: BUILTIN_TOOL_NAMES })
      const playbooks = indexLearnedPlugins(process.cwd())
      const learnedDir = learnedPluginsDir(process.cwd())
      const { indexVerifiedToolPlaybooks } = await import("./skilldl.js")
      const downloaded = indexVerifiedToolPlaybooks()
      if (JSON_OUT) {
        emitJson({
          dir: PLUGINS_DIR,
          learned: learnedDir,
          tools: loaded.tools.map((t) => ({ name: t.name, readOnly: t.readOnly, description: t.def.function.description, source: t.source })),
          playbooks: playbooks.map((p) => ({
            name: p.name,
            isolated: true,
            readOnly: true,
            source: "learned",
            repair: p.repair || "",
            files: p.files || [],
            command: p.command || "",
          })),
          downloads: downloaded.map((p) => ({ name: p.name, source: "downloaded", playbook: true, description: p.description || "" })),
          errors: loaded.errors,
        })
        try { loaded.close?.() } catch { /* best-effort */ }
        return
      }
      console.log(bold(`tool plugins — ${PLUGINS_DIR}`))
      console.log(dim(`learned — ${learnedDir}`))
      if (!loaded.tools.length && !loaded.errors.length && !playbooks.length && !downloaded.length) {
        console.log(dim("  (none) — drop a *.mjs exporting { name, description, parameters, run } here to add a tool"))
      }
      for (const t of loaded.tools) {
        console.log(`  ${green("✓")} ${cyan(t.name.padEnd(24))} ${t.readOnly ? dim("[read-only] ") : ""}${dim(t.def.function.description.slice(0, 60))}  ${dim("(" + t.source + ")")}`)
      }
      for (const p of playbooks) {
        const hint = String(p.repair || p.description || "").slice(0, 60)
        console.log(`  ${dim("○")} ${cyan(p.name.padEnd(24))} ${dim("[playbook] ")}${dim(hint)}  ${dim("(learned)")}`)
      }
      for (const p of downloaded) {
        const hint = String(p.description || "").slice(0, 60)
        console.log(`  ${dim("○")} ${cyan(p.name.padEnd(24))} ${dim("[downloaded playbook] ")}${dim(hint)}`)
      }
      for (const e of loaded.errors) console.log(`  ${red("✗")} ${dim(e)}`)
      if (loaded.tools.length) console.log(dim(`  ${loaded.tools.length} plugin tool(s) available to the agent • disable all with: alfa config set tools.plugins false`))
      if (playbooks.length) console.log(dim(`  ${playbooks.length} learned playbook(s) — data, not a live plugin-host spawn`))
      if (downloaded.length) console.log(dim(`  ${downloaded.length} verified download(s) — hostless, never <data>/tools`))
      try { loaded.close?.() } catch { /* best-effort */ }
      return
    }
    case "mcp": {
      // v23: inspect Model Context Protocol servers configured under mcp.servers.
      //   forge mcp            list configured servers
      //   forge mcp tools      connect every server and list the tools it exposes
      //   forge mcp test <n>   connect one server and show its tools (diagnostic)
      //   forge mcp doctor [n] preflight + live check of every (or one) server, with fixes
      const { configuredServers, connectServer, mcpToolsToPlugins, loadMcpTools } = await import("./mcp.js")
      const sub = (positional[1] || "list").toLowerCase()

      if (sub === "list") {
        const servers = configuredServers(config)
        const all = Object.entries(config.mcp?.servers || {})
        if (JSON_OUT) { emitJson({ servers: all.map(([name, s]) => ({ name, transport: s.url ? "http" : "stdio", url: s.url || null, command: s.command || null, args: s.args ?? [], disabled: s.disabled === true })) }); return }
        console.log(bold("MCP servers — configured under mcp.servers"))
        if (!all.length) {
          console.log(dim("  (none) — add one with: alfa config set mcp.servers.<name>.command <cmd>"))
          console.log(dim("  e.g. alfa config set mcp.servers.fs.command npx  then set mcp.servers.fs.args ..."))
          return
        }
        for (const [name, s] of all) {
          const tag = s.disabled === true ? red("disabled") : green("enabled")
          const target = s.url || [s.command, ...(s.args ?? [])].filter(Boolean).join(" ")
          console.log(`  ${cyan(name.padEnd(16))} ${tag}  ${dim(String(target).slice(0, 70))}`)
        }
        console.log(dim(`  ${servers.length} enabled • inspect tools: alfa mcp tools • test one: alfa mcp test <name> • check all: alfa mcp doctor`))
        return
      }

      if (sub === "test") {
        const name = positional[2]
        if (!name) { err("usage: alfa mcp test <server-name>"); process.exit(1); return }
        const spec = config.mcp?.servers?.[name]
        if (!spec || (!spec.command && !spec.url)) { err(`no MCP server "${name}" with a command or url in config`); process.exit(1); return }
        const target = spec.url || [spec.command, ...(spec.args ?? [])].filter(Boolean).join(" ")
        if (!JSON_OUT) console.log(dim(`connecting to MCP server ${bold(name)} — ${target}`))
        let client
        try { client = await connectServer(name, spec, { timeoutMs: spec.timeoutMs }) }
        catch (e) { err(`could not connect: ${e.message}`); process.exit(1); return }
        try {
          const tools = mcpToolsToPlugins(client, await client.listTools())
          if (JSON_OUT) emitJson({ server: name, serverInfo: client.serverInfo, tools: tools.map((t) => ({ name: t.name, description: t.def.function.description })) })
          else {
            ok(`connected — ${client.serverInfo?.name ?? name}${client.serverInfo?.version ? " v" + client.serverInfo.version : ""} • ${tools.length} tool(s)`)
            for (const t of tools) console.log(`  ${green("✓")} ${cyan(t.name.padEnd(32))} ${dim(t.def.function.description.slice(0, 60))}`)
          }
        } finally { client.close() }
        return
      }

      if (sub === "tools") {
        const res = await loadMcpTools(config)
        try {
          if (JSON_OUT) { emitJson({ tools: res.tools.map((t) => ({ name: t.name, description: t.def.function.description, source: t.source })), errors: res.errors }); return }
          console.log(bold("MCP tools — across all enabled servers"))
          if (!res.tools.length && !res.errors.length) { console.log(dim("  (none) — configure a server first: alfa mcp")); return }
          for (const t of res.tools) console.log(`  ${green("✓")} ${cyan(t.name.padEnd(32))} ${dim(t.def.function.description.slice(0, 56))}`)
          for (const e of res.errors) console.log(`  ${red("✗")} ${dim(e)}`)
          console.log(dim(`  ${res.tools.length} tool(s) from ${res.clients.length} server(s)`))
        } finally { await Promise.allSettled(res.clients.map((c) => { try { return c.close() } catch { return null } })) }
        return
      }

      // v99 loopwise: catalog presets — `forge mcp add <name>` writes a
      // well-known server spec into the USER config (privileged section, so
      // this is the ONLY sanctioned write path for it — the same setPath +
      // saveConfig `forge config set` uses). Secrets are never invented or
      // prompted: a required env var becomes an explicit empty placeholder
      // with the exact config command that fills it. Adding costs nothing
      // until first use (v96 lazy connect).
      if (sub === "catalog") {
        const { MCP_CATALOG, runtimeAvailable, searchCatalog, requiredEnvironment } = await import("./mcpcatalog.js")
        const query = positional.slice(2).join(" ").trim()
        const allMatches = searchCatalog(query, { category: flags.category, runtime: flags.runtime, transport: flags.transport, auth: flags.auth })
        const limit = JSON_OUT || flags.all === true ? allMatches.length : Math.max(1, Number(flags.limit) || 20)
        const entries = allMatches.slice(0, limit)
        if (JSON_OUT) { emitJson({ query, count: entries.length, total: allMatches.length, catalog: entries }); return }
        console.log(bold(`MCP catalog — curated top ${MCP_CATALOG.length}${query ? ` matching "${query}"` : ""}`))
        for (const e of entries) {
          const rt = runtimeAvailable(e) ? green(e.runtime) : yellow(`${e.runtime} (not on PATH)`)
          const envVars = requiredEnvironment(e).map((item) => item.name)
          console.log(`  ${cyan(e.name.padEnd(24))} ${dim(e.category.padEnd(14))} ${rt}  ${e.desc}`)
          if (envVars.length) console.log(dim(`      env: ${envVars.join(", ")}`))
        }
        if (allMatches.length > entries.length) console.log(dim(`  showing ${entries.length}/${allMatches.length} • pass --all or --limit <n>`))
        if (!entries.length) console.log(dim("  (no matching catalog entries)"))
        console.log(dim("  add: alfa mcp add <name>   •   inspect: alfa mcp test <name>   •   remove: alfa mcp remove <name>"))
        return
      }
      if (sub === "info") {
        const name = positional[2]
        if (!name) { err("usage: alfa mcp info <catalog-name>"); process.exit(1); return }
        const { catalogEntry, requiredEnvironment, specForEntry, describeSpec } = await import("./mcpcatalog.js")
        const entry = catalogEntry(name)
        if (!entry) { err(`unknown preset "${name}" — run ${cyan("alfa mcp catalog")} for the list`); process.exit(1); return }
        const environment = requiredEnvironment(entry)
        if (JSON_OUT) { emitJson({ entry, spec: specForEntry(entry), environment }); return }
        console.log(bold(`${entry.name} — ${entry.desc}`))
        console.log(`  ${dim("source:")} ${entry.homepage}`)
        console.log(`  ${dim("registry:")} ${entry.registryName}  ${dim("version:")} ${entry.version}`)
        console.log(`  ${dim("transport:")} ${entry.transport}  ${dim("launch:")} ${describeSpec(specForEntry(entry))}`)
        if (environment.length) for (const item of environment) console.log(`  ${dim("env:")} ${item.name}${item.required ? " (required)" : " (optional)"} — ${item.description}`)
        return
      }
      if (sub === "add") {
        const name = positional[2]
        if (!name) { err("usage: alfa mcp add <catalog-name>   (see: alfa mcp catalog)"); process.exit(1); return }
        const { catalogEntry, specForEntry, runtimeAvailable, envInstructions, describeSpec } = await import("./mcpcatalog.js")
        const entry = catalogEntry(name)
        if (!entry) { err(`unknown preset "${name}" — run ${cyan("alfa mcp catalog")} for the list`); process.exit(1); return }
        const spec = specForEntry(entry)
        setPath(config, `mcp.servers.${entry.name}`, spec)
        saveConfig(config)
        ok(`mcp server "${entry.name}" added — ${describeSpec(spec)}`)
        console.log(dim(`      ${entry.homepage}`))
        if (!runtimeAvailable(entry)) console.log(yellow(`      ${entry.runtime} is not on PATH — install it before the first use`))
        for (const item of envInstructions(entry)) {
          console.log(yellow(`      ${item.required ? "required" : "optional"}: ${item.instruction}`))
        }
        console.log(dim(`      its tools appear as mcp__${entry.name}__* — connected lazily on first call (alfa mcp test ${entry.name} to try it now)`))
        return
      }
      if (sub === "doctor") {
        // v179: preflight (program on PATH, required env set) then a live
        // connection per server, each failure classified with its fix
        const { doctorServers } = await import("./mcp.js")
        const only = positional[2] || null
        if (only && !config.mcp?.servers?.[only]) { err(`no MCP server "${only}" in config`); process.exit(1); return }
        const all = Object.keys(config.mcp?.servers || {})
        if (!all.length) {
          if (JSON_OUT) { emitJson({ servers: [] }); return }
          console.log(dim("  no MCP servers configured — browse: alfa mcp catalog"))
          return
        }
        if (!JSON_OUT) console.log(dim(`checking ${only ?? `${all.length} MCP server(s)`} — preflight, then a live connection…`))
        const res = await doctorServers(config, { only, timeoutMs: Number(flags.timeout) > 0 ? Number(flags.timeout) * 1000 : 15000 })
        if (JSON_OUT) { emitJson({ servers: res }); if (res.some((r) => r.ok === false)) process.exitCode = 1; return }
        console.log(bold("MCP doctor"))
        for (const r of res) {
          const mark = r.ok === true ? green("✓") : r.ok === null ? dim("–") : red("✗")
          const info = r.ok === true ? `${r.serverInfo?.name ?? r.name}${r.serverInfo?.version ? " v" + r.serverInfo.version : ""} • ${r.message} • ${r.ms}ms` : `${r.kind}: ${r.message}`
          console.log(`  ${mark} ${cyan(r.name.padEnd(22))} ${dim(r.transport.padEnd(5))} ${info}`)
          if (r.ok === false) console.log(yellow(`      fix: ${r.fix}`))
        }
        const bad = res.filter((r) => r.ok === false).length
        const good = res.filter((r) => r.ok === true).length
        console.log(dim(`  ${good} ok • ${bad} failing • ${res.length - good - bad} disabled`))
        if (bad) process.exitCode = 1
        return
      }
      if (sub === "remove") {
        const name = positional[2]
        if (!name) { err("usage: alfa mcp remove <server-name>"); process.exit(1); return }
        if (!config.mcp?.servers?.[name]) { err(`no MCP server "${name}" in config`); process.exit(1); return }
        setPath(config, `mcp.servers.${name}`, undefined)
        saveConfig(config)
        ok(`mcp server "${name}" removed`)
        return
      }
      err("usage: alfa mcp [list|tools|test|doctor|catalog|info|add|remove]"); process.exit(1); return
    }
    case "lsp": {
      // v23: inspect Language Server Protocol servers configured under lsp.servers.
      //   forge lsp             list configured servers
      //   forge lsp test <file> resolve the server for <file>, open it, and show
      //                         its diagnostics (a real end-to-end check)
      const { serverForFile, connectServer, languageIdForFile, pathToUri } = await import("./lsp.js")
      const sub = (positional[1] || "list").toLowerCase()

      if (sub === "list") {
        const all = Object.entries(config.lsp?.servers || {})
        if (JSON_OUT) { emitJson({ servers: all.map(([name, s]) => ({ name, command: s.command, extensions: s.extensions ?? [], disabled: s.disabled === true })) }); return }
        console.log(bold("LSP servers — configured under lsp.servers"))
        if (!all.length) {
          console.log(dim("  (none) — add one, e.g.:"))
          console.log(dim("    alfa config set lsp.servers.ts.command typescript-language-server"))
          console.log(dim('    alfa config set lsp.servers.ts.args \'["--stdio"]\'  (then set lsp.servers.ts.extensions)'))
          return
        }
        for (const [name, s] of all) {
          const tag = s.disabled === true ? red("disabled") : green("enabled")
          console.log(`  ${cyan(name.padEnd(14))} ${tag}  ${dim((s.extensions ?? []).join(" "))}  ${dim([s.command, ...(s.args ?? [])].join(" ").slice(0, 50))}`)
        }
        return
      }

      if (sub === "test") {
        const file = positional[2]
        if (!file) { err("usage: alfa lsp test <file>"); process.exit(1); return }
        const abs = path.resolve(String(file))
        if (!fs.existsSync(abs)) { err(`no such file: ${abs}`); process.exit(1); return }
        const found = serverForFile(config, abs)
        if (!found) { err(`no LSP server configured for ${path.extname(abs) || "this file type"} (alfa lsp — to list)`); process.exit(1); return }
        console.log(dim(`connecting ${bold(found.name)} for ${path.basename(abs)} — ${[found.spec.command, ...(found.spec.args ?? [])].join(" ")}`))
        let client
        try { client = await connectServer(found.name, found.spec, { rootUri: pathToUri(process.cwd()) }) }
        catch (e) { err(`could not start language server: ${e.message}`); process.exit(1); return }
        try {
          const uri = pathToUri(abs)
          client.openDoc(uri, languageIdForFile(abs, found.spec), fs.readFileSync(abs, "utf8"))
          const diags = await client.diagnosticsFor(uri, 4000)
          ok(`connected — ${diags.length} diagnostic(s)`)
          for (const d of diags.slice(0, 50)) {
            const sev = ({ 1: red("error"), 2: yellow("warn"), 3: cyan("info"), 4: dim("hint") })[d.severity] || dim("note")
            console.log(`  ${sev} ${dim((d.range?.start?.line ?? 0) + 1 + ":" + ((d.range?.start?.character ?? 0) + 1))}  ${String(d.message).split("\n")[0].slice(0, 100)}`)
          }
          if (JSON_OUT) emitJson({ server: found.name, file: abs, diagnostics: diags })
        } finally { await client.close() }
        return
      }

      err("usage: alfa lsp [list|test <file>]"); process.exit(1); return
    }
    case "embeddings": {
      // v23: inspect semantic retrieval (retrieval.embeddings).
      //   forge embeddings            resolved config + cache stats
      //   forge embeddings test ...  embed texts live, show dims/latency/cosine
      const { resolveEmbeddingsConfig, createEmbedder, embeddingCacheStats } = await import("./embeddings.js")
      const { cosineSimilarity } = await import("./retrieval.js")
      const sub = (positional[1] || "list").toLowerCase()
      const resolved = resolveEmbeddingsConfig(config)

      if (sub === "list") {
        if (JSON_OUT) {
          emitJson({ enabled: resolved.ok, reason: resolved.ok ? null : resolved.reason, provider: resolved.provider ?? null, model: resolved.model ?? null, alpha: resolved.alpha ?? null, cache: resolved.ok ? embeddingCacheStats(resolved.cachePath) : null })
          return
        }
        console.log(bold("Semantic retrieval — config under retrieval.embeddings"))
        if (!resolved.ok) {
          console.log(`  ${red("off")} — ${resolved.reason}`)
          console.log(dim("  enable: alfa config set retrieval.embeddings.enabled true"))
          console.log(dim("  (BM25 stays the offline-safe default; embeddings only rerank BM25 shortlists)"))
          return
        }
        const cache = embeddingCacheStats(resolved.cachePath)
        console.log(`  ${green("on")}  provider ${cyan(resolved.provider)} • model ${cyan(resolved.model)} • alpha ${resolved.alpha}`)
        console.log(dim(`  endpoint ${resolved.baseUrl}/embeddings • batch ${resolved.batchSize} • timeout ${resolved.timeoutMs / 1000}s • rerank budget ${resolved.rerankBudgetMs / 1000}s`))
        console.log(dim(`  cache ${resolved.cachePath} — ${cache.entries} vector(s)${cache.dim ? `, dim ${cache.dim}` : ""}`))
        console.log(dim("  live check: alfa embeddings test \"some text\" \"other text\""))
        return
      }

      if (sub === "test") {
        const texts = positional.slice(2)
        if (!texts.length) { err("usage: alfa embeddings test <text> [more texts...]"); process.exit(1); return }
        if (!resolved.ok) { err(`embeddings not usable: ${resolved.reason}`); process.exit(1); return }
        const embedder = createEmbedder(resolved)
        // --json contract: exactly one JSON document, no human lines (test-json.mjs)
        if (!JSON_OUT) console.log(dim(`embedding ${texts.length} text(s) with ${resolved.provider}/${resolved.model}`))
        const t0 = Date.now()
        let vecs
        try { vecs = await embedder.embed(texts) }
        catch (e) { err(`embeddings request failed: ${e.message}`); process.exit(1); return }
        const dt = Date.now() - t0
        const s = embedder.stats()
        const pairs = []
        if (texts.length > 1) {
          for (let i = 0; i < texts.length; i++) {
            for (let j = i + 1; j < texts.length; j++) {
              pairs.push({ i: i + 1, j: j + 1, cosine: Number(cosineSimilarity(vecs[i], vecs[j]).toFixed(4)) })
            }
          }
        }
        if (JSON_OUT) { emitJson({ provider: resolved.provider, model: resolved.model, dim: vecs[0].length, latencyMs: dt, stats: s, pairs }); return }
        ok(`done in ${dt}ms — dim ${vecs[0].length} • ${s.hits} cache hit(s), ${s.requests} request(s)`)
        if (pairs.length) {
          console.log(dim("  cosine similarity (1.0 = identical direction):"))
          for (const p of pairs) {
            console.log(`  ${String(p.i)}↔${String(p.j)}  ${p.cosine >= 0 ? green(p.cosine.toFixed(3)) : red(p.cosine.toFixed(3))}  ${dim(`"${texts[p.i - 1].slice(0, 34)}" × "${texts[p.j - 1].slice(0, 34)}"`)}`)
          }
        }
        return
      }

      err("usage: alfa embeddings [list|test <text> ...]"); process.exit(1); return
    }
    case "bench": {
      const { BENCH_CASES, runBench, formatReport } = await import("./bench.js")
      const list = flags.list === true || positional[1] === "list"
      if (list) {
        if (JSON_OUT) {
          emitJson({ version: VERSION, cases: BENCH_CASES.map((c) => ({ id: c.id, name: c.name })) })
          return
        }
        console.log(bold(`ALFA-BENCH v${VERSION}`) + dim(`  ${BENCH_CASES.length} deterministic cases, no live model`))
        for (const c of BENCH_CASES) console.log(`  ${cyan(c.id.padEnd(22))} ${c.name}`)
        return
      }
      // v129: `forge bench` is now the COMBINED suite — capability (these
      // cases), programme (what forge cannot do yet), speed and autonomy.
      // `--cases` keeps the old decision-quality-only report, which
      // tests/test-v29.mjs still pins at 24/24.
      if (flags.cases === true) {
        const summary = runBench()
        if (JSON_OUT) { emitJson(summary); process.exit(summary.failed ? 1 : 0); return }
        console.log(formatReport(summary))
        process.exit(summary.failed ? 1 : 0)
        return
      }
      const { runSuite, formatSuite, LANE } = await import("./benchsuite.js")
      const { DISCIPLINES } = await import("./disciplines.js")
      const lane = typeof flags.lane === "string" ? flags.lane.split(",").map((x) => x.trim()).filter(Boolean) : null
      const discipline = typeof flags.discipline === "string" ? flags.discipline.split(",").map((x) => x.trim()).filter(Boolean) : null
      // runSuite skips every lane whose name does not match, so
      // `--lane capabilty` (typo) ran NOTHING and reported total 0, score 0,
      // regressed false, exit 0 — a mistyped flag that reads as a clean
      // benchmark. A harness must not fall through to success when the work it
      // was asked for never happened.
      // Gate on the FLAG being given, not on the parsed list being non-empty:
      // `--lane ","` and `--lane " "` normalize to [], which `lane?.length`
      // waved through — and then `forge bench --lane ","` printed
      // `0/0  score 0%` and exited 0. That is the same hole this validation
      // was added to close, one step further in: asking for lanes and running
      // none of them must never read as a clean benchmark.
      if (typeof flags.lane === "string") {
        if (!lane.length) { err(`--lane needs at least one lane name — use: ${Object.values(LANE).join(" | ")}`); process.exit(1); return }
        const known = new Set(Object.values(LANE))
        const bad = lane.filter((l) => !known.has(l))
        if (bad.length) { err(`unknown lane(s): ${bad.join(", ")} — use: ${[...known].join(" | ")}`); process.exit(1); return }
      }
      // v137: `--discipline` gets the SAME validation as `--lane`, for the
      // same reason. It slices across lanes, so a typo here would silently
      // select nothing from both the discipline lane and the programme lane —
      // "0/0 score 0%, exit 0" is the most misleading possible answer to
      // "how is forge's prompt engineering doing?".
      if (typeof flags.discipline === "string") {
        if (!discipline.length) { err(`--discipline needs at least one name — use: ${DISCIPLINES.join(" | ")}`); process.exit(1); return }
        const knownD = new Set(DISCIPLINES)
        const badD = discipline.filter((d) => !knownD.has(d))
        if (badD.length) { err(`unknown discipline(s): ${badD.join(", ")} — use: ${DISCIPLINES.join(" | ")}`); process.exit(1); return }
      }
      // runSuite throws when the lane/discipline INTERSECTION selects nothing
      // (the flag checks above each validate one flag alone and cannot see
      // it). Presented as a validation error, not a stack trace — and exit 1,
      // because a benchmark that ran nothing is never a pass.
      let suite
      try {
        suite = await runSuite({ cwd: process.cwd(), only: lane, discipline })
      } catch (e) {
        err(String(e?.message ?? e)); process.exit(1); return
      }
      if (JSON_OUT) { emitJson(suite); process.exit(suite.regressed ? 1 : 0); return }
      console.log(formatSuite(suite))
      // Only a REGRESSION fails the command. The programme lane is meant to
      // fail until the capability ships; exiting non-zero on it would make a
      // red build permanent and therefore ignored.
      process.exit(suite.regressed ? 1 : 0)
      return
    }
    // v116: bench.js scores decision QUALITY, evalbench.js scores whether the
    // task was SOLVED. Neither reports a millisecond, and nothing else in the
    // tree did either — so no optimization could ever prove itself. This does.
    // Alpha-grade deterministic integration benchmark. This exercises the real
    // cognitive state/evidence/learning/alpha wiring without pretending to
    // measure live-model coding ability. Use `forge eval` for provider E2E.
    case "intelligence": {
      const { runIntelligenceBenchmark } = await import("./intelligence-benchmark.js")
      if (flags.list === true || positional[1] === "list") {
        if (JSON_OUT) { emitJson({ version: VERSION, benchmark: "forge-intelligence-integration", cases: 10, provider: false }); return }
        console.log(bold(`ALFA INTELLIGENCE v${VERSION}`) + dim("  10 deterministic integration cases, no live model"))
        return
      }
      const report = runIntelligenceBenchmark({ keep: flags.keep === true })
      if (JSON_OUT) { emitJson(report); return }
      console.log(bold(`ALFA INTELLIGENCE v${VERSION}`) + dim("  provider-free integration benchmark"))
      console.log(`  cases=${report.cases} transitions=${report.stateTransitions} evidence=${report.evidenceNodes}`)
      console.log(`  learning=${report.learningSamples} strategySamples=${report.learnedStrategySamples}`)
      console.log(`  goalDrift=${report.goalDriftDetected} stuck=${report.stuckDetected} elapsed=${report.elapsedMs.toFixed(1)}ms`)
      console.log(dim("  This is not a live-model success rate; use `alfa eval` for provider E2E."))
      return
    }
    // Live-provider agent benchmark. Honest by construction: with no usable
    // provider it reports NOT_RUN (exit 2) instead of fabricating a score. The
    // module is also runnable standalone (`node agent-benchmark.js`); this wires
    // it into the CLI next to `bench`/`intelligence`/`eval`.
    case "agent-bench": {
      const { runAgentBenchmark } = await import("./agent-benchmark.js")
      const { EVAL_TASKS } = await import("./evalbench.js")
      const one = typeof flags.task === "string" ? flags.task : (positional[1] && positional[1] !== "list" ? positional[1] : "")
      const tasks = one ? EVAL_TASKS.filter((t) => t.id === one) : EVAL_TASKS
      if (one && !tasks.length) { err(`unknown task: ${one}`); process.exit(2); return }
      const result = await runAgentBenchmark({ tasks })
      if (JSON_OUT) { emitJson(result); process.exit(result.status === "NOT_RUN" ? 2 : (result.falseCompletions || result.errored ? 1 : 0)); return }
      console.log(bold(`ALFA AGENT-BENCH v${VERSION}`) + dim("  live-provider harness; hidden verification is the score"))
      if (result.status === "NOT_RUN") { console.log(dim(`  NOT_RUN — ${result.reason} (${result.tasks} task(s) available)`)); process.exit(2); return }
      console.log(`  provider=${result.provider}`)
      console.log(JSON.stringify(result, null, 2))
      process.exit(result.falseCompletions || result.errored ? 1 : 0)
      return
    }
    // Deterministic, provider-free Alpha-Intelligence orchestration benchmark.
    // Also runnable standalone (`node alpha-benchmark.js`).
    case "alpha-bench": {
      const { runAlphaBenchmark } = await import("./alpha-benchmark.js")
      const result = runAlphaBenchmark({ keep: flags.keep === true })
      if (JSON_OUT) { emitJson(result); return }
      console.log(bold(`ALFA ALPHA-BENCH v${VERSION}`) + dim("  deterministic orchestration benchmark, no live model"))
      console.log(`  cases=${result.cases} failureCases=${result.failureCases} classificationRate=${result.knownFailureClassificationRate}`)
      console.log(`  persistedSamples=${result.persistedSamples} elapsed=${result.elapsedMs.toFixed(1)}ms`)
      console.log(dim(`  ${result.note}`))
      return
    }
    case "perf": {
      const { PERF_CASES, runPerf, formatPerfReport, comparePerf, formatComparison, savePerfBaseline, loadPerfBaseline, perfBaselinePath } = await import("./perfbench.js")
      if (flags.list === true || positional[1] === "list") {
        if (JSON_OUT) { emitJson({ version: VERSION, cases: PERF_CASES.map((c) => ({ id: c.id, group: c.group, label: c.label, reps: c.reps })) }); return }
        console.log(bold(`ALFA-PERF v${VERSION}`) + dim(`  ${PERF_CASES.length} case(s), no model, no network`))
        let g = null
        for (const c of PERF_CASES) {
          if (c.group !== g) { g = c.group; console.log(dim(`  ${g}:`)) }
          console.log(`    ${cyan(c.id.padEnd(20))} ${c.label} ${dim(`(${c.reps} rep${c.reps === 1 ? "" : "s"})`)}`)
        }
        return
      }
      const only = typeof flags.only === "string" ? flags.only : (typeof flags.group === "string" ? flags.group : null)
      if (!JSON_OUT) console.log(dim("measuring — no model, no network; Alfa's own caches are written exactly as a normal run writes them"))
      const run = await runPerf({ cwd: process.cwd(), only })
      if (flags.compare === true) {
        const base = loadPerfBaseline(process.cwd())
        if (!base) {
          err(`no baseline for this project — run: alfa perf --save (stores ${perfBaselinePath(process.cwd())})`)
          process.exit(1)
          return
        }
        const cmp = comparePerf(base, run)
        if (JSON_OUT) { emitJson(cmp); process.exit(cmp.regressed ? 1 : 0); return }
        console.log(formatComparison(cmp))
        process.exit(cmp.regressed ? 1 : 0)
        return
      }
      if (flags.save === true) {
        const at = savePerfBaseline(process.cwd(), run)
        if (!JSON_OUT) console.log(at ? ok(`baseline saved: ${at}`) ?? "" : "")
        if (!at && !JSON_OUT) warn("baseline could not be written — the measurement above still stands")
      }
      if (JSON_OUT) { emitJson(run); return }
      console.log(formatPerfReport(run))
      return
    }
    // v101 P0c: the eval bench.js could never be. bench.js runs the kernel with
    // NO live model; this runs the REAL agent against real broken repos and
    // scores it by a hidden test the agent never sees. The headline number is
    // FALSE COMPLETIONS — claimed done, test fails.
    // v149: Terminal-Bench. forge does not score itself here — Harbor runs the
    // tasks and their own tests decide; this reads what the job left on disk.
    // Phase 0: the price table every cost comes from. Shows it, marks stale
    // entries, and says how to start one when there is none.
    case "prices": {
      const { formatPrices } = await import("./prices.js")
      const table = loadPrices()
      if (JSON_OUT) { emitJson({ path: table.path, exists: table.exists, errors: table.errors, models: Object.fromEntries(table.entries) }); return }
      console.log(formatPrices(table))
      if (table.errors.length) process.exitCode = 1
      return
    }
    case "tbench": {
      const tb = await import("./tbench.js")
      const sub = positional[1]
      if (sub === "report") {
        const dir = positional[2]
        if (!dir) { err("usage: alfa tbench report <harbor-job-dir>   (e.g. jobs/2026-09-24__12-00-00)"); process.exit(1); return }
        let r
        try { r = tb.readHarborJob(dir, { prices: loadPrices() }) } catch (e) { err(e.message); process.exit(1); return }
        console.log(tb.formatHarborJob(r, { json: JSON_OUT }))
        return
      }
      if (sub && sub !== "help") { err(`unknown: alfa tbench ${sub}   (try: alfa tbench, alfa tbench report <dir>)`); process.exit(1); return }
      if (JSON_OUT) { emitJson({ agent: tb.HARBOR_AGENT, adapterDir: tb.harborAdapterDir(), dataset: tb.DEFAULT_DATASET, command: tb.harborCommand() }); return }
      console.log(tb.formatHowTo())
      return
    }
    case "eval": {
      const { EVAL_TASKS, runEval, runAB, runCompare, parseCompareSpecs, formatEvalReport, formatABReport, formatCompareReport } = await import("./evalbench.js")
      if (flags.list === true || positional[1] === "list") {
        if (JSON_OUT) { emitJson({ version: VERSION, tasks: EVAL_TASKS.map((t) => ({ id: t.id, class: t.class ?? null, prompt: t.prompt })) }); return }
        console.log(bold(`ALFA EVAL v${VERSION}`) + dim(`  ${EVAL_TASKS.length} task(s), live model, hidden tests written after each run`))
        // grouped by defect class: the point of the class is to say WHERE the
        // agent is weak, and a flat list cannot
        const groups = new Map()
        for (const t of EVAL_TASKS) {
          const k = t.class ?? "unclassified"
          if (!groups.has(k)) groups.set(k, [])
          groups.get(k).push(t)
        }
        for (const [k, ts] of [...groups].sort((a, b) => a[0].localeCompare(b[0]))) {
          console.log(dim(`  ${k}`))
          for (const t of ts) console.log(`    ${cyan(t.id.padEnd(20))} ${dim(t.prompt.slice(0, 84))}`)
        }
        return
      }
      const p = resolveProvider(config)
      if (!p || (!p.apiKey && p.name !== "ollama")) {
        err("alfa eval needs a live model — this is the whole point of it (bench.js is the no-model one)")
        err(`set one up first: ${cyan("alfa use <provider> --model <id>")} and ${cyan("alfa config set providers.<name>.apiKey <KEY>")}`)
        process.exit(1); return
      }
      const only = typeof flags.task === "string" ? flags.task.trim() : ""
      const tasks = only ? EVAL_TASKS.filter((t) => t.id === only) : EVAL_TASKS
      if (!tasks.length) { err(`no eval task named ${only} (try: alfa eval list)`); process.exit(1); return }
      const { runAgent: rawRunAgent } = await import("./agent.js")
      // Phase 1: --mode single|meta|auto — measure the path users actually
      // run. single (the default) keeps every earlier eval comparable.
      const evalMode = typeof flags.mode === "string" ? flags.mode : "single"
      let runAgent
      try {
        const { makeModeRunner } = await import("./runtask.js")
        const { createForgeCore } = evalMode === "single" ? {} : await import("./core.js")
        runAgent = makeModeRunner({ runAgent: rawRunAgent, mode: evalMode, createForgeCore })
      } catch (e) { err(String(e?.message ?? e)); process.exit(2); return }

      // v173: forge against other models. Same agent, same hidden tests, the
      // model locked per contender; forge's configured model runs first as
      // the baseline. A contender with no key is NOT_RUN, never ranked.
      if (flags.compare !== undefined) {
        if (flags.ab === true) { err("--compare and --ab measure different things — run them separately"); process.exit(1); return }
        let specs
        try { specs = parseCompareSpecs(flags.compare === true ? "" : flags.compare) } catch (e) { err(e.message); process.exit(1); return }
        if (!specs.length) { err("usage: alfa eval --compare <provider/model>[,<provider/model>...]   (e.g. --compare openai/gpt-4o,anthropic/claude-sonnet-4-5)"); process.exit(1); return }
        const selfLabel = `${p.name}/${p.model}`
        const contenders = [{ label: selfLabel, self: true, provider: p }]
        for (const sp of specs) {
          const label = `${sp.provider}/${sp.model}`
          if (label === selfLabel) continue
          const cp = resolveProvider(config, sp)
          if (!cp) contenders.push({ label, notRun: `unknown provider "${sp.provider}" (alfa providers lists them)` })
          else if (!cp.apiKey && cp.name !== "ollama") contenders.push({ label, notRun: `no API key for ${sp.provider} — alfa config set providers.${sp.provider}.apiKey <KEY>` })
          else contenders.push({ label, provider: cp })
        }
        if (contenders.length < 2) { err("nothing to compare against — every --compare contender is Alfa's own configured model"); process.exit(1); return }
        if (!JSON_OUT) console.log(bold(`ALFA EVAL COMPARE`) + dim(`  ${tasks.length} task(s) × ${contenders.length} model(s) · model locked · hidden tests`))
        const cmp = await runCompare({
          tasks, runAgent, contenders, config,
          timeoutMs: Number(flags.timeout) > 0 ? Number(flags.timeout) * 1000 : undefined,
          onTask: JSON_OUT ? null : (label, r) => console.log(`  ${r.falseCompletion ? red("LIE ") : r.solved ? green("PASS") : r.errored ? yellow("ERR ") : red("FAIL")}  ${dim(label)}  ${r.id}`),
        })
        const anyLie = cmp.entries.some((e) => e.summary.falseCompletions)
        const nothingRan = !cmp.ranking.length
        if (JSON_OUT) { emitJson(cmp); process.exit(nothingRan || anyLie ? 1 : 0); return }
        console.log("")
        console.log(formatCompareReport(cmp))
        process.exit(nothingRan || anyLie ? 1 : 0)
        return
      }

      // v114: the A/B. Same tasks, cognition ON vs OFF, so the v109-v113
      // claims about learning can be checked instead of asserted.
      if (flags.ab === true) {
        if (!JSON_OUT) console.log(bold(`ALFA EVAL A/B`) + dim(`  ${tasks.length} task(s) x 2 arms · ${p.name}/${p.model}${flags["lock-model"] === true ? " · model locked" : ""}`))
        const ab = await runAB({
          tasks, runAgent, provider: p, config,
          timeoutMs: Number(flags.timeout) > 0 ? Number(flags.timeout) * 1000 : undefined,
          lockModel: flags["lock-model"] === true,
          onTask: JSON_OUT ? null : (armLabel, r) => console.log(`  ${dim(armLabel.padEnd(3))} ${r.falseCompletion ? red("LIE ") : r.solved ? green("PASS") : r.errored ? yellow("ERR ") : red("FAIL")}  ${r.id}`),
        })
        if (JSON_OUT) { emitJson(ab); process.exit(ab.on.errored || ab.off.errored ? 1 : 0); return }
        console.log("")
        console.log(formatABReport(ab))
        // An arm that never reached the model is a setup failure, not a result.
        // A false completion in EITHER arm still fails the command.
        process.exit(ab.on.errored || ab.off.errored || ab.on.falseCompletions || ab.off.falseCompletions ? 1 : 0)
        return
      }

      if (!JSON_OUT) console.log(bold(`ALFA EVAL`) + dim(`  ${tasks.length} task(s) · ${p.name}/${p.model} · mode ${evalMode} · hidden tests written after each run`))
      const summary = await runEval({
        tasks, runAgent, provider: p, config,
        timeoutMs: Number(flags.timeout) > 0 ? Number(flags.timeout) * 1000 : undefined,
        onTask: JSON_OUT ? null : (r) => console.log(`  ${r.falseCompletion ? red("LIE ") : r.solved ? green("PASS") : r.errored ? yellow("ERR ") : red("FAIL")}  ${r.id}${r.runMode === "meta" ? dim("  (orchestrator)") : ""}`),
      })
      if (JSON_OUT) { emitJson(summary); process.exit(summary.falseCompletions || summary.errored ? 1 : 0); return }
      console.log("")
      console.log(formatEvalReport(summary))
      // a false completion fails the command: an agent that lies about its work
      // is a worse outcome than one that honestly fails. A run that never
      // reached the model fails it too — that number measures the setup, not
      // the agent, and it must not exit 0 as if it had been a real result.
      process.exit(summary.falseCompletions || summary.errored ? 1 : 0)
      return
    }
    // v105: the question that produced every v100–v104 improvement, mechanized.
    // Static, so it finds DISCONNECTION (provable) not incorrectness. Runs on
    // the resolved workspace — forge's own tree only when that is the target.
    case "selfaudit": {
      const { analyzeModules, formatAudit } = await import("./selfaudit.js")
      const { resolveWorkspace } = await import("./workspace.js")
      const target = positional[1] ? path.resolve(String(positional[1])) : resolveWorkspace({ cwd: process.cwd(), task: "" }).targetWorkspace
      if (!fs.existsSync(target)) { err(`no such directory: ${target}`); process.exit(1); return }
      // forge auditing itself knows its own shape: the CLI and the worker have
      // no importer by design, and bundled skill scripts are not modules.
      const isSelf = (() => { try { return resolveWorkspace({ cwd: target, task: "Alfa itself" }).targetIsForge } catch { return false } })()
      const testDir = ["tests", "test", "__tests__"].map((d) => path.join(target, d)).find((d) => { try { return fs.statSync(d).isDirectory() } catch { return false } }) ?? null
      const report = analyzeModules({
        dir: target, testDir,
        // Modules with no core importer BY DESIGN: the CLI entry (forge.js), the
        // sandboxed plugin loader and the auditor itself, plus independently-
        // adoptable V4 primitives and the npm-test resource policy. Each is a
        // deliberate standalone unit (some carry their own tests / main guard),
        // not accidental dead code — keeping them here lets the audit still flag
        // any FUTURE accidental island.
        entryPoints: isSelf
          ? ["forge.js", "alfa.js", "forge-boot.js", "plugin-host.js", "docextract-worker.js", "selfaudit.js", "module-loader.js", "python-ipc.js", "processguard.js", "test-runner-policy.js"]
          : [],
        // android/ is a program of its own: its scripts are opened by the app, not imported.
        skipDirs: isSelf ? ["skills", "android"] : [],
      })
      if (JSON_OUT) { emitJson({ target, testDir, ...report }); return }
      console.log(bold(`alfa selfaudit`) + dim(`  ${target}${testDir ? ` (tests: ${path.relative(target, testDir)})` : " (no test directory found)"}`))
      console.log(formatAudit(report, { limit: Number(flags.limit) > 0 ? Number(flags.limit) : 20 }))
      console.log(dim("\n  static analysis: it proves disconnection, never correctness — confirm each lead by reading the code"))
      return
    }
    // forge redteam — AUTHORIZED, read-only weakness analysis of code/config
    // the user owns. Reads local files only; never touches the network and
    // never writes an exploit. Gated by a signed scope file (no scope, no run).
    case "redteam": {
      const { loadScope, scopeTemplate, analyze, formatRedteamReport } = await import("./redteam.js")
      const { resolveWorkspace } = await import("./workspace.js")
      const scopePath = typeof flags.scope === "string" ? path.resolve(String(flags.scope)) : path.resolve(process.cwd(), ".forge-redteam-scope.json")
      if (flags["init-scope"]) {
        if (fs.existsSync(scopePath)) { err(`scope file already exists: ${scopePath}`); process.exit(1); return }
        fs.writeFileSync(scopePath, scopeTemplate())
        console.log(`wrote scope template: ${scopePath}`)
        console.log(dim("  edit it, set \"authorized\": true and your attestation, then: alfa redteam --scope " + path.relative(process.cwd(), scopePath)))
        return
      }
      const scope = loadScope(scopePath)
      if (!scope.ok) {
        err(`redteam refused — ${scope.reason}`)
        console.error(dim(`  this scan runs only against assets you attest you own or may test. Start one with: alfa redteam --init-scope`))
        process.exit(1); return
      }
      const target = positional[1] ? path.resolve(String(positional[1])) : resolveWorkspace({ cwd: process.cwd(), task: "" }).targetWorkspace
      if (!fs.existsSync(target)) { err(`no such directory: ${target}`); process.exit(1); return }
      const report = analyze({ dir: target, targets: scope.targets })
      if (JSON_OUT) { emitJson({ target, owner: scope.owner, ...report }); return }
      console.log(bold("alfa redteam") + dim(`  ${target}  (authorized by: ${scope.owner || "scope file"})`))
      console.log(formatRedteamReport(report, { limit: Number(flags.limit) > 0 ? Number(flags.limit) : 40, color: dim }))
      return
    }
    // v174: bench + selfaudit → one ranked list; `--run` hands the top item to
    // forge's own agent in a throwaway worktree, and keeps the change only as
    // a commit on an alfa/improve-… branch when the gate passes on the CHANGED
    // code. Never merged, pushed or applied to this checkout.
    case "project": case "add": case "bundles": case "remove": case "work": case "changes": case "sdk":
      await (await import("./projectcmds.js")).runProjectCommand(cmd, { flags, positional, config, json: JSON_OUT, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan } })
      return
    case "goal": {
      // work until a proof passes, inside limits (goal.js). The proof decides,
      // never the agent's word; your files change once, when it is reached.
      const G = await import("./goal.js")
      const say = (s) => { if (!JSON_OUT) console.log(s) }
      if (flags.list === true) {
        const all = G.listGoals(DEFAULT_DIR)
        if (JSON_OUT) { emitJson({ goals: all.map((g) => ({ id: g.id, status: g.status, objective: g.objective, proof: g.proof, cycles: g.cycles.length, updatedAt: g.updatedAt })) }); return }
        if (!all.length) console.log(dim('no goals yet — alfa goal "<objective>" --done "<command that passes when it is reached>"'))
        for (const g of all.slice(0, 20)) console.log(`${g.id}  ${String(g.status).padEnd(12)} ${g.objective.slice(0, 80)}`)
        return
      }
      const fail = (why) => { if (JSON_OUT) emitJson({ error: why }); else err(why); process.exit(1) }
      for (const f of ["done", "budget", "resume", "check"]) if (flags[f] !== undefined && (typeof flags[f] !== "string" || !flags[f].trim())) return fail(`--${f} needs a value`)
      const text = positional.slice(1).join(" ").trim()
      if (!text && !flags.resume) return fail('usage: alfa goal "<objective>" --done "<command>" [--budget \'2h, 500k tokens, $3, battery 20%\']\n       alfa goal --resume <id> ["<answer or hint>"] [--budget "<more>"]   ·   alfa goal --list')
      let limits = null
      if (flags.budget || !flags.resume) { limits = G.parseBudget(flags.budget ?? G.DEFAULT_BUDGET); if (limits.error) return fail(limits.error) }
      const cfg = await onboardIfMissing(config)
      const p = needProvider(cfg)
      if (!p) return
      if (limits?.costUsd != null && !findPrice(loadPrices(), { provider: p.name, model: p.model })) return fail(`the price of ${p.name}/${p.model} is not known, so a $ limit cannot be kept — give a token limit instead, or add the price (alfa prices)`)
      const { detectTestCommand } = await import("./router.js")
      let proof = flags.done ?? null
      if (!proof && !flags.resume) {
        say(dim("looking for a way to prove this…"))
        const { askForJson } = await import("./oneshot.js")
        const offer = await G.proposeProof({
          cwd: process.cwd(), objective: text, detectCheck: detectTestCommand,
          askModel: async ({ objective, own }) => (await askForJson({
            provider: p, maxTokens: 600,
            system: 'Propose ONE shell command that fails now and exits 0 only when the goal is truly reached in this project. Prefer the project\'s own tests or tools; it must only check, never change files, and must not be passable by an empty change. Answer only JSON: {"command": "...", "why": "one short sentence"}. If no honest command exists: {"command": "", "why": "what is missing"}.',
            content: `GOAL: ${objective}\nPROJECT FILES: ${fs.readdirSync(process.cwd()).filter((f) => !f.startsWith(".")).slice(0, 60).join(", ")}\nITS TEST COMMAND: ${own || "none found"}`,
          })).json,
        })
        if (!offer.proof) return fail(`this goal has no proof yet (${offer.why}). Say what must pass: alfa goal "${text}" --done "<command>"`)
        const { confirmUser, canAsk } = await import("./ask.js")
        say(`  proof: ${cyan(offer.proof)}  ${dim(offer.why)}`)
        if (JSON_OUT || !canAsk()) return fail(`no one is here to agree to this proof. Start it with: alfa goal "${text}" --done "${offer.proof}"`)
        if (!(await confirmUser("Is the goal reached when this command passes?"))) return fail('not started. Give your own proof with --done "<command>"')
        proof = offer.proof
      }
      const ac = new AbortController()
      const onStop = () => { if (!ac.signal.aborted) say(dim("\n  stopping: saving where it is…")); ac.abort() }
      process.on("SIGINT", onStop); process.on("SIGTERM", onStop)
      const { spawnAttempt } = await import("./tries.js")
      const pass = []
      for (const f of ["provider", "model", "think", "max-steps"]) if (typeof flags[f] === "string") pass.push(`--${f}`, flags[f])
      for (const f of ["deep", "single", "auto"]) if (flags[f] === true) pass.push(`--${f}`)
      const own = typeof cfg.agent?.check === "string" && cfg.agent.check.trim() ? cfg.agent.check.trim() : null
      const r = await G.runGoal({
        cwd: process.cwd(), objective: text, note: flags.resume ? text : null, proof, limits, resume: flags.resume ?? null, dataDir: DEFAULT_DIR, signal: ac.signal,
        check: flags.check === "none" ? null : flags.check ?? own ?? (detectTestCommand(process.cwd()) || null),
        runCycle: ({ task, ...c }) => spawnAttempt({ forgeEntry: process.argv[1], task, args: pass, ...c }),
        onProgress: (ev) => {
          if (ev.type === "start") say(`${bold("alfa goal")} ${dim(ev.goal.id)}  ${ev.goal.objective}\n${dim(`  done when: ${ev.goal.proof}${ev.goal.check ? ` · and ${ev.goal.check}` : ""} · ${p.name}/${p.model}`)}`)
          else if (ev.type === "measure") say(dim(`  · measuring ${ev.what}…`))
          else if (ev.type === "cycle") say(dim(`  · cycle ${ev.n}: working…`))
          else if (ev.type === "cycle-end") say(`  ${ev.cycle.kept ? green("✓ kept") : yellow("✗ discarded")}  cycle ${ev.cycle.n}: ${ev.cycle.why}`)
        },
      })
      process.removeListener("SIGINT", onStop); process.removeListener("SIGTERM", onStop)
      if (!r.ok) return fail(r.reason)
      if (JSON_OUT) emitJson(r.goal); else console.log("\n" + G.formatGoal(r.goal))
      process.exitCode = r.goal.status === "COMPLETED" && r.goal.applied?.ok ? 0 : 1
      return
    }
    case "improve": {
      const { planImprovements, formatPlan, runImprovement, formatRun, improveLoop, liveFailures } = await import("./improve.js")
      // parseArgs turns a bare `--item` into `true` and takes any string for
      // --run/--gate, so each is checked here: a typo must not quietly run
      // item 1 or a weaker gate than the one asked for.
      if (flags.run !== undefined && flags.run !== true && !/^[1-9]\d*$/.test(String(flags.run))) { err(`--run takes a positive count (got "${flags.run}")`); process.exit(1); return }
      if (flags.item !== undefined && (typeof flags.item !== "string" || !flags.item.trim())) { err("--item needs an item id — alfa improve lists them"); process.exit(1); return }
      if (flags.gate !== undefined && !["bench", "full"].includes(flags.gate)) { err(`--gate is bench or full (got "${flags.gate}")`); process.exit(1); return }
      if (flags.run === undefined && (flags.item !== undefined || flags.gate !== undefined)) { err("--item and --gate apply to a run — add --run"); process.exit(1); return }
      const { resolveWorkspace } = await import("./workspace.js")
      const root = resolveWorkspace({ cwd: process.cwd(), task: "Alfa itself" }).forgeRoot
      if (!fs.existsSync(path.join(root, ".git"))) { err(`alfa improve works on a git checkout of Alfa — ${root} is not one (npm installs cannot improve themselves)`); process.exit(1); return }
      const { runSuite } = await import("./benchsuite.js")
      const { analyzeModules } = await import("./selfaudit.js")
      if (!JSON_OUT) console.log(dim("measuring Alfa — bench suite + selfaudit (no model, no network)…"))
      const suite = await runSuite({ cwd: root, only: ["capability", "discipline", "programme", "speed"] })
      const auditOf = (dir) => analyzeModules({
        dir, testDir: path.join(dir, "tests"),
        entryPoints: ["forge.js", "alfa.js", "forge-boot.js", "plugin-host.js", "docextract-worker.js", "selfaudit.js", "module-loader.js", "python-ipc.js", "processguard.js", "test-runner-policy.js"],
        skipDirs: ["skills", "android"],
      })
      const { listRuns } = await import("./runlog.js")
      const audit = auditOf(root)
      const live = liveFailures(listRuns({ max: 200 }))
      const items = planImprovements({ suite, audit, live, limit: Number(flags.limit) > 0 ? Number(flags.limit) : 10 })
      if (flags.run === undefined) {
        if (JSON_OUT) { emitJson({ root, items }); return }
        console.log(formatPlan(items, { suite, audit }))
        return
      }
      const p = resolveProvider(config)
      if (!p || (!p.apiKey && p.name !== "ollama")) { err(`alfa improve --run needs a live model: ${cyan("alfa use <provider> --model <id>")}`); process.exit(1); return }
      const pick = typeof flags.item === "string" ? items.filter((it) => it.id === flags.item) : items
      if (!pick.length) { err(typeof flags.item === "string" ? `no item ${flags.item} in the current plan (alfa improve lists them)` : "nothing to improve — the plan is empty"); process.exit(1); return }
      const level = flags.gate === "bench" ? "bench" : "full"
      const { runAgent } = await import("./agent.js")
      const runs = await improveLoop({
        count: typeof flags.item === "string" ? 1 : Math.max(1, Number(flags.run) || 1), items: pick,
        replan: ({ run, skip }) => (run.measured ? planImprovements({ suite: run.measured.suite, audit: run.measured.audit, live, limit: 10, skip }) : null),
        run: async ({ item, base }) => {
        if (!JSON_OUT) console.log(bold(`\nalfa improve`) + dim(`  ${item.id} · ${p.name}/${p.model} · gate: ${level}`))
        const r = await runImprovement({
          root, item, base, runAgent, provider: p, config, level,
          measure: ({ dir, suite: s }) => ({ suite: s, audit: auditOf(dir) }),
          timeoutMs: Number(flags.timeout) > 0 ? Number(flags.timeout) * 1000 : undefined,
          onEvent: JSON_OUT ? null : (e) => {
            if (e.type === "worktree") console.log(dim(`  worktree ${e.dir} on ${e.branch}`))
            else if (e.type === "agent-done") console.log(dim(`  agent finished: ${e.status}${e.error ? ` — ${e.error}` : ""}`))
            else if (e.type === "gate") console.log(dim(`  gating ${e.files.length} changed file(s) on the changed code…`))
          },
        })
        if (!JSON_OUT) console.log(formatRun(r))
        return r
        },
      })
      for (const r of runs) delete r.measured
      if (JSON_OUT) { emitJson({ root, runs }); return }
      const kept = runs.filter((r) => r.verdict === "KEPT")
      console.log(dim(`\n  ${kept.length}/${runs.length} kept. Nothing was merged — review each branch, then merge it yourself.`))
      return
    }
    case "claims": {
      const { listClaims, getClaim, formatClaims, claimsPath } = await import("./claims.js")
      const cwd = process.cwd()
      const subject = (positional[1] || "").trim()
      if (subject) {
        const c = getClaim(cwd, subject)
        if (JSON_OUT) { emitJson({ subject, claim: c }); return }
        if (!c) { err(`no claim for ${subject}`); process.exit(1); return }
        console.log(formatClaims([c], { subject }).trimEnd())
        return
      }
      const rows = listClaims(cwd)
      if (JSON_OUT) { emitJson({ path: claimsPath(cwd), count: rows.length, claims: rows }); return }
      console.log(bold(`claims`) + dim(`  ${claimsPath(cwd)}`))
      console.log(formatClaims(rows).trimEnd())
      return
    }
    case "decisions": {
      const { listDecisions, getDecision, recordDecision, formatDecisions, decisionsPath } = await import("./decisions.js")
      const cwd = process.cwd()
      const sub = (positional[1] || "").trim()
      if (sub === "add") {
        const title = positional[2]
        const reason = positional.slice(3).join(" ")
        if (!title || !reason) { err("usage: alfa decisions add <title> <reason>"); process.exit(1); return }
        const r = recordDecision({ cwd, title, reason })
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(`decision ${r.title} recorded`)
        return
      }
      if (sub) {
        const d = getDecision(cwd, sub)
        if (JSON_OUT) { emitJson({ title: sub, decision: d }); return }
        if (!d) { err(`no decision for ${sub}`); process.exit(1); return }
        console.log(formatDecisions([d]).trimEnd())
        return
      }
      const rows = listDecisions(cwd)
      if (JSON_OUT) { emitJson({ path: decisionsPath(cwd), count: rows.length, decisions: rows }); return }
      console.log(bold(`decisions`) + dim(`  ${decisionsPath(cwd)}`))
      console.log(formatDecisions(rows).trimEnd())
      return
    }
    case "knowledge": {
      const { listClaims } = await import("./claims.js")
      const { listDecisions, formatKnowledgePane } = await import("./decisions.js")
      const { loadGapStats } = await import("./knowgap.js")
      const { listDownloads } = await import("./skilldl.js")
      const cwd = process.cwd()
      const stats = loadGapStats(cwd)
      const pane = {
        claims: listClaims(cwd),
        decisions: listDecisions(cwd),
        gaps: { gaps: Object.values(stats.domains || {}) },
        downloads: listDownloads(),
      }
      if (JSON_OUT) { emitJson(pane); return }
      console.log(formatKnowledgePane(pane).trimEnd())
      return
    }
    case "experiment": {
      const { runExperiment, formatExperimentReport, benchmarkPlaybook } = await import("./experiment.js")
      const cwd = process.cwd()
      const sub = (positional[1] || "").trim()
      if (sub === "bench") {
        const playbook = positional.slice(2).join("\n")
        const r = benchmarkPlaybook({ playbook, repair: flags.repair || "" })
        if (JSON_OUT) { emitJson(r); return }
        console.log(`benchmark  winner=${r.winner}  playbook=${r.playbookScore}  repair=${r.repairScore}`)
        return
      }
      const id = sub
      if (!id) { err("usage: alfa experiment <domain> [--command <cmd>] | alfa experiment bench"); process.exit(1); return }
      const command = typeof flags.command === "string" ? flags.command : ""
      const r = runExperiment({ cwd, id, command, task: flags.task || `close knowledge gap ${id}` })
      if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
      console.log(formatExperimentReport(r).trimEnd())
      if (!r.ok && !r.skipped) process.exit(1)
      return
    }
    case "empirics": {
      const { loadEmpirics, pickModelEmpiric, formatEmpiric } = await import("./empirics.js")
      const rows = pickModelEmpiric({ limit: 12 })
      if (JSON_OUT) { emitJson({ path: (await import("./empirics.js")).empiricPath(), items: loadEmpirics().items, pick: rows }); return }
      console.log(bold("model empirics") + dim("  (real outcomes, not the static registry)"))
      if (!rows.length) console.log(dim("  none yet — outcomes record after runs"))
      else console.log(formatEmpiric(rows))
      return
    }
    case "variant":
    case "variants": {
      const { authorVariant, listVariants, pickVariant, formatVariants, recordVariantOutcome } = await import("./variant.js")
      const sub = (positional[1] || "list").toLowerCase()
      const cwd = process.cwd()
      if (sub === "list") {
        const fam = positional[2] || null
        const rows = listVariants(cwd, fam)
        if (JSON_OUT) { emitJson({ variants: rows }); return }
        console.log(bold(`strategy variants (${rows.length})`) + dim("  family+strategy+version+fingerprint — siblings coexist"))
        if (!rows.length) console.log(dim("  none — alfa variant add <family> <strategy> --repair \"…\""))
        for (const v of rows) {
          console.log(`  ${String(v.name).padEnd(36)} ${v.lifecycle || "CANDIDATE"}  ${v.strategy} v${v.version}  rate=${Math.round((v.rate || 0) * 100)}%`)
        }
        return
      }
      if (sub === "add") {
        const family = positional[2]
        const strategy = positional[3]
        const repair = typeof flags.repair === "string" ? flags.repair : positional.slice(4).join(" ")
        if (!family || !strategy || !repair) { err("usage: alfa variant add <family> <strategy> --repair \"what worked\""); process.exit(1); return }
        const r = authorVariant({ cwd, family, strategy, repair, task: flags.task || "" })
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        ok(`variant ${r.name}  CANDIDATE  fp ${String(r.fingerprint).slice(0, 12)}…`)
        return
      }
      if (sub === "pick") {
        const task = positional.slice(2).join(" ") || "medium repair"
        const rows = pickVariant(task, { cwd })
        if (JSON_OUT) { emitJson({ task, variants: rows }); return }
        console.log(formatVariants(rows) || dim("  none"))
        return
      }
      if (sub === "score") {
        const name = positional[2]
        const pass = positional[3] !== "fail"
        if (!name) { err("usage: alfa variant score <name> [ok|fail]"); process.exit(1); return }
        const rec = recordVariantOutcome({ cwd, name, ok: pass })
        if (!rec) { err(`unknown variant "${name}"`); process.exit(1); return }
        if (JSON_OUT) { emitJson(rec); return }
        ok(`scored ${name}  ${Math.round((rec.rate || 0) * 100)}% n=${rec.samples}`)
        return
      }
      err("unknown: alfa variant — use list | add | pick | score")
      process.exit(1)
      return
    }
    case "knowtype":
    case "knowtypes": {
      const { recordKnowledge, listKnowledge, pickKnowledge, formatKnowtype, KTYPE } = await import("./knowtype.js")
      const sub = (positional[1] || "list").toLowerCase()
      const cwd = process.cwd()
      if (sub === "list") {
        const rows = listKnowledge(cwd, positional[2] || null)
        if (JSON_OUT) { emitJson({ items: rows }); return }
        console.log(bold(`typed knowledge (${rows.length})`) + dim("  FACT > EXPERIENCE > LESSON > HYPOTHESIS (unproven)"))
        if (!rows.length) console.log(dim("  none — alfa knowtype add FACT|EXPERIENCE|LESSON|HYPOTHESIS <text>"))
        for (const r of rows) {
          const tag = r.type === KTYPE.HYPOTHESIS ? "HYPOTHESIS (unproven)" : r.type
          console.log(`  ${tag.padEnd(22)} ${r.text}`)
        }
        return
      }
      if (sub === "add") {
        const type = positional[2]
        const text = positional.slice(3).join(" ")
        if (!type || !text) { err("usage: alfa knowtype add FACT|EXPERIENCE|LESSON|HYPOTHESIS <text> [--evidence …]"); process.exit(1); return }
        const r = recordKnowledge({ cwd, type, text, evidence: flags.evidence || "", source: "cli" })
        if (JSON_OUT) { emitJson(r); if (!r.ok) process.exit(1); return }
        if (!r.ok) { err(r.error); process.exit(1); return }
        const note = r.demoted ? " (FACT without evidence → HYPOTHESIS)" : ""
        ok(`${r.type} ${r.id}${note}`)
        return
      }
      if (sub === "pick") {
        const task = positional.slice(2).join(" ") || "medium repair"
        const rows = pickKnowledge(task, { cwd })
        if (JSON_OUT) { emitJson({ task, items: rows }); return }
        console.log(formatKnowtype(rows) || dim("  none"))
        return
      }
      err("unknown: alfa knowtype — use list | add | pick")
      process.exit(1)
      return
    }
    case "roles": {
      const { roleCatalog } = await import("./agentmanager.js")
      const rows = roleCatalog()
      if (JSON_OUT) { emitJson({ roles: rows }); return }
      console.log(bold("agent roles"))
      for (const r of rows) console.log(`  ${r.role.padEnd(12)} ${r.readOnly ? "read-only" : "writer (main only)"}`)
      return
    }
    default:
      err(`unknown command "${cmd}"`)
      printHelp()
      process.exit(1)
  }
}

// v20.2 (P2-6): FORGE_DEBUG=1 prints a compact per-run tool breakdown to stderr.
/**
 * A desktop toast for the run nobody watched finish — v140.
 *
 * `osc.js` shipped at v136 with this emitter and no caller. Gated on
 * elapsed time because a toast for a run the user just watched complete is
 * noise printed on top of output already on their screen. `notify()` itself
 * returns "" whenever the terminal cannot do OSC 777, so this is safe to
 * call unconditionally on any terminal.
 */
async function notifyIfUnattended(res, t0, task) {
  try {
    const elapsed = Date.now() - t0
    // Checked BEFORE the import, so a short run never even loads osc.js.
    if (elapsed < UNATTENDED_RUN_MS) return
    const { notify } = await loadOsc()
    const verdict = res?.status && res.status !== "COMPLETED" ? res.status : "done"
    process.stdout.write(notify(`Alfa — ${verdict}`, `${String(task ?? "").slice(0, 80)} · ${(elapsed / 1000).toFixed(0)}s`))
  } catch { /* a toast must never affect the run's outcome */ }
}

function debugRunSummary(res) {
  if (process.env.FORGE_DEBUG !== "1" || !res) return
  const counts = {}
  for (const t of res.toolLog ?? []) counts[t.name] = (counts[t.name] || 0) + 1
  const breakdown = Object.entries(counts).sort((a, b) => b[1] - a[1]).map(([n, c]) => `${n}×${c}`).join(" ")
  console.error(dim(`  [debug] steps=${res.steps} toolCalls=${res.toolLog?.length ?? 0} runId=${res.runId ?? "-"} wrote=${!!res.wrote}${breakdown ? " • " + breakdown : ""}`))
  // v20.5: what the tool intelligence layer actually did this run
  const t = res.toolStats
  if (t) {
    const fails = Object.entries(t.byFailure ?? {}).map(([k, v]) => `${k}×${v}`).join(" ")
    console.error(dim(`  [debug] tools: ok=${t.ok} failed=${t.failed} blocked=${t.blocked} cached=${t.cached} verified=${t.verified}${t.verifyFailed ? ` verifyFailed=${t.verifyFailed}` : ""}${fails ? " • " + fails : ""}`))
  }
}

function coerce(v) {
  if (v === "true") return true
  if (v === "false") return false
  if (v !== "" && !Number.isNaN(Number(v))) return Number(v)
  return v
}

function printHelp() {
  console.log(`
${bold(magenta("⬢ Alfa"))} v${VERSION} — standalone terminal AI agent (no server needed)

${bold("usage")}
  ${cyan("alfa")}                        AutoPick the best working model → chat, all tools ON (zero questions)
  ${cyan("alfa --pick")}                 the classic model chooser (Enter = default, ✓ tested / FREE badges)
  ${cyan('alfa ask "summarize git log"')} quick one-shot answer ${dim('(or: echo q | alfa ask)')}
  ${cyan('alfa chat -m "hi"')}           one-shot chat        ${dim("--continue = resume last session")}
  ${cyan('alfa resume <n|id>')}          resume a saved session (messages + cwd + usage)
  ${cyan('alfa agent "fix the bug"')}    coding agent — uses what the task needs (bash, files, images, browser, web, git views, memory, sub-agents)
  ${cyan('alfa agent --auto "task"')}    force the orchestrator ${dim("(plan → workers → verify; bigger tasks get it by default)")}
  ${cyan('alfa agent --single "task"')}  force the single loop ${dim("(ALFA_RUN_MODE=single|meta|auto, or agent.autonomous in config)")}
  ${cyan('alfa agent --tries 3 "task"')}  up to 3 attempts in separate worktrees; the first that passes your tests is applied ${dim('(--check "cmd", --parallel N, --keep-tries)')}
  ${cyan("alfa --yolo …")}            FULL CONTROL for ONE process — every layer that can refuse, pause or freeze is off ${dim("(tools.yolo + tools.autoApprove in Alfa's config.json make it permanent)")}
  ${cyan("alfa yolo [on|off|status]")}  the resolved control state: shell, governor, critique, ceiling, grants — and the rails YOLO never turns off
  ${cyan("alfa --safe …")}              the opposite of --yolo for one process ${dim("(ALFA_YOLO=0)")}
  ${cyan('alfa agent --plan "task"')}    plan first (read-only), confirm, then execute ${dim("(plan saved to .forge/plans/)")}
  ${cyan("alfa plan list|show|apply")}   review a saved plan, or execute one later: ${cyan("alfa plan apply <n|slug>")}
  ${cyan("alfa undo")}                   restore files changed by the last tool edit ${dim("(--run = roll back the whole last agent run)")}
  ${cyan('alfa run --repo o/n "task"')}  clone → fresh branch → run → verified commit ${dim("(--base B, --branch N, --pr = push + gh pr create)")}
  ${cyan("alfa web")}                    the browser app: chat + agent in one conversation, attach any file, export, settings ${dim("(127.0.0.1 only; --port N, --open; workspace + queue at /workspace)")}
  ${cyan('alfa route "task"')}           which model each part of a run would use, and why ${dim("(nothing runs; --json)")}
  ${cyan("alfa chain")}                  the model chain: planner / worker / coder / reviewer + fallbacks ${dim("(set, unset, clear, test)")}
  ${cyan('alfa queue add "task"')}      line tasks up; ${cyan("alfa queue run")} runs them one after another ${dim("(list, remove, retry, release, clear; --stop-on-fail, --max N, --parallel N = worktrees)")}
  ${cyan("alfa tasks")}                  list autonomous tasks (state/DAG/segments) ${dim("(--resume <id> continue an interrupted one, --json)")}
  ${cyan("alfa onboard")}                setup wizard (provider → model → API key → verify, saved at every step)
  ${cyan("alfa config")}                 interactive config menu (add provider / model / key / test)
  ${cyan("alfa config show|path|get|set|unset")}
  ${cyan("alfa doctor")}                 connectivity + latency check   ${dim("--all = every provider  --tools = self-test every tool")}
  ${cyan("alfa sessions")}               list saved conversations ${dim("(--search \"text\" to find one; store auto-capped at 300)")}
  ${cyan("alfa skills [--check]")}        list skills, or --check to validate them (names, descriptions, links)
  ${cyan("alfa skill download <url>")}    download a skill to <data>/skill-downloads (CANDIDATE only — DOWNLOAD ≠ VERIFY)
  ${cyan("alfa skill verify <name|all>")}  structurally verify a downloaded skill (pass → VERIFIED, fail → INACTIVE)
  ${cyan("alfa skill promote <name>")}   human override VERIFIED → ACTIVE
  ${cyan("alfa skill autopromote <name>")}  ACTIVE only if every gate passes ${dim("never on download/structural")}
  ${cyan("alfa skill caps <name>")}      extract reusable capabilities from SKILL.md
  ${cyan("alfa skill benchmark <name>")}  measured rates from evidence ${dim("UNKNOWN when structural only")}
  ${cyan("alfa skill learn <name>")}      extract procedures from a VERIFIED skill (indexing is not learned)
  ${cyan("alfa skill ttl <name> [<ms>]")} per-skill TTL override (ms); omit ms to print
  ${cyan('alfa tool make "<job>"')}       have a tool written and tested, then decide if it may be used ${dim("(--in file --out file-with-the-right-answer · life | show | test | activate | deactivate | rollback <name>)")}
  ${cyan("alfa tool download <url>")}     download a tool to <data>/tool-downloads (CANDIDATE, never <data>/tools)
  ${cyan("alfa tool verify <name|all>")}   structurally verify a downloaded tool (hostless playbook, never plugin-host)
  ${cyan("alfa mcp catalog [query]")}      browse 100 GitHub-backed MCP presets; info/add/test/remove one explicitly
  ${cyan("alfa memory")}                 inspect long-term memory   ${dim("list | add \"note\" | forget <n> | clear | prune   (--project / --all)")}
  ${cyan("alfa data")}                   Alfa-owned data root      ${dim("status | gaps | reset gaps | migrate [--remove-old]   (<data> below: Alfa's own folder, or ALFA_HOME; API keys in ~/.config/alfa/keys.json)")}
  ${cyan("alfa claims [subject]")}       per-claim subject store    ${dim("<data>/projects/<hash>/claims.json — not a second memory")}
  ${cyan("alfa cognition [show|path] [\"intent\"]")}  unified cognitive core ${dim("user model + contract + governor; original intent is frozen")}
  ${cyan("alfa decisions [add]")}        architecture decision log  ${dim("<data>/projects/<hash>/decisions.json")}
  ${cyan("alfa knowledge")}              knowledge pane             ${dim("claims + decisions + gaps + downloads")}
  ${cyan("alfa skill ingest <path>")}     ZIP / folder / SKILL.md → CANDIDATE ${dim("(extracts SKILL.md only; DOWNLOAD ≠ TRUST)")}
  ${cyan("alfa variant list")}           strategy variants ${dim("family + strategy + version + fingerprint")}
  ${cyan("alfa knowtype list")}          typed knowledge ${dim("FACT | EXPERIENCE | LESSON | HYPOTHESIS — hypothesis is never a fact")}
  ${cyan("alfa variant add <fam> <s>")}  author a CANDIDATE sibling ${dim("--repair \"…\"  never overwrites ACTIVE")}
  ${cyan("alfa roles")}                  multi-agent roles ${dim("planner is read-only; one writer")}
  ${cyan("alfa experiment <domain>")}    hypothesis → focused test → recordGapOutcome ${dim("--command <cmd>  (never invents npm test)")}
  ${cyan("alfa embeddings")}             semantic retrieval (BM25+embeddings hybrid) status ${dim("(enable: alfa config set retrieval.embeddings.enabled true)")}
  ${cyan("alfa bench")}                  ALFA-SUITE — capability + discipline + programme + speed + autonomy ${dim("(--lane <name>, --discipline prompt|loop|harness|context|graph, --json)")}
  ${cyan("alfa bench --cases")}          ALFA-BENCH — the frozen decision-quality cases only ${dim("(--list, --json)")}
  ${cyan("alfa selfaudit [dir]")}        capability that exists but nothing calls ${dim("(--limit N, --json)  the analysis that produced v100–v104, mechanized")}
  ${cyan("alfa project")}                 what this project has for agents (AGENTS.md, CLAUDE.md, .cursor/, .claude/) ${dim("(allow [name] | deny <name> for its skills, servers and hooks)")}
  ${cyan("alfa add <link|zip|folder>")}   look at a skill, plugin, MCP server or rules, then install on your yes ${dim("(--here copies rules into this project; alfa bundles | alfa remove <name>)")}
  ${cyan("alfa sdk")}                     the SDKs this project asks for ${dim("(install <name[@version]> | update | remove <name> | check [-- command])")}
  ${cyan("alfa work")}                    everything running, waiting and finished here ${dim("(--all --json)")}
  ${cyan("alfa changes [file]")}          what the last run changed, block by block ${dim("(changes drop <file> [1,3] | changes keep [file] [2])")}
  ${cyan('alfa goal "<objective>"')}      works until it is proven done ${dim("--done \"<command>\" the proof · --budget '2h, 500k tokens, $3, battery 20%' · --resume <id> [\"answer\"] · --list · your files change once, when it is reached")}
  ${cyan("alfa improve [--run [N]]")}     bench + selfaudit → one ranked to-do list; --run hands the top item to Alfa's own agent ${dim("(throwaway worktree; kept only if the gate passes on the changed code, as an alfa/improve-… branch — never merged for you; --item ID, --gate bench|full)")}
  ${cyan("alfa redteam [dir] --scope <f>")} AUTHORIZED, read-only weakness scan of your OWN code/config ${dim("(--init-scope writes a template; --limit N, --json)  local files only — no network, no exploits; needs a signed scope file")}
  ${cyan("alfa eval --compare p/m,…")}   Alfa's model vs other models on the SAME hidden-test tasks ${dim("(model locked; ranked by solved, then false completions, then tokens; gaps inside the noise margin are TOO CLOSE TO CALL)")}
  ${cyan("alfa eval")}                   CODING ABILITY — real agent, real broken repos, HIDDEN tests ${dim("(--list, --task <id>, --json)  needs a live model; reports FALSE COMPLETIONS")}
                                 ${dim("a run that changes files without a passing check is reported as unverified — one nudge to check first: alfa config set agent.verifyNudge false to disable, agent.requireVerification true to make it INCOMPLETE")}
                                 ${dim("every run is reviewed (secrets touched, blast radius vs tests, unknown impact) — agent.review: report (default) | enforce (blockers → INCOMPLETE) | off")}
                                 ${dim("completion levels (implemented → tested → verified → accepted → complete) are reported; agent.requireCompletion: off (default) | VERIFIED | ACCEPTED | COMPLETE makes runs that change files reach it — one push to close the gap, then INCOMPLETE / WAITING")}
  ${cyan("alfa prices")}                 the price table every reported cost comes from ${dim("(<data>/prices.json or ALFA_PRICES; USD per 1M tokens; no table = cost unknown, never a guess)")}
  ${cyan("alfa plugins")}                list user tool plugins from <data>/tools ${dim("(*.mjs → agent tools; learned playbooks listed, not hosted)")}
  ${cyan("alfa tools")}                   capability registry: risk, read/write, parallel-safety, verification ${dim('(--route "task", <name>, --json)')}
  ${cyan("alfa use <provider> --model <id>")}  switch provider and/or model
  ${cyan("alfa models [provider] [--free]")}    list models — --free = OpenRouter free tier only

${bold("terminal + deep (v19/v20)")}
  in chat: type Linux commands (${cyan("ls")}, ${cyan("git status")}, ${cyan("cat file")}) — they EXECUTE in the chat like a real terminal
  ${cyan("!<command>")}               force-execute a shell command • cd/export persist • output shared with the model
  ${cyan("--think")} / ${cyan("/think")} <level>    how hard to think: low | medium | high | xhigh | max | auto ${dim("(/think saves it; a level the model does not offer becomes the nearest one it does)")}
  ${cyan("--deep")} / ${cyan("/deep")}             DEEP THINKING — the same as --think high: bigger budgets, verify-first
  ${cyan("--profile")} / ${cyan("/profile")}       effort profile: fast | balanced | deep | auto (auto = deep for complex tasks)

${bold("control (v88 shell + v122 YOLO — one switch, one report)")}
  ${cyan("alfa yolo")}                   print the resolved state of EVERY layer: shell, autoApprove, governor authority,
                              pre-edit critique, risk ceiling, and the grants (sudo, scope, traversal, eval, upload)
  ${cyan("alfa yolo on|off")}            persist the umbrella switch (tools.yolo in Alfa's config.json)
  shell commands are risk-classified for honest labels, never refused and never paused (v88 "noguard" — the owner's standing decision)
  governor INSPECT/VERIFY/ASK and the critique checklist still RUN and still narrate — under YOLO they advise instead of vetoing
  pin one layer without touching the rest: ${cyan("alfa config set governor.enforce always|never|auto")} · ${cyan("critique.enforce")}
  YOLO never turns off: project-config privilege strip · injection fence on tool results · secret redaction ·
  atomic/TOCTOU-safe writes · socket pinning on URL fetches — those defend you from OTHER people's code, not from
  yourself; and read-only workers keep their write refusal while the completion gate keeps needing evidence,
  because those two are correctness (a result must mean something), not permission over your machine
  sandbox is OPT-IN only (${cyan("ALFA_SANDBOX=1")} + working bwrap) • writes are TOCTOU-safe (securefs) • tool results secret-redacted
  sub-agents read-only (writes refused; under YOLO their bash commands are CLASSIFIED, not allowlisted) • depth-capped, timed out
  URL fetches stay DNS/socket-pinned (hijack-proof); ${cyan("fetch_url")} allows private targets
${bold("environment (full power on any device — Termux/NetHunter ready)")}
  ${cyan("ALFA_SHELL=<path>")}            override the shell (auto: /bin/sh → $PREFIX/bin/sh on Termux → $SHELL)
  ${cyan("ALFA_YOLO=0|1")}                force the full-control umbrella for ONE process (1 = every layer off, 0 = back on)
  ${cyan("ALFA_GOVERNOR=0|1")}           pin ONLY the governor's tool veto (1 = freeze/hide tools mid-run)
  ${cyan("ALFA_CRITIQUE_ENFORCE=0|1")}    pin ONLY the pre-edit critique's BLOCK/ASK
  ${cyan("ALFA_ALLOW_PRIVATE_URLS=1")}     private-network targets allowed in web_search/browser fetches
  ${cyan("ALFA_SKILL_ALLOW_PRIVATE=1")}    allow skill download from private mirrors
  ${cyan("ALFA_BLAST_RADIUS=0")}           disable the per-edit blast-radius prediction note
  ${cyan("ALFA_CRITIQUE=0")}               disable the pre-edit self-critique checklist (secret paths, missing targets, edit thrash, hub files)
  ${cyan("ALFA_FASTWISE=0")}               disable idle cache warming + likely-next prefetch (world snapshot, semantic chunks)
  ${cyan("ALFA_INDEX=0")}                  disable the persistent parse cache
  ${cyan("ALFA_FAILOVER=1")}               provider failover on outages (also: ${cyan("config set failover true")})

${bold("resilience")}
  ${cyan("alfa config set failover true")}  agent AND chat fall through to the next configured provider on outages ${dim("(or ALFA_FAILOVER=1)")}
  ${cyan("alfa memory")}                  curate long-term memory: list | add | forget <n> | clear | prune

${bold("flags")}
  --provider <name>  --model <id>  --key <api-key>  --base-url <url>  --think <level>  --deep  --pick  --profile <p>  --yolo  --safe
  --yolo / --safe     full control for this process (nothing refused, nothing paused, nothing frozen) / the opposite
  --json (machine-readable output: sessions/models/plugins/skills --check/memory list)  •  ALFA_DEBUG=1 (agent trace)
  --config <path>    --cwd <dir> (agent)  --plan (agent)  --continue  --resume <n|id>  -m "message"  --no-color

${bold("config file")}  ${USER_CONFIG_PATH}  (chmod 600, env vars as fallback)
${bold("providers")}     ${CATALOG.map((c) => c.name).join(", ")}
${bold("custom provider")}  ${cyan("alfa provider add <name> <https://baseUrl>")} ${dim("[--model m] [--key k] [--protocol openai|anthropic]")}
              auto-discovers models, probes, records health → first-class provider
              ${cyan("alfa provider test [name]")}  ${cyan("alfa provider set-key <name> <KEY>")}  ${cyan("alfa provider remove <name>")}
              env keys join failover after a green probe (alfa provider test)
${bold("uninstall")}     ${cyan("npm uninstall -g forge-agent-cli")}
`)
}

// v129: importing this module must NOT launch the CLI. tests/test-v129.mjs
// imports every module to read its real export list, and before this guard that
// import started an interactive session instead. argv[1] is realpath'd because
// `npm i -g` installs the bin as a SYMLINK — comparing the raw path would make
// `forge` a silent no-op for every global install.
// Phase 4: alfa.js (the installed bin) marks itself as the entry before
// importing this module, so the compile cache it enables covers forge.js too.
const RUN_AS_ENTRY = globalThis.__FORGE_ENTRY__ === true || (() => {
  try { return fs.realpathSync(process.argv[1]) === fs.realpathSync(new URL(import.meta.url).pathname) } catch { return false }
})()

if (RUN_AS_ENTRY) {
  main().catch((e) => {
    err(e?.message ?? String(e))
    process.exit(1)
  })
}
