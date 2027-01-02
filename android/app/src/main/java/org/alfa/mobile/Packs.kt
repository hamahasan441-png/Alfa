package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Plugins and archives: many skills, commands and experts that come together. Everything in
 * them is text that the person looks at before it is kept. What only a computer can do, such as
 * hooks and programs that run as a server, is named and left out.
 */
internal const val COMMAND = "command"
internal const val EXPERT = "expert"

/** One plugin of a collection. repo is empty when it lies in the same place as the collection. only: the folders that belong to it, when not all do. */
internal class Plug(val name: String, val say: String, val repo: String, val rest: String, val only: List<String> = emptyList())

/** A live server that a plugin names. key: it wants one, which only the person can enter. */
internal class Live(val name: String, val url: String, val key: Boolean)

/** What lies at a place, before anything of it is read. */
internal class Contents(val seen: List<Seen>, val plugins: List<Plug> = emptyList(), val servers: List<Live> = emptyList(), val missing: List<Seal> = emptyList(), val pack: String = "", val say: String = "")

private fun json(text: String): JsonObject? = runCatching { JsonParser.parseString(text) as? JsonObject }.getOrNull()
private fun JsonObject.say(key: String) = (get(key)?.takeIf { it.isJsonPrimitive }?.asString).orEmpty().trim()
private fun paths(e: JsonElement?): List<String> = when {
    e == null -> emptyList()
    e.isJsonPrimitive -> listOf(e.asString)
    e is JsonArray -> e.flatMap(::paths)
    e is JsonObject && e.has("source") -> paths(e["source"])
    e is JsonObject -> e.entrySet().flatMap { paths(it.value) }
    else -> emptyList()
}.map { it.trim().removePrefix("./").trim('/').let { p -> if (p == ".") "" else p } }.filter { p -> p.split('/').none { it == ".." } }

private infix fun String.at(name: String) = if (isEmpty()) name else if (name.isEmpty()) this else "$this/$name"
private fun String.inside(folder: String) = folder.isEmpty() || this == folder || startsWith("$folder/")

/** paths: every file there. whole: a folder that is the skill itself, such as an unpacked archive, keeps its files. */
internal fun contents(paths: List<String>, under: String, whole: Boolean = false, only: List<String> = emptyList(), /** false: this is one plugin, also when its folder lists others. */ many: Boolean = true, read: (String) -> String): Contents {
    val have = paths.toHashSet()
    // A link to one file.
    if (under in have && under.endsWith(".md")) return Contents(listOf(Seen(under, emptyList(), if (under.substringBeforeLast('/', "").substringAfterLast('/') == "agents") EXPERT else COMMAND)))
    val plugins = if (many && only.isEmpty() && (under at MARKET) in have) plugins(json(read(under at MARKET)), under, paths) else emptyList()
    val roots = paths.filter { it.endsWith(MANIFEST) && it.inside(under) && (it == MANIFEST || it.endsWith("/$MANIFEST")) }.map { it.removeSuffix(MANIFEST).trimEnd('/') }.toSet()
    val one = if (under in roots) json(read(under at MANIFEST)) else null
    val skills = folders(paths, under, whole).filter { s -> only.isEmpty() || only.any { s.path.inside(it) } }
    val near = (roots + plugins.filter { it.repo.isEmpty() }.map { it.rest } + under + paths.filter { it.inside(under) && ("/$it").contains("/.claude/") }.map { ("/$it").substringBefore("/.claude/").drop(1) at ".claude" }).toSet()
    val homes = skills.map { it.path }.filter { it.isNotEmpty() }
    // A command is a file. What lies in a skill belongs to that skill.
    fun files(kind: String, folder: String, asked: List<String>) = paths.filter { p ->
        p.endsWith(".md") && !p.endsWith("/SKILL.md") && p.substringAfterLast('/') != "README.md" && homes.none { p.inside(it) } &&
            (if (asked.isNotEmpty()) asked.any { p.inside(under at it) } else near.any { p.startsWith((it at folder) + "/") })
    }.sorted().map { Seen(it, emptyList(), kind) }
    val more = if (only.isNotEmpty() && one == null) emptyList() else files(COMMAND, "commands", paths(one?.get("commands"))) + files(EXPERT, "agents", paths(one?.get("agents")))
    val all = (skills + more).distinctBy { it.path }.take(500)
    if (plugins.isNotEmpty()) return Contents(all, plugins)
    val (servers, still) = servers(one, under, have, read)
    val lost = buildList {
        if (still.isNotEmpty()) add(Seal(false, "ئەم سێرڤەرانە بەرنامەی کۆمپیوتەرن و لە مۆبایلدا کار ناکەن: ${still.joinToString("، ")}", "These servers are programs for a computer and do not work on a phone: ${still.joinToString()}"))
        if ((under at "hooks/hooks.json") in have || one?.has("hooks") == true) add(Seal(false, "هووکەکانی (فەرمانی خۆکاری کۆمپیوتەر) ناهێنرێن", "Its hooks, which run commands on a computer, are left out"))
        if ((under at ".lsp.json") in have || one?.has("lspServers") == true) add(Seal(false, "سێرڤەری زمانی کۆدی (LSP) ناهێنرێت", "Its language servers (LSP) are left out"))
    }
    return Contents(all, emptyList(), servers, lost, one?.say("displayName")?.ifEmpty { null } ?: one?.say("name").orEmpty(), one?.say("description").orEmpty().take(400))
}
private const val MANIFEST = ".claude-plugin/plugin.json"
private const val MARKET = ".claude-plugin/marketplace.json"

