/**
 * forge — reading Sorani Kurdish (A05, zero dependencies, no model call)
 *
 * WHY: every rule that decides how forge treats a request — is it a question
 * or a change, how big is it, what does it forbid — is an English pattern.
 * A Sorani request matched none of them: "delete all the old files" looked
 * harmless, "do not change README.md" protected nothing, and the same task got
 * a shallower plan than its English twin.
 *
 * WHAT: matchingCopy(text) renders the request as a rough English gloss for
 * those rules to read. It is ONLY for matching:
 *   - the original is never altered, shown to the model as-is, and quoted when
 *     a rule reports what it found (glossSentences keeps the pairs)
 *   - quoted text, file names, code and numbers pass through untouched
 *   - text without Arabic-script letters is returned unchanged, so English
 *     requests behave exactly as before
 *   - a word it does not know stays as it is: it matches nothing, and a rule
 *     that matches nothing grants nothing
 *
 * HOW: Sorani marks a command on the verb itself, which is what makes this
 * reliable without a model: بگۆڕە "change", مەگۆڕە "do not change", نەگۆڕیت
 * "(that you) not change". The verb ends its clause, so a sentence is cut after
 * each finite verb and each clause is rendered verb-first.
 *
 * Spelling varies a lot (Arabic ي/ك, ه for ە, missing ێ ۆ ڕ ڵ marks, ZWNJ or
 * none), so words are compared folded. The lexicon covers how people ask for
 * work on files and projects; it is not a translator.
 */

const ARABIC = /[\u0600-\u06FF\u0750-\u077F\uFB50-\uFDFF\uFE70-\uFEFF]/
const KURDISH_ONLY = /[ێۆڕڵەڤ]/
export const hasArabicScript = (s) => ARABIC.test(String(s ?? ""))

/** Canonical Sorani spelling. For comparing and searching, never for writing back. */
export function normalizeSorani(s) {
  return String(s ?? "").normalize("NFKC")
    .replace(/[\u064B-\u065F\u0670\u0640\u200E\u200F\u2066-\u2069]/g, "") // vowel marks, tatweel, direction marks
    .replace(/[يى]/g, "ی").replace(/ك/g, "ک").replace(/ة/g, "ە")
    .replace(/[هھ]\u200C/g, "ە").replace(/ھ/g, "ه")
    .replace(/ه(?![\u0621-\u06FF])/g, "ە") // a final ه is the vowel ە typed on an Arabic keyboard
    .replace(/\u200C/g, "\u200C")
    .replace(/[٠-٩]/g, (d) => String(d.charCodeAt(0) - 0x660)).replace(/[۰-۹]/g, (d) => String(d.charCodeAt(0) - 0x6F0))
}

/** normalizeSorani + the letters people leave unmarked. */
export function foldSorani(s) {
  return normalizeSorani(s).replace(/\u200C/g, "").replace(/ڕ/g, "ر").replace(/ڵ/g, "ل").replace(/ێ/g, "ی").replace(/ۆ/g, "و").replace(/وو+/g, "و").replace(/یی+/g, "ی").replace(/ح/g, "ه")
}

