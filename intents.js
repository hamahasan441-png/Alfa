/**
 * forge — what a request asks for, read without a model (zero dependencies)
 *
 * Split out of router.js so that the phone app and the CLI read a request with
 * the same rules: this file and its imports touch no file, process or network,
 * so mobile/entry.mjs can load them in an embedded engine. router.js adds the
 * tool capabilities and plans the chain.
 */
import { repositoryAuditDeliverable } from "./classify.js"
import { matchingCopy } from "./sorani.js"
import { plainNegation } from "./requestlimits.js"

export const INTENT = {
  DISCOVER: "discover",
  INSPECT: "inspect",
  MODIFY: "modify",
  EXECUTE: "execute",
  VERIFY: "verify",
  RESEARCH: "research",
  BROWSE: "browse",
  RECOVER: "recover",
  EXPLAIN: "explain",
  REMEMBER: "remember",
}

const TELL_ME_WHY = /\b(?:tell|show) (?:me|us) (?:why|the (?:reason|cause))\b|\btell the (?:reason|cause)\b|\bwhat\b[^.!?]{0,20}\b(?:mean|cause[ds]?|reason)\b|\bwhy\b[^.!?]{0,30}\bfail(?:s|ed|ing)?\b|\bwhy\b[^.!?]{0,40}\b(?:crash(?:es|ed|ing)?|broken|broke|stop(?:s|ped)? working|not working|doesn'?t work)\b|\bwhy\b[^.!?]{0,60}?\b(?:doesn'?t|don'?t|didn'?t|isn'?t|aren'?t|won'?t|wasn'?t|weren'?t|can'?t|cannot|couldn'?t|shouldn'?t|does not|do not|did not|is not|are not|will not|not)\b[^.!?]{0,40}?\bwork(?:s|ed|ing)?\b/
// "Thanks, that fixed the bug." is a remark about the last run, not a request
const ACK = /^\s*(?:thanks|thank you|thankyou|thx|cheers)\b[^.!?]{0,80}\b(?:fixed|solved|resolved|works?|working|helped|done)\b[^.!?]*[.!]?\s*$/i
// "why doesn't the login page work after the update?": a pure diagnostic
// question. MODIFY may have fired on a noun ("the update"); unless another
// clause of the same request asks for an action, the question is not a request.
const QUESTION_START = /^\s*(?:why|how|what|what's|where|when|who|which|is|are|was|were|does|do|did|can|could|should|would|will|has|have)\b/i
const ACTION_VERB = /\b(?:fix|repair|add|implement|create|write|refactor|rename|update|change|modify|remove|delete|migrate|port|introduce|extract|replace|improve|make|build|solve|resolve|undo|revert|clean up|run|execute|install|commit|push|publish|deploy)\b/i
function diagnosticQuestion(own) {
  const clauses = own.split(/[.!?;]\s*/).map((c) => c.trim()).filter(Boolean)
  if (!clauses.length || !QUESTION_START.test(clauses[0])) return false
  return !clauses.slice(1).some((c) => !QUESTION_START.test(c) && ACTION_VERB.test(c))
}
const SIGNALS = [
  [INTENT.RECOVER, /\b(failing|fails?|failed|broken|broke|crash(es|ing)?|error|exception|stack ?trace|regression|bug|not working|doesn'?t work|red test)\b/],
  [INTENT.MODIFY, /\b(fix|repair|add|implement|create|write|refactor|rename|update|(?<!\b(?:the|last|latest|recent|this|that|any|no|every|each|one|of)\s)change|modify|remove|delete|migrate|port|introduce|extract|replace|(?:^|(?<=[.!?;:,]\s)|(?<=\b(?:and|also|then|please|to|should|must|will|can|could|would|may|might)\s))support|wire up|hook up|improve|make (?:the|this|these|that|my|it|its)|solve|resolve|undo|revert|clean ?up|build (?=(?:a|an|me|us|my)\b)|unpack|unzip|zip (?=(?:up|the|this|these|my)\b)|(?<!how to )export (?=(?:the|this|these|it|them|my)\b)|translate (?=[^.]*\b(?:save|into a? ?file))|save (?:it|this|them) (?:in|to|as)|commit(?=\s+(?:the|my|your|these|all|it|them|changes?|locally)\b))\b/],
  [INTENT.DISCOVER, /\b(find|where|locate|which files?|search|look for|discover|list all|list (?:the |every )?(?:file ?)?names?|who calls|references?|usages?)\b/],
  [INTENT.VERIFY, /\b(test|tests|verify|check|typecheck|lint|build|compile|ci|coverage)\b/],
  [INTENT.EXECUTE, /\b(run|execute|start|install|npm |yarn |pnpm |make |script)\b/],
  [INTENT.RESEARCH, /\b(docs?|documentation|api reference|changelog|release notes|upstream|internet|online|google|latest version|download [^.]*(?:last|newest) version)\b/],
  [INTENT.BROWSE, /\b(in the browser|headless|web\s?ui|click the|fill the (form|input)|type into|snapshot the (page|dom|ui)|screenshot the (page|ui)|navigate to|playwright|chrom(e|ium)|agent-browser)\b|https?:\/\/\S+/i],
  [INTENT.EXPLAIN, /\b(?:explain|explanation|describe|summari[sz]e|summary|overview|what does|how does|why does|how\b[^.!?]{0,30}\bworks?|why\b[^.!?]{0,40}\bfails?|walk me through|understand)\b|\bwhat\s*\?/],
  [INTENT.INSPECT, /\b(read|show|open|inspect|print|cat|look at|review|view)\b/],
  [INTENT.REMEMBER, /\b(remember|note that|from now on|convention|preference)\b/],
]

/**
 * v120 — NEGATION, AND TASKS THAT SAY THEY WANT NOTHING WRITTEN.
 *
 * SIGNALS matches verbs anywhere in the text with no notion of negation, so
 * "Do not implement anything" scored exactly like "implement the retry":
 * intent=modify, mutating=true, LARGE. A real run of a read-only analysis
 * request was therefore planned as `grep_files → read_file → edit_file → bash`
 * on the deep path, and took six and a half minutes.
 *
 * It compounds, because an analysis task ABOUT a change is full of change
 * vocabulary — "smallest code change", "minimal change required", "what will
 * change" — and one such verb outvoted every analysis word in the request.
 *
 * Two narrow additions, both deliberately conservative: a verb preceded by a
 * negation does not count, and a task that says outright that it wants no
 * changes is read-only unless some OTHER un-negated mutation verb survives.
 */
const NEGATION = /\b(?:do\s+not|don'?t|never|without|no\s+need\s+to|avoid|refrain\s+from|must\s+not|should\s+not|cannot|can'?t)\b/gi
/** How far after a negation a verb is still considered negated. */
const NEGATION_WINDOW = 40
// "without internet and fix the bug": the next order ends what "without" covers
const NEXT_ORDER = String.raw`\band\s+(?=(?:then\s+)?(?:fix|add|create|write|refactor|rename|update|change|build|make|run|implement|improve|delete|remove|solve|translate|convert)\b)`
const AFTER_WITHOUT = new RegExp(String.raw`[!?;,\n]|\.(?=\s|$)|${NEXT_ORDER}`, "i")
/**
 * A GLOBAL prohibition — the task telling the agent to change nothing at all.
 * Deliberately narrow: "do not change THE TESTS" is a scoped caveat inside a
 * real mutation task and must NOT match, while "Do not implement anything" is
 * an instruction about the whole run and must. The difference is the object:
 * a global one (anything / any file / nothing), or a bare standalone sentence.
 */
const READ_ONLY_REQUEST = new RegExp([
  "\\b(?:do\\s+not|don'?t|never)\\s+(?:implement|change|modify|write|edit|create|touch)\\s+(?:anything(?!\\s+else)|any\\s+(?!other\\b)\\w+|nothing)\\b",
  "\\b(?:do\\s+not|don'?t)\\s+(?:implement|code)\\s*[.!\\n]",
  "\\b(?:do\\s+not|don'?t)\\s+do\\s+anything(?:\\s+(?:yet|now|for\\s+now|at\\s+all))?\\s*(?:[.,;!]|$)",
  "\\banalysis\\s+only\\b",
  "\\bread[-\\s]only\\b",
  "\\bno\\s+code\\s+changes?\\b",
  "\\bwithout\\s+(?:implement(?:ing)?|chang(?:ing|e)|modif(?:ying|y)|writ(?:ing|e)|edit(?:ing)?|touch(?:ing)?)\\s+(?:anything|any\\s+\\w+)\\b",
  "\\bonly\\s+read\\b(?![^.!?]*\\b(?:write|create|add|update|edit|fix|make|build|delete|remove|rename)\\b)",
].join("|"), "i")

/** Spans of text covered by a negation, so a verb inside one can be ignored. */
function negatedSpans(text) {
  const spans = []
  NEGATION.lastIndex = 0
  let m
  while ((m = NEGATION.exec(text))) {
    // a negation ends with its sentence: in "Do not push. Fix the bug." the fix is asked for
    const from = m.index + m[0].length
    const stop = (/^without/i.test(m[0]) ? AFTER_WITHOUT : /[!?;\n]|\.(?=\s|$)|,\s*(?:but|only|just)\b|\bbut\b/).exec(text.slice(from, from + NEGATION_WINDOW))
    spans.push([m.index, stop ? from + stop.index : from + NEGATION_WINDOW])
  }
  return spans
}

/** Does this signal match OUTSIDE every negated span? */
function matchesUnnegated(re, text, spans) {
  const g = new RegExp(re.source, re.flags.includes("g") ? re.flags : `${re.flags}g`)
  let m
  while ((m = g.exec(text))) {
    if (!spans.some(([a, b]) => m.index >= a && m.index < b)) return true
  }
  return false
}

const FILE_RE = /(?:^|[\s"'`(=«“])((?:\.{0,2}\/)?[\p{L}\p{M}\p{N}_.@-]+(?:\/[\p{L}\p{M}\p{N}_.@-]+)*\.[A-Za-z]\w{0,7})(?![\p{L}\p{M}\p{N}_])/gu

/** Strong evidence only for explicit outputs. Keep the same filename and
 * negation rules as routing. 'Read a.md and write b.md, c.md' owes b and c. */
export function explicitOutputs(task) {
  // Substitute opaque filenames before glossing. A keyboard-normalized
  // spelling must never be used to address a file on disk.
  const originals = new Map()
  const masked = String(task).replace(FILE_RE, (whole, path) => {
    const marker = `target${originals.size}.txt`
    originals.set(marker, path)
    return whole.slice(0, -path.length) + marker
  })
  const text = matchingCopy(masked)
  const spans = negatedSpans(text)
  const write = /\b(?:write|create|generate|update|edit|modify|change|rewrite|fix|make|add)\s+(?:(?:the|a|new|files?|called|named|in project|to name)\s+)*[`'"]?$/i
  const outputs = new Set()
  let previous = 0, inList = false
  FILE_RE.lastIndex = 0
  for (const hit of text.matchAll(FILE_RE)) {
    const end = hit.index + hit[0].length
    const before = text.slice(0, end - hit[1].length)
    const continuation = inList && /^[`'"]?\s*(?:,\s*(?:and\s+)?|and\s+)[`'"]?$/i.test(before.slice(previous))
    inList = continuation || matchesUnnegated(write, before, spans)
    if (inList && originals.has(hit[1])) outputs.add(originals.get(hit[1]))
    previous = end
  }
  return outputs
}

const IMAGE_EXT = /\.(png|jpe?g|gif|webp)$/i
export function isImagePath(p) { return IMAGE_EXT.test(String(p ?? "")) }
// a "symbol" is a token that could not be an ordinary English word: PascalCase
// with an internal capital, snake_case, or camelCase.
const SYMBOL_RE = /\b([A-Z][a-z0-9]+[A-Z][A-Za-z0-9]*|[a-z][a-z0-9]*(?:_[a-z0-9]+)+|[a-z]+[A-Z][A-Za-z0-9]*)\b/g
const QUOTED_RE = /[`"']([^`"']{2,60})[`"']/g
const STOP_SYMBOLS = new Set(["README", "TODO", "JSON", "HTTP", "HTTPS", "API", "CLI", "URL"])

/**
 * Cheap, deterministic task analysis. No model call: the router must be able to
 * reason about intent before (and without) spending a token.
 */
export function readIntent(task) {
  const text = String(task ?? "")
  // the signals below are English; a Sorani request is read through its gloss,
  // and "change no files" as "do not change any files"
  const t = plainNegation(matchingCopy(text)).toLowerCase()
  // "delete the message “do not change any file”": quoted words are material,
  // not orders; file paths are names too ("docs/no-delete.md" asks for no
  // delete and no docs). Blanked, not cut, so that positions stay comparable.
  const own = t.replace(/"[^"\n]*"|“[^”\n]*”|‘[^’\n]*’/g, (q) => " ".repeat(q.length))
    .replace(/(^|[\s([{=])'[^'\n]*'(?=[\s.,;:!?)\]}]|$)/g, (m, pre) => pre + " ".repeat(m.length - pre.length))
    .replace(FILE_RE, (m) => " ".repeat(m.length))
    .replace(/(?<![:\w/.])(?:\.{0,2}\/)?[\p{L}\p{N}_.@-]+(?:\/[\p{L}\p{N}_.@-]+)+/gu, (m) => " ".repeat(m.length))
  const spans = negatedSpans(own)
  // "remember to write reports in Kurdish" is a note for later: what follows
  // the word is not to be done now
  for (const m of own.matchAll(/\bremember\s+(?:to|that|always)\b[^.!?]*/g)) {
    if (!/\b(?:do|did) you\s+$/.test(own.slice(0, m.index))) spans.push([m.index, m.index + m[0].length])
  }
  const intents = []
  for (const [intent, re] of SIGNALS) {
    // v120: a mutation/execution verb inside a negation ("do not implement")
    // is not a request to do it, nor is "do not use an online model" one to go
    // online. Other intents are unaffected — negating
    // "explain" does not make a task less of an inspection.
    const negatable = intent === INTENT.MODIFY || intent === INTENT.EXECUTE || intent === INTENT.RECOVER || intent === INTENT.RESEARCH || intent === INTENT.BROWSE
    if (negatable ? matchesUnnegated(re, own, spans) : re.test(own)) intents.push(intent)
  }
  // A GLOBAL prohibition is an instruction about the whole run, so it outranks
  // change-vocabulary that merely appears elsewhere in the text. An analysis
  // request about a change is full of the word "change" — that is a subject,
  // not an instruction, and it must not buy the mutation pipeline.
  const readOnlyRequest = READ_ONLY_REQUEST.test(own)
  // "Why does this error appear? Do not fix it": naming an error is not asking
  // for the repair the same request rules out
  // nor is it when the request says to leave the code as it is
  if (/\b(?:do not|don'?t|never|without)\s+(?:try to\s+)?(?:(?:fix|repair|solve|resolv)\w*|(?:chang|modify|edit|touch)\w*\s+(?:(?:the|my|any|this)\s+)*(?:code|project|files?|it|anything)\b(?!\s+(?:in|of|under|inside)\b))/.test(own) && !intents.includes(INTENT.MODIFY) && intents.includes(INTENT.RECOVER)) {
    intents.splice(intents.indexOf(INTENT.RECOVER), 1)
    if (!intents.includes(INTENT.INSPECT)) intents.push(INTENT.INSPECT)
  }
  // "If the build fails, tell me why" asks for the reason, not for the repair
  if (TELL_ME_WHY.test(own) && !intents.includes(INTENT.MODIFY) && intents.includes(INTENT.RECOVER)) {
    intents.splice(intents.indexOf(INTENT.RECOVER), 1)
    if (!intents.includes(INTENT.EXPLAIN)) intents.push(INTENT.EXPLAIN)
  }
  // "Why doesn't the login page work after the update?": why + not working,
  // with MODIFY only from a noun like "update", is diagnostic unless a later
  // clause asks for an action
  if (TELL_ME_WHY.test(own) && diagnosticQuestion(own) && intents.some((i) => i === INTENT.MODIFY || i === INTENT.RECOVER)) {
    for (const gone of [INTENT.MODIFY, INTENT.RECOVER]) {
      const i = intents.indexOf(gone)
      if (i >= 0) intents.splice(i, 1)
    }
    if (!intents.includes(INTENT.EXPLAIN)) intents.push(INTENT.EXPLAIN)
  }
  // "explain the error" asks what happened, not for a repair
  if (intents.includes(INTENT.RECOVER) && !intents.includes(INTENT.MODIFY) && /\bexplain(?:s|ing)?\b[^.!?]{0,30}\b(?:errors?|bugs?|exceptions?|issues?|problems?|warnings?|failures?)\b/.test(own)) {
    intents.splice(intents.indexOf(INTENT.RECOVER), 1)
    if (!intents.includes(INTENT.EXPLAIN)) intents.push(INTENT.EXPLAIN)
  }
  if (ACK.test(own)) {
    for (const gone of [INTENT.MODIFY, INTENT.RECOVER, INTENT.EXECUTE]) {
      const i = intents.indexOf(gone)
      if (i >= 0) intents.splice(i, 1)
    }
    if (!intents.includes(INTENT.INSPECT)) intents.push(INTENT.INSPECT)
  }
  if (readOnlyRequest) {
    for (const gone of [INTENT.MODIFY, INTENT.RECOVER, INTENT.EXECUTE]) {
      const i = intents.indexOf(gone)
      if (i >= 0) intents.splice(i, 1)
    }
    if (!intents.includes(INTENT.INSPECT)) intents.push(INTENT.INSPECT)
  }
  // "start full audit … pdf" is a request to begin the audit, not to launch a
  // process. "start" is an EXECUTE signal; without a process to run it must
  // not win the chain.
  if (repositoryAuditDeliverable(text) && intents.includes(INTENT.EXECUTE) && !/\b(?:run|execute|install|npm\b|yarn\b|pnpm\b|make\b|script|server)\b/.test(t)) {
    intents.splice(intents.indexOf(INTENT.EXECUTE), 1)
    if (!intents.includes(INTENT.INSPECT)) intents.push(INTENT.INSPECT)
  }

  const files = []
  let m
  FILE_RE.lastIndex = 0
  while ((m = FILE_RE.exec(text))) files.push(m[1])
  const symbols = []
  QUOTED_RE.lastIndex = 0
  while ((m = QUOTED_RE.exec(text))) symbols.push(m[1])
  SYMBOL_RE.lastIndex = 0
  while ((m = SYMBOL_RE.exec(text))) if (!STOP_SYMBOLS.has(m[1]) && !files.some((f) => f.includes(m[1]))) symbols.push(m[1])

  // primary intent: recovery beats modification beats discovery beats reading
  const order = [INTENT.RECOVER, INTENT.MODIFY, INTENT.DISCOVER, INTENT.RESEARCH, INTENT.BROWSE, INTENT.VERIFY, INTENT.EXECUTE, INTENT.EXPLAIN, INTENT.INSPECT, INTENT.REMEMBER]
  const primary = readOnlyRequest
    ? (intents.find((i) => i === INTENT.EXPLAIN || i === INTENT.DISCOVER) ?? INTENT.INSPECT)
    : (order.find((i) => intents.includes(i)) ?? INTENT.INSPECT)

  const words = t.split(/\s+/).filter(Boolean).length
  const complexity = intents.includes(INTENT.RECOVER) || (intents.includes(INTENT.MODIFY) && words > 12) ? "complex" : words <= 6 && files.length <= 1 ? "simple" : "moderate"

  return {
    task: text,
    intents: [...new Set([primary, ...intents])],
    primary,
    files: [...new Set(files)].slice(0, 8),
    symbols: [...new Set(symbols)].slice(0, 8),
    complexity,
    needsNetwork: intents.includes(INTENT.RESEARCH) || intents.includes(INTENT.BROWSE),
    mutating: intents.includes(INTENT.MODIFY) || intents.includes(INTENT.RECOVER),
  }
}
