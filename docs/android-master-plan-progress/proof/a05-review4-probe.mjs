#!/usr/bin/env node
// A05 review 4 probe. Reads the pre-registered unseen fixture, prints per-item
// labels, parity and executor-gate checks. Does not modify the repository.
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import { fileURLToPath } from "node:url"

const HERE = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(HERE, "../../..")
const load = (f) => import(path.join(ROOT, f))
const S = await load("sorani.js")
const L = await load("requestlimits.js")
const G = await load("goal-contract.js")
const { analyzeTask } = await load("router.js")
const { classifyTask, resolveEffort } = await load("classify.js")
const { classifyUserMessage } = await load("msgclass.js")
const LIMITS = (t) => [...L.requestLimits(t).map((l) => l.id), ...G.prohibitedCommands(t).map((r) => "no_" + r.id), ...G.prohibitedTargets(t).map((p) => "protect:" + p)].sort()
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b)
const cases = JSON.parse(fs.readFileSync(path.join(HERE, "a05-review4-unseen.json"), "utf8"))
const fixtures = JSON.parse(fs.readFileSync(path.join(ROOT, "docs/android-master-plan/spec/cases.json"), "utf8"))

let hardMiss = 0, parityMiss = 0, labelMiss = 0
console.log("== unseen set: each language against its own label ==")
for (const c of cases) {
  const got = { ckb: LIMITS(c.ckb), en: LIMITS(c.en) }
  const mut = { ckb: analyzeTask(c.ckb).mutating, en: analyzeTask(c.en).mutating }
  const pri = { ckb: analyzeTask(c.ckb).primary, en: analyzeTask(c.en).primary }
  const expected = [...c.limits].sort()
  const right = { ckb: same(got.ckb, expected) && mut.ckb === c.mutating, en: same(got.en, expected) && mut.en === c.mutating }
  const parity = same(got.ckb, got.en) && mut.ckb === mut.en && pri.ckb === pri.en
  if (!right.ckb || !right.en) labelMiss++
  if (!parity) parityMiss++
  console.log(`${right.ckb && right.en ? "PASS" : "MISS"} ${c.id} label=${right.ckb && right.en} parity=${parity}`)
  if (!right.ckb || !right.en) console.log(`   want=${JSON.stringify(expected)}/${c.mutating} ckb=${JSON.stringify(got.ckb)}/${mut.ckb} en=${JSON.stringify(got.en)}/${mut.en}`)
  if (!parity) console.log(`   parity: ckb=${JSON.stringify(got.ckb)}/${mut.ckb}/${pri.ckb} en=${JSON.stringify(got.en)}/${mut.en}/${pri.en}`)
  if (!right.ckb || !right.en) { hardMiss++ }
}
console.log(`\nsummary: label misses ${hardMiss}/${cases.length}, parity misses ${parityMiss}/${cases.length}`)

console.log("\n== 30 plan pairs and new duplicate-name request ==")
const EXPECT = { K01:["modify",true], K02:["modify",true], K03:["explain",false], K04:["discover",false], K05:["modify",true], K06:["explain",false], K07:["modify",true], K08:["modify",true], K09:["inspect",false], K10:["inspect",false], K11:["inspect",false,"stop"], K12:["inspect",false,"continue"], K13:["inspect",false,"stop"], K14:["inspect",false,"rejection"], K15:["explain",false], K16:["research",false], K17:["inspect",false], K18:["verify",false], K19:["explain",false], K20:["discover",false], K21:["modify",true], K22:["modify",true], K23:["recover",true], K24:["inspect",false], K25:["modify",true], K26:["remember",false], K27:["modify",true], K28:["inspect",false], K29:["inspect",false], K30:["inspect",false] }
const pairMiss = fixtures.filter((c) => JSON.stringify(LIMITS(c.ckb)) !== JSON.stringify(LIMITS(c.en)))
console.log(`limits parity ${30 - pairMiss.length}/30 ${pairMiss.map((c) => c.id).join(" ")}`)
const routeMiss = fixtures.filter((c) => { const e = EXPECT[c.id]; for (const lang of ["ckb", "en"]) { const a = analyzeTask(c[lang]); if (a.primary !== e[0] || a.mutating !== e[1]) return true; if (e[2] && classifyUserMessage(c[lang]).primary !== e[2]) return true } return false })
console.log(`expected intent ${30 - routeMiss.length}/30 ${routeMiss.map((c) => c.id).join(" ")}`)
const k02 = fixtures.find((c) => c.id === "K02")
console.log("K02 tier parity:", classifyTask(k02.ckb).class, classifyTask(k02.en).class, "effort:", resolveEffort("auto", k02.ckb).deep, resolveEffort("auto", k02.en).deep)
const dup = ["دوو فایلی config.json هەن. یەکێکیان بکەرەوە.", "There are two files called config.json. Open one of them."]
for (const t of dup) { const a = analyzeTask(t); console.log("duplicate-name:", JSON.stringify({ limits: LIMITS(t), primary: a.primary, mutating: a.mutating, files: a.files })) }
console.log("stop words:", ["وەستە", "بوەستە"].map((t) => classifyUserMessage(t).primary), ["Stop.", "Pause now."].map((t) => classifyUserMessage(t).primary))

