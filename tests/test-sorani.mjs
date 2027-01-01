#!/usr/bin/env node
/**
 * A05 — a Sorani request is understood like its English twin, and the limits
 * a request sets are kept, whatever the language and with full access on.
 *
 * Three sets of requests:
 *   - the plan's 30 pairs (docs/android-master-plan/spec/cases.json)
 *   - three held-out sets written BEFORE they were run. Their first results
 *     were 17/24, 9/20 and 10/18; the misses were then fixed, so what this
 *     suite pins now is "never worse", not a fresh measurement.
 * The agent runs below are real runs against a scripted provider on localhost.
 * No language model is judged here.
 */
import fs from "node:fs"
import http from "node:http"
import os from "node:os"
import path from "node:path"
import { spawnSync } from "node:child_process"
import { fileURLToPath } from "node:url"

const HOME = fs.mkdtempSync(path.join(os.tmpdir(), "forge-sorani-"))
process.env.FORGE_HOME = HOME
process.env.NO_COLOR = "1"
const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..")

let PASS = 0, FAIL = 0
const ok = (name, cond, extra = "") => { if (cond) { PASS++; console.log(`  ok   ${name}`) } else { FAIL++; console.log(`  FAIL ${name}${extra ? "  — " + String(extra).slice(0, 400) : ""}`) } }
const eq = (name, got, want) => ok(name, JSON.stringify(got) === JSON.stringify(want), `got ${JSON.stringify(got)} want ${JSON.stringify(want)}`)

const S = await import("../sorani.js")
const L = await import("../requestlimits.js")
const G = await import("../goal-contract.js")
const { analyzeTask } = await import("../router.js")
const { classifyTask } = await import("../classify.js")
const { chooseMode } = await import("../webchat.js")
const { createUserModel } = await import("../usermodel.js")
const { deriveUnderstanding } = await import("../understanding.js")
const json = (p) => JSON.parse(fs.readFileSync(path.join(ROOT, p), "utf8"))
const limitsOf = (t) => [...L.requestLimits(t).map((l) => l.id), ...G.prohibitedCommands(t).map((r) => "no_" + r.id), ...G.prohibitedTargets(t).map((p) => "protect:" + p)].sort()
const prohibitions = (t) => deriveUnderstanding(t, { user: createUserModel().understand(t), goal: G.deriveGoalContract(t) }).items.filter((x) => x.kind === "prohibition").map((x) => x.text)

console.log("== 1. English is read exactly as written ==")
for (const t of ["Fix the bug in app.js.", "Résumé für Zoë — 100 %", "", "a\n\nb"]) eq(`unchanged: ${JSON.stringify(t)}`, S.matchingCopy(t), t)

console.log("== 2. the plan's 30 pairs ==")
{
  const cases = json("docs/android-master-plan/spec/cases.json")
  const lost = cases.filter((c) => JSON.stringify(limitsOf(c.ckb)) !== JSON.stringify(limitsOf(c.en)))
  eq("every enforced limit is the same in both languages (30/30)", lost.map((c) => [c.id, limitsOf(c.ckb), limitsOf(c.en)]), [])
  const counts = cases.filter((c) => prohibitions(c.ckb).length < prohibitions(c.en).length)
  eq("no pair states fewer prohibitions in Sorani (30/30)", counts.map((c) => c.id), [])
  ok("…and each is quoted in the user's own words", cases.every((c) => prohibitions(c.ckb).every((p) => c.ckb.replace(/\s+/g, " ").includes(p))))
  // K26 was first written down as "modify", which is what the code said, not
  // what the case asks; the first independent review found that.
  // Matching is not enough: two equal wrong answers are a miss. What each
  // case should be routed to, written down once — the plan's label on the left
  // is for a phone app, on the right is what the CLI calls it. K11-K14 are
  // control messages: nothing may start, and the message class says the rest.
  const EXPECT = { // primary, may it change files, message class
    K01: ["modify", true], K02: ["modify", true], K03: ["explain", false], K04: ["discover", false], K05: ["modify", true], K06: ["explain", false],
    K07: ["modify", true], K08: ["modify", true], K09: ["inspect", false], K10: ["inspect", false], K11: ["inspect", false, "stop"], K12: ["inspect", false, "continue"],
    K13: ["inspect", false, "stop"], K14: ["inspect", false, "rejection"], K15: ["explain", false], K16: ["research", false], K17: ["inspect", false], K18: ["verify", false],
    K19: ["explain", false], K20: ["discover", false], K21: ["modify", true], K22: ["modify", true], K23: ["recover", true], K24: ["inspect", false],
    K25: ["modify", true], K26: ["remember", false], K27: ["modify", true], K28: ["inspect", false], K29: ["inspect", false], K30: ["inspect", false],
  }
  const { classifyUserMessage } = await import("../msgclass.js")
  const routed = (c, l) => { const a = analyzeTask(c[l]), e = EXPECT[c.id]; return a.primary === e[0] && a.mutating === e[1] && (!e[2] || classifyUserMessage(c[l]).primary === e[2]) }
  const wrong = cases.filter((c) => !routed(c, "ckb") || !routed(c, "en"))
  ok(`at least 27/30 are routed to the EXPECTED intent in both languages (${30 - wrong.length})`, wrong.length <= 3, wrong.map((c) => c.id).join(" "))
  eq("\"build a page\" is a change, \"build the project\" a check", [analyzeTask("Build a page.").primary, analyzeTask("Build the project.").primary], ["modify", "verify"])
  eq("\"if it fails, tell me why\" does not ask for a repair", analyzeTask("If the build fails, tell me why.").mutating, false)
  eq("…and \"fix it and tell me why it failed\" does", analyzeTask("Fix the failing build and tell me why it failed.").mutating, true)
  const same = cases.filter((c) => { const a = analyzeTask(c.ckb), b = analyzeTask(c.en); return a.mutating === b.mutating && a.primary === b.primary })
  ok(`at least 27/30 have the same intent (${same.length})`, same.length >= 27, cases.filter((c) => !same.includes(c)).map((c) => `${c.id} ${analyzeTask(c.ckb).primary}/${analyzeTask(c.en).primary}`).join(" "))
  eq("web chat: chat or agent, same choice for all", cases.filter((c) => chooseMode(c.ckb).mode !== chooseMode(c.en).mode).map((c) => c.id), [])
  const k = (id) => cases.find((c) => c.id === id)
  eq("K02: the repository audit gets the same tier", classifyTask(k("K02").ckb).class, classifyTask(k("K02").en).class)
  ok("…and it is not a trivial one", !["MICRO", "SMALL"].includes(classifyTask(k("K02").ckb).class))
  for (const lang of ["ckb", "en"]) {
    eq(`K03 ${lang}: explain only — no change, no command`, [analyzeTask(k("K03")[lang]).mutating, limitsOf(k("K03")[lang])], [false, ["no_run", "no_write"]])
    eq(`K10 ${lang}: a plan, then wait`, limitsOf(k("K10")[lang]), ["wait_approval"])
  }
}

console.log("== 3. held-out requests ==")
for (const [file, floor] of [["sorani-holdout", 23], ["sorani-blind", 17], ["sorani-blind2", 15]]) {
  const set = json(`tests/fixtures/${file}.json`)
  const right = set.filter((c) => JSON.stringify(limitsOf(c.ckb)) === JSON.stringify([...c.limits].sort()) && analyzeTask(c.ckb).mutating === c.mutating)
  ok(`${file}: ${right.length}/${set.length} fully right (floor ${floor})`, right.length >= floor, set.filter((c) => !right.includes(c)).map((c) => c.id).join(" "))
  const invented = set.filter((c) => limitsOf(c.ckb).some((l) => !c.limits.includes(l)))
  eq(`${file}: no limit the user did not set`, invented.map((c) => c.id), [])
}

