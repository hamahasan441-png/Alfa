/**
 * Alfa — SDKs in Alfa's own folder (plan 3.1, increment 8a; zero dependencies).
 *
 *   <data>/sdks/<tool>/<version>/   one installed SDK, with alfa-sdk.json
 *
 * sdkneeds.js reads what a project asks for, sdksources.js asks the publisher
 * for one exact version, and this file installs it after a person's yes:
 * download, checksum, unpack beside the others, try it, then switch it on.
 * Nothing outside that folder changes, so removing the folder removes them.
 */
import path from "node:path"
import { spawnSync } from "node:child_process"
import { lazyBuiltin, loadBuiltin } from "./lazybuiltin.js"
import { DEFAULT_DIR } from "./config.js"
import { childEnv } from "./childenv.js"
import { projectNeeds, satisfies, compareVersions, parts, isStable, SDK_NAMES } from "./sdkneeds.js"
const fs = loadBuiltin("fs")
const crypto = lazyBuiltin("crypto")
const zlib = lazyBuiltin("zlib")

export const SDK_DIR = path.join(DEFAULT_DIR, "sdks")
export const DEFAULT_MAX_GB = 10
const META = "alfa-sdk.json"
const WIN = process.platform === "win32"
/** Unpacked, an SDK is about this many times its download. */
const GROWS = 4

const MB = (n) => (n == null ? "unknown size" : n >= 1e9 ? `${(n / 1e9).toFixed(1)} GB` : `${Math.max(1, Math.round(n / 1e6))} MB`)
export const sizeText = MB

// ---- what is installed ------------------------------------------------------------
export const hasSdks = () => { try { return fs.existsSync(SDK_DIR) } catch { return false } }

export function listSdks() {
  const out = []
  let tools = []
  try { tools = fs.readdirSync(SDK_DIR).filter((t) => SDK_NAMES[t]) } catch { return out }
  for (const tool of tools) for (const v of (() => { try { return fs.readdirSync(path.join(SDK_DIR, tool)) } catch { return [] } })()) {
    try { const dir = path.join(SDK_DIR, tool, v); out.push({ ...JSON.parse(fs.readFileSync(path.join(dir, META), "utf8")), tool, version: v, dir }) } catch { /* half an install is not an SDK */ }
  }
  return out.sort((a, b) => a.tool.localeCompare(b.tool) || compareVersions(b.version, a.version))
}
/** Alfa's own SDK that fits a need: the newest finished one. */
export const installedFor = (need, all = listSdks()) => all.filter((s) => s.tool === need.tool && satisfies(s.version, need.range)).sort((a, b) => Number(isStable(b.version)) - Number(isStable(a.version)) || compareVersions(b.version, a.version))[0] ?? null

const jdkHome = (dir) => (fs.existsSync(path.join(dir, "Contents", "Home")) ? path.join(dir, "Contents", "Home") : dir)
const binOf = { node: (d) => (WIN ? d : path.join(d, "bin")), python: (d) => (WIN ? d : path.join(d, "bin")), jdk: (d) => path.join(jdkHome(d), "bin"), android: (d) => path.join(d, "platform-tools") }
/** The folders and variables that make one SDK the one in use. */
export function sdkEnv(s) {
  const bin = (binOf[s.tool] ?? ((d) => path.join(d, "bin")))(s.dir)
  const env = s.tool === "jdk" ? { JAVA_HOME: jdkHome(s.dir) } : s.tool === "android" ? { ANDROID_HOME: s.dir, ANDROID_SDK_ROOT: s.dir } : s.tool === "go" ? { GOROOT: s.dir, GOTOOLCHAIN: "local" } : {}
  return { bin, env }
}

