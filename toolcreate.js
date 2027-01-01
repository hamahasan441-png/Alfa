/**
 * forge — TOOL CREATION pipeline (v93 gap fix §19/§20, zero dependencies)
 *
 * Tool Intelligence (toolintel.js) discovers and LEARNS from tool usage; the
 * v40 authorPlugin seeds plugin files. What did not exist is the CREATION
 * LIFECYCLE with behavioral verification:
 *
 *   GAP → DESIGN with examples → CODE → RUN EVERY EXAMPLE → a person approves → ACTIVE
 *
 *   CANDIDATE → TESTING → VERIFIED → ACTIVE        (§20 lifecycle)
 *                     └→ INACTIVE on failure       (never quietly active)
 *
 * Rules:
 *   - EXAMPLES DECIDE. A tool is VERIFIED when it gives the right answer for
 *     every example (input, files, expected output), some of which whoever
 *     wrote the code never saw. An answer of the right TYPE proves nothing.
 *   - The code is written for this tool (toolmake.js asks the model, or a
 *     person gives it). Nothing is generated from a template.
 *   - It runs in its own process, with Node's permission model and no network
 *     (plugins.js), when it is tested and when it is used.
 *   - ACTIVATION NEEDS A PERSON, on every path. What the tool may do beyond
 *     reading this project is approved item by item; a "no" is remembered.
 *   - What was approved is that exact code: changed on disk, it does not load.
 *   - A new version replaces the old one only when approved; the old one is
 *     kept and `rollbackTool` brings it back.
 *   - project-local only (<data>/projects/<hash>/tools/ + toollife.json).
 */
const fs = loadBuiltin("fs") // node:fs without its ES-module wrapper (lazybuiltin.js)
import os from "node:os"
import path from "node:path"
import { lazyBuiltin, loadBuiltin } from "./lazybuiltin.js"
import { projectDir } from "./memory.js"
import { writeStateFile } from "./securefs.js"
import { learnedPluginsDir } from "./extend.js"
import { openPluginFile } from "./plugins.js"
import { noteCapabilityGap, gapRepeats, recordCapOutcome, shouldWithhold, loadCapLearn } from "./caplearn.js"
const crypto = lazyBuiltin("crypto") // only when a tool is made or loaded

export const TOOL_LIFE = {
  CANDIDATE: "CANDIDATE",
  TESTING: "TESTING",
  VERIFIED: "VERIFIED",
  ACTIVE: "ACTIVE",
  INACTIVE: "INACTIVE",
}

export const TOOL_LIFE_FILE = "toollife.json"
const MAX_TOOLS = 32
const NAME_RE = /^[a-z][a-z0-9_]{2,39}$/

function lifePath(cwd) {
  return path.join(projectDir(cwd), TOOL_LIFE_FILE)
}
const toolsDir = (cwd) => learnedPluginsDir(cwd)
export { learnedPluginsDir as toolFolder }

export function loadToolLife(cwd = process.cwd()) {
  try {
    const j = JSON.parse(fs.readFileSync(lifePath(cwd), "utf8"))
    if (j && typeof j === "object" && j.tools && typeof j.tools === "object") return j
  } catch { }
  return { v: 1, tools: {} }
}

function saveToolLife(cwd, data) {
  const names = Object.keys(data.tools)
  if (names.length > MAX_TOOLS) {
    // bounded: drop the oldest inactive candidates first, never ACTIVE tools
    const droppable = names
      .filter((n) => data.tools[n].lifecycle !== TOOL_LIFE.ACTIVE)
      .sort((a, b) => (data.tools[a].updated ?? 0) - (data.tools[b].updated ?? 0))
    for (const n of droppable.slice(0, names.length - MAX_TOOLS)) delete data.tools[n]
  }
  data.v = 1
  data.updated = Date.now()
  writeStateFile(lifePath(cwd), JSON.stringify(data, null, 1))
}

export function readToolRecord(cwd, name) {
  return loadToolLife(cwd).tools?.[name] ?? null
}

// ---------------------------------------------------------------------------
// 1. DESIGN — metadata + provenance; the tool becomes a CANDIDATE
// ---------------------------------------------------------------------------

