/**
 * Alfa — where Alfa keeps its data, and where it keeps your API keys
 * (zero dependencies, so the boot shim and the shell guard can use it too).
 *
 * EVERYTHING Alfa writes — memory, chat sessions, run journals, checkpoints,
 * per-project state, caches, downloaded skills and tools — lives in ONE
 * folder:
 *
 *   ALFA_HOME (or ALFA_DATA_DIR)      when you set it
 *   <Alfa's install folder>/data      otherwise
 *
 * so removing Alfa's folder removes all of it, and Alfa leaves nothing in
 * your home directory.
 *
 * The one exception is your provider API keys. They live in a small file
 * OUTSIDE Alfa's folder, so a reinstall still finds them:
 *
 *   ALFA_KEYS_FILE                                   when you set it
 *   $XDG_CONFIG_HOME/alfa/keys.json                  Linux / macOS
 *     (default ~/.config/alfa/keys.json)
 *   %APPDATA%\alfa\keys.json                         Windows
 *
 * When you point Alfa somewhere yourself (ALFA_HOME, ALFA_DATA_DIR or
 * ALFA_CONFIG), the keys stay in that config file, as they always did: an
 * explicit location keeps everything together.
 *
 * If Alfa's install folder cannot be written (a root-owned global npm
 * install), Alfa falls back to ~/.alfa and SAYS so (`alfa data status`,
 * and the reason travels with the choice). It never fails to start for it.
 *
 * Alfa was called forge. Its old places are still read: ~/.forge and
 * ~/.config/forge/keys.json are copied over on the first start
 * (datamigrate.js) and never deleted for you, and every ALFA_* variable has
 * its old FORGE_* name.
 */
import { loadBuiltin } from "./lazybuiltin.js"
const fs = loadBuiltin("fs") // node:fs without its ES-module wrapper (lazybuiltin.js)
import os from "node:os"
import path from "node:path"
import { fileURLToPath } from "node:url"

// ---- the names of Alfa's variables ------------------------------------------

/** Every switch a person may set. ALFA_<name> is read first, FORGE_<name> still works. */
export const ENV_NAMES = new Set(("A11Y ALLOW_PRIVATE_URLS ASCII ASSUME_YES AUTO_APPROVE BENCH_KEEP BENCH_SERIAL BENCH_TASK BLAST_RADIUS BROWSER BWRAP " +
  "COMPILE_CACHE CONFIG CRITIQUE CRITIQUE_ENFORCE DATA_DIR DEBUG DEBUG_PROMPT ENVFP FAILOVER FAST FASTWISE FORCE_OSC GOVERNOR HOME INDEX KEYS_FILE " +
  "LOCK_MODEL MCP_LAZY MCP_SAMPLING MCP_TTL_MS MENU NO_BROWSER NO_OSC PRICES PROVIDER PYTHON_AUTO_INSTALL RUN_MODE SANDBOX SECURITY_MODE SHELL " +
  "SKILLS_ALL SKILL_ALLOW_PRIVATE SKILL_FAIL_LIMIT SKILL_TTL_MS SUPERVISOR_BACKOFF_MS SUPERVISOR_MAX_RESTARTS SUPERVISOR_MIN_FREE_MB THINKING UI " +
  "UNRESTRICTED UNSHARE WORKTREE WORKTREE_WRITERS WORLD_MAX_FILES YOLO").split(" "))

/**
 * Read ALFA_* first. The value moves to the FORGE_* name the code and its
 * child processes use, and the ALFA_* one is taken out of this process: a
 * child that is handed its own FORGE_HOME must not be overruled by the
 * ALFA_HOME its parent was started with. Names Alfa does not know are left
 * alone. Returns { from: names taken, differ: names both set, differently }.
 */
export function adoptEnvNames(env = process.env) {
  const from = [], differ = []
  for (const key of Object.keys(env)) {
    const name = key.startsWith("ALFA_") ? key.slice(5) : ""
    if (!ENV_NAMES.has(name)) continue
    const value = env[key]
    delete env[key]
    if (!String(value ?? "").trim()) continue // empty: as if it was not set
    const old = env[`FORGE_${name}`]
    if (old !== undefined && old !== value) differ.push(name)
    env[`FORGE_${name}`] = value
    from.push(name)
  }
  return { from, differ }
}
/** What this process found (`alfa doctor` tells about a difference). Done on load: every reader comes later. */
export const ENV_ADOPTED = adoptEnvNames()

/** The folder forge runs from: the clone, or the installed package. */
export const INSTALL_DIR = path.dirname(fileURLToPath(import.meta.url))
/** The default data folder: inside forge's own folder. */
export const INSTALL_DATA_DIR = path.join(INSTALL_DIR, "data")

const homeOf = (env) => String(env?.HOME || "").trim() || os.homedir()

/** Where it kept everything when it was called forge (datamigrate.js copies it over). */
export function legacyDataDir(env = process.env) {
  return path.join(homeOf(env), ".forge")
}

/** In a data folder: where it was copied from, and whether that finished. */
export const MOVED_FILE = "moved-from.json"
export function readMoved(dir) {
  try { return JSON.parse(fs.readFileSync(path.join(dir, MOVED_FILE), "utf8")) } catch { return null }
}

/** The folder in your home, used when the install folder cannot be written:
 *  ~/.alfa, or ~/.forge while that is the only one there is (or the copy of it
 *  has not finished). */
export function homeDataDir(env = process.env) {
  const now = path.join(homeOf(env), ".alfa"), before = legacyDataDir(env)
  const moved = readMoved(now)
  return fs.existsSync(before) && (!fs.existsSync(now) || moved?.state === "copying") ? before : now
}

