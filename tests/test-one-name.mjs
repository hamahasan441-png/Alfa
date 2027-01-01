#!/usr/bin/env node
/**
 * One name: Alfa (plan 3.1, increment 2b).
 *
 *   1. Nothing a person reads says "forge" — every string the shipped program
 *      can print is scanned, and what stays is listed here with its reason.
 *   2. ALFA_* is read first, FORGE_* still works, a difference is told.
 *   3. `alfa` is the command; `forge` does the same and never adds a word to
 *      JSON or to a pipe.
 *   4. Data kept under the old name opens with nothing lost, a copy that was
 *      cut short is finished, and a copy that cannot be made loses nothing.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawn, spawnSync } from "node:child_process"
import { fileURLToPath } from "node:url"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => {
  if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? "  — " + String(extra).slice(0, 900) : ""}`) }
}
const eq = (name, got, want) => ok(name, JSON.stringify(got) === JSON.stringify(want), `got ${JSON.stringify(got)}, want ${JSON.stringify(want)}`)
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-name-"))
const pkg = JSON.parse(fs.readFileSync(path.join(ROOT, "package.json"), "utf8"))

/** Every string and template piece of these files: [{ f, line, text }]. */
function literals(files) {
  const script = `
    const fs=require("fs"),path=require("path")
    const {parse}=require("internal/deps/acorn/acorn/dist/acorn"),walk=require("internal/deps/acorn/acorn-walk/dist/walk")
    const out=[]
    for(const f of JSON.parse(process.argv[1])){const src=fs.readFileSync(path.join(${JSON.stringify(ROOT)},f),"utf8")
      walk.full(parse(src,{ecmaVersion:"latest",sourceType:"module",allowHashBang:true,locations:true}),n=>{
        if(n.type==="Literal"&&typeof n.value==="string")out.push({f,line:n.loc.start.line,text:n.value})
        else if(n.type==="TemplateElement")out.push({f,line:n.loc.start.line,text:n.value.cooked??n.value.raw})
        else if(n.type==="MemberExpression"&&n.property.type==="Identifier"&&/^(FORGE|ALFA)_[A-Z]/.test(n.property.name))out.push({f,line:n.loc.start.line,env:n.property.name})})}
    process.stdout.write(JSON.stringify(out))`
  const r = spawnSync(process.execPath, ["--expose-internals", "-e", script, JSON.stringify(files)], { encoding: "utf8", maxBuffer: 1 << 28 })
  if (r.status !== 0) throw new Error(r.stderr.slice(-600))
  return JSON.parse(r.stdout)
}

// ---- what may still say "forge", and why --------------------------------------

/** Graders and the builder: their cases name files, prompts and folders of the past. */
const NOT_SCANNED = /^(?:benchsuite|bench|evalbench|alpha-benchmark|agent-benchmark|intelligence-benchmark|perfbench|tbench)\.js$/
const KEPT = [
  // files and folders that exist under that name
  [/^(?:\.\/)?(?:forge|forge-boot|skillforge)\.js$/, "the program's own file names"],
  [/^\.forge(?:\/.*|-redteam-scope\.json)?$/, "a project's state folder: renaming it would orphan people's checkpoints"],
  [/^forge\.config\.json$/, "the project settings under their older name, still read"],
  [/^forge-agent-cli$/, "the npm package (the owner picks the new one)"],
  // identifiers in stored data: changing one would orphan the data
  [/^forge[.-][\w-]+\/\d+$|^ver-forge-syntax-$|^forge-(?:v80|createwise|knowwise|generateGapTest|generateSkillTests)$|^target-is-forge-runtime$|^forge_state_mutation$/, "ids in stored records"],
  [/^forge-(?:review|test|debug|refactor|security|docs|git|api|sql|frontend|devops)$/, "older names of the bundled playbooks, still understood"],
  // names between Alfa's own processes and pages
  [/^(?:x-forge-token|data-forge-ref|__FORGE_\w+__|\$FORGE_NS_\w+|FORGE_NS_\w+|createForgeCore|origin\.forge|forge_harbor\.agent:ForgeAgent|forge-intelligence-integration)$/, "names between Alfa's own parts"],
  // throw-away files and folders
  [/^\.?forge-(?:[\w]+-)*$|^doctor@forge\.local$|^forge-doctor$/, "temporary files"],
  [/^forg(?:et|er)\w*[.,:;]?$|^forging$/i, "other words"],
]
/** Ordinary English, and the record field that says who wrote an old session. */
const PHRASE = (b) => /cannot forge or erase/.test(b) || /^uistate\.js:\d+ "FORGE" in "FORGE"$/.test(b)
const allowed = (word) => KEPT.some(([re]) => re.test(word))

