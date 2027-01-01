/**
 * Alfa — bring the data of its older self (forge, in ~/.forge) into Alfa's
 * folder: on the first start (openOldData), or with `alfa data migrate`.
 *
 * Copy, verify, then switch: the new folder is used only once every file in
 * it was checked against the old one. MOVED_FILE in the new folder says
 * "copying" until then, so an interrupted copy is finished on the next start
 * and never mistaken for a whole one.
 *
 *   - every file is COPIED; nothing already in the new folder is overwritten
 *     (a file that exists there with different bytes is a conflict, listed)
 *   - config.json: its API keys go to the keys file (a key already there
 *     wins); the rest becomes the new config.json if there is none yet
 *   - runtime/ and compile-cache/ are rebuildable caches: not copied
 *   - symlinks are not followed and not copied (listed)
 *   - ~/.forge is never deleted on Alfa's own initiative. With removeOld
 *     (`--remove-old`) it is, ONLY when every file in it was verified copied:
 *     the same bytes are at the destination now, or were when it was copied
 *     (MOVED_FILE keeps the hashes, so using Alfa since then is no conflict);
 *     otherwise nothing is deleted and the report says why
 */
import fs from "node:fs"
import path from "node:path"
import crypto from "node:crypto"
import { collectKeys, withoutKeys, readKeysFile, keysFileBody, chooseDataDir, keysFilePath, legacyKeysFilePath, legacyDataDir, readMoved, MOVED_FILE } from "./datadir.js"
import { writeStateFile } from "./securefs.js"

const CACHES = new Set(["runtime", "compile-cache"])
const hashOf = (file) => crypto.createHash("sha256").update(fs.readFileSync(file)).digest("hex")

/** Copy through a side file: a copy cut short never looks like the whole file. */
function copyWhole(src, dst) {
  const part = `${dst}.part-${process.pid}`
  try {
    fs.copyFileSync(src, part)
    try { fs.chmodSync(part, fs.statSync(src).mode & 0o777) } catch { /* best effort */ }
    if (!sameBytes(src, part)) return false
    fs.renameSync(part, dst)
    return true
  } finally { fs.rmSync(part, { force: true }) }
}

function sameBytes(a, b) {
  try {
    const sa = fs.statSync(a), sb = fs.statSync(b)
    if (sa.size !== sb.size) return false
    return fs.readFileSync(a).equals(fs.readFileSync(b))
  } catch { return false }
}

function walk(dir, rel = "", out = []) {
  for (const e of fs.readdirSync(path.join(dir, rel), { withFileTypes: true })) {
    const r = rel ? path.join(rel, e.name) : e.name
    if (!rel && CACHES.has(e.name)) { out.push({ rel: r, kind: "cache" }); continue }
    if (e.isSymbolicLink()) out.push({ rel: r, kind: "symlink" })
    else if (e.isDirectory()) walk(dir, r, out)
    else if (e.isFile()) out.push({ rel: r, kind: "file" })
  }
  return out
}

/**
 * Copy `from` into `to`. Returns what happened; throws only when `from`
 * cannot be read at all. `resume`: `to` holds nothing but an earlier,
 * unfinished copy, so a file that differs is taken from `from` again.
 */