private fun plugins(o: JsonObject?, under: String, paths: List<String>): List<Plug> {
    val base = (o?.get("metadata") as? JsonObject)?.say("pluginRoot").orEmpty().removePrefix("./").trim('/')
    return (o?.get("plugins") as? JsonArray)?.mapNotNull { e -> runCatching {
        val p = e.asJsonObject
        val say = p.say("description").replace(Regex("\\s+"), " ").take(300)
        val from = p["source"]
        val name = p.say("displayName").ifEmpty { p.say("name") }.take(80).ifEmpty { return@runCatching null }
        if (from.isJsonPrimitive) {
            val at = from.asString.trim()
            val to = under at paths(JsonArray().apply { add(if ('/' in at || at == "." || base.isEmpty()) at else "$base/$at") }).single()
            if (to.isNotEmpty() && paths.none { it.startsWith("$to/") }) return@runCatching null
            return@runCatching Plug(name, say, "", to, paths(p["skills"]).map { to at it })
        }
        val s = from.asJsonObject
        val spot = spot(s.say("repo").ifEmpty { s.say("url") }) ?: return@runCatching null
        // Only what GitHub has can be looked at here.
        if (s.say("source") !in setOf("github", "url", "git-subdir") || s.say("url").let { it.isNotEmpty() && "github.com/" !in it }) return@runCatching null
        val ref = s.say("sha").ifEmpty { s.say("ref") }
        val path = paths(s["path"]).firstOrNull().orEmpty()
        Plug(name, say, spot.repo, if (ref.isEmpty() && path.isEmpty()) "" else ref.ifEmpty { "HEAD" } at path, paths(p["skills"]).map { path at it })
    }.getOrNull() }.orEmpty()
}

/** Servers on the network, and the names of those that are programs. */
private fun servers(one: JsonObject?, under: String, have: Set<String>, read: (String) -> String): Pair<List<Live>, List<String>> {
    val all = LinkedHashMap<String, JsonObject>()
    fun take(e: JsonElement?) { when {
        e == null -> { }
        e is JsonArray -> e.forEach(::take)
        e.isJsonPrimitive -> paths(e).firstOrNull()?.let { under at it }?.takeIf { it in have && it.endsWith(".json") }?.let { take(json(read(it))) }
        e is JsonObject -> ((e["mcpServers"] as? JsonObject) ?: e).entrySet().forEach { (k, v) -> if (v is JsonObject) all[k] = v }
    } }
    if ((under at ".mcp.json") in have) take(json(read(under at ".mcp.json")))
    take(one?.get("mcpServers"))
    val (far, still) = all.entries.partition { (_, s) -> s.say("url").startsWith("https://") && s.say("type") in setOf("", "http", "streamable-http") && endpoint(s.say("url")) != null && "\${" !in s.say("url") }
    return far.map { (k, s) -> Live(k.take(40), s.say("url"), (s["headers"] as? JsonObject)?.size()?.let { it > 0 } == true) } to still.map { it.key }
}

// ---- archives ---------------------------------------------------------------------------

private const val PACKED = 30_000_000
private const val OPENED = 100_000_000L
private const val WORDS = 12_000_000

