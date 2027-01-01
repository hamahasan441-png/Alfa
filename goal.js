/**
 * Alfa — goal mode: work until it is proven done (plan 3.1, increment 5).
 *
 *   alfa goal "<objective>" --done "<proof>" --budget '2h, 500k tokens, $3, battery 20%'
 *
 * The proof is a command; it passes when the goal is reached. Each cycle is a
 * real `alfa agent` (understand, plan, act, test, critique) in its own git
 * worktree, started from the best state so far. Then ALFA, not the agent,
 * measures: the proof, and the project's own tests. A candidate that measures
 * better becomes the best state; any other is discarded and the next cycle is
 * told what did not work and why.
 *
 *   the proof passes, and no required check is red   COMPLETED, applied
 *   time, tokens, cost or battery is spent           BUDGET, resumable
 *   three cycles without a measured gain             STALLED, best kept
 *   you stop it, or a decision is yours              STOPPED / NEEDS_YOU
 *
 * It uses the pieces of --tries (tries.js) and worktree.js: no second
 * controller, no second way to start an agent. Your checkout is touched once,
 * at the end, and only when the goal is reached. Until then the best state is
 * a commit under refs/alfa/goals/<id>, so a restart continues from it.
 */
import fs from "node:fs"
import path from "node:path"
import crypto from "node:crypto"
import { runGit, probeGit, createWorktree, removeWorktree, mergeBack } from "./worktree.js"
import { repoRoot, readSeed, checkoutState, plantSeed, runCheck, EXCLUDE, IDENT } from "./tries.js"
import { resolveScript } from "./suitecover.js"
import { writeStateFile } from "./securefs.js"
import { pidAlive } from "./procid.js"

export const GOAL = Object.freeze({ RUNNING: "RUNNING", COMPLETED: "COMPLETED", BUDGET: "BUDGET", STALLED: "STALLED", STOPPED: "STOPPED", NEEDS_YOU: "NEEDS_YOU", ALREADY: "ALREADY_TRUE" })
export const STALL_CYCLES = 3
export const DEFAULT_BUDGET = "2h"
const PROOF_TIMEOUT_MS = 10 * 60_000
const one = (s, n = 200) => String(s ?? "").replace(/\s+/g, " ").trim().slice(0, n)

// ---- limits --------------------------------------------------------------------

/** "2h, 500k tokens, $3, battery 20%" → { ms, tokens, costUsd, battery }, or { error }. */
export function parseBudget(text) {
  const out = { ms: null, tokens: null, costUsd: null, battery: null }
  const parts = String(text ?? "").split(/[,;+]|\band\b/i).map((s) => s.trim())
  // Between double quotes a shell turns "$3" into nothing: a limit that was typed must not vanish.
  if (parts.length > 1 && parts.includes("")) return { ...out, error: `a limit is empty — in a shell, write the budget between single quotes: '2h, $3'` }
  for (const p of parts.filter(Boolean)) {
    let m
    if ((m = /^(?:\$\s*(\d+(?:\.\d+)?)|(\d+(?:\.\d+)?)\s*(?:\$|usd|dollars?))$/i.exec(p))) out.costUsd = Number(m[1] ?? m[2])
    else if ((m = /^(\d+(?:\.\d+)?)\s*([km])?\s*(?:tok|tokens?)$/i.exec(p))) out.tokens = Math.round(Number(m[1]) * ({ k: 1e3, m: 1e6 }[m[2]?.toLowerCase()] ?? 1))
    else if ((m = /^(?:battery\s*(\d{1,2})\s*%?|(\d{1,2})\s*%\s*battery)$/i.exec(p))) out.battery = Number(m[1] ?? m[2])
    else if (/^(?:\d+(?:\.\d+)?\s*(?:h|hours?|hrs?|m|min|minutes?|s|sec|seconds?)\s*)+$/i.test(p)) {
      let ms = 0
      for (const t of p.matchAll(/(\d+(?:\.\d+)?)\s*(h|m|s)/gi)) ms += Number(t[1]) * { h: 3600e3, m: 60e3, s: 1e3 }[t[2].toLowerCase()]
      out.ms = (out.ms ?? 0) + ms
    } else return { ...out, error: `"${p}" is not a limit — use e.g. "2h", "500k tokens", "$3", "battery 20%"` }
  }
  if (out.ms == null && out.tokens == null && out.costUsd == null && out.battery == null) return { ...out, error: "a budget needs at least one limit, e.g. \"2h\" or \"500k tokens\"" }
  if ([out.ms, out.tokens, out.costUsd].some((v) => v != null && !(v > 0))) return { ...out, error: "a limit must be more than zero" }
  return { ...out, error: null }
}