console.log("== nothing a person reads says forge ==")
const files = pkg.files.filter((f) => /^[^/]+\.js$/.test(f))
const all = literals(files)
{
  const bad = []
  for (const { f, line, text } of all) {
    if (!text || NOT_SCANNED.test(f) || /^FORGE_\w*$/.test(text)) continue // a whole FORGE_X string is a key in code; text that explains one says ALFA_X
    for (const m of text.matchAll(/[\w.@$/<!:-]*forge[\w./@:-]*/gi)) if (!allowed(m[0].replace(/[.:]$/, "")) && !allowed(m[0])) bad.push(`${f}:${line} "${m[0]}" in "${text.slice(Math.max(0, m.index - 30), m.index + 40).replace(/\s+/g, " ")}"`)
  }
  // the three places that say the old name on purpose
  const said = bad.filter((b) => !PHRASE(b) && !/^(?:alfa\.js|memory\.js|datadir\.js|gitship\.js|forge\.js)/.test(b))
  eq("no shipped string outside the allow list", said, [])
  const rest = bad.filter((b) => !PHRASE(b) && !said.includes(b))
  ok("…and the exceptions are the known ones: the alias note, the move of the old data, a memory marker, an old trailer, a clash of two names", rest.length <= 9 && rest.every((b) => /^alfa\.js:\d+ "(?:forge|forge:)"|^memory\.js:\d+ "(?:<!-- )?forge:"|^datadir\.js:\d+ "(?:FORGE_|forge)"|^gitship\.js:\d+ "Forge-?"|^forge\.js:\d+ "FORGE_"/.test(b)), rest.join("\n"))
}
{
  const run = (...a) => spawnSync(process.execPath, [path.join(ROOT, "alfa.js"), ...a], { encoding: "utf8", cwd: TMP, env: { PATH: process.env.PATH, HOME: TMP, FORGE_HOME: path.join(TMP, "h"), NO_COLOR: "1" } })
  const help = run("--help").stdout
  ok("--help speaks of alfa", /\balfa agent\b/.test(help) && !/\bforge\b/i.test(help.replace(/forge\.js|forge\.config\.json|\.forge\b|forge-agent-cli/g, "")), help.split("\n").filter((l) => /forge/i.test(l)).join("\n"))
  ok("--version says Alfa", /^Alfa v\d/.test(run("--version").stdout))
  const names = fs.readdirSync(path.join(ROOT, "skills")).filter((n) => /forge/i.test(n))
  eq("no bundled skill carries the old name", names, [])
  eq("package.json offers both commands", pkg.bin, { alfa: "./alfa.js", forge: "./forge-boot.js" })
  ok("…and ships both files", pkg.files.includes("alfa.js") && pkg.files.includes("forge-boot.js"))
  const installer = fs.readFileSync(path.join(ROOT, "install.sh"), "utf8")
  ok("the installer speaks of alfa", !/\bforge\b/.test(installer))
}

