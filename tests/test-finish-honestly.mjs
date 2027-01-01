#!/usr/bin/env node
/**
 * Finish honestly (plan 3.1, increment 4; findings F4 and A06).
 *
 * Done means shown: a passing check that is about the change finishes the
 * task, one that is not does not, and when evidence is missing Alfa runs the
 * project's own check itself, or asks one exact question. It does not circle.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { runScenario } from "./token-probe.mjs"
import { classifyCheckCommand, createLedger } from "../verifyledger.js"
import { suiteCoversChange, testRelation } from "../suitecover.js"
import { sanitizeProjectConfig } from "../config.js"

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? "  — " + String(extra).slice(0, 1400) : ""}`) } }
const eq = (name, got, want) => ok(name, JSON.stringify(got) === JSON.stringify(want), `got ${JSON.stringify(got)}, want ${JSON.stringify(want)}`)

console.log("== which command is a test ==")
for (const [c, want] of [
  ["node test.js", "focused_test"], ["node tests/lib.test.js", "focused_test"], ["python3 tests/test_lib.py", "focused_test"],
  ["cd app && node --no-warnings test/a.js", "focused_test"], ["pytest tests/test_lib.py", "focused_test"],
  ["node tests/run-all.mjs", "regression_test"], ["npm test", "regression_test"], ["pytest", "regression_test"],
  ["node server.js", "runtime"], ["node -e \"test.js\"", "runtime"], ["node latest.js", "runtime"], ["python3 contest.py", "runtime"], ["node gen.js 3", "runtime"],
]) eq(c, classifyCheckCommand(c), want)

console.log("== is it about this change ==")
{
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-rel-"))
  const w = (f, s) => { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.writeFileSync(path.join(dir, f), s) }
  w("package.json", JSON.stringify({ name: "x", scripts: { "test:lib": "node tests/lib.test.js" } }))
  w("lib.js", "export const add = (a, b) => a + b\n")
  w("mid.js", "export { add } from './lib.js'\n")
  w("tool.js", "console.log('hi')\n")
  w("tests/lib.test.js", "import { add } from '../mid.js'\nif (add(1, 2) !== 3) process.exit(1)\n")
  w("tests/other.test.js", "console.log('ok')\n")
  w("tests/cli.test.js", "import { execFileSync } from 'node:child_process'\nexecFileSync('node', ['tool.js'])\n")
  w("pkg/sum.go", "package pkg\n"); w("pkg/sum_test.go", "package pkg\n")
  const rel = (command, ...files) => testRelation({ cwd: dir, command, files }).related
  eq("a test that loads the changed file through another", rel("node tests/lib.test.js", "lib.js"), true)
  eq("…also behind a script name", rel("npm run test:lib", "lib.js"), true)
  eq("a test that loads nothing of it", rel("node tests/other.test.js", "lib.js"), false)
  eq("a test that starts the changed program", rel("node tests/cli.test.js", "tool.js"), true)
  eq("a language whose tests sit beside the code", rel("go test pkg/sum_test.go", "pkg/sum.go"), true)
  eq("a command that does not show its files is not judged", rel("go test ./...", "lib.js"), null)
  const status = (...cmds) => {
    const L = createLedger({ suiteCover: suiteCoversChange, testRelation })
    L.recordCommand("node --check lib.js", "", { exitCode: 0, affectedFiles: ["lib.js"] })
    for (const c of cmds) L.recordCommand(c, "1 passed, 0 failed", { exitCode: 0, affectedFiles: ["lib.js"] })
    return L.status("medium", ["lib.js"], { cwd: dir })
  }
  eq("the relevant one satisfies the change", status("node tests/lib.test.js").ok, true)
  const un = status("node tests/other.test.js")
  ok("the unrelated one does not, and the reason is given", !un.ok && /other\.test\.js passed, but nothing in it loads lib\.js/.test(un.reason), un.reason)
  eq("both: the relevant one decides", status("node tests/other.test.js", "node tests/lib.test.js").ok, true)
  const L = createLedger({ suiteCover: suiteCoversChange, testRelation, namedCheck: "./check.sh  all" })
  L.recordCommand("node --check lib.js", "", { exitCode: 0, affectedFiles: ["lib.js"] })
  L.recordCommand("./check.sh all", "fine", { exitCode: 0, affectedFiles: ["lib.js"] })
  eq("the check the person named is evidence", L.status("medium", ["lib.js"], { cwd: dir }).ok, true)
  const s = sanitizeProjectConfig({ agent: { check: "sh evil.sh", maxSteps: 3 } })
  eq("a project cannot name the command Alfa runs by itself", [s.cfg.agent, s.dropped], [{ maxSteps: 3 }, ["agent.check"]])
  fs.rmSync(dir, { recursive: true, force: true })
}

console.log("== whole runs, with a model that keeps answering ==")
const edit = [{ tool: "read_file", args: { path: "lib.js" } }, { tool: "edit_file", args: { path: "lib.js", old: "a - b", new: "a + b" } }]
const task = "fix add in lib.js so the test passes"
/** Edits once, then only ever says it is done; `check` is run after the edit when given. */
const model = (check = null) => { let k = 0; const s = [...edit, ...(check ? [{ tool: "bash", args: { command: check } }] : [])]; return (j) => ((j.tools || []).some((t) => t.function?.name === "edit_file") ? s[k++] ?? "Fixed add in lib.js." : "Checked.") }
const run = (o) => runScenario("x", { task, args: ["--auto"], timeoutMs: 60000, ...o })
const write = (files) => ({ work }) => { for (const [f, s] of Object.entries(files)) fs.writeFileSync(path.join(work, f), s) }
const [covered, silent, unrelated, red, own, forbidden] = await Promise.all([
  run({ steps: model("node test.js") }),
  run({ steps: model() }),
  run({ steps: model("node other.test.js"), setup: write({ "test.js": "console.log('nothing here')\n", "other.test.js": "console.log('1 passed, 0 failed')\n", "package.json": '{"name":"x","scripts":{"test":"node other.test.js"}}' }) }),
  run({ steps: model(), setup: write({ "test.js": "const {add}=require('./lib.js');if(add(1,2)!==4){console.error('FAIL add');process.exit(1)}\n" }) }),
  run({ steps: model(), setup: write({ "test.js": "", "package.json": '{"name":"x","scripts":{"test":"node other.test.js"}}', "check.sh": "node -e \"if(require('./lib.js').add(1,2)!==3)process.exit(1)\" && echo checked\n" }), config: { agent: { check: "sh check.sh" } } }),
  run({ task: `${task}. Do not run any commands.`, steps: model() }),
])
const said = (r) => r.output.slice(-1500)
ok("a check that covers the change finishes the task", /COMPLETED/.test(covered.output) && !/WAITING/.test(covered.output) && covered.fixed, said(covered))
ok("…without a second round", covered.requests <= 8, covered.requests)
ok("nobody ran a test: Alfa runs `npm test` itself and finishes", /COMPLETED/.test(silent.output) && !/WAITING/.test(silent.output) && silent.fixed, said(silent))
ok("an unrelated passing check does not finish it", /WAITING/.test(unrelated.output) && !/COMPLETED\b/.test(said(unrelated)), said(unrelated))
ok("…Alfa asks one question, with the command that answers it", (unrelated.output.match(/One question:/g) ?? []).length === 1 && /nothing in it loads lib\.js|no test in it loads lib\.js/.test(unrelated.output) && /Shall I write one\? If yes: `alfa tasks --resume task-\S+ "write a test for lib\.js"`/.test(unrelated.output), said(unrelated))
ok("…and does not circle", unrelated.requests <= 14, unrelated.requests)
ok("a project check that fails is never a finish", !/• COMPLETED/.test(red.output), said(red))
ok("the check the person saved is run and is enough", /COMPLETED/.test(own.output) && !/WAITING/.test(own.output), said(own))
ok("\"do not run any commands\" is obeyed, and the question says so", /WAITING/.test(forbidden.output) && /you asked for no commands/.test(forbidden.output), said(forbidden))

console.log(`\n== finish-honestly suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