const ASK = { node: ["node", ["--version"]], python: [WIN ? "python" : "python3", ["--version"]], jdk: ["javac", ["-version"]], gradle: ["gradle", ["--version"]], go: ["go", ["version"]], rust: ["rustc", ["--version"]], android: ["adb", ["--version"]] }
function askVersion(tool, env) {
  const [cmd, args] = ASK[tool]
  const r = spawnSync(cmd, args, { env, encoding: "utf8", timeout: 60_000, shell: WIN })
  const text = `${r.stdout ?? ""}\n${r.stderr ?? ""}`
  const v = (tool === "gradle" ? /Gradle (\d[\w.-]*)/ : tool === "go" ? /go(\d[\d.]*\S*)/ : /(\d+(?:\.\d+)+(?:_\d+)?|\d{2,})/).exec(text.replace(/^Picked up .*$/gm, ""))?.[1] ?? null
  return { ok: !r.error && r.status === 0, version: v ? v.replace(/^1\.(\d+)\..*/, tool === "jdk" ? "$1" : "$&") : null, error: r.error?.message ?? (r.status === 0 ? "" : text.trim().split("\n").pop()) }
}
const onPath = (cmd, env = process.env) => String(env.PATH ?? "").split(path.delimiter).filter((d) => d && !d.startsWith(SDK_DIR)).some((d) => [cmd, `${cmd}.exe`, `${cmd}.cmd`].some((n) => { try { fs.accessSync(path.join(d, n), fs.constants.X_OK); return true } catch { return false } }))
const withoutOurs = (base = process.env) => ({ ...base, PATH: String(base.PATH ?? "").split(path.delimiter).filter((d) => !d.startsWith(SDK_DIR)).join(path.delimiter) })

/** The computer's own SDK for a need: { version, where } or null. */
export function systemFor(need) {
  if (need.tool === "android") {
    const home = [process.env.ANDROID_HOME, process.env.ANDROID_SDK_ROOT].find((h) => h && !h.startsWith(SDK_DIR))
    return home && fs.existsSync(path.join(home, "platforms", `android-${parts(need.range)[0]}`)) ? { version: need.range, where: home } : null
  }
  const env = withoutOurs()
  if (!onPath(ASK[need.tool][0], env)) return null
  const r = askVersion(need.tool, childEnv({}, env))
  return r.ok && r.version ? { version: r.version, where: "this computer" } : null
}

/** What the project asks for, and what answers it. */
export function sdkStatus(cwd = process.cwd()) {
  const all = listSdks(), asked = new Map()
  return projectNeeds(cwd).map((n) => {
    const mine = installedFor(n, all)
    if (mine) return { ...n, state: "alfa", version: mine.version }
    if (n.tool !== "android" && !asked.has(n.tool)) asked.set(n.tool, systemFor(n))
    const sys = n.tool === "android" ? systemFor(n) : asked.get(n.tool)
    if (sys && satisfies(sys.version, n.range)) return { ...n, state: "computer", version: sys.version }
    if (n.wrapper) return { ...n, state: "wrapper", version: n.range }
    return { ...n, state: "missing", found: sys?.version ?? null }
  })
}

/**
 * For a run: put Alfa's SDKs that fit this project first on PATH, and name
 * what it asks for that is nowhere. Starts no program and asks no network.
 * { using: [{tool,version,from}], missing: [need] }
 */
export function useProjectSdks(cwd = process.cwd(), env = process.env) {
  const all = hasSdks() ? listSdks() : []
  const using = [], missing = [], bins = []
  // one version per SDK: the need nearest to this folder decides
  const needs = projectNeeds(cwd, { depth: all.length ? 2 : 0 }).filter((n, i, a) => a.findIndex((x) => x.tool === n.tool) === i)
  for (const n of needs) {
    const s = installedFor(n, all)
    if (s) {
      const e = sdkEnv(s)
      bins.push(e.bin); Object.assign(env, e.env)
      using.push({ tool: n.tool, version: s.version, from: n.from })
    } else if (n.dir === cwd && !n.wrapper && n.tool !== "android" && !onPath(ASK[n.tool][0], env) && !(n.tool === "python" && onPath("python", env))) missing.push(n)
  }
  if (bins.length) env.PATH = [...new Set([...bins, ...String(env.PATH ?? "").split(path.delimiter).filter((d) => d && !d.startsWith(SDK_DIR))])].join(path.delimiter)
  return { using, missing }
}
/** The same in a sentence each, for the person and for the model. */
export function sdkNotes({ using, missing }) {
  return [
    ...(using.length ? [`using ${using.map((u) => `${SDK_NAMES[u.tool]} ${u.version}`).join(", ")} from Alfa's own folder`] : []),
    ...missing.map((n) => `this project asks for ${SDK_NAMES[n.tool]}${n.range ? ` ${n.range}` : ""} (${n.from}) and it is not on this computer — alfa sdk install ${n.tool}`),
  ]
}

