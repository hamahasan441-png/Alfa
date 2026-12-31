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
    .replace(/\b(change|modify|edit|touch|write|delete|remove|run|install|send|export)\s+nothing\b/gi, "do not $1 anything")
    .replace(/\b(?:leave|keep)\s+((?:the|my|all|that|this|every)?\s*[^.,;!?]{0,60}?)\s+(?:unchanged|untouched|alone|as (?:it )?is|intact|as they are)\b/gi, "do not change $1")
    .replace(/\bexclude\b/gi, "do not include")
    .replace(/\bno\s+(?:code|file)\s+changes\b/gi, "do not change any file")
}

const clauseAfter = (g, i) => g.slice(i).split(/[,;.!?]|\b(?:but|then)\b|\band\s+(?=(?:do not|don'?t|only|please|show|write|tell|explain|create|fix|add|run|build|make)\b)/i)
const ANY = String.raw`(?:anything|any\s+(?:\w+\s+)?(?:files?|code|thing|changes?)|(?:the\s+)?files?\s+or\s+\w+)`
const OPEN_ENDED = /\b(?:else|other than|except|besides|outside|apart from|only in|unless|unrelated)\b/i

const RULES = [
  { id: "no_write", label: "change anything", verb: "change|modify|edit|touch|write|alter|implement|create|do", object: new RegExp(`^\\s*(?:to\\s+)?${ANY}\\b`, "i") },
  { id: "no_source_change", label: "change the existing project files", verb: "change|modify|edit|touch|alter|rewrite", object: /^\s*(?:the\s+|my\s+|this\s+|any\s+|existing\s+)*(?:code\s+project|project(?:'s)?\s+(?:source\s+)?(?:code|files?)|source\s+(?:code|files?)|code(?:base)?|files?\s+project|existing\s+files?|repository|repo|project)\b/i },
  { id: "no_run", label: "run any command", verb: "run|execute|use", object: /^\s*(?:(?:the\s+|any\s+|a\s+)?(?:terminal|shell|bash|command line)\b|anything|(?:any|the)\s+(?:\w+\s+)?(?:commands?|scripts?|code|programs?|tools?)|commands?|scripts?)\b/i },
  { id: "no_delete", label: "delete anything", verb: "delete|remove|erase", object: new RegExp(`^\\s*(?:${ANY}|(?:my|the|our|your)\\s+files)\\b`, "i") },
  { id: "offline", label: "use the internet", verb: "search|browse|use|access|connect(?:\\s+to)?|go|touch|create|build|need", object: /^\s*(?:(?:to|in|on)\s+)?(?:the\s+|any\s+)?(?:internet|network|web\b|online\b(?!\s+(?:model|service)))/i },
  { id: "no_export", label: "export or send files out", verb: "export|send|upload|share|zip|archive", object: /^(?!\s*(?:an?\s+)?(?:emails?|messages?|notifications?|requests?|headers?)\b)/i },
  { id: "no_content_read", label: "read file contents", verb: "read|open", object: /^\s*(?:the\s+|any\s+|their\s+)*(?:(?:file'?s?\s+)?contents?)\b/i },
]
/** id → "must not <label>", for the intent card. */
export const LIMIT_LABELS = Object.freeze({ ...Object.fromEntries(RULES.map((r) => [r.id, r.label])), wait_approval: "start before you approve" })
const OFFLINE = /\b(?:stay|work|remain|keep|be|do (?:it|this|that)|build|run)\s+(?:in\s+(?:mode\s+)?)?(?:fully\s+|completely\s+)?offline\b|^\s*offline\s*,|\bwithout\s+(?:the\s+|any\s+|\w+\s+)?(?:internet|network)\b/i
const WAIT = /\bwait for (?:my|the user'?s?) (?:approval|permission|ok|go-ahead)\b|\b(?:do not|don'?t|never)\s+(?:start|begin|implement|execute|apply|do)\b[^.!?]{0,60}\b(?:until|before|unless)\b[^.!?]{0,40}\b(?:approv|confirm|agree|say (?:so|yes|go)|permission|tell you|ok\b)|\b(?:ask|check with) me (?:first|before)\b|\bbefore\b[^.!?]{0,60}\bask me\b/i
const UNTIL = /\buntil i (?:say|tell|approve|confirm|agree)\b/i
const SPECIFIC = /\b(?:publish|push|deploy|commit|delete|remove|send|export|upload|merge|release)\b/i
const PLAN_ONLY = /\bonly\s+(?:make\s+(?:a\s+)?|write\s+(?:a\s+)?)?plan\b|\bplan only\b/i
const CREATES = /\b(?:create|write|build|generate|export|add|make|save|produce|draft)\b/i

/** Does the request, outside its negated clauses, ask for something new on disk? */
function asksForNewFile(glosses) {
  return glosses.some((g) => CREATES.test(g.replace(new RegExp(`\\b${NEG}\\b[^.,;!?]*`, "gi"), " ")))
}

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
  for (const { source, gloss: raw } of rows) {
    const g = raw.replace(/`[^`]*`|"[^"]*"|“[^”]*”/g, " _ ")
    for (const m of g.matchAll(new RegExp(`\\b${NEG}\\s+(?:to\\s+)?(?:(?:please|even|ever|start|try to)\\s+)?`, "gi"))) {
      const clause = clauseAfter(g, m.index + m[0].length)[0]
      if (OPEN_ENDED.test(clause)) continue
      for (const r of RULES) {
        // "nothing until I say so" is a wait, not a ban
        if ((r.id === "no_write" || r.id === "no_run") && UNTIL.test(g)) continue
        // "do not change or delete anything": every verb shares the object
        const v = new RegExp(`^((?:\\w+(?:\\s*,\\s*|\\s+(?:or|and)\\s+))*)(${r.verb})(?:ing)?\\b((?:\\s+(?:or|and)\\s+\\w+)*)([\\s\\S]*)$`, "i").exec(clause.replace(/\b(\w+?)(?:ing)\b/i, (w, s) => (/^(?:chang|writ|creat|us|delet|remov)$/i.test(s) ? `${s}e` : /^runn$/i.test(s) ? "run" : /^(?:modify|edit|touch|alter|implement|execut|export|send|upload|shar|zipp|read|open|install)$/i.test(s) ? s : w)))
        if (v && r.object.test(v[4])) add(r.id, r.label, source)
      }
    }
    if (OFFLINE.test(g)) add("offline", "use the internet", source)
    if (!approved && (WAIT.test(g) || PLAN_ONLY.test(g) || (UNTIL.test(g) && !SPECIFIC.test(g)))) add("wait_approval", "start before you approve", source)
  }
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
      else if (l.id === "no_delete") broken = cmd != null ? hit(DELETE_CMD) : name === "apply_patch" && /^\*\*\* Delete File:|^\+\+\+ \/dev\/null/m.test(String(args?.patch ?? args?.diff ?? ""))
      else if (l.id === "offline") broken = cmd != null ? segs.some((s) => NET_CMD.test(s) && !s.split(/\s+/).some((w) => LOCAL_URL.test(w.replace(/^['"]|['"]$/g, "")))) : ["web_search", "github"].includes(name) || (["fetch_url", "browser"].includes(name) && Boolean(args?.url) && !LOCAL_URL.test(String(args.url)))
      else if (l.id === "no_export") broken = cmd != null ? hit(EXPORT_CMD) : WRITERS.has(name) && pathsOf(name, args).some((p) => /\.(?:zip|tar|t?gz|7z)$/i.test(p))
      else if (l.id === "no_content_read") broken = cmd != null ? hit(READ_CMD) : ["read_file", "read_image", "grep_files", "semantic_search"].includes(name)
      if (broken) return l
    }
    return null
  } catch { return null }
}