export function migrateLegacyData({ from, to, keysFile = null, oldKeysFile = null, removeOld = false, resume = false } = {}) {
  const r = { from, to, keysFile, copied: [], existing: [], conflicts: [], skipped: [], keysMoved: 0, keysKept: 0, configWritten: false, removed: false, why: null }
  if (!from || !to || path.resolve(from) === path.resolve(to)) { r.why = "the old and new folders are the same"; return r }
  if (!fs.existsSync(from)) { r.why = `nothing to migrate: ${from} does not exist`; return r }
  fs.mkdirSync(to, { recursive: true, mode: 0o700 })
  const before = readMoved(to)
  const verified = before?.from === path.resolve(from) ? { ...(before.files ?? {}) } : {} // rel → hash of what was copied

  for (const item of walk(from)) {
    const src = path.join(from, item.rel), dst = path.join(to, item.rel)
    if (item.kind !== "file") { r.skipped.push(`${item.rel} (${item.kind})`); continue }
    if (item.rel === "config.json") {
      let cfg = null
      try { cfg = JSON.parse(fs.readFileSync(src, "utf8")) } catch { r.conflicts.push("config.json (not valid JSON — left in place)"); continue }
      const was = hashOf(src)
      if (keysFile) {
        const keys = collectKeys(cfg)
        const have = readKeysFile(keysFile).keys
        const merged = { ...have }
        for (const [p, v] of Object.entries(keys)) { if (have[p]) r.keysKept++; else { merged[p] = v; r.keysMoved++ } }
        if (r.keysMoved) { fs.mkdirSync(path.dirname(keysFile), { recursive: true, mode: 0o700 }); writeStateFile(keysFile, keysFileBody(merged)) }
        cfg = withoutKeys(cfg)
      }
      if (fs.existsSync(dst)) r.existing.push("config.json (the new folder already has one; its settings were kept)")
      else { writeStateFile(dst, JSON.stringify(cfg, null, 2) + "\n"); r.configWritten = true; r.copied.push("config.json") }
      verified["config.json"] = was
      continue
    }
    // copied then, and deleted in the new folder since: it stays deleted
    if (!resume && !fs.existsSync(dst) && verified[item.rel] && verified[item.rel] === hashOf(src)) { r.existing.push(item.rel); continue }
    if (fs.existsSync(dst) && !resume) {
      if (sameBytes(src, dst)) { r.existing.push(item.rel); verified[item.rel] = hashOf(src) }
      else if (verified[item.rel] && verified[item.rel] === hashOf(src)) r.existing.push(item.rel) // copied then, used since
      else r.conflicts.push(item.rel)
      continue
    }
    if (resume && sameBytes(src, dst)) { r.existing.push(item.rel); verified[item.rel] = hashOf(src); continue }
    fs.mkdirSync(path.dirname(dst), { recursive: true, mode: 0o700 })
    if (!copyWhole(src, dst)) { r.conflicts.push(`${item.rel} (copy did not verify)`); continue }
    verified[item.rel] = hashOf(src)
    r.copied.push(item.rel)
  }
  if (!r.conflicts.length) writeStateFile(path.join(to, MOVED_FILE), JSON.stringify({ state: "done", from: path.resolve(from), at: new Date().toISOString(), files: verified }, null, 1) + "\n")

  if (removeOld) {
    const blockers = r.conflicts.length ? `${r.conflicts.length} conflict(s)` : r.skipped.some((x) => / \(symlink\)$/.test(x)) ? "symlinks that were not copied" : null
    if (blockers) r.why = `${from} was NOT removed: ${blockers} — resolve them, then run again`
    else {
      fs.rmSync(from, { recursive: true, force: true }); r.removed = true
      // the keys under the old name, once every one of them is in the new file
      if (oldKeysFile && keysFile && path.resolve(oldKeysFile) !== path.resolve(keysFile)) {
        const now = readKeysFile(keysFile).keys, was = readKeysFile(oldKeysFile)
        if (was.exists && !was.error && Object.entries(was.keys).every(([p]) => now[p])) { fs.rmSync(oldKeysFile, { force: true }); try { fs.rmdirSync(path.dirname(oldKeysFile)) } catch { /* not empty */ } }
      }
    }
  }
  return r
}

// ---- the first start ----------------------------------------------------------

/** What makes a data folder somebody's: settings, memory, chats or projects. */
const OWN = ["config.json", "memory.md", "sessions", "projects"]
const inUse = (dir) => OWN.some((f) => { try { const s = fs.statSync(path.join(dir, f)); return s.isDirectory() ? fs.readdirSync(path.join(dir, f)).length > 0 : s.size > 0 } catch { return false } })
const alive = (pid) => { try { process.kill(pid, 0); return true } catch (e) { return e?.code === "EPERM" } }
const pause = (ms) => Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms)
const freeBytes = (dir) => { try { const s = fs.statfsSync(dir); return s.bavail * s.bsize } catch { return Infinity } }