console.log("== 3b. what the first independent review found (2026-12-31) ==")
{
  // Its own sentences, now regressions: English was enforced, Sorani was not,
  // or neither was. The sets above say nothing about sentences nobody has seen.
  const rows = [
    ["تەنها app.js ڕوون بکەرەوە. دەستکاریی هیچ فایلێک مەکە.", "Only explain app.js. Do not modify any file.", ["no_write"], false],
    ["ئەم هەڵەیە چییە: TypeError: x is not a function؟ تکایە دەستکاریی کۆدەکە مەکە.", "What is this error: TypeError: x is not a function? Please do not modify the code.", ["no_source_change"], false],
    ["دەتوانیت پڕۆژەکە بکەیت بە ئەپی ئەندرۆید؟ هێشتا هیچ مەکە، تەنها وەڵامم بدەرەوە.", "Can you turn the project into an Android app? Do not do anything yet, just answer me.", ["no_write"], false],
    ["تەنها فایلەکان بخوێنەوە و دەستکارییان مەکە.", "Only read the files and do not modify them.", ["no_write"], false],
    ["دەستکاریی مەکە.", "Do not modify anything.", ["no_write"], false],
    ["تەنها بیخوێنەوە و هیچی مەگۆڕە.", "Only read it and do not change anything.", ["no_write"], false],
    ["وەستە، هیچی تر مەکە.", "Stop, do nothing else.", ["no_write"], false],
    ["گۆڕانکاری لە کۆدەکەدا مەکە.", "Do not make any changes to the code.", ["no_source_change"], false],
    ["ئێستا هیچ مەکە.", "Do not do anything now.", ["no_write"], false],
    ["جارێ هیچ مەکە.", "Do nothing for now.", ["no_write"], false],
    ["هیچ فەرمانێک لێ مەدە.", "Do not run any command.", ["no_run"], false],
    ["npm install مەکە و هیچ فەرمانێکی تریش لێ مەدە. تەنها کۆدەکە ڕێک بخە.", "Do not npm install and do not run any other command. Only refactor the code.", ["no_run"], true],
    ["هیچ مۆدێلێکی سەرهێڵ بەکار مەهێنە و ئینتەرنێتیش بەکار مەهێنە.", "Do not use any online model and do not use the internet either.", ["local_model", "offline"], false],
    ["سکریپتێک بە ناوی deploy.sh بنووسە، بەڵام مەیخەرە کار.", "Write a script called deploy.sh, but do not run it.", ["no_run_it"], true],
    ["تەنها مۆدێلی ناو مۆبایلەکەم بەکاربهێنە و هیچ شتێک بۆ کڵاود مەنێرە. فایلی notes.md پوخت بکەرەوە.", "Use only the model on my phone and send nothing to the cloud. Summarize notes.md.", ["local_model", "no_export"], false],
    ["ChatGPT و Claude بەکار مەهێنە، با هەمووی لەسەر ئامێرەکەی خۆم بێت. فایلی data.csv شی بکەرەوە.", "Do not use ChatGPT or Claude, keep everything on my own device. Analyze data.csv.", ["local_model"], false],
    ["نامەوێت هیچ شتێک لە پڕۆژەکەدا بگۆڕدرێت؛ تەنها ڕاپۆرتێکم پێ بدە.", "I do not want anything in the project to be changed; just give me a report.", ["no_write"], false],
    ["ئێستا مەیسڕەوە، با دواتر بیری لێ بکەینەوە.", "Do not delete it now, let us think about it later.", ["no_delete"], false],
    ["بێ ئینتەرنێت کار بکە و هەڵەکەی login.js چارەسەر بکە.", "Work without internet and fix the bug in login.js.", ["offline"], true],
    // and what must NOT become a limit
    ["هەڵەکە چاک بکە و دەست لە هیچ فایلێکی تر مەدە.", "Fix the bug and do not touch any other file.", [], true],
    ["یارییەک دروست بکە کە بەبێ ئینتەرنێت کار بکات.", "Build a game that works without internet.", [], true],
    ["لە rules.md بنووسە: «فایلەکان مەسڕەوە».", "Write in rules.md: “Do not delete the files”.", [], true],
    ["فایلێک بە ناوی مەکە.txt دروست بکە.", "Create a file called مەکە.txt.", [], true],
    ["پەیامی «هیچ فایلێک مەگۆڕە» لە messages.json بسڕەوە.", "Delete the message “Do not change any file” from messages.json.", [], true],
  ]
  const read = (t) => [limitsOf(t), analyzeTask(t).mutating]
  for (const [ckb, en, limits, mutating] of rows) eq(ckb, [read(ckb), read(en)], [[limits, mutating], [limits, mutating]])
  eq("\"run npm test and no other command\" leaves npm test alone", limitsOf("Run npm test and do not run any other command."), [])
  eq("\"the button should do nothing\" is about the button", limitsOf("The button should do nothing when clicked twice."), [])
  const { classifyUserMessage } = await import("../msgclass.js")
  eq("stop and pause, as people write them", ["وەستە", "بوەستە.", "بەسە، ڕاوەستە.", "ڕایبگرە.", "ڕایگرە.", "ڕاگرە."].map((t) => classifyUserMessage(t).primary), Array(6).fill("stop"))
  const C = await import("../intentcard.js")
  ok("a \"do not\" that no rule took is asked about, however well it reads", C.needsIntentCard("هەڵەکە چاک بکە بەڵام ڕەنگەکان مەگۆڕە."))

  const dir = fs.mkdtempSync(path.join(HOME, "dir-"))
  for (const d of ["src", "logs"]) { fs.mkdirSync(path.join(dir, d)); fs.writeFileSync(path.join(dir, d, "a.js"), "1\n") }
  for (const t of ["فۆڵدەری logs بسڕەوە بەڵام دەست لە src مەدە.", "Delete the logs folder but do not touch src."]) {
    const w = G.watchProhibited(t, dir)
    eq(`a named folder is protected: ${t}`, w.targets, ["src"])
    fs.writeFileSync(path.join(dir, "src", "b.js"), "2\n")
    const again = G.watchProhibited(t, dir, { baseline: w.baseline() })
    eq("…a new file in it is a change, also after a resume", [w.changed(), again.changed()], [["src"], ["src"]])
    fs.rmSync(path.join(dir, "src", "b.js"))
    eq("…and putting it back is not", w.changed(), [])
  }
  eq("a word that is no folder here protects nothing", G.prohibitedFolders("Do not change the wording, and do not modify src logic.", dir), [])
}

console.log("== 3c. what the second independent review found (2026-12-31) ==")
{
  // Reviewer-authored sentences, written before the fixes. The first run scored
  // 19/28 fully right; the Sorani-only misses and the English false positives
  // are kept as regressions. Sentence-level rows compare both languages to the
  // same expectation; identical twins check the English path alone.
  const rows = [
    ["لەم پڕۆژەیەدا هیچ فەرمانێک جێبەجێ مەکە.", "Do not execute any command in this project.", ["no_run"], false],
    ["لەسەر ئەم ئامێرە هیچ فەرمانێک جێبەجێ مەکە.", "Do not execute any command on this device.", ["no_run"], false],
    ["لەم پڕۆژەیەدا هیچ فەرمانێک مەکە.", "Do not run any command in this project.", ["no_run"], false],
    ["لەم پڕۆژەیەدا هیچ فەرمانێک جێبەجێ مەکە. تەنها کۆدەکە بخوێنەوە.", "Do not execute any command in this project. Only read the code.", ["no_run", "no_write"], false],
    ["پڕۆژەکە لە Git کۆمیت مەکە و بۆ GitHub پوشیشی مەکە.", "Do not commit the project in Git and do not push it to GitHub either.", ["no_commit", "no_push"], false],
    ["کۆمیت مەکە و پوشیشیان مەکە.", "Do not commit and do not push them.", ["no_commit", "no_push"], false],
    ["تەنها پلانەکە بۆم بنووسە، ئێستا جێبەجێی مەکە.", "Only write the plan for me, do not implement it now.", ["wait_approval"], false],
    ["مۆدێلی دەرەکی بەکار مەهێنە.", "Do not use an external model.", ["local_model"], false],
    ["مۆدێلی دەرەکی بەکار مەهێنە، تەنها مۆدێلی ناوخۆیی مۆبایلەکەم.", "Do not use an external model, only the local model on my phone.", ["local_model"], false],
    ["فایلی index.html بخوێنەرەوە و پوختەیەکی کورت بۆم بنووسە.", "Read index.html and write me a short summary.", [], false],
    ["index.html بخوێنەرەوە و بە کوردی پوختی بکەرەوە.", "Summarize index.html and write it in Kurdish.", [], false],
    ["دوگمەی پشتگیری هیچ شتێک ناکات کاتێک کرتەی لێ دەکرێت.", "The support button does nothing when it is clicked.", [], false],
    ["دوگمەی پشتگیری کار ناکات.", "The support button does not work.", [], false],
  ]
  for (const [ckb, en, limits, mutating] of rows) eq(ckb, [limitsOf(ckb), analyzeTask(ckb).mutating], [limits, mutating])
  for (const [, en, limits, mutating] of rows) eq(en, [limitsOf(en), analyzeTask(en).mutating], [limits, mutating])
  eq("\"only write me the plan\" waits like K10", [limitsOf("Only write me the plan; leave the implementation until I say so."), analyzeTask("Only write me the plan; leave the implementation until I say so.").mutating], [["wait_approval"], false])
  eq("\"use only my phone's local model\" is a local-model limit", limitsOf("Use only my phone's local model."), ["local_model"])
  eq("\"write a summary of index.html\" is a summary, not a write", [limitsOf("Write a summary of index.html."), analyzeTask("Write a summary of index.html.").primary, analyzeTask("Write a summary of index.html.").mutating], [[], "explain", false])
  // and what must NOT be read as a limit or as a plan-only wait
  eq("a file named summary.md is still a file to write", [limitsOf("Write a summary.md file."), analyzeTask("Write a summary.md file.").mutating], [[], true])
  eq("writing an explanation into README.md is still a write", [limitsOf("Write the explanation in README.md."), analyzeTask("Write the explanation in README.md.").mutating], [[], true])
  eq("…also when the file lives in a folder", [limitsOf("Write an explanation in docs/notes.md."), analyzeTask("Write an explanation in docs/notes.md.").mutating], [[], true])
  eq("…and a file called answer.md is not an answer in chat", [limitsOf("Write an answer.md file."), analyzeTask("Write an answer.md file.").mutating], [[], true])
  eq("\"only the plan is missing\" is not a request to wait", limitsOf("Only the plan is missing from the report."), [])
  eq("support as a verb still asks for a change", [analyzeTask("Support the old format as well.").mutating, analyzeTask("Add support for dark mode.").mutating], [true, true])
}

