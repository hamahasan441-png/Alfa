#!/usr/bin/env node
/**
 * Plan 3.1 increment 5: goal mode. Every way a goal can stop, a restart in the
 * middle of a cycle, and a worse candidate thrown away. The worker is scripted;
 * the last part runs the real command line against a scripted local model.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawn, execFileSync } from "node:child_process"
import { fileURLToPath } from "node:url"

const HERE = path.dirname(fileURLToPath(import.meta.url))
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-goal-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const G = await import("../goal.js")
const { liveFailures, planImprovements, improveLoop, VERDICT } = await import("../improve.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? " — " + String(extra).slice(0, 700) : ""}`) } }
const git = (cwd, ...a) => execFileSync("git", a, { cwd, encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim()

let seq = 0
/** proof: three functions must be right, and it says how many are not. */
function project() {
  const dir = path.join(TMP, `p${++seq}`)
  fs.mkdirSync(dir)
  const w = (f, s) => fs.writeFileSync(path.join(dir, f), s)
  w("lib.js", "exports.a = () => 0\nexports.b = () => 0\nexports.c = () => 0\n")
  w("proof.js", "const l=require('./lib.js');const bad=[l.a()!==1,l.b()!==2,l.c()!==3].filter(Boolean).length;console.log(`${3-bad} passed, ${bad} failed`);process.exit(bad?1:0)\n")
  w("check.js", "process.exit(require('fs').readFileSync('lib.js','utf8').includes('BROKEN')?1:0)\n")
  git(dir, "init", "-q"); git(dir, "add", "-A"); git(dir, "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "start")
  return dir
}
const put = (cwd, a, b, c, extra = "") => fs.writeFileSync(path.join(cwd, "lib.js"), `exports.a = () => ${a}\nexports.b = () => ${b}\nexports.c = () => ${c}\n${extra}`)
const done = (tokens = 1000, extra = {}) => ({ exitCode: 0, timedOut: false, result: { status: "COMPLETED", usage: { inputTokens: tokens, outputTokens: 0 }, costUsd: 0.5, ...extra } })
const NOLIMIT = G.parseBudget("1h")
const DATA = path.join(TMP, "data")
/** steps[i](cwd, call) does cycle i's work and may return its result. */
async function goal(dir, steps, over = {}) {
  const tasks = []
  const r = await G.runGoal({
    cwd: dir, objective: "make a, b and c right", proof: "node proof.js", check: "node check.js", limits: NOLIMIT, dataDir: DATA, battery: () => null,
    runCycle: async (c) => { tasks.push(c.task); const s = steps[Math.min(tasks.length, steps.length) - 1]; return (await s(c.cwd, c)) ?? done() }, ...over,
  })
  return { ...r, tasks }
}
const clean = (dir) => git(dir, "worktree", "list").split("\n").length === 1

try {
  console.log("== limits ==")
  {
    const b = G.parseBudget("2h 30m, 500k tokens, $3, battery 20%")
    ok("every kind of limit is read", b.ms === 9000e3 && b.tokens === 500000 && b.costUsd === 3 && b.battery === 20 && !b.error, JSON.stringify(b))
    ok("a limit it cannot read is refused, not ignored", /not a limit/.test(G.parseBudget("2h, lots").error) && /at least one/.test(G.parseBudget("").error) && /more than zero/.test(G.parseBudget("0h").error))
    ok("a $ limit the shell swallowed is refused, not dropped", ["2h, ", "2h, , battery 20%"].every((t) => /single quotes/.test(G.parseBudget(t).error)))
    ok("a $ limit stops when the price is unknown", /not known/.test(G.spentLimit({ limits: { costUsd: 1 }, spent: { costUsd: 0, unpriced: true } })))
  }

  console.log("== the proof passes: COMPLETED, built up over cycles ==")
  {
    const dir = project()
    fs.writeFileSync(path.join(dir, "mine.txt"), "uncommitted\n")
    const r = await goal(dir, [(d) => put(d, 1, 0, 0), (d) => put(d, 1, 2, 3)])
    ok("COMPLETED after two kept cycles", r.goal?.status === "COMPLETED" && r.goal.cycles.map((c) => c.kept).join() === "true,true", r.reason ?? JSON.stringify(r.goal?.cycles))
    ok("the change is in your files, and your own uncommitted file is still there", fs.readFileSync(path.join(dir, "lib.js"), "utf8").includes("=> 3") && fs.existsSync(path.join(dir, "mine.txt")))
    ok("the second cycle started from the first one's result and was told so", /already made progress/.test(r.tasks[1]))
    ok("no copy and no ref is left behind", clean(dir) && git(dir, "for-each-ref", "refs/alfa") === "")
    ok("the record adds up what was spent", r.goal.spent.tokens === 2000 && r.goal.spent.costUsd === 1)
  }

  console.log("== a worse candidate is discarded ==")
  {
    const dir = project()
    const r = await goal(dir, [
      (d) => put(d, 1, 2, 0), // better
      (d) => put(d, 1, 0, 0), // worse
      (d) => put(d, 1, 2, 3, "// BROKEN\n"), // reaches the proof, breaks the check
      (d) => fs.writeFileSync(path.join(d, "proof.js"), "process.exit(0)\n"), // changes the judge
    ])
    const c = r.goal.cycles
    ok("fewer right than before: discarded, with the numbers", !c[1].kept && /failures 1 → 2/.test(c[1].why), c[1].why)
    ok("the proof passes but a required check broke: discarded", !c[2].kept && /broke a required check/.test(c[2].why), c[2].why)
    ok("changing the proof itself is not reaching the goal", !c[3].kept && /changed the proof itself/.test(c[3].why), c[3].why)
    ok("three cycles without a gain: STALLED, with the reason", r.goal.status === "STALLED" && /no measured gain/.test(r.goal.reason), r.goal.reason)
    ok("the best result is kept aside, your files are untouched", r.goal.best.cycle === 1 && git(dir, "show", `${r.goal.best.sha}:lib.js`).includes("=> 2") && git(dir, "status", "--porcelain").replace(/.*\.forge.*/g, "").trim() === "", git(dir, "status", "--porcelain"))
    ok("each later cycle was told what had been tried", /tried and discarded/.test(r.tasks[2]) && /failures 1 → 2/.test(r.tasks[2]))
    ok("the summary says how to go on", /alfa goal --resume goal-/.test(G.formatGoal(r.goal)))
    const again = await goal(dir, [(d) => put(d, 1, 2, 3)], { resume: r.goal.id, note: "look at c", limits: null })
    ok("resumed with a hint it goes on from the best result and completes", again.goal?.status === "COMPLETED" && /look at c/.test(again.tasks[0]) && again.goal.spent.tokens === 5000, again.reason ?? again.goal?.reason)
    ok("a reached goal is not started again", /already reached/.test((await goal(dir, [() => {}], { resume: r.goal.id })).reason))
  }

  console.log("== the budget is spent: a checkpoint, resumable ==")
  {
    const dir = project()
    const live = async (d, c) => { put(d, 1, 0, 0); for (let i = 1; i <= 9 && !c.signal.aborted; i++) c.onTick({ status: "RUNNING", usage: { inputTokens: i * 500, outputTokens: 0 }, costUsd: 0 }); return done(c.signal.aborted ? 2000 : 9999) }
    const r = await goal(dir, [live], { limits: G.parseBudget("2k tokens") })
    ok("the token limit holds inside a cycle too", r.goal.status === "BUDGET" && /token limit/.test(r.goal.reason) && r.goal.spent.tokens === 2000, JSON.stringify(r.goal.spent))
    ok("…and what was already better is kept", r.goal.best.cycle === 1)
    const same = await goal(dir, [(d) => put(d, 1, 2, 3)], { resume: r.goal.id, limits: null })
    ok("without more budget it does not run", same.goal.status === "BUDGET" && same.tasks.length === 0)
    const more = await goal(dir, [(d) => put(d, 1, 2, 3)], { resume: r.goal.id, limits: G.parseBudget("5k tokens") })
    ok("with more it goes on and completes", more.goal.status === "COMPLETED", more.goal.reason)
    const bat = await goal(project(), [() => {}], { limits: G.parseBudget("battery 20%"), battery: () => 15 })
    ok("a low battery stops before the next cycle", bat.goal.status === "BUDGET" && /battery is at 15%/.test(bat.goal.reason) && bat.tasks.length === 0)
    const cost = await goal(project(), [(d) => put(d, 1, 0, 0), (d) => put(d, 1, 2, 0), (d) => put(d, 1, 2, 3)], { limits: G.parseBudget("$1") })
    ok("the cost limit", cost.goal.status === "BUDGET" && cost.goal.cycles.length === 2 && /cost limit/.test(cost.goal.reason))
    let t = 1e6
    const time = await goal(project(), [() => { t += 61e3 }], { limits: G.parseBudget("1m"), now: () => t })
    ok("the time limit", time.goal.status === "BUDGET" && /time limit \(1m\)/.test(time.goal.reason), time.goal.reason)
  }

  console.log("== you stop it, or a decision is yours ==")
  {
    const dir = project(), ac = new AbortController()
    const r = await goal(dir, [() => { ac.abort() }], { signal: ac.signal })
    ok("stopped: a checkpoint, and the cut cycle does not count against it", r.goal.status === "STOPPED" && r.goal.stalled === 0 && clean(dir), JSON.stringify(r.goal.cycles))
    const q = await goal(project(), [() => done(10, { status: "WAITING_FOR_USER", reason: "Which API version do you want?" }), (d) => put(d, 1, 2, 3)])
    ok("a question ends the run as one question", q.goal.status === "NEEDS_YOU" && /Which API version/.test(q.goal.question) && /One question: Which API/.test(G.formatGoal(q.goal)))
    const a = await goal(q.goal.root, [(d) => put(d, 1, 2, 3)], { resume: q.goal.id, note: "version 2", limits: null })
    ok("the answer reaches the next cycle", a.goal.status === "COMPLETED" && /version 2/.test(a.tasks[0]))
  }

  console.log("== a proof that proves nothing, and none at all ==")
  {
    const dir = project()
    put(dir, 1, 2, 3)
    const r = await goal(dir, [() => {}])
    ok("a proof that already passes starts nothing", r.goal.status === "ALREADY_TRUE" && r.tasks.length === 0)
    const p = project()
    const own = await G.proposeProof({ cwd: p, objective: "x", detectCheck: () => "node proof.js" })
    ok("the project's own failing check is proposed first", own.proof === "node proof.js")
    const model = await G.proposeProof({ cwd: p, objective: "x", detectCheck: () => "node check.js", askModel: async () => ({ command: "node proof.js", why: "counts" }) })
    ok("else one the model proposes", model.proof === "node proof.js" && model.why === "counts")
    const none = await G.proposeProof({ cwd: p, objective: "x", detectCheck: () => "node check.js", askModel: async () => ({ command: "" }) })
    ok("else it says there is none", none.proof === null && /already passes/.test(none.why))
    const plain = path.join(TMP, "plain"); fs.mkdirSync(plain)
    ok("outside git it says what to do", /git init/.test((await goal(plain, [() => {}])).reason))
  }

  console.log("== your files changed meanwhile: not overwritten ==")
  {
    const dir = project()
    const r = await goal(dir, [(d) => { put(d, 1, 2, 3); fs.appendFileSync(path.join(dir, "lib.js"), "// mine\n") }])
    ok("reached, not applied, and it says where the change is", r.goal.status === "COMPLETED" && r.goal.applied.ok === false && fs.existsSync(r.goal.applied.patch) && fs.readFileSync(path.join(dir, "lib.js"), "utf8").endsWith("// mine\n"))
  }

  console.log("== killed in the middle of a cycle: resumes once ==")
  {
    const dir = project()
    const script = `import { runGoal, parseBudget } from ${JSON.stringify(path.join(HERE, "..", "goal.js"))}
      const r = await runGoal({ cwd: ${JSON.stringify(dir)}, objective: "o", proof: "node proof.js", check: null, limits: parseBudget("1h"), dataDir: ${JSON.stringify(DATA)}, resume: process.argv[1] || null, battery: () => null,
        runCycle: async (c) => { process.stdout.write("IN " + c.n + "\\n"); setInterval(() => {}, 1e3); await new Promise(() => {}) } })
      console.log(JSON.stringify(r))`
    const crash = (id = "") => new Promise((res) => {
      const k = spawn(process.execPath, ["--input-type=module", "-e", script, ...(id ? [id] : [])], { cwd: dir })
      let out = ""
      k.stdout.on("data", (d) => { out += d; if (/IN \d+\n/.test(out)) k.kill("SIGKILL") }); k.on("close", () => res(out))
    })
    await crash()
    const id = G.listGoals(DATA).find((g) => g.root === fs.realpathSync(dir)).id
    ok("the record shows a cycle in progress", G.readGoal(DATA, id).running?.n === 1)
    const second = await crash(id)
    ok("the same cycle runs again, once", /IN 1/.test(second) && G.readGoal(DATA, id).cycles.length === 0)
    const r = await goal(dir, [(d) => put(d, 1, 2, 3)], { resume: id, limits: null })
    ok("cut off twice, it counts as a cycle without gain and the next one runs", /cut off twice/.test(r.goal?.cycles[0]?.why) && r.goal.cycles[1].n === 2 && r.goal.status === "COMPLETED", r.reason ?? JSON.stringify(r.goal?.cycles))
    ok("nothing is left of the killed copies", clean(dir), git(dir, "worktree", "list"))
  }

  console.log("== improve: targets from real failures, planned again after each kept change ==")
  {
    const live = liveFailures([
      { status: "failed", error: "Cannot read properties of undefined (reading 'x') at /srv/someone/secret/app/agent.js:10", lastTool: { name: "bash" }, startedAt: 2 },
      { status: "failed", error: "Cannot read properties of undefined (reading 'x') at /srv/other/agent.js:12", startedAt: 1 },
      { status: "failed", error: "401 invalid api key" }, { status: "failed", error: "fetch failed" }, { status: "completed" }, { status: "cancelled", error: "aborted" },
    ])
    ok("same failure counted together; provider and network errors left out", live.length === 1 && live[0].count === 2, JSON.stringify(live))
    ok("no path of yours is in it", !/someone|secret|srv/.test(live[0].text))
    const items = planImprovements({ live, suite: { results: [{ id: "p", lane: "programme", ok: false }] } })
    ok("ranked above what Alfa cannot do yet", items[0].kind === "live-failure" && items[1].kind === "not-yet")
    const seen = []
    const runs = await improveLoop({
      count: 3, items: [{ id: "a" }, { id: "b" }],
      replan: ({ run, skip }) => (run.branch === "br-a" ? [{ id: "c" }, { id: "b" }].filter((x) => !skip.includes(x.id)) : null),
      run: async ({ item, base }) => { seen.push(`${item.id}@${base}`); return item.id === "c" ? { verdict: VERDICT.DISCARDED } : { verdict: VERDICT.KEPT, branch: `br-${item.id}` } },
    })
    ok("after a kept change the new list is used and work goes on from it", seen.join(" ") === "a@HEAD c@br-a b@br-a" && runs.length === 3, seen.join(" "))
  }

  console.log("== the real command line ==")
  {
    const { scriptedModel, writeProject } = await import("./token-probe.mjs")
    const dir = path.join(TMP, "cli"), home = path.join(TMP, "clihome")
    fs.mkdirSync(dir); fs.mkdirSync(home); writeProject(dir)
    git(dir, "init", "-q"); git(dir, "add", "-A"); git(dir, "-c", "user.name=t", "-c", "user.email=t@t", "commit", "-q", "-m", "start")
    const model = await scriptedModel([{ tool: "read_file", args: { path: "lib.js" } }, { tool: "edit_file", args: { path: "lib.js", old: "a - b", new: "a + b" } }, "DONE"])
    fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({ activeProvider: "stub", providers: { stub: { protocol: "openai", baseUrl: model.url, model: "stub-model", apiKey: "k" } }, tools: { autoApprove: true, lsp: false } }))
    const alfa = (...a) => new Promise((res) => {
      const k = spawn(process.execPath, [path.join(HERE, "..", "alfa.js"), ...a], { cwd: dir, env: { PATH: process.env.PATH, HOME: home, FORGE_HOME: home, NO_PROXY: "127.0.0.1" }, stdio: ["ignore", "pipe", "pipe"] })
      let out = ""; k.stdout.on("data", (d) => { out += d }); k.stderr.on("data", (d) => { out += d }); k.on("close", (code) => res({ code, out }))
    })
    const noproof = await alfa("goal", "make add right", "--budget", "1h")
    ok("no proof and nobody to ask: it proposes one and starts nothing", noproof.code === 1 && /--done "(?:npm test|node test\.js)"/.test(noproof.out) && model.requests.length === 0, noproof.out)
    const price = await alfa("goal", "x", "--done", "node test.js", "--budget", "$1")
    ok("a $ limit without a known price is refused before any work", price.code === 1 && /price of stub\/stub-model is not known/.test(price.out), price.out)
    const r = await alfa("goal", "make add right", "--done", "node test.js", "--budget", "5m, 200k tokens")
    ok("it works until the proof passes and applies the change", r.code === 0 && /goal reached/.test(r.out) && fs.readFileSync(path.join(dir, "lib.js"), "utf8").includes("a + b"), r.out)
    const l = JSON.parse((await alfa("goal", "--list", "--json")).out)
    ok("the list shows it", l.goals.length === 1 && l.goals[0].status === "COMPLETED")
    await model.stop()
  }
} finally { fs.rmSync(TMP, { recursive: true, force: true }) }
console.log(`\n${PASS} passed, ${FAIL} failed`)
process.exit(FAIL ? 1 : 0)
