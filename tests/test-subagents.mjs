#!/usr/bin/env node
/**
 * Plan 3.1 increment 6b: sub-agents in the background, one list of work, and
 * keeping or dropping single blocks of a change.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawn, spawnSync } from "node:child_process"
import { fileURLToPath } from "node:url"
import { runScenario, scriptedModel } from "./token-probe.mjs"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-sub-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const S = await import("../subagents.js")
const C = await import("../changes.js")
const { snapshotBefore } = await import("../checkpoint.js")
const { listWork, formatWork } = await import("../worklist.js")
const { openRun } = await import("../runlog.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? " — " + (typeof extra === "string" ? extra : JSON.stringify(extra)).slice(0, 900) : ""}`) } }
const wait = (ms) => new Promise((r) => setTimeout(r, ms))
const cwd = path.join(TMP, "work"); fs.mkdirSync(path.join(cwd, ".git"), { recursive: true })

console.log("== in the background ==")
{
  let heard = []
  const worker = ({ signal, inbox }) => new Promise((res, rej) => {
    signal.addEventListener("abort", () => { const e = new Error("x"); e.name = "AbortError"; rej(e) })
    const t = setInterval(() => { heard.push(...inbox()); if (heard.includes("finish")) { clearInterval(t); res("all read") } }, 10)
  })
  const changes = []
  const off = S.onSubChange((x) => changes.push(`${x.id} ${x.state}`))
  const a = S.startSub({ role: "researcher", task: "look around", run: worker, cwd })
  const b = S.startSub({ role: "tester", task: "second", run: worker, cwd })
  ok("start returns at once", a.ok && S.getSub(a.id).state === "running")
  ok("only so many at a time", /already running/.test(S.startSub({ role: "x", task: "third", run: worker, cwd }).error))
  ok("stop ends one and leaves the other", (await S.stopSub(b.id)).state === "stopped" && S.getSub(a.id).state === "running")
  S.messageSub(a.id, "finish")
  await S.waitSubs([a.id], { timeoutMs: 2000 })
  ok("a message reaches it while it works", S.getSub(a.id).report === "all read", heard)
  ok("finishing is told", changes.includes(`${a.id} done`) && changes.includes(`${b.id} stopped`), changes)
  const reports = S.takeReports({ cwd })
  ok("each report is handed over once", reports.length === 2 && /FINISHED/.test(reports[0]) && S.takeReports({ cwd }).length === 0, reports)
  ok("a finished one takes no more messages", !S.messageSub(a.id, "x").ok)
  const c = S.startSub({ role: "r", task: "breaks", cwd, run: async () => { throw new Error("no model") } })
  await S.waitSubs([c.id], { timeoutMs: 1000 })
  ok("a failure is a failure", S.getSub(c.id).state === "failed" && /no model/.test(S.takeReports({ cwd })[0]))
  off()
}

console.log("== one list of work ==")
{
  const live = S.startSub({ role: "r", task: "still going", cwd, run: ({ signal }) => new Promise((r) => signal.addEventListener("abort", r)) })
  const run = openRun({ runId: "RUN-t1", task: "fix the header", cwd }); run.end?.("completed"); 
  const items = await listWork(cwd)
  ok("running first, then finished", items[0].state === "running" && items[0].title.includes("still going") && items.some((i) => i.kind === "run" && i.title === "fix the header"), items)
  ok("it reads well", /Running \(\d\)/.test(formatWork(items).join("\n")) && /breaks/.test(formatWork(items).join("\n")), formatWork(items).join("\n"))
  ok("an empty project says so", /nothing is running/.test(formatWork(await listWork(path.join(TMP, "other")))[0]))
  await S.stopSub(live.id)
}

console.log("== keep or drop single blocks ==")
{
  const f = path.join(cwd, "a.txt")
  const before = "1\r\n2\r\n3\r\n4\r\n5\r\n6\r\n7", after = "1\r\nTWO\r\n3\r\n4\r\n5\r\n6\r\n7\r\n8"
  fs.writeFileSync(f, before)
  snapshotBefore([f], cwd, [], "RUN-c1")
  fs.writeFileSync(f, "1\r\nhalf way\r\n3\r\n4\r\n5\r\n6\r\n7")
  await wait(5)
  snapshotBefore([f], cwd, [path.join(cwd, "new.txt")], "RUN-c1")
  fs.writeFileSync(f, after); fs.writeFileSync(path.join(cwd, "new.txt"), "made\n")
  const c = C.runChanges(cwd)
  const a = c.files.find((x) => x.rel === "a.txt")
  ok("blocks are measured from before the run", a.blocks.length === 2 && a.blocks[0].removed[0] === "2\r\n" && c.files.some((x) => x.created), c.files)
  ok("keeping marks it", C.keepBlocks(cwd, "a.txt", "2").blocks === 1 && C.runChanges(cwd).files.find((x) => x.rel === "a.txt").blocks[1].kept)
  const r = C.dropBlocks(cwd, "a.txt", "1")
  ok("dropping one block leaves the other, byte for byte", r.ok && fs.readFileSync(f, "utf8") === "1\r\n2\r\n3\r\n4\r\n5\r\n6\r\n7\r\n8", fs.readFileSync(f, "utf8"))
  ok("a wrong number changes nothing", !C.dropBlocks(cwd, "a.txt", "9").ok && !C.dropBlocks(cwd, "nope.txt").ok)
  C.dropBlocks(cwd, "a.txt")
  ok("dropping all gives the old file back", fs.readFileSync(f, "utf8") === before)
  ok("dropping a new file takes it away", C.dropBlocks(cwd, "new.txt").removedFile && !fs.existsSync(path.join(cwd, "new.txt")))
  const { restoreLast } = await import("../checkpoint.js")
  restoreLast(cwd)
  ok("and undo brings it back", fs.existsSync(path.join(cwd, "new.txt")), fs.readdirSync(cwd))
}

console.log("== the real command line ==")
{
  let main = 0
  const r = await runScenario("bg", { task: "find out what lib.js does and write it down", steps: (j) => {
    const text = JSON.stringify(j.messages)
    if (/READ-ONLY sub-agent/.test(j.messages[0].content)) return "lib.js adds two numbers, badly."
    if (!(j.tools ?? []).length) return "Done."
    main++
    if (main === 1) return { tool: "delegate", args: { task: "read lib.js", role: "researcher", background: true } }
    return /badly/.test(text) ? "lib.js adds, and it is wrong." : "Nothing yet."
  } })
  const texts = r.bodies.flatMap((b) => b.messages.filter((m) => m.role !== "system").map((m) => String(m.content)))
  ok("the main agent goes on and gets the report", texts.some((t) => /started b1/.test(t)) && texts.some((t) => /SUB-AGENT b1 \(researcher\) FINISHED[\s\S]*badly/.test(t)), texts.slice(-4).join("\n--\n"))
  ok("the answer uses it", /adds, and it is wrong/.test(r.output), r.output.slice(-900))
}
if (spawnSync("script", ["-qfec", "true", "/dev/null"], { stdio: "ignore" }).status !== 0) console.log("  skip a real terminal is needed for the chat part (util-linux `script` is not here)")
else {
  // a chat: the sub-agent survives the next message, and can be stopped
  const home = path.join(TMP, "h2"), work = path.join(TMP, "w2")
  fs.mkdirSync(home, { recursive: true }); fs.mkdirSync(path.join(work, ".git"), { recursive: true })
  let subSeen = 0, mainN = 0
  const model = await scriptedModel(async (j) => {
    if (/READ-ONLY sub-agent/.test(j.messages[0].content)) { subSeen++; await wait(250); return { tool: "grep_files", args: { pattern: `word${subSeen}`, path: "." } } }
    if (!(j.tools ?? []).length) return "ok"
    return ++mainN === 1 ? { tool: "delegate", args: { task: "watch the folder", background: true } } : `reply ${mainN}`
  })
  fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({ activeProvider: "stub", providers: { stub: { protocol: "openai", baseUrl: model.url, model: "m", apiKey: "k" } }, tools: { autoApprove: true, lsp: false } }))
  const child = spawn("script", ["-qfec", `"${process.execPath}" "${path.join(ROOT, "forge.js")}" chat`, "/dev/null"], { cwd: work, env: { TERM: "xterm", FORGE_UI: "plain", PATH: process.env.PATH, HOME: home, FORGE_HOME: home, NO_PROXY: "127.0.0.1", NO_COLOR: "1" }, stdio: ["pipe", "pipe", "pipe"] })
  let out = ""
  child.stdout.on("data", (d) => { out += d }); child.stderr.on("data", (d) => { out += d })
  const until = async (re, ms = 10000) => { const t = Date.now(); while (!re.test(out) && Date.now() - t < ms) await wait(50); return re.test(out) }
  const say = (s) => child.stdin.write(`${s}\r`)
  say("please look after the folder in the background")
  const first = await until(/reply 2/)
  say("and what else is new today?")
  const second = await until(/reply 3/)
  const mid = subSeen
  await wait(700)
  say("/agents")
  const listed = await until(/b1\s+running/)
  ok("a sub-agent survives the next message", first && second && listed && subSeen > mid, out.slice(-1500))
  say("/agents stop b1")
  ok("and stops on request", await until(/b1 stopped/), out.slice(-600))
  await wait(300); const end = subSeen; await wait(700)
  ok("stopped means stopped", subSeen === end, `${end} → ${subSeen}`)
  say("/exit"); child.stdin.end()
  await Promise.race([new Promise((r) => child.on("close", r)), wait(5000)])
  child.kill("SIGKILL"); await model.stop()
}
fs.rmSync(TMP, { recursive: true, force: true })
console.log(`\n${PASS} passed, ${FAIL} failed`)
process.exit(FAIL ? 1 : 0)
