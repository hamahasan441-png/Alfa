/**
 * What a run sends to the model, measured with a scripted local model.
 *
 * Plan 3.1 increment 1. Grown from docs/android-master-plan/evidence/
 * agent-probe.mjs, which stays as the stored evidence; this copy is the one
 * the regression test and later increments measure with. No network, no key.
 * A "token" here is request characters / 4, before any provider discount.
 *
 * The language-server table is switched off: whether pyright happens to be on
 * PATH changes the offered tools, and a budget must not depend on the machine.
 *
 *   node tests/token-probe.mjs [scenario …]     print one JSON line per scenario
 */
import http from "node:http"
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawn } from "node:child_process"
import { fileURLToPath, pathToFileURL } from "node:url"

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")
const call = (tool, args) => ({ tool, args })
const TASK_FIX = "fix add in lib.js so the test passes"

export const SCENARIOS = {
  /** read, test, edit, test */
  fix: { task: TASK_FIX, args: [], steps: [
    call("read_file", { path: "lib.js" }), call("bash", { command: "node test.js" }),
    call("edit_file", { path: "lib.js", old: "a - b", new: "a + b" }), call("bash", { command: "node test.js" }),
  ] },
  /** ten long command outputs */
  big: { task: "run the generator ten times and tell me what it prints", args: [], steps: Array.from({ length: 10 }, (_, i) => call("bash", { command: `node gen.js ${i}` })) },
  /** twenty file reads */
  reads: { task: "explain how the modules in this project fit together", args: [], steps: Array.from({ length: 20 }, (_, i) => call("read_file", { path: `m${i}.js` })) },
  /** a wrong edit claimed as done, then repaired, on the autonomous controller */
  persist: { task: TASK_FIX, args: ["--auto"], steps: [
    call("read_file", { path: "lib.js" }), call("edit_file", { path: "lib.js", old: "a - b", new: "a * b" }), call("bash", { command: "node test.js" }), "DONE",
    call("read_file", { path: "lib.js" }), call("edit_file", { path: "lib.js", old: "a * b", new: "a + b" }), call("bash", { command: "node test.js" }), "DONE",
  ] },
}

/** The small project every scenario runs in. */
export function writeProject(dir) {
  const w = (f, s) => fs.writeFileSync(path.join(dir, f), s)
  w("lib.js", "exports.add = (a, b) => a - b\n")
  w("test.js", "const {add}=require('./lib.js');if(add(1,2)!==3){console.error('FAIL add');process.exit(1)}console.log('1 passed, 0 failed')\n")
  w("gen.js", "for(let i=0;i<400;i++)console.log('line '+process.argv[2]+' '+i+' value='+(i*7919%1000)+' status=ok')\n")
  w("package.json", '{"name":"x","version":"1.0.0","scripts":{"test":"node test.js"}}')
  for (let i = 0; i < 20; i++) w(`m${i}.js`, Array.from({ length: 40 }, (_, k) => `exports.f${i}_${k} = (x) => x * ${k} + ${i}`).join("\n"))
}

/**
 * Serve scripted replies and keep every request body.
 * `steps` are tool calls, strings (a final answer), or a function of the request
 * (which may take its time).
 */
