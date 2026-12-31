#!/usr/bin/env node
/**
 * forge — A03: who owns a piece of work, and does a timeout really end it.
 *
 *   1. pidAlive: a zombie is not alive; a reused pid is not the owner
 *   2. the queue: dead worker → retryable, live worker → never run twice,
 *      including the moment between starting the agent and recording its pid
 *   3. runBounded: a timeout ends the command's whole group, on time, and
 *      leaves the process beside it alone
 *   4. run-all.mjs uses it: a leaking suite cannot hold the runner open
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawn, spawnSync } from "node:child_process"
import { fileURLToPath, pathToFileURL } from "node:url"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "forge-owner-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const P = await import("../procid.js")
const Q = await import("../taskqueue.js")
const R = await import("../runlog.js")
const TS = await import("../taskstate.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, detail = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${detail ? ` — ${String(detail).slice(0, 300)}` : ""}`) } }
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
const waitFor = async (fn, ms = 10000) => { const t0 = Date.now(); while (Date.now() - t0 < ms) { try { const v = fn(); if (v) return v } catch {} await sleep(25) } return null }
const DEAD = 2 ** 22 + 12345 // above any pid_max
const HAS_PROC = P.procStat(process.pid) != null
/** The mark an earlier process with this same pid would have left. */
const stranger = (pid) => `${pid}:${P.processBirth(pid) - 1}`
const cleanup = []