/**
 * Design a new tool from a capability gap. Records the CANDIDATE with full
 * provenance (§20 metadata). Does NOT write any executable.
 */
export function designTool({
  cwd = process.cwd(),
  name = "",
  description = "",
  task = "",                    // the capability gap that motivated this
  inputSchema = null,
  outputSchema = null,
  capabilities = [],
  relatedFiles = [],
  author = "Alfa",
  probeSteps = null,            // v94 todowise: optional multi-step behavioral probe script
  examples = null,              // [{ args, files?, expect, heldOut? }] — what right means
  needs = null,                 // { network?, childProcess?, write?: [], env?: [] } beyond reading the project
  replace = false,              // design the next version of an ACTIVE tool
} = {}) {
  const id = String(name || "").trim()
  const blocked = []
  if (!NAME_RE.test(id)) blocked.push(`name must match ${NAME_RE} (got "${id}")`)
  const desc = String(description ?? "").trim()
  if (desc.length < 10) blocked.push("description must be at least 10 chars")
  const inSchema = inputSchema && typeof inputSchema === "object" ? inputSchema : { type: "object", properties: {} }
  if (inSchema.type !== "object") blocked.push("inputSchema.type must be 'object'")
  const outSchema = outputSchema && typeof outputSchema === "object" ? outputSchema : { type: "string" }
  if (!["string", "object", "array"].includes(outSchema.type)) blocked.push("outputSchema.type must be string|object|array")
  // v94 todowise: multi-step probes (login → act → verify style tools) — a
  // step is { args, expectOk?, expectContains?, label? }. Shape-validated here
  // so behavioral verification never runs an unvalidated script.
  const steps = Array.isArray(probeSteps) && probeSteps.length
    ? probeSteps.slice(0, 12).map((s) => ({
        args: (s && typeof s === "object" && !Array.isArray(s) && s.args && typeof s.args === "object") ? s.args : {},
        expectOk: s?.expectOk === true,
        ...(s?.expectContains != null ? { expectContains: String(s.expectContains).slice(0, 200) } : {}),
        ...(s?.label != null ? { label: String(s.label).slice(0, 60) } : {}),
      }))
    : null
  if (steps && !steps.length) blocked.push("probeSteps must be a non-empty array of {args, expectOk?, expectContains?, label?}")

  const ex = cleanExamples(examples)
  if (ex.error) blocked.push(ex.error)

  const life = loadToolLife(cwd)
  const existing = life.tools[id]
  const live = existing?.lifecycle === TOOL_LIFE.ACTIVE
  if (live && !replace) blocked.push("an ACTIVE tool with this name exists — design its next version (replace), which takes over only when approved")
  if (blocked.length) return { ok: false, blocked }

  const version = existing ? Math.max(existing.version ?? 1, ...(existing.history ?? []).map((h) => h.version ?? 1)) + 1 : 1
  // the active version keeps working until its successor is approved
  const key = live ? `${id}@${version}` : id
  for (const k of Object.keys(life.tools)) if (k.startsWith(`${id}@`)) delete life.tools[k]
  life.tools[key] = {
    name: id,
    version,
    ...(ex.list ? { examples: ex.list } : {}),
    needs: cleanNeeds(needs),
    denied: existing?.denied ?? {},
    ...(live ? {} : { history: existing?.history ?? [] }),
    lifecycle: TOOL_LIFE.CANDIDATE,
    description: desc.slice(0, 200),
    inputSchema: inSchema,
    outputSchema: outSchema,
    capabilities: (Array.isArray(capabilities) ? capabilities : []).map((c) => String(c).slice(0, 40)).slice(0, 6),
    ...(steps ? { probeSteps: steps } : {}),
    provenance: {
      source: "created",
      author: String(author).slice(0, 60),
      task: String(task ?? "").slice(0, 400),
      relatedFiles: (Array.isArray(relatedFiles) ? relatedFiles : []).map((f) => String(f).slice(0, 160)).slice(0, 8),
      createdAt: Date.now(),
    },
    tests: null,
    verification: null,
    updated: Date.now(),
  }
  saveToolLife(cwd, life)
  return { ok: true, name: id, key, lifecycle: TOOL_LIFE.CANDIDATE, record: life.tools[key] }
}

