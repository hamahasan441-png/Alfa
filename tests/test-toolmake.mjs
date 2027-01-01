#!/usr/bin/env node
/**
 * Plan 3.1 increment 6: tools that really do their job. The model is scripted;
 * everything after it (isolation, examples, approval, rollback) is the real one.
 */
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { spawn } from "node:child_process"
import { fileURLToPath } from "node:url"

const HERE = path.dirname(fileURLToPath(import.meta.url))
const TMP = fs.mkdtempSync(path.join(os.tmpdir(), "alfa-toolmake-"))
process.env.FORGE_HOME = path.join(TMP, "home")
const tc = await import("../toolcreate.js")
const { makeTool, formatTool, MAX_REPAIRS } = await import("../toolmake.js")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? " — " + String(extra).slice(0, 600) : ""}`) } }
const work = (n) => { const d = path.join(TMP, n); fs.mkdirSync(d); return d }

// what the model answers
const CSV_DESIGN = {
  description: "Reads a CSV file and returns its rows as objects", output: "array",
  input: { type: "object", properties: { file: { type: "string" } }, required: ["file"] },
  examples: [
    { args: { file: "a.csv" }, files: { "a.csv": "name,age\nSara,30\n" }, expect: [{ name: "Sara", age: "30" }] },
    { args: { file: "b.csv" }, files: { "b.csv": "x\n" }, expect: [] },
    { args: { file: "c.csv" }, files: { "c.csv": "a,b\n1,2\n3,4\n" }, expect: [{ a: "1", b: "2" }, { a: "3", b: "4" }] },
    { args: { file: "d.csv" }, files: { "d.csv": 'n,q\n"Doe, J","say ""hi"""\n' }, expect: [{ n: "Doe, J", q: 'say "hi"' }] },
  ],
}
const NAIVE = `import fs from "node:fs"
import path from "node:path"
export async function run({ file }, { cwd }) {
  const [head, ...rows] = fs.readFileSync(path.join(cwd, file), "utf8").trim().split("\\n").map((l) => l.split(","))
  return rows.map((r) => Object.fromEntries(head.map((h, i) => [h, r[i]])))
}`
const GOOD = `import fs from "node:fs"
import path from "node:path"
export async function run({ file }, { cwd }) {
  const t = fs.readFileSync(path.join(cwd, file), "utf8"), rows = [[]]
  let cell = "", q = false
  for (let i = 0; i < t.length; i++) {
    const c = t[i]
    if (q) { if (c === '"' && t[i + 1] === '"') { cell += c; i++ } else if (c === '"') q = false; else cell += c }
    else if (c === '"') q = true
    else if (c === ",") { rows.at(-1).push(cell); cell = "" }
    else if (c === "\\n") { rows.at(-1).push(cell); cell = ""; rows.push([]) }
    else if (c !== "\\r") cell += c
  }
  if (cell || rows.at(-1).length) rows.at(-1).push(cell)
  const [head, ...rest] = rows.filter((r) => r.length)
  return rest.map((r) => Object.fromEntries(head.map((h, i) => [h, r[i] ?? ""])))
}`
const model = (design, codes) => { const log = []; let n = 0; const ask = async (q) => { log.push(q); return { json: /You design/.test(q.system) ? design : { code: codes[Math.min(n++, codes.length - 1)] } } }; return { ask, log } }

try {
  console.log("== CSV to JSON: wrong code is repaired, and a file nobody tested on converts correctly ==")
  const dir = work("csv")
  {
    const m = model(CSV_DESIGN, [NAIVE, GOOD])
    const r = await makeTool({ cwd: dir, want: "turn a CSV file into JSON", ask: m.ask })
    ok("verified on the second try", r.ok && r.attempts === 2 && r.lifecycle === "VERIFIED", JSON.stringify(r).slice(0, 500))
    ok("the writer never saw the held-out example, only that one fails", m.log.slice(1).every((q) => !/Doe, J/.test(q.content)) && /have not seen also fail/.test(m.log[2].content))
    ok("nothing was activated", tc.listToolLife(dir)[0].lifecycle === "VERIFIED" && (await tc.loadActiveCreatedTools(dir)).length === 0)
    ok("what a person reads first: tested, hidden examples, rights", /4 of 4 examples right, 1 of them hidden/.test(formatTool(tc.readToolRecord(dir, r.name), [])), formatTool(tc.readToolRecord(dir, r.name), []))
    ok("no one approved: refused", tc.activateTool(dir, r.name).needsApproval === true)
    ok("approved: active", tc.activateTool(dir, r.name, { approved: true }).ok)
    fs.writeFileSync(path.join(dir, "held.csv"), 'ناو,شار\r\n"ئەحمەد, کوڕ",هەولێر\r\nژیان,"دهۆک ""کۆن"""\r\n')
    const [t] = await tc.loadActiveCreatedTools(dir)
    const got = JSON.parse(await t.run({ file: "held.csv" }))
    ok("a held-out file: Sorani text, quotes, commas, Windows line ends", JSON.stringify(got) === JSON.stringify([{ "ناو": "ئەحمەد, کوڕ", "شار": "هەولێر" }, { "ناو": "ژیان", "شار": 'دهۆک "کۆن"' }]), JSON.stringify(got))
    t.close()
  }

  console.log("== code that stays wrong stays inactive ==")
  {
    const d = work("wrong"), m = model(CSV_DESIGN, [NAIVE])
    const r = await makeTool({ cwd: d, want: "csv again", ask: m.ask })
    ok(`given up after ${MAX_REPAIRS} repairs`, r.ok === false && r.attempts === MAX_REPAIRS + 1 && m.log.length === 2 + MAX_REPAIRS, r.reason)
    ok("INACTIVE, and not even an approval turns it on", tc.listToolLife(d)[0].lifecycle === "INACTIVE" && tc.activateTool(d, r.name, { approved: true }).ok === false)
    const type = model({ ...CSV_DESIGN, examples: CSV_DESIGN.examples }, [`export async function run() { return [{ right: "type" }] }`])
    ok("the right type with the wrong answer is wrong", (await makeTool({ cwd: d, want: "csv typed", ask: type.ask })).ok === false)
    const same = await makeTool({ cwd: d, want: "constant", ask: model({ ...CSV_DESIGN, examples: [{ args: {}, expect: [] }, { args: { file: "x" }, expect: [] }] }, [GOOD]).ask })
    ok("examples that all expect the same are refused", /same answer/.test(same.reason), same.reason)
    const no = await makeTool({ cwd: d, want: "predict lottery numbers", ask: async () => ({ json: { why_not: "no function can" } }) })
    ok("the model may say that no tool can do it", /no function can/.test(no.reason))
  }

  console.log("== the person's own example leads, and one of theirs is held out ==")
  {
    const d = work("given")
    const given = [{ files: { "s.csv": "k\nv\n" }, expect: [{ k: "v" }] }, { files: { "t.csv": 'k\n"a,b"\n' }, expect: [{ k: "a,b" }] }]
    const m = model({ ...CSV_DESIGN, given_args: [{ file: "s.csv" }, { file: "t.csv" }] }, [GOOD])
    const r = await makeTool({ cwd: d, want: "mine", examples: given, ask: m.ask })
    const ex = tc.readToolRecord(d, r.name).examples
    ok("used with the arguments of the design", r.ok && ex[0].files["s.csv"] && ex[0].args.file === "s.csv" && ex.at(-1).heldOut === true && ex.at(-1).files["t.csv"], r.reason ?? JSON.stringify(ex.at(-1)))
  }

  console.log("== rights: asked one by one, and a no stays a no ==")
  {
    const d = work("rights")
    const design = { description: "writes a note file", output: "string", input: { type: "object", properties: { text: { type: "string" } } }, needs: { write: ["."], network: true }, examples: [{ args: { text: "a" }, expect: "saved a" }, { args: { text: "b" }, expect: "saved b" }] }
    const code = `import fs from "node:fs"\nimport path from "node:path"\nexport async function run({ text }, { cwd }) { fs.writeFileSync(path.join(cwd, "note.txt"), text); return "saved " + text }`
    const r = await makeTool({ cwd: d, want: "save a note", ask: model(design, [code]).ask })
    ok("tested in a folder of its own, not in the project", r.ok && !fs.existsSync(path.join(d, "note.txt")), r.reason)
    ok("it says what it asks for", tc.needsOf(tc.readToolRecord(d, r.name)).map((n) => n.id).join() === "network,write:.")
    const act = tc.activateTool(d, r.name, { approved: true, allow: ["network"] })
    ok("one right given, one denied", act.ok && act.denied.join() === "write:.")
    const [t] = await tc.loadActiveCreatedTools(d)
    const err = await t.run({ text: "x" }).then(() => "", (e) => e.message)
    ok("the denied one does not work", /denied|permission|access/i.test(err) && !fs.existsSync(path.join(d, "note.txt")), err)
    t.close()
    tc.deactivateTool(d, r.name)
    ok("switched off and on, it is still denied", tc.activateTool(d, r.name, { approved: true, allow: ["network"] }).denied.join() === "write:.")
    const r2 = await makeTool({ cwd: d, want: "save a note", ask: model(design, [code + "\n// v2"]).ask, replace: true })
    ok("a new version remembers the no", r2.version === 2 && /you said no/.test(formatTool(tc.readToolRecord(d, r2.key), tc.needsOf(tc.readToolRecord(d, r2.key)))), r2.reason)
    tc.refuseTool(d, r2.key)
    ok("refused: the version in use stays as it was", tc.readToolRecord(d, r.name).version === 1 && tc.readToolRecord(d, r.name).lifecycle === "ACTIVE")
  }

  console.log("== versions ==")
  {
    const r = await makeTool({ cwd: dir, want: "turn a CSV file into JSON", ask: model(CSV_DESIGN, [GOOD + "\n// v2"]).ask, replace: true })
    const id = r.name
    ok("v1 keeps working until v2 is approved", r.ok && r.version === 2 && tc.readToolRecord(dir, id).version === 1 && tc.readToolRecord(dir, id).lifecycle === "ACTIVE", r.reason)
    ok("approved, v2 takes over", tc.activateTool(dir, id, { approved: true }).already === true && tc.activateTool(dir, r.key, { approved: true }).version === 2 && tc.readToolRecord(dir, id).version === 2)
    const back = tc.rollbackTool(dir, id)
    ok("rolled back to v1, which runs", back.ok && back.version === 1 && back.from === 2 && (await tc.loadActiveCreatedTools(dir)).length === 1, JSON.stringify(back))
    const file = path.join(tc.toolFolder(dir), tc.readToolRecord(dir, id).file)
    fs.appendFileSync(file, "\n// edited\n")
    ok("a file changed after approval does not load", (await tc.loadActiveCreatedTools(dir)).length === 0)
  }

  console.log("== names ==")
  {
    const a = tc.toolNameFor("گۆڕینی فایل"), b = tc.toolNameFor("خوێندنەوەی پسوولە")
    ok("two Sorani names are readable and different", a !== b && /^x_goryny_fayl_[0-9a-f]{6}$/.test(a) && /psula/.test(b), `${a} ${b}`)
    ok("same slug, different name: still two tools", tc.toolNameFor("csv!") !== tc.toolNameFor("csv?"))
    ok("the same capability always gets the same name", tc.toolNameFor("CSV to  JSON") === tc.toolNameFor("csv to json"))
    const d = work("two")
    for (const want of ["گۆڕینی فایل", "خوێندنەوەی پسوولە"]) { const r = await makeTool({ cwd: d, want, ask: model(CSV_DESIGN, [GOOD]).ask }); tc.activateTool(d, r.name, { approved: true }) }
    ok("both live side by side", (await tc.loadActiveCreatedTools(d)).map((t) => t.name).sort().join() === [a, b].sort().join())
  }

  console.log("== the real command line ==")
  {
    const { scriptedModel } = await import("./token-probe.mjs")
    const d = work("cli"), home = work("clihome")
    fs.writeFileSync(path.join(d, "in.csv"), "k\nv\n"); fs.writeFileSync(path.join(d, "out.json"), '[{"k":"v"}]')
    const m = await scriptedModel((j) => (/You design/.test(JSON.stringify(j.messages)) ? JSON.stringify({ ...CSV_DESIGN, given_args: [{ file: "in.csv" }] }) : JSON.stringify({ code: GOOD })))
    fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({ activeProvider: "stub", providers: { stub: { protocol: "openai", baseUrl: m.url, model: "stub-model", apiKey: "k" } } }))
    const alfa = (...a) => new Promise((res) => { const k = spawn(process.execPath, [path.join(HERE, "..", "alfa.js"), ...a], { cwd: d, env: { PATH: process.env.PATH, HOME: home, FORGE_HOME: home, NO_PROXY: "127.0.0.1" }, stdio: ["ignore", "pipe", "pipe"] }); let out = ""; k.stdout.on("data", (x) => { out += x }); k.stderr.on("data", (x) => { out += x }); k.on("close", (code) => res({ code, out })) })
    const r = await alfa("tool", "make", "turn CSV into JSON", "--in", "in.csv", "--out", "out.json")
    const name = tc.toolNameFor("turn CSV into JSON")
    ok("made and tested; with nobody there it waits", r.code === 0 && new RegExp(`alfa tool activate ${name}`).test(r.out) && /5 of 5 examples right/.test(r.out), r.out)
    const act = await alfa("tool", "activate", name)
    ok("an agent's shell cannot approve it", act.code === 1 && /person has to approve/.test(act.out), act.out)
    ok("tested again from the command line", (await alfa("tool", "test", name)).code === 0)
    await m.stop()
  }
} finally { fs.rmSync(TMP, { recursive: true, force: true }) }
console.log(`\n${PASS} passed, ${FAIL} failed`)
process.exit(FAIL ? 1 : 0)
