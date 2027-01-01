package dev.alfa.prime.core

import java.text.Normalizer

/** What the model wrote, once it has the right shape. Still untrusted text. */
data class SiteDocument(val title: String, val intro: String, val items: List<Item>) {
    data class Item(val title: String, val description: String)
}

/** What the user asked for, frozen before the work starts. */
data class SiteSpec(val count: Int, val title: String = "", val noun: String = "")

data class Check(val id: String, val ok: Boolean, val detail: String = "")

object Site {
    const val PAGE = "index.html"
    const val STYLE = "style.css"

    fun read(text: String): SiteDocument {
        val m = Json.parse(text, 6).asMap()
        if (m.keys != setOf("title", "intro", "items")) throw BadMessage("BAD_SITE")
        fun str(v: Any?, max: Int, empty: Boolean = false) = (v as? String)?.replace(Regex("[\\p{Cntrl}\\u2028\\u2029\\s]+"), " ")?.trim()?.takeIf { it.length <= max && (empty || it.isNotEmpty()) } ?: throw BadMessage("BAD_SITE_TEXT")
        val items = m["items"].asList()
        if (items.isEmpty() || items.size > 12) throw BadMessage("BAD_SITE_COUNT")
        return SiteDocument(str(m["title"], 80), str(m["intro"], 300, true), items.map { val i = it.asMap(); if (i.keys != setOf("title", "description")) throw BadMessage("BAD_SITE"); SiteDocument.Item(str(i["title"], 120), str(i["description"], 600)) })
    }

    fun json(d: SiteDocument) = Json.write(mapOf("title" to d.title, "intro" to d.intro, "items" to d.items.map { mapOf("title" to it.title, "description" to it.description) }))

    /** Letters that look or sound the same are the same title. */
    fun key(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase(java.util.Locale.ROOT).replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک').replace('\u0647'.toString() + "\u200c", "ە").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    fun problems(d: SiteDocument, spec: SiteSpec): List<String> = buildList {
        if (d.items.size != spec.count) add("\"items\" has ${d.items.size} entries, not ${spec.count}")
        if (d.items.map { key(it.title) }.toSet().size != d.items.size) add("two items have the same title")
        if (d.items.any { key(it.title).isEmpty() }) add("an item has no readable title")
        if ('\uFFFD' in json(d)) add("some letters are broken")
        if (spec.title.isNotEmpty() && key(spec.title) !in key(d.title)) add("the title does not contain ${spec.title}")
    }