function explicitHome(env) {
  const home = String(env?.FORGE_HOME || "").trim()
  const said = (name) => (env === process.env && ENV_ADOPTED.from.includes(name) ? "ALFA_" : "FORGE_") + name
  if (home) return { dir: home, source: said("HOME") }
  const data = String(env?.FORGE_DATA_DIR || "").trim()
  if (data) return { dir: data, source: said("DATA_DIR") }
  return null
}

/** Where data lives, by the rules above, without touching the disk. */
export function resolveDataDir(env = process.env) {
  return explicitHome(env)?.dir ?? INSTALL_DATA_DIR
}

/**
 * The data folder this process will use. An explicit FORGE_HOME is used as
 * given. The install folder is created (0700) and checked for writing; if
 * that fails, a folder in your home is used and `fallback` says why.
 */
export function chooseDataDir(env = process.env, { installDataDir = INSTALL_DATA_DIR } = {}) {
  const ex = explicitHome(env)
  if (ex) return { dir: ex.dir, source: ex.source, fallback: null }
  try {
    fs.mkdirSync(installDataDir, { recursive: true, mode: 0o700 })
    fs.accessSync(installDataDir, fs.constants.W_OK)
    return { dir: installDataDir, source: "install", fallback: null }
  } catch (e) {
    return { dir: homeDataDir(env), source: "fallback", fallback: `${installDataDir} is not writable (${e?.code ?? e?.message ?? e})` }
  }
}

/**
 * The provider-keys file, or null when the keys stay in the config file
 * (an explicit FORGE_HOME / FORGE_DATA_DIR / FORGE_CONFIG). Pure.
 */
export function keysFilePath(env = process.env, { platform = process.platform, app = "alfa" } = {}) {
  const explicit = String(env?.FORGE_KEYS_FILE || "").trim()
  if (explicit) return path.resolve(explicit)
  if (explicitHome(env) || String(env?.FORGE_CONFIG || "").trim()) return null
  const home = homeOf(env)
  const base = platform === "win32"
    ? (String(env?.APPDATA || "").trim() || path.join(home, "AppData", "Roaming"))
    : (String(env?.XDG_CONFIG_HOME || "").trim() || path.join(home, ".config"))
  return path.join(base, app, "keys.json")
}

/** The same file under the old name, when there can be one: read until the new one exists. */
export function legacyKeysFilePath(env = process.env, opts = {}) {
  if (String(env?.FORGE_KEYS_FILE || "").trim()) return null
  return keysFilePath(env, { ...opts, app: "forge" })
}

// ---- splitting API keys out of a config object ------------------------------

const KEY_FIELD = "apiKey"

/**
 * Every non-empty `apiKey` in a config, by dotted path
 * ("providers.openai.apiKey"). Pure.
 */
export function collectKeys(cfg, prefix = "") {
  const out = {}
  if (!cfg || typeof cfg !== "object" || Array.isArray(cfg)) return out
  for (const [k, v] of Object.entries(cfg)) {
    const p = prefix ? `${prefix}.${k}` : k
    if (k === KEY_FIELD && typeof v === "string" && v.trim()) out[p] = v
    else if (v && typeof v === "object" && !Array.isArray(v)) Object.assign(out, collectKeys(v, p))
  }
  return out
}

/** A deep copy of the config with every `apiKey` value removed. Pure. */
export function withoutKeys(cfg) {
  if (!cfg || typeof cfg !== "object") return cfg
  if (Array.isArray(cfg)) return cfg.map(withoutKeys)
  const out = {}
  for (const [k, v] of Object.entries(cfg)) {
    if (k === KEY_FIELD && typeof v === "string") continue
    out[k] = v && typeof v === "object" ? withoutKeys(v) : v
  }
  return out
}

/** Dotted-path keys back into a nested object (to merge under a config). */
export function keysToTree(keys = {}) {
  const tree = {}
  for (const [p, v] of Object.entries(keys ?? {})) {
    if (typeof v !== "string" || !v) continue
    const parts = p.split(".")
    if (parts.at(-1) !== KEY_FIELD || parts.some((x) => !x || x === "__proto__" || x === "constructor" || x === "prototype")) continue
    let node = tree
    for (const part of parts.slice(0, -1)) node = node[part] ??= {}
    node[parts.at(-1)] = v
  }
  return tree
}

/** Read the keys file: { keys } (empty when absent or unreadable). `older`
 *  is read only while `file` does not exist. */
export function readKeysFile(file, older = null) {
  if (!file) return { keys: {}, exists: false, error: null }
  let raw
  try { raw = fs.readFileSync(file, "utf8") } catch { return older ? readKeysFile(older) : { keys: {}, exists: false, error: null } }
  try {
    const j = JSON.parse(raw)
    const keys = j && typeof j === "object" && j.keys && typeof j.keys === "object" ? j.keys : {}
    return { keys, exists: true, error: null }
  } catch (e) { return { keys: {}, exists: true, error: `not valid JSON: ${e.message}` } }
}

export const KEYS_SCHEMA = "forge.keys/1"

/** The keys file's content for a set of keys. */
export function keysFileBody(keys) {
  return JSON.stringify({ schema: KEYS_SCHEMA, note: "alfa provider API keys — kept outside Alfa's folder so a reinstall keeps them", keys }, null, 2) + "\n"
}

/** The directories an agent must never write into: Alfa's own state. */
export function forgeStateDirs({ dataDir, keysFile, older = null } = {}) {
  return [dataDir, keysFile ? path.dirname(keysFile) : null, older ? path.dirname(older) : null].filter(Boolean).map((d) => path.resolve(d))
}