/**
 * Before anything reads the data folder: if this is the first start under the
 * name Alfa and ~/.forge holds data, copy it over. Runs in the boot shim.
 *
 * Nothing happens when you chose the place yourself (ALFA_HOME …), when the
 * new folder is already in use, or when there is nothing old. When the copy
 * cannot be made, `use` is the old folder: this process works there, and the
 * next start tries again.
 * @returns {{ moved: boolean, files: number, from: string|null, to: string|null, use: string|null, why: string|null }}
 */
export function openOldData({ env = process.env, to = null, keysFile = undefined, installDataDir, waitMs = 60000, onStart = null } = {}) {
  const none = { moved: false, files: 0, from: null, to: null, use: null, why: null }
  if (!to && ["FORGE_HOME", "FORGE_DATA_DIR", "FORGE_CONFIG"].some((k) => String(env[k] ?? "").trim())) return none
  const from = legacyDataDir(env)
  if (!to) {
    const c = chooseDataDir(env, installDataDir ? { installDataDir } : {})
    to = c.source === "fallback" ? path.join(path.dirname(from), ".alfa") : c.dir
  }
  if (keysFile === undefined) {
    keysFile = keysFilePath(env)
    // the keys alone: an install that already keeps its data here
    const old = legacyKeysFilePath(env)
    if (keysFile && old && !fs.existsSync(keysFile) && fs.existsSync(old)) {
      try { fs.mkdirSync(path.dirname(keysFile), { recursive: true, mode: 0o700 }); copyWhole(old, keysFile); fs.chmodSync(keysFile, 0o600) } catch { /* still read from the old place */ }
    }
  }
  if (path.resolve(from) === path.resolve(to) || !inUse(from)) return none
  const marker = path.join(to, MOVED_FILE)
  let state = readMoved(to)
  // another Alfa is copying right now: let it finish
  for (let t = 0; state?.state === "copying" && state.pid !== process.pid && alive(state.pid) && Date.now() - Date.parse(state.at) < 600000 && t < waitMs; t += 250) { pause(250); state = readMoved(to) }
  if (state?.state === "done" || (!state && inUse(to))) return none
  const files = walk(from).filter((x) => x.kind === "file")
  onStart?.({ files: files.length, from, to })
  try {
    fs.mkdirSync(to, { recursive: true, mode: 0o700 })
    const need = files.reduce((n, x) => n + fs.statSync(path.join(from, x.rel)).size, 0)
    if (freeBytes(to) < need * 1.1 + 1e6) throw new Error(`not enough free space: ${Math.ceil(need / 1e6)} MB are needed`)
    writeStateFile(marker, JSON.stringify({ state: "copying", from: path.resolve(from), at: new Date().toISOString(), pid: process.pid }) + "\n")
    const r = migrateLegacyData({ from, to, keysFile, resume: true })
    if (r.conflicts.length) throw new Error(r.conflicts[0])
    return { moved: true, files: r.copied.length + r.existing.length, from, to, use: null, why: null }
  } catch (e) {
    return { moved: false, files: 0, from, to, use: from, why: String(e?.message ?? e) }
  }
}

export function formatMigration(r) {
  const out = []
  if (r.why && !r.copied.length && !r.existing.length && !r.conflicts.length) return r.why
  out.push(`migrated ${r.from} → ${r.to}`)
  out.push(`  copied     ${r.copied.length} file(s)`)
  if (r.existing.length) out.push(`  already    ${r.existing.length} identical or kept in the new folder`)
  if (r.keysFile) out.push(`  api keys   ${r.keysMoved} moved to ${r.keysFile}${r.keysKept ? ` (${r.keysKept} already there, kept)` : ""}`)
  if (r.skipped.length) out.push(`  skipped    ${r.skipped.join(", ")}`)
  for (const c of r.conflicts.slice(0, 20)) out.push(`  conflict   ${c}`)
  if (r.removed) out.push(`  removed    ${r.from}`)
  else if (r.why) out.push(`  ${r.why}`)
  else out.push(`  ${r.from} is still there — remove it with: alfa data migrate --remove-old`)
  return out.join("\n")
}
