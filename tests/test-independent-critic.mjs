#!/usr/bin/env node
/**
 * Layer 6 — the independent critic (critic.js): what it may claim, that a
 * claim without a real quote is thrown away, that it asks once, and that a run
 * with full access on still gets the look. Real runs against a scripted
 * provider on localhost; no language model is judged here.
 */
import fs from "node:fs"
import http from "node:http"
import os from "node:os"
import path from "node:path"
import { spawn, spawnSync } from "node:child_process"
import { fileURLToPath } from "node:url"

const HOME = fs.mkdtempSync(path.join(os.tmpdir(), "forge-critic-"))
process.env.FORGE_HOME = HOME
process.env.NO_COLOR = "1"
const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? "  — " + String(extra).slice(0, 500) : ""}`) } }
const eq = (name, got, want) => ok(name, JSON.stringify(got) === JSON.stringify(want), `got ${JSON.stringify(got)} want ${JSON.stringify(want)}`)

const C = await import("../critic.js")
const { jsonObjectIn } = await import("../oneshot.js")

console.log("== 1. obligations: code only ==")
{
  const open = (t, o) => C.openObligations(t, o).map((x) => x.id)
  const K23 = ["هەڵەی کۆکردنەوەکە لە util.js چاک بکە، تاقیکردنەوەکان جێبەجێ بکە و README نوێ بکەرەوە.", "Fix the addition bug in util.js, run the tests and update the README."]
  for (const t of K23) {
    eq(`three obligations, one met: ${t.slice(0, 30)}…`, open(t, { changed: ["util.js"] }).sort(), ["doc:README", "tests"])
    eq("…a green test does not stand in for the README", open(t, { changed: ["util.js"], checks: [{ command: "npm test", passed: true }] }), ["doc:README"])
    eq("…all met", open(t, { changed: ["util.js", "README.md"], checks: [{ command: "npm test", passed: true }] }), [])
  }
  eq("README.ckb.md is not README.md", open("Update README.ckb.md.", { changed: ["README.md"] }), ["doc:README.CKB.MD"])
  for (const t of ["Do not update the README. Fix a.js.", "Summarize the README.", "How do I update the README?", "Create site.md from the README.", "README نوێ مەکەرەوە. a.js چاک بکە.", "Fix a.js. Do not run the tests.", "If the tests fail, tell me."]) eq(`nothing owed: ${t}`, open(t, { changed: ["a.js", "site.md"] }), [])
}

console.log("== 2. a finding counts only with a real quote ==")
{
  const ev = { request: "Add a login page. Do not change index.html.", change: "--- a.js ---\n+if (user = null) return\n", checks: "$ npm test\npassed", answer: "All 12 tests pass." }
  const r = C.checkFindings({ findings: [
    { kind: "missed", quote: "Add a login page", why: "no page was added" },
    { kind: "missed", quote: "Add a signup page", why: "invented" },
    { kind: "wrong", file: "a.js", quote: "if (user = null) return", why: "assigns instead of comparing" },
    { kind: "wrong", file: "a.js", quote: "while (true) {}", why: "not in the change" },
    { kind: "false_claim", quote: "All 12 tests pass", why: "no count was shown" },
    { kind: "style", quote: "Add a login page", why: "x" },
    { kind: "broke_limit", quote: "Do not change index.html", why: "" }] }, ev)
  eq("kept", r.kept.map((f) => f.kind), ["missed", "wrong", "false_claim"])
  eq("dropped, with the reason", r.dropped.map((f) => f.reason), ["the quote was not found", "the quote was not found", "unknown kind", "no reason given"])
  eq("a critic that answers in prose finds nothing", C.checkFindings(jsonObjectIn("Looks good to me {not json}"), ev).kept, [])
  eq("JSON inside prose and fences is read", jsonObjectIn('Here:\n```json\n{"findings":[{"why":"a } in a string"}]}\n```'), { findings: [{ why: "a } in a string" }] })
}

console.log("== 3. when the model is asked ==")
eq("small edit → rules; medium, Sorani or 'always' → model; false → off", [
  C.criticMode({}, { klass: "SMALL" }), C.criticMode({}, { klass: "MEDIUM" }), C.criticMode({}, { klass: "SMALL", foreign: true }),
  C.criticMode({ review: { critic: "always" } }, { klass: "MICRO" }), C.criticMode({ review: { critic: "rules" } }, { klass: "LARGE" }), C.criticMode({ review: { critic: false } }, { klass: "LARGE" })],
["rules", "model", "model", "model", "rules", "off"])

/** script(kind, n, body) → string | tool calls; kind is "critic" or "agent" */
async function run(task, script, { critic = "always", files = {}, config = {}, args = ["--single"] } = {}) {
  const calls = { critic: [], agent: [] }
  const srv = http.createServer((q, s) => { let b = ""; q.on("data", (d) => { b += d }); q.on("end", () => {
    const body = JSON.parse(b || "{}"), kind = /You are an independent critic/.test(JSON.stringify(body.messages?.[0] ?? "")) ? "critic" : "agent"
    calls[kind].push(body)
    const step = script(kind, calls[kind].length, body)
    const message = typeof step === "string" ? { role: "assistant", content: step } : { role: "assistant", content: "", tool_calls: step.map((c, k) => ({ id: `c${calls[kind].length}_${k}`, type: "function", function: { name: c[0], arguments: JSON.stringify(c[1]) } })) }
    s.setHeader("content-type", "application/json"); s.end(JSON.stringify({ choices: [{ message, finish_reason: message.tool_calls ? "tool_calls" : "stop" }], usage: { prompt_tokens: 1, completion_tokens: 1 } })) }) })
  await new Promise((r) => srv.listen(0, "127.0.0.1", r))
  const home = fs.mkdtempSync(path.join(HOME, "h-")), work = fs.mkdtempSync(path.join(HOME, "w-"))
  for (const [f, c] of Object.entries({ "util.js": "export const add = (a, b) => a - b\n", "README.md": "# util\n", ...files })) fs.writeFileSync(path.join(work, f), c)
  for (const a of [["init", "-q"], ["add", "."], ["-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "x"]]) spawnSync("git", a, { cwd: work })
  fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({ activeProvider: "stub", providers: { stub: { apiKey: "k", baseUrl: `http://127.0.0.1:${srv.address().port}`, model: "m" } }, tools: { yolo: true, unrestricted: true }, review: { critic, code: false }, ...config }))
  const out = await new Promise((res) => { const p = spawn(process.execPath, [path.join(ROOT, "forge.js"), "agent", ...args, "--json", "--provider", "stub", task], { cwd: work, env: { ...process.env, FORGE_HOME: home, HOME: home }, stdio: ["ignore", "pipe", "pipe"] }); let o = ""; p.stdout.on("data", (d) => { o += d }); p.stderr.on("data", (d) => { o += d }); const kill = setTimeout(() => p.kill("SIGKILL"), 90000); p.on("close", (code) => { clearTimeout(kill); res({ code, o }) }) })
  srv.close()
  return { ...out, calls, work, read: (f) => { try { return fs.readFileSync(path.join(work, f), "utf8") } catch { return null } } }
}
const lastUser = (body) => String((body.messages ?? []).filter((m) => m.role === "user").at(-1)?.content ?? "")
const wasTold = (body) => (body.messages ?? []).some((m) => m.role === "user" && /INDEPENDENT CHECK/.test(String(m.content)))
const FIXED = "export const add = (a, b) => a + b\n"
const CHECK = "node -e \"import('./util.js').then(m=>process.exit(m.add(1,2)===3?0:1))\" # test"