    private fun esc(s: String) = buildString { for (c in s) when (c) { '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&#39;"); else -> append(c) } }

    /** The only two files, as bytes. The same document always gives the same bytes. */
    fun render(d: SiteDocument): Map<String, ByteArray> {
        val page = buildString {
            append("<!doctype html>\n<html lang=\"ckb\" dir=\"rtl\">\n<head>\n<meta charset=\"utf-8\">\n<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
            append("<title>").append(esc(d.title)).append("</title>\n<link rel=\"stylesheet\" href=\"style.css\">\n</head>\n<body>\n")
            append("<header>\n<h1>").append(esc(d.title)).append("</h1>\n")
            if (d.intro.isNotEmpty()) append("<p>").append(esc(d.intro)).append("</p>\n")
            append("</header>\n<main>\n")
            for (i in d.items) append("<article>\n<h2>").append(esc(i.title)).append("</h2>\n<p>").append(esc(i.description)).append("</p>\n</article>\n")
            append("</main>\n</body>\n</html>\n")
        }
        return linkedMapOf(PAGE to page.toByteArray(), STYLE to CSS.toByteArray())
    }

    private const val CSS = """:root { color-scheme: light dark; --ink: #1c2430; --paper: #fbf7ef; --card: #ffffff; --line: #d9cfbd; --accent: #8a3b12 }
@media (prefers-color-scheme: dark) { :root { --ink: #f0ebe1; --paper: #16191f; --card: #20252e; --line: #3a414d; --accent: #f0a878 } }
* { box-sizing: border-box }
body { margin: 0; padding: 1.25rem; background: var(--paper); color: var(--ink); font-family: "Noto Naskh Arabic", "Noto Sans Arabic", sans-serif; font-size: 1rem; line-height: 1.9; overflow-wrap: anywhere }
header, main { max-width: 60rem; margin: 0 auto }
h1 { margin: 0 0 .5rem; font-size: 1.8rem; line-height: 1.5; color: var(--accent) }
main { display: grid; gap: 1rem; margin-top: 1.5rem; grid-template-columns: repeat(auto-fit, minmax(min(100%, 16rem), 1fr)) }
article { padding: 1rem 1.25rem; background: var(--card); border: 1px solid var(--line); border-radius: .75rem }
h2 { margin: 0 0 .25rem; font-size: 1.2rem; line-height: 1.6 }
p { margin: 0 }
"""

    /**
     * Reads the finished files again, knowing only what was asked: not the
     * document they were made from, and not what the engine says about them.
     */
    fun verify(files: Map<String, ByteArray>, spec: SiteSpec): List<Check> {
        val extra = files.keys - setOf(PAGE, STYLE)
        val page = files[PAGE]; val style = files[STYLE]
        if (page == null || style == null || extra.isNotEmpty()) return listOf(Check("site.page", false, "files: ${files.keys.sorted().joinToString()} — expected exactly $PAGE and $STYLE"), Check("site.items", false, "not checked"))
        val html = try { Json.utf8(page) } catch (e: BadMessage) { return listOf(Check("site.page", false, "not UTF-8"), Check("site.items", false, "not checked")) }
        val css = try { Json.utf8(style) } catch (e: BadMessage) { return listOf(Check("site.page", false, "style.css is not UTF-8"), Check("site.items", false, "not checked")) }
        val tags = Regex("<(/?)([a-zA-Z][a-zA-Z0-9]*)((?:\\s[^<>]*)?)>").findAll(html).toList()
        val wrong = buildList {
            if (html.count { it == '<' } != tags.size + 1 || !html.startsWith("<!doctype html>")) add("markup that is not a plain tag")
            val names = tags.map { it.groupValues[2].lowercase() }.toSet() - setOf("html", "head", "meta", "title", "link", "body", "header", "main", "h1", "h2", "article", "p")
            if (names.isNotEmpty()) add("not allowed: ${names.joinToString()}")
            val attrs = tags.flatMap { t -> Regex("([^\\s=]+)\\s*=").findAll(t.groupValues[3].replace(Regex("\"[^\"]*\""), "")).map { it.groupValues[1].lowercase() } }.toSet() - setOf("lang", "dir", "charset", "name", "content", "rel", "href")
            if (attrs.isNotEmpty()) add("not allowed: ${attrs.joinToString()}")
            val links = tags.filter { it.groupValues[2].equals("link", true) }.map { it.groupValues[3].trim() }
            if (links != listOf("rel=\"stylesheet\" href=\"style.css\"")) add("the only link must be style.css")
            if (tags.count { it.groupValues[2] == "html" && it.groupValues[1].isEmpty() && it.groupValues[3] == " lang=\"ckb\" dir=\"rtl\"" } != 1) add("lang=ckb and dir=rtl are not set")
            if ("<meta charset=\"utf-8\">" !in html) add("no charset")
            if (Regex("url\\s*\\(|@import|@font-face|expression|javascript:|\\\\", RegexOption.IGNORE_CASE).containsMatchIn(css)) add("style.css loads something")
        }
        fun text(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&").trim()
        val entries = Regex("<article>\\s*<h2>([^<]*)</h2>\\s*<p>([^<]*)</p>\\s*</article>").findAll(html).map { text(it.groupValues[1]) to text(it.groupValues[2]) }.toList()
        val h1 = Regex("<h1>([^<]*)</h1>").findAll(html).map { text(it.groupValues[1]) }.toList()
        val itemsWrong = when {
            entries.size != spec.count -> "${entries.size} entries, not ${spec.count}"
            tags.count { it.groupValues[2] == "article" && it.groupValues[1].isEmpty() } != entries.size -> "an entry without a title or text"
            entries.any { key(it.first).isEmpty() || key(it.second).isEmpty() } -> "an entry is empty"
            entries.map { key(it.first) }.toSet().size != entries.size -> "two entries have the same title"
            else -> ""
        }
        return buildList {
            add(Check("site.page", wrong.isEmpty() && h1.size == 1, wrong.joinToString("; ").ifEmpty { if (h1.size == 1) "" else "no single heading" }))
            add(Check("site.items", itemsWrong.isEmpty(), itemsWrong))
            if (spec.title.isNotEmpty()) add(Check("site.title", h1.size == 1 && key(spec.title) in key(h1[0]), "heading: ${h1.firstOrNull() ?: ""}"))
        }
    }

    /** GBNF for a model's answer: this shape and exactly this many entries. */
    fun grammar(count: Int): String {
        require(count in 1..12)
        val item = "\"{\\\"title\\\":\" s \",\\\"description\\\":\" s \"}\""
        return "root ::= \"{\\\"title\\\":\" s \",\\\"intro\\\":\" s \",\\\"items\\\":[\" item ${List(count - 1) { "\",\" item" }.joinToString(" ")} \"]}\"\nitem ::= $item\ns ::= \"\\\"\" c+ \"\\\"\"\nc ::= [^\"\\\\\\x00-\\x1F\\x7F<>] | \"\\\\\" [\"\\\\/]\n"
    }
}