/** Battery percent while discharging; null when plugged in or unknown. */
export function readBattery(dir = "/sys/class/power_supply") {
  try {
    for (const n of fs.readdirSync(dir)) {
      const get = (f) => { try { return fs.readFileSync(path.join(dir, n, f), "utf8").trim() } catch { return "" } }
      if (get("type") === "Battery" && /discharging/i.test(get("status"))) return Number(get("capacity"))
    }
  } catch { /* no battery here */ }
  return null
}

/** The first limit that is reached, in words, or null. */
export function spentLimit({ limits = {}, spent = {}, battery = null }) {
  if (limits.ms != null && spent.ms >= limits.ms) return `the time limit (${words.time(limits.ms)}) is reached`
  if (limits.tokens != null && spent.tokens >= limits.tokens) return `the token limit (${limits.tokens.toLocaleString("en-US")}) is reached`
  if (limits.costUsd != null && spent.costUsd >= limits.costUsd) return `the cost limit ($${limits.costUsd}) is reached`
  if (limits.costUsd != null && spent.unpriced) return "the cost of this model is not known, so the cost limit cannot be kept"
  if (limits.battery != null && battery != null && battery <= limits.battery) return `the battery is at ${battery}% (limit ${limits.battery}%)`
  return null
}
const words = {
  time: (ms) => (ms >= 3600e3 ? `${+(ms / 3600e3).toFixed(1)}h` : ms >= 60e3 ? `${+(ms / 60e3).toFixed(1)}m` : `${Math.round(ms / 1000)}s`),
}

// ---- measuring -----------------------------------------------------------------

