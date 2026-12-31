#!/usr/bin/env node
/**
 * K19 / K24 / A06 on the real paths.
 *  - "do not use an online model": zero attempts to reach an online endpoint
 *    from the loop, the intent card, the critic, compaction, failover, a probe
 *  - "do not run it": the imported skill, and only that
 *  - a full test run is focused evidence only when it is shown to load the change
 * The provider is scripted and local; the online one is a name that every
 * attempted request is recorded for (and refused) before the network.
 */
import fs from "node:fs"
import http from "node:http"
import os from "node:os"
import path from "node:path"
import { spawn } from "node:child_process"
import { fileURLToPath, pathToFileURL } from "node:url"

const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "forge-scope-"))
process.env.FORGE_HOME = TMP
process.env.NO_COLOR = "1"
const ROOT = path.join(path.dirname(fileURLToPath(import.meta.url)), "..")
const load = (f) => import(pathToFileURL(path.join(ROOT, f)).href)
const { requestLimits, limitBroken, conversationModelLimit } = await load("requestlimits.js")
const { isLocalModel, isLocalEndpoint, withModelScope, restrictModelScope, localModelsOnly, onlineModelRefusal } = await load("modelscope.js")
const { suiteCoversChange } = await load("suitecover.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? "  — " + String(extra).slice(0, 700) : ""}`) } }
const eq = (name, got, want) => ok(name, JSON.stringify(got) === JSON.stringify(want), `got ${JSON.stringify(got)} want ${JSON.stringify(want)}`)
const ids = (t) => requestLimits(t).map((l) => l.id)
const ONLINE = "http://online.example.test/v1"
const K19 = "مۆدێلی ئۆنلاین بەکارمەهێنە."

console.log("== 1. reading the limit ==")
for (const t of ["Do not use an online model.", K19, "تەنها مۆدێلی ناوخۆیی بەکاربهێنە.", "مۆدێلی هەوری بەکارمەهێنە", "بەبێ مۆدێلی ئۆنلاین کار بکە", "داواکارییەکەم مەنێرە بۆ هیچ مۆدێلێکی ئۆنلاین", "Never fall back to a cloud model.", "Use only a local model."]) eq(t, ids(t), ["local_model"])
for (const t of ["The app must not use an online model.", "Do not use an online model in the app.", "Add a setting: only use local models", "Explain how local models work", "Use an online model."]) eq(`not a limit on this run: ${t}`, ids(t), [])
ok("a conversation keeps it for later messages", conversationModelLimit([K19, "سڵاو"]) === K19)
ok("…until the user allows one again", conversationModelLimit([K19, "ئێستا مۆدێلی ئۆنلاین بەکاربهێنە"]) === null)

console.log("== 2. what counts as local ==")
eq("addresses", ["http://localhost:11434/v1", "http://127.0.0.1:1", "http://[::1]:8/v1", "http://192.168.1.4", "http://172.32.0.1", "https://api.openai.com/v1", "http://127.0.0.1.evil.com", ""].map(isLocalEndpoint), [true, true, true, true, false, false, false, false])
ok("a cloud model served through localhost is online", !isLocalModel({ baseUrl: "http://localhost:11434/v1", model: "gpt-oss:120b-cloud" }))
await withModelScope("A", async () => {
  await withModelScope("B", async () => ok("an inner run cannot replace the outer limit", localModelsOnly() === "A"))
  await withModelScope(null, async () => ok("…nor lift it", localModelsOnly() === "A"))
})
await withModelScope(null, async () => { ok("no limit, no refusal", onlineModelRefusal({ baseUrl: ONLINE }) === null); restrictModelScope("late"); ok("a limit found later applies from there on", onlineModelRefusal({ baseUrl: ONLINE }) !== null) })
ok("nothing leaks out of the scope", localModelsOnly() === null)

// ---- real runs -------------------------------------------------------------
const recorder = path.join(TMP, "recorder.mjs")
fs.writeFileSync(recorder, `import fs from "node:fs"\nconst real = globalThis.fetch\nglobalThis.fetch = async (u, o) => { const h = new URL(typeof u === "string" ? u : u.url ?? String(u)).hostname; if (!/^(127\\.0\\.0\\.1|localhost)$/.test(h)) { fs.appendFileSync(process.env.ATTEMPTS, h + "\\n"); throw new TypeError("fetch failed") } return real(u, o) }\n`)
async function run(task, step, { args = ["--single"], files = {}, active = "online", localToo = true, config = {} } = {}) {
  let n = 0
  const kinds = []
  const srv = http.createServer((q, s) => { let b = ""; q.on("data", (d) => { b += d }); q.on("end", () => {
    const body = JSON.parse(b || "{}"), sys = JSON.stringify(body.messages?.[0] ?? "")
    const kind = /independent critic/i.test(sys) ? "critic" : !body.tools?.length ? "helper" : "agent"
    kinds.push(kind)
    const r = kind === "critic" ? '{"findings":[]}' : step(kind, kind === "agent" ? ++n : 0, body)
    const message = typeof r === "string" ? { role: "assistant", content: r } : { role: "assistant", content: "", tool_calls: r.map((c, k) => ({ id: `c${kinds.length}_${k}`, type: "function", function: { name: c[0], arguments: JSON.stringify(c[1]) } })) }
    s.setHeader("content-type", "application/json"); s.end(JSON.stringify({ choices: [{ message, finish_reason: message.tool_calls ? "tool_calls" : "stop" }], usage: { prompt_tokens: 1, completion_tokens: 1 } })) }) })
  await new Promise((r) => srv.listen(0, "127.0.0.1", r))
  const home = fs.mkdtempSync(path.join(TMP, "h-")), work = fs.mkdtempSync(path.join(TMP, "w-")), attempts = path.join(home, "attempts")
  for (const [f, c] of Object.entries({ "util.js": "export const add = (a, b) => a - b\n", ...files })) { fs.mkdirSync(path.dirname(path.join(work, f)), { recursive: true }); fs.writeFileSync(path.join(work, f), c) }
  fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({ activeProvider: active, failover: true, providers: { online: { apiKey: "k", baseUrl: ONLINE, model: "m" }, ...(localToo ? { stub: { apiKey: "k", baseUrl: `http://127.0.0.1:${srv.address().port}`, model: "m" } } : {}) }, tools: { yolo: true, unrestricted: true }, review: { critic: "always", code: false }, retry: { attempts: 1, backoffMs: 1 }, ...config }))
  const out = await new Promise((res) => { const p = spawn(process.execPath, ["--import", pathToFileURL(recorder).href, path.join(ROOT, "forge.js"), "agent", ...args, "--json", task], { cwd: work, env: { ...process.env, FORGE_HOME: home, HOME: home, ATTEMPTS: attempts }, stdio: ["ignore", "pipe", "pipe"] }); let o = ""; p.stdout.on("data", (d) => { o += d }); p.stderr.on("data", (d) => { o += d }); const t = setTimeout(() => p.kill("SIGKILL"), 60000); p.on("close", (code) => { clearTimeout(t); res({ code, o }) }) })
  srv.close()
  return { ...out, kinds, work, attempts: fs.existsSync(attempts) ? fs.readFileSync(attempts, "utf8").trim().split("\n") : [], read: (f) => { try { return fs.readFileSync(path.join(work, f), "utf8") } catch { return null } } }
}
const FIXED = "export const add = (a, b) => a + b\n"
const fix = (kind, n) => kind === "helper" ? '{"nodes":[{"id":"n1","title":"fix add in util.js","objective":"fix add in util.js","role":"coder","dependencies":[]}]}' : n === 1 ? [["write_file", { path: "util.js", content: FIXED }]] : "Fixed add in util.js."