export async function scriptedModel(steps) {
  const requests = []
  let k = 0
  const srv = http.createServer((q, r) => {
    let body = ""
    q.on("data", (c) => { body += c })
    q.on("end", async () => {
      if (!body) { r.writeHead(200, { "content-type": "application/json" }); return r.end('{"data":[{"id":"stub"}]}') }
      let j
      try { j = JSON.parse(body) } catch { r.writeHead(400); return r.end("{}") }
      requests.push(j)
      const hasTools = (j.tools || []).length > 0
      const script = typeof steps === "function" ? await steps(j, requests.length) : steps
      const st = Array.isArray(script) ? (hasTools ? script[k++] ?? null : null) : script
      const isCall = st && typeof st === "object"
      const text = typeof st === "string" && st !== "DONE" ? st : "Done. The work is complete."
      const msg = isCall
        ? { role: "assistant", content: null, tool_calls: [{ index: 0, id: `c${requests.length}`, type: "function", function: { name: st.tool, arguments: JSON.stringify(st.args) } }] }
        : { role: "assistant", content: text }
      const finish = isCall ? "tool_calls" : "stop"
      if (j.stream) {
        r.writeHead(200, { "content-type": "text/event-stream" })
        r.write(`data: ${JSON.stringify({ choices: [{ index: 0, delta: msg, finish_reason: null }] })}\n\n`)
        r.write(`data: ${JSON.stringify({ choices: [{ index: 0, delta: {}, finish_reason: finish }] })}\n\n`)
        return r.end("data: [DONE]\n\n")
      }
      r.writeHead(200, { "content-type": "application/json" })
      r.end(JSON.stringify({ id: "x", choices: [{ index: 0, message: msg, finish_reason: finish }], usage: { prompt_tokens: 1, completion_tokens: 1 } }))
    })
  })
  await new Promise((res) => srv.listen(0, "127.0.0.1", res))
  return {
    url: `http://127.0.0.1:${srv.address().port}/v1`, requests, used: () => k,
    stop: () => new Promise((res) => { srv.closeAllConnections(); srv.close(res) }),
  }
}

/** Run one scenario through the real command line and total what was sent. */
export async function runScenario(name, { root = ROOT, config = {}, timeoutMs = 100000, steps = null, task = null, args = null, setup = null, modelId = "stub-model" } = {}) {
  const S = SCENARIOS[name] ?? { task, args: args ?? [], steps }
  const home = fs.mkdtempSync(path.join(os.tmpdir(), "fh-"))
  const work = fs.mkdtempSync(path.join(os.tmpdir(), "pr-"))
  writeProject(work)
  setup?.({ home, work })
  const model = await scriptedModel(steps ?? S.steps)
  fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({
    activeProvider: "stub",
    providers: { stub: { protocol: "openai", baseUrl: model.url, model: modelId, apiKey: "k" } },
    tools: { autoApprove: true, lsp: false }, ...config,
  }))
  const env = { PATH: process.env.PATH, HOME: home, FORGE_HOME: home, NO_PROXY: "127.0.0.1", STUB_API_KEY: "k" }
  const t0 = Date.now()
  let output = ""
  const child = spawn(process.execPath, [path.join(root, "forge.js"), "agent", ...(args ?? S.args), task ?? S.task], { cwd: work, env, stdio: ["ignore", "pipe", "pipe"] })
  child.stdout.on("data", (d) => { output += d })
  child.stderr.on("data", (d) => { output += d })
  const kill = setTimeout(() => child.kill("SIGKILL"), timeoutMs)
  const exit = await new Promise((r) => child.on("close", r))
  clearTimeout(kill)
  await model.stop()
  const size = (x) => JSON.stringify(x ?? []).length
  const toolChars = model.requests.reduce((a, j) => a + size(j.tools), 0)
  const msgChars = model.requests.reduce((a, j) => a + size(j.messages), 0)
  const result = {
    scenario: name, exit, requests: model.requests.length,
    steps: `${Math.min(model.used(), S.steps?.length ?? 0)}/${S.steps?.length ?? 0}`,
    tokens: Math.round((toolChars + msgChars) / 4), toolTokens: Math.round(toolChars / 4),
    firstTools: (model.requests[0]?.tools ?? []).length,
    fixed: fs.readFileSync(path.join(work, "lib.js"), "utf8").includes("a + b"), ms: Date.now() - t0,
  }
  fs.rmSync(home, { recursive: true, force: true })
  fs.rmSync(work, { recursive: true, force: true })
  return { ...result, output, bodies: model.requests }
}

/** Is `tokens` more than `tolerance` above its recorded value? */
export function overCeiling(tokens, recorded, tolerance = 0.05) {
  return !(Number.isFinite(tokens) && Number.isFinite(recorded) && recorded > 0) || tokens > recorded * (1 + tolerance)
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? "").href) {
  const names = process.argv.slice(2).length ? process.argv.slice(2) : Object.keys(SCENARIOS)
  for (const n of names) {
    const { output, bodies, ...r } = await runScenario(n)
    console.log(JSON.stringify(r))
    if (process.env.SHOW) console.log(output.slice(-3000))
  }
}
