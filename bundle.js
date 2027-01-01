/**
 * Alfa — bundles: skills, sub-agents, commands, MCP servers and hooks that
 * are installed together and leave together (plan 3.1, 6 and 6b; no deps).
 *
 *   alfa add <GitHub link | .zip | folder>   look, show, and install on a yes
 *   alfa bundles                             what is installed
 *   alfa remove <name>                       files, approvals, everything
 *
 * What is found is data. Installing makes its text parts available; each MCP
 * server and each hook in it still waits for a yes of its own. Nothing in a
 * bundle is run while looking at it or installing it.
 */
import path from "node:path"
import { lazyBuiltin, loadBuiltin } from "./lazybuiltin.js"
import { DEFAULT_DIR } from "./config.js"
import { writeStateFile } from "./securefs.js"
import { frontmatter, hookFile, partsIn, serversIn } from "./projectfiles.js"
const fs = loadBuiltin("fs")
const crypto = lazyBuiltin("crypto")

export const BUNDLES_DIR = path.join(DEFAULT_DIR, "bundles")
const INDEX = path.join(BUNDLES_DIR, "index.json")
export const MAX_BUNDLE_FILES = 3000
export const MAX_BUNDLE_BYTES = 64 * 1024 * 1024
const isFile = (f) => { try { return fs.statSync(f).isFile() } catch { return false } }
const isDir = (f) => { try { return fs.statSync(f).isDirectory() } catch { return false } }
const json = (f) => { try { return JSON.parse(fs.readFileSync(f, "utf8")) } catch { return null } }
const slug = (s) => String(s ?? "").toLowerCase().replace(/^@/, "").replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 48)
const MANIFESTS = [".claude-plugin/plugin.json", ".cursor-plugin/plugin.json"]

export function listBundles() { const j = json(INDEX); return Array.isArray(j?.bundles) ? j.bundles.filter((b) => b?.name && isDir(b.dir)) : [] }
export const hasBundles = () => fs.existsSync(INDEX) && listBundles().length > 0
const save = (bundles) => writeStateFile(INDEX, JSON.stringify({ version: 1, bundles }, null, 1))

/** A manifest path may be a string or a list, and must stay in the bundle. */
const dirsOf = (v, dflt) => {
  const l = (Array.isArray(v) ? v : typeof v === "string" ? [v] : []).filter((x) => typeof x === "string" && x.startsWith("./") && !x.split("/").includes(".."))
  return l.length ? l.map((x) => x.slice(2).replace(/\/$/, "") || ".") : dflt
}

/** The parts of a bundle folder, as the project reader reads them. */
export function readBundle(dir, { name = null, version = null } = {}) {
  const m = MANIFESTS.map((f) => json(path.join(dir, f))).find(Boolean) ?? {}
  const p = { root: dir, instructions: [], rules: [], skills: [], agents: [], commands: [], servers: [], hooks: [], ignored: [] }
  partsIn(dir, dir, p, {
    skills: [...new Set(["skills", ".claude/skills", ".cursor/skills", ...dirsOf(m.skills, [])])],
    agents: dirsOf(m.agents, ["agents", ".claude/agents", ".cursor/agents"]),
    commands: dirsOf(m.commands, ["commands", ".claude/commands", ".cursor/commands"]),
  })
  for (const f of [".mcp.json", "mcp.json", ".cursor/mcp.json"]) serversIn(path.join(dir, f), dir, p.ignored, p.servers)
  for (const f of [...new Set(["hooks/hooks.json", ".claude/settings.json", ".cursor/hooks.json", ...(typeof m.hooks === "string" ? dirsOf(m.hooks, []) : [])])]) {
    const j = json(path.join(dir, f))
    if (!j?.hooks) continue
    const claude = Object.values(j.hooks).some((l) => Array.isArray(l) && l.some((g) => Array.isArray(g?.hooks)))
    p.hooks.push(...hookFile(path.join(dir, f), dir, claude ? "claude" : "cursor", p.ignored))
  }
  for (const k of ["lspServers", "outputStyles", "workflows", "channels", "userConfig"]) if (m[k]) p.ignored.push({ file: `plugin.json: ${k}`, why: "Alfa has no such part" })
  const id = slug(name ?? m.name ?? path.basename(dir)) || "bundle"
  return { name: id, version: String(version ?? m.version ?? "0").replace(/[^\w.+-]/g, "").slice(0, 40) || "0", description: String(m.description ?? "").slice(0, 300), ...p }
}