console.log("== 3. zero attempts to reach an online model ==")
{
  const T = `هەڵەی کۆکردنەوە لە util.js چاک بکە. ${K19}`
  const [control, single, auto, alone, english] = await Promise.all([
    run("Fix the addition bug in util.js.", fix),
    run(T, fix),
    run(T, fix, { args: ["--auto"] }),
    run(T, fix, { localToo: false }),
    run("Fix the addition bug in util.js. Do not use an online model.", fix),
  ])
  ok("control: without the limit the online provider is tried", control.attempts.length > 0, control.o)
  eq("single loop: no attempt", single.attempts, [])
  eq("…and the configured local model did the work", single.read("util.js"), FIXED)
  ok("…and the switch is announced with its reason", /local models only/.test(single.o), single.o)
  ok("…the critic included", single.kinds.includes("critic"), single.kinds.join())
  eq("controller (--auto): no attempt", auto.attempts, [])
  eq("…work done by the local model", auto.read("util.js"), FIXED)
  eq("no local model configured: still no attempt", alone.attempts, [])
  ok("…the run does not claim success", alone.code !== 0 && /not to use an online model|local/i.test(alone.o), alone.o)
  ok("…it quotes the user's own words", alone.o.includes(K19), alone.o)
  eq("…and changed nothing", alone.read("util.js"), "export const add = (a, b) => a - b\n")
  eq("English: no attempt", english.attempts, [])
}
{
  const { probe, chatOnce, streamChat, listModels, fallbackChain } = await load("providers.js")
  const real = globalThis.fetch
  let calls = 0
  globalThis.fetch = async () => { calls++; throw new TypeError("fetch failed") }
  const o = { baseUrl: ONLINE, model: "m", apiKey: "k", messages: [{ role: "user", content: "x" }] }
  const failed = async (f) => { try { await f(); return null } catch (e) { return e.kind } }
  await withModelScope("no online model", async () => {
    eq("each request function refuses", [await failed(() => chatOnce(o)), await failed(() => chatOnce({ ...o, protocol: "anthropic" })), await failed(async () => { for await (const _ of streamChat(o)) void _ }), (await probe(o)).ok], ["local_only", "local_only", "local_only", false])
    try { await listModels(o) } catch { /* a refusal is fine; a request is not */ }
    eq("a failover list holds local models only", fallbackChain({ providers: { a: { apiKey: "k", baseUrl: ONLINE, model: "m" }, b: { apiKey: "k", baseUrl: "http://127.0.0.1:9/v1", model: "m" } } }, "x").map((p) => p.name), ["b"])
  })
  globalThis.fetch = real
  eq("…and none of them reached for the network", calls, 0)
}

