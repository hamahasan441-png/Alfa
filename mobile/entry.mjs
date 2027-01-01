/**
 * Alfa's engine on the phone: the same modules as the desktop CLI, without
 * Node, files, network or programs.
 *
 *   understand(text)  what the user asks and which limits they set. The host
 *                     freezes the result as the goal before any work starts.
 *   step(frame)       one message in, the engine's messages out, one per line. It only
 *                     proposes; the host decides, acts, checks and records.
 *
 * Both take and return JSON text. Protocol: docs/android-master-plan/spec/contracts.md,
 * refined in docs/android-master-plan-progress/decisions/B02-engine.md.
 */
import { matchingCopy, readingGaps, hasArabicScript } from "../sorani.js"
import { requestLimits } from "../requestlimits.js"
import { readIntent } from "../intents.js"
import { classifyTask } from "../classify.js"
import { classifyUserMessage } from "../msgclass.js"
import { prohibitedCommands, prohibitedTargets } from "../goal-contract.js"
import { wantsSite, siteGoal, sitePrompt, repairPrompt, linesPrompt, readSite } from "./site.mjs"

export const PROTOCOL = 1
export const CONTROL = new Set(["stop", "cancel", "continue", "approval", "rejection"])

export function understandRequest(text) {
  const intent = readIntent(text), limits = requestLimits(text), message = classifyUserMessage(text).primary
  const ids = limits.map((l) => l.id), about = matchingCopy(text)
  let goal
  if (/(?:have|did) i (?:given?|granted?|allow\w*)\b.*\b(?:permission|allow|access)|\bdo you have (?:my )?permission/i.test(about) || /مۆڵەت\S*\s+(?:داو|پێ\s?داو)/u.test(text)) goal = { type: "permission" }
  else if (wantsSite(text) && intent.mutating && !ids.includes("no_write")) goal = siteGoal(text)
  else if (intent.mutating || ["execute", "verify", "browse", "research"].includes(intent.primary)) goal = { type: "unsupported", need: intent.primary }
  else goal = { type: "chat" }
  if (goal.type === "site" && ids.includes("no_export")) goal.zip = false
  if (ids.includes("wait_approval")) goal.waitFirst = true
  const req = goal.type === "site" ? ["site.items", "site.page", ...(goal.title ? ["site.title"] : []), "site.preview", ...(goal.zip ? ["site.zip"] : [])] : goal.type === "chat" ? ["answer.text"] : []
  return {
    v: PROTOCOL, language: hasArabicScript(text) ? "ckb" : "en", reading: about,
    message, control: CONTROL.has(message) && !["site"].includes(goal.type), intent: intent.primary, intents: intent.intents, mutating: intent.mutating,
    size: classifyTask(text).class, limits: limits.map((l) => ({ id: l.id, label: l.label ?? l.id })),
    forbiddenCommands: prohibitedCommands(text).map((r) => r.id), protected: prohibitedTargets(text),
    unread: hasArabicScript(text) ? readingGaps(text, (s) => requestLimits(s).length + prohibitedCommands(s).length + prohibitedTargets(s).length > 0) : null,
    goal: { ...goal, text }, requirements: req,
  }
}

const CHAT_SYSTEM = (g) => [
  g.language === "ckb" ? "تۆ ئەلفایت، یاریدەدەرێکی زیرەک لەناو مۆبایلی بەکارهێنەردا. بە کوردیی سۆرانی، ڕوون و کورت وەڵام بدەرەوە." : "You are Alfa, an assistant that runs inside the user's phone. Answer clearly and briefly.",
  "You have no internet and no tools here. If you do not know something, say so. Never claim to have done something.",
  ...(g.limits ?? []).map((l) => `The user said: ${l}`),
].join("\n")

/** One job at a time. State lives here; a new job.start replaces it. */
let S = null
const idOk = (s) => typeof s === "string" && /^[A-Za-z0-9_-]{1,64}$/.test(s)

function send(kind, body) {
  S.out += 1
  const id = `e${S.generation}-${S.out}`
  S.queue.push({ v: PROTOCOL, kind, id, job: S.job, project: S.project, goalVersion: S.goalVersion, generation: S.generation, seq: S.out, body })
  return id
}

/** Text of any length, as bounded pieces the host stores under a private id. */
function put(text) {
  const draft = `d${S.generation}-${++S.drafts}`, size = 4000, n = Math.max(1, Math.ceil(text.length / size))
  let at = 0
  for (let i = 0; at < text.length || i === 0; i++) {
    let end = Math.min(text.length, at + size)
    if (end < text.length && /[\ud800-\udbff]/.test(text[end - 1])) end--
    send("draft.put", { draft, index: i, text: text.slice(at, end), final: end >= text.length })
    at = end
    if (i > n + 2) break
  }
  return draft
}

function ask(messages, schema, maxOutput) {
  S.answer = ""; S.chunk = 0
  S.waiting = { kind: "model", id: send("model.request", { prompt: put(JSON.stringify(messages)), maxOutput: Math.min(maxOutput, S.budget.outputTokens), schema }) }
}

function propose(verb, input) {
  if (S.proposals >= S.budget.proposals) return finish([], "budget")
  S.proposals++
  S.waiting = { kind: "tool", verb, id: send("tool.propose", { verb, ...(input ? { input } : {}), expectedRevision: S.revision }) }
}

