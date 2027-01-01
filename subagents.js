/**
 * Alfa — sub-agents in the background (plan 3.1, 6b; zero dependencies).
 *
 * `delegate` waits for its answer. With `background: true` it does not: the
 * sub-agent works on while the main agent goes on, and its report is handed
 * over when it is done. They live in this process, so in a chat they survive
 * a new message; a one-shot run waits for them before its last word. Like
 * every sub-agent they only read.
 *
 *   startSub → { id }   ·   messageSub   ·   stopSub   ·   waitSubs   ·   listSubs
 */
import path from "node:path"
import { loadBuiltin } from "./lazybuiltin.js"
import { projectDir } from "./memory.js"
import { writeStateFile } from "./securefs.js"
const fs = loadBuiltin("fs")

export const MAX_REPORT = 20000
export const DEFAULT_MINUTES = 30
const KEEP = 50
const subs = new Map() // id → record, newest last
const listeners = new Set()
let counter = 0

const now = () => Date.now()
const view = (s) => ({ id: s.id, role: s.role, task: s.task, state: s.state, startedAt: s.startedAt, endedAt: s.endedAt ?? null, cwd: s.cwd, messages: s.sent, error: s.error ?? null, pid: process.pid })
const storeFile = (cwd) => path.join(projectDir(cwd), "subagents.json")

function persist(s) {
  try {
    const old = readSubRecords(s.cwd, { raw: true }).filter((r) => r.key !== s.key)
    writeStateFile(storeFile(s.cwd), JSON.stringify({ version: 1, items: [...old, { ...view(s), key: s.key, report: String(s.report ?? "").slice(0, 2000) }].slice(-KEEP) }, null, 1))
  } catch { /* the list is a convenience; the work is not */ }
}

/** Sub-agents of this project, from any Alfa process. */
export function readSubRecords(cwd = process.cwd(), { raw = false } = {}) {
  let items = []
  try { items = JSON.parse(fs.readFileSync(storeFile(cwd), "utf8")).items ?? [] } catch { return [] }
  if (raw) return items
  const alive = (pid) => { try { process.kill(pid, 0); return true } catch (e) { return e?.code === "EPERM" } }
  return items.map((r) => (r.state === "running" && !alive(r.pid) ? { ...r, state: "stopped", error: "its Alfa was closed" } : r))
}

export function onSubChange(fn) { listeners.add(fn); return () => listeners.delete(fn) }
const tell = (s) => { for (const fn of listeners) { try { fn(view(s)) } catch { /* a listener never stops the work */ } } }

/**
 * @param run ({ signal, inbox }) → Promise<string>  the sub-agent itself
 * @param limit how many may run at once
 */
export function startSub({ role, task, run, cwd = process.cwd(), owner = null, limit = 2, minutes = DEFAULT_MINUTES }) {
  const active = [...subs.values()].filter((s) => s.state === "running")
  if (active.length >= limit) return { ok: false, error: `${active.length} sub-agents are already running (${active.map((s) => s.id).join(", ")}) — wait for one or stop it` }
  const id = `b${++counter}`
  const ac = new AbortController()
  const s = { id, key: `${process.pid}-${id}-${now()}`, role, task, cwd: path.resolve(cwd), owner, state: "running", startedAt: now(), ac, mail: [], sent: 0, told: false }
  subs.set(id, s)
  for (const k of [...subs.keys()].slice(0, Math.max(0, subs.size - KEEP))) if (subs.get(k).state !== "running") subs.delete(k)
  const timer = setTimeout(() => { s.why = `stopped after ${minutes} minutes`; ac.abort() }, minutes * 60000)
  timer.unref?.()
  const end = (state, fields) => {
    clearTimeout(timer)
    if (s.state !== "running") return
    Object.assign(s, { state, endedAt: now(), ...fields })
    persist(s); tell(s)
  }
  s.done = Promise.resolve().then(() => ac.signal.aborted ? "" : run({ signal: ac.signal, inbox: () => s.mail.splice(0) })).then(
    (text) => end(ac.signal.aborted ? "stopped" : "done", { report: String(text ?? "").slice(0, MAX_REPORT), ...(ac.signal.aborted ? { error: s.why ?? "stopped" } : {}) }),
    (e) => end(ac.signal.aborted || e?.name === "AbortError" ? "stopped" : "failed", { error: ac.signal.aborted ? s.why ?? "stopped" : String(e?.message ?? e).slice(0, 300) }),
  )
  persist(s); tell(s)
  return { ok: true, id }
}

export const getSub = (id) => subs.get(String(id ?? "").trim()) ?? null
export const listSubs = () => [...subs.values()].map(view)