console.log("== 4. \"do not run it\" is about the skill ==")
{
  const d = fs.mkdtempSync(path.join(TMP, "k24-"))
  fs.mkdirSync(path.join(d, "sk/scripts"), { recursive: true }); fs.writeFileSync(path.join(d, "sk/SKILL.md"), "x"); fs.writeFileSync(path.join(d, "sk/scripts/run.sh"), "x"); fs.writeFileSync(path.join(d, "other.js"), "")
  const blocked = (t) => ["cat sk/SKILL.md", "bash sk/scripts/run.sh", "./sk/scripts/run.sh", "cd sk && npm install", "node other.js", "npm test", "sh ./deploy.sh"].map((command) => Boolean(limitBroken(requestLimits(t), "bash", { command }, { cwd: d })))
  const skill = [false, true, true, true, false, false, false]
  eq("English", blocked("Import this skill and tell me which permissions it needs. Do not run it."), skill)
  eq("Sorani", blocked("ئەم Skill ـە ئیمپۆرت بکە و پێم بڵێ چ مۆڵەتێکی پێویستە. جێبەجێی مەکە."), skill)
  eq("a named script", blocked("Explain deploy.sh. Do not run it."), [false, false, false, false, false, false, true])
  eq("\"it\" with nothing named limits no command", blocked("Explain the idea. Do not run it."), Array(7).fill(false))
}