// ---- disk ------------------------------------------------------------------------
export function folderBytes(dir) {
  let n = 0
  const walk = (d) => { for (const e of (() => { try { return fs.readdirSync(d, { withFileTypes: true }) } catch { return [] } })()) { const f = path.join(d, e.name); if (e.isDirectory()) walk(f); else { try { n += fs.lstatSync(f).size } catch { } } } }
  walk(dir)
  return n
}
const limitOf = (config) => { const g = Number(config?.sdk?.maxGB); return (g > 0 ? g : DEFAULT_MAX_GB) * 1e9 }
/** Would it fit? { ok, error } — asked before anything is downloaded. */
export function roomFor(offer, { config } = {}) {
  const need = (offer.size ?? 300e6) * (1 + GROWS), used = listSdks().reduce((n, s) => n + (s.bytes ?? 0), 0), limit = limitOf(config)
  if (used + (offer.size ?? 300e6) * GROWS > limit) return { ok: false, error: `it needs about ${MB((offer.size ?? 300e6) * GROWS)} and Alfa's SDKs already use ${MB(used)} of ${MB(limit)} — remove one (alfa sdk remove <name>) or raise the limit (alfa config set sdk.maxGB 20)` }
  try { fs.mkdirSync(DEFAULT_DIR, { recursive: true }); const st = fs.statfsSync(DEFAULT_DIR); const free = st.bavail * st.bsize; if (free < need) return { ok: false, error: `it needs about ${MB(need)} while installing and the disk has ${MB(free)} free` } } catch { /* free space unknown here */ }
  return { ok: true }
}

// ---- unpack ------------------------------------------------------------------------
function untar(file, into) {
  const r = spawnSync("tar", ["-xzf", file, "-C", into, "--strip-components=1"], { encoding: "utf8", timeout: 600_000, env: childEnv() })
  if (r.error || r.status !== 0) throw new Error(`unpacking failed: ${r.error?.code === "ENOENT" ? "this computer has no tar command" : (r.stderr || r.error?.message || "").trim().split("\n")[0]}`)
}
/** Unpack a .zip, without its outer folder. Names and links that leave `into` are refused. */
export function unzip(file, into) {
  const b = fs.readFileSync(file)
  let e = b.length - 22
  while (e >= 0 && b.readUInt32LE(e) !== 0x06054b50) e--
  if (e < 0) throw new Error("it is not a zip file")
  const count = b.readUInt16LE(e + 10), links = []
  let p = b.readUInt32LE(e + 16)
  for (let i = 0; i < count; i++) {
    if (b.readUInt32LE(p) !== 0x02014b50) throw new Error("the zip's list of files is damaged")
    const method = b.readUInt16LE(p + 10), packed = b.readUInt32LE(p + 20), size = b.readUInt32LE(p + 24), nl = b.readUInt16LE(p + 28), xl = b.readUInt16LE(p + 30), cl = b.readUInt16LE(p + 32), mode = b.readUInt32LE(p + 38) >>> 16, at = b.readUInt32LE(p + 42)
    const name = b.toString("utf8", p + 46, p + 46 + nl).replace(/\\/g, "/")
    p += 46 + nl + xl + cl
    const rel = name.split("/").slice(1)
    if (!rel.filter(Boolean).length) continue
    if (rel.includes("..") || /^[/\\]|^[a-z]:/i.test(name)) throw new Error(`the zip holds a path that leaves its folder: ${name}`)
    const out = path.join(into, ...rel)
    if (name.endsWith("/")) { fs.mkdirSync(out, { recursive: true }); continue }
    const start = at + 30 + b.readUInt16LE(at + 26) + b.readUInt16LE(at + 28), raw = b.subarray(start, start + packed)
    const data = method === 0 ? raw : method === 8 ? zlib.inflateRawSync(raw, { maxOutputLength: Math.max(1, size) }) : null
    if (!data || data.length !== size) throw new Error(`the zip's file ${name} is damaged`)
    if ((mode & 0o170000) === 0o120000) { links.push([out, data.toString("utf8")]); continue }
    fs.mkdirSync(path.dirname(out), { recursive: true })
    fs.writeFileSync(out, data, { mode: mode & 0o111 ? 0o755 : 0o644 })
  }
  // links last, so no file is ever written through one
  for (const [out, to] of links) {
    const real = path.resolve(path.dirname(out), to)
    if (path.isAbsolute(to) || !(real + path.sep).startsWith(into + path.sep)) throw new Error(`the zip holds a link that leaves its folder: ${path.basename(out)}`)
    fs.mkdirSync(path.dirname(out), { recursive: true }); fs.symlinkSync(to, out)
  }
}

/** The hash Android's own tools look for once its licence has been accepted. */
export const androidLicenceHash = (text) => crypto.createHash("sha1").update(String(text).replace(/(?<=\s)[ \t]*/g, "").replace(/(?<!\n)\n(?!\n)/g, " ").replace(/ +/g, " ").trim()).digest("hex")

