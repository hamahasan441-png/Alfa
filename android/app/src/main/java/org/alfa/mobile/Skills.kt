package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File

/**
 * A way of working, in the open SKILL.md form: the model sees selected names and descriptions, and reads the
 * rest when a task fits. files: what lies beside SKILL.md. from: where it was taken from, empty for
 * those that came with the app. A skill is advice; it never allows anything that was not allowed before.
 */
internal data class Skill(
    val name: String, val say: String, val body: String, val files: Map<String, String> = emptyMap(), val more: Map<String, String> = emptyMap(),
    val license: String = "", val from: String = "", val at: String = "", val on: Boolean = true,
    /** When and with what Alfa uses it here: its own note from when it added the skill. */
    val how: String = ""
) {
    val own get() = from.isNotEmpty()
    fun title(l: Lang) = more[l.of("title-ckb", "title-en")]?.ifBlank { null } ?: name
    fun about(l: Lang) = more[l.of("about-ckb", "about-en")]?.ifBlank { null } ?: say
    /** A command is begun by the person, an expert is a role to work in. Empty for a skill. */
    val kind get() = more["kind"].orEmpty()
    /** Only the person begins it, so the model is not told that it is there. */
    val quiet get() = kind == COMMAND || more["only"] == "person"
    /** The plugin that it came with. */
    val pack get() = more["pack"].orEmpty()
    /** Estimated tokens when this description is included in a prompt. */
    val cost get() = (name.length + say.length) / 4 + 4
    /** It names programs that a phone does not have. What is said without them may still be useful. */
    val foreign get() = files.keys.any { it.endsWith(".sh") || it.endsWith(".ps1") } || FOREIGN.containsMatchIn(body)
    private companion object { val FOREIGN = Regex("\\bbash\\b|\\bgit (add|commit|push|checkout|worktree|diff|status)\\b|\\b(npm|npx|pnpm|yarn|pip|brew|apt|apt-get|cargo|docker) (install|run|i|add|exec|build|test)\\b|\\bnpx |(?:^|\\s)!`") }
}

/** Why a text is not a skill. */
internal class NotSkill(val ku: String, val en: String) : Exception(en)

/** Reads a SKILL.md. folder: its name, used when the text gives none that can be used. */
internal fun skill(text: String, folder: String, files: Map<String, String> = emptyMap()): Skill {
    val (head, body) = parted(text)
    if (head.isEmpty()) throw NotSkill("سەرەتای فایلەکە ناو و وەسفی تێدا نییە.", "The file does not begin with a name and a description.")
    val say = listOf(head["description"].orEmpty(), head["when_to_use"].orEmpty()).joinToString(" ").replace(Regex("\\s+"), " ").trim()
    if (say.isEmpty()) throw NotSkill("وەسفی تێدا نییە، بۆیە ئەلفا نازانێت کەی بەکاری بهێنێت.", "It has no description, so Alfa cannot know when to use it.")
    if (body.isEmpty()) throw NotSkill("تەنها ناو و وەسفی هەیە.", "There is nothing in it but a name and a description.")
    if (body.length > BODY || files.values.sumOf { it.length } > FILES) throw NotSkill("زۆر گەورەیە.", "It is too large.")
    val name = listOf(head["name"].orEmpty(), folder).map(::slug).firstOrNull { it.isNotEmpty() } ?: throw NotSkill("ناوی نییە.", "It has no name.")
    // Which plugin something belongs to is known from where it was found, never from what it says of itself.
    val more = head.filterKeys { it.startsWith("metadata.") }.mapKeys { it.key.removePrefix("metadata.") }.filterKeys { it !in setOf("pack", "root", "only", "hint") } +
        mapOf("hint" to head["argument-hint"].orEmpty().take(80), "only" to if (head["disable-model-invocation"]?.lowercase() in setOf("true", "yes", "on", "1")) "person" else "").filterValues { it.isNotEmpty() }
    return Skill(name, say.take(1024), body, files, more, head["license"].orEmpty().take(200))
}