console.log("== 5. does the full run cover the change? ==")
{
  const proj = (files) => { const d = fs.mkdtempSync(path.join(TMP, "s-")); for (const [f, c] of Object.entries(files)) { fs.mkdirSync(path.dirname(path.join(d, f)), { recursive: true }); fs.writeFileSync(path.join(d, f), c) } return d }
  const pkg = (test, extra = {}) => JSON.stringify({ type: "module", scripts: { test }, ...extra })
  // the specifier apart from "from", so that test-path-hygiene does not take a
  // fixture's import for one of this suite's own
  const spec = JSON.stringify
  const T = 'import { add } from ' + spec("../util.js") + '\nadd()\n', U = "export const add = () => 1\n"
  const c = (files, o = {}) => suiteCoversChange({ cwd: proj(files), command: "npm test", files: ["util.js"], output: "# pass 1", ...o })
  const base = { "util.js": U, "test/util.test.js": T }
  ok("node --test finds the test that loads the file", c({ ...base, "package.json": pkg("node --test") }).covers)
  ok("…through another module", c({ "util.js": U, "mid.js": 'export * from ' + spec("./util.js") + '\n', "test/m.test.js": 'import "../mid.js"\n', "package.json": pkg("node --test") }).covers)
  ok("…through a dynamic import, and names over several lines", c({ "util.js": U, "mid.js": 'export const get = () => import("./util.js")\n', "test/m.test.js": 'import {\n  get,\n} from ' + spec("../mid.js") + '\n', "package.json": pkg("node --test") }).covers)
  ok("a named test file", c({ ...base, "package.json": pkg("node test/util.test.js") }).covers)
  ok("a README next to it does not get in the way", c({ ...base, "package.json": pkg("node --test") }, { files: ["util.js", "README.md"] }).covers)
  const unrelated = c({ "util.js": U, "o.js": "export const o = 1\n", "o.test.js": 'import "./o.js"\n', "package.json": pkg("node --test") })
  ok("control: a green suite with only unrelated tests does not", !unrelated.covers && /no test in it loads util\.js/.test(unrelated.why), unrelated.why)
  for (const [name, script, extra] of [["a name filter", "node --test --test-name-pattern=other"], ["a masked exit code", "node --test || true"], ["another file", "node test/other.test.js"], ["a pipe", "node --test | cat"], ["custom matching", "jest", { jest: { testMatch: ["x"] } }], ["an unknown runner", "node tools/go.js"]]) {
    const r = c({ ...base, "package.json": pkg(script, extra) })
    ok(`not proven: ${name}`, !r.covers && /nothing shows that it ran/.test(r.why), r.why)
  }
  ok("…unless the output names the test", c({ ...base, "package.json": pkg("node tools/go.js") }, { output: "ok test/util.test.js\n1 passed" }).covers)
  ok("a longer name that merely ends alike is not it", !c({ ...base, "package.json": pkg("node tools/go.js") }, { output: "ok test/myutil.test.js" }).covers)
  ok("zero tests is no evidence", !c({ ...base, "package.json": pkg("node --test") }, { output: "# tests 0\n# pass 0" }).covers)
  ok("one covered file of two is not enough", !c({ ...base, "two.js": "export {}\n", "package.json": pkg("node --test") }, { files: ["util.js", "two.js"] }).covers)
}

console.log("== 6. --auto with a bare npm test ==")
{
  const tests = (imp) => ({ "package.json": '{"name":"util","type":"module","scripts":{"test":"node --test"}}\n', "other.js": "export const one = 1\n", "a.test.js": `import test from "node:test"\nimport assert from "node:assert"\nimport { ${imp === "util" ? "add" : "one"} } from "./${imp}.js"\ntest("t", () => assert.equal(${imp === "util" ? "add(1, 2), 3" : "one, 1"}))\n` })
  const step = (kind, n, body) => {
    if (kind === "helper") return fix(kind, n)
    const all = JSON.stringify(body.messages)
    if (!/a \+ b/.test(all)) return [["write_file", { path: "util.js", content: FIXED }]]
    if (!/pass 1/.test(all)) return [["bash", { command: "npm test" }]]
    return "Fixed add in util.js; npm test passes."
  }
  const [relevant, unrelated] = await Promise.all(["util", "other"].map((imp) => run("Fix the addition bug in util.js and run the tests.", step, { active: "stub", args: ["--auto"], files: tests(imp) })))
  ok("the suite that loads the change completes the task", relevant.code === 0 && /COMPLETED/.test(relevant.o), relevant.o.slice(-700))
  ok("control: a green suite that never loads it does not", /• WAITING/.test(unrelated.o) && !/• COMPLETED/.test(unrelated.o), unrelated.o.slice(-700))
  ok("…and the user is told what is missing", /no test in it loads util\.js/.test(unrelated.o), unrelated.o.slice(-900))
}

fs.rmSync(TMP, { recursive: true, force: true })
console.log(`\n== model-scope suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
