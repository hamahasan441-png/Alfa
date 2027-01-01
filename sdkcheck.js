/**
 * Alfa — run a project's check with the SDKs it asks for, and keep what
 * happened as evidence: exact versions, the command and its exit code
 * (plan 3.1, increment 8a). `alfa sdk check`.
 */
import { spawn } from "node:child_process"
import fs from "node:fs"
import path from "node:path"
import { projectDir } from "./memory.js"
import { childEnv } from "./childenv.js"
import { useProjectSdks, sdkStatus, sdkNotes } from "./sdk.js"
import { SDK_NAMES } from "./sdkneeds.js"

export const SDK_CHECKS_FILE = "sdk-checks.jsonl"
const LIMIT = 30 * 60_000, KEEP = 20_000

export async function checkWithSdks({ cwd = process.cwd(), config = null, command = "", show = true, timeoutMs = LIMIT } = {}) {
  const env = { ...process.env }
  const found = useProjectSdks(cwd, env)
  let cmd = command
  if (!cmd) {
    const { namedCheckFor } = await import("./namedcheck.js")
    const c = namedCheckFor({ cwd, config })
    if (!c.command) return { ran: false, why: `${c.why} — give one: alfa sdk check "<command>"`, versions: [] }
    cmd = c.command
  }
  if (found.missing.length) return { ran: false, command: cmd, why: sdkNotes({ using: [], missing: found.missing }).join("; "), versions: [] }
  const versions = sdkStatus(cwd).filter((n) => n.version).map((n) => `${SDK_NAMES[n.tool]} ${n.version}`)
  // where a JVM finds the proxy and its certificates is not a key, though it
  // looks like one to the filter; anything with a password in it stays out
  const java = env.JAVA_TOOL_OPTIONS && !/passw|secret|token/i.test(env.JAVA_TOOL_OPTIONS) ? { JAVA_TOOL_OPTIONS: env.JAVA_TOOL_OPTIONS } : {}
  const startedAt = Date.now()
  const r = await new Promise((resolve) => {
    const c = spawn(cmd, { cwd, shell: true, env: childEnv(java, env), stdio: ["ignore", "pipe", "pipe"], detached: process.platform !== "win32" })
    let out = "", late = false
    const take = (d) => { out = (out + d).slice(-KEEP); if (show) process.stdout.write(d) }
    c.stdout.on("data", take); c.stderr.on("data", take)
    const t = setTimeout(() => { late = true; try { process.kill(process.platform === "win32" ? c.pid : -c.pid, "SIGKILL") } catch { /* it has just ended */ } }, timeoutMs)
    c.on("error", (e) => { clearTimeout(t); resolve({ exitCode: 127, out: e.message }) })
    c.on("close", (code) => { clearTimeout(t); resolve({ exitCode: late ? 124 : code ?? 1, out }) })
  })
  const record = { at: new Date(startedAt).toISOString(), command: cmd, exitCode: r.exitCode, ms: Date.now() - startedAt, versions, output: r.out.slice(-2000) }
  try { const f = path.join(projectDir(cwd), SDK_CHECKS_FILE); fs.mkdirSync(path.dirname(f), { recursive: true }); fs.appendFileSync(f, `${JSON.stringify(record)}\n`, { mode: 0o600 }) } catch { /* the result still stands without the record */ }
  return { ran: true, ...record }
}