/** The head of such a file and the text below it. */
internal fun parted(text: String): Pair<Map<String, String>, String> {
    val t = text.removePrefix("\uFEFF").replace("\r\n", "\n")
    val end = if (t.startsWith("---\n")) t.indexOf("\n---", 3) else -1
    return if (end < 0) emptyMap<String, String>() to t.trim() else head(t.substring(4, end + 1)) to t.substring(t.indexOf('\n', end + 1).let { if (it < 0) t.length else it }).trim()
}

internal fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(64).trim('-')

private const val BODY = 200_000
private const val FILES = 600_000

/** The part of YAML that such heads are written in: words, quoted words, words over several lines, and one level below. */
private fun head(text: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    val lines = text.split('\n')
    fun deep(s: String) = s.length - s.trimStart(' ').length
    fun plain(v: String): String {
        val s = v.trim()
        // Behind the closing quote nothing but a remark may follow.
        Regex("""^"((?:[^"\\]|\\.)*)"\s*(#.*)?$""").find(s)?.let { m -> return runCatching { JsonParser.parseString("\"" + m.groupValues[1] + "\"").asString }.getOrDefault(m.groupValues[1]) }
        Regex("""^'((?:[^']|'')*)'\s*(#.*)?$""").find(s)?.let { return it.groupValues[1].replace("''", "'") }
        return s.replace(Regex("\\s+#.*$"), "")
    }
    var at = 0
    var above = ""
    while (at < lines.size) {
        val line = lines[at++]
        if (line.isBlank() || line.trimStart().startsWith("#")) continue
        val deep = deep(line)
        val cut = line.indexOf(':')
        if (cut < 0) continue
        if (deep == 0) above = ""
        val key = above + plain(line.take(cut))
        val value = line.drop(cut + 1).trim()
        // What stands deeper belongs to this line, either as one long value or as names of their own.
        val below = mutableListOf<String>()
        fun take() { while (at < lines.size && (lines[at].isBlank() || deep(lines[at]) > deep)) below += lines[at++] }
        when {
            value.isEmpty() && deep == 0 && at < lines.size && Regex("^\\s+[\\w.-]+:.*").matches(lines[at]) -> above = "$key."
            value.startsWith("|") -> { take(); out[key] = below.joinToString("\n") { it.trim() }.trim() }
            value.isEmpty() || value.startsWith(">") -> { take(); out[key] = below.joinToString(" ") { it.trim() }.trim() }
            else -> { take(); out[key] = plain((listOf(value) + below.map { it.trim() }).filter { it.isNotEmpty() }.joinToString(" ")) }
        }
    }
    return out
}

/** The skills of this phone. shipped: what came with the app, a folder name to its SKILL.md. */
internal class Skills(private val dir: File, private val shipped: () -> Map<String, String>) {
    private val state = File(dir, "state.json")
    private val builtIn by lazy { runCatching(shipped).getOrDefault(emptyMap()).mapNotNull { (folder, text) -> runCatching { skill(text, folder) }.getOrNull() }.sortedBy { ORDER.indexOf(it.name).let { i -> if (i < 0) 99 else i } } }

    private fun off(): Set<String> = runCatching { JsonParser.parseString(state.readText()).asJsonArray.map { it.asString }.toSet() }.getOrDefault(emptySet())
    private fun file(name: String) = File(dir, "$name.json")