/** What a proof's output counts: an own "score: N", else passed/failed tests. */
export function countsIn(output) {
  const t = String(output ?? "").replace(/\x1b\[[0-9;]*m/g, "")
  const last = (re) => { let v = null; for (const m of t.matchAll(re)) v = Number(m[1]); return v }
  return {
    score: last(/^\s*score\s*[:=]\s*(-?\d+(?:\.\d+)?)/gim),
    failed: last(/(?:^|[^\w.])(\d+)\s+(?:tests?\s+)?(?:failed|failing|failures?)\b/gim) ?? last(/(?:^|\n)\s*[#ℹ]\s*fail\s+(\d+)/g),
    passed: last(/(?:^|[^\w.])(\d+)\s+(?:tests?\s+)?(?:passed|passing)\b/gim) ?? last(/(?:^|\n)\s*[#ℹ]\s*pass\s+(\d+)/g),
  }
}

/** Is measurement `a` better than `b`? { better, why } — equal is not better. */
export function compare(a, b) {
  if (b.check?.ok && a.check && !a.check.ok) return { better: false, why: `it broke a required check (${a.check.command})` }
  if (a.proof.ok !== b.proof.ok) return a.proof.ok ? { better: true, why: "the proof passes" } : { better: false, why: "the proof passed before and does not now" }
  const x = a.proof.counts, y = b.proof.counts
  if (x.score != null && y.score != null && x.score !== y.score) return { better: x.score > y.score, why: `score ${y.score} → ${x.score}` }
  if (x.failed != null && y.failed != null && x.failed !== y.failed) {
    // fewer failures by running fewer tests is no gain
    if (x.failed < y.failed && x.passed != null && y.passed != null && x.passed < y.passed) return { better: false, why: `fewer tests ran (${y.passed} passed before, ${x.passed} now)` }
    return { better: x.failed < y.failed, why: `failures ${y.failed} → ${x.failed}` }
  }
  if (x.passed != null && y.passed != null && x.passed !== y.passed) return { better: x.passed > y.passed, why: `passed ${y.passed} → ${x.passed}` }
  if (b.check && a.check && a.check.ok && !b.check.ok) return { better: true, why: `${a.check.command} passes now` }
  if (b.check && a.check && !b.check.ok) {
    const c = countsIn(a.check.output).failed, d = countsIn(b.check.output).failed
    if (c != null && d != null && c < d) return { better: true, why: `${a.check.command}: failures ${d} → ${c}` }
  }
  return { better: false, why: "nothing measured better" }
}

/** Files the proof is made of, as the project has them now: changing one is not reaching the goal. */
export function proofFiles(proof, cwd) {
  const out = new Set()
  for (const step of resolveScript(proof, cwd) ?? [String(proof)]) {
    for (const w of step.split(/[\s|;&]+/)) {
      const f = w.replace(/^['"]|['"]$/g, "").replace(/^\.\//, "")
      if (f && !f.startsWith("-") && !path.isAbsolute(f) && !f.startsWith("..")) { try { if (fs.statSync(path.join(cwd, f)).isFile()) out.add(f) } catch { /* not a file */ } }
    }
  }
  return [...out]
}

async function measure({ dir, proof, check, signal }) {
  const p = await runCheck(proof, { cwd: dir, timeoutMs: PROOF_TIMEOUT_MS, signal })
  const c = check ? await runCheck(check, { cwd: dir, timeoutMs: PROOF_TIMEOUT_MS, signal }) : null
  return { proof: { ok: p.ok, code: p.code, timedOut: p.timedOut, output: p.output, counts: countsIn(p.output) }, check: c ? { command: check, ok: c.ok, output: c.output } : null }
}

// ---- the record ------------------------------------------------------------------

const goalsDir = (dataDir) => path.join(dataDir, "goals")
const fileOf = (dataDir, id) => path.join(goalsDir(dataDir), id, "goal.json")
export function readGoal(dataDir, id) { try { return /^[\w-]+$/.test(String(id)) ? JSON.parse(fs.readFileSync(fileOf(dataDir, id), "utf8")) : null } catch { return null } }
export function listGoals(dataDir) {
  let ids = []
  try { ids = fs.readdirSync(goalsDir(dataDir)) } catch { return [] }
  return ids.map((id) => readGoal(dataDir, id)).filter(Boolean).sort((a, b) => b.updatedAt - a.updatedAt)
}

/** One process works on a goal at a time. Returns a release function, or null. */
function claim(dataDir, id) {
  const lock = path.join(goalsDir(dataDir), id, "lock")
  for (let i = 0; i < 2; i++) {
    try { fs.writeFileSync(lock, String(process.pid), { flag: "wx", mode: 0o600 }); return () => { try { if (fs.readFileSync(lock, "utf8") === String(process.pid)) fs.rmSync(lock) } catch { /* gone */ } } } catch {
      let pid = 0
      try { pid = Number(fs.readFileSync(lock, "utf8")) } catch { continue }
      if (pid && pidAlive(pid)) return null
      try { fs.rmSync(lock) } catch { /* someone else took it over */ }
    }
  }
  return null
}

// ---- the run ---------------------------------------------------------------------

/** What one cycle is asked to do. */
export function cycleTask(g) {
  const b = g.best.measured
  const tried = g.cycles.filter((c) => !c.kept && c.why).slice(-6)
  return [
    g.objective,
    "",
    `--- how this is judged ---`,
    `It is done when this command passes: \`${g.proof}\`. It is run on your work when you finish; your own word does not count. Do not change what it checks${g.protect.length ? ` (${g.protect.slice(0, 6).join(", ")})` : ""}.`,
    g.check ? `\`${g.check}\` must ${g.baseline.check?.ok ? "keep passing" : "pass too; it fails now"}.` : "",
    `Now the command ends with ${b.proof.timedOut ? "a timeout" : `exit ${b.proof.code}`}:`,
    String(b.proof.output).slice(-1200),
    g.cycles.some((c) => c.kept) ? `\nEarlier cycles already made progress (${g.cycles.filter((c) => c.kept).map((c) => c.why).join("; ").slice(0, 300)}); this project folder contains it. Continue from here.` : "",
    tried.length ? `\n--- tried and discarded: do something different ---\n${tried.map((c) => `- cycle ${c.n}: ${one(c.why, 160)}${c.files?.length ? ` (changed ${c.files.slice(0, 5).join(", ")})` : ""}${c.after ? `; the proof then said: ${one(c.after, 200)}` : ""}`).join("\n")}` : "",
    g.notes.length ? `\n--- you were told since ---\n${g.notes.map((n) => `- ${n}`).join("\n")}` : "",
  ].filter((l) => l !== "").join("\n")
}

/**
 * Start a goal, or continue one (`resume`).
 * @param o.runCycle  ({ n, cwd, task, resultFile, logFile, timeoutMs, signal, onTick }) → { exitCode, timedOut, result }
 * @returns {{ ok, reason?, goal? }}
 */
export async function runGoal(o) {
  const say = (ev) => { try { o.onProgress?.(ev) } catch { /* reporting never stops the work */ } }
  const now = o.now ?? Date.now
  const battery = o.battery ?? readBattery
  let g = null
  if (o.resume) {
    g = readGoal(o.dataDir, o.resume)
    if (!g) return { ok: false, reason: `no goal ${o.resume} — alfa goal --list shows them` }
    if (g.status === GOAL.COMPLETED) return { ok: false, reason: `goal ${g.id} is already reached` }
  }
  const root = g?.root ?? await repoRoot(o.cwd)
  if (!root) return { ok: false, reason: "goal mode tries changes in a copy, so it needs a git repository — start one here with: git init && git add -A && git commit -m start" }
  const probe = probeGit(root)
  if (!probe.ok) return { ok: false, reason: `goal mode needs git worktrees: ${probe.reason}` }

  const id = g?.id ?? `goal-${now().toString(36)}-${crypto.randomBytes(2).toString("hex")}`
  const store = path.join(goalsDir(o.dataDir), id)
  fs.mkdirSync(store, { recursive: true, mode: 0o700 })
  const release = claim(o.dataDir, id)
  if (!release) return { ok: false, reason: `goal ${id} is being worked on by another Alfa` }
  const ref = (name) => `refs/alfa/goals/${id}/${name}`
  const save = () => { g.updatedAt = now(); writeStateFile(fileOf(o.dataDir, id), JSON.stringify(g, null, 1) + "\n") }
  const made = new Set()
  const worktree = async (name, base) => { const wt = await createWorktree({ root, nodeId: name, runId: id, base }); if (wt.ok) made.add(wt.dir); return wt }
  const drop = async (dir) => { await removeWorktree({ root, dir }); made.delete(dir) }

  let started = now(), before = g?.spent.ms ?? 0
  const clock = () => { g.spent.ms = before + (now() - started) }
  const end = async (status, reason, extra = {}) => {
    clock()
    Object.assign(g, { status, reason, running: null, ...extra })
    save(); say({ type: "end", goal: g })
    return { ok: true, goal: g }
  }

  try {
    if (!g) {
      // the project as it is now, uncommitted work included, as one commit
      const seed = await readSeed(root)
      if (!seed.ok) return { ok: false, reason: seed.reason }
      const wt = await worktree("start", "HEAD")
      if (!wt.ok) return { ok: false, reason: `${wt.reason} — commit once first: git add -A && git commit -m start` }
      const planted = await plantSeed({ root, dir: wt.dir, seed, base: wt.base, scratch: store })
      if (!planted.ok) return { ok: false, reason: planted.reason }
      const sub = path.relative(root, fs.realpathSync(o.cwd)), dir = path.join(wt.dir, sub)
      say({ type: "measure", what: "start" })
      const check = o.check && o.check !== o.proof ? o.check : null
      const baseline = await measure({ dir, proof: o.proof, check, signal: o.signal })
      g = {
        schema: "alfa.goal/1", id, objective: o.objective, proof: o.proof, check, protect: proofFiles(o.proof, dir),
        root, sub, limits: o.limits, spent: { ms: 0, tokens: 0, costUsd: 0, unpriced: false }, notes: [], cycles: [], stalled: 0, resumes: 0,
        baseline, base: planted.sha, best: { sha: planted.sha, cycle: 0, measured: baseline }, checkout: await checkoutState(root),
        status: GOAL.RUNNING, reason: null, question: null, running: null, startedAt: now(), updatedAt: now(),
      }
      for (const n of ["base", "best"]) await runGit(["update-ref", ref(n), planted.sha], { cwd: root })
      await drop(wt.dir)
      if (baseline.proof.ok && (!baseline.check || baseline.check.ok)) return await end(GOAL.ALREADY, "the proof already passes, so it cannot show when the goal is reached")
    } else {
      // continued: what was spent stays spent; a new budget is given on top of it
      if (o.limits) g.limits = { ms: o.limits.ms && o.limits.ms + g.spent.ms, tokens: o.limits.tokens && o.limits.tokens + g.spent.tokens, costUsd: o.limits.costUsd && o.limits.costUsd + g.spent.costUsd, battery: o.limits.battery }
      if (o.note) g.notes.push(one(o.note, 500))
      if (g.status === GOAL.STALLED) g.stalled = 0
      // a cycle cut off by a crash is run again once; cut off twice, it counts
      if (g.running) {
        const cut = (g.running.cut ?? 0) + 1
        await removeWorktree({ root, dir: g.running.dir })
        if (cut >= 2) { g.cycles.push({ n: g.running.n, kept: false, why: "the cycle was cut off twice", files: [] }); g.stalled++; g.cut = 0 } else g.cut = cut
      }
      Object.assign(g, { status: GOAL.RUNNING, reason: null, question: null, running: null, resumes: g.resumes + 1 })
    }
    save()
    say({ type: "start", goal: g })

    for (;;) {
      clock()
      if (o.signal?.aborted) return await end(GOAL.STOPPED, "you stopped it")
      const spent = spentLimit({ limits: g.limits, spent: g.spent, battery: battery() })
      if (spent) return await end(GOAL.BUDGET, spent)
      if (g.stalled >= STALL_CYCLES) return await end(GOAL.STALLED, `${STALL_CYCLES} cycles in a row brought no measured gain (${[...new Set(g.cycles.slice(-STALL_CYCLES).map((c) => one(c.why, 90)))].join("; ")})`)

      const n = (g.cycles.at(-1)?.n ?? 0) + 1
      const wt = await worktree(`cycle-${n}`, g.best.sha)
      if (!wt.ok) return await end(GOAL.STOPPED, `could not prepare a cycle: ${wt.reason}`)
      const dir = path.join(wt.dir, g.sub)
      g.running = { n, dir: wt.dir, pid: process.pid, cut: g.cut ?? 0 }
      save(); say({ type: "cycle", n, goal: g })

      // the live count of this cycle, so a limit holds inside a cycle too
      const ac = new AbortController(), stop = () => ac.abort()
      o.signal?.addEventListener("abort", stop, { once: true })
      const had = { ...g.spent }
      let limitHit = null
      const count = (r) => {
        if (r?.usage) g.spent.tokens = had.tokens + (Number(r.usage.inputTokens) || 0) + (Number(r.usage.outputTokens) || 0)
        if (r && typeof r.costUsd === "number") g.spent.costUsd = had.costUsd + r.costUsd
        else if (r?.usage && r.status !== "RUNNING") g.spent.unpriced = true
      }
      const tick = (r) => {
        count(r); clock()
        limitHit ??= spentLimit({ limits: g.limits, spent: g.spent, battery: battery() })
        if (limitHit) ac.abort()
        else if (r) { try { save() } catch { /* the next one will do */ } }
      }
      const ran = await o.runCycle({
        n, cwd: dir, task: cycleTask(g), resultFile: path.join(store, `cycle-${n}.result.json`), logFile: path.join(store, `cycle-${n}.log`),
        timeoutMs: Math.max(1000, g.limits.ms != null ? g.limits.ms - g.spent.ms : 24 * 3600e3), signal: ac.signal, onTick: tick,
      })
      o.signal?.removeEventListener("abort", stop)
      count(ran?.result); clock()

      const c = { n, kept: false, why: "", files: [], agent: ran?.result?.status ?? (ran?.timedOut ? "TIMED_OUT" : "NO_RESULT"), after: null, tokens: g.spent.tokens - had.tokens }
      await runGit(["add", "-A", "--", ".", ...EXCLUDE], { cwd: wt.dir })
      c.files = String((await runGit(["diff", "--cached", "--name-only", "-z", g.best.sha, "--", ".", ...EXCLUDE], { cwd: wt.dir })).out).split("\0").filter(Boolean)
      const touched = g.protect.filter((f) => c.files.includes(path.posix.join(g.sub.split(path.sep).join("/"), f)))
      if (!c.files.length) c.why = ran?.result?.error ? `the agent could not work: ${one(ran.result.error, 160)}` : "it changed nothing"
      else if (touched.length) c.why = `it changed the proof itself (${touched.join(", ")})`
      else {
        // commit first: what is measured is exactly what is kept
        await runGit([...IDENT, "commit", "-q", "--no-verify", "--allow-empty", "-m", `alfa goal ${id}: cycle ${n}`], { cwd: wt.dir })
        const sha = String((await runGit(["rev-parse", "HEAD"], { cwd: wt.dir })).out).trim()
        say({ type: "measure", what: `cycle ${n}` })
        const m = await measure({ dir, proof: g.proof, check: g.check, signal: o.signal })
        const v = compare(m, g.best.measured)
        c.why = v.why; c.after = m.proof.output.slice(-300); c.kept = v.better
        if (v.better && !o.signal?.aborted) {
          await runGit(["update-ref", ref("best"), sha], { cwd: root })
          g.best = { sha, cycle: n, measured: m }
        } else c.kept = false
      }
      await drop(wt.dir)
      const question = !c.kept && ran?.result?.status === "WAITING_FOR_USER" ? one(ran.result.reason, 400) : null
      const interrupted = (o.signal?.aborted || limitHit) && !c.kept
      if (!interrupted) { g.stalled = c.kept ? 0 : g.stalled + 1; g.cycles.push(c) }
      g.running = null; g.cut = 0
      save(); say({ type: "cycle-end", cycle: c, goal: g })

      const b = g.best.measured
      if (b.proof.ok && (!b.check || b.check.ok)) return await deliver()
      if (question) return await end(GOAL.NEEDS_YOU, "a decision is yours", { question })
      if (limitHit) return await end(GOAL.BUDGET, limitHit)
    }
  } finally {
    for (const dir of made) { try { await removeWorktree({ root, dir }) } catch { /* pruned later */ } }
    release()
  }

  /** The goal is reached: the change lands in the checkout, whole or not at all. */
  async function deliver() {
    const diff = await runGit(["diff", "--binary", g.base, g.best.sha, "--", ".", ...EXCLUDE], { cwd: root, maxBuffer: 256 * 1024 * 1024 })
    const patch = path.join(store, "goal.patch")
    fs.writeFileSync(patch, String(diff.out), { mode: 0o600 })
    let applied
    if ((await checkoutState(root)) !== g.checkout) applied = { ok: false, patch, reason: "your files changed since the goal started, so the two were never checked together" }
    else { const m = await mergeBack({ root, patchPath: patch }); applied = { ok: Boolean(m.ok), patch, files: m.files ?? [], reason: m.reason ?? null } }
    if (applied.ok) for (const n of ["base", "best"]) await runGit(["update-ref", "-d", ref(n)], { cwd: root })
    return await end(GOAL.COMPLETED, "the proof passes", { applied })
  }
}

// ---- words -------------------------------------------------------------------------

/** Plain text about one goal: what happened, what it cost, what to do next. */
export function formatGoal(g) {
  const kept = g.cycles.filter((c) => c.kept).length
  const L = []
  const head = { COMPLETED: "✓ goal reached", BUDGET: "paused: the budget is spent", STALLED: "stopped: no more progress", STOPPED: "paused", NEEDS_YOU: "waiting for you", ALREADY_TRUE: "nothing to do", RUNNING: "running" }[g.status] ?? g.status
  L.push(`${head} — ${g.reason ?? g.objective}`)
  L.push(`  goal     ${one(g.objective, 120)}`, `  proof    ${g.proof}`)
  for (const c of g.cycles.slice(-8)) L.push(`  ${String(c.n).padStart(2)}. ${c.kept ? "kept     " : "discarded"}  ${one(c.why, 140)}`)
  L.push(`  spent    ${words.time(g.spent.ms)} · ${g.spent.tokens.toLocaleString("en-US")} tokens${g.spent.costUsd ? ` · $${g.spent.costUsd.toFixed(4)}` : ""} · ${g.cycles.length} cycle(s), ${kept} kept`)
  if (g.question) L.push("", `One question: ${g.question}`, `  answer: alfa goal --resume ${g.id} "<your answer>"`)
  else if (g.status === GOAL.ALREADY) L.push("", "Give a proof that fails now and passes when the goal is reached: --done \"<command>\"")
  else if (g.status === GOAL.COMPLETED) {
    L.push(g.applied?.ok ? `  applied  ${(g.applied.files ?? []).slice(0, 8).join(", ")}` : `  NOT applied: ${g.applied?.reason}`)
    if (!g.applied?.ok && g.applied?.patch) L.push(`  look at it, then: git apply ${g.applied.patch}`)
  } else if (g.status !== GOAL.RUNNING) {
    L.push(kept ? `  best     cycle ${g.best.cycle}, kept aside; your files were not changed. See it: git diff ${g.base.slice(0, 12)} ${g.best.sha.slice(0, 12)}` : "  your files were not changed")
    L.push(`  continue: alfa goal --resume ${g.id}${g.status === GOAL.BUDGET ? " --budget \"<more>\"" : g.status === GOAL.STALLED ? " \"<a hint>\"" : ""}`)
  }
  return L.join("\n")
}

/** Propose a proof for a goal that has none: { proof, why } — asked about, never just used. */
export async function proposeProof({ cwd, objective, detectCheck = null, askModel = null }) {
  const own = String(detectCheck?.(cwd) ?? "").trim()
  if (own) {
    const r = await runCheck(own, { cwd, timeoutMs: PROOF_TIMEOUT_MS })
    if (!r.ok) return { proof: own, why: "your project's own check, which fails now" }
  }
  let said = null
  try { said = await askModel?.({ cwd, objective, own }) } catch { /* then there is none to propose */ }
  const proof = String(said?.command ?? "").trim()
  if (proof && !/[\n\r]/.test(proof) && proof.length < 300) return { proof, why: one(said.why ?? "proposed by the model", 200) }
  return { proof: null, why: own ? `\`${own}\` already passes, so it cannot show when this is reached` : "this project names no check" }
}
