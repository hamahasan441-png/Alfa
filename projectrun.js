/**
 * Alfa — what of a project's own files a run uses, and what you approved
 * (plan 3.1, increment 6b; zero dependencies).
 *
 * Text (instructions, rules, sub-agent profiles, commands) is used as text.
 * Anything that could RUN is off until a person approves that exact thing:
 * a skill folder, an MCP server, one hook. The approval is for its content —
 * change a byte and it is asked about again. Approvals live in Alfa's data
 * folder for this project, never in the project.
 */
import os from "node:os"
import path from "node:path"
import { loadBuiltin } from "./lazybuiltin.js"
import { projectDir } from "./memory.js"
import { writeStateFile } from "./securefs.js"
import { createNearRules, folderHash, frontmatter, hasProjectFiles, hooksFrom, portableServer, projectBlock, readProjectFiles } from "./projectfiles.js"
import { parseRunMcpConfig, withRunMcpServers } from "./mcp.js"
import { createHooks, touchedFiles } from "./hooks.js"
import { addBundles, approveInBundle, bundleApprovals, hasBundles, listBundles } from "./bundle.js"
const fs = loadBuiltin("fs")

const storePath = (cwd) => path.join(projectDir(cwd), "project-files.json")
function ownApprovals(cwd) {
  try { const j = JSON.parse(fs.readFileSync(storePath(cwd), "utf8")); return j?.approved && typeof j.approved === "object" ? j.approved : {} } catch { return {} }
}
/** This project's approvals, with those kept in installed bundles. */
export function readApprovals(cwd = process.cwd()) { return { ...ownApprovals(cwd), ...bundleApprovals() } }
function saveApprovals(cwd, approved) { writeStateFile(storePath(cwd), JSON.stringify({ version: 1, approved }, null, 1)) }

/** Everything that needs a yes, as { key, kind, name, file, shows, hash, item }. */
export function approvable(p) {
  return [
    ...p.skills.filter((s) => s.source === "project").map((s) => ({ key: `skill:${s.name}`, kind: "skill", name: s.name, file: s.file, shows: s.description, hash: s.hash, item: s })),
    ...p.servers.map((s) => ({ key: `server:${s.name}`, kind: "MCP server", name: s.name, file: s.file, shows: s.shows, hash: s.hash, item: s })),
    ...p.hooks.map((h) => ({ key: `hook:${h.owner ? `${h.owner}/` : ""}${h.id}`, kind: "hook", name: h.id, file: h.file, shows: `${h.event}${h.matcher ? ` (${h.matcher})` : ""} runs: ${h.shown}${h.scripts.length ? ` — script: ${h.scripts.join(", ")}` : ""}`, hash: h.hash, item: h })),
  ]
}
export const stateOf = (a, approved) => approved[a.key]?.hash === a.hash ? "on" : approved[a.key] ? "changed" : "off"

/** One approval. `approved: true` says a person answered yes to THIS content. */
export function approve(cwd, entry, { approved = false, now = Date.now } = {}) {
  if (approved !== true) return { ok: false, reason: "a person has to say yes" }
  const value = { hash: entry.hash, at: now(), shows: String(entry.shows).slice(0, 300) }
  if (entry.item?.bundle) return { ok: approveInBundle(entry.item.bundle, entry.key, value) }
  saveApprovals(cwd, { ...ownApprovals(cwd), [entry.key]: value })
  return { ok: true }
}
export function revoke(cwd, key) {
  const hit = (k) => k === key || k.replace(/^\w+:/, "") === key
  const all = ownApprovals(cwd)
  const keys = Object.keys(all).filter(hit)
  for (const k of keys) delete all[k]
  if (keys.length) saveApprovals(cwd, all)
  for (const b of listBundles()) for (const k of Object.keys(b.approved ?? {}).filter(hit)) { approveInBundle(b.name, k, null); keys.push(k) }
  return keys
}

/** The project's files with the active bundles' parts beside them. */
export function readProject(cwd = process.cwd(), { bundles = true } = {}) {
  const p = readProjectFiles(cwd)
  return bundles ? addBundles(p) : p
}

const NOTHING = Object.freeze({
  block: "", notes: [], roles: new Map(), skills: new Map(), commands: new Map(),
  withServers: (config) => config, wrap: (exec) => exec, start: async () => "", end: async () => {},
})

/** For a run or a chat: the block, the approved parts, and the wrapper that
 *  adds near rules and hooks to tool calls. Never throws, never runs a thing
 *  by itself. */