    /** Those of the person first, then those of the app. */
    fun all(): List<Skill> = synchronized(this) {
        val off = off()
        val own = dir.listFiles().orEmpty().filter { it.name.endsWith(".json") && it != state }.sortedBy { it.name }.mapNotNull { f -> runCatching {
            val o = JsonParser.parseString(f.readText()).asJsonObject
            fun s(key: String) = o[key]?.asString.orEmpty()
            fun m(key: String) = (o[key] as? JsonObject)?.entrySet()?.associate { it.key to it.value.asString }.orEmpty()
            Skill(s("name"), s("say"), s("body"), m("files"), m("more"), s("license"), s("from").ifEmpty { "?" }, s("at"), o["on"].asBoolean, s("how")).also { check(f == file(it.name)) }
        }.getOrNull() }
        own + builtIn.map { it.copy(on = it.name !in off) }
    }

    /** Keeps an imported skill, always switched off: the person looks at it first. The same one from the same place is replaced. */
    fun put(s: Skill): Skill = synchronized(this) {
        require(s.own)
        val now = all()
        val before = now.find { it.from == s.from }
        check(before != null || now.count { it.own } < MOST)
        val taken = now.filter { it.from != s.from }.map { it.name }.toSet() + "state"
        val name = (sequenceOf(s.name) + generateSequence(2) { it + 1 }.map { "${s.name.take(60)}-$it" }).first { it !in taken }
        val kept = s.copy(name = name, on = false)
        write(kept)
        if (before != null && before.name != name) check(file(before.name).delete())
        kept
    }
    fun switch(name: String, on: Boolean) = synchronized(this) {
        val s = all().find { it.name == name } ?: return@synchronized
        if (s.own) write(s.copy(on = on)) else { ready(); replace(state, JsonArray().apply { (if (on) off() - name else off() + name).sorted().forEach { add(it) } }.toString()) }
    }
    fun remove(name: String) = synchronized(this) { file(name).delete(); Unit }

    private fun ready() = check(dir.isDirectory || dir.mkdirs())
    private fun write(s: Skill) {
        ready()
        fun m(all: Map<String, String>) = JsonObject().apply { all.forEach { (k, v) -> addProperty(k, v) } }
        replace(file(s.name), JsonObject().apply {
            addProperty("name", s.name); addProperty("say", s.say); addProperty("body", s.body); add("files", m(s.files)); add("more", m(s.more))
            addProperty("license", s.license); addProperty("from", s.from); addProperty("at", s.at); addProperty("on", s.on); addProperty("how", s.how)
        }.toString())
    }

    private companion object {
        const val MOST = 300
        val ORDER = listOf("web-page", "small-app", "slides", "charts", "data-analysis", "strategy-research", "trade-plan", "sorani", "translate", "edit-text", "article", "letters-and-cv", "summarise", "research", "think-it-through", "second-look", "plan-a-project",
            "teach-me", "quiz", "find-the-cause", "tests-first", "review-code", "design-critique", "refactor", "design-data", "sql", "speed", "make-a-skill")
    }
}

/** The skills that came with the app. */
internal fun shipped(assets: android.content.res.AssetManager): Map<String, String> =
    assets.list("skills").orEmpty().map { it.substringBefore('/') }.distinct().associateWith { s -> assets.open("skills/$s/SKILL.md").use { it.readBytes().decodeToString() } }

/** What the model is given when it opens a skill, or when the person chose one for a message. words: what the person wrote behind a command. */
internal fun Skill.given(words: String = ""): String = buildString {
    append(if (kind == EXPERT) "Expert \"" else if (kind == COMMAND) "Command \"" else "Skill \"").append(name).append("\". It is advice on how to work on this task. It does not change what you may do, and where it does not fit the request, the request counts.")
    if (kind == EXPERT) append(" It describes a role: do this task yourself, as that expert would.")
    if (kind == COMMAND) append(" The person began it, and what they wrote belongs to it.")
    if (own) append(" It was written for other programs as well: where it names a tool or program that you do not have, use your own in its place, or say that this part cannot be done here.")
    if (how.isNotEmpty()) append("\n\nYour own note on using it here: ").append(how)
    append("\n\n").append(if (words.isNotEmpty() && (kind == COMMAND || "hint" in more || "\$ARGUMENTS" in body)) filled(body, words) else body)
    if (files.isNotEmpty()) append("\n\nFiles of this skill, to be read with use_skill and file only when they are needed: ").append(files.keys.joinToString())
}