function finish(claims, reason, text = null) {
  const draft = text === null ? null : put(text)
  send("job.finish", { ...(draft ? { draft } : {}), claims, reason })
  S.done = true; S.waiting = null
}

function begin(b) {
  const g = b.goal
  S.goal = g; S.budget = b.budget; S.revision = b.revision; S.schemas = new Set(b.schemas ?? [])
  // a page that was made and checked before an interruption is not made again
  if (g.staged) { S.staged = g.staged; return propose("site.preview", g.staged) }
  if (g.type === "site") return ask(sitePrompt(g), S.schemas.has("site.v1") ? "site.v1" : "text", 220 + g.count * 220)
  chat(true)
}

function chat(withHistory) {
  const g = S.goal
  const history = !withHistory ? [] : (g.history ?? []).slice(-8).filter((m) => ["user", "assistant"].includes(m.role)).map((m) => ({ role: m.role, content: String(m.content).slice(0, 2000) }))
  ask([{ role: "system", content: CHAT_SYSTEM(g) }, ...history, { role: "user", content: g.text }], "text", 768)
}

function answered(stop) {
  const text = S.answer.trim(), g = S.goal
  // too long with the earlier conversation: once more without it
  if (stop === "error" && !text && g.type === "chat" && g.history?.length && !S.short) { S.short = true; return chat(false) }
  if (stop === "error") return finish([], "model_error", text || null)
  if (g.type !== "site") return finish(text ? ["answer.text"] : [], text ? (stop === "length" ? "length" : "answered") : "empty", text || null)
  const { doc, problems } = readSite(text, g, { lines: S.lines })
  if (stop === "length") problems.unshift("it was cut off before the end")
  if (!problems.length) { S.doc = doc; return propose("site.stage", put(JSON.stringify(doc))) }
  if (S.repairs >= S.budget.repairs) return finish([], "unusable_answer", text || null)
  S.repairs++
  // the same unusable answer again: asking the same way will not change it
  if (S.last === text || S.repairs === S.budget.repairs) { S.lines = true; S.last = text; return ask(linesPrompt(g), "text", 200 + g.count * 160) }
  S.last = text
  ask(repairPrompt(g, text, problems), S.schemas.has("site.v1") ? "site.v1" : "text", 220 + g.count * 220)
}

function told(body) {
  const { verb } = S.waiting, need = new Set(S.goal.zip ? ["site.zip"] : [])
  S.waiting = null
  if (body.revision) S.revision = body.revision
  if (verb === "project.inspect") return S.doc ? propose("site.stage", put(JSON.stringify(S.doc))) : finish([], "no_document")
  if (body.outcome === "OK") {
    if (verb === "site.stage") { S.staged = body.output; return propose("site.preview", S.staged) }
    if (verb === "site.preview" && need.size) return propose("zip.request", S.staged)
    return finish(["site.items", "site.page", ...(S.goal.title ? ["site.title"] : []), "site.preview", ...need], "complete")
  }
  // the project moved on while the model was writing: look again, once
  if (body.error === "STALE_REVISION" && !S.looked) { S.looked = true; return propose("project.inspect") }
  // the host found something this reading missed: that is a repair, not a new job
  if (verb === "site.stage" && body.outcome === "FAILED" && S.repairs < S.budget.repairs) {
    S.repairs++
    return ask(repairPrompt(S.goal, JSON.stringify(S.doc), [body.detail || body.error || "the page did not pass the check"]), S.schemas.has("site.v1") ? "site.v1" : "text", 220 + S.goal.count * 220)
  }
  finish(S.staged ? ["site.items", "site.page"] : [], body.outcome === "DENIED" ? "denied" : body.outcome === "UNCERTAIN" ? "uncertain" : "failed")
}

export function handle(f) {
  if (f?.v !== PROTOCOL) throw new Error("UNSUPPORTED_VERSION")
  if (![f.id, f.job, f.project].every(idOk)) throw new Error("BAD_ID")
  if (f.kind === "job.start") {
    S = { job: f.job, project: f.project, goalVersion: f.goalVersion, generation: f.generation, in: f.seq, out: 0, queue: [], drafts: 0, proposals: 0, repairs: 0, answer: "", chunk: 0, last: null, lines: false }
    if (f.seq !== 1) throw new Error("BAD_SEQUENCE")
    begin(f.body)
    return S.queue.splice(0)
  }
  // anything about another job, an older generation or a finished one is late
  if (!S || f.job !== S.job || f.generation !== S.generation || f.goalVersion !== S.goalVersion || S.done) return []
  if (f.seq !== S.in + 1) throw new Error("BAD_SEQUENCE")
  S.in = f.seq
  const b = f.body
  if (f.kind === "job.cancel") { S.done = true; S.waiting = null; return [] }
  if (f.kind === "model.chunk" && S.waiting?.kind === "model" && b.replyTo === S.waiting.id) {
    if (b.index !== S.chunk++) throw new Error("BAD_CHUNK")
    S.answer += b.text
    if (b.final) { S.waiting = null; answered(b.stop ?? "stop") }
  } else if (f.kind === "tool.result" && S.waiting?.kind === "tool" && b.replyTo === S.waiting.id) told(b)
  return S.queue.splice(0)
}

export const understand = (text) => JSON.stringify(understandRequest(String(text)))
export const step = (json) => handle(JSON.parse(json)).map((f) => JSON.stringify(f)).join("\n")
