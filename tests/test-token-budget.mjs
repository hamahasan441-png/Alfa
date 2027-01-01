/**
 * Plan 3.1 increment 1: a run may not quietly start sending more.
 *
 * Every scenario runs the real command line against a scripted local model and
 * compares what was sent with measure/token-ceilings.json. More than 5% above
 * the recorded value fails. When a change saves tokens, lower the recorded
 * value in the same pull request so the saving cannot be lost again.
 */
import assert from "node:assert/strict"
import fs from "node:fs"
import path from "node:path"
import { fileURLToPath } from "node:url"
import { SCENARIOS, runScenario, overCeiling } from "./token-probe.mjs"

const here = path.dirname(fileURLToPath(import.meta.url))
const ledger = JSON.parse(fs.readFileSync(path.join(here, "..", "measure", "token-ceilings.json"), "utf8"))
let n = 0
const t = async (name, fn) => {
  try { await fn(); n++; console.log(`  ok   ${name}`) }
  catch (e) { console.log(`  FAIL ${name}\n       ${e.stack}`); process.exitCode = 1 }
}

await t("the guard itself: 5% passes, more fails, a missing number fails", () => {
  assert.equal(overCeiling(1050, 1000), false)
  assert.equal(overCeiling(1051, 1000), true)
  assert.equal(overCeiling(900, 1000), false)
  assert.equal(overCeiling(NaN, 1000), true)
  assert.equal(overCeiling(1000, undefined), true)
})
await t("every scenario has a recorded value, and the live evaluation is not claimed", () => {
  for (const name of Object.keys(SCENARIOS)) assert.ok(ledger.recorded[name] > 0, name)
  assert.equal(typeof ledger.liveEval.ran, "boolean")
  if (!ledger.liveEval.ran) assert.ok(ledger.liveEval.reason)
})
for (const name of Object.keys(SCENARIOS)) {
  await t(`${name}: sends no more than recorded + ${Math.round(ledger.tolerance * 100)}%`, async () => {
    const r = await runScenario(name)
    const recorded = ledger.recorded[name]
    console.log(`       ${name}: ${r.tokens} sent, ${recorded} recorded, ${ledger.main[name]} on main (${(100 * (r.tokens / ledger.main[name] - 1)).toFixed(1)}%)`)
    assert.equal(r.exit, 0, r.output.slice(-800))
    // fewer tokens because the run stopped early is not a saving
    assert.equal(r.steps, `${SCENARIOS[name].steps.length}/${SCENARIOS[name].steps.length}`, "the whole script ran")
    if (name === "fix" || name === "persist") assert.ok(r.fixed, "the file is fixed")
    assert.ok(!overCeiling(r.tokens, recorded, ledger.tolerance), `${name} sent ${r.tokens} tokens; the limit is ${Math.floor(recorded * (1 + ledger.tolerance))}`)
    if (r.tokens < recorded * 0.9) console.log(`       note: ${name} is well below its record — lower measure/token-ceilings.json`)
  })
}
console.log(`\n${n} passed`)
