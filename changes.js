/**
 * Alfa — review what a run changed and keep or drop each block
 * (plan 3.1, 6b; zero dependencies).
 *
 * Before → the run's first checkpoint of each file; after → the file now.
 * A block is one unbroken stretch of changed lines. Dropping puts the old
 * lines back, byte for byte, after a checkpoint of its own — so `alfa undo`
 * takes a drop back. Keeping only marks the block as looked at.
 */
import path from "node:path"
import zlib from "node:zlib"
import { lazyBuiltin, loadBuiltin } from "./lazybuiltin.js"
import { CHECKPOINTS_DIR, listCheckpoints, snapshotBefore } from "./checkpoint.js"
import { diffLines, MAX_LINES } from "./textdiff.js"
import { projectDir } from "./memory.js"
import { writeStateFile } from "./securefs.js"
const fs = loadBuiltin("fs")
const crypto = lazyBuiltin("crypto")

const linesOf = (t) => (t === "" ? [] : t.split(/(?<=\n)/))
const keptFile = (cwd) => path.join(projectDir(cwd), "changes-kept.json")
const readKept = (cwd) => { try { return new Set(JSON.parse(fs.readFileSync(keptFile(cwd), "utf8")).kept ?? []) } catch { return new Set() } }

/** Changed blocks between two texts, and a way back for any of them. */
export function blocksBetween(before, after) {
  const a = linesOf(before), b = linesOf(after)
  if (a.length > MAX_LINES || b.length > MAX_LINES) return null
  const ops = diffLines(a, b).map((o) => ({ t: o.t, old: o.t === "+" ? "" : a[o.a], new: o.t === "-" ? "" : o.t === "=" ? a[o.a] : b[o.b], at: o.b }))
  const blocks = []
  let cur = null, line = 1
  for (const o of ops) {
    if (o.t === "=") { cur = null; line++; continue }
    if (!cur) blocks.push((cur = { n: blocks.length + 1, line, removed: [], added: [], ops: new Set() }))
    cur.ops.add(o)
    if (o.t === "-") cur.removed.push(o.old); else { cur.added.push(o.new); line++ }
  }
  return {
    blocks,
    /** The new text with the blocks in `numbers` put back as they were. */
    without(numbers) {
      const gone = new Set(numbers)
      const back = new Set(blocks.filter((x) => gone.has(x.n)).flatMap((x) => [...x.ops]))
      return ops.map((o) => (o.t === "=" ? o.new : back.has(o) ? o.old : o.new)).join("")
    },
  }
}

/** The files of a run (the newest one by default) with their blocks. */
export function runChanges(cwd = process.cwd(), { runId = null } = {}) {
  const all = listCheckpoints(cwd, 999)
  const id = runId ?? all.find((c) => c.runId && c.files?.length)?.runId ?? null
  const kept = readKept(cwd)
  const seen = new Map()
  for (const c of all.filter((x) => x.runId === id && id).reverse()) for (const f of c.files ?? []) if (!seen.has(f.path)) seen.set(f.path, { c, f })
  const files = []
  for (const [file, { c, f }] of seen) {
    const rel = path.relative(path.resolve(cwd), file)
    const item = { file, rel, created: f.created === true, removed: false, blocks: [], why: null }
    let before = "", after = ""
    try {
      if (f.tooLarge) { item.why = "too large to compare"; files.push(item); continue }
      if (!f.created) { const raw = fs.readFileSync(path.join(CHECKPOINTS_DIR, c.id, f.backup)); before = (f.gz ? zlib.gunzipSync(raw) : raw).toString("utf8") }
    } catch { item.why = "its earlier version is no longer kept"; files.push(item); continue }
    try { after = fs.readFileSync(file, "utf8") } catch { item.removed = true }
    if (item.removed && item.created) continue // made and taken away again
    if (before.includes("\0") || after.includes("\0")) { item.why = "not a text file"; files.push(item); continue }
    if (before === after && !item.removed && !item.created) continue
    const d = blocksBetween(before, after)
    if (!d) { item.why = "too large to compare"; files.push(item); continue }
    item.blocks = d.blocks.map((b) => { const id2 = crypto.createHash("sha256").update(JSON.stringify([rel, b.removed, b.added])).digest("hex").slice(0, 16); return { n: b.n, line: b.line, removed: b.removed, added: b.added, id: id2, kept: kept.has(id2) } })
    item.without = d.without
    files.push(item)
  }
  return { runId: id, files }
}

