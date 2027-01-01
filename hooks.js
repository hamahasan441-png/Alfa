/**
 * Alfa — approved commands at defined moments (plan 3.1, 6b; zero dependencies).
 *
 *   before-tool / before-shell   may refuse the call (exit code 2, or a JSON "deny")
 *   after-tool / after-shell / after-edit / start / end   may add a note
 *
 * A hook can only say NO or add a note. "allow" never widens what Alfa may do.
 * It gets a small environment (childenv.js: no keys), a time limit, and its
 * outcome is always shown. Only hooks the caller already checked as approved
 * are handed in; this module does not decide that.
 */
import path from "node:path"
import { lazyExport } from "./lazybuiltin.js"
import { childEnv } from "./childenv.js"
import { resolveShell } from "./sysshell.js"
const spawn = lazyExport("child_process", "spawn")

const MAX_OUT = 64 * 1024
const NAMES = {
  claude: { bash: "Bash", read_file: "Read", read_image: "Read", write_file: "Write", edit_file: "Edit", multi_edit: "Edit", apply_patch: "Edit", grep_files: "Grep", glob_files: "Glob", list_dir: "Glob", fetch_url: "WebFetch", web_search: "WebSearch", delegate: "Task" },
  cursor: { bash: "Shell", read_file: "Read", read_image: "Read", write_file: "Write", edit_file: "Write", multi_edit: "Write", apply_patch: "Write", grep_files: "Grep", glob_files: "Glob", list_dir: "Glob", delegate: "Task" },
}
export const EDIT_TOOLS = new Set(["write_file", "edit_file", "multi_edit", "apply_patch"])

export const hookToolName = (flavour, name) => NAMES[flavour]?.[name] ?? name

/** Files a tool call names (an apply_patch names them in the patch). */
export function touchedFiles(name, args = {}) {
  if (name === "apply_patch") return [...new Set([...String(args.patch ?? "").matchAll(/^(?:\+\+\+ b\/|--- a\/|\+\+\+ |\*\*\* (?:Add|Update|Delete) File: )(.+)$/gm)].map((m) => m[1].trim()).filter((f) => f !== "/dev/null"))]
  const p = args.path ?? args.file ?? args.file_path
  return typeof p === "string" && p ? [p] : []
}

function toolInput(name, args, cwd) {
  const input = { ...args }
  const [file] = touchedFiles(name, args)
  if (file) input.file_path = path.resolve(cwd, file)
  if (args.old !== undefined) input.old_string = args.old
  if (args.new !== undefined) input.new_string = args.new
  return input
}

/** Does this hook's matcher cover the call? */
export function hookMatches(h, { name = "", command = "" } = {}) {
  const m = h.matcher
  if (!m || m === "*") return true
  const subject = h.when === "before-shell" || h.when === "after-shell" ? command : hookToolName(h.flavour, name)
  if (/^[\w|, ]+$/.test(m) && h.flavour === "claude") return m.split(/[|,]/).map((x) => x.trim()).some((x) => x === subject || (x === "MultiEdit" && name === "multi_edit"))
  try { return new RegExp(m).test(subject) } catch { return false }
}

const parse = (s) => { const t = String(s ?? "").trim(); if (!t.startsWith("{")) return null; try { return JSON.parse(t) } catch { return null } }

/** What a finished hook said: { block, why, note }. */
export function readHookAnswer(h, { code, stdout = "", stderr = "", timedOut = false, error = "" }) {
  const canBlock = h.when === "before-tool" || h.when === "before-shell"
  const text = (s) => String(s ?? "").trim().slice(0, 2000)
  if (timedOut || error || (code !== 0 && code !== 2)) {
    const why = timedOut ? `it did not finish in ${h.timeoutSec}s` : error ? text(error) : `exit code ${code}${stderr.trim() ? ` — ${text(stderr).split("\n")[0].slice(0, 200)}` : ""}`
    return { failed: true, why, block: canBlock && h.failClosed, note: "" }
  }
  if (code === 2) return { block: canBlock, why: text(stderr) || "the hook said no", note: canBlock ? "" : text(stderr) }
  const j = parse(stdout)
  if (!j) return { block: false, why: "", note: h.when === "start" ? text(stdout) : "" }
  const o = j.hookSpecificOutput ?? {}
  const verdict = o.permissionDecision ?? j.permission ?? (j.decision === "block" ? "deny" : null)
  const why = text(o.permissionDecisionReason ?? j.reason ?? j.agent_message ?? j.agentMessage ?? j.user_message ?? j.userMessage)
  if (verdict === "deny" || verdict === "ask") return { block: canBlock, why: why || (verdict === "ask" ? "the hook wants a person to decide" : "the hook said no"), note: canBlock ? "" : why }
  return { block: false, why: "", note: text(o.additionalContext ?? j.additional_context ?? "") }
}