export async function projectForRun(cwd = process.cwd(), { config = {}, signal = null, runId = null, onEvent = null, hooks: withHooks = true } = {}) {
  const off = config?.context?.projectFiles === false
  const own = config?.hooks && typeof config.hooks === "object" ? hooksFrom({ hooks: config.hooks }, { file: "config.json", base: cwd, flavour: "claude" }) : []
  if ((off || !hasProjectFiles(cwd)) && !own.length && !hasBundles()) return NOTHING
  const p = off ? { root: path.resolve(cwd), instructions: [], rules: [], skills: [], agents: [], commands: [], servers: [], hooks: [], ignored: [] } : readProject(cwd)
  if (off) addBundles(p)
  const approved = readApprovals(cwd)
  const parts = approvable(p)
  const on = (kind) => parts.filter((a) => a.kind === kind && stateOf(a, approved) === "on").map((a) => a.item)
  const waiting = parts.filter((a) => stateOf(a, approved) !== "on")
  const skills = [...p.skills.filter((s) => s.source !== "project"), ...on("skill")]
  const near = off ? () => "" : createNearRules(p, cwd)
  const hooks = withHooks ? createHooks([...own, ...on("hook")], { cwd: p.root, signal, runId, onEvent }) : createHooks([])
  const notes = []
  const loaded = [...p.instructions, ...p.rules.filter((r) => r.when === "always")].map((i) => i.file)
  if (loaded.length) notes.push(`project instructions: ${loaded.slice(0, 5).join(", ")}${loaded.length > 5 ? ` +${loaded.length - 5}` : ""}`)
  if (waiting.length) notes.push(`this project brings ${waiting.length} part(s) that stay off until you approve them (${[...new Set(waiting.map((w) => w.kind))].join(", ")}) — see: alfa project`)
  return {
    files: p, notes, waiting,
    block: projectBlock(p, { skills }),
    roles: new Map(p.agents.map((a) => [a.name, a])),
    skills: new Map(skills.map((s) => [s.name, s])),
    commands: new Map(p.commands.map((c) => [c.name, c])),
    withServers(cfg) {
      const servers = {}
      for (const s of on("MCP server")) {
        if (cfg?.mcp?.servers?.[s.name]) { notes.push(`MCP server "${s.name}" from ${s.file} not used — your own settings already have one with this name`); continue }
        const r = parseRunMcpConfig(JSON.stringify({ mcpServers: { [s.name]: portableServer(s.entry, { root: s.base ?? p.root, home: os.homedir() }) } }))
        Object.assign(servers, r.servers)
        for (const k of r.skipped) notes.push(`MCP server "${k.name}" skipped — ${k.reason}`)
      }
      return withRunMcpServers(cfg, servers)
    },
    wrap: (exec) => {
      const inner = hooks.wrap(exec)
      return async (name, args) => {
        const result = await inner(name, args)
        if (typeof result !== "string" || /^(?:ERROR|BLOCKED)\b/.test(result)) return result
        const extra = touchedFiles(name, args ?? {}).map((f) => { try { return near(f) } catch { return "" } }).join("")
        return extra ? result + extra : result
      }
    },
    async start(prompt) { const r = await hooks.start(prompt); return r.notes.length ? `[from a hook you approved]\n${r.notes.join("\n")}` : "" },
    async end(status) { await hooks.end(status) },
  }
}

/** A project or bundle skill's text, if it is still what was approved. */
export function projectSkillText(s) {
  if (s.source === "project" && folderHash(s.dir) !== s.hash) return `ERROR: the skill "${s.name}" changed since it was approved — ask the user to run: alfa project allow ${s.name}`
  const { body } = frontmatter(fs.readFileSync(s.path, "utf8"))
  return `[skill dir: ${s.dir}]\n\n${body.slice(0, 65536)}`
}

/** What was loaded, from where, and what was not (`alfa project`). */
export function formatProject(p, approved, { nested = [], color = {} } = {}) {
  const { bold = (s) => s, dim = (s) => s, green = (s) => s, yellow = (s) => s } = color
  const out = [bold(`Project files — ${p.root}`)]
  const when = (r) => r.when === "always" ? "always" : r.when === "files" ? `for ${r.globs.join(", ")}` : r.when === "ask" ? `when it fits: ${r.description}` : "only when you name it"
  if (p.instructions.length) { out.push("", "Instructions (nearest folder first)"); for (const i of p.instructions) out.push(`  ${green("✓")} ${i.file} ${dim(`${i.text.length} characters`)}`) }
  if (p.rules.length) { out.push("", "Rules"); for (const r of p.rules) out.push(`  ${green("✓")} ${r.file} ${dim(when(r))}`) }
  if (nested.length) { out.push("", "Only inside their folder"); for (const n of nested.slice(0, 30)) out.push(`  ${green("✓")} ${n.dir}/ ${dim(n.files.join(", "))}`) }
  if (p.agents.length) { out.push("", "Sub-agents (read-only)"); for (const a of p.agents) out.push(`  ${green("✓")} ${a.name} ${dim(`${a.file} — ${a.description}`)}`) }
  if (p.commands.length) { out.push("", "Commands (in the chat)"); for (const c of p.commands) out.push(`  ${green("✓")} /${c.name} ${dim(`${c.file} — ${c.description}`)}`) }
  const active = p.skills.filter((s) => s.source !== "project")
  if (active.length) { out.push("", "Skills from bundles"); for (const s of active) out.push(`  ${green("✓")} ${s.name} ${dim(`${s.source} — ${s.description}`)}`) }
  const parts = approvable(p)
  if (parts.length) {
    out.push("", "Off until you say yes")
    for (const a of parts) { const st = stateOf(a, approved); out.push(`  ${st === "on" ? green("✓ on ") : yellow(st === "changed" ? "! changed since you said yes" : "– off")} ${a.kind} ${bold(a.name)} ${dim(`${a.file} — ${a.shows}`)}`) }
    out.push(dim("  approve one: alfa project allow <name>   •   turn it off: alfa project deny <name>"))
  }
  if (p.ignored.length) { out.push("", "Not used"); for (const i of p.ignored.slice(0, 40)) out.push(`  ${dim(`· ${i.file} — ${i.why}`)}`) }
  if (out.length === 1) out.push("", "  This project has no files for agents (AGENTS.md, CLAUDE.md, .cursor/, .claude/).")
  return out
}