console.log("== the variables ==")
const D = await import("../datadir.js")
{
  const env = { ALFA_HOME: "/new", FORGE_HOME: "/old", ALFA_THINKING: "high", ALFA_SHELL: " ", FORGE_SHELL: "/bin/sh", ALFA_SOMETHING: "x", OTHER: "1" }
  const r = D.adoptEnvNames(env)
  eq("ALFA_* is read first, an empty one is as good as none, unknown names are left alone", env, { FORGE_HOME: "/new", FORGE_SHELL: "/bin/sh", ALFA_SOMETHING: "x", OTHER: "1", FORGE_THINKING: "high" })
  eq("…and two different values are reported", r, { from: ["HOME", "THINKING"], differ: ["HOME"] })
  // every variable the program reads is one of the two kinds
  const INTERNAL = /^(?:BOUND_\w+|LAUNCH_CWD|SOURCE_LOCK|SUPERVISED|SUPERVISOR_TASK_FILE|RESTART_COUNT|WORKTREE_CHILD|CHECK_RAN|TRIES_CHILD|QUEUE_CLAIM|NS_\w*|SUITE_\w+|TEST_\w+|BENCH_\w*|EVAL_\w*|V\d+_\w+|MCP_CONFIG_REJECTED|SELF_TASK|REPO|BOOT|PROGRAM\w*|STATE)$/
  const read = new Set()
  for (const x of all) { const n = x.env ?? (/^(?:FORGE|ALFA)_[A-Z][A-Z0-9_]*$/.test(x.text ?? "") ? x.text : null); if (n && !NOT_SCANNED.test(x.f)) read.add(n.replace(/^(?:FORGE|ALFA)_/, "")) }
  eq("every variable in the code is known by both names, or is Alfa's own", [...read].filter((n) => !D.ENV_NAMES.has(n) && !INTERNAL.test(n)).sort(), [])
  // names told to a person are names that work
  const told = new Set()
  for (const x of all) if (!NOT_SCANNED.test(x.f)) for (const m of (x.text ?? "").matchAll(/\bALFA_([A-Z][A-Z0-9_]*[A-Z0-9])\b/g)) told.add(m[1])
  eq("every ALFA_* a message names is one that is read", [...told].filter((n) => !D.ENV_NAMES.has(n) && !INTERNAL.test(n)).sort(), [])
}

/** A fresh install of the shipped files. */
function install(name) {
  const dir = path.join(TMP, name)
  fs.mkdirSync(dir, { recursive: true })
  for (const f of ["package.json", ...pkg.files]) { const src = path.join(ROOT, f); try { if (fs.statSync(src).isFile()) { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.copyFileSync(src, path.join(dir, f)) } } catch { /* folders are not needed here */ } }
  return dir
}
const sh = (dir, home, args, { bin = "alfa.js", env = {} } = {}) => spawnSync(process.execPath, [path.join(dir, bin), ...args], { encoding: "utf8", cwd: TMP, env: { PATH: process.env.PATH, HOME: home, NO_COLOR: "1", ...env }, timeout: 60000 })
/** What an install under the old name left behind. */
function oldHome(name) {
  const home = path.join(TMP, name), old = path.join(home, ".forge")
  const w = (rel, body) => { const p = path.join(old, rel); fs.mkdirSync(path.dirname(p), { recursive: true }); fs.writeFileSync(p, body) }
  w("config.json", JSON.stringify({ activeProvider: "openai", providers: { openai: { apiKey: "sk-old-key-abcdefgh", model: "old-model" } } }))
  w("memory.md", "- tabs, not spaces\n")
  w("sessions/s1.json", JSON.stringify({ id: "s1", messages: [{ role: "user", content: "hello" }] }))
  w("projects/p1/notes.md", "project note\n")
  w("tools/mine.mjs", "export default 1\n")
  w("runtime/x/big.js", "cache")
  return { home, old }
}
const tree = (dir) => { const out = {}; const walk = (d, r) => { for (const e of fs.readdirSync(d, { withFileTypes: true })) { const rel = r ? `${r}/${e.name}` : e.name; e.isDirectory() ? walk(path.join(d, e.name), rel) : (out[rel] = fs.readFileSync(path.join(d, e.name), "utf8")) } }; walk(dir, ""); return out }
const A = install("app")
const DATA = path.join(A, "data")
const fresh = () => fs.rmSync(DATA, { recursive: true, force: true })