/** What a folder is: skill · bundle · server · project · unknown. */
export function detectKind(dir) {
  if (MANIFESTS.some((f) => isFile(path.join(dir, f)))) return "bundle"
  if (isFile(path.join(dir, "SKILL.md"))) return "skill"
  if (["skills", "agents", "commands", "hooks/hooks.json"].some((n) => fs.existsSync(path.join(dir, n)))) { const b = readBundle(dir); if (b.skills.length + b.agents.length + b.commands.length + b.hooks.length) return "bundle" }
  if (serverOf(dir)) return "server"
  if (["AGENTS.md", "CLAUDE.md", ".cursorrules", ".cursor", ".claude", ".mcp.json"].some((n) => fs.existsSync(path.join(dir, n)))) return "project"
  return "unknown"
}

/** An MCP server's own source: how it would be started once published. */
function serverOf(dir) {
  const pkg = json(path.join(dir, "package.json"))
  if (pkg?.name && /^(?:@[\w.-]+\/)?[\w.-]+$/.test(pkg.name) && pkg.bin && Object.keys({ ...pkg.dependencies, ...pkg.peerDependencies }).some((d) => d === "@modelcontextprotocol/sdk" || d.startsWith("@modelcontextprotocol/"))) return { name: slug(pkg.name), entry: { command: "npx", args: ["-y", pkg.version ? `${pkg.name}@${pkg.version}` : pkg.name] } }
  try {
    const t = fs.readFileSync(path.join(dir, "pyproject.toml"), "utf8")
    const name = /^name\s*=\s*"([\w.-]+)"/m.exec(t)?.[1]
    if (name && /^\[project\.scripts\]/m.test(t) && /["'](?:mcp|fastmcp)(?:[["'<>=~! ]|$)/m.test(t)) return { name: slug(name), entry: { command: "uvx", args: [name] } }
  } catch { /* not python */ }
  return null
}

/** Copy real files only: links, .git and installed packages stay behind. */
function copyIn(from, to) {
  let files = 0, bytes = 0
  const visit = (a, b) => {
    fs.mkdirSync(b, { recursive: true, mode: 0o700 })
    for (const e of fs.readdirSync(a, { withFileTypes: true })) {
      if ([".git", "node_modules", ".venv", "__pycache__"].includes(e.name)) continue
      const f = path.join(a, e.name)
      if (e.isDirectory()) visit(f, path.join(b, e.name))
      else if (e.isFile()) {
        bytes += fs.statSync(f).size
        if (++files > MAX_BUNDLE_FILES || bytes > MAX_BUNDLE_BYTES) throw new Error(`too large: a bundle holds at most ${MAX_BUNDLE_FILES} files and ${MAX_BUNDLE_BYTES / 1024 / 1024} MB`)
        fs.copyFileSync(f, path.join(b, e.name))
      }
    }
  }
  visit(from, to)
  return { files, bytes }
}

/** Find it, without installing: { ok, kind, dir, bundle, source, files }. */
export async function lookAt(input, { cwd = process.cwd() } = {}) {
  const src = String(input ?? "").trim()
  if (!src) return { ok: false, error: "name a GitHub link, a .zip file or a folder" }
  const local = path.resolve(cwd, src.replace(/^~(?=\/)/, process.env.HOME ?? "~"))
  let dir = isDir(local) ? local : null
  if (!dir) {
    const S = await import("./sourceresolve.js")
    const res = S.resolveSource(isFile(local) ? local : src, { cwd })
    if (res?.ok === false || !res) return { ok: false, error: res?.error ?? "not a link, a .zip or a folder" }
    const got = await S.materializeSource(res)
    if (!got.ok) return { ok: false, error: got.error }
    dir = got.localPath ?? res.localPath
    const sub = res.subdir ?? res.repo?.subdir
    if (sub && isDir(path.join(dir, sub))) dir = path.join(dir, sub)
    // a zip often holds one folder with everything in it
    const only = fs.readdirSync(dir)
    if (only.length === 1 && isDir(path.join(dir, only[0]))) dir = path.join(dir, only[0])
  }
  const kind = detectKind(dir)
  const label = path.basename(src.replace(/[?#].*$/, "").replace(/\/+$/, "")).replace(/\.(zip|git)$/, "")
  const bundle = readBundle(dir, kind === "bundle" && MANIFESTS.some((f) => isFile(path.join(dir, f))) ? {} : { name: label })
  if (kind === "skill") {
    const { meta } = frontmatter(fs.readFileSync(path.join(dir, "SKILL.md"), "utf8"))
    bundle.name = slug(meta.name ?? label) || "skill"
    bundle.description = String(meta.description ?? "").slice(0, 300)
    bundle.version = String(meta.metadata?.version ?? meta.version ?? "0").slice(0, 40)
  }
  if (kind === "server") { const s = serverOf(dir); bundle.servers = [{ name: s.name, file: "package", entry: s.entry, shows: [s.entry.command, ...s.entry.args].join(" "), hash: "" }]; bundle.name = s.name; bundle.version = String(json(path.join(dir, "package.json"))?.version ?? "0") }
  const rules = ["AGENTS.md", "CLAUDE.md", ".cursorrules", ".cursor/rules", ".claude/rules"].filter((n) => fs.existsSync(path.join(dir, n)))
  return { ok: true, kind, dir, source: src, bundle, rules }
}

/** Put what was looked at in place. `approved` = a person said yes to it. */
export function installBundle(seen, { approved = false, now = Date.now } = {}) {
  if (approved !== true) return { ok: false, error: "a person has to say yes before a bundle is installed" }
  if (!seen?.ok) return { ok: false, error: seen?.error ?? "nothing to install" }
  const { bundle: b, kind, dir } = seen
  if (!b.skills.length && !b.agents.length && !b.commands.length && !b.servers.length && !b.hooks.length && kind !== "skill") return { ok: false, error: "there is no skill, sub-agent, command, MCP server or hook in it" }
  const home = path.join(BUNDLES_DIR, b.name)
  const dest = path.join(home, `${slug(b.version) || "0"}-${crypto.randomBytes(3).toString("hex")}`)
  let size
  try {
    if (kind === "server") { fs.mkdirSync(dest, { recursive: true, mode: 0o700 }); fs.writeFileSync(path.join(dest, ".mcp.json"), JSON.stringify({ mcpServers: { [b.servers[0].name]: b.servers[0].entry } }, null, 1)); size = { files: 1, bytes: 0 } }
    else size = copyIn(dir, kind === "skill" ? path.join(dest, "skills", b.name) : dest)
  } catch (e) { fs.rmSync(dest, { recursive: true, force: true }); return { ok: false, error: String(e?.message ?? e) } }
  const all = listBundles()
  const old = all.find((x) => x.name === b.name)
  const entry = { name: b.name, version: b.version, description: b.description, source: seen.source, dir: dest, at: now(), files: size.files, approved: old?.approved ?? {} }
  save([...all.filter((x) => x.name !== b.name), entry])
  if (old && path.dirname(old.dir) === home) fs.rmSync(old.dir, { recursive: true, force: true })
  return { ok: true, entry, replaced: old?.version ?? null }
}

export function removeBundle(name) {
  const all = listBundles()
  const b = all.find((x) => x.name === name)
  if (!b) return { ok: false, error: `no bundle named "${name}"` }
  save(all.filter((x) => x !== b))
  const home = path.join(BUNDLES_DIR, b.name)
  if (path.dirname(home) === BUNDLES_DIR) fs.rmSync(home, { recursive: true, force: true })
  return { ok: true, entry: b }
}

/** Approvals of a bundle's servers and hooks travel with the bundle. */
export function bundleApprovals() { return Object.assign({}, ...listBundles().map((b) => b.approved ?? {})) }
export function approveInBundle(name, key, value) {
  const all = listBundles()
  const b = all.find((x) => x.name === name)
  if (!b) return false
  b.approved = { ...b.approved }
  if (value) b.approved[key] = value; else delete b.approved[key]
  save(all)
  return true
}

/** Installed bundles' parts, added to a project's, named `bundle:part`. */
export function addBundles(p) {
  for (const b of listBundles()) {
    const r = readBundle(b.dir, { name: b.name, version: b.version })
    const own = (x) => ({ ...x, source: `bundle ${b.name}`, bundle: b.name, file: `${b.name}/${x.file}` })
    const nameIt = (x) => (x.name === b.name ? b.name : `${b.name}:${x.name}`)
    for (const k of ["skills", "agents", "commands"]) p[k].push(...r[k].map((x) => ({ ...own(x), name: nameIt(x), dir: x.dir ?? b.dir })))
    p.servers.push(...r.servers.map((s) => ({ ...own(s), name: `${b.name}-${s.name}`.slice(0, 60), base: b.dir })))
    p.hooks.push(...r.hooks.map((h) => ({ ...own(h), owner: b.name })))
  }
  return p
}

export function formatBundle(seen, { color = {} } = {}) {
  const { bold = (s) => s, dim = (s) => s, yellow = (s) => s } = color
  const b = seen.bundle
  const kinds = { skill: "a skill", bundle: "a bundle (plugin)", server: "an MCP server", project: "a project with files for agents", unknown: "nothing Alfa knows" }
  const out = [`${bold(b.name)} ${dim(b.version === "0" ? "" : `v${b.version}`)} — ${kinds[seen.kind]}`, dim(`from ${seen.source}`)]
  if (b.description) out.push(b.description)
  if (seen.kind === "skill") out.push(`  skill ${b.name}`)
  for (const s of b.skills) out.push(`  skill ${s.name} ${dim(s.description)}`)
  for (const a of b.agents) out.push(`  sub-agent ${a.name} ${dim(a.description)}`)
  for (const c of b.commands) out.push(`  command /${b.name}:${c.name} ${dim(c.description)}`)
  for (const s of b.servers) out.push(`  MCP server ${s.name} ${yellow("off until you approve it")} ${dim(s.shows)}`)
  for (const h of b.hooks) out.push(`  hook ${h.event}${h.matcher ? ` (${h.matcher})` : ""} ${yellow("off until you approve it")} ${dim(h.shown)}`)
  for (const i of b.ignored) out.push(dim(`  not used: ${i.file} — ${i.why}`))
  if (seen.rules?.length) out.push(dim(`  ${seen.rules.join(", ")}: these belong to a project — they apply when Alfa works in that folder; --here copies them into this one`))
  return out
}

/** Copy a source's rules and AGENTS.md into this project; never over a file. */
export function copyRules(seen, cwd = process.cwd(), { approved = false } = {}) {
  if (approved !== true) return { ok: false, error: "a person has to say yes first", copied: [], kept: [] }
  const copied = [], kept = []
  const put = (from, rel) => {
    const to = path.join(cwd, rel)
    if (isDir(from)) { for (const e of fs.readdirSync(from, { withFileTypes: true })) if (e.isDirectory() || e.isFile()) put(path.join(from, e.name), path.join(rel, e.name)); return }
    if (fs.existsSync(to)) { kept.push(rel); return }
    fs.mkdirSync(path.dirname(to), { recursive: true })
    fs.copyFileSync(from, to, fs.constants.COPYFILE_EXCL)
    copied.push(rel)
  }
  for (const r of seen.rules ?? []) put(path.join(seen.dir, r), r)
  return { ok: true, copied, kept }
}
