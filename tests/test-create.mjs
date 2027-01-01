#!/usr/bin/env node
/**
 * forge — v107 "createwise": when a capability is missing, find / compose /
 * create / verify / register, then the NEXT task uses it. Failure feeds
 * existing caplearn. MICRO never creates. A single miss never creates.
 *
 * Acceptance is behavioral, not "a file exists".
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"

const HOME = fs.mkdtempSync(path.join(os.tmpdir(), "forge-create-"))
process.env.FORGE_HOME = HOME
process.env.NO_COLOR = "1"

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => {
  if (cond) { PASS++; console.log(`  ok   ${name}`) }
  else { FAIL++; console.log(`  FAIL ${name}${extra ? "  — " + extra : ""}`) }
}

const { VERSION } = await import("../version.js")
const {
  createForGap, loadActiveCreatedTools, listToolLife, activateTool, TOOL_LIFE, toolNameFor,
} = await import("../toolcreate.js")
const { noteCapabilityGap, recordCapOutcome, shouldWithhold, loadCapLearn } = await import("../caplearn.js")
const { selectForTurn } = await import("../capindex.js")

const work = fs.mkdtempSync(path.join(os.tmpdir(), "forge-create-proj-"))
const CAP = "invoice_parse"

console.log("== version identity ==")
{
  ok("package version is a semver", /^\d+\.\d+\.\d+$/.test(VERSION), VERSION)
}

console.log("== MICRO and a single miss never create ==")
{
  const micro = await createForGap({ cwd: work, capability: CAP, task: "parse invoices", klass: "MICRO" })
  ok("MICRO skips creation", micro.ok === false && /MICRO/.test(micro.skipped || ""), JSON.stringify(micro))
  const once = await createForGap({ cwd: work, capability: CAP, task: "parse invoices", klass: "LARGE" })
  ok("a single LARGE miss does not create", once.ok === false && /repeated/.test(once.skipped || ""), JSON.stringify(once))
}

// the model's side, scripted (the whole pipeline is in test-toolmake.mjs)
const { makeTool } = await import("../toolmake.js")
let asked = 0
const ask = async ({ system }) => { asked++; return { json: /design/.test(system)
  ? { description: "reads the total of an invoice line", input: { type: "object", properties: { line: { type: "string" } }, required: ["line"] }, output: "string", examples: [{ args: { line: "Total: 12.50" }, expect: "12.50" }, { args: { line: "Total: 7" }, expect: "7" }, { args: { line: "none" }, expect: "no total" }] }
  : { code: 'export async function run({ line }) { return /Total:\\s*([\\d.]+)/.exec(line)?.[1] ?? "no total" }' } } }
const make = (o) => makeTool({ ...o, ask })

console.log("== Run 1: repeated gap → suggested, or made and PROPOSED, never active by itself ==")
{
  noteCapabilityGap({ cwd: work, capability: CAP, klass: "LARGE" })
  noteCapabilityGap({ cwd: work, capability: CAP, klass: "LARGE" })
  const hint = await createForGap({ cwd: work, capability: CAP, task: "parse vendor invoices from pdf", klass: "LARGE" })
  ok("without a maker it is a suggestion, and nothing is written", hint.suggested === true && /alfa tool make "invoice_parse"/.test(hint.command) && listToolLife(work).length === 0, JSON.stringify(hint))
  const made = await createForGap({ cwd: work, capability: CAP, task: "parse vendor invoices from pdf", klass: "LARGE", make })
  const name = toolNameFor(CAP)
  ok("made, tested, and waiting for a person", made.ok === true && made.proposed === true && made.lifecycle === TOOL_LIFE.VERIFIED && made.name === name, JSON.stringify(made))
  ok("the agent does not get it yet", (await loadActiveCreatedTools(work)).length === 0)
  const again = await createForGap({ cwd: work, capability: CAP, klass: "LARGE", make })
  ok("asked again, it is proposed again without making it twice", again.proposed === true && asked === 2)
  ok("activation without a person's yes is refused", activateTool(work, name).needsApproval === true)
  activateTool(work, name, { approved: true })
  ok("registry lists it ACTIVE + verified", listToolLife(work).some((t) => t.name === name && t.lifecycle === "ACTIVE" && t.verified === true))
  const [p] = await loadActiveCreatedTools(work)
  ok("…and the tool does its own job", (await p.run({ line: "Total: 99.10 EUR" })) === "99.10")
  p.close()
}

console.log("== Run 2: similar task REUSES X, does not duplicate ==")
{
  const again = await createForGap({ cwd: work, capability: CAP, task: "parse more invoices", klass: "LARGE", make })
  ok("second call reuses, does not fork", again.ok === true && again.reused === true, JSON.stringify(again))
  const n = listToolLife(work).filter((t) => t.name === toolNameFor(CAP)).length
  ok("still one registry row", n === 1)
  const sel = selectForTurn({
    task: "parse vendor invoices",
    klass: "LARGE",
    cwd: work,
    createdTools: listToolLife(work),
    pickSkillsFn: () => [],
    nativeNames: ["read_file"],
  })
  ok("future turn offers the created tool", (sel.created || []).some((t) => t.name === toolNameFor(CAP)))
}

console.log("== Run 3–4: X fails on LARGE → next LARGE withholds X ==")
{
  const name = toolNameFor(CAP)
  for (let i = 0; i < 3; i++) {
    recordCapOutcome({ cwd: work, name, kind: "created", klass: "LARGE", ok: false, why: "wrong schema on real invoices" })
  }
  const store = loadCapLearn(work)
  ok("created tool is withheld on LARGE", shouldWithhold(store, { name, kind: "created", klass: "LARGE" }) === true)
  const sel = selectForTurn({
    task: "parse vendor invoices",
    klass: "LARGE",
    cwd: work,
    createdTools: listToolLife(work),
    pickSkillsFn: () => [],
    nativeNames: ["read_file"],
  })
  ok("selectForTurn drops the broken created tool", !(sel.created || []).some((t) => t.name === name), JSON.stringify(sel.created))
  ok("the drop is explained", (sel.trimmed || []).some((t) => t.name === name && t.kind === "created"))
  ok("MICRO is not poisoned", shouldWithhold(store, { name, kind: "created", klass: "MICRO" }) === false)
}

console.log("== live agent path is wired, not a second brain ==")
{
  const src = fs.readFileSync(path.join(path.dirname(new URL(import.meta.url).pathname), "..", "agent.js"), "utf8")
  ok("agent calls considerCreateForGaps", /considerCreateForGaps/.test(src))
  ok("agent passes createdTools into selectForTurn", /createdTools:/.test(src))
  ok("agent records created-tool outcomes", /createdNames:/.test(src))
  ok("MICRO/SMALL never enter the create branch", /turnKlass === "LARGE"/.test(src) && /ARCHITECTURAL/.test(src))
  ok("no ToolManager module exists", !fs.existsSync(path.join(path.dirname(new URL(import.meta.url).pathname), "..", "toolmanager.js")))
}

console.log(`\n== create suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
