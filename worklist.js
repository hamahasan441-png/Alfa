/**
 * Alfa — one list of what is running, waiting and finished in a project
 * (plan 3.1, 6b; zero dependencies). It only reads what each part already
 * records: tasks, direct runs, goals, the queue, background sub-agents and
 * open questions. Each thing is listed once, by the record that knows most.
 */
import path from "node:path"
import { loadBuiltin } from "./lazybuiltin.js"
import { DEFAULT_DIR } from "./config.js"
import { listRuns, pidAlive } from "./runlog.js"
const fs = loadBuiltin("fs")

export const WORK_STATES = ["running", "waiting", "stopped", "failed", "finished"]
const clean = (s) => String(s ?? "").replace(/\s+/g, " ").trim().slice(0, 200)
const ms = (t) => (typeof t === "number" ? t : Date.parse(t) || null)
const sameDir = (a, b) => { const x = path.resolve(a || "."), y = path.resolve(b); return x === y || x.startsWith(y + path.sep) || y.startsWith(x + path.sep) }

export async function listWork(cwd = process.cwd(), { max = 30 } = {}) {
  const out = []
  const add = (kind, id, title, state, startedAt, endedAt, next = "", note = "") => out.push({ kind, id: String(id), title: clean(title), state, startedAt: ms(startedAt), endedAt: ms(endedAt), next, note: clean(note) })
  const part = async (fn) => { try { await fn() } catch { /* a part that cannot be read leaves the others */ } }
  const taskIds = new Set()

  await part(async () => {
    const { readSubRecords } = await import("./subagents.js")
    for (const s of readSubRecords(cwd)) add("sub-agent", s.id, `${s.role}: ${s.task}`, s.state === "done" ? "finished" : s.state, s.startedAt, s.endedAt, s.state === "running" ? `/agents ${s.id}` : "", s.error ?? "")
  })
  await part(async () => {
    const { listGoals } = await import("./goal.js")
    for (const g of listGoals(DEFAULT_DIR)) {
      if (!sameDir(path.join(g.root ?? "", g.sub ?? ""), cwd)) continue
      const busy = (() => { try { return pidAlive(Number(fs.readFileSync(path.join(DEFAULT_DIR, "goals", g.id, "lock"), "utf8"))) } catch { return false } })()
      const done = g.status === "COMPLETED" || g.status === "ALREADY_TRUE"
      const state = busy ? "running" : done ? "finished" : g.status === "NEEDS_YOU" ? "waiting" : "stopped"
      add("goal", g.id, g.objective, state, g.startedAt, busy ? null : g.updatedAt, busy || done ? "" : `alfa goal --resume ${g.id}`, busy || done ? "" : g.question ?? g.reason ?? "")
    }
  })
  await part(async () => {
    const { readQueue, queuePath } = await import("./taskqueue.js")
    for (const i of readQueue({ file: queuePath(cwd) }).items ?? []) {
      const st = String(i.status)
      add("queue", i.id, i.task, st === "PENDING" ? "waiting" : st === "RUNNING" ? "running" : /^COMPLETED/.test(st) ? "finished" : /CANCEL|INTERRUPT/.test(st) ? "stopped" : "failed", i.started_at ?? i.added_at, i.finished_at, st === "PENDING" ? "alfa queue run" : "", /^COMPLETED|PENDING|RUNNING/.test(st) ? "" : st.toLowerCase())
    }
  })
  await part(async () => {
    const T = await import("./taskstate.js")
    const cut = new Set(T.interruptedTasks({ cwd }).map((t) => t.task_id))
    for (const t of T.listTasks({ cwd, max })) {
      taskIds.add(t.task_id)
      const st = String(t.status)
      const state = cut.has(t.task_id) ? "stopped" : st === "WAITING" || /WAITING/.test(st) ? "waiting" : /^COMPLETED/.test(st) ? "finished" : /FAILED|BLOCKED/.test(st) ? "failed" : /CANCEL|INCOMPLETE/.test(st) ? "stopped" : "running"
      add("task", t.task_id, t.objective, state, t.created_at, state === "running" ? null : t.updated_at, ["stopped", "waiting"].includes(state) ? `alfa tasks --resume ${t.task_id}` : "", t.waiting?.reason ?? "")
    }
  })
  await part(async () => {
    for (const r of listRuns({ cwd, max })) {
      if (r.taskId && taskIds.has(r.taskId)) continue
      const live = r.status === "running" && pidAlive(r.pid)
      const state = live ? "running" : r.status === "completed" || r.status === "ok" ? "finished" : r.status === "waiting_for_user" ? "waiting" : r.status === "failed" ? "failed" : "stopped"
      add("run", r.runId ?? r.id, r.task, state, r.startedAt, live ? null : r.endedAt ?? r.updatedAt, "", state === "stopped" && r.status !== "running" ? r.status : r.error ?? "")
    }
  })
  await part(async () => {
    const { loadAskings } = await import("./decisionengine.js")
    for (const d of (loadAskings(cwd) ?? []).filter((x) => x.status === "PENDING")) add("question", d.decision_id, d.question ?? d.title ?? d.key, "waiting", d.created_at, null, "/decision")
  })
  const rank = (w) => WORK_STATES.indexOf(w.state)
  out.sort((a, b) => Math.min(rank(a), 2) - Math.min(rank(b), 2) || (b.endedAt ?? b.startedAt ?? 0) - (a.endedAt ?? a.startedAt ?? 0))
  return out.slice(0, Math.max(max, out.filter((w) => rank(w) < 2).length))
}

const ago = (t, now) => { if (!t) return ""; const s = Math.max(0, Math.round((now - t) / 1000)); return s < 60 ? `${s}s` : s < 3600 ? `${Math.round(s / 60)}m` : s < 86400 ? `${Math.round(s / 3600)}h` : `${Math.round(s / 86400)}d` }

export function formatWork(items, { now = Date.now(), width = 100, color = {} } = {}) {
  const { bold = (s) => s, dim = (s) => s, green = (s) => s, yellow = (s) => s, red = (s) => s, cyan = (s) => s } = color
  if (!items.length) return ["nothing is running or waiting here, and nothing has run yet"]
  const look = { running: cyan("● running "), waiting: yellow("◌ waiting "), finished: green("✓ finished"), failed: red("✗ failed  "), stopped: dim("■ stopped ") }
  const out = []
  let group = ""
  for (const w of items) {
    const g = w.state === "running" ? "Running" : w.state === "waiting" ? "Waiting" : "Finished"
    if (g !== group) { out.push(...(group ? [""] : []), bold(`${g} (${items.filter((x) => (x.state === "running" ? "Running" : x.state === "waiting" ? "Waiting" : "Finished") === g).length})`)); group = g }
    const time = w.state === "running" ? ago(w.startedAt, now) : ago(w.endedAt ?? w.startedAt, now) + " ago"
    const room = Math.max(20, width - 36)
    out.push(`  ${look[w.state]} ${w.kind.padEnd(9)} ${w.title.length > room ? w.title.slice(0, room - 1) + "…" : w.title} ${dim(time)}`)
    if (w.note) out.push(dim(`               ${w.note.slice(0, width - 16)}`))
    if (w.next) out.push(dim(`               → ${w.next}`))
  }
  return out
}