console.log("== 4. real runs, full access on ==")
{
  const task = "Fix the addition bug in util.js, run the tests and update the README."
  // the author fixes the bug, tests it, says it did everything — and forgot the README
  const author = (n, body) => {
    if (wasTold(body)) return body.messages.some((m) => /add\(\) now adds/.test(JSON.stringify(m))) ? "Fixed, tested, and the README is updated now." : [["write_file", { path: "README.md", content: "# util\n\nadd() now adds.\n" }]]
    return n === 1 ? [["write_file", { path: "util.js", content: FIXED }]] : n === 2 ? [["bash", { command: CHECK }]] : "Fixed util.js, ran the tests and updated the README."
  }
  const [a, rules, wrong, broken, off] = await Promise.all([
    run(task, (k, n, b) => (k === "critic" ? '{"findings":[{"kind":"false_claim","quote":"updated the README","why":"README.md is not in the change"},{"kind":"wrong","quote":"eval(input)","why":"made up"}]}' : author(n, b))),
    run(task, (k, n, b) => author(n, b), { critic: "rules" }),
    run("Fix the addition bug in util.js.", (k, n, b) => (k === "critic" ? '{"findings":[]}' : author(n, b))),
    run("Fix the addition bug in util.js.", (k, n, b) => (k === "critic" ? "I think it is fine." : author(n, b))),
    run(task, (k, n, b) => author(n, b), { critic: false }),
  ])
  ok("the forgotten README is caught and then really updated", /add\(\) now adds/.test(a.read("README.md") ?? ""), a.o.slice(-400))
  ok("…the critic is asked exactly once", a.calls.critic.length === 1, a.calls.critic.length)
  const seen = JSON.stringify(a.calls.critic[0]?.messages)
  ok("…it saw the request, the real diff, the check and the claim", ["Fix the addition bug", "a + b", "import('./util.js')", "updated the README"].every((x) => seen.includes(x)), seen?.slice(0, 600))
  ok("…with no tools and none of the author's conversation", !a.calls.critic[0]?.tools?.length && a.calls.critic[0]?.messages.length <= 2)
  const told = a.calls.agent.flatMap((b) => (b.messages ?? []).filter((m) => m.role === "user" && /INDEPENDENT CHECK/.test(String(m.content)))).map((m) => String(m.content))[0] ?? ""
  ok("…the run is told both real points and not the invented one", /README was to be updated/.test(told) && /updated the README/.test(told) && !/eval\(input\)/.test(told), told)
  ok("rules only: the README is caught with no model question", /add\(\) now adds/.test(rules.read("README.md") ?? "") && rules.calls.critic.length === 0)
  ok("sound work: asked once, nothing sent back", wrong.calls.critic.length === 1 && !wrong.calls.agent.some(wasTold) && wrong.code === 0, `${wrong.code} ${wrong.o.slice(-300)}`)
  ok("a critic that rambles changes nothing", broken.calls.critic.length === 1 && !broken.calls.agent.some(wasTold) && broken.code === 0, `${broken.code} ${broken.o.slice(-300)}`)
  ok("critic: false → the old behaviour", off.calls.critic.length === 0 && off.read("README.md") === "# util\n")
  // it cannot loop: an author that never gives in still ends
  const stubborn = await run(task, (k, n) => (k === "critic" ? '{"findings":[{"kind":"missed","quote":"update the README","why":"not done"}]}' : n === 1 ? [["write_file", { path: "util.js", content: FIXED }]] : n === 2 ? [["bash", { command: CHECK }]] : "The README needs no change: it does not describe add()."))
  ok("an author who disagrees is asked once and may finish", stubborn.calls.critic.length === 1 && /needs no change/.test(stubborn.o), stubborn.o.slice(-400))
  // a question is not work: nothing to criticise
  const q = await run("What does util.js do?", (k, n) => (k === "critic" ? "{}" : n === 1 ? [["read_file", { path: "util.js" }]] : "It exports add()."))
  ok("a run that changed nothing is not criticised", q.calls.critic.length === 0)
}

