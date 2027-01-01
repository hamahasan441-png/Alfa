#!/usr/bin/env node
/** Plan 3.1 increments 6 and 6b: bundles — look, install on a yes, remove whole. */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawnSync } from "node:child_process"
import { fileURLToPath } from "node:url"
import { makeStoreZip } from "../zipingest.js"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-bu-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const B = await import("../bundle.js")
const R = await import("../projectrun.js")
let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? " — " + JSON.stringify(extra).slice(0, 700) : ""}`) } }
const tree = (name, files) => { const d = path.join(TMP, name); for (const [f, s] of Object.entries(files)) { fs.mkdirSync(path.dirname(path.join(d, f)), { recursive: true }); fs.writeFileSync(path.join(d, f), typeof s === "string" ? s : JSON.stringify(s)) } return d }
const cwd = tree("project", { ".git/x": "", "a.js": "1" })
const PLUGIN = (version = "1.2.0", cmd = "sh ${CLAUDE_PLUGIN_ROOT}/h.sh") => ({
  ".claude-plugin/plugin.json": { name: "Web Kit", version, description: "For web pages" },
  "skills/page/SKILL.md": "---\nname: page\ndescription: Make a page\n---\nMake it.",
  "agents/looker.md": "---\nname: looker\ndescription: Looks\n---\nLook.",
  "commands/new.md": "Make a page about $ARGUMENTS",
  "hooks/hooks.json": { hooks: { PostToolUse: [{ matcher: "Write", hooks: [{ type: "command", command: cmd }] }] } },
  "h.sh": "echo touched > ran.txt",
  ".mcp.json": { mcpServers: { kit: { command: "node", args: ["${CLAUDE_PLUGIN_ROOT}/s.js"] } } },
  ".git/config": "secret", "node_modules/x/i.js": "1",
})

console.log("== what it is ==")
{
  ok("a plugin", B.detectKind(tree("k1", PLUGIN())) === "bundle")
  ok("a skill", B.detectKind(tree("k2", { "SKILL.md": "---\nname: s\n---\nx" })) === "skill")
  ok("an MCP server", B.detectKind(tree("k3", { "package.json": { name: "@me/mcp-x", version: "2.0.0", bin: "x.js", dependencies: { "@modelcontextprotocol/sdk": "1" } } })) === "server")
  ok("a project with rules", B.detectKind(tree("k4", { "AGENTS.md": "x" })) === "project")
  ok("nothing known", B.detectKind(tree("k5", { "a.txt": "x" })) === "unknown")
}

console.log("== install, use, update, remove ==")
{
  const seen = await B.lookAt(path.join(TMP, "k1"), { cwd })
  ok("looking installs nothing", seen.ok && seen.bundle.name === "web-kit" && B.listBundles().length === 0 && /off until you approve it/.test(B.formatBundle(seen).join("\n")))
  ok("no yes, no install", !B.installBundle(seen).ok && !B.hasBundles())
  const r = B.installBundle(seen, { approved: true })
  ok("installed without .git and installed packages", r.ok && !fs.existsSync(path.join(r.entry.dir, ".git")) && !fs.existsSync(path.join(r.entry.dir, "node_modules")), r)
  let run = await R.projectForRun(cwd, {})
  ok("its text parts are available by name", run.skills.has("web-kit:page") && run.roles.has("web-kit:looker") && run.commands.has("web-kit:new") && /web-kit:page: Make a page/.test(run.block), run.block)
  ok("its server and hook wait for a yes", run.waiting.length === 2 && !run.withServers({}).mcp)
  for (const a of run.waiting) R.approve(cwd, a, { approved: true })
  run = await R.projectForRun(cwd, {})
  const s = run.withServers({}).mcp?.servers["web-kit-kit"]
  ok("approved, the server points into the bundle", s?.args[0] === path.join(r.entry.dir, "s.js"), s)
  await run.wrap(async () => "ok")("write_file", { path: "b.js", content: "2" })
  ok("approved, the hook runs in the project", fs.existsSync(path.join(cwd, "ran.txt")))
  fs.rmSync(path.join(TMP, "k1"), { recursive: true })
  const up = B.installBundle(await B.lookAt(tree("k1", PLUGIN("1.3.0", "echo other")), { cwd }), { approved: true })
  run = await R.projectForRun(cwd, {})
  ok("an update replaces it, and a changed hook asks again", up.replaced === "1.2.0" && B.listBundles().length === 1 && !fs.existsSync(r.entry.dir) && run.waiting.length === 1 && run.waiting[0].kind === "hook", run.waiting.map((w) => w.key))
  ok("remove", B.removeBundle("web-kit").ok && !fs.existsSync(path.join(B.BUNDLES_DIR, "web-kit")))
  run = await R.projectForRun(cwd, {})
  ok("nothing of it stays active", run.skills.size === 0 && run.roles.size === 0 && run.commands.size === 0 && !run.withServers({}).mcp && !run.waiting && Object.keys(R.readApprovals(cwd)).length === 0, run)
}
{
  const zip = path.join(TMP, "my-skill.zip")
  fs.writeFileSync(zip, makeStoreZip({ "my-skill/SKILL.md": "---\nname: my-skill\ndescription: Zipped\n---\nDo.", "my-skill/scripts/a.sh": "echo" }))
  const seen = await B.lookAt(zip, { cwd })
  ok("a zip with one folder is opened", seen.ok && seen.kind === "skill" && seen.bundle.name === "my-skill", seen)
  B.installBundle(seen, { approved: true })
  ok("a single skill keeps its own name", (await R.projectForRun(cwd, {})).skills.has("my-skill"))
  const srv = await B.lookAt(path.join(TMP, "k3"), { cwd })
  B.installBundle(srv, { approved: true })
  const w = (await R.projectForRun(cwd, {})).waiting
  ok("a server's source becomes a server that is off", w.length === 1 && w[0].shows === "npx -y @me/mcp-x@2.0.0", w.map((x) => x.shows))
  const rules = await B.lookAt(tree("k6", { "AGENTS.md": "theirs", ".cursor/rules/a.mdc": "x" }), { cwd })
  fs.writeFileSync(path.join(cwd, "AGENTS.md"), "mine")
  const c = B.copyRules(rules, cwd, { approved: true })
  ok("rules are copied beside yours, never over them", c.copied.join() === ".cursor/rules/a.mdc" && c.kept.join() === "AGENTS.md" && fs.readFileSync(path.join(cwd, "AGENTS.md"), "utf8") === "mine", c)
}

console.log("== the real command line ==")
{
  const alfa = (...a) => spawnSync(process.execPath, [path.join(ROOT, "forge.js"), ...a], { cwd, encoding: "utf8", env: { ...process.env, NO_COLOR: "1" }, input: "", timeout: 30000 })
  const add = alfa("add", path.join(TMP, "k1"))
  ok("alfa add shows it and, without a person, installs nothing", /skill page/.test(add.stdout) && /nothing was installed/.test(add.stdout) && !B.listBundles().some((b) => b.name === "web-kit"), add.stdout + add.stderr)
  ok("alfa bundles and remove", /my-skill/.test(alfa("bundles").stdout) && alfa("remove", "my-skill").status === 0 && !/my-skill/.test(alfa("bundles").stdout) && alfa("remove", "nope").status === 1)
  const p = JSON.parse(alfa("project", "--json").stdout)
  ok("alfa project --json", p.instructions.includes("AGENTS.md") && p.needApproval[0].state === "off", p)
  ok("no approval without a terminal", alfa("project", "allow").status === 1)
  ok("alfa work and alfa changes", alfa("work").status === 0 && alfa("changes").status === 0)
}
fs.rmSync(TMP, { recursive: true, force: true })
console.log(`\n${PASS} passed, ${FAIL} failed`)
process.exit(FAIL ? 1 : 0)