export function runHook(h, payload, { cwd = process.cwd(), signal = null, env = process.env } = {}) {
  return new Promise((resolve) => {
    const t0 = Date.now()
    const vars = { CLAUDE_PROJECT_DIR: cwd, CURSOR_PROJECT_DIR: cwd, CLAUDE_PLUGIN_ROOT: h.base }
    const fill = (s) => s.replace(/\$\{(CLAUDE_PROJECT_DIR|CLAUDE_PLUGIN_ROOT)\}/g, (_, k) => vars[k])
    let child
    try {
      const opts = { cwd, env: childEnv(vars, env), stdio: ["pipe", "pipe", "pipe"], detached: process.platform !== "win32" }
      child = h.args ? spawn(fill(h.command), h.args.map(fill), opts) : spawn(resolveShell(), ["-c", h.command], opts)
    } catch (e) { resolve({ ...readHookAnswer(h, { code: 1, error: e.message }), ms: 0 }); return }
    let stdout = "", stderr = "", timedOut = false, done = false
    const kill = () => { try { process.kill(-child.pid, "SIGKILL") } catch { try { child.kill("SIGKILL") } catch { /* gone */ } } }
    const timer = setTimeout(() => { timedOut = true; kill() }, h.timeoutSec * 1000)
    const stop = () => kill()
    signal?.addEventListener?.("abort", stop, { once: true })
    const end = (r) => {
      if (done) return
      done = true
      clearTimeout(timer)
      signal?.removeEventListener?.("abort", stop)
      resolve({ ...readHookAnswer(h, { ...r, stdout, stderr, timedOut }), ms: Date.now() - t0 })
    }
    child.stdout.on("data", (c) => { if (stdout.length < MAX_OUT) stdout += c })
    child.stderr.on("data", (c) => { if (stderr.length < MAX_OUT) stderr += c })
    child.on("error", (e) => end({ code: 1, error: e.message }))
    child.on("exit", (code) => setTimeout(() => end({ code: code ?? 1 }), 20))
    child.on("close", (code) => end({ code: code ?? 1 }))
    child.stdin.on("error", () => {})
    child.stdin.end(JSON.stringify(payload))
  })
}

/** The approved hooks of a run, ready to be called at each moment. */
export function createHooks(hooks, { cwd = process.cwd(), signal = null, runId = null, onEvent = null } = {}) {
  const list = hooks ?? []
  const base = (h) => ({ session_id: runId ?? "", conversation_id: runId ?? "", cwd, workspace_roots: [cwd], hook_event_name: h.event })
  async function fire(when, payloadOf, subject = {}) {
    const notes = []
    for (const h of list) {
      if (h.when !== when || !hookMatches(h, subject)) continue
      const r = await runHook(h, { ...base(h), ...payloadOf(h) }, { cwd, signal })
      onEvent?.({ type: "info", text: `hook ${h.event}${subject.name ? ` (${subject.name})` : ""}: ${r.block ? `stopped it — ${r.why}` : r.failed ? `failed — ${r.why}` : "ok"} • ${h.shown.slice(0, 60)} • ${r.ms} ms` })
      if (r.block) return { block: r.why, notes }
      if (r.note) notes.push(r.note)
    }
    return { block: "", notes }
  }
  return {
    count: list.length,
    start: (prompt) => fire("start", () => ({ prompt, source: "startup" })),
    end: (status) => fire("end", () => ({ status, stop_hook_active: false })),
    /** Put the hooks around a tool executor. */
    wrap: (exec) => !list.length ? exec : async (name, args) => {
      const subject = { name, command: String(args?.command ?? "") }
      const call = (h) => ({ tool_name: hookToolName(h.flavour, name), tool_input: toolInput(name, args ?? {}, cwd), ...(name === "bash" ? { command: subject.command } : {}) })
      for (const when of name === "bash" ? ["before-tool", "before-shell"] : ["before-tool"]) {
        const r = await fire(when, call, subject)
        if (r.block) return `BLOCKED: a hook you approved stopped this ${name} call — ${r.block}`
      }
      const result = await exec(name, args)
      const ok = !/^(?:ERROR|BLOCKED)\b/.test(String(result))
      const after = [...(ok ? ["after-tool"] : []), ...(name === "bash" ? ["after-shell"] : []), ...(ok && EDIT_TOOLS.has(name) ? ["after-edit"] : [])]
      const notes = []
      for (const when of after) {
        const files = when === "after-edit" ? touchedFiles(name, args ?? {}) : [null]
        for (const f of files) notes.push(...(await fire(when, (h) => ({ ...call(h), tool_response: String(result).slice(0, 20000), output: String(result).slice(0, 20000), ...(f ? { file_path: path.resolve(cwd, f), edits: [{ old_string: args?.old ?? "", new_string: args?.new ?? args?.content ?? "" }] } : {}) }), subject)).notes)
      }
      return notes.length && typeof result === "string" ? `${result}\n${notes.map((n) => `[alfa] hook note: ${n.split("\n").join("\n[alfa] ")}`).join("\n")}` : result
    },
  }
}