const plain = (v) => v && typeof v === "object" && !Array.isArray(v)

/** Examples as data: bounded, each with an input and the exact right output. */
function cleanExamples(list) {
  if (!Array.isArray(list) || !list.length) return { list: null }
  const out = []
  for (const [i, e] of list.slice(0, 12).entries()) {
    if (!plain(e) || e.expect === undefined) return { error: `example ${i + 1} has no expected output` }
    const files = {}
    for (const [f, text] of Object.entries(plain(e.files) ? e.files : {}).slice(0, 8)) {
      const rel = path.posix.normalize(String(f).replace(/\\/g, "/"))
      if (path.posix.isAbsolute(rel) || rel.startsWith("..")) return { error: `example ${i + 1}: file "${f}" is outside the project` }
      files[rel] = String(text).slice(0, 200_000)
    }
    out.push({ args: plain(e.args) ? e.args : {}, ...(Object.keys(files).length ? { files } : {}), expect: e.expect, ...(e.heldOut === true ? { heldOut: true } : {}) })
  }
  if (out.length < 2) return { error: "one example is not enough: give at least two with different answers" }
  if (new Set(out.map((e) => JSON.stringify(e.expect))).size < 2) return { error: "every example expects the same answer, so a tool that ignores its input would pass" }
  return { list: out }
}

function cleanNeeds(n) {
  const list = (v) => (Array.isArray(v) ? v.map(String).slice(0, 8) : [])
  return { ...(n?.network === true ? { network: true } : {}), ...(n?.childProcess === true ? { childProcess: true } : {}), ...(list(n?.write).length ? { write: list(n.write) } : {}), ...(list(n?.env).length ? { env: list(n.env) } : {}) }
}

/** What a tool may do beyond reading this project, one line each. */
export function needsOf(rec) {
  const n = rec?.needs ?? {}
  return [
    ...(n.network ? [{ id: "network", text: "use the internet" }] : []),
    ...(n.childProcess ? [{ id: "childProcess", text: "start other programs" }] : []),
    ...(n.write ?? []).map((w) => ({ id: `write:${w}`, text: `change files in ${w === "." ? "this project" : w}` })),
    ...(n.env ?? []).map((e) => ({ id: `env:${e}`, text: `read the environment variable ${e}` })),
  ]
}

/** The approved part of `needs`, in the shape plugins.js takes as a grant. */
function grantsFor(rec, allowed) {
  const has = new Set(allowed ?? [])
  const pick = (kind) => (rec.needs?.[kind] ?? []).filter((v) => has.has(`${kind}:${v}`))
  return { network: has.has("network") && rec.needs?.network === true, childProcess: has.has("childProcess") && rec.needs?.childProcess === true, write: pick("write"), env: pick("env") }
}

// ---------------------------------------------------------------------------
// 2. IMPLEMENT — code written for this tool, in an isolated file
// ---------------------------------------------------------------------------

const MAX_CODE = 64 * 1024
const sha = (text) => crypto.createHash("sha256").update(text).digest("hex")

/**
 * The file that runs. Code that exports `run(args, { cwd })` gets its name,
 * description, parameters and permissions from the DESIGN, so the code cannot
 * claim more than was designed. A complete plugin (`export default`) is taken
 * as it is; verification then checks that it is the designed tool.
 */
function toolSource(rec, code) {
  if (/^\s*export\s+default\b/m.test(code)) return code
  const meta = {
    name: rec.name, description: rec.description, parameters: rec.inputSchema,
    readOnly: !(rec.needs?.write?.length || rec.needs?.network || rec.needs?.childProcess), timeoutMs: 30000, capabilities: rec.needs ?? {},
  }
  return `${code.trimEnd()}\n\nexport default { ...${JSON.stringify(meta)}, run }\n`
}

