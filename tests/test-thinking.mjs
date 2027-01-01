/**
 * Plan 3.1 increment 3: one thinking level (low, medium, high, xhigh, max).
 * The field is read from captured requests, in each provider's own shape; a
 * model without the setting gets none; a level a model does not offer becomes
 * the nearest one it does and the user is told; a run steps up once, only
 * after two changes that did not pass their check. No network, no key.
 */
import assert from "node:assert/strict"
import fs from "node:fs"
import path from "node:path"
import os from "node:os"
import { runScenario } from "./token-probe.mjs"

process.env.FORGE_HOME ??= fs.mkdtempSync(path.join(os.tmpdir(), "thinking-"))
delete process.env.FORGE_THINKING
const T = await import("../thinking.js")
const { chatOnce, streamChat, listModels } = await import("../providers.js")

let n = 0
const t = async (name, fn) => {
  try { await fn(); n++; console.log(`  ok   ${name}`) }
  catch (e) { console.log(`  FAIL ${name}\n       ${e.stack}`); process.exitCode = 1 }
}

// ---- captured requests: fetch is replaced, the real request builder runs -----
const OPENAI = "https://api.openai.com/v1", ROUTER = "https://openrouter.ai/api/v1", CLAUDE = "https://api.anthropic.com"
const realFetch = globalThis.fetch
let listing = null
async function captured(opts) {
  const bodies = []
  const { stream: streamed, ...rest } = opts
  globalThis.fetch = async (url, init) => {
    if (/\/models$/.test(String(url))) return new Response(JSON.stringify({ data: listing }), { status: 200, headers: { "content-type": "application/json" } })
    const body = JSON.parse(init.body)
    bodies.push(body)
    if (body.stream) return new Response(opts.protocol === "anthropic" ? 'data: {"type":"message_stop"}\n\n' : 'data: {"choices":[{"index":0,"delta":{"content":"ok"},"finish_reason":"stop"}]}\n\ndata: [DONE]\n\n', { status: 200, headers: { "content-type": "text/event-stream" } })
    const answer = opts.protocol === "anthropic" ? { content: [{ type: "text", text: "ok" }], stop_reason: "end_turn", usage: {} } : { choices: [{ message: { content: "ok" }, finish_reason: "stop" }] }
    return new Response(JSON.stringify(answer), { status: 200, headers: { "content-type": "application/json" } })
  }
  const call = { apiKey: "k", messages: [{ role: "user", content: "hi" }], ...rest }
  try {
    if (streamed) { for await (const _ of streamChat(call)) { /* drain */ } } else await chatOnce(call)
  } finally { globalThis.fetch = realFetch }
  assert.equal(bodies.length, 1, "one request")
  return bodies[0]
}
const thinkingKeys = (b) => Object.keys(b).filter((k) => ["reasoning", "reasoning_effort", "output_config", "thinking"].includes(k)).sort()

for (const stream of [false, true]) {
  const how = stream ? "streamed" : "whole"
  await t(`OpenAI (${how}): reasoning_effort, and max_completion_tokens instead of the refused max_tokens`, async () => {
    const b = await captured({ stream, baseUrl: OPENAI, model: "gpt-6.3-astra", thinking: "xhigh", maxTokens: 32768 })
    assert.equal(b.reasoning_effort, "xhigh")
    assert.equal(b.max_completion_tokens, 32768)
    assert.ok(!("max_tokens" in b))
    assert.deepEqual(thinkingKeys(b), ["reasoning_effort"])
  })
  await t(`OpenRouter (${how}): reasoning.effort`, async () => {
    const b = await captured({ stream, baseUrl: ROUTER, model: "openai/gpt-6.3-astra", thinking: "max", maxTokens: 32768 })
    assert.deepEqual(b.reasoning, { effort: "max" })
    assert.equal(b.max_tokens, 32768)
    assert.deepEqual(thinkingKeys(b), ["reasoning"])
  })
  await t(`Anthropic (${how}): output_config.effort, with adaptive thinking from high up`, async () => {
    const b = await captured({ stream, protocol: "anthropic", baseUrl: CLAUDE, model: "claude-opus-4-8", thinking: "xhigh", maxTokens: 32768 })
    assert.deepEqual(b.output_config, { effort: "xhigh" })
    assert.deepEqual(b.thinking, { type: "adaptive" })
    const low = await captured({ stream, protocol: "anthropic", baseUrl: CLAUDE, model: "claude-opus-4-8", thinking: "low" })
    assert.deepEqual(low.output_config, { effort: "low" })
    assert.deepEqual(thinkingKeys(low), ["output_config"])
  })
  await t(`a model without the setting receives no field (${how})`, async () => {
    for (const o of [
      { baseUrl: OPENAI, model: "gpt-4o" }, { baseUrl: "https://api.groq.com/openai/v1", model: "llama-3.3-70b" }, { baseUrl: "http://127.0.0.1:11434/v1", model: "qwen3" },
      { baseUrl: ROUTER, model: "meta-llama/llama-3.3-70b-instruct" }, { protocol: "anthropic", baseUrl: CLAUDE, model: "claude-haiku-4-5", level: "low" },
    ]) assert.deepEqual(thinkingKeys(await captured({ stream, thinking: o.level ?? "high", ...o })), [], o.model)
  })
  await t(`nobody asked, nothing is sent (${how})`, async () => {
    for (const o of [{ baseUrl: OPENAI, model: "gpt-6.3-astra" }, { baseUrl: ROUTER, model: "openai/gpt-6.3-astra" }, { protocol: "anthropic", baseUrl: CLAUDE, model: "claude-opus-4-8" }]) {
      assert.deepEqual(thinkingKeys(await captured({ stream, ...o })), [], o.model)
    }
  })
}
await t("deep alone still means high, on every shape", async () => {
  assert.equal((await captured({ baseUrl: OPENAI, model: "gpt-6.3-astra", deep: true })).reasoning_effort, "high")
  assert.deepEqual((await captured({ baseUrl: ROUTER, model: "openai/gpt-6.3-astra", deep: true })).reasoning, { effort: "high" })
  assert.deepEqual((await captured({ protocol: "anthropic", baseUrl: CLAUDE, model: "claude-opus-4-8", deep: true })).output_config, { effort: "high" })
})
await t("an older Claude keeps its thinking budget and gets no effort field", async () => {
  const b = await captured({ protocol: "anthropic", baseUrl: CLAUDE, model: "claude-haiku-4-5", thinking: "high", maxTokens: 16384 })
  assert.equal(b.thinking.type, "enabled")
  assert.ok(!("output_config" in b))
})
await t("the real OpenAI answer limit has the right name on a plain request too", async () => {
  assert.equal((await captured({ baseUrl: OPENAI, model: "gpt-6.3-astra", maxTokens: 500 })).max_completion_tokens, 500)
  assert.equal((await captured({ baseUrl: OPENAI, model: "gpt-4o", maxTokens: 500 })).max_tokens, 500)
  assert.equal((await captured({ baseUrl: "http://127.0.0.1:9/v1", model: "gpt-6.3-astra", maxTokens: 500 })).max_tokens, 500)
})

