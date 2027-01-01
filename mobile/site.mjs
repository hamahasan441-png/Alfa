/**
 * What a "make me a website" request asks for, the prompt for it, and a first
 * reading of the model's answer. Reads Sorani and English directly.
 * The Kotlin host checks everything again; nothing here is evidence.
 */
import { normalizeSorani } from "../sorani.js"

const NUMBERS = [["یەک", "one"], ["دوو", "two"], ["سێ", "three"], ["چوار", "four"], ["پێنج", "five"], ["شەش", "six"], ["حەوت", "seven"], ["هەشت", "eight"], ["نۆ", "nine"], ["دە", "ten"], ["یازدە", "eleven"], ["دوازدە", "twelve"]]
const VALUE = new Map(NUMBERS.flatMap((ws, i) => ws.map((w) => [w, i + 1])))
const MAX_ITEMS = 12
const SITE = /ماڵپەڕ|وێبسایت|وێب\s?سایت|لاپەڕە(?:یەکی|ی)\s+وێب|\bweb\s?(?:site|page)\b|\blanding page\b/iu
const NOT_ITEMS = /^(?:page|website|site|line|step|minute|hour|time|لاپەڕە|ماڵپەڕ|ڕۆژ|جار|کاتژمێر|خولەک)/iu
const digits = (s) => s.replace(/[٠-٩۰-۹]/g, (d) => String("٠١٢٣٤٥٦٧٨٩".indexOf(d) + 1 ? "٠١٢٣٤٥٦٧٨٩".indexOf(d) : "۰۱۲۳۴۵۶۷۸۹".indexOf(d)))
const quoted = (s) => /[«“"]([^»”"\n]{1,60})[»”"]/u.exec(s)?.[1]?.trim() ?? null

export const wantsSite = (text) => SITE.test(normalizeSorani(text))

/** "three sample books" → { count: 3, noun: "sample books" }, or null. */
export function askedItems(text) {
  const t = digits(normalizeSorani(text)).replace(/[«“"][^»”"\n]*[»”"]/gu, " ")
  const word = [...VALUE.keys()].sort((a, b) => b.length - a.length).join("|")
  for (const m of t.matchAll(new RegExp(`(?<![\\p{L}\\p{N}])(${word}|\\d{1,3})\\s+([\\p{L}\\u200c-]+(?:\\s+[\\p{L}\\u200c-]+)?)`, "giu"))) {
    const count = VALUE.get(m[1].toLowerCase()) ?? Number(m[1])
    // "یەک" and "one" are mostly articles
    if (!count || count === 1 || NOT_ITEMS.test(m[2])) continue
    return { count, noun: m[2].replace(/\s+(?:تێدا|لەگەڵ|بۆ|لە|بە|and|with|in|on|for|that)$/iu, "") }
  }
  return null
}

export function siteGoal(text) {
  const items = askedItems(text), t = normalizeSorani(text)
  return {
    type: "site",
    count: Math.min(MAX_ITEMS, items?.count ?? 3),
    countStated: Boolean(items), tooMany: (items?.count ?? 0) > MAX_ITEMS,
    noun: items?.noun ?? "",
    title: quoted(text) ?? "",
    preview: true, // the user always sees a page before it can leave the app
    zip: /\bzip\b|زیپ/iu.test(t) || /\bexport\b|هەناردە/iu.test(t),
  }
}

const system = (goal) => [
  "You write the text of a small shop website in Sorani Kurdish (ckb, Arabic script).",
  "Answer with ONE JSON object and nothing else:",
  '{"title":"<shop name>","intro":"<one sentence>","items":[{"title":"<name>","description":"<one or two sentences>"}]}',
  `"items" has exactly ${goal.count} entries. Every title is different. Plain text only: no HTML, no links, no Markdown.`,
  goal.title ? `"title" must contain exactly this name: ${goal.title}` : "",
].filter(Boolean).join("\n")

export function sitePrompt(goal) {
  return [{ role: "system", content: system(goal) }, { role: "user", content: goal.text }]
}

/** Second try: what was wrong with the first answer, in the same words the
 *  check used. The bad answer itself is shortened: it is not worth its tokens. */
export function repairPrompt(goal, answer, problems) {
  return [...sitePrompt(goal), { role: "assistant", content: answer.slice(0, 600) }, { role: "user", content: `That answer cannot be used:\n- ${problems.join("\n- ")}\nWrite the whole JSON object again, corrected.` }]
}

/** Another way of asking, for a model that repeats an unusable answer. */
export function linesPrompt(goal) {
  return [{ role: "system", content: `Write in Sorani Kurdish. First line: the shop's name${goal.title ? ` (${goal.title})` : ""}. Then exactly ${goal.count} lines, one for each ${goal.noun || "product"}, each like this:\nname | one sentence about it\nNo numbering, no other text.` }, { role: "user", content: goal.text }]
}

const clean = (s) => String(s ?? "").replace(/\s+/g, " ").trim()

export function readLines(text) {
  const ls = text.split("\n").map((l) => l.replace(/^\s*(?:[-*•]|[\d٠-٩]+[.)-])\s*/u, "").trim()).filter(Boolean)
  const items = ls.filter((l) => l.includes("|")).map((l) => { const [title, ...d] = l.split("|"); return { title: clean(title), description: clean(d.join("|")) } })
  return { title: clean(ls.find((l) => !l.includes("|"))), intro: "", items }
}

/** The document in the answer, and what is wrong with it. */
export function readSite(text, goal, { lines = false } = {}) {
  let doc
  // asked for lines, some models still answer with the object: that is as good
  if (lines && !/^\s*(?:```\w*\s*)?\{/.test(text)) doc = readLines(text)
  else {
    const a = text.indexOf("{"), b = text.lastIndexOf("}")
    try { doc = JSON.parse(text.slice(a, b + 1)) } catch { return { doc: null, problems: [a < 0 ? "there is no JSON object in it" : "the JSON is not complete or not valid"] } }
  }
  const problems = []
  const str = (v, name, max) => { if (typeof v !== "string" || !clean(v)) problems.push(`"${name}" is missing`); else if (clean(v).length > max) problems.push(`"${name}" is longer than ${max} characters`); return clean(v) }
  const out = { title: str(doc?.title, "title", 80), intro: typeof doc?.intro === "string" ? clean(doc.intro).slice(0, 300) : "", items: [] }
  const list = Array.isArray(doc?.items) ? doc.items : []
  if (list.length !== goal.count) problems.push(`"items" has ${list.length} entries, not ${goal.count}`)
  list.forEach((it, i) => out.items.push({ title: str(it?.title, `items[${i}].title`, 120), description: str(it?.description, `items[${i}].description`, 600) }))
  const seen = new Set(out.items.map((i) => normalizeSorani(i.title).toLowerCase()))
  if (list.length === goal.count && seen.size !== list.length) problems.push("two items have the same title")
  if (goal.title && !normalizeSorani(out.title).includes(normalizeSorani(goal.title))) problems.push(`"title" does not contain ${goal.title}`)
  if (!/[\u0600-\u06ff]/.test(out.title + out.items.map((i) => i.title + i.description).join(""))) problems.push("it is not written in Kurdish")
  return { doc: out, problems }
}