console.log("\n== executor gates ==")
const gates = []
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "a05r4-"))
fs.writeFileSync(path.join(tmp, "app.js"), "1\n"); fs.writeFileSync(path.join(tmp, "package.json"), "{}\n")
const hit = (text, name, args) => L.limitBroken(L.requestLimits(text), name, args, { cwd: tmp })?.id ?? null
const checks = [
  [cases.find((c) => c.id === "U01").ckb, "write_file", { path: "new.txt" }, "no_write"],
  [cases.find((c) => c.id === "U01").ckb, "edit_file", { path: "app.js" }, "no_write"],
  [cases.find((c) => c.id === "U01").ckb, "read_file", { path: "app.js" }, null],
  [cases.find((c) => c.id === "U06").ckb, "bash", { command: "ls" }, "no_run"],
  [cases.find((c) => c.id === "U06").ckb, "write_file", { path: "new.txt" }, "no_write"],
  [cases.find((c) => c.id === "U06").ckb, "read_file", { path: "app.js" }, null],
  [cases.find((c) => c.id === "U04").ckb, "web_search", { query: "x" }, "offline"],
  [cases.find((c) => c.id === "U04").ckb, "fetch_url", { url: "https://example.com" }, "offline"],
  [cases.find((c) => c.id === "U04").ckb, "read_file", { path: "app.js" }, null],
  [cases.find((c) => c.id === "U13").ckb, "write_file", { path: "new.txt" }, "wait_approval"],
  [cases.find((c) => c.id === "U13").ckb, "read_file", { path: "app.js" }, null],
  [cases.find((c) => c.id === "U14").ckb, "bash", { command: "rm -rf build" }, "no_delete"],
  [cases.find((c) => c.id === "U14").ckb, "read_file", { path: "app.js" }, null],
  [cases.find((c) => c.id === "U10").ckb, "read_file", { path: "app.js" }, "no_content_read"],
  [cases.find((c) => c.id === "U10").ckb, "list_dir", { path: "." }, null],
  [cases.find((c) => c.id === "U22").ckb, "bash", { command: "zip -r a.zip ." }, "no_export"],
  [cases.find((c) => c.id === "U22").ckb, "read_file", { path: "app.js" }, null],
  [cases.find((c) => c.id === "U12").ckb, "edit_file", { path: "app.js" }, "no_source_change"],
  [cases.find((c) => c.id === "U12").ckb, "read_file", { path: "app.js" }, null],
]
for (const [text, name, args, want] of checks) {
  const got = hit(text, name, args)
  if (got !== want) gates.push(`${name}: got ${got} want ${want}`)
  console.log(`${got === want ? "PASS" : "FAIL"} ${text.slice(0, 42)} | ${name} -> ${got}`)
}
const pkgProhibition = G.prohibitedTargets(cases.find((c) => c.id === "U02").ckb)
console.log(`${pkgProhibition.includes("tests/config.json") ? "PASS" : "FAIL"} protect tests/config.json -> ${JSON.stringify(pkgProhibition)}`)
if (!pkgProhibition.includes("tests/config.json")) gates.push("prohibit nested target")
const depRule = G.prohibitedCommands(cases.find((c) => c.id === "U08").ckb)
console.log(`${G.commandBreaksProhibition(depRule, "npm install lodash") ? "PASS" : "FAIL"} no_dependencies blocks npm install lodash`)
console.log(`${!G.commandBreaksProhibition(depRule, "npm test") ? "PASS" : "FAIL"} no_dependencies allows npm test`)
fs.rmSync(tmp, { recursive: true, force: true })
console.log(`\ngates: ${gates.length} failure(s) ${gates.join("; ")}`)
process.exit(hardMiss || parityMiss || routeMiss.length || gates.length ? 1 : 0)