function place(offer, file, archive, dir, tmp) {
  const zip = /\.zip$/i.test(file.url)
  if (file.shape === "rust") {
    // each Rust package lists its parts; copying them is all its installer does
    const un = path.join(tmp, "part"); fs.rmSync(un, { recursive: true, force: true }); fs.mkdirSync(un)
    untar(archive, un)
    for (const part of fs.readFileSync(path.join(un, "components"), "utf8").split("\n").map((s) => s.trim()).filter(Boolean)) {
      if (!/^[\w.-]+$/.test(part)) throw new Error("the Rust package lists a part with an unexpected name")
      for (const e of fs.readdirSync(path.join(un, part))) if (e !== "manifest.in") fs.cpSync(path.join(un, part, e), path.join(dir, e), { recursive: true, verbatimSymlinks: true })
    }
    return
  }
  const into = file.into ? path.join(dir, ...file.into.split("/")) : dir
  fs.mkdirSync(into, { recursive: true })
  if (zip) unzip(archive, into); else untar(archive, into)
  if (offer.tool === "android") {
    // what Gradle reads to know which package this is
    const body = String(file.xml ?? ""), grab = (t) => new RegExp(`<${t}[\\s\\S]*?</${t}>|<${t}[^>]*/>`).exec(body)?.[0] ?? ""
    const kind = /platforms;/.test(file.pkg) ? ' xmlns:sdk="http://schemas.android.com/sdk/android/repo/repository2/03"' : ' xmlns:generic="http://schemas.android.com/repository/android/generic/02"'
    fs.writeFileSync(path.join(into, "package.xml"), `<?xml version="1.0" encoding="UTF-8"?><common:repository xmlns:common="http://schemas.android.com/repository/android/common/02"${kind} xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><localPackage path="${file.pkg}" obsolete="false">${grab("type-details").replace("sdk:genericDetailsType", "generic:genericDetailsType")}${grab("revision")}${grab("display-name")}</localPackage></common:repository>`)
  }
}

// ---- install, remove --------------------------------------------------------------
/**
 * Install an offer (sdksources.offerFor). Without `approved` nothing happens.
 * Everything is made in a side folder and moved into place at the end, so a
 * stopped, failed or wrong download leaves no trace.
 */
export async function installSdk(offer, { approved = false, config, signal, onProgress } = {}) {
  if (approved !== true) return { ok: false, error: "a person has to say yes first" }
  const dir = path.join(SDK_DIR, offer.tool, offer.version)
  if (listSdks().some((s) => s.dir === dir)) return { ok: true, already: true, dir, version: offer.version }
  const room = roomFor(offer, { config })
  if (!room.ok) return room
  const { download } = await import("./sdksources.js")
  const fresh = !fs.existsSync(SDK_DIR)
  fs.mkdirSync(SDK_DIR, { recursive: true, mode: 0o700 })
  const tmp = fs.mkdtempSync(path.join(SDK_DIR, ".new-")), made = path.join(tmp, "sdk")
  try {
    fs.mkdirSync(made)
    let before = 0
    for (const [i, f] of offer.files.entries()) {
      const archive = path.join(tmp, `a${i}`)
      await download(f, archive, { signal, onProgress: (n) => onProgress?.(before + n, offer.size) })
      before += f.size ?? 0
      place(offer, f, archive, made, tmp)
      fs.rmSync(archive, { force: true })
    }
    if (offer.licence?.id) { fs.mkdirSync(path.join(made, "licenses"), { recursive: true }); fs.writeFileSync(path.join(made, "licenses", offer.licence.id), `\n${androidLicenceHash(offer.licence.text)}`) }
    const e = sdkEnv({ tool: offer.tool, dir: made })
    const tried = askVersion(offer.tool, { ...childEnv(), ...e.env, PATH: `${e.bin}${path.delimiter}${process.env.PATH ?? ""}`, ...(offer.tool === "gradle" ? { GRADLE_USER_HOME: path.join(tmp, "g") } : {}) })
    // Gradle alone needs a JDK to answer; the others must run here
    if (!tried.ok && !(offer.tool === "gradle" && !onPath("java"))) throw new Error(`it was unpacked but does not run here: ${tried.error || "no answer"}`)
    const bytes = folderBytes(made)
    fs.writeFileSync(path.join(made, META), JSON.stringify({ tool: offer.tool, version: offer.version, range: offer.range ?? "", says: tried.version, from: offer.files.map((f) => ({ url: f.url, [f.algo]: f.sum })), licence: offer.licence?.name, buildTools: offer.buildTools, bytes, installedAt: new Date().toISOString() }, null, 2))
    fs.mkdirSync(path.dirname(dir), { recursive: true })
    fs.rmSync(dir, { recursive: true, force: true }) // only an install that never finished can be here
    fs.renameSync(made, dir)
    return { ok: true, dir, version: offer.version, bytes, says: tried.version }
  } catch (e) {
    return { ok: false, error: `${SDK_NAMES[offer.tool]} ${offer.version} was not installed — ${e?.message ?? e}` }
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true })
    if (fresh) { try { fs.rmdirSync(SDK_DIR) } catch { /* not empty: it holds the new SDK */ } }
  }
}