await t("a level the model does not offer becomes the nearest one, and says so", async () => {
  const openai = T.thinkingFor({ baseUrl: OPENAI, model: "gpt-6.3-astra", level: "max" })
  assert.equal(openai.applied, "xhigh")
  assert.match(openai.note, /does not offer max here; using xhigh/)
  const claude = T.thinkingFor({ protocol: "anthropic", baseUrl: CLAUDE, model: "claude-sonnet-4-6", level: "xhigh" })
  assert.equal(claude.applied, "high", "two equally close: the cheaper one")
  assert.match(T.thinkingFor({ baseUrl: OPENAI, model: "gpt-4o", level: "low" }).note, /no thinking level/)
})
await t("OpenRouter's own listing decides when it was read", async () => {
  listing = [
    { id: "lab/thinks-a-bit", supported_parameters: ["reasoning"], reasoning: { supported_efforts: ["low", "medium"] } },
    { id: "lab/plain", supported_parameters: ["temperature"] },
  ]
  globalThis.fetch = async () => new Response(JSON.stringify({ data: listing }), { status: 200, headers: { "content-type": "application/json" } })
  try { assert.equal((await listModels({ baseUrl: ROUTER, apiKey: "k" })).live, true) } finally { globalThis.fetch = realFetch }
  assert.deepEqual((await captured({ baseUrl: ROUTER, model: "lab/thinks-a-bit", thinking: "max" })).reasoning, { effort: "medium" })
  assert.deepEqual(thinkingKeys(await captured({ baseUrl: ROUTER, model: "lab/plain", thinking: "max" })), [])
})