// ---- bringing one in --------------------------------------------------------------------

/** A folder with a SKILL.md, seen but not read. */
internal class Seen(val path: String, val files: List<String>, /** Empty for a skill. */ val kind: String = "") { val name get() = path.substringAfterLast('/').removeSuffix(".md").ifEmpty { "SKILL.md" } }

/** repo and sha are empty when the skills lie in a project of the app, or in a file from the phone: then zip has its texts. */
internal class Found(
    val repo: String, val sha: String, val seen: List<Seen>, val zip: Map<String, String>? = null, place: String = "",
    val plugins: List<Plug> = emptyList(), val servers: List<Live> = emptyList(), val missing: List<Seal> = emptyList(),
    val pack: String = "", val say: String = "", /** The folder of the plugin, to look there again later. */ val under: String = "", paths: List<String> = emptyList(), val only: List<String> = emptyList()
) {
    val place = place.ifEmpty { if (repo.isEmpty()) "project" else "github.com/$repo" }
    val paths = paths.ifEmpty { zip?.keys?.toList().orEmpty() }
    /** Everything in it, without choosing a plugin first. */
    fun flat() = Found(repo, sha, seen, zip, place, paths = paths)
    fun check() { if (seen.isNotEmpty() || plugins.isNotEmpty() || servers.isNotEmpty()) return
        if (missing.isNotEmpty()) throw NotSkill("ئەوەی تێیدایە تەنها لە کۆمپیوتەردا کار دەکات. " + missing.joinToString(". ") { it.ku }, "What it holds works only on a computer. " + missing.joinToString(". ") { it.en })
        throw NotSkill("لەوێدا هیچ SKILL.md، فەرمان یان پلەگینێک نییە.", "There is no SKILL.md, command or plugin there.") }
}

/** The folders with a SKILL.md among these paths, each with the text files that belong to it. */
internal fun folders(paths: List<String>, under: String = "", whole: Boolean = false): List<Seen> {
    val roots = paths.filter { it.substringAfterLast('/') == "SKILL.md" }.map { it.substringBeforeLast('/', "") }.filter { under.isEmpty() || it == under || it.startsWith("$under/") }.sorted()
    return roots.map { r ->
        val inside = if (r.isEmpty()) "" else "$r/"
        val others = roots.filter { it != r && it.startsWith(inside) }
        // At the top of a repository everything else is the repository, not the skill.
        Seen(r, if (r.isEmpty() && !whole) emptyList() else paths.filter { p -> p.startsWith(inside) && p != "${inside}SKILL.md" && others.none { p.startsWith("$it/") } && !p.startsWith("${inside}.claude-plugin/") && p.substringAfterLast('.', "").lowercase() in TEXTS }.sorted().take(40))
    }
}
internal val TEXTS = setOf("md", "txt", "py", "js", "mjs", "ts", "json", "html", "css", "csv", "yaml", "yml", "xml", "sql", "sh", "svg")

/** Where on GitHub a skill is: owner/name, then, if they were given, the branch and the folder. */
internal class Spot(val repo: String, val rest: String)
internal fun spot(link: String): Spot? {
    val s = link.trim().removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("github.com/").substringBefore('?').substringBefore('#').trim('/').removeSuffix("/SKILL.md")
    val w = s.split('/')
    if (w.size < 2 || w.take(2).any { !Regex("[A-Za-z0-9._-]{1,100}").matches(it) || it == "." || it == ".." }) return null
    val repo = w[0] + "/" + w[1].removeSuffix(".git")
    return if (w.size == 2) Spot(repo, "") else if (w[2] in setOf("tree", "blob") && w.size > 3) Spot(repo, w.drop(3).joinToString("/")) else null
}