/** Write the implementation for a CANDIDATE (or a new one for a failed tool). */
export function implementTool(cwd, name, { code = "" } = {}) {
  const life = loadToolLife(cwd)
  const rec = life.tools[name]
  if (!rec) return { ok: false, blocked: ["not found: no CANDIDATE with that name (design first)"] }
  if (rec.lifecycle === TOOL_LIFE.ACTIVE) return { ok: false, blocked: ["ACTIVE tools are immutable — design the next version instead"] }
  const text = String(code ?? "")
  if (!text.trim()) return { ok: false, blocked: ["no code: a tool is written for its job, never generated from a template"] }
  if (text.length > MAX_CODE) return { ok: false, blocked: [`the code is ${text.length} characters, more than ${MAX_CODE}`] }
  const file = path.join(toolsDir(cwd), rec.version > 1 ? `${rec.name}.v${rec.version}.mjs` : `${rec.name}.mjs`)
  try {
    fs.mkdirSync(toolsDir(cwd), { recursive: true })
    writeStateFile(file, toolSource(rec, text), { mode: 0o600 })
  } catch (e) {
    return { ok: false, blocked: [`write failed: ${String(e?.message ?? e).slice(0, 120)}`] }
  }
  rec.file = path.basename(file)
  rec.lifecycle = TOOL_LIFE.TESTING
  rec.verification = null
  rec.updated = Date.now()
  saveToolLife(cwd, life)
  return { ok: true, name, file, lifecycle: TOOL_LIFE.TESTING }
}

// ---------------------------------------------------------------------------
// 3. VERIFY — run the real file, isolated, and compare its answers
// ---------------------------------------------------------------------------

function outputMatches(output, schema) {
  const t = schema.type
  if (t === "string") return typeof output === "string" && output.length > 0
  if (t === "object") return Boolean(output) && typeof output === "object" && !Array.isArray(output)
  if (t === "array") return Array.isArray(output)
  return false
}

/** Same answer? Key order, line endings and trailing blank space do not count. */
export function sameAnswer(a, b) {
  if (typeof a === "string" && typeof b === "string") { const t = (s) => s.replace(/\r\n/g, "\n").trimEnd(); return t(a) === t(b) }
  if (typeof a === "number" && typeof b === "number") return a === b || Math.abs(a - b) <= 1e-9 * Math.max(1, Math.abs(a), Math.abs(b))
  if (Array.isArray(a) && Array.isArray(b)) return a.length === b.length && a.every((x, i) => sameAnswer(x, b[i]))
  if (plain(a) && plain(b)) { const k = Object.keys(a); return k.length === Object.keys(b).length && k.every((x) => Object.hasOwn(b, x) && sameAnswer(a[x], b[x])) }
  return a === b
}

const preview = (v, n) => String(typeof v === "string" ? v : JSON.stringify(v ?? null)).slice(0, n)

/**
 * Run the tool on what the design says it must do. In order of strength:
 *   examples    every one must give exactly the expected answer; each runs in
 *               a fresh process and a fresh folder holding only its files
 *   probeSteps  a scripted sequence in ONE process (login → act), each step
 *               judged by its own expectation
 *   neither     the tool is run once and what happened is recorded, but it is
 *               NOT verified: nothing says what right would be
 * The process is the isolated one every plugin runs in. It may write only into
 * the example's own folder, and only if the design asks to write; the network,
 * other programs and the environment stay closed while testing.
 */