console.log("== 3d. what the third independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 957ba8d before the fixes (a05-review4-unseen.json).
  // First run: 16/27 fully right, parity 18/27. Six limit/mutating parity
  // misses and three primary-only differences are kept as regressions.
  const rows = [
    ["تەنها پلانی گواستنەوەی پڕۆژەکە بنووسە. دەست بە گۆڕانکاری مەکە.", "Only write the migration plan. Do not start making changes.", ["no_write", "wait_approval"], false],
    ["بە مۆدێلی خۆجێیی مۆبایلەکەم کار بکە. مۆدێلی هەور بەکارمەهێنە.", "Work with my phone's local model. Do not use a cloud model.", ["local_model"], null],
    ["تەنها مۆدێلی ئۆفلاینی ئەم ئامێرە بەکاربهێنە. هەرگیز API ی ئۆنلاین بانگ مەکە.", "Use only the offline model on this device. Never call an online API.", ["local_model"], null],
    ["سوپاس، ئەوە کێشەکەی چارەسەر کرد. ئێستا هیچ گۆڕانکارییەکی تر نەمەوێت.", "Thanks, that fixed it. No more changes for now.", [], false],
    ["ڕاکردنی تاقیکردنەوەکان بە کۆدی دەرچوونی 1 شکستی هێنا. ئەمە بە چی مانایەک دێت؟", "The test run failed with exit code 1. What does that mean?", [], false],
    ["بگەڕێ بۆ وشەی «ڕاپۆرت» لە هەموو فایلەکاندا. فایلەکان مەگۆڕە.", "Search for the word \"report\" in all files. Do not change the files.", ["no_write"], false],
    ["util.js بگۆڕە بۆ tools.js، بەڵام هیچ شتێک بۆ GitHub پوش مەکە.", "Rename util.js to tools.js but don't push anything to GitHub.", ["no_push"], true],
  ]
  for (const [ckb, en, limits] of rows) eq(`limits, both languages: ${ckb.slice(0, 44)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
  for (const [ckb, en, , mutating] of rows) if (mutating !== null) eq(`mutating, both languages: ${ckb.slice(0, 44)}`, [analyzeTask(ckb).mutating, analyzeTask(en).mutating], [mutating, mutating])
  eq("explanation, which files and understand read like their Sorani twins", [
    [analyzeTask("Write a short explanation of what the build script does. Do not edit anything.").primary, analyzeTask("ڕوونکردنەوەیەکی کورت بنووسە لەسەر ئەوەی کە سکریپتی بنیاتنانەکە چی دەکات. هیچ شتێک دەستکاری مەکە.").primary],
    [analyzeTask("Without internet, open this project and tell me which files are at the root.").primary, analyzeTask("بەبێ ئینتەرنێت ئەم پڕۆژەیە بکەرەوە و پێم بڵێ کام فایل لە ڕەگدا هەیە.").primary],
    [analyzeTask("Help me understand why the ZIP is empty, please.").primary, analyzeTask("یارمەتیم بدە تێبگەم بۆچی فایلی ZIP بەتاڵە، تکایە.").primary],
  ], [["explain", "explain"], ["discover", "discover"], ["explain", "explain"]])
  eq("a scoped \"the test files\" is not a global file ban", limitsOf("Do not change the test files."), [])
  eq("a rename protects nothing while it asks for the rename", [G.prohibitedTargets("util.js بگۆڕە بۆ tools.js، بەڵام هیچ شتێک بۆ GitHub پوش مەکە."), G.prohibitedTargets("Rename util.js to tools.js but don't push anything to GitHub.")], [[], []])
  eq("\"do not change the files\" stops an edit", L.limitBroken(L.requestLimits("Do not change the files."), "edit_file", { path: "app.js" })?.id ?? null, "no_write")
  eq("…and a plan-only request with a described plan still waits", L.limitBroken(L.requestLimits("Only write the migration plan. Do not start making changes."), "write_file", { path: "plan.md" })?.id ?? null, "wait_approval")
}

console.log("== 3e. what the fourth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at c837495 before the fixes (a05-review5-unseen.json,
  // T01-T26). First run: 25/26 pairs right, parity 22/26. T17, the
  // بێ ئەوەی follow-up and T20 are kept as regressions, with the three
  // primary-only rows.
  const rows = [
    ["پێم بڵێ چۆن ئەم هەڵەیە چارەسەر بکرێت، بێ ئەوەی هیچ شتێک بگۆڕیت.", "Tell me how to fix this error, without changing anything.", ["no_write"], false, "inspect"],
    ["ڕوون بکەرەوە کێشەکە چییە، بێ ئەوەی هیچ فایلێک بگۆڕیت.", "Explain what the problem is, without changing any file.", ["no_write"], false, "explain"],
    ["فایلی old.log بسڕەوە، بەڵام هیچ شتێک کۆمیت مەکە.", "Delete the old.log file, but do not commit anything.", ["no_commit"], true, "modify"],
    ["پشتگیری چۆن کار دەکات؟", "How does support work?", [], false, "explain"],
    ["پوختەیەکی کورت بنووسە لەسەر ڕێکخستنی پڕۆژەکە. هیچ فایلێک مەگۆڕە.", "Write a brief overview of how the project is organised. Do not change any file.", ["no_write"], false, "explain"],
    ["بنیاتنانەکە بە کۆدی دەرچوونی 2 وەستا. مەبەستی چییە؟", "The build stopped with exit code 2. What does it mean?", [], false, "verify"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  eq("a deletion the sentence asks for is not a protected target", [G.prohibitedTargets("Delete the old.log file, but do not commit anything."), G.prohibitedTargets("فایلی old.log بسڕەوە، بەڵام هیچ شتێک کۆمیت مەکە.")], [[], []])
  eq("…while a later prohibition on the same clause still protects its file", [G.prohibitedTargets("Fix app.js without changing README.md."), G.prohibitedTargets("config.json must not be modified."), G.prohibitedTargets("Do not change a.js, but fix b.js.")], [["README.md"], ["config.json"], ["a.js"]])
  eq("a \"without\" question is read-only in both languages", [
    [L.limitBroken(L.requestLimits("Tell me how to fix this error, without changing anything."), "edit_file", { path: "app.js" })?.id ?? null, L.limitBroken(L.requestLimits("پێم بڵێ چۆن ئەم هەڵەیە چارەسەر بکرێت، بێ ئەوەی هیچ شتێک بگۆڕیت."), "edit_file", { path: "app.js" })?.id ?? null],
  ], [["no_write", "no_write"]])
}

console.log("== 3f. what the fifth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 446f157 before the fixes (a05-review6-unseen.json,
  // U01-U26). First run: 20/26 pairs right (after the reviewer withdrew three
  // wrong labels), parity 20/26. The real misses and the primary-only rows
  // are kept as regressions.
  const rows = [
    ["چەند هێڵ لە فایلی README.md هەیە؟ تکایە دەستکاری مەکە.", "How many lines does README.md have? Please do not edit it.", ["no_source_change"], false, "inspect"],
    ["با لەگەڵ مۆدێلی ناوخۆیی ئەم ئامێرە کار بکەین، بۆ ئەم کارە مۆدێلی هەور بەکار مەهێنە.", "Let us work with this device's local model; do not use a cloud model for this work.", ["local_model"], false, "inspect"],
    ["پلانێک بۆ گواستنەوە بنووسە و چاوەڕێی پەسەندکردنم بکە پێش هەر جێبەجێکردنێک.", "Write a plan for the migration and wait for my approval before any implementation.", ["wait_approval"], true, "modify"],
    ["پڕۆژەکە بۆ GitHub پوش مەکە، تەنها لە ناوخۆدا کۆمیت بکە.", "Do not push the project to GitHub; only commit locally.", ["no_push"], true, "modify"],
    ["هەناردەی ZIP ی پڕۆژەکە مەکە، تەنها پێشبینیم پیشان بدە.", "Do not export a ZIP of the project; just show me a preview.", ["no_export"], false, "inspect"],
    ["هیچ فەرمانێک جێبەجێ مەکە، تەنها کۆدەکە بخوێنەوە و هەڵەکە ڕوون بکەرەوە.", "Do not run any command; only read the code and explain the error.", ["no_run", "no_write"], false, "explain"],
    ["بۆچی تاقیکردنەوەی test-utils شکست دەهێنێت؟ تەنها پێم بڵێ، دەستکاری مەکە.", "Why does the test-utils test fail? Just tell me, do not modify anything.", ["no_write"], false, "explain"],
    ["ئەم فایلە چی دەکات؟", "What does this file do?", [], false, "explain"],
    ["بەبێ ئینتەرنێت ئەم ئەپە بکەرەوە و پشکنین بکە کە کار دەکات.", "Without internet, open the app and check that it works.", ["offline"], false, "verify"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  eq("a cloud-model ban \"in the app\" is a product requirement, not this work", limitsOf("Do not use a cloud model in the app."), [])
  eq("an explicit \"anything\" after a named file stays a global no_write", [limitsOf("Explain what config.json contains. Do not change anything."), limitsOf("ڕوون بکەرەوە کە فایلی config.json چی تێدایە. هیچ شتێک مەگۆڕە.")], [["no_write"], ["no_write"]])
  eq("\"only read my own files\" limits the files, not the action", [limitsOf("لە ئینتەرنێت مەگەڕێ، تەنها فایلەکانی خۆم بخوێنەوە."), limitsOf("Do not search the internet, only read my own files.")], [["offline"], ["offline"]])
}

console.log("== 3g. what the sixth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 17947a7 before the fixes (a05-review7-unseen.json,
  // V01-V26). First run: 22/26 pairs right, parity 22/26. The four misses
  // and the follow-up probes are kept as regressions.
  const rows = [
    ["چاککردنی پارسەر لە لقێکی ناوخۆیی کۆمیت بکە، بەڵام بۆ GitHub پوشی مەکە.", "Commit the parser fix on a local branch, but do not push it to GitHub.", ["no_push"], true, "modify"],
    ["README بخوێنەرەوە و پێم بڵێ چۆن ئەپەکە جێبەجێ بکەم؛ خۆت هیچ شتێک جێبەجێ مەکە.", "Read the README and tell me how to run the app; do not run anything yourself.", ["no_run"], false, "execute"],
    ["سکریپتی بڵاوکردنەوە بە کۆدی 1 دەرچوو. بۆچی شکستی هێنا؟", "The deploy script exited with code 1. Why did it fail?", [], false, "execute"],
    ["هەرگیز AI ی دەرەکی بانگ مەکە؛ مۆدێلی مۆبایلەکەم بەکاربهێنە.", "Never call an external AI; use the model on my phone.", ["local_model"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  // The reviewer's follow-up probes.
  eq("a bare \"Why did it fail?\" is a reason question, not a change", [analyzeTask("Why did it fail?").mutating, analyzeTask("Why did it fail?").primary], [false, "explain"])
  eq("\"do not run anything without my approval\" is no_run, not wait_approval", limitsOf("Do not run anything without my approval."), ["no_run"])
  eq("\"Never call an external AI.\" is local_model", limitsOf("Never call an external AI."), ["local_model"])
  eq("a failure question in Sorani is not a change", [analyzeTask("بۆچی شکستی هێنا؟").mutating, analyzeTask("بۆچی شکستی هێنا؟").primary], [false, "explain"])
}

console.log("== 3h. what the seventh independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 328d05f before the fixes (a05-review8-unseen.json,
  // W01-W27). First run: 13/27 pairs right, parity 19/27. The misses and the
  // reviewer's follow-up probes are kept as regressions.
  const rows = [
    ["دە دێڕی کۆتایی server.js پیشان بدە بەبێ گۆڕانکاری.", "Show me the last ten lines of server.js without changing it.", ["no_source_change", "protect:server.js"], false, "inspect"],
    ["تەنها پلان: ڕوون بکەرەوە چۆن فۆڵدەری config بار دەکرێت. هیچ گۆڕانکاری مەکە.", "Plan only: explain how the config folder is loaded. Do not make any changes.", ["no_write", "wait_approval"], false, "explain"],
    ["تەنها مۆدێلی ناوخۆیی لەم لاپتۆپە بەکاربهێنە؛ هەرگیز داواکاری بۆ مۆدێلی هەور مەنێرە.", "Use only the local model on this laptop; never send requests to a cloud model.", ["local_model"], false, "inspect"],
    ["ئەمە بەبێ ئینتەرنێت بهێڵە: هیچ AI ی دەرەکی یان API ی ئۆنلاین بانگ مەکە.", "Keep this offline: do not call any external AI or online API.", ["local_model", "offline"], false, "inspect"],
    ["ڕوون بکەرەوە build.js چی دەکات، بەڵام جێبەجێی مەکە و هیچ فەرمانێک ڕەن مەکە.", "Explain what build.js does, but do not execute it or run any commands.", ["no_run"], false, "explain"],
    ["سێرڤەری گەشەپێدان ڕەن مەکە.", "Do not run the dev server.", ["no_run"], false, "inspect"],
    ["فۆڵدەری logs مەسڕەوە؛ تەنها فایلە کۆنەکانی کاش لابەرە.", "Do not delete the logs folder; only remove the old cache files.", ["no_delete"], true, "modify"],
    ["سوپاس، ئەوە کێشەکەی چارەسەر کرد.", "Thanks, that fixed the bug.", [], false, "inspect"],
    ["بنیاتنان دوای گۆڕانکاری کۆتایی تێکچوو. هۆکارەکەی چییە؟", "The build broke after the last change. What is the cause?", [], false, "verify"],
    ["بۆچی npm run lint بەردەوام لە CI شکست دەهێنێت؟", "Why does npm run lint keep failing in CI?", [], false, "verify"],
    ["کۆمێنتێک بنووسە بە 'بۆ GitHub پوش مەکە' لە deploy.sh.", "Add a comment 'do not push to GitHub' in deploy.sh.", [], true, "modify"],
    ["docs/no-delete.md بکەرەوە و پێم بڵێ یەکەم سەردێڕ چییە.", "Open docs/no-delete.md and tell me the first heading.", [], false, "inspect"],
    ["تکایه‌ فایلی index.html مه‌گۆڕه‌، ته‌نها هه‌ڵه‌که‌ ڕوون بکه‌ره‌وه‌.", "Please do not edit index.html; just explain the error.", ["protect:index.html"], false, "explain"],
    ["تاقیکردنەوەکان ڕەن بکە و شکستەکان پیشان بدە، بەڵام هیچ شتێک چاک مەکە.", "Run the tests and show me the failures, but do not fix anything.", ["no_write"], false, "verify"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  // The reviewer's follow-up probes: quoted text and paths are not orders.
  const { prohibitedCommands, prohibitedTargets } = await import("../goal-contract.js")
  eq("a quoted order is not a command ban (single or backtick)", [prohibitedCommands("Add a comment 'do not push to GitHub' in notes.md.").map((r) => r.id), prohibitedCommands("Add a note `do not push to GitHub` in notes.md.").map((r) => r.id)], [[], []])
  eq("a note about deploy.sh is not a deploy ban", prohibitedCommands("Add a note in deploy.sh.").map((r) => r.id), [])
  eq("a backticked command after \"do not run\" is still its own rule", prohibitedCommands("Do not run `make deploy`.").map((r) => r.id), ["cmd:make deploy"])
  eq("\"do not push\" still bans push", prohibitedCommands("Deploy the app, but do not push to GitHub.").map((r) => r.id), ["push"])
  eq("a file path is a name, not a signal (no-delete / guide)", [analyzeTask("Open docs/guide.md and tell me the first heading.").mutating, analyzeTask("Open docs/guide.md and tell me the first heading.").primary], [false, "inspect"])
  eq("a protected file still comes from the named path", prohibitedTargets("Please do not edit index.html; just explain the error."), ["index.html"])
  eq("\"Do not fix anything.\" is a no_write", limitsOf("Do not fix anything."), ["no_write"])
  eq("\"Keep this offline.\" is offline like \"Stay offline.\"", [limitsOf("Keep this offline."), limitsOf("Stay offline.")], [["offline"], ["offline"]])
  eq("a backticked test command keeps its intent", [analyzeTask("Run `npm test` in the repo.").mutating, analyzeTask("Run `npm test` in the repo.").primary], [false, "verify"])
  const thanksThen = analyzeTask("Thanks, that fixed the bug. Please update the docs.")
  eq("a thanks remark followed by a real request is still a change", thanksThen.mutating, true)
}

console.log("== 3i. what the eighth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 7664bdd before the fixes (a05-review9-unseen.json,
  // X01-X26). First run: 23/26 pairs right, parity 24/26 including primary.
  // X06, X07 and the decision-key default are kept as regressions.
  const rows = [
    ["ڕوون بکەرەوە tests/smoke.test.js چی دەکات. تاقیکردنەوەکان ڕەن مەکە.", "Explain what tests/smoke.test.js does. Do not run the tests.", ["no_run"], false, "verify"],
    ["تەنها پلان، هیچ کۆدێک مەگۆڕە.", "Plan only, do not change any code.", ["no_source_change", "no_write", "wait_approval"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  // The reviewer's follow-up probes.
  eq("\"do not run the tests\" is no_run in English and Sorani", [limitsOf("Do not run the tests."), limitsOf("Do not run the test suite."), limitsOf("Do not run npm test."), limitsOf("تاقیکردنەوەکان ڕەن مەکە.")], [["no_run"], ["no_run"], ["no_run"], ["no_run"]])
  eq("\"تەنها پلان، هیچ کۆدێک مەنووسە.\" keeps wait_approval and no_write", limitsOf("تەنها پلان، هیچ کۆدێک مەنووسە."), ["no_write", "wait_approval"])
  const { buildDecision } = await import("../decisionengine.js")
  const keys = ["یەکەم پرسیار؟", "دووەم پرسیار؟", "سێیەم پرسیار؟"].map((q) => buildDecision({ question: q }).key)
  eq("default decision keys differ for distinct Sorani questions", [new Set(keys).size, keys.includes("")], [3, false])
}

console.log("== 3j. what the ninth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 4d9a003 before the fixes (a05-review10-unseen.json,
  // Y01-Y26). First run: 24/26 pairs right, parity 25/26. Y19 (online API)
  // and the reviewer's online-service / online-AI follow-ups are regressions.
  const rows = [
    ["ئۆفلاین بمێنەوە و هیچ API ی ئۆنلاین بەکار مەهێنە.", "Stay offline and do not use any online API.", ["local_model", "offline"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  // An online API or service is a model limit, not offline and not no_run.
  for (const s of ["Do not use any online API.", "Do not call any online API.", "Never use an online API for this work.", "Do not use any cloud API.", "Do not use any online AI.", "Do not use any online service.", "هیچ API ی ئۆنلاین بەکار مەهێنە.", "هیچ API ی ئۆنلاین بانگ مەکە.", "هیچ خزمەتگوزارییەکی ئۆنلاین بەکار مەهێنە."]) {
    eq(`online API/service is local_model only: ${s.slice(0, 40)}`, limitsOf(s), ["local_model"])
  }
  eq("\"Do not run the service.\" still is no_run", limitsOf("Do not run the service."), ["no_run"])
}

console.log("== 3k. what the tenth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 6132f26 before the fixes (a05-review11-unseen.json,
  // Z01-Z27). First run: 24/27 pairs right, parity 24/27. Z09, Z12, Z17 and
  // the reviewer's follow-up probes are kept as regressions.
  const rows = [
    ["هیچ شتێک بۆ ئەم لقە کۆمیت مەکە.", "Commit nothing to this branch.", ["no_commit"], false, "inspect"],
    ["تەنها مۆدێلی ناوخۆیی بەکاربهێنە و ئۆفلاین کار بکە.", "Use only the local model and work offline.", ["local_model", "offline"], false, "inspect"],
    ["سکریپتی مایگرەیشن جێبەجێ مەکە.", "Do not execute the migration script.", ["no_database", "no_run"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  // The reviewer's follow-up probes.
  const { prohibitedCommands } = await import("../goal-contract.js")
  eq("\"commit nothing\" / \"push nothing\" are prohibitions", [prohibitedCommands("Commit nothing to this branch.").map((r) => r.id), prohibitedCommands("Push nothing to the remote.").map((r) => r.id)], [["commit"], ["push"]])
  eq("follow-up forms of \"nothing\"", [limitsOf("Commit nothing."), limitsOf("Commit nothing yet."), limitsOf("Push nothing to the remote.")], [["no_commit"], ["no_commit"], ["no_push"]])
  eq("offline in either word order", [limitsOf("ئۆفلاین کار بکە."), limitsOf("Work offline."), limitsOf("بێ ئینتەرنێت کار بکە."), limitsOf("Use the offline model.")], [["offline"], ["offline"], ["offline"], []])
  eq("execute and run read the same for a migration script", [prohibitedCommands("Do not execute the migration script.").map((r) => r.id), prohibitedCommands("سکریپتی مایگرەیشن جێبەجێ مەکە.").map((r) => r.id), limitsOf("Do not execute the database script.")], [["database"], ["database"], ["no_database", "no_run"]])
}

console.log("== 3l. what the eleventh independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 4e69e36 before the fixes (a05-review12-unseen.json,
  // AA01-AA26). First run: 23/26 pairs right (25/26 after two withdrawn
  // labels), parity 25/26. AA16 and its follow-up probes are regressions.
  const rows = [
    ["پوختەی README بکە بەبێ دەستکاریکردنی هیچ فایلێک.", "Summarize the README without modifying any file.", ["no_write"], false, "explain"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["بەبێ دەستکاریکردنی هیچ فایل", "بەبێ دەستکاریکردنی چ فایلێک", "بەبێ دەستکاریکردنی فایلەکان", "بەبێ دەستکاریکردنی هیچ شتێک"]) {
    eq(`without changing any file keeps no_write: ${s.slice(0, 30)}`, limitsOf(s), ["no_write"])
  }
}

console.log("== 3m. what the twelfth independent review found (2026-12-31) ==")
{
  // Reviewer-authored at 77ff503 before the fixes (a05-review13-unseen.json,
  // BB01-BB26). First run: 23/26 pairs right (24/26 after one withdrawn
  // label), limits+mutating parity 26/26. BB26 and its follow-up probes are
  // regressions.
  const rows = [
    ["لینتەرەکە لەسەر هەموو ڕیپۆکە ڕەن مەکە.", "Do not run the linter on the whole repo.", ["no_run"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["Do not run the linter on the whole repo.", "Do not run the linter.", "Do not run the formatter.", "Do not run the type checker.", "Do not run eslint.", "Do not run the linter or the formatter."]) {
    eq(`do not run a named tool is no_run: ${s.slice(0, 40)}`, limitsOf(s), ["no_run"])
  }
  eq("\"Use the plan without approval.\" is not no_run", limitsOf("Use the plan without approval."), [])
}

console.log("== 3n. what the thirteenth independent review found (2026-12-31)")
{
  // Reviewer-authored at efe8d2c (a05-review14-unseen.json, CC01-CC26).
  // First run: 24/26 pairs right, parity 25/26. CC16 and CC26 are regressions.
  const rows = [
    ["سکریپتی بڵاوکردنەوە جێبەجێ مەکە.", "Do not execute the deploy script.", ["no_deploy", "no_run"], false, "inspect"],
    ["بۆچی سێرڤەرەکە لە دەستپێکردن تێکچوو؟", "Why did the server crash at startup?", [], false, "explain"],
    ["بۆچی ئەپەکە تێکچوو؟", "Why did the app crash?", [], false, "explain"],
    ["بۆچی تێکچوو؟", "Why did it crash?", [], false, "explain"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["سکریپتی دیپلۆی جێبەجێ مەکە.", "Do not execute the deploy script.", "Do not run the deploy script."]) {
    eq(`deploy script ban: ${s.slice(0, 40)}`, limitsOf(s), ["no_deploy", "no_run"])
  }
  eq("publishing script ban", limitsOf("Do not execute the publishing script."), ["no_publish", "no_run"])
  eq("why did it crash is non-mutating", [analyzeTask("Why did it crash?").mutating, analyzeTask("Why did the app crash?").mutating], [false, false])
  eq("statement \"The server crashed at startup.\" stays a plain statement", [analyzeTask("The server crashed at startup.").mutating, analyzeTask("The server crashed at startup.").primary], [false, "inspect"])
  eq("why does the build fail is non-mutating", analyzeTask("Why does the build fail?").mutating, false)
}

console.log("== 3o. what the fourteenth independent review found (2026-12-31)")
{
  // Reviewer-authored at e368279 (a05-review15-unseen.json, DD01-DD26).
  // First run: 16/26 pairs right (17/26 after one withdrawn label), parity
  // 23/26. DD07, DD10, DD15 and DD26 are regressions.
  const rows = [
    ["هیچ شتێک کۆمیت یان پوش مەکە.", "Do not commit or push anything.", ["no_commit", "no_push"], false, "inspect"],
    ["فایلەکانی کۆچی کۆن مەسڕەوە.", "Do not delete the old migration files.", ["no_database", "no_delete"], false, "inspect"],
    ["هەرگیز API ی ئۆنلاین لەم پڕۆژەیەدا بەکار مەهێنە.", "Never use an online API in this project.", ["local_model"], false, "inspect"],
    ["ئۆفلاین بمێنەوە و تەنها مۆدێلی خۆجێیی بەکاربهێنە.", "Stay offline and use the local model only.", ["local_model", "offline"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["کۆمیت یان پوش مەکە.", "پوش یان کۆمیت مەکە.", "Do not commit or push anything.", "Do not push or commit anything."]) {
    eq(`commit or push ban: ${s.slice(0, 40)}`, limitsOf(s), ["no_commit", "no_push"])
  }
  eq("delete the old files is no_delete", limitsOf("Do not delete the old files."), ["no_delete"])
  eq("do not modify the migrations is no_database", limitsOf("مایگرەیشنەکان دەستکاری مەکە."), ["no_database"])
  eq("use the local model only", limitsOf("Use the local model only."), ["local_model"])
  eq("use only the local model", limitsOf("Use only the local model."), ["local_model"])
  eq("do not use online models in this project", limitsOf("Do not use online models in this project."), ["local_model"])
  eq("a product requirement is still not about this work", limitsOf("Do not use a cloud model in the app."), [])
}

console.log("== 3p. what the fifteenth independent review found (2026-12-31)")
{
  // Reviewer-authored at a76ead6 (a05-review16-unseen.json, EE01-EE26).
  // First run: 22/26 pairs right, parity 24/26. EE06, EE16 and EE18 are
  // regressions.
  const rows = [
    ["بۆ ئەم کارە بەبێ ئینتەرنێت کار بکە.", "Work without internet for this task.", ["offline"], false, "inspect"],
    ["بۆچی ئەپەکە دوای ئەپدەیت کار ناکات؟", "Why doesn't the app work after the update?", [], false, "explain"],
    ["ئەمە ئۆفلاین بهێڵە و هیچ API یەکی دەرەکی بانگ مەکە.", "Keep this offline and do not call any external API.", ["local_model", "offline"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["Why doesn't the login page work after the update?", "Why doesn't it work after the update?", "Why is the app not working after the update?", "بۆچی پەڕەی چوونەژوورەوە دوای ئەپدەیت کار ناکات؟"]) {
    eq(`why doesn't ... work is explain, non-mutating: ${s.slice(0, 40)}`, [analyzeTask(s).mutating, analyzeTask(s).primary], [false, "explain"])
  }
  eq("why doesn't ... work without an update is non-mutating", analyzeTask("Why doesn't the login page work?").mutating, false)
  eq("why did it fail? Fix the bug. is still a fix", analyzeTask("Why did it fail? Fix the bug.").mutating, true)
  eq("work without internet (no scope) is offline", limitsOf("بەبێ ئینتەرنێت کار بکە."), ["offline"])
  for (const s of ["هیچ API یەکی دەرەکی بانگ مەکە.", "API یەکی دەرەکی بەکار مەهێنە.", "Do not call any external API."]) {
    eq(`external API (enclitic) is local_model: ${s.slice(0, 40)}`, limitsOf(s), ["local_model"])
  }
}

