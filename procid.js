/**
 * forge — is the process that wrote this record still the one running?
 *
 * Forge's records (runs, tasks, queue items) name their owner by pid. A pid
 * alone answers wrongly twice:
 *
 *   - A ZOMBIE still answers `kill(pid, 0)`. A process that died but was never
 *     reaped (containers whose pid 1 does not reap, a parent that is stopped)
 *     looked alive forever, so its work was never offered for retry.
 *   - A REUSED pid belongs to somebody else. After a reboot, or a long uptime
 *     on a phone with a small pid space, a stranger kept dead work "running".
 *
 * So an owner is (pid, birth): `birth` is the kernel's start time for that pid,
 * recorded when the claim is made. Where /proc is not readable (macOS,
 * Windows) birth is null and the answer falls back to the pid alone — the
 * cautious direction: work that MIGHT still be running is never started twice.
 *
 * It also holds runBounded(): run a command in a process group of its own, so
 * a timeout ends everything the command started and nothing it did not.
 *
 * Zero dependencies and no imports from forge, so any module may use it.
 */
import { loadBuiltin, lazyExport } from "./lazybuiltin.js"

const fs = loadBuiltin("fs")
const spawn = lazyExport("child_process", "spawn") // loaded on first use: every forge start imports this file

/** { state, starttime } from /proc/<pid>/stat, or null when unreadable. The
 *  command name may contain spaces and parentheses: parse after the LAST ")". */
export function procStat(pid) {
  try {
    const stat = fs.readFileSync(`/proc/${Number(pid)}/stat`, "utf8")
    const f = stat.slice(stat.lastIndexOf(")") + 2).split(" ")
    return { state: f[0], starttime: Number(f[19]) || null }
  } catch { return null }
}

/** Running, and not a zombie. A process we may not signal (EPERM) is alive. */
export function pidAlive(pid) {
  if (!pid || pid === process.pid) return pid === process.pid
  try { process.kill(pid, 0) } catch (e) { if (e?.code !== "EPERM") return false }
  const st = procStat(pid)
  return !(st && (st.state === "Z" || st.state === "X"))
}

/** The start time that, with the pid, names one process. null = unknown. */
export function processBirth(pid = process.pid) { return procStat(pid)?.starttime ?? null }

/** What a claim records beside its pid: "pid:birth", or null without /proc. */
export function birthMark(pid = process.pid) { const b = processBirth(pid); return b == null ? null : `${pid}:${b}` }

/**
 * Is the process that made this claim still running? `mark` is the birthMark()
 * stored with the pid; a claim without one (older records, no /proc) is judged
 * by pid alone. So is one whose mark names ANOTHER pid: an older forge that
 * took the record over wrote its pid and left the mark, and calling that live
 * owner dead would run its work twice.
 */
export function ownerAlive(pid, mark = null) {
  if (!pidAlive(pid)) return false
  const m = /^(\d+):(\d+)$/.exec(String(mark ?? ""))
  if (!m || Number(m[1]) !== Number(pid)) return true
  const now = processBirth(pid)
  return now == null || now === Number(m[2])
}

/** Can that answer be trusted? false = judged by the pid alone, which after a
 *  reboot or a pid that was used again may belong to a stranger. */
export function ownerKnown(pid, mark = null) {
  const m = /^(\d+):(\d+)$/.exec(String(mark ?? ""))
  return Boolean(m) && Number(m[1]) === Number(pid) && processBirth(pid) != null
}

const liveGroups = new Set()
let groupExitHook = false
const signalOwned = (child, sig) => {
  try { if (process.platform !== "win32") { process.kill(-child.pid, sig); return true } } catch { return false }
  try { return child.kill(sig) } catch { return false }
}

/**
 * Run a command, bounded, and end ALL of it.
 *
 * `child.kill()` signals one process: `sh -c "npm test"` died and the test
 * server it had started did not — and because that server held the output pipe,
 * "close" never came and the caller waited forever, long past its timeout. So
 * the child leads its own process group (POSIX), every signal goes to that
 * group only, and the promise settles at the latest `graceMs` + 1s after the
 * deadline whatever the processes do.
 *
 * A command that exits but leaves group members behind has them ended too and
 * reports `leaked: true`. The caller's own exit ends live groups as well; a
 * caller that wants Ctrl+C to do so must exit (or abort `signal`) on SIGINT,
 * because a detached group does not get the terminal's.
 *
 * @returns Promise<{ code, signal, timedOut, aborted, leaked, error, ms }> — never rejects
 */
export function runBounded(cmd, args = [], { cwd, env = process.env, timeoutMs = 0, graceMs = 2000, onData = null, signal = null } = {}) {
  const t0 = Date.now()
  return new Promise((resolve) => {
    const r = { code: null, signal: null, timedOut: false, aborted: false, leaked: false, error: null, ms: 0 }
    let child, settled = false
    const timers = []
    const later = (ms, fn) => { timers.push(setTimeout(fn, ms)) }
    const onAbort = () => { r.aborted = true; stop() }
    const settle = () => {
      if (settled) return
      settled = true
      for (const t of timers) clearTimeout(t)
      signal?.removeEventListener?.("abort", onAbort)
      liveGroups.delete(child)
      for (const st of [child?.stdout, child?.stderr]) { try { st?.destroy() } catch { /* gone */ } }
      r.ms = Date.now() - t0
      resolve(r)
    }
    let stopping = false
    const stop = () => {
      if (stopping || settled) return
      stopping = true
      signalOwned(child, "SIGTERM")
      later(graceMs, () => { signalOwned(child, "SIGKILL"); later(1000, settle) })
    }
    try { child = spawn(cmd, args, { cwd, env, stdio: ["ignore", "pipe", "pipe"], detached: process.platform !== "win32" }) }
    catch (e) { r.error = String(e?.message ?? e); r.ms = Date.now() - t0; return resolve(r) }
    if (child.pid) {
      liveGroups.add(child)
      if (!groupExitHook) { groupExitHook = true; process.on("exit", () => { for (const c of liveGroups) signalOwned(c, "SIGKILL") }) }
    }
    child.stdout.on("data", (d) => onData?.(d)); child.stderr.on("data", (d) => onData?.(d))
    child.on("error", (e) => { r.error = String(e?.message ?? e); if (!child.pid) settle() })
    let closed = false
    child.on("exit", (code, sig) => {
      r.code = code; r.signal = sig
      // what is left of the group now was left behind by the command. "close"
      // normally follows at once; give the pipes a moment to drain first.
      later(250, () => {
        if (process.platform !== "win32" && signalOwned(child, 0)) { if (!stopping) r.leaked = true; stop(); waitGone() } else if (closed) settle(); else later(1000, settle)
      })
    })
    const waitGone = () => { if (!signalOwned(child, 0)) return later(50, settle); later(50, waitGone) }
    child.on("close", () => { closed = true; if (process.platform === "win32" || !signalOwned(child, 0)) settle() })
    if (timeoutMs > 0) later(timeoutMs, () => { r.timedOut = true; stop() })
    if (signal?.aborted) onAbort(); else signal?.addEventListener?.("abort", onAbort, { once: true })
  })
}
