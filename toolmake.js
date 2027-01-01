/**
 * Alfa — have a tool made: design with examples, code, test, repair.
 *
 *   alfa tool make "turn a CSV file into JSON" --in sales.csv --out sales.json
 *
 * The model designs the tool and writes its code; the examples decide whether
 * it works (toolcreate.js). Some examples are HELD OUT: the code is written
 * without seeing them, and a repair is told only that one fails, so code that
 * merely repeats the visible answers does not pass. Up to three repairs, then
 * it is given up and stays inactive. Nothing here activates a tool.
 */
import { askForJson } from "./oneshot.js"
import { designTool, implementTool, verifyTool, toolNameFor, readToolRecord } from "./toolcreate.js"

export const MAX_REPAIRS = 3

const DESIGN = `You design one small tool for a coding assistant. Answer only JSON:
{"description": "what it does, one sentence in English", "input": {JSON schema, type object, with required}, "output": "string" | "object" | "array",
 "examples": [{"args": {...}, "files": {"relative/name": "text content"}, "expect": <the exact right output>}],
 "needs": {"network": false, "write": [], "env": []}, "why_not": ""}
Rules:
- The tool is a pure function of its arguments and of the project files it is pointed to. Files are given by relative path in an argument.
- Give 5 examples with different answers. Cover the ordinary case AND the cases where a lazy version goes wrong (quoting, empty input, missing values, non-Latin text). Work out every expected output by hand, exactly.
- Ask for needs only if the job is impossible without them; "write" holds "." when it must change project files. Tests run without network.
- If no small deterministic tool can do this, answer {"why_not": "the reason"}.`

const CODE = `You write the code of one small tool. Answer only JSON: {"code": "..."}
The code is one JavaScript ES module for Node 20 with no dependencies. It must contain: export async function run(args, { cwd }) { ... }
- Return the answer as the declared output type (an object or array as a value, not as JSON text).
- Read files relative to cwd with node:fs. Only plain Node modules are available: no network, no other programs.
- For bad input throw an Error that says what is wrong.
- Handle the general case. The examples are only some of the cases it is tested on.`

/** The last third, at least one, is kept from whoever writes the code. */
function holdOut(list) {
  const from = list.length - Math.max(1, Math.floor(list.length / 3))
  return list.map((e, i) => (i >= from ? { ...e, heldOut: true } : e))
}

/**
 * @param o.want      what the tool should do, in the person's words
 * @param o.examples  given by the person: [{ args?, files?, expect }]; they
 *                    are used first, and the last one of them is held out
 * @param o.ask       ({ system, content, maxTokens }) → { json } (injected in tests)
 * @returns {{ ok, name, lifecycle, version, attempts, evidence?, reason? }}
 */