// ---- who decides ----------------------------------------------------------------
await t("a level reads the way people write it, in English and Sorani", () => {
  assert.deepEqual(["HIGH", "deep", "extra-high", "ناوەند", "ئەوپەڕ", "auto", "", "turbo"].map(T.parseLevel), ["high", "high", "xhigh", "medium", "max", "auto", null, null])
})
await t("one message's choice beats the flag, the flag beats the saved level", () => {
  const config = { agent: { thinking: "low" } }
  assert.deepEqual(T.resolveThinking({ config, env: {} }), { level: "low", pinned: true })
  assert.deepEqual(T.resolveThinking({ config, env: { FORGE_THINKING: "max" } }), { level: "max", pinned: true })
  assert.deepEqual(T.resolveThinking({ config: T.withThinking(config, "medium"), env: { FORGE_THINKING: "max" } }), { level: "medium", pinned: true })
  assert.deepEqual(T.resolveThinking({ config: T.withThinking(config, "auto"), deep: true, env: {} }), { level: "high", pinned: false })
  assert.equal(config.agent.thinkingNow, undefined, "the saved config is not touched")
})
await t("it steps up only after two changes that did not pass, one step, inside the budget", () => {
  const provider = { baseUrl: OPENAI, model: "gpt-6.3-astra" }
  const s = { level: "high", pinned: false }
  assert.equal(T.afterCheck(s, { passed: false, writes: 0, provider }), null, "seeing the test fail first is not an attempt")
  assert.equal(T.afterCheck(s, { passed: false, writes: 1, provider }), null)
  assert.equal(T.afterCheck(s, { passed: false, writes: 1, provider }), null, "the same change checked twice is one attempt")
  const up = T.afterCheck(s, { passed: false, writes: 2, provider })
  assert.deepEqual([up.from, up.to, s.level], ["high", "xhigh", "xhigh"])
  for (const w of [3, 4, 5, 6]) assert.equal(T.afterCheck(s, { passed: false, writes: w, provider }), null, "Chat Completions stops at xhigh")
  const green = { level: "high", pinned: false }
  T.afterCheck(green, { passed: false, writes: 1, provider }); T.afterCheck(green, { passed: true, writes: 1, provider })
  assert.equal(T.afterCheck(green, { passed: false, writes: 2, provider }), null, "a pass starts the count again")
  for (const [why, state, more] of [["pinned", { level: "high", pinned: true }, {}], ["half the budget is gone", { level: "high", pinned: false }, { spent: 60, budget: 100 }]]) {
    T.afterCheck(state, { passed: false, writes: 1, provider, ...more })
    assert.equal(T.afterCheck(state, { passed: false, writes: 2, provider, ...more }), null, why)
  }
})

// ---- through the real command line ------------------------------------------------
const call = (tool, args) => ({ tool, args })
const edit = (from, to) => call("edit_file", { path: "lib.js", old: from, new: to })
const check = call("bash", { command: "node test.js" })
const TWO_WRONG = { task: "fix add in lib.js so the test passes", steps: [call("read_file", { path: "lib.js" }), check, edit("a - b", "a * b"), check, edit("a * b", "a / b"), check, edit("a / b", "a + b"), check] }
const run = (modelId, { args = [], agent = {} } = {}) => runScenario("think", { ...TWO_WRONG, args, modelId, config: { agent } })
await t("a run on hard work sends high, then one step more after two failed repairs, and says so", async () => {
  const r = await run("gpt-6.3-astra", { args: ["--single"] })
  assert.ok(r.fixed, r.output.slice(-800))
  const sent = r.bodies.filter((b) => b.tools).map((b) => b.reasoning_effort ?? null)
  const up = sent.indexOf("high", 1)
  assert.ok(up > 0, `no step up: ${sent}`)
  assert.ok(sent.slice(0, 6).every((x) => x === null), "the two failures come first")
  assert.match(r.output, /thinking harder: default → high/)
})
await t("--think pins the level: every step, no step up", async () => {
  const r = await run("gpt-6.3-astra", { args: ["--single", "--think", "medium"] })
  const sent = new Set(r.bodies.filter((b) => b.tools).map((b) => b.reasoning_effort))
  assert.deepEqual([...sent], ["medium"])
  assert.ok(!/thinking harder/.test(r.output))
})
await t("a saved level is used, and a model without one is told apart", async () => {
  const r = await run("stub-model", { args: ["--single"], agent: { thinking: "max" } })
  assert.ok(r.bodies.every((b) => !("reasoning_effort" in b) && !("reasoning" in b)))
  assert.match(r.output, /stub-model has no thinking level; none is sent/)
  assert.ok(r.fixed)
})
await t("a wrong level is refused before anything is sent", async () => {
  const r = await run("stub-model", { args: ["--think", "turbo"] })
  assert.equal(r.exit, 2)
  assert.equal(r.bodies.length, 0)
  assert.match(r.output, /low \| medium \| high \| xhigh \| max \| auto/)
})

// ---- the page's settings -------------------------------------------------------------
await t("the web settings show what the model offers, save a level, and refuse nonsense", async () => {
  const { createWebSettings } = await import("../websettings.js")
  const config = { providers: { openai: { model: "gpt-6.3-astra", apiKey: "sk-abcdefgh" } }, web: { deep: true } }
  const saved = []
  const provider = { name: "openai", protocol: "openai", baseUrl: OPENAI, model: "gpt-6.3-astra" }
  const s = createWebSettings({ config, providerRef: { get: () => provider, set() {} }, save: (c) => saved.push(structuredClone(c)) })
  assert.equal(s.get().thinking.level, "high", "the older on/off setting is read as high")
  assert.deepEqual(s.get().thinking.offered, ["low", "medium", "high", "xhigh"])
  const r = s.set({ thinking: "max" })
  assert.equal(r.ok, true)
  assert.equal(saved.at(-1).agent.thinking, "max")
  assert.match(r.settings.thinking.note, /using xhigh/)
  assert.equal(s.set({ thinking: "turbo" }).ok, false)
  s.set({ thinking: "auto" })
  assert.equal(saved.at(-1).agent?.thinking, undefined)
  assert.equal(s.get().thinking.level, "auto")
})

console.log(`\n${n} passed`)
if (!process.exitCode) console.log("test-thinking: PASS")