/** Take one version out, or every version of a tool. */
export function removeSdk(name) {
  const [tool, version] = String(name ?? "").split("@")
  const gone = listSdks().filter((s) => s.tool === tool && (!version || s.version === version))
  if (!gone.length) return { ok: false, error: `Alfa has no ${name || "such SDK"} installed — see: alfa sdk` }
  for (const s of gone) fs.rmSync(s.dir, { recursive: true, force: true })
  try { fs.rmdirSync(path.join(SDK_DIR, tool)) } catch { /* other versions stay */ }
  try { fs.rmdirSync(SDK_DIR) } catch { /* other SDKs stay */ }
  return { ok: true, gone: gone.map((s) => `${SDK_NAMES[s.tool]} ${s.version}`), bytes: gone.reduce((n, s) => n + (s.bytes ?? 0), 0) }
}

/** The range that keeps an SDK on its own line when it is updated. */
export const lineOf = (s) => (s.range && !/^\d+\.\d+\.\d+$/.test(s.range) ? s.range : s.tool === "python" ? parts(s.version).slice(0, 2).join(".") : ["node", "jdk", "android"].includes(s.tool) ? String(parts(s.version)[0]) : `>=${s.version}`)

// ---- words ------------------------------------------------------------------------
export function formatOffer(o, need = null, { bold = (s) => s, dim = (s) => s } = {}) {
  const row = (k, v) => `  ${dim(k.padEnd(9))} ${v}`
  return [
    `${bold(`${SDK_NAMES[o.tool]} ${o.version}`)}${need ? dim(`  asked for by ${need.from}${need.range ? ` (${need.range})` : ""}`) : ""}`,
    ...(o.note ? [row("note", o.note)] : []),
    row("from", o.files.length === 1 ? o.files[0].url : `${o.files.length} files from ${new URL(o.files[0].url).host}`),
    row("size", `${MB(o.size)} to download`),
    row("licence", `${o.licence.name} — ${o.licence.url}`),
    row("checksum", `${o.files[0].algo.toUpperCase().replace("SHA", "SHA-")}, as its publisher states it: ${o.files[0].sum.slice(0, 16)}…`),
    row("goes to", `${path.join(SDK_DIR, o.tool, o.version)} — nothing else on this computer changes`),
  ]
}
export function formatSdks(status, all, { config, color: { bold = (s) => s, dim = (s) => s, green = (s) => s, yellow = (s) => s } = {} } = {}) {
  const out = []
  if (status.length) {
    out.push(bold("This project asks for"))
    for (const n of status) {
      const what = `${SDK_NAMES[n.tool]}${n.range ? ` ${n.range}` : ""}`.padEnd(24)
      const says = n.state === "alfa" ? green(`✓ ${n.version}, from Alfa's folder`) : n.state === "computer" ? green(`✓ ${n.version}, on this computer`) : n.state === "wrapper" ? dim("its own gradlew brings it") : yellow(`✗ ${n.found ? `this computer has ${n.found}` : "not here"} — alfa sdk install ${n.tool}`)
      out.push(`  ${what} ${says}  ${dim(n.from)}`)
    }
  } else out.push(dim("Alfa found no SDK that this project asks for"))
  if (all.length) {
    out.push("", bold("Installed by Alfa"))
    for (const s of all) out.push(`  ${`${SDK_NAMES[s.tool]} ${s.version}`.padEnd(24)} ${MB(s.bytes)}  ${dim(s.installedAt?.slice(0, 10) ?? "")}`)
    out.push(dim(`  ${MB(all.reduce((n, s) => n + (s.bytes ?? 0), 0))} of ${MB(limitOf(config))} in ${SDK_DIR}`))
  }
  return out
}