console.log("== the older command and the older variables still work ==")
{
  const home = path.join(TMP, "plain"); fs.mkdirSync(home)
  const a = sh(A, home, ["data", "status", "--json"]), f = sh(A, home, ["data", "status", "--json"], { bin: "forge-boot.js" })
  eq("`forge` and `alfa` print the same JSON", JSON.parse(f.stdout), JSON.parse(a.stdout))
  eq("…and `forge` adds nothing, on either stream", [f.stderr, a.stderr], ["", ""])
  const v = sh(A, home, ["--version"], { bin: "forge-boot.js" })
  ok("piped text has no note either", /^Alfa v[\d.]+/.test(v.stdout) && v.stdout.trim().split("\n").length === 1 && v.stderr === "", v.stdout + v.stderr)
  const H = path.join(TMP, "chosen")
  for (const name of ["FORGE_HOME", "ALFA_HOME"]) eq(`${name} chooses the data folder, and is the one named`, (({ root, via }) => [root, via])(JSON.parse(sh(A, home, ["data", "status", "--json"], { env: { [name]: H } }).stdout)), [H, name])
  const both = sh(A, home, ["doctor"], { env: { ALFA_HOME: H, FORGE_HOME: path.join(TMP, "other") } })
  ok("doctor says which of two different values is used", /ALFA_HOME and FORGE_HOME are both set and differ — ALFA_HOME is used/.test(both.stdout), both.stdout.slice(0, 300))
  ok("…and nothing was created in the other one", !fs.existsSync(path.join(TMP, "other")))
  const proj = path.join(TMP, "proj"); fs.mkdirSync(path.join(proj, ".forge"), { recursive: true })
  const cfg = (...a) => spawnSync(process.execPath, [path.join(A, "alfa.js"), "config", "get", "agent.maxSteps"], { encoding: "utf8", cwd: proj, env: { PATH: process.env.PATH, HOME: home, NO_COLOR: "1" } }).stdout.trim()
  fs.writeFileSync(path.join(proj, "forge.config.json"), JSON.stringify({ agent: { maxSteps: 17 } }))
  eq("a project's forge.config.json is still read", cfg(), "17")
  fs.writeFileSync(path.join(proj, "alfa.config.json"), JSON.stringify({ agent: { maxSteps: 23 } }))
  eq("…and alfa.config.json comes first", cfg(), "23")
}

