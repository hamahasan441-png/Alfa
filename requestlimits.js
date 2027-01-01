/**
 * forge — the limits a request sets on its own work (A05, zero dependencies)
 *
 * "Only explain the error. Change no files and run no commands." names two
 * things that must not happen. Until now they reached the model as advice, in
 * English only, while goal-contract.js enforced a few exact commands
 * (push, commit, publish, deploy …) and named files.
 *
 * requestLimits(text) reads the general ones, from any language matchingCopy
 * can gloss; limitBroken() says whether one tool call would break one. These
 * are the USER'S OWN words, not a forge safety policy: full-access mode does
 * not lift them, and a request that sets none is not limited at all.
 *
 * The standard is goal-contract's: a rule that could misread prose must not be
 * able to refuse a call. So a limit needs a negation, an explicit verb and a
 * general object ("anything", "any file"), and an exception ("… except a.js",
 * "anything else") leaves it to the model.
 *
 *   no_write        "do not change anything" — nothing on disk is changed; if
 *                   the request also asks for a new file, new files are fine
 *   no_source_change "leave the project code unchanged" — existing files stay
 *   no_run          "run no commands"
 *   offline         "do not use the internet" / "stay offline"
 *   no_export       "do not export it" / "do not send any file out"
 *   no_delete       "do not delete anything"
 *   no_content_read "do not read file contents" (listing names is fine)
 *   no_run_it       "import this skill … do not run it": only that skill's own
 *                   scripts, or the script the request names, stay unrun
 *   local_model     "do not use an online model" — enforced where the model is
 *                   called (modelscope.js), not at the tool gate
 *   wait_approval   "only plan", "wait for my approval" — lifted when the user
 *                   has answered yes since
 */
import { loadBuiltin } from "./lazybuiltin.js"
import path from "node:path"
import { glossSentences } from "./sorani.js"

const fs = loadBuiltin("fs")

const NEG = String.raw`(?:do not|don'?t|dont|never|must not|mustn'?t|should not|shouldn'?t|without|avoid|refrain from)`

/**
 * English has other ways to say "do not X any Y"; rules only look for that
 * one. Applied to the matching copy, never to what the user or model sees.
 */