/** The text files of a ZIP, held in memory only. Nothing is written by its names, so none of them can lead anywhere. */
internal fun unpack(input: InputStream): Map<String, String> {
    val bytes = input.use { it.upTo(PACKED) } ?: throw NotSkill("ئەرشیڤەکە زۆر گەورەیە.", "The archive is too large.")
    val out = LinkedHashMap<String, String>()
    var all = 0L
    var words = 0
    try {
        ZipInputStream(bytes.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (out.size > 5_000) throw NotSkill("فایلی زۆری تێدایە.", "It holds too many files.")
                val name = e.name.replace('\\', '/')
                val wanted = !e.isDirectory && name.length < 300 && !name.startsWith("/") && name.split('/').none { it == ".." || it == "." || it == "__MACOSX" } && name.substringAfterLast('.', "").lowercase() in TEXTS
                val buffer = ByteArray(16 * 1024)
                val to = if (wanted) ByteArrayOutputStream() else null
                while (true) {
                    val n = z.read(buffer); if (n < 0) break
                    all += n
                    if (all > OPENED) throw NotSkill("کاتێک دەکرێتەوە زۆر گەورە دەبێت.", "It becomes too large when it is opened.")
                    if (to != null && to.size() <= 2_000_000) to.write(buffer, 0, n)
                }
                if (to == null || to.size() > 2_000_000) continue
                val text = runCatching { to.toByteArray().decodeToString(throwOnInvalidSequence = true) }.getOrNull() ?: continue
                words += text.length
                if (words > WORDS) throw NotSkill("دەقی زۆری تێدایە.", "It holds too much text.")
                out[name] = text
            }
        }
    } catch (e: java.util.zip.ZipException) { throw NotSkill("ئەمە ئەرشیڤێکی ZIP ی دروست نییە.", "This is not a whole ZIP archive.") }
    if (out.isEmpty()) throw NotSkill("هیچ فایلێکی دەقی تێدا نییە.", "There are no text files in it.")
    // GitHub puts everything into one folder that is named after the version.
    val top = out.keys.map { it.substringBefore('/', "") }.toSet().singleOrNull().orEmpty()
    return if (top.isEmpty() || "$top/SKILL.md" in out) out else out.mapKeys { it.key.removePrefix("$top/") }
}

/** What a file from the phone holds: an archive, or one SKILL.md or command. */
internal fun opened(name: String, input: InputStream): Found {
    val head = input.buffered().also { it.mark(4) }
    val zip = head.read() == 'P'.code && head.read() == 'K'.code
    head.reset()
    val title = name.substringBeforeLast('.').take(80).ifBlank { "file" }
    val files = if (zip) unpack(head) else {
        val text = (head.use { it.upTo(1_000_000) } ?: throw NotSkill("زۆر گەورەیە.", "It is too large.")).let { runCatching { it.decodeToString(throwOnInvalidSequence = true) }.getOrNull() } ?: throw NotSkill("ئەمە نە ZIP ە و نە فایلێکی دەق.", "This is neither a ZIP nor a text file.")
        // Any other text is a command: the person's own words, kept under a name.
        mapOf((if (name.equals("SKILL.md", true) || text.startsWith("---") && Regex("^name:", RegexOption.MULTILINE).containsMatchIn(text.substringBefore("\n---"))) "SKILL.md" else "$title.md") to text)
    }
    val c = if (files.size == 1 && !files.keys.single().endsWith("SKILL.md")) contents(files.keys.toList(), files.keys.single(), true) { files[it].orEmpty() } else contents(files.keys.toList(), "", true) { files[it].orEmpty() }
    return Found("", "", c.seen, files, "file/$title", c.plugins, c.servers, c.missing, c.pack, c.say, "").also { it.check() }
}

/** Only the chosen plugin. hub is asked when it lies in another repository. */
internal fun narrowed(hub: GitHub, f: Found, p: Plug, halt: Halt, /** The files of the chat, when it lies there. */ shelf: Shelf? = null): Found {
    if (p.repo.isNotEmpty()) return lookInto(hub, Spot(p.repo, p.rest), halt, p.only, p.name, false)
    val c = contents(f.paths, p.rest, f.zip != null, p.only, false) { f.zip?.get(it) ?: shelf?.at(it)?.let(shelf::open) ?: if (f.repo.isEmpty()) throw java.io.IOException(it) else hub.text(f.repo, f.sha, it, halt) }
    return Found(f.repo, f.sha, c.seen, f.zip, f.place, emptyList(), c.servers, c.missing, p.name, p.say.ifEmpty { c.say }, p.rest, f.paths, p.only).also { it.check() }
}