/** The sub-agent reads it before its next step. */
export function messageSub(id, text) {
  const s = getSub(id)
  if (!s) return { ok: false, error: `no sub-agent ${id}` }
  if (s.state !== "running") return { ok: false, error: `${s.id} is ${s.state}` }
  const t = String(text ?? "").trim().slice(0, 4000)
  if (!t) return { ok: false, error: "the message is empty" }
  s.mail.push(t); s.sent++
  return { ok: true }
}

/** Ask it to stop and wait until it has (at most `graceMs`). */
export async function stopSub(id, { graceMs = 5000, why = "stopped on request" } = {}) {
  const s = getSub(id)
  if (!s) return { ok: false, error: `no sub-agent ${id}` }
  if (s.state !== "running") return { ok: true, state: s.state }
  s.why = why
  s.ac.abort()
  await Promise.race([s.done, new Promise((r) => { const t = setTimeout(r, graceMs); t.unref?.() })])
  return { ok: s.state !== "running", state: s.state, ...(s.state === "running" ? { error: `${s.id} was asked to stop and has not yet` } : {}) }
}

/** Wait until one (or all) of them ends, the time is up, or `signal`. */
export async function waitSubs(ids = null, { timeoutMs = 300000, signal = null, all = false } = {}) {
  const list = (ids ?? [...subs.keys()]).map(getSub).filter((s) => s?.state === "running")
  if (!list.length) return
  let timer, stop
  const out = new Promise((r) => { timer = setTimeout(r, timeoutMs); stop = r; signal?.addEventListener?.("abort", r, { once: true }) })
  await Promise.race([all ? Promise.all(list.map((s) => s.done)) : Promise.race(list.map((s) => s.done)), out])
  clearTimeout(timer)
  signal?.removeEventListener?.("abort", stop)
}

export const runningSubs = (owner = null) => [...subs.values()].filter((s) => s.state === "running" && (owner === null || s.owner === owner)).map(view)

/** Reports nobody has read yet, each handed over once. */
export function takeReports({ cwd = process.cwd() } = {}) {
  const out = []
  for (const s of subs.values()) {
    if (s.state === "running" || s.told || s.cwd !== path.resolve(cwd)) continue
    s.told = true
    out.push(subReport(s))
  }
  return out
}

export const subReport = (s) => s.state === "done"
  ? `SUB-AGENT ${s.id} (${s.role}) FINISHED — "${s.task.slice(0, 120)}"\n${s.report}`
  : `SUB-AGENT ${s.id} (${s.role}) ${s.state.toUpperCase()} — "${s.task.slice(0, 120)}"${s.error ? `: ${s.error}` : ""}${s.report ? `\n${s.report}` : ""}`

/** `delegate` with an action, or with background:true. */
export async function backgroundDelegate(ctx, args, { role, task }) {
  const action = String(args.action ?? "start")
  const id = args.id
  if (action === "list") return listSubs().map((s) => `${s.id} ${s.state} ${s.role}: ${s.task.slice(0, 100)}`).join("\n") || "no background sub-agents"
  if (action === "message") { const r = messageSub(id, args.message ?? args.task); return r.ok ? `sent to ${id} — it reads it before its next step` : `ERROR: ${r.error}` }
  if (action === "stop") { const r = await stopSub(id); return r.ok ? `${id} is ${r.state}` : `ERROR: ${r.error}` }
  if (action === "wait") {
    if (id && !getSub(id)) return `ERROR: no sub-agent ${id}`
    await waitSubs(id ? [id] : null, { timeoutMs: Math.min(1800, Math.max(1, Number(args.timeout_sec) || 300)) * 1000, signal: ctx.signal })
    if (id) { const s = getSub(id); if (s.state === "running") return `${id} is still working`; s.told = true; return subReport(s) }
    return takeReports({ cwd: ctx.cwd }).join("\n\n") || "still working"
  }
  if (action !== "start") return `ERROR: unknown action "${action}" (start | list | wait | message | stop)`
  if (!task) return "ERROR: no task provided"
  const r = startSub({ role, task, cwd: ctx.cwd, owner: ctx.runId ?? null, limit: Math.max(1, ctx._delegateMax ?? 2), minutes: ctx.backgroundMinutes ?? DEFAULT_MINUTES, run: (o) => ctx.delegateRunner(task, role, { background: true, ...o }) })
  return r.ok ? `started ${r.id} (${role}) in the background. Go on with other work: its report comes to you when it is done. delegate action=wait|message|stop|list with id=${r.id} steers it.` : `ERROR: ${r.error}`
}
