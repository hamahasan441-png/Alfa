/**
 * forge — agent context compaction (v21.1 P1).
 *
 * v20 `compactAgentHistory` did two things when the history grew: replaced
 * old tool outputs with "[tool output shrunk: N chars]" and, past a second
 * threshold, asked the model to summarise `middle.slice(2, -4)` where each
 * message had been cut to its first 400 characters. Three defects:
 *
 *   1. `slice()` on message INDEX ignores structure. An assistant message
 *      carrying tool_calls and the tool results that answer it are one unit
 *      for every provider API; cutting between them produced histories the
 *      provider rejects ("tool_call_id not found") or, worse, a dangling
 *      tool_calls entry the model answers as if the tool had never run.
 *   2. `content.slice(0, 400)` keeps the *beginning* of a tool result — the
 *      command echo / file header — and drops the part that matters: the
 *      error at the end, the exit code, the "N tests failed" line.
 *   3. The facts an agent must not lose (which files it wrote, which
 *      commands failed with what, what it decided) were entrusted entirely
 *      to a model summary, and when that call failed the catch returned the
 *      history UNCHANGED — so a context-overflow retry overflowed again.
 *
 * This module compacts by MEANING and by STRUCTURE:
 *   - the history is split into turns (assistant + its tool results);
 *   - a deterministic ledger of facts is extracted from tool calls and
 *     results (files written/edited/deleted, commands with exit codes and
 *     their error tails, blocked actions, decisions) — this never depends on
 *     a model call and is the floor of what a summary may contain;
 *   - tool outputs are shrunk head+tail so errors and exit markers survive;
 *   - old turns are folded into ONE summary message = ledger + (optional)
 *     model narrative; the tail keeps whole turns only.
 */
import { estimateTokens } from "./ui.js"
import { exitMarkerCode } from "./cmdout.js"
import { stripOldVisionParts } from "./vision.js"

const FILE_TOOLS = new Set(["write_file", "edit_file", "multi_edit", "apply_patch"])
const KEEP_TURNS_DEFAULT = 3

// v207 — EARLY OBSERVATION MASKING. Old tool outputs were only shrunk once
// the whole history reached 40% of the window (~51k tokens on a 128k model),
// so until then every earlier output was re-sent in full on every step.
// Claude Code clears older tool results at zero cost, OpenCode prunes them
// once enough can be freed, and "observation masking" (arXiv 2508.21433:
// keep reasoning and actions, mask observations older than the last M turns)
// halves cost at the same solve rate. Here: once the tool outputs OLDER than
// the last `keepTurns` turns pass `maskAfter` tokens, they are shrunk to head
// + tail + error lines — and only when that frees at least `maskMinFree`
// tokens, so the cached prefix changes in rare batches, not on every step.
export const MASK_AFTER_TOKENS = 8000
export const MASK_MIN_FREE_TOKENS = 4000
export const MASK_CHARS = 300
const MASK_LINE_CHARS = 160

/**
 * v207: one old tool output, masked. Keeps what a later step may need —
 * the fence header verbatim (the injection fence must survive), the first
 * and last lines of the output, and its error-looking lines — and drops
 * forge's own `[forge] …` hint lines, which were advice for the step that
 * already happened. A hard head/tail character cut lost exactly the error:
 * those hint lines sit at the end.
 */