export async function verifyTool(cwd, name, { args = {}, steps = null, timeoutMs = 10000 } = {}) {
  const life = loadToolLife(cwd)
  const rec = life.tools[name]
  if (!rec) return { ok: false, blocked: ["not found"] }
  if (!rec.file) return { ok: false, blocked: ["not implemented (implementTool first)"] }
  const file = path.join(toolsDir(cwd), rec.file)
  const perCall = Math.min(timeoutMs, 30000)
  const script = (Array.isArray(steps) && steps.length ? steps : !rec.examples?.length && rec.probeSteps?.length ? rec.probeSteps : null)?.slice(0, 12).map((s, i) => ({
    args: plain(s?.args) ? s.args : {}, expectOk: s?.expectOk === true, label: s?.label != null ? String(s.label).slice(0, 60) : `step ${i + 1}`,
    ...(s?.expectContains != null ? { expectContains: String(s.expectContains).slice(0, 200) } : {}),
  }))
  const t0 = Date.now()
  /** Open the file for `dir` and do `work` with a caller; its failure is the evidence. */
  const inside = async (dir, work) => {
    let p = null
    try {
      p = await openPluginFile(file, { cwd: dir, grants: { write: (rec.needs?.write ?? []).includes(".") ? ["."] : [] } })
      if (!p.tools.some((t) => t.name === rec.name && t.hasRun)) throw new Error(`the file does not define the tool "${rec.name}" with a run() function`)
      return await work((a) => p.call(rec.name, a, perCall))
    } finally { p?.close() }
  }
  const attempt = async (call, a) => {
    const t = Date.now()
    try { const r = await call(a); return { ran: true, threw: false, output: r.value, ms: Date.now() - t } } catch (e) { return { ran: true, threw: true, output: null, error: String(e?.message ?? e).slice(0, 300), ms: Date.now() - t } }
  }
  const scratch = fs.realpathSync(fs.mkdtempSync(path.join(os.tmpdir(), "alfa-tool-")))
  let passed = false, evidence, tests
  try {
    fs.mkdirSync(path.join(scratch, "0"))
    if (script) {
      const seen = []
      await inside(path.join(scratch, "0"), async (call) => { for (const s of script) { const r = await attempt(call, s.args); seen.push(r); if (r.threw) break } }).catch((e) => { seen[0] ??= { ran: true, threw: true, error: String(e?.message ?? e).slice(0, 300) } })
      const stepEvidence = script.map((s, i) => {
        const o = seen[i] ?? null, text = o?.output == null ? "" : preview(o.output, 1e6)
        return {
          step: i + 1, label: s.label, ran: Boolean(o), threw: o ? o.threw : null, error: o?.error ?? null, ms: o?.ms ?? null,
          matchedSchema: outputMatches(o?.output, rec.outputSchema), expectOk: s.expectOk ? o?.output?.ok === true : null,
          expectContains: s.expectContains != null ? text.includes(s.expectContains) : null, outputPreview: text.slice(0, 160) || null,
        }
      })
      const good = (e) => e.ran && !e.threw && e.matchedSchema && e.expectOk !== false && e.expectContains !== false
      const judged = script.some((s) => s.expectOk || s.expectContains != null)
      passed = judged && stepEvidence.every(good)
      const failed = stepEvidence.find((e) => e.threw)
      evidence = { at: Date.now(), mode: "multi-step", steps: script.length, exitCode: failed ? 2 : 0, timedOut: /timed out/.test(failed?.error ?? ""), ms: Date.now() - t0, stderr: failed?.error ?? "", stepEvidence, ...(judged ? {} : { why: "no step says what it expects" }) }
      tests = stepEvidence.map((e) => ({ name: `behavioral-step:${e.label}`, passed: good(e), matched: e.matchedSchema, ms: e.ms }))
    } else if (rec.examples?.length) {
      const results = []
      for (const [i, ex] of rec.examples.entries()) {
        const dir = path.join(scratch, String(i + 1))
        fs.mkdirSync(dir)
        for (const [f, text] of Object.entries(ex.files ?? {})) { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.writeFileSync(path.join(dir, f), text) }
        const r = await inside(dir, (call) => attempt(call, ex.args)).catch((e) => ({ threw: true, output: null, error: String(e?.message ?? e).slice(0, 300), ms: 0 }))
        results.push({ example: i + 1, heldOut: ex.heldOut === true, passed: !r.threw && outputMatches(r.output, rec.outputSchema) && sameAnswer(r.output, ex.expect), got: preview(r.output, 400), expected: preview(ex.expect, 400), error: r.error ?? null, ms: r.ms })
      }
      passed = results.every((r) => r.passed)
      const failed = results.find((r) => r.error)
      evidence = { at: Date.now(), mode: "examples", exitCode: failed ? 2 : 0, timedOut: /timed out/.test(failed?.error ?? ""), ms: Date.now() - t0, stderr: failed?.error ?? "", examples: results, outputPreview: results[0].got.slice(0, 160), outputMatchedSchema: results.every((r) => !r.error) }
      tests = results.map((r) => ({ name: `example ${r.example}${r.heldOut ? " (held out)" : ""}`, passed: r.passed, ms: r.ms }))
    } else {
      const r = await inside(path.join(scratch, "0"), (call) => attempt(call, args)).catch((e) => ({ threw: true, output: null, error: String(e?.message ?? e).slice(0, 300), ms: 0 }))
      evidence = { at: Date.now(), args, exitCode: r.threw ? 2 : 0, timedOut: /timed out/.test(r.error ?? ""), ms: Date.now() - t0, stderr: r.error ?? "", outputPreview: preview(r.output, 160), outputMatchedSchema: outputMatches(r.output, rec.outputSchema), why: "it has no examples, so nothing says what a right answer is" }
      tests = [{ name: "ran once", passed: false, matched: evidence.outputMatchedSchema, ms: r.ms }]
    }
  } catch (e) {
    evidence = { at: Date.now(), error: String(e?.message ?? e).slice(0, 200) }
  } finally { try { fs.rmSync(scratch, { recursive: true, force: true }) } catch { /* the system clears it */ } }
  if (passed) { try { rec.sha256 = sha(fs.readFileSync(file)) } catch { passed = false } }
  rec.verification = { passed, evidence }
  rec.tests = tests ?? null
  rec.lifecycle = passed ? TOOL_LIFE.VERIFIED : TOOL_LIFE.INACTIVE
  rec.approved = null
  rec.updated = Date.now()
  saveToolLife(cwd, life)
  return { ok: passed, name, lifecycle: rec.lifecycle, evidence }
}