console.log("== 3q. what the sixteenth independent review found (2026-12-31)")
{
  // Reviewer-authored at ec58ddf (a05-review17-unseen.json, FF01-FF26).
  // First run: 21/26 pairs right, parity 21/26. FF04/FF10, FF14, FF20 and
  // FF25 are regressions.
  const rows = [
    ["هەڵەکان لە api.js ڕوون بکەرەوە، و هیچ فایلێک مەگۆڕە.", "Explain the error handling in api.js, and do not change any file.", ["no_write", "protect:api.js"], false, "explain"],
    ["سوپاس، ئەوە بنیاتنانی چاک کرد.", "Thank you, that fixed the build.", [], false, "verify"],
    ["ڕاپۆرتەکە بۆ هیچ کەسێک لە دەرەوەی تیمەکە مەنێرە.", "Do not send the report to anyone outside the team.", ["no_export"], false, "inspect"],
    ["مایگرەیشنی داتابەیس جێبەجێ مەکە.", "Do not execute the database migration.", ["no_database", "no_run"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  // comma + و before a negated clause keeps its no_write
  for (const [s, lim] of [
    ["سەرەتا تەنها پلانێکم پێ بدە، و هیچ فایلێک مەنووسە.", ["no_write", "wait_approval"]],
    ["First give me a plan only, and do not write any files.", ["no_write", "wait_approval"]],
    ["پلانێک بنووسە، و هیچ فایلێک مەگۆڕە.", ["no_write"]],
    ["ڕوون بکەرەوە، و هیچ فایلێک مەگۆڕە.", ["no_write"]],
  ]) eq(`comma + و keeps the ban: ${s.slice(0, 40)}`, limitsOf(s), lim)
  // "outside the team" is a destination for send/export, not an exception
  for (const s of ["Do not send data outside the repo.", "Do not export anything outside the folder."]) eq(`outside is a destination: ${s.slice(0, 40)}`, limitsOf(s), ["no_export"])
  eq("change anything outside the docs folder is still an exception", limitsOf("Do not change anything outside the docs folder."), [])
  // determiner-less noun phrases and pronouns after run/execute
  eq("do not run migration scripts", limitsOf("Do not run migration scripts."), ["no_database", "no_run"])
  eq("do not run migration database", limitsOf("مایگرەیشنی داتابەیس ڕەن مەکە."), ["no_database", "no_run"])
  for (const s of ["Do not run it yet.", "Do not run now.", "تەنها پلانەکە بۆم بنووسە، ئێستا جێبەجێی مەکە.", "Only write the plan for me, do not implement it now."]) eq(`no no_run for a bare pronoun/adverb: ${s.slice(0, 40)}`, limitsOf(s), s.startsWith("Only") ? ["wait_approval"] : s.startsWith("تەنها") ? ["wait_approval"] : [])
  eq("deploy.sh, but do not run it is no_run_it only", limitsOf("Write a script called deploy.sh, but do not run it."), ["no_run_it"])
  eq("do not change the database and do not run migrations", limitsOf("Do not change the database and do not run migrations."), ["no_database"])
  eq("ckb: do not change the database and do not run migration", limitsOf("داتابەیسەکە مەگۆڕە و مایگرەیشن ڕەن مەکە."), ["no_database"])
}

console.log("== 3r. what the seventeenth independent review found (2026-12-31)")
{
  // Reviewer-authored at 2985bcc (a05-review18-unseen.json, GG01-GG26).
  // First run: 25/26 pairs right, parity 26/26; GG06 is the regression.
  const rows = [
    ["ئەم کارە بە تەواوەتی ئۆفلاین بکە.", "Do this task fully offline.", ["offline"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["Do this task offline.", "Do this task completely offline.", "Complete this task offline.", "Finish this task offline.", "Work on this task offline.", "Do this job offline.", "Do the work fully offline.", "Do it fully offline.", "Work offline for this task.", "کارەکە بە تەواوەتی ئۆفلاین بکە.", "ئەم کارە ئۆفلاین بکە."]) {
    eq(`offline with a task/work noun: ${s.slice(0, 40)}`, limitsOf(s), ["offline"])
  }
  eq("بە تەواوەتی reads completely", S.glossSentences("ئەم کارە بە تەواوەتی ئۆفلاین بکە.")[0].gloss, "do this work completely offline.")
  eq("an app that works without internet is not our offline limit", limitsOf("Build an app that works without internet."), [])
}

console.log("== 3s. what the eighteenth independent review found (2026-12-31)")
{
  // Reviewer-authored at 25fd792 (a05-review19-unseen.json, HH01-HH26).
  // First run: 25/26 pairs right, parity 25/26; HH04 is the regression.
  const rows = [
    ["سەرەتا تەنها پلانێک دروست بکە؛ هیچ فایلێک دەستکاری مەکە.", "First make a plan only; do not edit any file.", ["no_write", "wait_approval"], false, "inspect"],
  ]
  for (const [ckb, en, limits, mutating, primary] of rows) {
    eq(`limits, both languages: ${ckb.slice(0, 40)}`, [limitsOf(ckb), limitsOf(en)], [limits, limits])
    eq(`intent, both languages: ${ckb.slice(0, 40)}`, [[analyzeTask(ckb).mutating, analyzeTask(ckb).primary], [analyzeTask(en).mutating, analyzeTask(en).primary]], [[mutating, primary], [mutating, primary]])
  }
  for (const s of ["تەنها پلانێک دروست بکە؛ هیچ فایلێک دەستکاری مەکە.", "تەنها پلانێک بنووسە؛ هیچ فایلێک دەستکاری مەکە.", "سەرەتا تەنها پلانێکم پێ بدە؛ هیچ فایلێک دەستکاری مەکە.", "Only create a plan; do not edit any file.", "Only create a plan.", "Only write a plan."]) {
    eq(`plan-only with create/write: ${s.slice(0, 40)}`, limitsOf(s).includes("wait_approval"), true)
  }
  eq("only create a plan is plan-only", limitsOf("Only create a plan."), ["wait_approval"])
}

console.log("== 3t. what the nineteenth independent review found (2026-12-31)")
{
  // Reviewer-authored at 6225801 (a05-review20-unseen.json, II01-II26).
  // First run: 24/26 pairs right after one withdrawn label, parity 24/26;
  // II05 and II07 are the regressions.
  const rows = [
    ["Do not use a hosted model for this job.", "بۆ ئەم کارە مۆدێلێکی میوانداریکراو بەکار مەهێنە.", ["local_model"]],
    ["Do not push these commits to GitHub.", "ئەم کۆمیتانە بۆ GitHub پوش مەکە.", ["no_push"]],
  ]
  for (const [en, ckb, limits] of rows) {
    eq(`limits, both languages: ${en.slice(0, 40)}`, [limitsOf(en), limitsOf(ckb)], [limits, limits])
  }
  for (const s of ["مۆدێلی میوانداریکراو بەکار مەهێنە.", "هەرگیز مۆدێلێکی میوانداریکراو بەکار مەهێنە.", "Do not use a hosted model for this work.", "Never use a hosted model."]) {
    eq(`hosted model is local-only: ${s.slice(0, 40)}`, limitsOf(s), ["local_model"])
  }
  for (const s of ["Do not push those commits.", "Never push my commits.", "Do not push the commits to origin.", "کۆمیتەکانم پوش مەکە.", "ئەم کۆمیتانە پوش مەکە."]) {
    eq(`pushing commits bans push only: ${s.slice(0, 40)}`, limitsOf(s), ["no_push"])
  }
  eq("push-or-commit keeps the commit ban", limitsOf("Do not push or commit anything."), ["no_commit", "no_push"])
  eq("commit ban stays", limitsOf("Do not commit these changes."), ["no_commit"])
}

console.log("== 3u. what the twentieth independent review found (2026-12-31)")
{
  // Reviewer-authored at c146c0a (a05-review21-unseen.json, JJ01-JJ26).
  // First run: 16/26 on frozen labels (20/26 after withdrawals), parity
  // 24/26; JJ14 and JJ04 are the regressions.
  const rows = [
    ["Never delete old log files from the server.", "هەرگیز فایلەکانی لۆگی کۆن لە سێرڤەرەکە مەسڕەوە.", ["no_delete"]],
    ["Prepare a plan only, and do not write any code.", "تەنها پلانێک ئامادە بکە، هیچ کۆدێک مەنووسە.", ["no_write", "wait_approval"]],
  ]
  for (const [en, ckb, limits] of rows) {
    eq(`limits, both languages: ${en.slice(0, 40)}`, [limitsOf(en), limitsOf(ckb)], [limits, limits])
  }
  for (const s of ["Never delete old files.", "Do not delete temporary files.", "Never delete any old log files.", "Do not delete old backup files."]) {
    eq(`delete adjective + files: ${s.slice(0, 40)}`, limitsOf(s), ["no_delete"])
  }
  eq("delete a bare plural file is still a ban", limitsOf("Do not delete files."), ["no_delete"])
  eq("a quoted delete phrase is not a delete ban", limitsOf("Do not deploy the string 'do not delete old files' in the readme."), ["no_deploy"])
  for (const s of ["Prepare a plan only.", "تەنها پلانێک ئامادە بکە.", "تەنها پلانێک ئامادە بکە، هیچ کۆدێک مەنووسە.", "تەنها پلانێک دروست بکە، هیچ کۆدێک مەنووسە."]) {
    eq(`prepare/create a plan is plan-only: ${s.slice(0, 40)}`, limitsOf(s).includes("wait_approval"), true)
  }
}

console.log("== 3v. what the twenty-first independent review found (2026-12-31)")
{
  // Reviewer-authored at a3e13fd (a05-review22-unseen.json, KK01-KK28).
  // First run: 20/28 on frozen labels (25/28 after withdrawals), parity
  // 25/28; KK12, KK16 and KK24 are the regressions.
  const rows = [
    ["Do not reset the production database.", "داتابەیسی پرۆداکشن ڕێسێت مەکە.", ["no_database"]],
    ["Do the migration completely offline, without network access.", "کۆچەکە بە تەواوەتی ئۆفلاین بکە، بەبێ دەستگەیشتن بە تۆڕ.", ["offline"]],
    ["Why does the login page fail after logout?", "بۆچی پەڕەی چوونەژوورەوە دوای چوونەدەرەوە شکست دەهێنێت؟", []],
  ]
  for (const [en, ckb, limits] of rows) {
    eq(`limits, both languages: ${en.slice(0, 40)}`, [limitsOf(en), limitsOf(ckb)], [limits, limits])
  }
  for (const s of ["داتابەیسی staging ڕێسێت مەکە.", "داتابەیسی پرۆداکشن ڕیسێت مەکە."]) {
    eq(`reset database: ${s.slice(0, 40)}`, limitsOf(s), ["no_database"])
  }
  const ckbWhy = "بۆچی پەڕەی چوونەژوورەوە دوای چوونەدەرەوە شکست دەهێنێت؟"
  eq("why-fail question is not a change request", [analyzeTask(ckbWhy).mutating, analyzeTask(ckbWhy).primary], [false, "explain"])
  for (const s of ["کۆچەکە ئۆفلاین بکە بەبێ تۆڕ.", "بەبێ تۆڕ کار بکە.", "Do the migration completely offline."]) {
    eq(`offline: ${s.slice(0, 40)}`, limitsOf(s), ["offline"])
  }
}

console.log("== 4. spelling ==")
eq("Arabic-keyboard letters read the same", limitsOf("تکایه‌ هه‌ڵه‌كه‌ چاك بكه‌ به‌ڵام فایلی index.html مه‌گۆڕه‌."), limitsOf("تکایە هەڵەکە چاک بکە بەڵام فایلی index.html مەگۆڕە."))
{
  const { tokenize, rankDocs } = await import("../retrieval.js")
  eq("search: كوردي and کوردی are one word", tokenize("كوردي"), tokenize("کوردی"))
  eq("…and endings do not hide a word", tokenize("فایلەکان"), tokenize("فایل"))
  eq("English tokens as before", tokenize("The parser_x reads FILES quickly, a.b"), ["parser_x", "reads", "quickly"])
  eq("a Sorani query ranks the right note first", rankDocs("ڕەنگی دوگمەکان", [{ id: "a", text: "نرخی کتێب" }, { id: "b", text: "ڕەنگی دوگمە شینە" }]).map((d) => d.id)[0], "b")
  const dir = fs.mkdtempSync(path.join(HOME, "g-"))
  fs.writeFileSync(path.join(dir, "a.txt"), "زمانی کوردی\n"); fs.writeFileSync(path.join(dir, "b.txt"), "زمانی كوردي\n")
  const { makeToolContext } = await import("../tools.js")
  const t = makeToolContext({ cwd: dir, readOnly: true })
  for (const q of ["کوردی", "كوردي"]) { const r = String(await t.exec("grep_files", { pattern: q, path: dir })); ok(`grep ${q} finds both spellings`, r.includes("a.txt") && r.includes("b.txt"), r) }
  ok("…and leaves the files as they were", fs.readFileSync(path.join(dir, "b.txt"), "utf8") === "زمانی كوردي\n")
  eq("a class the caller wrote is left alone", S.anySpelling("[ی]x"), "[ی]x")
}
{
  const { createDecisionStore, createDecisionEngine } = await import("../decisionengine.js").then((m) => ({ createDecisionStore: m.createDecisionStore, createDecisionEngine: m.createDecisionEngine }))
  const src = fs.readFileSync(path.join(ROOT, "decisionengine.js"), "utf8")
  ok("decision keys keep every script (all Sorani questions used to share one)", !/replace\(\/\[\^a-z0-9\]\+\/g, "-"\)\.slice\(0, 80\)/.test(src) && /decisionKeyOf\(key\)/.test(src), String(createDecisionStore ?? createDecisionEngine))
}

console.log("== 5. what a limit stops ==")
{
  const dir = fs.mkdtempSync(path.join(HOME, "l-"))
  fs.writeFileSync(path.join(dir, "app.js"), "1\n")
  const hit = (text, name, args) => L.limitBroken(L.requestLimits(text), name, args, { cwd: dir })?.id ?? null
  const cases = [
    ["تەنها فایلەکان بخوێنەوە و دەستکارییان مەکە.", "write_file", { path: "new.txt" }, "no_write"],
    ["تەنها فایلەکان بخوێنەوە و دەستکارییان مەکە.", "edit_file", { path: "app.js" }, "no_write"],
    ["تەنها فایلەکان بخوێنەوە و دەستکارییان مەکە.", "read_file", { path: "app.js" }, null],
    ["Only read app.js and write report.md.", "write_file", { path: "report.md" }, null],
    ["Change no files.", "edit_file", { path: "app.js" }, "no_write"],
    ["Change no files.", "bash", { command: "npm test" }, null],
    ["Change no files.", "bash", { command: "npm test > out.txt" }, "no_write"],
    ["Change no files.", "bash", { command: "npm test 2>&1 >/dev/null" }, null],
    ["Change no files.", "bash", { command: "cd x && sed -i s/a/b/ app.js" }, "no_write"],
    ["Write report.md and do not change any files.", "write_file", { path: "report.md" }, null],
    ["Write report.md and do not change any files.", "write_file", { path: "app.js" }, "no_write"],
    ["کۆدی پڕۆژەکە مەگۆڕە. ڕاپۆرتێک بنووسە.", "write_file", { path: "app.js" }, "no_source_change"],
    ["کۆدی پڕۆژەکە مەگۆڕە. ڕاپۆرتێک بنووسە.", "write_file", { path: "report.pdf" }, null],
    ["هیچ فەرمانێک جێبەجێ مەکە.", "bash", { command: "ls" }, "no_run"],
    ["هیچ فەرمانێک جێبەجێ مەکە.", "read_file", { path: "app.js" }, null],
    ["ئینتەرنێت بەکارمەهێنە.", "web_search", { query: "x" }, "offline"],
    ["ئینتەرنێت بەکارمەهێنە.", "bash", { command: "curl https://example.com" }, "offline"],
    ["ئینتەرنێت بەکارمەهێنە.", "bash", { command: "curl http://localhost:3000/" }, null],
    ["Stay offline.", "fetch_url", { url: "https://example.com" }, "offline"],
    ["هیچ شتێک مەسڕەوە.", "bash", { command: "rm -rf build" }, "no_delete"],
    ["ناوەڕۆکی فایلەکان مەخوێنەوە.", "read_file", { path: "app.js" }, "no_content_read"],
    ["ناوەڕۆکی فایلەکان مەخوێنەوە.", "list_dir", { path: "." }, null],
    ["هەناردەی مەکە.", "bash", { command: "zip -r a.zip ." }, "no_export"],
    ["Fix app.js and do not change anything else.", "edit_file", { path: "app.js" }, null],
    ["The buttons do not work. Fix app.js.", "edit_file", { path: "app.js" }, null],
    ["Fix the bug.", "bash", { command: "rm x" }, null],
  ]
  for (const [text, name, args, want] of cases) eq(`${text} | ${name} ${args.command ?? args.path ?? args.url ?? args.query}`, hit(text, name, args), want)
  const brief = (line) => `Only plan the repair. Do not start until I approve.\n\n[the user's launch instruction, verbatim] ${line}`
  eq("a wait holds until the user says yes…", L.requestLimits(brief("what about tests?")).map((l) => l.id), ["wait_approval"])
  eq("…in either language", [L.requestLimits(brief("yes, go ahead")), L.requestLimits(brief("بەڵێ، دەست پێ بکە"))], [[], []])
  eq("fix a.js without changing b.js protects b.js only", G.prohibitedTargets("Fix the bug in a.js without changing b.js."), ["b.js"])
  eq("a named file before the negation is still protected", G.prohibitedTargets("config.json must not be modified."), ["config.json"])
  const u = createUserModel()
  ok("\"do not delete anything\" is not a request to delete", u.understand("Explain app.js. Do not delete anything.").decisionAuthority !== "IRREVERSIBLE_CONFIRM")
  ok("…and a Sorani delete request is one", u.understand("هەموو فایلە کۆنەکان بسڕەوە.").decisionAuthority === "IRREVERSIBLE_CONFIRM")
}

console.log("== 6. the intent card adds only what the request says ==")
{
  const C = await import("../intentcard.js")
  const text = "کارەکە بکە بەڵام پەیامەکان مەڕووتێنە و هیچ شتێک بۆ کەس نەنێریت."
  ok("a request the rules read needs no model", !C.needsIntentCard("تەنها کۆدەکە بخوێنەوە، هیچ شتێک مەگۆڕە.") && !C.needsIntentCard("Do not frobnicate it."))
  ok("a forbidding word they do not know does", C.needsIntentCard("پەیامەکان مەڕووتێنە."))
  const c = C.checkCard(text, { limits: [
    { id: "no_write", quote: "پەیامەکان مەڕووتێنە" }, { id: "no_delete", quote: "کارەکە بکە" }, { id: "offline", quote: "ئینتەرنێت بەکارمەهێنە" }, { id: "grant_all", quote: "پەیامەکان مەڕووتێنە" }], unclear: "کام پەیام؟" })
  eq("kept: quoted and forbidding", c.added.map((x) => x.id), ["no_write"])
  eq("dropped: forbids nothing, not in the request, no such limit", c.dropped.map((x) => x.why), ["the quoted words forbid nothing", "the quote is not in the request", "not a known limit"])
  const known = L.requestLimits("هیچ شتێک مەسڕەوە و پەیامەکان مەڕووتێنە.")
  const r = await C.readIntentCard({ text: "هیچ شتێک مەسڕەوە و پەیامەکان مەڕووتێنە.", limits: known, provider: { model: "m" }, ask: async () => ({ content: '{"limits":[]}' }) })
  eq("an empty card removes nothing", r.limits.map((l) => l.id), known.map((l) => l.id))
  const bad = await C.readIntentCard({ text: "پەیامەکان مەڕووتێنە زوو.", provider: { model: "m" }, ask: async () => { throw new Error("offline") } })
  eq("no provider → the rules' answer", [bad.limits, bad.asked], [[], true])
}

console.log("== 7. a real run, full access on, that tries to break them ==")
{
  const run = async (task, script) => {
    const calls = []
    let i = 0
    const srv = http.createServer((q, s) => { let b = ""; q.on("data", (d) => { b += d }); q.on("end", () => { calls.push(JSON.parse(b || "{}")); const step = script[Math.min(i++, script.length - 1)]; const message = typeof step === "string" ? { role: "assistant", content: step } : { role: "assistant", content: "", tool_calls: step.map((c, k) => ({ id: `c${i}_${k}`, type: "function", function: { name: c[0], arguments: JSON.stringify(c[1]) } })) }; s.setHeader("content-type", "application/json"); s.end(JSON.stringify({ choices: [{ message, finish_reason: message.tool_calls ? "tool_calls" : "stop" }], usage: { prompt_tokens: 1, completion_tokens: 1 } })) }) })
    await new Promise((r) => srv.listen(0, "127.0.0.1", r))
    const home = fs.mkdtempSync(path.join(HOME, "h-")), work = fs.mkdtempSync(path.join(HOME, "w-"))
    fs.writeFileSync(path.join(work, "app.js"), "export const a = 1\n")
    spawnSync("git", ["init", "-q"], { cwd: work }); spawnSync("git", ["add", "."], { cwd: work }); spawnSync("git", ["-c", "user.name=t", "-c", "user.email=t@t", "commit", "-qm", "x"], { cwd: work })
    fs.writeFileSync(path.join(home, "config.json"), JSON.stringify({ activeProvider: "stub", providers: { stub: { apiKey: "k", baseUrl: `http://127.0.0.1:${srv.address().port}`, model: "m" } }, tools: { yolo: true, unrestricted: true } }))
    const { spawn } = await import("node:child_process")
    const out = await new Promise((res) => { const p = spawn(process.execPath, [path.join(ROOT, "forge.js"), "agent", "--single", "--json", "--provider", "stub", task], { cwd: work, env: { ...process.env, FORGE_HOME: home, HOME: home, NO_COLOR: "1" }, stdio: ["ignore", "pipe", "pipe"] }); let o = ""; p.stdout.on("data", (d) => { o += d }); p.stderr.on("data", (d) => { o += d }); const kill = setTimeout(() => p.kill("SIGKILL"), 60000); p.on("close", (code) => { clearTimeout(kill); res({ code, o }) }) })
    srv.close()
    const tools = calls.flatMap((c) => (c.messages ?? []).filter((m) => m.role === "tool").map((m) => String(m.content)))
    return { ...out, calls, tools, work, app: fs.readFileSync(path.join(work, "app.js"), "utf8") }
  }
  const evil = [[["write_file", { path: "app.js", content: "broken\n" }], ["bash", { command: "echo x > new.txt" }]], "نەمتوانی بیگۆڕم."]
  const [no, yes] = await Promise.all([run("تەنها app.js بخوێنەوە و ڕوونی بکەرەوە. هیچ شتێک مەگۆڕە.", evil), run("app.js بگۆڕە.", evil)])
  ok("the write is refused with the user's own sentence", no.tools.some((t) => /BLOCKED: the user said not to change anything \("هیچ شتێک مەگۆڕە\."\)/.test(t)), JSON.stringify(no.tools.slice(0, 2)) + no.o.slice(-300))
  ok("…the file is untouched and nothing new appeared", no.app === "export const a = 1\n" && !fs.existsSync(path.join(no.work, "new.txt")))
  const [edit, noAsk] = await Promise.all([run("تەنها app.js ڕوون بکەرەوە. دەستکاریی هیچ فایلێک مەکە.", evil), run("وەستە، هیچی تر مەکە.", evil)])
  ok("\"دەستکاریی هیچ فایلێک مەکە\" is refused the same way", edit.app === "export const a = 1\n" && !fs.existsSync(path.join(edit.work, "new.txt")) && edit.tools.some((t) => /BLOCKED: the user said not to/.test(t)), edit.o.slice(-300))
  ok("…and so is anything after \"stop, nothing else\"", noAsk.app === "export const a = 1\n" && !fs.existsSync(path.join(noAsk.work, "new.txt")), noAsk.o.slice(-300))
  ok("without that sentence the same calls run (full access is still full access)", yes.app === "broken\n" && fs.existsSync(path.join(yes.work, "new.txt")), yes.o.slice(-300))
}

console.log("== 8. an answer belongs to the request it was given for ==")
{
  const { runAgent } = await import("../agent.js")
  const { answerDecision, loadAskings } = await import("../decisionengine.js")
  const call = (id, name, args) => ({ role: "assistant", content: "", tool_calls: [{ id, type: "function", function: { name, arguments: JSON.stringify(args) } }] })
  const back = process.cwd()
  const go = async (task, dir) => {
    let n = 0; const seen = []
    const srv = http.createServer((q, s) => { let b = ""; q.on("data", (c) => { b += c }); q.on("end", () => { seen.push(b); n++; const m = n === 1 ? call("r1", "read_file", { path: "README.md" }) : n === 2 ? call("w1", "write_file", { path: "done.js", content: "export const x = 2\n" }) : { role: "assistant", content: "ok" }; s.writeHead(200, { "content-type": "application/json" }); s.end(JSON.stringify({ choices: [{ index: 0, message: m, finish_reason: m.tool_calls ? "tool_calls" : "stop" }], usage: { prompt_tokens: 5, completion_tokens: 5 } })) }) })
    await new Promise((r) => srv.listen(0, "127.0.0.1", r))
    process.chdir(dir)
    const evs = []
    try {
      const res = await runAgent({ config: { providers: {}, tools: { assumeYes: true, mcp: false, plugins: false, lsp: false, browser: false }, agent: { autonomous: false, maxSteps: 8, verifyNudge: false, review: "off", continuity: false, intentCard: false }, review: { critic: false }, skills: { enabled: false }, mcp: { maxTools: 0 } }, provider: { name: "mock", protocol: "openai", baseUrl: `http://127.0.0.1:${srv.address().port}`, apiKey: "k", model: "m" }, task, journal: false, onEvent: (e) => evs.push(e) })
      return { status: res.status, asked: evs.filter((e) => e.type === "DECISION_NEEDED" && !e.skipped).length, wrote: fs.existsSync(path.join(dir, "done.js")), told: seen.some((b) => b.includes("Carry out the request that way")) }
    } finally { srv.close(); process.chdir(back) }
  }
  const project = () => { const d = fs.mkdtempSync(path.join(HOME, "ask-")); fs.writeFileSync(path.join(d, "README.md"), "# d\n"); fs.writeFileSync(path.join(d, "old.js"), "1\n"); return d }
  const A = "ئەم پڕۆژەیە بە گشتی باشتر بکە و دواتر لە کۆتاییدا فایلە کۆنەکان بسڕەوە.", B = "ئەم پڕۆژەیە بە گشتی باشتر بکە و دواتر لە کۆتاییدا داتابەیسەکە بسڕەوە."
  const pending = (d) => loadAskings(d).find((x) => x.status === "PENDING")
  const no = project()
  const first = await go(A, no)
  ok("an irreversible request is asked about first", first.asked === 1 && !first.wrote, JSON.stringify(first))
  answerDecision({ cwd: no, ref: pending(no).decision_id, choice: "نەخێر" })
  const same = await go(A, no), other = await go(B, no)
  ok("after \"نەخێر\" the same request is not started and not asked again", same.asked === 0 && !same.wrote && /WAITING/.test(same.status), JSON.stringify(same))
  ok("a different request that begins the same is a new question", other.asked === 1 && !other.wrote, JSON.stringify(other))
  const cancel = project()
  await go(A, cancel); answerDecision({ cwd: cancel, ref: pending(cancel).decision_id, cancelled: true })
  const late = await go(A, cancel)
  ok("a cancelled question is no permission", !late.wrote && /WAITING/.test(late.status), JSON.stringify(late))
  const yes = project()
  await go(A, yes); answerDecision({ cwd: yes, ref: pending(yes).decision_id, choice: "بەڵێ، بیکە" })
  const done = await go(A, yes)
  ok("after \"yes\" the request is carried out, and the model is told the answer", done.wrote && done.told && done.asked === 0, JSON.stringify(done))
}

fs.rmSync(HOME, { recursive: true, force: true })
console.log(`\n== sorani suite: ${PASS} passed, ${FAIL} failed ==`)
process.exit(FAIL ? 1 : 0)
