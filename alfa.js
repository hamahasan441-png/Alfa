#!/usr/bin/env node
/**
 * Alfa — boot shim (Phase 4). The installed `alfa` command runs this file;
 * the older `forge` command still works and comes through forge-boot.js.
 *
 * Measured: most of the start-up time is Node compiling ~2 MB of source
 * (agent.js pulls in 114 modules). Node >= 22.1 can keep compiled code in an
 * on-disk cache; with it warm, importing the agent drops from ~160 ms to
 * ~120 ms on a 2-core box. The cache must be switched on BEFORE forge.js and
 * its imports are compiled, which is why this shim exists and is tiny.
 *
 * - Cache lives in <Alfa's data folder>/compile-cache (datadir.js: ALFA_HOME
 *   when set, else Alfa's own folder). Node checks every entry against the
 *   source, so an edited file is simply recompiled — the cache can never run
 *   stale code.
 * - ALFA_COMPILE_CACHE=0 turns it off; an explicit NODE_COMPILE_CACHE wins.
 * - On Node < 22.1 (no enableCompileCache) this is a plain pass-through.
 *
 * It is also the one moment before anything reads the data folder, so data
 * from when Alfa was called forge is brought over here (datamigrate.js).
 */
import module from "node:module"
import fs from "node:fs"
import path from "node:path"
import { chooseDataDir, legacyDataDir, legacyKeysFilePath } from "./datadir.js"

const args = process.argv.slice(2)
/** Something for a person at a terminal, never for a script or a pipe. */
const tell = (line) => { if (process.stderr.isTTY && process.stdout.isTTY && !args.some((a) => a === "--json" || a === "--json=true")) process.stderr.write(line + "\n") }

if (globalThis.__FORGE_ALIAS__) tell("note: the command is now `alfa` — `forge` keeps working")

if (!/^(data|version|help|--version|--help|-v|-h)$/.test(args[0] ?? "") && (fs.existsSync(legacyDataDir()) || fs.existsSync(legacyKeysFilePath() ?? ""))) {
  const { openOldData } = await import("./datamigrate.js")
  const r = openOldData({ onStart: ({ files, from, to }) => tell(`Alfa was called forge: copying your data, ${files} file(s), from ${from} to ${to} …`) })
  if (r.moved) tell(`done: everything was copied and checked. ${r.from} is still there; remove it with: alfa data migrate --remove-old`)
  if (r.use) {
    // nothing is lost and nothing is half-used: work in the old place for now
    process.stderr.write(`Alfa could not copy its older data (${r.why}) — using ${r.use} for now; the next start tries again\n`)
    const keys = legacyKeysFilePath()
    if (keys && fs.existsSync(keys)) process.env.FORGE_KEYS_FILE = keys
    process.env.FORGE_DATA_DIR = r.use
  }
}

if (process.env.FORGE_COMPILE_CACHE !== "0" && !process.env.NODE_COMPILE_CACHE && typeof module.enableCompileCache === "function") {
  try { module.enableCompileCache(path.join(chooseDataDir().dir, "compile-cache")) } catch { /* a cache is an optimisation, never a reason to fail */ }
}
globalThis.__FORGE_ENTRY__ = true
await import("./forge.js")