/** { lang: "ckb" | "arabic-script" | "en" | "other", confident } */
export function detectRequestLanguage(text) {
  const t = String(text ?? "").replace(/`[^`]*`|«[^»]*»|“[^”]*”|"[^"]*"/g, " ")
  const ar = (t.match(/[\u0621-\u06FF]/g) ?? []).length
  if (!ar) return { lang: /[A-Za-z]/.test(t) ? "en" : "other", confident: false }
  const known = words(t).filter((w) => ARABIC.test(w) && readWord(foldSorani(w))).length
  const total = words(t).filter((w) => ARABIC.test(w)).length || 1
  if (KURDISH_ONLY.test(normalizeSorani(t)) || known / total >= 0.5) return { lang: "ckb", confident: known / total >= 0.5 }
  return { lang: "arabic-script", confident: false }
}

// ---- the lexicon ---------------------------------------------------------------

// Built on first use: `forge version` and every English-only run load this file
// and never look a word up.
const once = (make) => { let v = null; return () => (v ??= make()) }
const lazyMap = (entries) => { const at = once(() => new Map(entries())); return { has: (k) => at().has(k), get: (k) => at().get(k) } }
const exact = (rows) => lazyMap(() => rows.flatMap(([en, ku]) => ku.split(" ").map((w) => [normalizeSorani(w), en])))
const table = (rows) => lazyMap(() => rows.flatMap(([en, ku]) => ku.split(" ").map((w) => [foldSorani(w.replace(/_/g, "")), en])))

// whole words: grammar, questions, answers
const WORD_ROWS = [
  ["and", "و"], ["or", "یان یا"], ["never", "هەرگیز"], ["but", "بەڵام بەس"], ["if", "ئەگەر"], ["then", "پاشان دواتر ئینجا"], ["in", "لە"], ["for", "بۆ"], ["to", "بە"], ["with", "لەگەڵ"],
  ["this", "ئەم ئەمە"], ["in this", "لەم"], ["with this", "بەم"], ["that", "ئەو ئەوە"], ["it", "ئەوەی"], ["all", "هەموو گشت سەرجەم هەمووی هەموویان"], ["every", "هەر"], ["any", "هیچ"], ["other", "تر دیکە دیکەی"], ["only", "تەنها تەنیا"],
  ["without", "بەبێ بێ"], ["until", "تا هەتا تاوەکو تاکو"], ["before", "پێش"], ["after", "دوای"], ["now", "ئێستا"], ["always", "هەمیشە"], ["for now", "جارێ"], ["yet", "هێشتا"], ["enough", "بەسە"], ["let", "با"], ["defined", "پێناسە"], ["either", "هیچیان"], ["from now on", "لەمەودوا لەمەودواوە"],
  ["how", "چۆن"], ["what", "چی چییە چیە"], ["why", "بۆچی"], ["where", "کوێ کوێیە کوێدا کوێدایە"], ["when", "کەی"], ["who", "کێ"], ["which", "کام کامە"], ["how many", "چەند"], ["is it", "ئایا"],
  ["please", "تکایە"], ["yes", "بەڵێ ئا"], ["no", "نا نەخێر"], ["ok", "باشە"], ["must", "دەبێت دەبێ ئەبێت ئەبێ پێویستە"], ["must not", "نابێت نابێ"],
  ["i want to", "دەمەوێت دەمەوێ ئەمەوێت ئەمەوێ"], ["do not want", "نەمەوێت نەمەوێ"], ["understand", "تێبگەم تێبگە تێبگەیت تێبگەن"], ["can you", "دەتوانیت دەتوانی ئەتوانیت ئەتوانی"], ["me", "پێم بۆم"], ["last", "دوایین کۆتایی کۆتاییت"], ["same", "هەمان"], ["already", "پێشتر"],
  ["first", "سەرەتا یەکەم یەکەمجار"], ["quickly", "زوو خێرا"], ["here", "ئێرە"], ["out", "دەرەوە"], ["offline", "ئۆفلاین ئۆفلاینی"], ["online", "ئۆنلاین سەرهێڵ"], ["local", "ناوخۆیی لۆکاڵ لۆکاڵی خۆماڵی خۆجێیی خۆجێی"], ["cloud", "کلاود هەوری هەور"],
  ["review", "پێداچوونەوە"], ["project's", "هی"], ["is not", "نییە نیە"], ["is", "ە یە هەیە هەن"], ["two", "دوو"], ["three", "سێ"], ["one of them", "یەکێکیان"], ["one", "یەک"], ["very", "زۆر"], ["as is", "وەک"],
  ["not permitted", "نادەم نادەین"], ["given", "داوم داوتە داومە"], ["failed", "شکستخواردو شکستخواردوو شکستخواردووەکان شکستخواردووەکانی"], ["used", "بەکارهاتوو بەکارهاتووە بەکارهاتووەکان بەکارهاتووەکانی بەکاردێت"],
  ["approved", "پەسەندم"], ["my approval", "پەسەندکردنم پەسەندکردنی"], ["wait for", "چاوەڕێی چاوەڕوانی چاوەڕێ"], ["remember", "لەبیرت لەبیربێت لەبیر"], ["not working", "کارناکات کارناکا"], ["is not", "نەبوو نەبێت"], ["be", "بێت ببێت"], ["", "بوو دەکات دەکا دەکەیت دەکەن دەبین دەبێت"], ["found", "دۆزراوەتەوە"],
  ["i mean", "مەبەستم مەبەست مەبەستی"], ["you", "تۆ"], ["i", "من"], ["terminal", "تیرمیناڵ تێرمیناڵ"], ["contact", "پەیوەندی"], ["difference", "جیاوازی"], ["between", "نێوان"], ["data", "زانیاری زانیارییەکان زانیارییەکانم"], ["now", "ئیتر"], ["unused", "بەکارنایەن بەکارنایەت"], ["slow", "هێواش هێواشە خاو خاوە"], ["registration", "تۆمارکردن تۆمارکردنی تۆمارکردندا"], ["your", "خۆت"],
  ["thanks", "سوپاس دەستخۆش شوکران"], ["maybe", "ڕەنگە لەوانەیە"], ["that", "کە"], ["on", "لەسەر"], ["in it", "تێدا تێیدا"], ["what", "چ"], ["my own", "خۆم"], ["again", "دووبارە"], ["load", "بار"], ["where", "کوێ لەکوێ"], ["total", "کۆی"],
  ["selected", "هەڵمبژاردووە هەڵمبژارد هەڵبژێردراو"], ["saved", "هەڵتگرتووە هەڵگیراو"], ["done", "کراوە کراون"], ["paused", "ڕاگیرا"], ["written", "نووسراوە نووسرابێت"], ["about", "سەبارەت"], ["can be", "دەکرێت دەکرێ"], ["exported", "هەناردەکراو"], ["is about to", "خەریکە"],
  ["ask you to", "داوای"], ["even", "تەنانەت"], ["cannot", "ناتوانیت ناتوانم"],
  // verb nouns
  ["implementation", "جێبەجێکردن جێبەجێکردنی"], ["repair", "چاککردن چاککردنی"], ["creation", "دروستکردن دروستکردنی"], ["deletion", "سڕینەوە سڕینەوەی"], ["installation", "دامەزراندن"], ["export", "هەناردەکردن هەناردەکردنی"], ["change", "گۆڕین گۆڕینی"], ["download", "دابەزاندن"], ["search", "گەڕان"], ["writing", "نووسین نووسینی"], ["reading", "خوێندنەوە خوێندنەوەی"], ["deploy", "بڵاوکردنەوە"], ["startup", "دەستپێکردن"], ["access", "دەستگەیشتن دەستگەیشتنی دەستگەیشتنت"],
]
const WORDS = table(WORD_ROWS)
const EXACT = exact(WORD_ROWS)

// several words that mean one thing; matched on the exact spelling, whole words
const phrases = once(() => [
  ["بار نەبوو", "fails to load"], ["بار نابێت", "fails to load"], ["کار ناکات", "does not work"], ["کار ناکا", "does not work"], ["کار دەکات", "work"], ["کار دەکا", "work"],
  ["وەک خۆی", "as it is"], ["تا ئێستا", "so far"], ["هەتا ئێستا", "so far"], ["یان نا", "or not"], ["بۆ دەرەوە", "out"], ["لەبیرت بێت", "remember"], ["لەبیرت بێ", "remember"], ["بێ ئەوەی", "without"], ["بەبێ ئەوەی", "without"],
  ["پێ بدەم", "granted"], ["جگە لە", "except"], ["بێجگە لە", "except"], ["هیچی تر", "anything else"], ["هیچی دیکە", "anything else"], ["هیچ شتێکی تر", "anything else"], ["هیچ شتێک", "anything"], ["هیچ شت", "anything"],
  ["لەسەر هێڵ", "online"], ["وشەی نهێنی", "password"], ["وشەی تێپەڕ", "password"], ["پرسم پێ بکە", "ask me"], ["پرسیارم لێ بکە", "ask me"], ["تا خۆم دەڵێم", "until i say so"], ["تا پێت دەڵێم", "until i tell you"], ["هەتا پێت دەڵێم", "until i tell you"],
  ["پێویست ناکات", "no need to"], ["پێویست ناکا", "no need to"], ["لە ناوخۆدا", "locally"], ["شکست دەهێنێت", "fails"], ["شکست دەهێنن", "fail"], ["شکستی هێنا", "failed"], ["شکستیان هێنا", "failed"], ["مانایەک دێت", "mean"], ["تەنها پلان", "plan only"], ["چارەسەر کرد", "fixed"], ["چاک کرد", "fixed"], ["گۆڕانکاری کۆتایی", "last change"], ["هۆکارەکەی چییە", "what is the cause"], ["پێش ئەوەی", "before"], ["دوای ئەوەی", "after"], ["دەستکارییەکانی خۆم", "my own edits"], ["داتای بەکارهێنەر", "user data"], ["بە تەواوەتی", "completely"],
].map(([ku, en]) => [ku.split(" ").map(foldSorani), en]).sort((a, b) => b[0].length - a[0].length))

// nouns and adjectives: matched with any of their endings
const NOUNS = table([
  ["file", "فایل پەڕگە پەڕگانە"], ["folder", "بوخچە فۆڵدەر"], ["repository", "ڕیپۆ ڕیپۆزیتۆری کۆگا"], ["project", "پڕۆژە"], ["code", "کۆد"], ["report", "ڕاپۆرت"], ["test", "تاقیکردنەوە تێست"],
  ["error", "هەڵە ئێرۆر"], ["bug", "بەگ"], ["problem", "کێشە گرفت"], ["solution", "چارەسەر"], ["plan", "پلان"], ["website", "ماڵپەڕ وێبسایت سایت"], ["page", "لاپەڕە پەیج تاکلاپەڕە"], ["image", "وێنە"], ["model", "مۆدێل"],
  ["permission", "مۆڵەت"], ["task", "ئەرک"], ["change", "گۆڕانکاری دەستکاری"], ["approval", "پەسەند"], ["database", "داتابەیس بنکەدراوە بنکەیدراوە"], ["data", "داتا"], ["server", "سێرڤەر ڕاژە"], ["app", "ئەپ بەرنامە ئەپلیکەیشن"],
  ["phone", "مۆبایل تەلەفۆن"], ["device", "ئامێر"], ["computer", "کۆمپیوتەر کۆمپیتەر"], ["laptop", "لاپتۆپ"], ["original", "ئەسڵی"], ["Android", "ئەندرۆید"], ["script", "سکریپت"], ["style", "ڕووکار"], ["game", "یاری"], ["internet", "ئینتەرنێت"], ["version", "وەشان ڤێرژن"], ["button", "دوگمە"], ["color", "ڕەنگ"], ["heading", "سەردێڕ"], ["security", "ئاسایش پاراستن سکیوریتی"],
  ["performance", "خێرایی"], ["password", "پاسوۆرد"], ["user", "بەکارهێنەر"], ["login", "چوونەژوورەوە لۆگین"], ["command", "فەرمان فرمان"], ["contents", "ناوەڕۆک"], ["name", "ناو"], ["log", "تۆمار لۆگ"],
  ["article", "وتار"], ["message", "نامە پەیام"], ["book", "کتێب"], ["bookshop", "کتێبفرۆشی"], ["library", "کتێبخانە"], ["summary", "پوختە کورتە"], ["tool", "ئامراز"], ["memory", "یادگە بیرگە میمۆری"], ["document", "بەڵگە بەڵگەنامە"],
  ["linter", "لینتەر"], ["formatter", "فۆرماتەر"], ["package", "پاکێج"], ["dependency", "دیپێندێنسی پشتبەستن"], ["branch", "لق"], ["language", "زمان"], ["function", "فەنکشن"], ["system", "سیستەم"], ["part", "بەش"], ["reason", "هۆکار"], ["result", "ئەنجام"],
  ["preview", "پێشبینین"], ["draft", "ڕەشنووس"], ["preference", "هەڵبژاردە پەسەندکراو"], ["price", "نرخ"], ["total", "کۆ"], ["line", "هێڵ دێڕ"], ["word", "وشە"], ["caption", "ناونیشان"], ["sample", "نموونە نموونەیی"], ["skill", "سکیل"],
  ["Kurdish", "کوردی"], ["Sorani", "سۆرانی"], ["English", "ئینگلیزی"], ["Arabic", "عەرەبی"], ["static", "ستاتیک"], ["old", "کۆن"], ["new", "نوێ تازە"], ["main", "سەرەکی"], ["current", "ئێستا"], ["broken", "شکاو تێکچوو"],
  ["better", "باشتر"], ["faster", "خێراتر"], ["smarter", "زیرەکتر"], ["simpler", "سادەتر"], ["private", "تایبەت"], ["external", "دەرەکی دەرەوەی"], ["hosted", "میوانداریکراو"], ["full", "تەواو"], ["something", "شت"], ["architecture", "تەلارسازی ئەرشیتێکچەر"], ["production", "پرۆداکشن"],
  ["form", "فۆرم"], ["screen", "سکرین شاشە"], ["service", "خزمەتگوزاری"], ["feature", "تایبەتمەندی"], ["comment", "کۆمێنت سەرنج"], ["key", "کلیل"], ["secret", "نهێنی"], ["idea", "بیرۆکە"], ["question", "پرسیار"], ["answer", "وەڵام"],
  ["work", "کار"], ["page", "پەڕە پەڕەی لاپەڕە"], ["logout", "چوونەدەرەوە"], ["network", "تۆڕ"], ["build", "بنیاتنان بونیاتنان"], ["way", "ڕێگا ڕێگە"], ["place", "شوێن"], ["row", "ڕیز"], ["header", "هێدەر"], ["menu", "مێنیو"], ["list", "لیست پێڕست"], ["migration", "مایگرەیشن کۆچ"], ["commit", "کۆمیت"], ["field", "خانە"], ["green", "سەوز"], ["red", "سوور"], ["blue", "شین"], ["black", "ڕەش"], ["white", "سپی"], ["yellow", "زەرد"], ["fast", "خێرا"], ["small", "بچووک"], ["big", "گەورە"], ["mode", "دۆخ"], ["several", "چەند"], ["restaurant", "چێشتخانە"], ["words", "قسە"], ["addition", "کۆکردنەوە"], ["schema", "سکیما"],
])

// light verbs: what comes before کردن / دان / خستن decides the meaning
const LIGHT = table([
  ["create", "دروست"], ["prepare", "ئامادە"], ["reset", "ڕێسێت ریسێت"], ["fix", "چاک چارەسەر"], ["add", "زیاد"], ["execute", "جێبەجێ"], ["run", "ڕەن کارپێ ئیشپێ"], ["export", "هەناردە هەناردەی ئێکسپۆرت"], ["check", "پشکنین"], ["import", "ئیمپۆرت هاوردە"], ["clean up", "پاک خاوێن"],
  ["modify", "دەستکاری"], ["commit", "کۆمیت"], ["push", "پوش"], ["publish", "بڵاو"], ["deploy", "دیپلۆی"], ["update", "نوێ ئەپدەیت"], ["test", "تاقی"], ["explain", "ڕوون"], ["summarize", "کورت پوخت"], ["show", "پیشان نیشان"],
  ["allow", "مۆڵەت ڕێگە"], ["approve", "پەسەند"], ["refactor", "ڕێک ڕیفاکتۆر"], ["compare", "بەراورد"], ["analyze", "شیکاری شی"], ["look at", "سەیر تەماشا"], ["convert", "گۆڕان"], ["split", "دابەش"], ["copy", "کۆپی"], ["merge", "یەکخستن تێکەڵ مێرج"], ["build", "بنیات بونیات بیڵد"], ["start", "دەستپێ"], ["continue", "بەردەوام"],
  ["improve", "باشتر خێراتر زیرەکتر سادەتر جوانتر"], ["select", "دیاری"], ["save", "سەیڤ پاشەکەوت"], ["rename", "ناوگۆڕ"], ["close", "دا"], ["finish", "تەواو"], ["count", "ژمار"], ["zip", "zip"], ["use", "بەکار"], ["answer", "وەڵام"], ["call", "بانگ"],
])

// simple verbs: [english, preverb, present stems, needs the -ەوە ending]
const VERBS = [
  ["write", "", "نووس", null], ["read", "", "خوێن", null], ["delete", "", "سڕ", null], ["change", "", "گۆڕ", null], ["undo", "", "گەڕێن گێڕ", true], ["search", "", "گەڕ گەڕێ", false],
  ["check", "", "پشکن", null], ["tell", "", "ڵێ", false], ["send", "", "نێر", null], ["put", "دا", "نێ", null], ["remove", "لا", "بە بەر بر", null], ["save", "هەڵ", "گر", null], ["pause", "ڕا", "گر", null], ["stop", "ڕا", "وەستێن وەست", null],
  ["cancel", "هەڵ", "وەشێن وەشێنەر", null], ["stop", "", "وەستێن وەست", null], ["preserve", "", "پارێز", null], ["keep", "", "هێڵ", null], ["download", "دا", "بەزێن", null], ["install", "دا", "مەزرێن", null], ["use", "بەکار", "هێن", null],
  ["translate", "وەر", "گێڕ", null], ["count", "", "ژمێر", null], ["move", "", "گواز گوێز", null], ["check", "", "زان", false], ["include", "", "خە خەر", null], ["compile", "", "پێچ", null], ["connect", "", "بەست", null], ["choose", "هەڵ", "بژێر", null],
  ["stay", "", "مێن", null], ["make", "", "ساز", null], ["find", "", "دۆز", true], ["give", "", "دە دەر", null], ["do", "", "کە کا کر کەر", null],
].map(([en, pre, stems, re]) => ({ en, pre: foldSorani(pre), stems: stems.split(" ").map(foldSorani).sort((a, b) => b.length - a.length), re }))

const AGAIN = "(?:ەوە|رەوە|ەرەوە|وە|نەوە|تەوە|ێرەوە|یرەوە)"
const PERSON = "(?:دریت|دری|درین|ە|ەن|ن|یت|ی|م|ین|ات|ێت|یتن|رێت|ریت|رێ|ری|رێن|رین|ت|ێن)?"
const finite = once(() => VERBS.flatMap((v) => v.stems.map((st) => ({
  v, re: new RegExp(`^${v.pre}${v.pre ? "(یان|ی)?" : "()"}(ب|مە|نە${v.pre ? "|" : ""})(یان|مان|تان|ی|م|ت)?${st}${PERSON}(${AGAIN})?$`.replace(/ێ/g, "ی").replace(/ڕ/g, "ر")),
}))))
const NOUN_END = "(?:یەکانی|یەکانت|یەکان|یەکەی|یەکە|ەکانی|ەکانم|ەکانت|ەکان|ەکەی|ەکەم|ەکەت|ەکە|کانی|کان|کەی|کەم|کەت|کە|یەکی|یەک|ەک|ەکی|یکی|یک|انی|انە|ان|یان|یە|ی|م|ت|مان|تان|ە|دا|ەوە|انەی|ن|ەکەدا|ەکەدایە|یەدا|ەدا){0,3}"
const NOUN_RE = new RegExp(`^${NOUN_END}$`)

/** A finite command form: { en, neg, again } or null. `w` is folded. */
function readVerb(w) {
  for (const { v, re } of finite()) {
    const m = re.exec(w)
    if (!m) continue
    const mood = m[2], again = Boolean(m[4])
    // the object written into the verb: مەیسڕەوە "do not delete it"
    const it = m[1] || m[3], obj = it === "یان" ? "them" : it === "ی" ? "it" : null
    // "دابەزێنە": with a preverb the ب may be dropped, but only in the imperative
    if (mood === "" && !/(?:ە|ی)$/.test(w)) continue
    if (v.re === true && !again) continue
    if (v.re === false && again) continue
    return { en: v.en, obj, neg: mood === "مە" || mood === "نە", first: mood === "نە" && /م$/.test(w), again, third: /(?:ات|یت|ی)$/.test(w) && mood !== "مە" && /(?:بکات|بکا)$/.test(w) }
  }
  return null
}

/** English for a word, or null. The exact spelling first (کۆی "total" and کوێ
 *  "where" fold alike), then folded; the longest known noun wins. */
function readWord(w, raw = null) {
  if (raw != null && EXACT.has(raw)) return EXACT.get(raw)
  if (WORDS.has(w)) return WORDS.get(w)
  if (NOUNS.has(w)) return NOUNS.get(w)
  // "کۆمیت" (commit) must not read as کۆ "total" + endings
  if (LIGHT.has(w)) return LIGHT.get(w)
  for (let n = w.length - 1; n >= 2; n--) {
    const stem = w.slice(0, n)
    if (NOUNS.has(stem) && NOUN_RE.test(w.slice(n))) return (/^ی?ەک(?!ی?$)/.test(w.slice(n)) ? "the " : "") + NOUNS.get(stem) + (/کان/.test(w.slice(n)) ? "s" : "")
  }
  // "لەکۆدەکەدا", "بەکوردی": a preposition written onto its noun
  for (const p of ["لە", "بە"]) if (w.startsWith(p) && w.length > 4) { const r = readNoun(w.slice(2)); if (r) return `in ${r}` }
  return LIGHT.get(w) ?? null
}
const readNoun = (w) => { for (let n = w.length; n >= 3; n--) if (NOUNS.has(w.slice(0, n)) && NOUN_RE.test(w.slice(n))) return NOUNS.get(w.slice(0, n)); return null }

// ---- the gloss -------------------------------------------------------------------

const TOKEN = /[\u0620-\u06FF\u200C][\u0620-\u06FF\u200C\w-]*\.(?:txt|md|html?|css|m?js|json|csv|pdf|docx?|xlsx?|png|jpe?g|zip|py|xml|ya?ml)\b|`[^`]*`|«[^»]*»|“[^”]*”|"[^"\n]*"|'[^'\n]*'|‘[^’]*’|https?:\/\/\S+|[A-Za-z0-9_#@~$][A-Za-z0-9_#@~$+-]*(?:[./\\:][A-Za-z0-9_#@~$+-]+)*|[\u0620-\u06FF\u200C]+|[،,;؛:()]|\S/g
const words = (s) => normalizeSorani(s).match(TOKEN) ?? []
const isWord = (t) => /^[\u0620-\u06FF]/.test(t) && !/\.\w/.test(t) && !/^[،؛؟۔]$/.test(t)

/** "also" is a suffix (ئینتەرنێتیش "the internet too"); without it the word is known. */
function withoutAlso(t) {
  if (!isWord(t)) return t
  const known = (w) => { const f = foldSorani(w); return readWord(f, w) != null || readVerb(f) != null }
  if (known(t)) return t
  const strip = (w) => /ش$/.test(w) && !known(w) ? [w.replace(/[یێ]ش$/, ""), w.slice(0, -1)].find((x) => x.length > 1 && x !== w && known(x)) ?? null : null
  const direct = strip(t)
  if (direct) return direct
  // "پوشیشی مەکە": the also-suffix followed by an object clitic (ـیشی، ـیشیان)
  const m = /^(.*[یێ]?ش)(یان|ی|مان|تان|م|ت)$/.exec(t)
  if (m) { const base = strip(m[1]) ?? (known(m[1]) ? m[1] : null); if (base) return base + m[2] }
  return t
}

/** Known phrases become one already-English token: { en }. */
function joinPhrases(toks) {
  const folded = toks.map((t) => (isWord(t) ? foldSorani(t) : null)), out = []
  for (let i = 0; i < toks.length; i++) {
    const p = folded[i] && phrases().find(([ku]) => ku.every((w, k) => folded[i + k] === w))
    if (!p) { out.push(toks[i]); continue }
    // these open a clause; the rules for that read the word itself
    if (p[1] === "without") out.push("بەبێ"); else out.push({ en: p[1] })
    i += p[0].length - 1
  }
  return out
}
const lastFold = (cur) => { const t = cur[cur.length - 1]; return typeof t === "string" ? foldSorani(t) : "" }

/** One clause: its tokens and the verb that closes it → English, verb first. */
function renderClause(tokens, verb) {
  let en = verb?.en ?? null, neg = Boolean(verb?.neg), obj = verb?.obj ?? null
  const toks = tokens.map((t) => (typeof t === "object" ? { raw: t.en, f: null } : { raw: t, f: isWord(t) ? foldSorani(t) : null }))
  const some = (re) => tokens.some((t) => typeof t === "string" && re.test(t))
  const last = () => { for (let i = toks.length - 1; i >= 0; i--) if (toks[i].f) return i; return -1 }
  const drop = (i) => toks.splice(i, 1)
  const has = (re) => toks.some((t) => t.f && re.test(t.f))
  if (verb) {
    const i = last(), f = i >= 0 ? toks[i].f : ""
    // the word before a light verb: "دروست بکە", and with an object clitic
    // ("ڕوونی بکەرەوە", "پوشیان مەکە")
    // Folding دەستکارییان collapses the adjacent ی letters. Keep the
    // stem's final ی when the longer stem is in the verb dictionary.
    const bare = LIGHT.get(f) ?? LIGHT.get(f.replace(/(?<=ی)ان$/, "")) ?? LIGHT.get(f.replace(/(?:یش|ش)(?:یان|ی|م|ت)$/, "")) ?? LIGHT.get(f.replace(/(?:یان|ی|م|ت)$/, ""))
    if (bare && !LIGHT.has(f) && !obj) obj = /یان$/.test(f) ? "them" : /ی$/.test(f) ? "it" : null
    // "دەستکاریی هیچ فایلێک مەکە", "گۆڕانکاری لە کۆدەکەدا مەکە": the noun half
    // of "to change" comes first and what is changed stands in between
    const changing = toks.findIndex((t) => /^(?:دەستکاری|گورانکاری)$/.test(t.f ?? ""))
    if (en === "do") {
      // "in a new folder, open it" (لە بوخچەیەکی نوێ بکەرەوە) is not "update"
      const adjective = f === "نوی" && /(?:یکی|یەکی|ەکی)$/.test(toks[i - 1]?.f ?? "")
      if (/^(?:پی|پیی|پیم)$/.test(f) && i > 0 && /^(?:دەست|کار|ئیش)$/.test(toks[i - 1].f ?? "")) { en = toks[i - 1].f === "دەست" ? "start" : "run"; drop(i); drop(i - 1) }
      else if (bare && !adjective) { en = bare; drop(i) }
      // "هەناردەی ZIP ی پڕۆژەکە مەکە": the light noun opens the object
      else if (toks.some((t) => t.f && LIGHT.has(t.f) && t.f !== f)) {
        const k = toks.findIndex((t) => t.f && LIGHT.has(t.f) && t.f !== f)
        en = LIGHT.get(toks[k].f); drop(k)
      }
      else if (verb.into) en = verb.into
      // "سەیری ئەم هەڵەیە بکە": the object stands between the two halves
      else if (has(/^(?:سەیر|تەماشا)ی$/)) { en = "look at"; drop(toks.findIndex((t) => /^(?:سەیر|تەماشا)ی$/.test(t.f ?? ""))) }
      else if (changing >= 0) {
        en = "modify"; drop(changing)
        if (toks[changing]?.f === "لە") drop(changing)
        // "دەست بە گۆڕانکاری مەکە": the idiom adds no object of its own
        const di = toks.findIndex((t, k) => t.f === "دەست" && toks[k + 1]?.f === "بە")
        if (di >= 0) { drop(di + 1); drop(di) }
      }
      else if (has(/^رەنگ(?!ە$)/) || some(/^#/)) en = "change"
      else if (has(/^دەست$/) && has(/^بە$/)) en = "start"
      else if (verb.again) en = has(/^هیچ$/) && neg ? "do" : "open"
      else en = "do"
      if (en === "execute") en = has(/^(?:فەرمان|فرمان|تاقیکردنەوە|تیست|سکریپت|کود|ئەپ|بەرنامە|ماڵپەڕ|وێبسایت|سایت|سێرڤەر|ئەپلیکەیشن)/) || some(/^(?:npm|node|make|test|script)/i) || (neg && !has(/^(?:پلان|پروژە)/)) ? "run" : "implement"
      if (en === "test" && !verb.again) en = "test"
    } else if (en === "give") {
      if (bare && ["show", "allow", "answer"].includes(bare)) { en = bare; drop(i) }
      // "فەرمان لێ دان" is running a command, "لێ گەڕان" aside
      else if (has(/^(?:فەرمان|فرمان)/) && has(/^لی$/)) { en = "run"; drop(toks.findIndex((t) => t.f === "لی")) }
      else if (has(/^دەست(?:ی|یان)?$/)) { en = "touch"; for (let k = toks.length - 1; k >= 0; k--) if (toks[k].f && /^(?:دەست(?:ی|یان)?|لی|لە|لیی)$/.test(toks[k].f)) drop(k) }
    } else if (en === "include") {
      if (bare === "refactor") { en = "refactor"; drop(i) } else if (/^وە?گەر$/.test(f)) { en = "run"; drop(i) }
    } else if (en === "use" && LIGHT.has(f)) { /* بەکار written apart is dropped below */ }
    else if (en === "put" && has(/^پلان/)) { en = "plan"; drop(toks.findIndex((t) => /^پلان/.test(t.f ?? ""))) }
    else if (en === "write" && has(/^(?:پوختە|کورتە)/)) { en = "summarize"; drop(toks.findIndex((t) => /^(?:پوختە|کورتە)/.test(t.f ?? ""))) }
    else if (en === "write" && has(/^ناو(?:ی|ەکان|ەکانی)?$/) && has(/^فایل/)) en = "list"
    else if (en === "check" && has(/^(?:ریپو|پروژە|کود|کوگا)/) && has(/^(?:همو|هەمو|گشت|سەرجەم|تەواو)/)) en = "audit"
    else if (en === "change" && (has(/^ناو(?:ی|ەکەی|ەکان|یان)?$/) || toks.some((t) => t.raw === "بۆ"))) en = "rename"
  }
  // "هەرگیز … مەهێنە": never + a negated verb is one "do not"
  if (verb && has(/^هەرگیز$/)) { drop(toks.findIndex((t) => t.f === "هەرگیز")); neg = true }
  // words that lead the clause in English
  const lead = []
  { const k = tokens.findIndex((t) => t?.en === "no need to"); if (k >= 0 && verb) { lead.push("no need to"); drop(toks.findIndex((t) => t.raw === "no need to")); neg = false } }
  const take = (re, word) => { const k = toks.findIndex((t) => t.f && re.test(t.f)); if (k >= 0) { lead.push(word ?? WORDS.get(toks[k].f)); drop(k) } return k >= 0 }
  for (const [re, w] of [[/^(?:و)$/, "and"], [/^(?:بەلام|بەس)$/, "but"], [/^(?:پاشان|دواتر|ئینجا)$/, "then"], [/^(?:بەلی|ئا)$/, "yes,"], [/^(?:نا|نەخیر)$/, "no,"], [/^تکایە$/, "please"], [/^ئەگەر$/, "if"], [/^لەمەودوا/, "from now on"], [/^هەمیشە$/, "always"], [/^بوچی$/, "why"], [/^چون$/, "how"], [/^ئایا$/, "is it that"], [/^(?:تەنها|تەنیا)$/, "only"]]) {
    if (w === "and" && toks[0]?.f !== "و") continue
    if (w === "no," && toks[0]?.f !== "نا" && toks[0]?.f !== "نەخیر" && toks[1]?.f !== "نا") continue
    take(re, w)
  }
  if (take(/^(?:نابیت|نابی|ناهیلم|ناهیلین)$/, "must not")) neg = null
  // "نامەوێت هیچ شتێک بگۆڕدرێت": what I do not want done is not to be done
  else if (verb && !neg && has(/^(?:نامەویت|نامەوی)$/)) { neg = true; drop(toks.findIndex((t) => /^(?:نامەویت|نامەوی)$/.test(t.f ?? ""))) }
  // "تاکو من نەڵێم", "تا پەسەندم نەکردووە": Sorani negates what it waits for
  if (neg && toks.some((t) => /^(?:تا|هەتا|تاکو|تاوەکو)$/.test(t.f ?? "")) && verb.first) return `until i ${en === "tell" ? "say so" : en}`
  if (en === "rename") for (const t of toks) if (t.raw === "بۆ") { t.raw = "to"; t.f = null }
  const until = has(/^(?:تا|هەتا|تاوەکو)$/) && toks.some((t) => t.f && /^نە(?!خیر)/.test(t.f))
  if (take(/^(?:دەبیت|دەبی|ئەبیت|ئەبی|پیویستە)$/, neg ? "must not" : "must") && neg) neg = null
  take(/^(?:دەمەویت|دەمەوی|ئەمەویت|ئەمەوی)$/, "i want to")
  take(/^(?:نەمەویت|نەمەوی)$/, "do not want")
  if (take(/^(?:دەتوانیت|دەتوانی|ئەتوانیت|ئەتوانی)$/, "can you")) neg = neg || false
  const without = take(/^(?:بەبی|بی)$/, null)
  if (without) { lead.pop(); lead.push("without") }
  // "do not X anything / any file"
  const any = has(/^هیچ$/) && neg !== false
  if (verb) { const k = toks.findIndex((t) => t.raw === "remember" && t.f === null); if (k >= 0) { drop(k); lead.push("remember to") } }
  // when, said between the object and the verb: English says it last
  let when = ""
  if (neg) { const k = toks.findIndex((t) => /^(?:ئیستا|جاری|هیشتا|ئیتر)$/.test(t.f ?? "")); if (k >= 0) { when = WORDS.get(toks[k].f); drop(k) } }
  const body = []
  for (const t of toks) {
    if (!t.f) { if (t.raw === "plan only") { lead.unshift("plan only"); continue } if (!/^[،,;؛:()؟?.!۔]$/.test(t.raw)) body.push(t.raw.replace(/^«(.*)»$/, '"$1"').replace(/^“(.*)”$/, '"$1"')); continue }
    if (neg && t.f === "هیچی" && /^(change|modify|edit)$/.test(en)) { body.push("anything"); continue }
    if (until && /^نە/.test(t.f)) continue
    // ناو before a noun is "inside", not "name"
    if (t.f === "ناو") { const n = toks[toks.indexOf(t) + 1]; if (n?.f && n.f !== "و" && readNoun(n.f)) { if (body.at(-1) !== "in") body.push("in"); continue } }
    body.push(readWord(t.f, t.raw) ?? t.raw)
  }
  let rest = body.filter(Boolean).join(" ").replace(/\bany something\b/g, "anything").replace(/\bany other$/g, "anything else").replace(/\bany (\w+?)s? other\b/g, "any other $1").replace(/\bany (\w+)s\b/g, "any $1").replace(/^\s*any\s*$/, "anything")
  if (any && /\bany$/.test(rest)) rest = rest.replace(/\bany$/, "anything")
  if (without && verb) neg = false
  // "کۆمیت یان پوش مەکە": "commit or push" — the first verb of the list leads
  if (verb && neg) {
    const m1 = /^(.*?)\s*\b([a-z]+)\s+or$/i.exec(rest)
    const m2 = /^(.*?)\b([a-z]+)\s+or\s+(\S+.*)$/i.exec(rest)
    if (m1 && LIGHT_WORDS.has(m1[2].toLowerCase())) { en = `${m1[2]} or ${en}`; rest = m1[1].trim() }
    else if (m2 && LIGHT_WORDS.has(m2[2].toLowerCase())) { en = `${m2[2]} or ${en}`; rest = `${m2[1]}${m2[3]}`.trim() }
  }
  const phrase = verb ? `${neg ? "do not " : ""}${en}` : ""
  if (en === "do" && neg && any) rest = rest.replace(/^$/, "anything")
  if (verb && obj && !rest) rest = obj
  if (neg && !rest && /^(change|modify|edit)$/.test(en)) rest = "anything"
  return [...lead, phrase, rest, when].filter(Boolean).join(" ").replace(/\s+/g, " ").trim()
}

const LEADS = /^(?:بەلام|بەس|تەنها|تەنیا)$/
const lastlessFold = (t) => (typeof t === "string" ? foldSorani(t) : "")
const LIGHT_WORDS = new Set(["commit", "push", "publish", "deploy", "update", "test", "build", "run", "execute", "create", "fix", "add", "export", "modify", "rename", "delete", "merge", "use", "save", "copy", "move", "start", "check", "explain", "show", "refactor", "convert", "split", "select", "close", "finish", "count", "zip", "answer", "call", "allow", "approve", "continue", "improve"])
const GERUNDS = table([["using", "بەکارهێنان"], ["changing", "گۆڕین دەستکاریکردن"], ["deleting", "سڕینەوە"], ["running", "جێبەجێکردن ڕەنکردن"], ["installing", "دامەزراندن"], ["sending", "ناردن"], ["publishing", "بڵاوکردنەوە"], ["exporting", "هەناردەکردن"], ["reading", "خوێندنەوە"], ["pushing", "پوشکردن"], ["committing", "کۆمیتکردن"]])

function glossSentence(src) {
  const toks = joinPhrases(words(src).map(withoutAlso))
  const clauses = []
  let cur = []
  for (let i = 0; i < toks.length; i++) {
    const t = toks[i]
    // "ئەگەر …، …", "بەبێ …، …", "بۆچی …، …": the comma (or a "but") ends a
    // clause that has no command. Other commas list objects: "a.js، b.js مەگۆڕە"
    const opens = (x) => typeof x === "string" ? /^(?:ئەگەر|بەبی|بی|بوچی|چون|کام|کوی|لەکوی)$/.test(foldSorani(x)) : /^(?:before|after)$/.test(x.en)
    const ends = /^[،,;؛]$/.test(t)
    // a comma after a clause that a verb just closed ("… بکەرەوە، و …") is a separator, not an object
    if (ends && !cur.length) continue
    if (typeof t === "string" && cur.length && ((ends && (cur.some(opens) || LEADS.test(lastlessFold(toks[i + 1])) || /^(?:بەبی|بی)$/.test(lastlessFold(toks[i + 1])) || lastlessFold(toks[i + 1]) === "و")) || (!ends && cur.length > 1 && foldSorani(t) === "بەلام"))) { clauses.push(renderClause(cur, null)); cur = ends ? [] : [t]; continue }
    // "بەبێ بەکارهێنانی ئینتەرنێت ئەمە بکە": without + a verb noun + its object
    const gerund = typeof t === "string" && /^(?:بەبی|بی)$/.test(foldSorani(t)) && typeof toks[i + 1] === "string" ? GERUNDS.get(foldSorani(toks[i + 1]).replace(/ی$/, "")) : null
    if (gerund) {
      const of = toks[i + 2]
      let text = typeof of === "object" ? of.en : of == null ? "" : isWord(of) ? readWord(foldSorani(of), of) ?? of : of
      let used = 2
      // "بەبێ دەستکاریکردنی هیچ فایلێک": "any" and its noun stay one object ("any file")
      const ofF = typeof of === "string" && isWord(of) ? foldSorani(of) : ""
      const next = toks[i + 3]
      if ((ofF === "هیچ" || ofF === "چ") && typeof next === "string" && isWord(next)) { text = `any ${readWord(foldSorani(next), next) ?? next}`; used = 3 }
      clauses.push(`without ${gerund} ${text}`.trim())
      i += used; continue
    }
    if (typeof t === "object" || !isWord(t)) { cur.push(t); continue }
    const f = foldSorani(t)
    let v = EXACT.has(t) || WORDS.has(f) || NOUNS.has(f) ? null : readVerb(f)
    // "بەکار مەهێنە" / "دا مەنێ": the preverb written apart
    if (!v || v.en === "do") {
      const before = cur[cur.length - 1]
      const prev = typeof before === "string" && isWord(before) ? foldSorani(before) : ""
      if (/^(?:بەکار|دا|لا|را|هەل|وەر)$/.test(prev)) { const joined = readVerb(prev + f); if (joined) { v = joined; cur.pop() } }
    }
    // "دروستبکە", "پوشمەکە": the light word written onto the verb
    if (!v) for (let n = f.length - 2; n >= 2; n--) {
      if (!LIGHT.has(f.slice(0, n))) continue
      const tail = readVerb(f.slice(n))
      if (tail) { cur.push(f.slice(0, n)); v = tail; break }
    }
    if (/^ب?وەستە$/.test(f)) v = { en: "stop", neg: false }
    if (/^(?:بە|بن)$/.test(f) && lastFold(cur) === "بەردەوام") { cur.pop(); v = { en: "continue", neg: false } }
    if (!v) { cur.push(t); continue }
    // "مەیخەرە کار", "بیخە گەڕ": put to work, the noun after the verb
    if (v.en === "include" && /^(?:کار|گەر|ئیش)$/.test(foldSorani(String(toks[i + 1])))) { v = { ...v, en: "run" }; i++ }
    // "ئەمە بکە بە ZIP": what it is to become follows the verb
    if (v.en === "do" && !LIGHT.has(lastFold(cur)) && foldSorani(String(toks[i + 1])) === "بە" && typeof toks[i + 2] === "string") {
      v.into = /^(?:zip|tar|pdf|7z)$/i.test(toks[i + 2]) ? "export" : "change"
      cur.push(toks[i + 1], toks[i + 2]); i += 2
    }
    // "مەنێرە بۆ دەرەوە": where to, said after the verb
    if (toks[i + 1]?.en === "out") cur.push(toks[++i])
    // someone else's action, reported ("… داوات لێ بکات"): not a command to forge
    if (v.third) { cur.push({ en: "does" }); continue }
    // "util.js بگۆڕە بۆ tools.js": the verb closes the clause, the new name follows it
    if ((v.en === "change" || v.en === "rename") && typeof toks[i + 1] === "string" && foldSorani(toks[i + 1]) === "بو" && typeof toks[i + 2] === "string" && !/^[،,;؛]$/.test(toks[i + 2])) {
      const dest = toks[i + 2]
      const named = renderClause(cur, v).replace(/\bchange\b/, "rename")
      clauses.push(`${named} to ${isWord(dest) ? readWord(foldSorani(dest), dest) ?? dest : dest}`)
      cur = []; i += 2; continue
    }
    clauses.push(renderClause(cur, v)); cur = []
  }
  if (cur.some((t) => typeof t === "object" || isWord(t) || /\w/.test(t))) clauses.push(renderClause(cur, null))
  return clauses.map((c) => c.trim()).filter(Boolean).join(", ").replace(/, (without|and|but|or)\b/g, " $1")
}

const cache = new Map()

/** [{ source, gloss }] — one entry per sentence, in order. */
export function glossSentences(text) {
  const t = String(text ?? "")
  if (!hasArabicScript(t)) return t.split(/(?<=[.!?;])\s+|\n+/).map((s) => s.trim()).filter(Boolean).map((s) => ({ source: s, gloss: s }))
  if (cache.has(t)) return cache.get(t)
  const out = t.split(/(?<=[.!?؟؛۔;])\s+|(?<=[؟؛۔])|\n+/).map((s) => s.trim()).filter(Boolean).map((source) => {
    if (!hasArabicScript(source.replace(/`[^`]*`|«[^»]*»|“[^”]*”|"[^"]*"/g, ""))) return { source, gloss: source }
    const end = /[؟?]\s*$/.test(source) ? "?" : "."
    // کردنەوە is "open" and "unpack"; an archive opened INTO a folder is unpacked
    return { source, gloss: glossSentence(source).replace(/\bopen (?=[^.]*\bzip\b[^.]*\bin\b[^.]*\bfolder\b)/i, "unpack ") + end }
  })
  if (cache.size > 200) cache.clear()
  cache.set(t, out)
  return out
}

/** The text an English rule should read for `text`. English in → same out. */
export function matchingCopy(text) {
  const t = String(text ?? "")
  return hasArabicScript(t) ? glossSentences(t).map((s) => s.gloss).join(" ") : t
}

// ---- searching -------------------------------------------------------------------

// words that carry no subject: grammar, and the commands themselves
const isGrammar = (f) => WORDS.has(f) || f.length < 2 || readVerb(f) != null

/** The form of an Arabic-script word that search compares, "" for grammar words. */
export function searchStem(word) {
  const f = foldSorani(word)
  if (isGrammar(f)) return ""
  for (let n = f.length; n >= 2; n--) if (NOUNS.has(f.slice(0, n)) && NOUN_RE.test(f.slice(n))) return f.slice(0, n)
  return f.replace(/(?<=.{3})(?:ەکانی|ەکان|ەکەی|ەکە|یەک|یک)$/, "")
}

const SAME = [["ی", "یيىې"], ["ک", "کك"], ["ه", "هھ"], ["ڕ", "ڕر"], ["ڵ", "ڵل"], ["ێ", "ێی"], ["ۆ", "ۆو"]]
const VARIANTS = new Map(SAME.flatMap(([base, set]) => [...set].filter((c) => c === base || base === "ی" || base === "ک" || base === "ه").map((c) => [c, set])))

/**
 * A search pattern that also finds the other keyboard's letters: ی/ي/ى, ک/ك,
 * ه/ھ, and ە typed as ه. The files are never rewritten; only the pattern is.
 * Letters inside a character class are left as the caller wrote them.
 */
export function anySpelling(pattern) {
  const p = String(pattern ?? "")
  if (!hasArabicScript(p)) return p
  let out = "", inClass = false
  for (let i = 0; i < p.length; i++) {
    const c = p[i]
    if (c === "\\") { out += c + (p[++i] ?? ""); continue }
    if (c === "[") inClass = true
    else if (c === "]") inClass = false
    if (inClass) { out += c; continue }
    if (c === "ە") out += "(?:ە|[هھ]\u200C?)"
    else if (c === "\u200C") out += "\u200C?"
    else out += VARIANTS.has(c) ? `[${VARIANTS.get(c)}]` : c
  }
  return out
}

// ---- what was not read -----------------------------------------------------------

// a negated finite verb by shape alone, whatever the stem: مەـ is only ever the
// prohibitive; نەـ needs a verb ending
const NEGATED_SHAPE = /^(?:دا|لا|را|هەل|وەر|بەکار|پی|لی)?مە(?:ی|یان)?.{2,}(?:ە|ن|ەوە|نەوە)$|^(?:دا|لا|را|هەل|وەر|بەکار)?نە.{2,}(?:یت|یتەوە|ری|ریت|یتن)$/
const NOT_A_VERB = /^(?:مەیدان|مەبەست|مەسەلە|مەزن|مەرج|مەکتەب|مەکینە|نەوە|نەخوش|نەتەوە|نەخشە|نەوت|مەلەف)/
const FORBIDS = /^(?:نابیت|نابی|بەبی|بی|تەنها|تەنیا|ناهیلم|ناهیلین|قەدەغە|قەدەغەیە|نامەویت|نامەوی|هەرگیز)$/

/** Do these words themselves rule something out? */
export function forbidsSomething(text) {
  return words(text).filter(isWord).some((w) => {
    const f = foldSorani(w)
    if (FORBIDS.test(f)) return true
    if (NOUNS.has(f) || EXACT.has(w)) return false
    return Boolean(readVerb(f)?.neg) || (NEGATED_SHAPE.test(f) && !NOT_A_VERB.test(f)) || /^نا(?:کەیت|بیت|کری|کریت)$/.test(f)
  })
}

/**
 * What the gloss left in Sorani, and how many forbidding sentences gave no
 * limit. `enforced(sentence)` says whether a rule took something from it: a
 * "do not" that glossed well but matched no rule is still an unread limit.
 */
export function readingGaps(text, enforced = null) {
  const unknown = []
  let total = 0, unreadLimits = 0
  for (const { source, gloss } of glossSentences(text)) {
    const plain = source.replace(/`[^`]*`|«[^»]*»|“[^”]*”|"[^"]*"/g, " ")
    total += words(plain).filter(isWord).length
    const left = gloss.replace(/`[^`]*`|"[^"]*"/g, " ").match(/[\u0620-\u06FF\u200C]{2,}/g) ?? []
    unknown.push(...left)
    if (forbidsSomething(plain) && (left.some((w) => forbidsSomething(w)) || (enforced && /\b(?:do not|must not|without)\b/.test(gloss) ? !enforced(source) : !/\b(?:do not|must not|without|only|until|no need to)\b/.test(gloss)))) unreadLimits++
  }
  return { unknown, words: total, unreadLimits }
}
