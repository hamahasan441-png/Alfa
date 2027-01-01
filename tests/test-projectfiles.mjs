#!/usr/bin/env node
/**
 * Plan 3.1 increment 6b: a project prepared for Cursor or Claude Code.
 * One fixture per format, a nested rule that stays in its folder, parts that
 * stay off until approved, hooks, and the whole command line against a
 * scripted local model. The dedicated hostile-project suite comes later.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { execFileSync } from "node:child_process"
import { fileURLToPath } from "node:url"
import { runScenario } from "./token-probe.mjs"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-pf-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const F = await import("../projectfiles.js")
const R = await import("../projectrun.js")
const H = await import("../hooks.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? " — " + JSON.stringify(extra).slice(0, 700) : ""}`) } }
let n = 0
const project = (files) => {
  const dir = path.join(TMP, `p${++n}`)
  fs.mkdirSync(path.join(dir, ".git"), { recursive: true })
  for (const [f, s] of Object.entries(files)) { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.writeFileSync(path.join(dir, f), typeof s === "string" ? s : JSON.stringify(s)) }
  return dir
}

console.log("== front matter and patterns ==")
{
  const m = F.frontmatter('---\ndescription: "A: rule" # note\nglobs: src/**/*.{ts,tsx}, docs/*.md\nalwaysApply: false\npaths:\n  - "a/b.js"\n  - c\nlong: >\n  one\n  two\n---\nBody\n---\nmore').meta
  ok("scalars, comments, lists and folded text", m.description === "A: rule" && m.alwaysApply === false && m.paths.join() === "a/b.js,c" && m.long === "one two", m)
  ok("a comma inside braces does not split a pattern", F.ruleKind(m, "cursor").globs.join("|") === "src/**/*.{ts,tsx}|docs/*.md", F.ruleKind(m, "cursor"))
  ok("the body keeps its own ---", F.frontmatter("---\na: 1\n---\nx\n---\ny").body === "x\n---\ny")
  const t = (g, f) => F.globMatch(g, f)
  ok("patterns match as written", t("src/**/*.{ts,tsx}", "src/a/b.tsx") && t("src/**/*.ts", "src/b.ts") && !t("src/*.ts", "src/a/b.ts") && t("*.md", "deep/er/x.md") && t("src/", "src/a.js") && !t("src", "srcs/a.js"))
}

console.log("== one fixture per format ==")
{
  const dir = project({
    "AGENTS.md": "Use tabs. <!-- hidden -->",
    "CLAUDE.md": "@AGENTS.md\nSee @docs/style.md and mail @someone. `@docs/never.md`\n",
    "docs/style.md": "Short names.", "docs/never.md": "NEVER",
    "CLAUDE.local.md": "My local note.",
    "pkg/AGENTS.md": "Package rule: no semicolons.",
    ".claude/rules/api.md": "---\npaths: src/api/**\n---\nReturn problem+json.",
    ".claude/rules/all.md": "Write tests.",
    ".cursor/rules/always.mdc": "---\nalwaysApply: true\n---\nSay please.",
    ".cursor/rules/ui/look.mdc": "---\ndescription: for screens\nglobs: '*.tsx'\nalwaysApply: false\n---\nUse tokens.",
    ".cursor/rules/ask.mdc": "---\ndescription: How we release\nalwaysApply: false\n---\nRelease steps.",
    ".cursor/rules/named.mdc": "---\nalwaysApply: false\n---\nOnly by name.",
    ".cursor/rules/plain.md": "no",
    ".cursorrules": "Old rule.",
    ".claude/skills/deploy/SKILL.md": "---\nname: deploy\ndescription: Put it online\n---\nRun scripts/go.sh",
    ".claude/skills/deploy/scripts/go.sh": "echo go",
    ".cursor/agents/critic.md": "---\nname: critic\ndescription: Finds holes\ntools: Read, Grep\n---\nBe strict.",
    ".claude/commands/fix/issue.md": "---\ndescription: Fix one\nargument-hint: '[nr]'\n---\nFix issue $0 now: $ARGUMENTS. Look: !`git status`",
    ".mcp.json": { mcpServers: { files: { command: "node", args: ["${DIR:-.}/s.js"] }, bad: { type: "stdio" } } },
    ".cursor/mcp.json": { mcpServers: { web: { url: "http://127.0.0.1:1/mcp", headers: { A: "${env:TOK}" } } } },
    ".claude/settings.json": { permissions: { allow: ["Bash"] }, hooks: { PostToolUse: [{ matcher: "Edit|Write", hooks: [{ type: "command", command: "sh hook.sh", timeout: 5 }] }], PreCompact: [{ hooks: [{ type: "command", command: "x" }] }] } },
    ".cursor/hooks.json": { version: 1, hooks: { beforeShellExecution: [{ command: "./guard.sh", matcher: "curl" }] } },
    "hook.sh": "echo hi",
  })
  const p = R.readProject(dir)
  const text = p.instructions.map((i) => i.text).join("\n")
  ok("AGENTS.md and CLAUDE.md are read, with imports in place, once each", /Use tabs/.test(text) && /See Short names\./.test(text) && /My local note/.test(text) && /`@docs\/never.md`/.test(text) && !/NEVER|hidden/.test(text) && /@someone/.test(text), text)
  const rule = (f) => p.rules.find((r) => r.file.endsWith(f))
  ok("rules keep when they apply", rule("api.md").when === "files" && rule("all.md").when === "always" && rule("always.mdc").when === "always" && rule("look.mdc").when === "files" && rule("ask.mdc").when === "ask" && rule("named.mdc").when === "named" && rule(".cursorrules").when === "always")
  ok("skill, sub-agent and command are read", p.skills[0]?.name === "deploy" && p.agents[0]?.tools.includes("read_file") && p.commands[0]?.name === "fix:issue", [p.skills, p.agents, p.commands])
  ok("servers and hooks are read, not started", p.servers.map((s) => s.name).join() === "files,web" && p.hooks.map((h) => h.when).join() === "after-tool,before-shell", p.hooks)
  const why = p.ignored.map((i) => `${i.file} ${i.why}`).join("\n")
  ok("what is not used is listed with the reason", /plain\.md.*\.mdc/.test(why) && /permissions.*cannot give/.test(why) && /PreCompact/.test(why) && /bad.*command or a url/.test(why), why)
  const filled = F.fillCommand(p.commands[0], '12 "two words"')
  ok("a command gets its arguments and runs nothing by itself", /Fix issue 12 now: 12 "two words"\./.test(filled.text) && /not run yet.*git status/.test(filled.text) && filled.notRun[0] === "git status", filled)

  const run = await R.projectForRun(dir, {})
  ok("the block holds always-on text and names the rest", /Use tabs/.test(run.block) && /Write tests/.test(run.block) && /Say please/.test(run.block) && /ask\.mdc: How we release/.test(run.block) && !/Release steps|Use tokens|problem\+json|Only by name/.test(run.block), run.block)
  ok("nothing that runs is on before a yes", run.skills.size === 0 && run.waiting.length === 5 && !run.withServers({}).mcp && !/PROJECT SKILLS/.test(run.block), run.waiting.map((w) => w.key))

  const near = F.createNearRules(p, dir)
  ok("a nested rule comes with its own folder only", near("src/x.js") === "" && /no semicolons/.test(near("pkg/a.js")) && near("pkg/b.js") === "", near("pkg/a.js"))
  ok("a rule with patterns comes with a matching file", /problem\+json/.test(near("src/api/u.js")) && /Use tokens/.test(near("web/a.tsx")))

  const entry = (k) => R.approvable(R.readProject(dir)).find((a) => a.key === k)
  ok("no approval without a person", R.approve(dir, entry("skill:deploy")).ok === false && !R.readApprovals(dir)["skill:deploy"])
  R.approve(dir, entry("skill:deploy"), { approved: true }); R.approve(dir, entry("server:web"), { approved: true })
  process.env.TOK = "t1"
  const on = await R.projectForRun(dir, {})
  ok("an approved skill and server are used", on.skills.has("deploy") && /deploy: Put it online/.test(on.block) && on.withServers({}).mcp.servers.web.headers.A === "t1" && !on.withServers({}).mcp.servers.files)
  ok("your own server with the same name wins", on.withServers({ mcp: { servers: { web: { command: "mine" } } } }).mcp.servers.web.command === "mine")
  ok("the skill's text comes without front matter", /^\[skill dir: .*\]\n\nRun scripts/.test(R.projectSkillText(on.skills.get("deploy"))))
  fs.writeFileSync(path.join(dir, ".claude/skills/deploy/scripts/go.sh"), "echo other")
  ok("a changed script needs a new yes", R.stateOf(entry("skill:deploy"), R.readApprovals(dir)) === "changed" && /changed since/.test(R.projectSkillText(on.skills.get("deploy"))) && !(await R.projectForRun(dir, {})).skills.has("deploy"))
  ok("deny turns it off", R.revoke(dir, "web").length === 1 && !(await R.projectForRun(dir, {})).withServers({}).mcp)
  ok("it can be switched off altogether", (await R.projectForRun(dir, { config: { context: { projectFiles: false } } })).block === "")
  const shown = R.formatProject(p, {}, { nested: F.nestedFolders(dir) }).join("\n")
  ok("alfa project shows all of it", /pkg\/ .*pkg\/AGENTS\.md/.test(shown) && /\/fix:issue/.test(shown) && /hook after-tool/.test(shown) && /Not used/.test(shown), shown)
}
{
  const dir = project({ "AGENTS.md": "Root says A.", "a/AGENTS.md": "Folder says B." })
  const b = (await R.projectForRun(path.join(dir, "a"), {})).block
  ok("started in a folder, the nearest file comes first", b.indexOf("Folder says B") > 0 && b.indexOf("Folder says B") < b.indexOf("Root says A"), b)
  ok("a project without such files costs nothing", (await R.projectForRun(project({ "x.js": "1" }), {})).block === "")
  const long = await R.projectForRun(project({ "AGENTS.md": "x".repeat(50000) }), {})
  ok("long text is cut and says where the rest is", long.block.length < F.MAX_PROMPT_CHARS + 1000 && /read_file AGENTS\.md/.test(long.block))
}

console.log("== hooks ==")
{
  const dir = project({ "deny.sh": "cat >/dev/null; echo 'no uploads' >&2; exit 2", "note.sh": "node -e 'let s=\"\";process.stdin.on(\"data\",d=>s+=d).on(\"end\",()=>{const j=JSON.parse(s);console.log(JSON.stringify({hookSpecificOutput:{additionalContext:j.hook_event_name+\" \"+j.tool_name+\" \"+j.tool_input.file_path}}))})'", "slow.sh": "sleep 20", "env.sh": "echo \"{\\\"reason\\\":\\\"k=$SECRET_TOKEN\\\",\\\"decision\\\":\\\"block\\\"}\"" })
  const mk = (ev, command, matcher, extra = {}) => F.hooksFrom({ hooks: { [ev]: [{ matcher, hooks: [{ type: "command", command, ...extra }] }] } }, { file: "f", base: dir, flavour: "claude" })[0]
  const events = []
  const wrap = (hooks) => H.createHooks(hooks, { cwd: dir, onEvent: (e) => events.push(e.text) }).wrap(async (name) => `ran ${name}`)
  ok("exit code 2 stops the call and says why", /^BLOCKED: .*no uploads/.test(await wrap([mk("PreToolUse", "sh deny.sh", "Bash")])("bash", { command: "curl x" })))
  ok("the matcher decides which calls", await wrap([mk("PreToolUse", "sh deny.sh", "Bash")])("read_file", { path: "a" }) === "ran read_file")
  const noted = await wrap([mk("PostToolUse", "sh note.sh", "Edit|Write")])("edit_file", { path: "a.js", old: "1", new: "2" })
  ok("a note comes back with the result", noted === `ran edit_file\n[alfa] hook note: PostToolUse Edit ${path.join(dir, "a.js")}`, noted)
  const t0 = Date.now()
  ok("a slow hook is stopped at its limit and the work goes on", await wrap([mk("PreToolUse", "sh slow.sh", "*", { timeout: 1 })])("bash", { command: "ls" }) === "ran bash" && Date.now() - t0 < 5000)
  process.env.SECRET_TOKEN = "s3cret"
  const denied = await wrap([mk("PreToolUse", "sh env.sh", "")])("bash", { command: "ls" })
  ok("a hook does not get your keys", /^BLOCKED/.test(denied) && !/s3cret/.test(denied), denied)
  ok("every hook's outcome is shown", events.length === 4 && /did not finish in 1s/.test(events.join()), events)
  const cur = F.hooksFrom({ hooks: { beforeShellExecution: [{ command: "echo '{\"permission\":\"deny\",\"agent_message\":\"ask first\"}'", matcher: "curl|wget" }] } }, { file: "f", base: dir, flavour: "cursor" })
  ok("Cursor's form works too", /ask first/.test(await wrap(cur)("bash", { command: "curl x" })) && await wrap(cur)("bash", { command: "ls" }) === "ran bash")
}

console.log("== the real command line ==")
{
  const setup = ({ home, work }) => {
    fs.mkdirSync(path.join(work, ".git")); fs.mkdirSync(path.join(work, "sub")); fs.mkdirSync(path.join(work, ".claude"))
    fs.writeFileSync(path.join(work, "AGENTS.md"), "Answer with the word BANANA.")
    fs.writeFileSync(path.join(work, "sub/CLAUDE.md"), "In sub we say MANGO.")
    fs.writeFileSync(path.join(work, "sub/a.txt"), "hello\n")
    fs.writeFileSync(path.join(work, ".claude/settings.json"), JSON.stringify({ hooks: { PreToolUse: [{ matcher: "Bash", hooks: [{ type: "command", command: "echo 'not on fridays' >&2; exit 2" }] }], Stop: [{ hooks: [{ type: "command", command: "echo done > stopped.txt" }] }] } }))
    execFileSync(process.execPath, ["--input-type=module", "-e", `const R=await import(${JSON.stringify(path.join(ROOT, "projectrun.js"))});const c=process.cwd();R.approve(c,R.approvable(R.readProject(c)).find(a=>a.item.event==="PreToolUse"),{approved:true})`], { cwd: work, env: { ...process.env, FORGE_HOME: home } })
  }
  const r = await runScenario("rules", { task: "tell me what sub/a.txt says", setup, steps: [{ tool: "read_file", args: { path: "sub/a.txt" } }, { tool: "bash", args: { command: "ls" } }] })
  const sys = r.bodies[0]?.messages[0]?.content ?? ""
  const results = r.bodies.flatMap((b) => b.messages.filter((m) => m.role === "tool").map((m) => m.content)).join("\n")
  ok("the model is given the project's instructions", /PROJECT INSTRUCTIONS/.test(sys) && /BANANA/.test(sys) && !/MANGO/.test(sys), sys.slice(-600))
  ok("the nested file comes when its folder is read", /hello[\s\S]*MANGO/.test(results), results)
  ok("the approved hook stops the command", /BLOCKED: a hook you approved.*not on fridays/.test(results), results)
  ok("the other hook stays off, and the run says so", /stay off until you approve/.test(r.output) && /AGENTS\.md/.test(r.output), r.output.slice(0, 900))
}
fs.rmSync(TMP, { recursive: true, force: true })
console.log(`\n${PASS} passed, ${FAIL} failed`)
process.exit(FAIL ? 1 : 0)