export function maskObservation(text) {
  const s = String(text ?? "")
  const lines = s.split("\n")
  const header = /^\[(?:alfa|forge) tool result/.test(lines[0] ?? "") ? [lines[0]] : []
  const body = (header.length ? lines.slice(1) : lines).filter((l) => l.trim() && !/^\[(?:alfa|forge)\] /.test(l) && !/^\[tool output shrunk/.test(l))
  const cut = (l) => l.length > MASK_LINE_CHARS ? `${l.slice(0, MASK_LINE_CHARS - 1)}…` : l
  const head = body.slice(0, 2)
  const tail = body.length > 4 ? body.slice(-2) : body.slice(2)
  const mid = body.length > 4 ? body.slice(2, -2) : []
  const signals = mid.filter((l) => SIGNAL_LINE.test(l)).slice(-6)
  const out = [...header, ...head.map(cut)]
  if (mid.length) out.push(`… (${mid.length} line(s) masked${signals.length ? `; ${signals.length} error-looking kept` : ""}) …`, ...signals.map(cut))
  out.push(...tail.map(cut), `[old tool output masked from ${s.length} chars]`)
  return out.join("\n")
}

// ---------------------------------------------------------------------------
// structure
// ---------------------------------------------------------------------------

/**
 * Split messages into { head, turns, trailing }:
 *   head     — system + first user (never compacted)
 *   turns    — [{ msgs }] where a turn is an assistant message plus every
 *              tool message that answers one of its tool_calls (or a single
 *              standalone user/assistant message)
 *   trailing — tool messages whose assistant is missing (kept with the
 *              previous turn; never split off)
 */
export function splitTurns(messages) {
  const head = []
  let i = 0
  // the system prompt (when there is one) …
  if (messages[i]?.role === "system") head.push(messages[i++])
  // … and the FIRST user message: the objective and its constraints. A chat
  // history has no system message, and requiring one here folded the user's
  // objective into the summary on the first compaction (gone by the second).
  // A compaction summary is never the head — it is folded (and merged) by the
  // next compaction like any other old turn.
  if (messages[i]?.role === "user" && !isCompactionSummary(messages[i])) head.push(messages[i++])
  const turns = []
  let cur = null
  for (; i < messages.length; i++) {
    const m = messages[i]
    if (m?.role === "assistant") {
      if (cur) turns.push(cur)
      cur = { msgs: [m], ids: new Set((m.tool_calls ?? []).map((tc) => tc.id)) }
      continue
    }
    if (m?.role === "tool") {
      if (cur) { cur.msgs.push(m); continue }
      cur = { msgs: [m], ids: new Set() } // orphan tool result — keep as its own unit
      continue
    }
    // user / other → its own turn
    if (cur) turns.push(cur)
    cur = null
    turns.push({ msgs: [m], ids: new Set() })
  }
  if (cur) turns.push(cur)
  return { head, turns }
}

/** True when every assistant tool_call has a matching tool result and no tool result is orphaned. */
export function historyIsWellFormed(messages) {
  const pending = new Set()
  for (const m of messages) {
    if (m?.role === "assistant") {
      if (pending.size) return false
      for (const tc of m.tool_calls ?? []) pending.add(tc.id)
    } else if (m?.role === "tool") {
      if (!pending.has(m.tool_call_id)) return false
      pending.delete(m.tool_call_id)
    } else if (pending.size) return false
  }
  return pending.size === 0
}

// ---------------------------------------------------------------------------
// semantic shrink of a single tool output
// ---------------------------------------------------------------------------

const SIGNAL_LINE = /error|fail|exception|traceback|denied|blocked|not found|cannot|\[exit code|timed out|warning|✗|FAIL|refused|panic|fatal/i

/**
 * Shrink a tool result to ≤ `limit` chars, keeping what carries meaning:
 * the first lines (what was asked / file header), every line that looks like
 * an error or a status marker, and the LAST lines (exit code, summary).
 */
export function shrinkToolOutput(text, limit = 1200) {
  const s = String(text ?? "")
  if (s.length <= limit) return s
  const lines = s.split("\n")
  const headN = Math.min(6, lines.length)
  const tailN = Math.min(8, lines.length - headN)
  const head = lines.slice(0, headN)
  const tail = tailN > 0 ? lines.slice(lines.length - tailN) : []
  const middle = lines.slice(headN, lines.length - tailN)
  const signals = middle.filter((l) => SIGNAL_LINE.test(l)).slice(0, 12)
  let out = [...head]
  if (signals.length) out.push(`… (${middle.length} lines omitted; ${signals.length} notable kept) …`, ...signals)
  else if (middle.length) out.push(`… (${middle.length} lines omitted) …`)
  out.push(...tail)
  let joined = out.join("\n")
  if (joined.length > limit) {
    // still too big (very long lines): keep the beginning and the end
    const half = Math.floor(limit / 2) - 20
    joined = `${joined.slice(0, half)}\n… (${joined.length - 2 * half} chars omitted) …\n${joined.slice(-half)}`
  }
  return `${joined}\n[tool output shrunk from ${s.length} chars]`
}

/**
 * v96 unifywise: ONE overflow-recovery shrink (was duplicated near-verbatim
 * in chat.js and agent.js — the same semantics must never live twice).
 * Stubs ALL old tool outputs (head/tail/error-aware via shrinkToolOutput) and
 * dedupes identical ones, always keeping the most recent 6 messages intact.
 */
export function hardShrink(msgs) {
  const seen = new Map()
  return msgs.map((m, i) => {
    if (m?.role !== "tool" || typeof m.content !== "string") return m
    if (i >= msgs.length - 6) return m
    const key = m.content.slice(0, 120)
    if (seen.has(key)) return { ...m, content: "[duplicate tool output removed]" }
    seen.set(key, true)
    if (m.content.length > 600) return { ...m, content: shrinkToolOutput(m.content, 600) } // keep head/tail/errors, not a bare stub
    return m
  })
}


// ---------------------------------------------------------------------------
// deterministic fact ledger
// ---------------------------------------------------------------------------

function parseArgs(a) {
  if (a && typeof a === "object") return a
  try { return JSON.parse(String(a ?? "{}")) } catch { return {} }
}

function msgText(m) {
  const c = m?.content
  if (typeof c === "string") return c
  if (Array.isArray(c)) return c.map((p) => (typeof p === "string" ? p : p?.type === "text" ? String(p.text ?? "") : "")).filter(Boolean).join("\n")
  return ""
}

/** A summary message written by a previous compaction (agent or chat form). */
export function isCompactionSummary(m) {
  if (m?.role !== "user") return false
  const t = msgText(m).trimStart()
  return t.startsWith("(system) CONTEXT COMPACTED") || (t.startsWith("AUTO-COMPACTED") && /CONTEXT COMPACTED/.test(t))
}

// forge's own nudges and markers travel as role:"user" — they are not the
// user's instructions and must never be preserved as such.
// That includes tool output forge feeds back in a user turn — "(acquire …)"
// carries text from repository files, and keeping it as a "user instruction"
// would let a file's contents stand as an order from the user.
const SYNTHETIC_USER = /^(\(system\)|\(critique\)|\((?:alfa|forge)[:\s]|\(acquire\b|\(vision\)|\(governor|TASK NOT COMPLETE|AUTO-COMPACTED|\[agent task\]|\[requirement delta\]|Use this skill for my next requests)/

/** True for a user turn the USER wrote (not a forge nudge or a compaction summary). */
export function isUserInstruction(m) {
  if (m?.role !== "user") return false
  const t = msgText(m).trim()
  if (!t || SYNTHETIC_USER.test(t) || /CONTEXT COMPACTED/.test(t.slice(0, 80))) return false
  return true
}

const MAX_USER_INSTRUCTIONS = 12
const USER_INSTRUCTION_CHARS = 400
const LEDGER_SECTIONS = [
  ["userInstructions", /^USER INSTRUCTIONS/],
  ["files", /^FILES CHANGED SO FAR:/],
  ["commands", /^COMMANDS RUN/],
  ["errors", /^ERRORS SEEN:/],
  ["blocked", /^BLOCKED ACTIONS/],
  ["decisions", /^AGENT NOTES \/ DECISIONS:/],
]

/**
 * Parse the ledger back out of an earlier compaction summary, so the next
 * fold MERGES it instead of erasing it (a second compaction used to replace
 * the first one's files/commands/rejections with "(no … activity recorded)").
 * Returns { ledger, narrative } — empty when the text is not a summary.
 */
export function parseLedgerText(text) {
  const l = { files: new Map(), commands: [], blocked: [], errors: [], decisions: [], userInstructions: [] }
  const s = String(text ?? "")
  const at = s.indexOf("CONTEXT COMPACTED")
  if (at < 0) return { ledger: l, narrative: null }
  const nIdx = s.indexOf("\n\nNARRATIVE SUMMARY:\n", at)
  const body = nIdx >= 0 ? s.slice(at, nIdx) : s.slice(at)
  const narrative = nIdx >= 0 ? s.slice(nIdx + "\n\nNARRATIVE SUMMARY:\n".length).trim() || null : null
  let section = null
  for (const line of body.split("\n")) {
    const hdr = LEDGER_SECTIONS.find(([, re]) => re.test(line))
    if (hdr) { section = hdr[0]; continue }
    if (!section || !line.startsWith("- ")) continue
    const item = line.slice(2)
    if (section === "files") {
      const m = /^(created|edited|deleted): (.+)$/.exec(item)
      if (m) l.files.set(m[2], m[1])
    } else if (section === "commands") {
      const m = /^(ok|exit (-?\d+|\?)): ([\s\S]*)$/.exec(item)
      if (!m) continue
      const code = m[1] === "ok" ? 0 : m[2] === "?" ? null : Number(m[2])
      const arrow = m[3].indexOf(" → ")
      l.commands.push({ command: arrow >= 0 ? m[3].slice(0, arrow) : m[3], exitCode: code, tail: arrow >= 0 ? m[3].slice(arrow + 3) : "" })
    } else l[section].push(item)
  }
  return { ledger: l, narrative }
}

/** Merge an earlier ledger (older) under a newer one; bounded by renderLedger. */
function mergeLedgers(older, newer) {
  const files = new Map(older.files)
  for (const [p, a] of newer.files) { files.delete(p); files.set(p, a) }
  const uniq = (a, b) => { const seen = new Set(); const out = []; for (const x of [...a, ...b]) { if (seen.has(x)) continue; seen.add(x); out.push(x) } return out }
  return {
    files,
    commands: [...older.commands, ...newer.commands],
    blocked: uniq(older.blocked, newer.blocked),
    errors: uniq(older.errors, newer.errors),
    decisions: uniq(older.decisions, newer.decisions),
    userInstructions: uniq(older.userInstructions ?? [], newer.userInstructions ?? []),
  }
}

/**
 * Extract what must survive compaction from a set of turns. No model call.
 * @returns {{ files: Map<string,string>, commands: Array, blocked: string[], errors: string[], notes: string[], decisions: string[] }}
 */
export function extractLedger(turns) {
  const files = new Map() // path → last action
  const commands = []
  const blocked = []
  const errors = []
  const decisions = []
  const userInstructions = []
  const ledger = { files, commands, blocked, errors, decisions, userInstructions }
  for (const t of turns) {
    const byId = new Map()
    for (const m of t.msgs) if (m.role === "tool") byId.set(m.tool_call_id, String(m.content ?? ""))
    for (const m of t.msgs) {
      // an earlier compaction's summary: its ledger is history this fold must
      // carry forward, merged under what has happened since
      if (isCompactionSummary(m)) {
        const prev = parseLedgerText(msgText(m)).ledger
        const merged = mergeLedgers(prev, ledger)
        files.clear(); for (const [p, a] of merged.files) files.set(p, a)
        for (const k of ["commands", "blocked", "errors", "decisions", "userInstructions"]) ledger[k].splice(0, ledger[k].length, ...merged[k])
        continue
      }
      // what the user said after the objective — later requirements and
      // corrections — survives every fold, verbatim (bounded)
      if (isUserInstruction(m)) {
        const u = msgText(m).trim().replace(/\s+/g, " ").slice(0, USER_INSTRUCTION_CHARS)
        if (!userInstructions.includes(u)) userInstructions.push(u)
        continue
      }
      if (m.role === "assistant" && typeof m.content === "string" && m.content.trim() && !(m.tool_calls?.length)) {
        decisions.push(m.content.trim().replace(/\s+/g, " ").slice(0, 240))
      }
      for (const tc of m.tool_calls ?? []) {
        const name = tc.function?.name ?? tc.name
        const args = parseArgs(tc.function?.arguments ?? tc.args)
        const res = byId.get(tc.id) ?? ""
        const failed = /^(ERROR|BLOCKED)/.test(res)
        if (/^BLOCKED/.test(res)) blocked.push(`${name}: ${res.split("\n")[0].slice(0, 160)}`)
        else if (/^ERROR/.test(res)) errors.push(`${name}${args.path ? ` ${args.path}` : ""}: ${res.split("\n")[0].slice(0, 160)}`)
        if (FILE_TOOLS.has(name) && !failed) {
          const paths = name === "apply_patch" ? [...String(res).matchAll(/(?:updated|created|deleted|wrote)\s+([^\s,;]+)/gi)].map((m) => m[1]) : [args.path].filter(Boolean)
          for (const p of paths) files.set(String(p), name === "write_file" && /created/.test(res) ? "created" : name === "apply_patch" && /deleted/.test(res) ? "deleted" : "edited")
        }
        if (name === "bash") {
          const exit = exitMarkerCode(res) // the LAST marker is runBash's own
          const code = exit != null ? exit : failed ? null : 0
          const tailLines = res.split("\n").filter((l) => l.trim()).slice(-3).join(" | ").slice(0, 200)
          commands.push({ command: String(args.command ?? "").slice(0, 160), exitCode: code, tail: code === 0 ? "" : tailLines })
        }
      }
    }
  }
  return ledger
}

/** Render the ledger as compact text (bounded). */
export function renderLedger(l, { maxChars = 8000 } = {}) {
  const out = []
  // first, so the size cap can never cut what the user asked for
  if (l.userInstructions?.length) {
    out.push("USER INSTRUCTIONS (stated after the objective, oldest first — still in force unless a later one replaces them):")
    for (const u of l.userInstructions.slice(-MAX_USER_INSTRUCTIONS)) out.push(`- ${u}`)
  }
  if (l.files.size) {
    out.push("FILES CHANGED SO FAR:")
    for (const [p, a] of [...l.files].slice(-60)) out.push(`- ${a}: ${p}`)
  }
  if (l.commands.length) {
    out.push("COMMANDS RUN (last 25):")
    for (const c of l.commands.slice(-25)) out.push(`- ${c.exitCode === 0 ? "ok" : `exit ${c.exitCode ?? "?"}`}: ${String(c.command).replace(/\s*\n\s*/g, " ")}${c.tail ? ` → ${c.tail}` : ""}`)
  }
  if (l.errors.length) { out.push("ERRORS SEEN:"); for (const e of l.errors.slice(-15)) out.push(`- ${e}`) }
  if (l.blocked.length) { out.push("BLOCKED ACTIONS (do not retry the same way):"); for (const b of l.blocked.slice(-10)) out.push(`- ${b}`) }
  if (l.decisions.length) { out.push("AGENT NOTES / DECISIONS:"); for (const d of l.decisions.slice(-8)) out.push(`- ${d}`) }
  let text = out.join("\n")
  if (text.length > maxChars) text = text.slice(0, maxChars) + "\n… (ledger truncated)"
  return text
}

// ---------------------------------------------------------------------------
// compaction
// ---------------------------------------------------------------------------

/**
 * Compact an agent history.
 * @param messages   full history (system, user, assistant/tool turns…)
 * @param opts.window        model context window (tokens)
 * @param opts.force         compact even below the soft threshold
 * @param opts.summarize     async (digestText) → string | null — optional model narrative
 * @param opts.keepTurns     whole turns kept verbatim at the tail (default 3)
 * @returns {{ messages, changed, stats }}
 */
/**
 * v102 — the guard for the invariant this module was written to stop breaking.
 *
 * historyIsWellFormed() has been here, exported and tested, since compaction
 * was rewritten — and nothing ever called it. It checks exactly the defect
 * named at the top of this file: an assistant message carrying tool_calls and
 * the tool results answering it are ONE unit, and a history that splits them
 * is rejected by every provider ("tool_call_id not found") — which kills a
 * long run at the moment compaction was supposed to save it.
 *
 * So compaction now checks its own work. A compaction that BREAKS a
 * well-formed history is refused and the original is returned: no shrink this
 * turn is survivable, a history the provider rejects is not. A history that
 * arrived broken is left alone — compaction did not break it, and refusing
 * every compaction because of someone else's bug would be the worse failure.
 */
export function guardCompaction(before, after) {
  const beforeOk = historyIsWellFormed(before)
  if (!beforeOk) return { messages: after, refused: false, reason: "input was already malformed — not compaction's doing" }
  if (historyIsWellFormed(after)) return { messages: after, refused: false, reason: null }
  return { messages: before, refused: true, reason: "compaction produced a history with unanswered tool calls — kept the original" }
}

/**
 * v207: shrink tool outputs older than the last `keepTurns` turns once they
 * total more than `maskAfter` tokens — or return null when there is not
 * enough to free (`minFree`). Turns stay whole; only tool CONTENT changes,
 * head + tail + error lines kept (shrinkToolOutput), so a tool_call always
 * keeps its result and the facts the ledger reads survive.
 */
export function maskOldObservations(messages, { keepTurns = KEEP_TURNS_DEFAULT, maskAfter = MASK_AFTER_TOKENS, minFree = MASK_MIN_FREE_TOKENS } = {}) {
  const { head, turns } = splitTurns(messages)
  if (turns.length <= keepTurns) return null
  const tailStart = turns.length - keepTurns
  const limit = MASK_CHARS
  let oldTok = 0
  for (const t of turns.slice(0, tailStart)) for (const m of t.msgs) if (m.role === "tool" && typeof m.content === "string" && m.content.length > limit + 200) oldTok += estimateTokens(m.content)
  if (oldTok <= maskAfter) return null
  let freedChars = 0
  const out = turns.map((t, ti) => ti >= tailStart ? t : { ...t, msgs: t.msgs.map((m) => {
    if (m.role !== "tool" || typeof m.content !== "string" || m.content.length <= limit + 200) return m
    const c = maskObservation(m.content)
    if (c.length >= m.content.length) return m
    freedChars += m.content.length - c.length
    return { ...m, content: c }
  }) })
  if (estimateTokens("x".repeat(Math.max(0, freedChars))) < minFree) return null
  return { messages: [...head, ...out.flatMap((t) => t.msgs)], freedChars }
}

export async function compactHistory(messages, opts = {}) {
  const input = messages
  const r = await compactHistoryInner(messages, opts)
  const g = guardCompaction(input, r.messages)
  if (!g.refused) return r
  return { messages: g.messages, changed: false, stats: { ...r.stats, after: input.length, stage: "refused", refused: true, reason: g.reason } }
}

async function compactHistoryInner(messages, opts = {}) {
  const { window = 128000, force = false, summarize = null, keepTurns = KEEP_TURNS_DEFAULT } = opts
  const stripped = stripOldVisionParts(messages, { keep: 1 })
  const visionStripped = stripped !== messages
  messages = stripped
  const stats = { before: messages.length, after: messages.length, estTokBefore: estimateTokens(JSON.stringify(messages)), estTokAfter: 0, shrunk: 0, folded: 0, summarized: false, stage: "none" }
  const shrinkBudget = Math.floor(window * 0.40)
  const foldBudget = Math.floor(window * 0.55)
  // v207: early observation masking, below the shrink budget
  if (!force && stats.estTokBefore < shrinkBudget && opts.maskAfter !== 0) {
    const masked = maskOldObservations(messages, { keepTurns, maskAfter: opts.maskAfter ?? MASK_AFTER_TOKENS, minFree: opts.maskMinFree ?? MASK_MIN_FREE_TOKENS })
    if (masked) {
      stats.shrunk = masked.freedChars; stats.stage = "mask"; stats.after = masked.messages.length
      stats.estTokAfter = estimateTokens(JSON.stringify(masked.messages))
      return { messages: masked.messages, changed: true, stats }
    }
  }
  if (!force && stats.estTokBefore < shrinkBudget) {
    stats.estTokAfter = stats.estTokBefore
    if (visionStripped) stats.stage = "vision-strip"
    return { messages, changed: visionStripped, stats }
  }

  const { head, turns } = splitTurns(messages)
  if (!turns.length) { stats.estTokAfter = stats.estTokBefore; return { messages, changed: false, stats } }

  // stage 1 — shrink old tool outputs (head+tail+signals), keep the last turns intact
  const tailStart = Math.max(0, turns.length - keepTurns)
  const shrunkTurns = turns.map((t, ti) => ti >= tailStart ? t : { ...t, msgs: t.msgs.map((m) => {
    if (m.role !== "tool" || typeof m.content !== "string" || m.content.length <= 1200) return m
    const c = shrinkToolOutput(m.content, 1200)
    stats.shrunk += m.content.length - c.length
    return { ...m, content: c }
  }) })
  let out = [...head, ...shrunkTurns.flatMap((t) => t.msgs)]
  let est = estimateTokens(JSON.stringify(out))
  stats.stage = "shrink"
  if (!force && est < foldBudget) {
    stats.after = out.length; stats.estTokAfter = est
    return { messages: out, changed: stats.shrunk > 0, stats }
  }

  // stage 2 — fold everything before the tail into ledger (+ narrative)
  if (turns.length <= keepTurns) {
    // nothing old enough to fold; shrink the tail too rather than give up.
    // Older tail turns go to 600 chars; the LAST turn (the result the model
    // has not reacted to yet) is only touched if that was not enough.
    const lastTurnStart = out.length - turns[turns.length - 1].msgs.length
    const tighten = (msgs, from, to, limit) => msgs.map((m, i) => {
      if (i < from || i >= to || m.role !== "tool" || typeof m.content !== "string" || m.content.length <= limit) return m
      const c = shrinkToolOutput(m.content, limit)
      stats.shrunk += m.content.length - c.length
      return { ...m, content: c }
    })
    let tight = tighten(out, head.length, lastTurnStart, 600)
    let estTight = estimateTokens(JSON.stringify(tight))
    if (estTight >= foldBudget) { tight = tighten(tight, lastTurnStart, tight.length, 1200); estTight = estimateTokens(JSON.stringify(tight)) }
    if (estTight >= stats.estTokBefore) { stats.estTokAfter = stats.estTokBefore; stats.shrunk = 0; return { messages, changed: false, stats } }
    stats.after = tight.length; stats.estTokAfter = estTight; stats.stage = "shrink-tail"
    return { messages: tight, changed: true, stats }
  }
  const oldTurns = shrunkTurns.slice(0, tailStart)
  const ledger = extractLedger(oldTurns)
  const ledgerText = renderLedger(ledger)
  // the narrative of the most recent earlier summary being folded now — the
  // summarizer reads it in full, and it is carried forward when no new
  // narrative can be produced (the ledger alone would lose the story so far)
  let prevNarrative = null
  for (const t of oldTurns) for (const m of t.msgs) if (isCompactionSummary(m)) prevNarrative = parseLedgerText(msgText(m)).narrative ?? prevNarrative
  let narrative = null
  if (typeof summarize === "function") {
    try {
      const objective = head.find((m) => m.role === "user")
      const lines = objective ? [`[objective] ${msgText(objective).slice(0, 1500)}`] : []
      for (const m of oldTurns.flatMap((t) => t.msgs)) {
        if (m.role === "assistant") lines.push(`[assistant] ${m.tool_calls?.length ? `called ${m.tool_calls.map((tc) => tc.function?.name ?? tc.name).join(", ")}` : ""} ${String(m.content ?? "").slice(0, 400)}`)
        else if (m.role === "tool") lines.push(`[tool] ${shrinkToolOutput(String(m.content ?? ""), 500)}`)
        else if (isCompactionSummary(m)) lines.push(`[earlier summary] ${msgText(m).slice(0, 6000)}`)
        else if (isUserInstruction(m)) lines.push(`[user] ${msgText(m).slice(0, 1500)}`)
        else lines.push(`[${m.role}] ${msgText(m).slice(0, 400)}`)
      }
      let digest = lines.join("\n")
      // over budget: keep the beginning (objective, earlier summary) AND the
      // most recent activity — never cut the newest end off
      if (digest.length > 20000) digest = `${digest.slice(0, 7000)}\n… (${digest.length - 20000} chars of middle history omitted) …\n${digest.slice(-12900)}`
      const s = await summarize(digest)
      if (s && String(s).trim()) { narrative = String(s).trim().slice(0, 2400); stats.summarized = true }
    } catch { narrative = null }
  }
  if (!narrative && prevNarrative) narrative = prevNarrative.startsWith("(from an earlier compaction)") ? prevNarrative : `(from an earlier compaction) ${prevNarrative}`.slice(0, 2400)
  const summaryMsg = {
    role: "user",
    content: `(system) CONTEXT COMPACTED — ${oldTurns.length} earlier step(s) folded. The facts below are extracted from the actual tool calls and results; trust them over memory.\n\n${ledgerText || "(no file or command activity recorded)"}${narrative ? `\n\nNARRATIVE SUMMARY:\n${narrative}` : ""}`,
  }
  out = [...head, summaryMsg, ...shrunkTurns.slice(tailStart).flatMap((t) => t.msgs)]
  stats.folded = oldTurns.length
  stats.stage = narrative ? "fold+summary" : "fold"
  est = estimateTokens(JSON.stringify(out))
  // stage 3 — still too large (huge tail outputs): tighten the tail's tool outputs
  if (est >= foldBudget) {
    out = out.map((m, i) => {
      if (i <= head.length || m.role !== "tool" || typeof m.content !== "string" || m.content.length <= 800) return m
      const c = shrinkToolOutput(m.content, 800)
      stats.shrunk += m.content.length - c.length
      return { ...m, content: c }
    })
    est = estimateTokens(JSON.stringify(out))
    stats.stage += "+tight"
  }
  // Automatic mode invariant: compaction never returns a LARGER history. On a
  // tiny history the ledger/summary framing can outweigh what folding saved —
  // then the shrink-only form wins, and if even that is not smaller, the
  // input is returned untouched (the pressure was not caused by the history).
  // `force` (the user's /compact, a configured char cap, an overflow retry)
  // asks for the fold itself: older turns are replaced by the ledger+summary
  // even when that is not a byte win — the caller wants fewer, denser turns.
  if (!force) {
    const shrunkOnly = [...head, ...shrunkTurns.flatMap((t) => t.msgs)]
    const estShrunk = estimateTokens(JSON.stringify(shrunkOnly))
    if (estShrunk < est) { out = shrunkOnly; est = estShrunk; stats.folded = 0; stats.summarized = false; stats.stage = "shrink" }
    if (est >= stats.estTokBefore) { stats.after = messages.length; stats.estTokAfter = stats.estTokBefore; stats.stage = "none"; return { messages, changed: false, stats } }
  }
  stats.after = out.length; stats.estTokAfter = est
  return { messages: out, changed: true, stats }
}