export function plainNegation(s) {
  return String(s ?? "")
    .replace(/\b(?:i (?:will not|won't|do not|don't) (?:let|allow|want) you(?: to)?|you (?:may not|are not allowed to|aren't allowed to|are not to|cannot|can't))\s+/gi, "do not ")
    .replace(/\b(change|modify|edit|touch|write|create|delete|remove|run|execute|install|send|export|read|open|use|add|make)\s+(?:no|zero)\s+(\w+)/gi, "do not $1 any $2")
    .replace(/\b(change|modify|edit|touch|write|delete|remove|run|execute|install|send|export|commit|push|merge|publish|deploy|upload|share|add|create|apply)\s+nothing\b/gi, "do not $1 anything")
    .replace(/\b(?:leave|keep)\s+((?:the|my|all|that|this|every)?\s*[^.,;!?]{0,60}?)\s+(?:unchanged|untouched|alone|as (?:it )?is|intact|as they are)\b/gi, "do not change $1")
    .replace(/\bexclude\b/gi, "do not include")
    .replace(/(^|[.,;!]\s*|\b(?:then|please|just)\s+)do nothing(?=(?:\s+(?:else|more|yet|now|for now|at all))?\s*(?:[.,;!]|$))/gi, "$1do not do anything")
    .replace(new RegExp(`\\b(${NEG})\\s+(?:to\\s+)?(?:(?:start|begin)\\s+)?mak(?:e|ing)\\s+(?:any\\s+)?(?:changes?|edits?|modifications?)(\\s+(?:to|in)\\b)?`, "gi"), (_, n, to) => `${n} change${to ? "" : " anything"}`)
    .replace(/\bi (?:do not|don't|dont) want (any\w*(?:\s+(?!to\b)\w+){0,6}?)\s+(?:to be\s+|to get\s+|being\s+)?(changed|modified|edited|touched|deleted|removed|run|installed|sent)\b/gi, (_, what, v) => `do not ${{ changed: "change", modified: "modify", edited: "edit", touched: "touch", deleted: "delete", removed: "remove", run: "run", installed: "install", sent: "send" }[v.toLowerCase()]} ${what}`)
    .replace(/\bno\s+(?:code|file)\s+changes\b/gi, "do not change any file")
    // "only write the plan for me" asks for a plan, not for the change itself
    .replace(/\bonly\s+(?:write|make|draft|prepare)\s+(?:(?:me|us|for\s+me|to\s+me)\s+)?(?:a\s+|the\s+)?(?:(?!and\b|or\b|to\b|for\b|of\b|with\b|in\b|on\b|then\b)[\w-]+\s+){0,3}?plans?\b/gi, "only plan")
    // "write me a short summary" is delivered in the answer, not on disk
    .replace(/\bwrite\s+(?:(?:me|us)\s+)?(?:a\s+|an\s+)(?:(?:short|brief|quick|concise|small|detailed|full|one-page)\s+)?summary\b(?!\.[A-Za-z0-9])(?:\s+(?:of|about|for|on)\b)?/gi, "summarize ")
    .replace(/\bwrite\s+(?:me|us)\s+(?:a\s+|an\s+)(?:(?:short|brief|quick|concise|small|detailed|full)\s+)?(answer|explanation|description|overview|response)\b(?!\.[A-Za-z0-9])(?:\s+(?:of|about|for|on)\b)?/gi, "answer ")
    .replace(/\bwrite\s+(it|this|that|them)\s+(?:back\s+)?in\s+(Kurdish|Sorani|English|Arabic|Persian|Turkish)\b/gi, "answer $1 in $2")
}

const clauseAfter = (g, i) => g.slice(i).split(/[,;.!?]|\b(?:but|then)\b|\band\s+(?=(?:do not|don'?t|only|please|show|write|tell|explain|create|fix|add|run|build|make)\b)/i)
const ANY = String.raw`(?:anything|any\s+(?:\w+\s+)?(?:files?|code|thing|changes?)|(?:the\s+)?files?\s+or\s+\w+|(?:(?:the|these|those|all|my|our|your)\s+)?files\b)`
const OPEN_ENDED = /\b(?:else|other than|except|besides|outside|apart from|only in|unless|unrelated)\b/i
// "do not run IN THIS PROJECT any command": where it happens can stand between the verb and its object
const LOC_FIRST = /^\s*(?:on|in|inside|within|from|for|to|at|across|throughout|under|over)\s+(?:(?:the|this|that|these|those|my|our|your|any|a|an)\s+)?[\p{L}'’.-]+\s+/iu
function withoutLocative(s) {
  let out = String(s ?? ""), n = 0
  for (let m; n < 2 && (m = LOC_FIRST.exec(out)); n++) out = out.slice(m[0].length)
  return n ? out : null
}

const RULES = [
  { id: "no_write", label: "change anything", verb: "change|modify|edit|touch|write|alter|implement|create|do|fix|repair", object: new RegExp(`^\\s*(?:to\\s+)?${ANY}\\b`, "i") },
  { id: "no_source_change", label: "change the existing project files", verb: "change|modify|edit|touch|alter|rewrite", object: /^\s*(?:the\s+|my\s+|this\s+|any\s+|existing\s+)*(?:code\s+project|project(?:'s)?\s+(?:source\s+)?(?:code|files?)|source\s+(?:code|files?)|code(?:base)?|files?\s+project|existing\s+files?|original(?:\s+(?:files?|code|version))?\b|files?\s+(?:the\s+)?original|repository|repo|project)\b/i },
  // "do not run the linter / the formatter / the whole test suite": any named thing run or executed
  { id: "no_run", label: "run any command", verb: "run|execute", object: /^\s*(?:(?:the|any|a|an|my|our|your)\s+[\p{L}\p{N}_-]+(?:\s+[\p{L}\p{N}_-]+){0,3}|(?!\s*(?:it|them|that|this|those|these)\s*(?:(?:yet|now|at all|please|first|again|yourself|either)\b|[.,;!?]|(?:and|or)\b|$))[\p{L}\p{N}_-]+\s+[\p{L}\p{N}_-]+(?:\s+[\p{L}\p{N}_-]+){0,2})\b/iu },
  { id: "no_run", label: "run any command", verb: "run|execute|use", object: /^\s*(?:(?:the\s+|any\s+|a\s+)?(?:terminal|shell|bash|command line)\b|(?:(?:your|my|our)\s+)?anything|(?:any|the)\s+(?:\w+\s+)?(?:commands?|scripts?|code|programs?|tools?)|commands?|scripts?|(?:(?:the|any|a|my|your)\s+)?(?:\w+\s+)?(?:server|app|application|site|website|daemon|watcher|process|service|preview|backend|frontend|build|tests?|test\s+suites?|suites?|specs?|linters?|formatters?|type\s+checkers?|eslint|prettier|jest|vitest|mocha|pytest|tsc|deno|cargo|git|docker|kubectl|helm|terraform|npm|yarn|pnpm|bun|node|python3?|make))\b/i },
  // "هیچ فەرمانێک مەکە" reads "do not do any command": only a command object, never "anything"
  { id: "no_run", label: "run any command", verb: "do", object: /^\s*(?:any\s+|the\s+)?(?:commands?|scripts?|programs?|tools?)\b/i },
  { id: "no_delete", label: "delete anything", verb: "delete|remove|erase", object: new RegExp(`^\\s*(?:${ANY}|(?:my|the|our|your|these|those|all|any)\\s+(?:[\\p{L}\\p{N}_-]+\\s+){0,3}files?\\b|(?:[\\p{L}\\p{N}_-]+\\s+){1,3}files?\\b|(?:(?:the|my|our|any|your)\\s+)?(?:[\\p{L}\\p{N}_-]+\\s+){0,2}(?:folders?|director(?:y|ies)|dirs?))\\b`, "iu") },
  { id: "offline", label: "use the internet", verb: "search|browse|use|access|connect(?:\\s+to)?|go|touch|create|build|need", object: /^\s*(?:(?:to|in|on)\s+)?(?:the\s+|any\s+)?(?:internet|network|web\b|online\b(?!\s+(?:models?|services?|apis?|ai|endpoints?|llms?)\b))/i },
  { id: "no_export", label: "export or send files out", verb: "export|send|upload|share|zip|archive", object: /^(?!\s*(?:an?\s+)?(?:emails?|messages?|notifications?|requests?|headers?)\b)/i },
  { id: "no_content_read", label: "read file contents", verb: "read|open", object: /^\s*(?:the\s+|any\s+|their\s+)*(?:(?:file'?s?\s+)?contents?)\b/i },
]
/** id → "must not <label>", for the intent card. */
export const LIMIT_LABELS = Object.freeze({ ...Object.fromEntries(RULES.map((r) => [r.id, r.label])), no_run_it: "run it", local_model: "use an online model", wait_approval: "start before you approve" })
const labelOf = (id) => LIMIT_LABELS[id]
const OFFLINE = /\b(?:stay|work|remain|keep|be|do|complete|finish|build|run|continue)\b(?:\s+(?:on|with|in))?\s+(?:(?:the|this|that|my|our|a|an|any|such)\s+)?(?:(?:tasks?|jobs?|work|projects?|requests?|things?|apps?|applications?|tests?|builds?|scripts?|it|this|that|everything|all)\s+)?(?:in\s+(?:mode\s+)?)?(?:fully\s+|completely\s+)?offline\b|\b(?:do|complete|finish|build|run|work|stay|remain|keep|continue|be)\b(?:\s+[a-z0-9_'-]+){0,4}\s+(?:fully\s+|completely\s+)?offline\b|\boffline\s+(?:work|tasks?|mode|use|build|run)\b|^\s*offline\s*,|\bwithout\s+(?:(?:the|any|my|our|a|an|this|that)\s+)?(?:\w+\s+){0,6}(?:internet|network|net\b|connection|web)\b/i
// about the models doing THIS work; "the app must not use an online model" is a
// requirement on the app, so a sentence with its own subject is left alone
const ONLINE_MODEL = String.raw`(?:(?:online|cloud|remote|hosted|external)\s+(?:ai\s+|language\s+)?(?:models?|apis?|services?|endpoints?|llms?)|(?:models?|apis?|services?)\s+(?:online|cloud|remote|hosted|external)|(?:online|cloud|external)\s+ai|(?:ai|models?|apis?|services?|endpoints?|llms?)\s+(?:(?:ی|یەکی|یەک)\s+)?(?:online|cloud|remote|hosted|external))\b`
const LOCAL_MODEL = String.raw`(?:(?:local|offline|on-device)\s+(?:ai\s+|language\s+)?models?|models?\s+(?:local|offline|on-device)|models?\s+(?:that(?:'s|\s+is)\s+)?(?:on|in|inside)\s+(?:(?:my|the|this)\s+)?(?:own\s+)?(?:phone|device|computer|laptop|pc|machine)|(?:(?:my|the|this|our|your)\s+)?(?:own\s+)?(?:phone|device|computer|laptop|pc|machine)(?:'s|s')?\s+(?:own\s+)?(?:local|offline|on-device)\s+(?:ai\s+|language\s+)?models?)\b`
const HAS_ONLINE_MODEL = new RegExp(ONLINE_MODEL, "i")
const ABOUT_PRODUCT = /\b(?:apps?|applications?|sites?|websites?|programs?|code|function|class|it|users?|readme|docs?)\b/i
const LOCAL_ONLY = [
  new RegExp(String.raw`\b(?:do not|don'?t|dont|never|avoid|refrain from)\s+(?:to\s+)?(?:(?:please|ever)\s+)?(?:us(?:e|ing)|call(?:ing)?|contact(?:ing)?|send(?:ing)?|switch(?:ing)?|fall(?:ing)?|connect(?:ing)?|rely(?:ing)?|go(?:ing)?)\b[^.!?]{0,60}?\b${ONLINE_MODEL}`, "i"),
  new RegExp(String.raw`\bwithout\s+(?:(?:do|use|using|any|an|the)\s+)*${ONLINE_MODEL}`, "i"),
  new RegExp(String.raw`(?:^|[,;]\s*)no\s+${ONLINE_MODEL}`, "i"),
  new RegExp(String.raw`(?:^|[,;]\s*|\band\s+)(?:please\s+)?(?:(?:only|just)\s+(?:use|work|run)|(?:use|work|run)\s+only)\b(?:\s+(?:with|on|the|a|any|my))*\s+${LOCAL_MODEL}`, "i"),
  new RegExp(String.raw`\b(?:use|using|run|running|work\s+with|stick\s+to|keep\s+(?:using|on)|rely\s+on|stay\s+on)\s+(?:(?:with|on|the|a|any|my|just|please)\s+)*${LOCAL_MODEL}\s+only\b`, "i"),
  new RegExp(String.raw`(?:^|[,;]\s*|\band\s+)${LOCAL_MODEL}\s+only\b`, "i"),
  /\b(?:keep|let|have|leave)\s+(?:everything|all(?:\s+of\s+it)?|it\s+all)\s+(?:be\s+|stay\s+|happen\s+)?(?:on|in)\s+(?:(?:my|this)\s+(?:own\s+)?(?:phone|device|computer|laptop|pc|machine)|the\s+(?:phone|device|computer|laptop)\s+my\s+own)\b/i,
]
// "send nothing to the cloud": the request itself would go there with an online
// model. Said of something being built, it is a requirement on that instead.
const TO_CLOUD = new RegExp(String.raw`\b${NEG}\s+(?:send|upload)\s+(?:any(?:thing)?|my)\b[^.,;!?]{0,40}?\b(?:to|for)\s+(?:the\s+|any\s+)?cloud\b`, "i")
const BUILDS_PRODUCT = /\b(?:create|build|make|add|implement|design|develop)\b[^.!?]{0,50}\b(?:apps?|applications?|games?|sites?|websites?|pages?|programs?|features?|buttons?|functions?|services?|forms?)\b/i
// "do not use a cloud model in the app" is a requirement on an app; "do not use
// a cloud model for this work" is about this work
const PRODUCT_AFTER = /^\s+(?:in|for|inside)\s+(?:the|my|this|an?)\s+(?:\w+\s+){0,2}(?:apps?|applications?|sites?|websites?|pages?|programs?|games?|features?|buttons?|functions?|services?|forms?|tools?|product|plugin|extension|bot)\b/i
const localOnly = (g) => LOCAL_ONLY.some((re) => { const m = re.exec(g); return m && !OPEN_ENDED.test(m[0]) && !ABOUT_PRODUCT.test(g.slice(0, m.index).split(/[,;]/).at(-1)) && !PRODUCT_AFTER.test(g.slice(m.index + m[0].length)) })
// words inside quotes are material to write or repeat, not orders; backticks and
// double quotes as before, plus single/curly quotes (an apostrophe in don't is not an opener)
export const maskQuoted = (s) => String(s ?? "").replace(/`[^`]*`|"[^"\n]*"|“[^”\n]*”|‘[^’\n]*’/g, " _ ").replace(/(^|[\s([{=])'[^'\n]*'(?=[\s.,;:!?)\]}]|$)/g, "$1 _ ")
const NOT_IT = /\b(?:do not|don'?t|dont|never|without)\s+(?:run|execute|running|executing|launch|start)(?:\s+(?:it|them|(?:the|this|that|any)\s+(?:skill|script|file|program)))?(?:\s+(?:yet|now|at all|please))?\s*(?:[.!,;]|$)/i
const SCRIPT_NAME = /[\w./-]*\w\.(?:sh|bash|py|m?js|cjs|ts|rb|pl|ps1|bat|cmd|exe|jar|bin|run|php|lua)\b/gi
const LIFTS_LOCAL = new RegExp(String.raw`\b(?:use|switch to|go back to|allow|fine|ok(?:ay)?)\b[^.!?]{0,40}?\b${ONLINE_MODEL}`, "i")

/**
 * What a conversation's messages, oldest first, say about online models: the
 * sentence that rules them out, or null. It holds for later messages too,
 * until one of them allows an online model again.
 */
export function conversationModelLimit(texts) {
  let phrase = null
  for (const t of texts) {
    if (typeof t !== "string" || !t.trim()) continue
    for (const { source, gloss } of glossSentences(t)) {
      const g = plainNegation(gloss)
      if (localOnly(g)) phrase = source.replace(/\s+/g, " ").trim().slice(0, 200)
      else if (phrase && LIFTS_LOCAL.test(g) && !new RegExp(NEG, "i").test(g)) phrase = null
    }
  }
  return phrase
}
const WAIT = /\bwait for (?:my|the user'?s?) (?:approval|permission|ok|go-ahead)\b|\b(?:do not|don'?t|never)\s+(?:start|begin|implement|execute|apply|do)\b[^.!?]{0,60}\b(?:until|before|unless)\b[^.!?]{0,40}\b(?:approv|confirm|agree|say (?:so|yes|go)|permission|tell you|ok\b)|\b(?:ask|check with) me (?:first|before)\b|\bbefore\b[^.!?]{0,60}\bask me\b/i
const UNTIL = /\buntil i (?:say|tell|approve|confirm|agree)\b/i
const SPECIFIC = /\b(?:publish|push|deploy|commit|delete|remove|send|export|upload|merge|release)\b/i
const PLAN_ONLY = /\bonly\s+(?:make\s+(?:a\s+)?|write\s+(?:a\s+)?|create\s+(?:a\s+)?)?plans?\b|\bplan only\b|\bonly\s+(?:explain|tell|describe|show|give|outline|write|make|draft|prepare|create)\b[^.!?]{0,20}\bplans?\b/i
const CREATES = /\b(?:create|write|build|generate|export|add|make|save|produce|draft)\b/i

const MUTATES = /\b(?:fix|repair|solve|resolve|change|modify|edit|add|create|write|rewrite|refactor|rename|update|improve|delete|remove|build|make|implement|convert|translate|move|replace|install|clean up|put|insert|undo|export|zip|tidy|port|migrate)\b/i
const DELETES = /\b(?:delete|remove|erase|clean up)\b/i
const RUNS = /\b(?:run|execute|test|start|launch|build)\b/i
/** Does the request ask for this outside its negated clauses? */
const asksFor = (glosses, re) => glosses.some((g) => re.test(g.replace(new RegExp(`\\b${NEG}\\b[^.,;!?]*`, "gi"), " ")))
// "a game that works without internet" describes the game, not this work
const OF_PRODUCT = /\b(?:that|which|it|they|apps?|games?|sites?|websites?|pages?|programs?|tools?|users?)\s+(?:(?:should|must|can|could|will|also|still|always|has to|have to|needs? to)\s+)*(?:works?|runs?|functions?|operates?|loads?|opens?|plays?|be|stays?|remains?)\s+(?:fully\s+|completely\s+)?$/i
function saysOffline(g) {
  const m = OFFLINE.exec(g)
  if (!m) return false
  const verb = /^(?:stay|work|remain|keep|be|run)\b/i.exec(m[0])?.[0]
  return !OF_PRODUCT.test(g.slice(0, m.index) + (verb ? `${verb} ` : "")) && !/^without that\b[^.,]*\bdoes\b/i.test(g.slice(m.index))
}

/** Does the request, outside its negated clauses, ask for something new on disk? */
const asksForNewFile = (glosses) => asksFor(glosses, CREATES)

/** [{ id, label, phrase, allowNew }] — `phrase` is the user's own sentence. */
export function requestLimits(text) {
  const t = String(text ?? "")
  if (!t.trim()) return []
  // a brief composed from a conversation ends with what the user said last;
  // "yes" there is the approval an earlier "do not start until I approve" waits for
  const launch = /\[the user's launch instruction, verbatim\]\s*([\s\S]*)$/.exec(t)?.[1] ?? null
  const approved = launch != null && /^(?:yes|ok(?:ay)?|approved?|go ahead|start|continue|proceed|do it|confirmed?)\b/i.test(glossSentences(launch).map((x) => x.gloss).join(" ").replace(/^\W+/, ""))
  const out = new Map()
  const add = (id, label, phrase) => { if (!out.has(id)) out.set(id, { id, label, phrase: phrase.replace(/\s+/g, " ").trim().slice(0, 200), allowNew: false }) }
  const rows = glossSentences(t).map((x) => ({ source: x.source, gloss: plainNegation(x.gloss) }))
  const namedFile = /\b[\w@.-]+\.[A-Za-z]\w{0,7}\b/.test(t)
  let readOnlySource
  for (const { source, gloss: raw } of rows) {
    const g = maskQuoted(raw)
    // a sentence that rules out online models is about the model, not a zip
    const localSentence = localOnly(g)
    const cloudSentence = TO_CLOUD.test(g) && !rows.some((r) => BUILDS_PRODUCT.test(r.gloss))
    // "Only read" includes new files too. Don't infer this from quoted
    // instructions, a product description or an explicit request to write.
    // "only read X and explain Y" lists one action; "only read my own files" limits the files
    const onlyRead = /^(?:please\s+)?only read\b/i.test(g.trim()) || /(?:[,;]\s*|\band\s+)only read\b[^.!?]*\band\s+(?:explain|tell|check|report|show|answer|describe|summari[sz]e|inspect|verify|list|find|search)\b/i.test(g)
    const readOnly = onlyRead && !asksFor(rows.map((r) => r.gloss), MUTATES)
    if (readOnly) readOnlySource ??= source
    for (const m of g.matchAll(new RegExp(`\\b${NEG}\\s+(?:to\\s+)?(?:(?:please|even|ever|start|try to)\\s+)?`, "gi"))) {
      let clause = clauseAfter(g, m.index + m[0].length)[0]
      // after "stop", "nothing else" leaves nothing
      if (/^\W*(?:no\W+)?(?:stop|halt|enough|pause)\b/i.test(g)) clause = clause.replace(/\banything else\b/i, "anything")
      // "send/export ... outside the team" is a destination, not an exception
      if (OPEN_ENDED.test(clause) && !/^\s*(?:export|send|upload|share|zip|archive)\b/i.test(clause)) continue
      // "only explain it, do not fix it": with nothing else to change, "it" is
      // whatever is there. When the request changes something, the model decides.
      if (!readOnly && /^(?:fix|repair|solve|chang|modify|edit|touch|alter)(?:e|ing)?\s+(?:it|them|that|this|those)\b/i.test(clause) && !asksFor(rows.map((r) => r.gloss), MUTATES)) add("no_source_change", labelOf("no_source_change"), source)
      // "without change" (no object after the gloss): the existing files stay
      if (!readOnly && /^(?:chang|modify|edit|touch|alter)(?:e|es|ing|ed)?\s*$/i.test(clause.trim()) && !asksFor(rows.map((r) => r.gloss), MUTATES)) add("no_source_change", labelOf("no_source_change"), source)
      if (/^(?:delet|remov|eras)(?:e|ing)\s+(?:it|them|that|this|those)\b/i.test(clause) && !asksFor(rows.map((r) => r.gloss), DELETES)) add("no_delete", labelOf("no_delete"), source)
      for (const r of RULES) {
        // "nothing until I say so" is a wait, not a ban
        if ((r.id === "no_write" || r.id === "no_run") && UNTIL.test(g)) continue
        // "run npm test and no other command", "fix a.js and touch no other file"
        if (/\bother\b/i.test(clause) && asksFor(rows.map((x) => x.gloss), r.id === "no_run" ? RUNS : MUTATES)) continue
        // "do not send requests to a cloud model" is about the model, not a zip
        if (r.id === "no_export" && (HAS_ONLINE_MODEL.test(clause) || (localSentence && HAS_ONLINE_MODEL.test(g)))) continue
        // "do not use any online service" is about the model, not running a command
        if (r.id === "no_run" && HAS_ONLINE_MODEL.test(clause)) continue
        // "do not change or delete anything": every verb shares the object;
        // "do not execute it or run any commands": each verb phrase is read
        const matchRule = (cl) => {
          const v = new RegExp(`^((?:\\w+(?:\\s*,\\s*|\\s+(?:or|and)\\s+))*)(${r.verb})(?:ing)?\\b((?:\\s+(?:or|and)\\s+\\w+)*)([\\s\\S]*)$`, "i").exec(cl.replace(/\b(\w+?)(?:ing)\b/i, (w, s) => (/^(?:chang|writ|creat|us|delet|remov)$/i.test(s) ? `${s}e` : /^runn$/i.test(s) ? "run" : /^(?:modify|edit|touch|alter|implement|execut|export|send|upload|shar|zipp|read|open|install)$/i.test(s) ? s : w)))
          if (!v) return false
          const where = r.object.test(v[4]) ? null : withoutLocative(v[4])
          return r.object.test(v[4]) || (where != null && r.object.test(where))
        }
        if (matchRule(clause) || clause.split(/\s+(?:or|and)\s+/i).some((part) => part !== clause && matchRule(part))) add(r.id, r.label, source)
      }
    }
    // A bare "do not modify" (no word for "anything" in the user's sentence)
    // that follows a named file and asks for no change is "do not touch it",
    // like the English "Please do not edit it." — the existing files stay.
    if (namedFile && !asksFor(rows.map((r) => r.gloss), MUTATES) && /^(?:please\s+)?do not (?:modify|change|edit|touch|alter) anything\b/i.test(g.trim()) && !/\banything\b/i.test(source) && !/هیچ|شتێک|شت/.test(source)) {
      const nw = out.get("no_write")
      if (nw && nw.phrase === source.replace(/\s+/g, " ").trim().slice(0, 200)) { out.delete("no_write"); add("no_source_change", labelOf("no_source_change"), source) }
    }
    if (localSentence || cloudSentence) add("local_model", LIMIT_LABELS.local_model, source)
    if (NOT_IT.test(g)) {
      const scripts = [...new Set(t.match(SCRIPT_NAME) ?? [])].map((f) => path.basename(f))
      const skill = rows.some((r) => /\bskills?\b/i.test(r.gloss))
      // with neither, "it" could be anything: the model still sees the sentence
      if (skill || scripts.length) { add("no_run_it", LIMIT_LABELS.no_run_it, source); Object.assign(out.get("no_run_it"), { scripts, skill }) }
    }
    if (saysOffline(g)) add("offline", "use the internet", source)
    if (!approved && (WAIT.test(g) || PLAN_ONLY.test(g) || (UNTIL.test(g) && !SPECIFIC.test(g)))) add("wait_approval", "start before you approve", source)
  }
  // Cite an explicit prohibition first when the user gave both.
  if (readOnlySource) add("no_write", labelOf("no_write"), readOnlySource)
  const nw = out.get("no_write"); if (nw) nw.allowNew = asksForNewFile(rows.map((r) => r.gloss))
  if (out.has("no_source_change")) out.get("no_source_change").allowNew = true
  return [...out.values()]
}

// ---- does this call break one? ----------------------------------------------------

const WRITERS = new Set(["write_file", "edit_file", "multi_edit", "apply_patch"])
const segments = (cmd) => String(cmd ?? "").split(/&&|\|\||;|\||\n|\$\(|`/).map((s) => s.trim().replace(/^(?:sudo\s+|env\s+)*(?:[A-Za-z_]\w*=\S*\s+)*/, "")).filter(Boolean)
const WRITE_CMD = /^(?:rm|mv|cp|touch|mkdir|rmdir|ln|chmod|chown|truncate|dd|install|patch|unlink|shred|tee|rsync)\b|^(?:sed|perl|ruby)\s+(?:-\S+\s+)*-\w*i|^git\s+(?:-C\s+\S+\s+)?(?:commit|add|rm|mv|checkout|restore|reset|clean|stash|apply|am|merge|rebase|pull|cherry-pick|revert|switch|init|clone)\b|^(?:npm|yarn|pnpm|bun|pip3?|cargo|gem|poetry)\s+(?:install|i|add|ci|remove|uninstall|update|upgrade)\b|^(?:unzip|tar\s+-?\w*x)/
const DELETE_CMD = /^(?:rm|rmdir|unlink|shred|truncate)\b|^git\s+(?:-C\s+\S+\s+)?(?:clean|rm|reset\s+--hard)\b|^find\b.*\s-(?:delete|exec\s+rm)\b/
const NET_CMD = /^(?:curl|wget|ssh|scp|sftp|ftp|nc|telnet|ping|dig|nslookup|gh|aria2c)\b|^git\s+(?:-C\s+\S+\s+)?(?:clone|fetch|pull|push|ls-remote)\b|^(?:npm|yarn|pnpm|bun|npx|bunx|pip3?|cargo|gem|poetry|go)\s+(?:install|i|add|ci|get|publish|update|upgrade|search|view|download)\b|^(?:apt|apt-get|brew|pkg|dnf|yum)\b/
const EXPORT_CMD = /^(?:zip|7z|scp|sftp|rsync)\b|^tar\s+-?\w*c|^git\s+archive\b|^curl\b.*\s(?:-T|-F|--form|--upload-file|--data-binary|-d\s*@)/
const READ_CMD = /^(?:cat|head|tail|less|more|grep|rg|awk|sed|strings|xxd|od|nl|sort|cut|jq|bat)\b/
const LOCAL_URL = /^(?:https?:\/\/)?(?:localhost|127\.0\.0\.1|\[::1\]|0\.0\.0\.0)(?::\d+)?(?:[/?#]|$)|^file:/i
const redirects = (cmd) => { const s = String(cmd ?? "").replace(/"(?:[^"\\]|\\.)*"|'[^']*'/g, "''").replace(/\d*>&\d*/g, " "); return [...s.matchAll(/>>?\s*([^\s;&|]+)/g)].some((m) => m[1] !== "/dev/null") }
const pathsOf = (name, args) => name === "apply_patch"
  ? [...String(args?.patch ?? args?.diff ?? "").matchAll(/^(?:\+\+\+ (?:b\/)?|\*\*\* (?:Add|Update|Delete) File: )(\S+)/gm)].map((m) => m[1])
  : [args?.path ?? args?.file ?? args?.file_path].filter(Boolean).map(String)

const RUNNER = /^(?:(?:ba|z|da|k)?sh|node|bun|deno|python[\d.]*|ruby|perl|php|lua|pwsh|powershell|source|\.|exec|time|nohup|npx|tsx)$/
const INSTALLER = /^(?:npm|yarn|pnpm|bun|pip3?|make|cargo|gem|poetry|uv)$/

/** Does one command start something of the named script or the imported skill? */
function runsIt(l, segs, cwd) {
  let at = cwd
  const inSkill = (file) => {
    if (!l.skill) return false
    for (let d = file, i = 0; i < 12; i++) {
      if (fs.existsSync(path.join(d, "SKILL.md"))) return true
      const up = path.dirname(d); if (up === d) break; d = up
    }
    return false
  }
  for (const s of segs) {
    const words = s.split(/\s+/).map((w) => w.replace(/^['"]|['"]$/g, "")), head = words[0]
    if (head === "cd") { at = path.resolve(at, words[1] ?? "."); continue }
    if (INSTALLER.test(head) && inSkill(at)) return true
    const started = RUNNER.test(head) ? words.slice(1) : /[/\\]/.test(head) ? [head] : []
    for (const w of started) {
      if (w.startsWith("-") || (!/[./\\]/.test(w) && !fs.existsSync(path.resolve(at, w)))) continue
      if (l.scripts?.includes(path.basename(w)) || inSkill(path.resolve(at, w))) return true
    }
  }
  return false
}

/** The first limit this call breaks ({ …limit }) or null. Never throws. */
export function limitBroken(limits, name, args = {}, { cwd = process.cwd() } = {}) {
  try {
    if (!limits?.length) return null
    const cmd = name === "bash" || (name === "process" && /^(?:start|run|spawn)$/.test(String(args?.action ?? ""))) ? String(args?.command ?? "") : null
    const segs = cmd == null ? [] : segments(cmd)
    const hit = (re) => segs.some((s) => re.test(s))
    const isNew = () => { const p = pathsOf(name, args); return p.length > 0 && p.every((x) => x !== "/dev/null" && !fs.existsSync(path.resolve(cwd, x))) }
    for (const l of limits) {
      let broken = false
      if (l.id === "no_write" || l.id === "no_source_change" || l.id === "wait_approval") {
        if (WRITERS.has(name)) broken = !(l.allowNew && isNew())
        else if (cmd != null) broken = l.allowNew ? hit(/^(?:rm|mv|truncate|shred|unlink|patch)\b|^(?:sed|perl|ruby)\s+(?:-\S+\s+)*-\w*i|^git\s+(?:-C\s+\S+\s+)?(?:rm|mv|checkout|restore|reset|clean|apply|am|merge|rebase|pull|revert)\b/) : hit(WRITE_CMD) || redirects(cmd)
      } else if (l.id === "no_run") broken = cmd != null || name === "repl" || (name === "runtime" && /^(?:launch|start|run|stop|restart)$/.test(String(args?.action ?? "")))
      else if (l.id === "no_run_it") broken = cmd != null && runsIt(l, segs, path.resolve(cwd, String(args?.cwd ?? ".")))
      else if (l.id === "no_delete") broken = cmd != null ? hit(DELETE_CMD) : name === "apply_patch" && /^\*\*\* Delete File:|^\+\+\+ \/dev\/null/m.test(String(args?.patch ?? args?.diff ?? ""))
      else if (l.id === "offline") broken = cmd != null ? segs.some((s) => NET_CMD.test(s) && !s.split(/\s+/).some((w) => LOCAL_URL.test(w.replace(/^['"]|['"]$/g, "")))) : ["web_search", "github"].includes(name) || (["fetch_url", "browser"].includes(name) && Boolean(args?.url) && !LOCAL_URL.test(String(args.url)))
      else if (l.id === "no_export") broken = cmd != null ? hit(EXPORT_CMD) : WRITERS.has(name) && pathsOf(name, args).some((p) => /\.(?:zip|tar|t?gz|7z)$/i.test(p))
      else if (l.id === "no_content_read") broken = cmd != null ? hit(READ_CMD) : ["read_file", "read_image", "grep_files", "semantic_search"].includes(name)
      if (broken) return l
    }
    return null
  } catch { return null }
}