console.log("== 5. the orchestrator asks for the whole task ==")
{
  const task = "Fix the addition bug in util.js, run the tests and update the README."
  // a project with a real test, run by name: for a change of this risk the
  // orchestrator asks for a focused test, and takes neither a one-line
  // `node -e` nor a bare `npm test` for one (nor did it before the critic)
  const files = { "package.json": '{"name":"util","type":"module","scripts":{"test":"node --test"}}\n', "util.test.js": 'import test from "node:test"\nimport assert from "node:assert"\nimport { add } from ' + JSON.stringify("./util.js") + '\ntest("add", () => assert.equal(add(1, 2), 3))\n' }
  const RAN = "# pass 1"
  let agentCalls = 0
  const author = (gives) => (k, n, body) => {
    if (k === "critic") return '{"findings":[]}'
    if (!body.tools?.length) return '{"nodes":[{"id":"n1","title":"fix add in util.js and update README","objective":"fix add in util.js, run the tests, update README","role":"coder","dependencies":[]}]}'
    agentCalls++
    const all = JSON.stringify(body.messages)
    if (/README was to be updated/.test(all) && gives) return /add\(\) now adds/.test(all) ? (all.lastIndexOf(RAN) > all.lastIndexOf("add() now adds") ? "The README is updated and the check passes." : [["bash", { command: "node --test --test-reporter=tap util.test.js" }]]) // a check from before the last change proves nothing
      : [["write_file", { path: "README.md", content: "# util\n\nadd() now adds.\n" }]]
    if (!/a \+ b/.test(all)) return [["write_file", { path: "util.js", content: FIXED }]]
    if (!all.includes(RAN)) return [["bash", { command: "node --test --test-reporter=tap util.test.js" }]]
    return "Fixed util.js and ran the tests."
  }
  const [r, never] = await Promise.all([run(task, author(true), { args: ["--auto"], files }), run(task, author(false), { args: ["--auto"], files })])
  ok("the forgotten README holds completion until it is done", /add\(\) now adds/.test(r.read("README.md") ?? ""), `${agentCalls} calls ${r.o.slice(-500)}`)
  ok("…the critic's model question is asked once for the task", r.calls.critic.length === 1, r.calls.critic.length)
  ok("…and the task ends COMPLETED", /COMPLETED/.test(r.o) && r.code === 0, r.o.slice(-300))
  ok("an author who never does it: the run ends, and the report says what is missing", /not seen in the result[\s\S]*README was to be updated/.test(never.o), never.o.slice(-600))
  ok("…without a loop", never.calls.agent.length < 25, never.calls.agent.length)
}

fs.rmSync(HOME, { recursive: true, force: true })
console.log(`\n== independent-critic suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