// ---------------------------------------------------------------------------
// 4. ACTIVATE — VERIFIED, and approved by a person
// ---------------------------------------------------------------------------

/**
 * @param approved  true only when a person said yes to THIS tool
 * @param allow     ids from needsOf() the person said yes to; the rest is
 *                  denied, remembered, and stays denied in later versions
 */
export function activateTool(cwd, name, { approved = false, allow = [] } = {}) {
  const life = loadToolLife(cwd)
  const rec = life.tools[name] ?? life.tools[Object.keys(life.tools).find((k) => k.startsWith(`${name}@`)) ?? ""]
  const key = Object.keys(life.tools).find((k) => life.tools[k] === rec)
  if (!rec) return { ok: false, blocked: ["not found"] }
  if (rec.lifecycle === TOOL_LIFE.ACTIVE) return { ok: true, already: true, name: rec.name }
  // VERIFIED activates. INACTIVE re-activates only when its verification still
  // passes on record (deactivation is a toggle, not a revocation).
  if (rec.verification?.passed !== true || ![TOOL_LIFE.VERIFIED, TOOL_LIFE.INACTIVE].includes(rec.lifecycle)) {
    return { ok: false, blocked: [`lifecycle ${rec.lifecycle} — only VERIFIED tools (or INACTIVE with passing behavioral verification) may activate`] }
  }
  if (!sameFile(cwd, rec)) return { ok: false, blocked: ["the file changed after it was tested — test it again: alfa tool test " + name] }
  if (approved !== true) return { ok: false, needsApproval: true, blocked: [`a person has to approve this tool: alfa tool activate ${name}`] }
  const ids = needsOf(rec).map((n) => n.id)
  const yes = ids.filter((id) => allow.includes(id))
  rec.approved = { at: Date.now(), allow: yes }
  rec.denied = Object.fromEntries([...Object.entries(rec.denied ?? {}).filter(([id]) => !yes.includes(id)), ...ids.filter((id) => !yes.includes(id)).map((id) => [id, Date.now()])])
  delete rec.refused
  rec.lifecycle = TOOL_LIFE.ACTIVE
  rec.activatedAt = Date.now()
  rec.updated = Date.now()
  if (key !== rec.name) {
    const { history = [], ...old } = life.tools[rec.name] ?? {}
    rec.history = old.name ? [...history, { ...old, lifecycle: TOOL_LIFE.INACTIVE }].slice(-5) : history
    life.tools[rec.name] = rec
    delete life.tools[key]
  }
  saveToolLife(cwd, life)
  return { ok: true, name: rec.name, version: rec.version, lifecycle: TOOL_LIFE.ACTIVE, file: rec.file, denied: Object.keys(rec.denied) }
}