try {
  console.log("== 1. one process, not one number ==")
  ok("this process is alive and its own owner", P.pidAlive(process.pid) && P.ownerAlive(process.pid, P.birthMark()))
  ok("a pid that does not exist is not", !P.pidAlive(DEAD) && !P.ownerAlive(DEAD, `${DEAD}:1`) && !P.pidAlive(0) && !P.pidAlive(null))
  ok("a claim without a birth is judged by pid alone (older records)", P.ownerAlive(process.ppid, null) === true)
  if (HAS_PROC) {
    ok("a REUSED pid (same number, other start time) is not the owner", P.ownerAlive(process.ppid, P.birthMark(process.ppid)) === true && P.ownerAlive(process.ppid, stranger(process.ppid)) === false)
    ok("a mark left behind by ANOTHER owner says nothing about this pid (an older forge took the record over)", P.ownerAlive(process.ppid, P.birthMark(process.pid)) === true)
    // a real zombie: the shell starts a child that exits, then becomes a
    // program that never waits for it
    const sh = spawn("/bin/sh", ["-c", "sh -c 'echo $$' & exec sleep 60"], { stdio: ["ignore", "pipe", "ignore"] })
    cleanup.push(() => sh.kill("SIGKILL"))
    let z = 0
    sh.stdout.on("data", (d) => { z ||= Number(String(d).trim()) })
    await waitFor(() => z && P.procStat(z)?.state === "Z")
    let answers = false
    try { process.kill(z, 0); answers = true } catch {}
    ok("a zombie still answers kill(pid, 0)…", answers && P.procStat(z)?.state === "Z", `pid ${z} ${JSON.stringify(P.procStat(z))}`)
    ok("…and is not alive", P.pidAlive(z) === false)
    // a name with spaces and ")" must not shift the fields. A script, whose
    // process is named after its file: a renamed copy of sleep does not run
    // where coreutils is one multi-call program
    const odd = path.join(TMP, "a) Z 1 (b")
    fs.writeFileSync(odd, "#!/bin/sh\nread wait_here\n", { mode: 0o755 })
    const o = spawn(odd, [], { stdio: ["pipe", "ignore", "ignore"] })
    cleanup.push(() => o.kill("SIGKILL"))
    const named = await waitFor(() => fs.readFileSync(`/proc/${o.pid}/stat`, "utf8").includes("(a) Z 1 (b)"))
    ok("a process name with parentheses is parsed correctly", named && ["S", "R"].includes(P.procStat(o.pid)?.state) && P.procStat(o.pid)?.starttime > 0, JSON.stringify(P.procStat(o.pid)))
  }

  console.log("== 1b. runs and tasks record and check the birth ==")
  {
    const j = R.openRun({ runId: "run-own-1", task: "x", cwd: TMP })
    ok("a run records its process's birth", j.record.pidBirth === P.birthMark())
    j.end("completed")
    const t = TS.openTask("t-own-1", { create: true, objective: "x", cwd: TMP })
    t.transition(TS.TASK_STATUS.EXECUTING, {}); t.record.pid = process.ppid; t.record.pid_birth = P.birthMark(process.ppid); t.flush(TS.DURABILITY.CRITICAL)
    ok("a task whose owner lives is not resumable", /still running/.test(TS.taskResumeRefusal(TS.readTask("t-own-1")) ?? ""))
    if (HAS_PROC) {
      t.record.pid_birth = stranger(process.ppid); t.flush(TS.DURABILITY.CRITICAL)
      ok("…a task whose pid now belongs to a stranger is", TS.taskResumeRefusal(TS.readTask("t-own-1")) === null && TS.interruptedTasks({ cwd: TMP }).some((x) => x.task_id === "t-own-1"))
    }
  }

  console.log("== 2. the queue: never two agents, never stuck ==")
  const fresh = (n) => { const d = fs.mkdtempSync(path.join(TMP, `q-${n}-`)); return path.join(d, "queue.json") }
  const edit = (file, fn) => { const q = JSON.parse(fs.readFileSync(file, "utf8")); fn(q); fs.writeFileSync(file, JSON.stringify(q)) }
  if (HAS_PROC) {
    const file = fresh("reuse")
    Q.addItem("a", { file })
    edit(file, (q) => Object.assign(q.items[0], { status: "RUNNING", runner_pid: process.ppid, runner_birth: stranger(process.ppid), agent_pid: process.ppid, agent_birth: stranger(process.ppid) }))
    Q.reconcileQueue({ file })
    ok("both owners' pids reused by strangers → INTERRUPTED", Q.readQueue({ file }).items[0].status === "INTERRUPTED")
    ok("…and retryable", Q.retryItem("1", { file }).ok === true)
  }
  {
    // THE RACE: the runner dies after starting the agent, before recording it
    const file = fresh("race")
    Q.addItem("migrate", { file })
    edit(file, (q) => Object.assign(q.items[0], { status: "RUNNING", runner_pid: DEAD, attempt: "tok-1" }))
    const claim = (attempt, pid = process.pid) => { const env = { FORGE_QUEUE_CLAIM: JSON.stringify({ file, id: Q.readQueue({ file }).items[0].id, attempt }) }; const r = Q.claimWorkerItem({ env, pid }); return { ...r, left: "FORGE_QUEUE_CLAIM" in env } }
    // order A: the child claims first → the item has a live owner
    const a = claim("tok-1", process.ppid)
    ok("the child claims its own item", a.ok === true && Q.readQueue({ file }).items[0].agent_pid === process.ppid)
    ok("…and the claim leaves the environment", a.left === false)
    Q.reconcileQueue({ file })
    ok("…reconcile then leaves it RUNNING", Q.readQueue({ file }).items[0].status === "RUNNING")
    // order B: reconcile first → the late child must stop
    edit(file, (q) => { delete q.items[0].agent_pid; delete q.items[0].agent_birth })
    Q.reconcileQueue({ file })
    ok("reconcile first: the item is INTERRUPTED", Q.readQueue({ file }).items[0].status === "INTERRUPTED")
    ok("…and the late child is refused", claim("tok-1").ok === false)
    Q.retryItem("1", { file })
    ok("…refused while the retry is PENDING", claim("tok-1").ok === false)
    edit(file, (q) => Object.assign(q.items[0], { status: "RUNNING", runner_pid: process.pid, attempt: "tok-2" }))
    ok("…and refused once the retry is running (other token)", claim("tok-1").ok === false && Q.readQueue({ file }).items[0].agent_pid === undefined)
    ok("the retry's own child is accepted", claim("tok-2").ok === true)
    ok("not a queue child → null", Q.claimWorkerItem({ env: {} }) === null)
    ok("a mangled claim is refused, not ignored", Q.claimWorkerItem({ env: { FORGE_QUEUE_CLAIM: "{" } }).ok === false)
    // the real CLI, started late, does nothing
    edit(file, (q) => { q.items[0].status = "INTERRUPTED" })
    const env = { ...process.env, NO_COLOR: "1", FORGE_QUEUE_CLAIM: JSON.stringify({ file, id: Q.readQueue({ file }).items[0].id, attempt: "tok-2" }) }
    const cli = spawnSync(process.execPath, [path.join(ROOT, "forge.js"), "agent", "migrate"], { cwd: TMP, env, encoding: "utf8", timeout: 30000 })
    ok("`forge agent` started for an interrupted item exits 3 without working", cli.status === 3 && /not starting a second one/.test(cli.stdout + cli.stderr), `exit ${cli.status} ${(cli.stdout + cli.stderr).slice(-200)}`)
  }
  {
    // two schedulers racing for the same queue run each item exactly once
    const file = fresh("sched"), log = path.join(TMP, "sched.log")
    for (let i = 0; i < 6; i++) Q.addItem(`item ${i}`, { file })
    const stub = path.join(TMP, "stub-agent.mjs")
    fs.writeFileSync(stub, `import fs from "node:fs"
const { claimWorkerItem } = await import(${JSON.stringify(pathToFileURL(path.join(ROOT, "taskqueue.js")).href)})
const c = claimWorkerItem(); if (c && !c.ok) process.exit(3)
const a = process.argv.slice(2); fs.appendFileSync(${JSON.stringify(log)}, a.at(-1) + "\\n")
fs.writeFileSync(a[a.indexOf("--result-json") + 1], JSON.stringify({ status: "COMPLETED" }))`)
    const src = `const Q = await import(${JSON.stringify(pathToFileURL(path.join(ROOT, "taskqueue.js")).href)})
const r = await Q.runQueue({ file: ${JSON.stringify(file)}, runItem: (i, o) => Q.spawnAgentItem(i, { ...o, forgeJs: ${JSON.stringify(stub)}, stdio: "ignore" }) }); console.log(r.refused ? "refused" : "ran " + r.ran.length)`
    const go = () => new Promise((res) => { const c = spawn(process.execPath, ["--input-type=module", "-e", src], { env: process.env, stdio: ["ignore", "pipe", "inherit"] }); let o = ""; c.stdout.on("data", (d) => { o += d }); c.on("close", () => res(o.trim())) })
    const outs = await Promise.all([go(), go(), go()])
    const lines = fs.readFileSync(log, "utf8").trim().split("\n").sort()
    ok("three schedulers at once: every item ran exactly once", lines.length === 6 && new Set(lines).size === 6, `${outs.join(" | ")} → ${lines.join(",")}`)
    ok("…and all are COMPLETED", Q.readQueue({ file }).items.every((i) => i.status === "COMPLETED"), JSON.stringify(Q.readQueue({ file }).items.map((i) => i.status)))
  }

  if (process.platform !== "win32") {
    console.log("== 2b. an owner nobody can identify: never started twice, and not stuck ==")
    {
      // no birth mark (an older forge, or no /proc), and the pid is in use
      const file = path.join(TMP, "unknown.json"), other = process.ppid
      Q.addItem("old work", { file }); Q.addItem("next", { file })
      const edit = (fn) => { const q = JSON.parse(fs.readFileSync(file, "utf8")); fn(q); fs.writeFileSync(file, JSON.stringify(q)) }
      edit((q) => { Object.assign(q.items[0], { status: "RUNNING", runner_pid: other }); q.runner = { pid: other, started_at: 1 } })
      let starts = 0
      const runItem = async () => { starts++; return { exitCode: 0 } }
      Q.reconcileQueue({ file })
      const it = () => Q.readQueue({ file }).items[0]
      ok("it stays RUNNING, and the record says what is not known and what to do", it().status === "RUNNING" && it().unverified.includes(`process ${other} is running, but forge cannot tell`) && it().unverified.includes(`forge queue release ${it().id}`), JSON.stringify(it()))
      const said = [Q.retryItem("1", { file }).why, Q.removeItem("1", { file }).why, (await Q.runQueue({ file, runItem })).refused]
      ok("retry, remove and run all say the same, and nothing starts", starts === 0 && said.every((w) => /queue release/.test(w)), JSON.stringify(said))
      const rel = Q.releaseItem("1", { file })
      ok("the user's release makes it INTERRUPTED and frees the queue", rel.ok && it().status === "INTERRUPTED" && Q.readQueue({ file }).runner === null && it().unverified === undefined, JSON.stringify(rel))
      ok("…and it can be retried", Q.retryItem("1", { file }).ok)
      edit((q) => { q.items[0].status = "RUNNING"; q.items[0].runner_pid = other; q.items[0].runner_birth = P.birthMark(other) })
      ok("an owner that IS verified cannot be released", Q.releaseItem("1", { file }).ok === false && it().status === "RUNNING")
      ok("…nor an item that is not running", Q.releaseItem("2", { file }).ok === false)
      edit((q) => { q.items[0].status = "PENDING"; q.runner = { pid: other, started_at: 1 } })
      const held = (await Q.runQueue({ file, runItem })).refused
      ok("a claim on the queue alone can be released too", /release runner/.test(held) && Q.releaseItem("runner", { file }).ok && Q.readQueue({ file }).runner === null, held)
    }

    console.log("== 2c. a browser that never answers is not left running ==")
    {
      const bin = path.join(TMP, "chromium"), pf = path.join(TMP, "browser.pid")
      fs.writeFileSync(bin, `#!/bin/sh\necho $$ > ${pf}\nexec sleep 300\n`, { mode: 0o755 })
      const t = Date.now()
      const r = spawnSync(process.execPath, ["--input-type=module", "-e", `const { runBrowser } = await import(${JSON.stringify(pathToFileURL(path.join(ROOT, "browser.js")).href)}); const ctx = { cwd: process.cwd() }; console.log(String(await runBrowser(ctx, { action: "open", url: "about:blank" })).slice(0, 200))`], { env: { ...process.env, FORGE_BROWSER: bin }, encoding: "utf8", timeout: 30000 })
      const pid = Number(fs.existsSync(pf) ? fs.readFileSync(pf, "utf8") : 0)
      if (pid) cleanup.push(() => process.kill(pid, "SIGKILL"))
      ok("the launch fails, the browser is ended and forge exits", pid > 0 && r.status === 0 && !P.pidAlive(pid) && Date.now() - t < 20000, `${Date.now() - t}ms status ${r.status} pid ${pid} ${r.stdout} ${r.stderr.slice(-200)}`)
    }

    console.log("== 3. a timeout ends the whole command, and only it ==")
    const sibling = spawn("sleep", ["60"], { stdio: "ignore" })
    cleanup.push(() => sibling.kill("SIGKILL"))
    const pidFile = path.join(TMP, "grand.pid")
    const grand = () => Number(fs.readFileSync(pidFile, "utf8"))
    // the grandchild keeps the output pipe open AND ignores SIGTERM
    const leaky = `(trap '' TERM; echo $(exec sh -c 'echo $PPID') > ${pidFile}; while :; do sleep 0.2; done) & `
    let t0 = Date.now()
    let r = await P.runBounded("/bin/sh", ["-c", leaky + "wait"], { timeoutMs: 500, graceMs: 500 })
    ok("the deadline is kept: timeout + grace + 1s at most", r.timedOut && Date.now() - t0 < 2500, `${Date.now() - t0}ms ${JSON.stringify(r)}`)
    ok("the grandchild that ignored SIGTERM is gone", await waitFor(() => !P.pidAlive(grand()), 2000), String(grand()))
    ok("the process beside it was not touched", P.pidAlive(sibling.pid))
    t0 = Date.now()
    r = await P.runBounded("/bin/sh", ["-c", leaky + "sleep 0.2; exit 0"], { timeoutMs: 30000, graceMs: 500 })
    ok("a command that exits but leaves a process behind returns promptly, its code kept", r.code === 0 && !r.timedOut && r.leaked && Date.now() - t0 < 3500, `${Date.now() - t0}ms ${JSON.stringify(r)}`)
    ok("…and what it left behind is ended", await waitFor(() => !P.pidAlive(grand()), 2000))
    let out = ""
    r = await P.runBounded("/bin/sh", ["-c", "echo hi; echo err >&2; exit 7"], { timeoutMs: 5000, onData: (d) => { out += d } })
    ok("a normal command: code, output, no flags", r.code === 7 && /hi/.test(out) && /err/.test(out) && !r.leaked && !r.timedOut, JSON.stringify(r))
    r = await P.runBounded("/no/such/program", [], { timeoutMs: 1000 })
    ok("a command that cannot start says so", r.error != null && r.code === null)
    const ac = new AbortController(); setTimeout(() => ac.abort(), 200)
    r = await P.runBounded("sleep", ["30"], { signal: ac.signal, graceMs: 300 })
    ok("an abort ends it too", r.aborted && r.ms < 2000, JSON.stringify(r))
    // the parent's own exit does not orphan it
    const src = `const P = await import(${JSON.stringify(pathToFileURL(path.join(ROOT, "procid.js")).href)}); P.runBounded("/bin/sh", ["-c", "echo $$ > ${pidFile}; sleep 60"], {}); setTimeout(() => process.exit(0), 400)`
    fs.rmSync(pidFile, { force: true })
    spawnSync(process.execPath, ["--input-type=module", "-e", src], { timeout: 10000 })
    ok("when the caller exits, its commands end", await waitFor(() => !P.pidAlive(grand()), 2000), String(grand()))

    console.log("== 4. the test runner's own timeout works ==")
    const T = path.join(TMP, "mini"); fs.mkdirSync(path.join(T, "tests"), { recursive: true })
    // every root module: the runner may import any of them
    for (const f of fs.readdirSync(ROOT).filter((x) => x.endsWith(".js") || x === "package.json")) fs.copyFileSync(path.join(ROOT, f), path.join(T, f))
    let src2 = fs.readFileSync(path.join(ROOT, "tests", "run-all.mjs"), "utf8")
    src2 = src2.replace(/const suites = \[[\s\S]*?\n\]\n/, 'const suites = [["hang", "node", ["hang.mjs"]], ["fine", "node", ["fine.mjs"]]]\n')
    fs.writeFileSync(path.join(T, "tests", "run-all.mjs"), src2)
    fs.writeFileSync(path.join(T, "tests", "hang.mjs"), `import { spawn } from "node:child_process"; import fs from "node:fs"\nconst c = spawn("sleep", ["300"], { stdio: "inherit" }); fs.writeFileSync(${JSON.stringify(pidFile)}, String(c.pid)); setInterval(() => {}, 1000)\n`)
    fs.writeFileSync(path.join(T, "tests", "fine.mjs"), "setTimeout(() => process.exit(0), 2500)\n")
    t0 = Date.now()
    const run = await P.runBounded(process.execPath, [path.join(T, "tests", "run-all.mjs")], { timeoutMs: 40000, onData: (d) => { out += d }, env: { ...process.env, FORGE_FAST: "1", FORGE_SUITE_TIMEOUT_MS: "3000", FORGE_TEST_UNSAFE_CONCURRENCY: "1", FORGE_TEST_CONCURRENCY: "2" } })
    ok("a hanging suite fails as a timeout, and the runner finishes", run.code === 1 && !run.timedOut && /FORGE_TEST_TIMEOUT: 3000ms/.test(out) && Date.now() - t0 < 20000, `${Date.now() - t0}ms ${JSON.stringify(run)} ${out.slice(-300)}`)
    ok("…the suite beside it passed", /PASS\S*\s+fine/.test(out), out.slice(-300))
    ok("…and nothing the suite started is left", await waitFor(() => !P.pidAlive(grand()), 2000))
  }
} finally {
  for (const f of cleanup) { try { f() } catch {} }
  fs.rmSync(TMP, { recursive: true, force: true })
}
console.log(`\n== process-owner suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