console.log("== data from before the name ==")
{
  fresh()
  const { home, old } = oldHome("h1"), before = tree(old)
  const r = sh(A, home, ["config", "get", "providers.openai.model"])
  eq("the first start finds the old settings", r.stdout.trim(), "old-model")
  eq("…says nothing about it in a pipe", r.stderr, "")
  const now = tree(DATA)
  eq("memory, chats, projects and tools came along, byte for byte", ["memory.md", "sessions/s1.json", "projects/p1/notes.md", "tools/mine.mjs"].map((f) => now[f] === before[f]), [true, true, true, true])
  ok("caches did not", !now["runtime/x/big.js"])
  ok("the key is in the keys file, not in the settings", !now["config.json"].includes("sk-old") && JSON.parse(fs.readFileSync(path.join(home, ".config", "alfa", "keys.json"), "utf8")).keys["providers.openai.apiKey"] === "sk-old-key-abcdefgh")
  eq("the old folder is exactly as it was", tree(old), before)
  const st = JSON.parse(sh(A, home, ["data", "status", "--json"]).stdout)
  eq("`alfa data` says where it came from", st.moved?.from, old)
  // used since: new data wins, and the old copy does not come back
  sh(A, home, ["config", "set", "providers.openai.model", "new-model"])
  fs.rmSync(path.join(DATA, "sessions", "s1.json"))
  eq("later starts keep what was changed", sh(A, home, ["config", "get", "providers.openai.model"]).stdout.trim(), "new-model")
  ok("…and do not bring back a chat that was deleted", !fs.existsSync(path.join(DATA, "sessions", "s1.json")))
  const rm = sh(A, home, ["data", "migrate", "--remove-old"])
  ok("--remove-old removes it, because every file was copied and checked", rm.status === 0 && !fs.existsSync(old), rm.stdout + rm.stderr)
  eq("…and the newer settings stayed", sh(A, home, ["config", "get", "providers.openai.model"]).stdout.trim(), "new-model")
}
{
  // cut off in the middle, in the worst way: half a file, and the marker of a process that is gone
  fresh()
  const { home, old } = oldHome("h2")
  fs.mkdirSync(DATA, { recursive: true })
  const gone = spawnSync(process.execPath, ["-e", "process.stdout.write(String(process.pid))"], { encoding: "utf8" }).stdout
  fs.writeFileSync(path.join(DATA, D.MOVED_FILE), JSON.stringify({ state: "copying", from: old, at: new Date().toISOString(), pid: Number(gone) }))
  fs.writeFileSync(path.join(DATA, "memory.md"), "- ta")
  const r = sh(A, home, ["config", "get", "providers.openai.model"])
  eq("a copy that was cut short is finished on the next start", [r.stdout.trim(), fs.readFileSync(path.join(DATA, "memory.md"), "utf8"), D.readMoved(DATA).state], ["old-model", "- tabs, not spaces\n", "done"])
}
{
  // killed for real, at different moments, until a start gets through
  fresh()
  const { home, old } = oldHome("h3")
  for (let i = 0; i < 60; i++) fs.writeFileSync(path.join(old, "sessions", `many-${i}.json`), JSON.stringify({ id: i, body: "x".repeat(40000) }))
  for (const ms of [70, 90, 110, 130, 150]) await new Promise((res) => { const c = spawn(process.execPath, [path.join(A, "alfa.js"), "config", "get", "x"], { cwd: TMP, env: { PATH: process.env.PATH, HOME: home }, stdio: "ignore" }); const t = setTimeout(() => c.kill("SIGKILL"), ms); c.on("exit", () => { clearTimeout(t); res() }) })
  const r = sh(A, home, ["config", "get", "providers.openai.model"])
  const a = tree(old), b = tree(DATA)
  eq("killed five times, then started: nothing is missing and nothing is half", [r.stdout.trim(), Object.keys(a).filter((f) => !f.startsWith("runtime/") && f !== "config.json" && a[f] !== b[f])], ["old-model", []])
}
{
  // two at once: one copies, the other waits
  fresh()
  const { home } = oldHome("h4")
  const go = () => new Promise((res) => { let o = ""; const c = spawn(process.execPath, [path.join(A, "alfa.js"), "config", "get", "providers.openai.model"], { cwd: TMP, env: { PATH: process.env.PATH, HOME: home, NO_COLOR: "1" } }); c.stdout.on("data", (d) => { o += d }); c.stderr.on("data", (d) => { o += d }); c.on("close", () => res(o.trim())) })
  eq("several starts at the same moment all see the same data", await Promise.all([go(), go(), go()]), ["old-model", "old-model", "old-model"])
}
{
  // cannot be copied: work goes on in the old folder
  const M = await import("../datamigrate.js")
  const { home, old } = oldHome("h5")
  const blocked = path.join(TMP, "a-file"); fs.writeFileSync(blocked, "x")
  const r = M.openOldData({ env: { HOME: home }, to: path.join(blocked, "data") })
  ok("when the copy cannot be made, the old folder is used and the reason is given", r.use === old && !r.moved && r.why, JSON.stringify(r))
  eq("nothing happens when the place was chosen", M.openOldData({ env: { HOME: home, FORGE_HOME: "/x" } }).from, null)
  // a data folder already in use is never overwritten
  const used = path.join(TMP, "used"); fs.mkdirSync(used); fs.writeFileSync(path.join(used, "memory.md"), "mine\n")
  eq("a folder that is already in use is left alone", [M.openOldData({ env: { HOME: home }, to: used, keysFile: null }).moved, tree(used)], [false, { "memory.md": "mine\n" }])
}
{
  // the keys alone: an install that kept its data in its folder already
  fresh()
  const home = path.join(TMP, "h6"); fs.mkdirSync(path.join(home, ".config", "forge"), { recursive: true })
  fs.writeFileSync(path.join(home, ".config", "forge", "keys.json"), D.keysFileBody({ "providers.openai.apiKey": "sk-kept-key-1234567" }))
  const r = sh(A, home, ["config", "get", "providers.openai.apiKey"])
  ok("keys saved under the old name are found", /sk-kep.*4567/.test(r.stdout), r.stdout + r.stderr)
  eq("…and copied to the new place, private", (fs.statSync(path.join(home, ".config", "alfa", "keys.json")).mode & 0o777).toString(8), "600")
  ok("…with the old file left where it was", fs.existsSync(path.join(home, ".config", "forge", "keys.json")))
}
{
  const { loadSkill } = await import("../skills.js")
  eq("a playbook asked for by its old name is found", loadSkill(path.join(ROOT, "skills"), "forge-review"), loadSkill(path.join(ROOT, "skills"), "alfa-review"))
  ok("…and an unknown one is still unknown", loadSkill(path.join(ROOT, "skills"), "forge-nothing") === null)
}

fs.rmSync(TMP, { recursive: true, force: true })
console.log(`\n== one-name suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