const pick = (c, name) => c.files.find((f) => f.rel === name || f.file === name) ?? (() => { const l = c.files.filter((f) => f.rel.endsWith(`/${name}`)); return l.length === 1 ? l[0] : null })()
/** "2", "1,3", "1-2" → numbers; nothing → all. */
export function blockNumbers(text, max) {
  if (!text) return Array.from({ length: max }, (_, i) => i + 1)
  const out = new Set()
  for (const p of String(text).split(",")) {
    const m = /^\s*(\d+)(?:\s*-\s*(\d+))?\s*$/.exec(p)
    if (!m) return null
    for (let i = +m[1]; i <= +(m[2] ?? m[1]); i++) { if (i < 1 || i > max) return null; out.add(i) }
  }
  return [...out].sort((a, b) => a - b)
}

export function dropBlocks(cwd, name, which = "", { runId = null } = {}) {
  const f = pick(runChanges(cwd, { runId }), String(name ?? ""))
  if (!f) return { ok: false, error: `the last run did not change "${name}"` }
  if (f.why) return { ok: false, error: `${f.rel}: ${f.why}` }
  const ns = blockNumbers(which, f.blocks.length)
  if (!ns?.length && f.blocks.length) return { ok: false, error: `${f.rel} has blocks 1 to ${f.blocks.length}` }
  const text = f.without(ns)
  const whole = ns.length === f.blocks.length
  const exists = fs.existsSync(f.file)
  const saved = snapshotBefore(exists ? [f.file] : [], cwd, exists ? [] : [f.file])
  if (!saved) return { ok: false, error: "no checkpoint could be made, so nothing was changed" }
  if (f.created && whole) fs.rmSync(f.file)
  else { const mode = exists ? fs.statSync(f.file).mode & 0o777 : 0o644; fs.mkdirSync(path.dirname(f.file), { recursive: true }); fs.writeFileSync(f.file, text, { mode }) }
  return { ok: true, file: f.rel, dropped: f.blocks.filter((b) => ns.includes(b.n)), removedFile: f.created && whole }
}

export function keepBlocks(cwd, name, which = "", { runId = null } = {}) {
  const c = runChanges(cwd, { runId })
  const files = name ? [pick(c, name)].filter(Boolean) : c.files
  if (!files.length) return { ok: false, error: name ? `the last run did not change "${name}"` : "there is nothing to keep" }
  const kept = readKept(cwd)
  let n = 0
  for (const f of files) { const ns = blockNumbers(which, f.blocks.length); if (!ns) return { ok: false, error: `${f.rel} has blocks 1 to ${f.blocks.length}` }; for (const b of f.blocks) if (ns.includes(b.n)) { kept.add(b.id); n++ } }
  writeStateFile(keptFile(cwd), JSON.stringify({ version: 1, kept: [...kept].slice(-2000) }))
  return { ok: true, blocks: n, files: files.length }
}

export function formatChanges(c, { only = null, color = {}, max = 40 } = {}) {
  const { bold = (s) => s, dim = (s) => s, green = (s) => s, red = (s) => s } = color
  const files = only ? [pick(c, only)].filter(Boolean) : c.files
  if (!files.length) return [only ? `the last run did not change "${only}"` : "the last run changed no files that are still different"]
  const out = []
  const strip = (l) => l.replace(/\r?\n$/, "")
  for (const f of files) {
    out.push(bold(f.rel) + dim(f.created ? "  new file" : f.removed ? "  removed" : "") + (f.why ? dim(`  ${f.why}`) : ""))
    for (const b of f.blocks) {
      out.push(`  ${bold(`[${b.n}]`)} line ${b.line}  ${green(`+${b.added.length}`)} ${red(`-${b.removed.length}`)}${b.kept ? green("  ✓ kept") : ""}`)
      const rows = [...b.removed.map((l) => red(`    - ${strip(l)}`)), ...b.added.map((l) => green(`    + ${strip(l)}`))]
      out.push(...rows.slice(0, max), ...(rows.length > max ? [dim(`    … ${rows.length - max} more lines`)] : []))
    }
  }
  return out
}