/** A command or an expert: a file of its own, whose head may be missing. */
internal fun order(text: String, path: String, kind: String): Skill {
    val (head, body) = parted(text)
    if (body.isEmpty()) throw NotSkill("فایلەکە بەتاڵە.", "The file is empty.")
    if (body.length > 200_000) throw NotSkill("زۆر گەورەیە.", "It is too large.")
    val name = listOf(path.substringAfterLast('/').removeSuffix(".md"), head["name"].orEmpty(), kind).map(::slug).first { it.isNotEmpty() }
    val say = head["description"].orEmpty().ifBlank { body.lineSequence().first { it.isNotBlank() }.trim(' ', '#', '*') }.replace(Regex("\\s+"), " ").trim().take(1024)
    return Skill(name, say, body, more = mapOf("kind" to kind, "hint" to head["argument-hint"].orEmpty().take(80)).filterValues { it.isNotEmpty() })
}

// ---- what the person wrote behind a command -----------------------------------------------

private val PLACE = Regex("\\\\\\$(?=\\d|ARGUMENTS)|\\\$ARGUMENTS\\[(\\d+)]|\\\$ARGUMENTS\\b|\\\$(\\d+)\\b")

/** Puts the words behind a command where its text asks for them. What has no word stays as it is. */
internal fun filled(body: String, words: String): String {
    val each = Regex("\"([^\"]*)\"|'([^']*)'|(\\S+)").findAll(words).map { m -> m.groupValues.drop(1).joinToString("") }.toList()
    return PLACE.replace(body) { m -> when {
        m.value.startsWith("\\") -> "$"
        m.value == "\$ARGUMENTS" -> words
        else -> each.getOrNull((m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() ?: -1) ?: m.value
    } }
}

/** The skills, commands and workflows that fit what stands behind the stroke, or null when the message is not such a one. */
internal fun strokes(draft: String, skills: List<Skill>, l: Lang): List<Skill>? {
    if (!draft.startsWith("/") || draft.length > 60 || draft.any { it == '\n' }) return null
    val word = draft.drop(1).lowercase().replace('_', ' ').trim()
    if (draft.drop(1).startsWith(" ") || "/" in word) return null
    fun rank(s: Skill): Int { val names = listOf(s.name, s.name.replace('-', ' '), s.title(l).lowercase()); return when { names.any { it.startsWith(word) } -> 0; names.any { word in it } -> 1; word.length > 2 && word in s.about(l).lowercase() -> 2; else -> 9 } }
    return skills.map { it to rank(it) }.filter { it.second < 9 }.sortedWith(compareBy({ it.second }, { if (it.first.own) 0 else 1 })).map { it.first }.take(40)
}

/** `/name the rest`, written in full. */
internal fun stroke(text: String, skills: List<Skill>): Pair<Skill, String>? {
    val m = Regex("^/([A-Za-z0-9][\\w:-]{0,80})(?:\\s+([\\s\\S]*))?$").find(text.trim()) ?: return null
    val s = skills.find { it.name == m.groupValues[1].substringAfterLast(':').lowercase() } ?: return null
    return s to m.groupValues[2].trim()
}

// ---- handing one on -------------------------------------------------------------------------

/** The open form of a skill again, which other programs read as well. */
internal fun Skill.written(): String = buildString {
    fun q(s: String) = com.google.gson.GsonBuilder().disableHtmlEscaping().create().toJson(s)
    append("---\nname: ").append(name).append("\ndescription: ").append(q(say)).append('\n')
    if (license.isNotEmpty()) append("license: ").append(q(license)).append('\n')
    if (quiet) append("disable-model-invocation: true\n")
    more["hint"]?.let { append("argument-hint: ").append(q(it)).append('\n') }
    val rest = more.filterKeys { it !in setOf("hint", "only", "pack", "root") && Regex("[\\w-]+").matches(it) }
    if (rest.isNotEmpty()) { append("metadata:\n"); rest.forEach { (k, v) -> append("  ").append(k).append(": ").append(q(v)).append('\n') } }
    append("---\n\n").append(body).append('\n')
}

/** One skill as an archive, or several as a plugin. */
internal fun packed(all: List<Skill>, name: String): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z ->
        fun put(path: String, text: String) { z.putNextEntry(ZipEntry(path).apply { time = 946684800000L }); z.write(text.toByteArray()); z.closeEntry() }
        val many = all.size > 1
        if (many) put("$name/$MANIFEST", JsonObject().apply { addProperty("name", name); addProperty("version", "1.0.0"); addProperty("description", all.take(5).joinToString { it.name }) }.toString())
        for (s in all) { val at = if (many) "$name/skills/${s.name}" else s.name; put("$at/SKILL.md", s.written()); s.files.forEach { (p, t) -> put("$at/$p", t) } }
    }
    return out.toByteArray()
}