export async function makeTool({ cwd = process.cwd(), want, task = "", name = null, capabilities = [], examples = [], provider = null, ask = null, signal = null, onEvent = null, replace = false } = {}) {
  const say = (ev) => { try { onEvent?.(ev) } catch { /* reporting never stops the work */ } }
  const q = ask ?? ((o) => askForJson({ provider, signal, timeoutMs: 120_000, ...o }))
  const id = name ?? toolNameFor(want)
  const given = (Array.isArray(examples) ? examples : []).filter((e) => e && e.expect !== undefined).slice(0, 8)
  const fail = (reason, extra = {}) => ({ ok: false, name: id, lifecycle: readToolRecord(cwd, id)?.lifecycle ?? null, reason, ...extra })

  say({ type: "design", name: id })
  const d = (await q({
    system: DESIGN, maxTokens: 4000,
    content: [`THE TOOL: ${want}`, task && task !== want ? `IT CAME UP IN: ${String(task).slice(0, 600)}` : "",
      given.length ? `THE PERSON GAVE THESE EXAMPLES. Design the arguments so that they fit, and answer also "given_args": [one args object per given example, in order].\n${JSON.stringify(given.map((e) => ({ ...(e.args ? { args: e.args } : {}), files: e.files ?? {}, expect: e.expect }))).slice(0, 24_000)}` : ""].filter(Boolean).join("\n\n"),
  }))?.json
  if (!d) return fail("the model gave no usable design")
  if (d.why_not) return fail(`no small tool can do this: ${String(d.why_not).slice(0, 200)}`)
  const mine = given.map((e, i) => ({ args: e.args ?? d.given_args?.[i] ?? {}, files: e.files, expect: e.expect }))
  // the person's examples lead and one of them is held out; the model's own fill up
  const extra = (Array.isArray(d.examples) ? d.examples : []).slice(0, 8)
  const all = mine.length ? [...mine.slice(0, -1), ...extra, mine.at(-1)] : extra
  const designed = designTool({
    cwd, name: id, replace, description: String(d.description ?? want).slice(0, 200).padEnd(10, "."), task: task || want, capabilities,
    inputSchema: { ...(d.input ?? {}), type: "object" }, outputSchema: { type: d.output }, needs: d.needs, examples: holdOut(all.slice(-12)),
  })
  if (!designed.ok) return fail(`the design cannot be used: ${designed.blocked.join("; ")}`)
  const { key, record } = designed
  const shown = record.examples.filter((e) => !e.heldOut)
  const spec = `TOOL: ${want}\nDESCRIPTION: ${record.description}\nARGUMENTS: ${JSON.stringify(record.inputSchema)}\nOUTPUT TYPE: ${record.outputSchema.type}\nEXAMPLES:\n${shown.map((e) => JSON.stringify(e)).join("\n").slice(0, 30_000)}`

  let code = "", problem = "", last = null
  for (let n = 0; n <= MAX_REPAIRS; n++) {
    if (signal?.aborted) return fail("stopped")
    say({ type: n ? "repair" : "code", name: id, n, problem })
    const r = (await q({ system: CODE, maxTokens: 8000, content: n ? `${spec}\n\nYOUR LAST CODE:\n${code}\n\nWHAT WENT WRONG:\n${problem}\n\nFind the cause and answer with the whole corrected code.` : spec }))?.json
    if (!r?.code) { problem ||= "you answered without code"; last = { ok: false }; continue }
    code = String(r.code)
    const put = implementTool(cwd, key, { code })
    if (!put.ok) { problem = put.blocked.join("; "); continue }
    last = await verifyTool(cwd, key)
    say({ type: "tested", name: id, n, ok: last.ok, evidence: last.evidence })
    if (last.ok) return { ok: true, name: id, key, version: record.version, lifecycle: last.lifecycle, attempts: n + 1, evidence: last.evidence, file: put.file, code }
    const bad = (last.evidence?.examples ?? []).filter((e) => !e.passed)
    problem = [
      ...bad.filter((e) => !e.heldOut).slice(0, 3).map((e) => `example ${e.example}: ${e.error ? `it failed with: ${e.error}` : `expected ${e.expected}\n  but it answered ${e.got}`}`),
      ...(bad.some((e) => e.heldOut) ? [`${bad.filter((e) => e.heldOut).length} example(s) you have not seen also fail: the general case is not handled`] : []),
      last.evidence?.error ?? "",
    ].filter(Boolean).join("\n").slice(0, 4000) || "it did not pass"
  }
  return fail(`after ${MAX_REPAIRS} repairs it still gives wrong answers: ${problem.split("\n")[0].slice(0, 200)}`, { attempts: MAX_REPAIRS + 1, evidence: last?.evidence })
}

/** What a person sees before saying yes: what it does, what it was tested on, what it may do. */
export function formatTool(rec, needs = []) {
  const ex = rec.verification?.evidence?.examples ?? []
  const L = [`${rec.name}  v${rec.version}  ${rec.lifecycle}`, `  ${rec.description}`]
  if (ex.length) L.push(`  tested   ${ex.filter((e) => e.passed).length} of ${ex.length} examples right${ex.some((e) => e.heldOut) ? `, ${ex.filter((e) => e.heldOut).length} of them hidden while the code was written` : ""}`)
  else L.push("  tested   no")
  for (const e of ex.filter((x) => !x.passed).slice(0, 3)) L.push(`    ✗ example ${e.example}: ${e.error ?? `expected ${e.expected.slice(0, 80)}, got ${e.got.slice(0, 80)}`}`)
  L.push("  may      read files in this project")
  for (const n of needs) L.push(`           ${n.text}${rec.approved?.allow?.includes(n.id) ? "" : rec.denied?.[n.id] ? "  (you said no)" : rec.approved ? "  (not allowed)" : "  (asks for this)"}`)
  if (rec.history?.length) L.push(`  before   v${rec.history.at(-1).version} — alfa tool rollback ${rec.name}`)
  return L.join("\n")
}