/** A person said no to this tool: it stays off and is not offered again. */
export function refuseTool(cwd, name) {
  const life = loadToolLife(cwd), rec = life.tools[name]
  if (!rec) return { ok: false, blocked: ["not found"] }
  if (rec.lifecycle === TOOL_LIFE.ACTIVE) return deactivateTool(cwd, name)
  Object.assign(rec, { refused: Date.now(), lifecycle: TOOL_LIFE.INACTIVE, updated: Date.now() })
  saveToolLife(cwd, life)
  return { ok: true, name, lifecycle: TOOL_LIFE.INACTIVE }
}

export function deactivateTool(cwd, name) {
  const life = loadToolLife(cwd)
  const rec = life.tools[name]
  if (!rec) return { ok: false, blocked: ["not found"] }
  if (rec.lifecycle !== TOOL_LIFE.ACTIVE) return { ok: false, blocked: [`lifecycle ${rec.lifecycle} — not active`] }
  rec.lifecycle = TOOL_LIFE.INACTIVE
  rec.updated = Date.now()
  saveToolLife(cwd, life)
  return { ok: true, name, lifecycle: TOOL_LIFE.INACTIVE }
}

/** Back to the version that was active before: it was approved, and its file is checked to be the same. */
export function rollbackTool(cwd, name) {
  const life = loadToolLife(cwd)
  const rec = life.tools[name]
  if (!rec) return { ok: false, blocked: ["not found"] }
  const { history = [], ...now } = rec
  const prev = history.at(-1)
  if (!prev) return { ok: false, blocked: ["there is no earlier version"] }
  if (!sameFile(cwd, prev)) return { ok: false, blocked: [`version ${prev.version} is missing or was changed on disk`] }
  life.tools[name] = { ...prev, lifecycle: TOOL_LIFE.ACTIVE, denied: { ...prev.denied, ...now.denied }, history: history.slice(0, -1), replaced: { ...now, lifecycle: TOOL_LIFE.INACTIVE }, updated: Date.now() }
  saveToolLife(cwd, life)
  return { ok: true, name, version: prev.version, from: now.version, lifecycle: TOOL_LIFE.ACTIVE }
}

/** Is the file still the one that was tested? */
function sameFile(cwd, rec) {
  try { return Boolean(rec.sha256) && sha(fs.readFileSync(path.join(toolsDir(cwd), rec.file))) === rec.sha256 } catch { return false }
}

export function listToolLife(cwd = process.cwd()) {
  const life = loadToolLife(cwd)
  return Object.values(life.tools).map((r) => ({
    name: r.name, lifecycle: r.lifecycle, version: r.version, ...(r.refused ? { refused: true } : {}),
    verified: r.verification?.passed === true, description: r.description,
  }))
}

/**
 * ACTIVE tools as the agent uses them. Each one was tested, approved, and is
 * still the same file; anything else is left out (tools made before approval
 * existed wait for it: `alfa tool activate <name>`). A tool runs in its own
 * isolated process, started on its first call, with what was approved and
 * nothing more. `close()` on an entry ends its process.
 */
export async function loadActiveCreatedTools(cwd = process.cwd()) {
  const out = []
  for (const rec of Object.values(loadToolLife(cwd).tools ?? {})) {
    if (rec.lifecycle !== TOOL_LIFE.ACTIVE || rec.verification?.passed !== true || !rec.approved || !sameFile(cwd, rec)) continue
    const grants = grantsFor(rec, rec.approved.allow)
    let open = null
    const close = () => { const p = open; open = null; p?.then((x) => x.close(), () => {}) }
    out.push({
      name: rec.name,
      def: { type: "function", function: { name: rec.name, description: rec.description.slice(0, 200), parameters: rec.inputSchema } },
      readOnly: !(grants.write.length || grants.network || grants.childProcess),
      run: async (args) => {
        open ??= openPluginFile(path.join(toolsDir(cwd), rec.file), { cwd, grants })
        try { const { value } = await (await open).call(rec.name, args ?? {}, 30000); return typeof value === "string" ? value : JSON.stringify(value) } catch (e) { close(); throw e }
      },
      close,
      source: "created-tool (project-local, tested and approved)",
      created: true,
      provenance: rec.provenance,
    })
  }
  return out
}

const MICRO_KLASS = new Set(["MICRO", "SMALL", "trivial", "simple"])

// Sorani (and the Arabic letters it shares) in Latin, so a name can be read.
const LATIN = Object.fromEntries("ا:a ب:b پ:p ت:t ث:s ج:j چ:ch ح:h خ:kh د:d ذ:z ر:r ڕ:r ز:z ژ:zh س:s ش:sh ص:s ض:z ط:t ظ:z غ:gh ف:f ڤ:v ق:q ک:k ك:k گ:g ل:l ڵ:l م:m ن:n و:w ۆ:o ه:h ھ:h ە:a ة:a ی:y ي:y ى:y ێ:e".split(" ").map((p) => p.split(":")))

/** A readable name for a capability, plus a short hash so two never collide. */
export function toolNameFor(capability) {
  const cap = String(capability || "").normalize("NFKC").trim().toLowerCase().replace(/[\s_-]+/g, "_")
  const slug = cap.replace(/وو/g, "u").replace(/[\u0600-\u06ff]/g, (c) => LATIN[c] ?? "").normalize("NFKD").replace(/[\u0300-\u036f]/g, "").replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 28).replace(/_+$/, "")
  return `x_${slug || "tool"}_${sha(cap).slice(0, 6)}`
}

/**
 * A REAL gap: reuse a tool that covers it, or have one made and tested. Never
 * for small work, never for a single miss, and never activated here: a made
 * tool is PROPOSED. Without `make` (toolmake.js with a model behind it) the
 * answer is a suggestion, and nothing is spent.
 */
export async function createForGap({ cwd = process.cwd(), capability = "", task = "", klass = "LARGE", force = false, make = null } = {}) {
  const cap = String(capability || "").trim()
  if (!cap) return { ok: false, skipped: "no capability" }
  if (!force && MICRO_KLASS.has(klass)) return { ok: false, skipped: "MICRO/SMALL never creates tools" }
  if (!force && !gapRepeats({ cwd, capability: cap, klass })) {
    return { ok: false, skipped: "single miss does not justify creation — need a repeated gap" }
  }
  const known = Object.values(loadToolLife(cwd).tools || {}).filter((t) => t.name === toolNameFor(cap) || (Array.isArray(t.capabilities) && t.capabilities.includes(cap)))
  const active = known.find((t) => t.lifecycle === TOOL_LIFE.ACTIVE && t.verification?.passed === true && t.approved)
  if (active) return { ok: true, reused: true, name: active.name, lifecycle: TOOL_LIFE.ACTIVE }
  if (known.some((t) => t.refused)) return { ok: false, skipped: "you said no to this tool" }
  const ready = known.find((t) => t.verification?.passed === true)
  if (ready) return { ok: true, proposed: true, name: ready.name, lifecycle: ready.lifecycle }
  if (!make) return { ok: false, suggested: true, skipped: "a tool could be made for this", command: `alfa tool make "${cap}"` }
  const r = await make({ cwd, want: cap, task, name: toolNameFor(cap), capabilities: [cap] })
  try { recordCapOutcome({ cwd, name: toolNameFor(cap), kind: "created", klass, ok: r.ok === true, why: r.ok ? "every example passed" : "an example failed" }) } catch { /* stats */ }
  return r.ok ? { ok: true, created: true, proposed: true, name: r.name, lifecycle: r.lifecycle, version: r.version } : { ok: false, name: r.name, lifecycle: TOOL_LIFE.INACTIVE, skipped: r.reason ?? "the examples do not pass" }
}

/** Record each gap; for one that repeats, see createForGap. */
export async function considerCreateForGaps({ cwd, gaps = [], task = "", klass = "LARGE", make = null } = {}) {
  const list = (Array.isArray(gaps) ? gaps : []).filter(Boolean).slice(0, 3)
  const out = []
  for (const cap of list) {
    try { noteCapabilityGap({ cwd, capability: cap, klass }) } catch { /* observation */ }
    const r = await createForGap({ cwd, capability: cap, task, klass, make })
    out.push({ capability: cap, ...r })
  }
  return out
}

export function createdWithheld(cwd, name, { klass = "", named = false } = {}) {
  try {
    return shouldWithhold(loadCapLearn(cwd), { name, kind: "created", klass, named })
  } catch { return false }
}
