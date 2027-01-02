package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.UUID
import java.util.zip.ZipFile

/** The largest text file that is read or written, in bytes. */
private const val TEXT = 1_000_000

private fun text(bytes: ByteArray): String? = if (bytes.any { it == 0.toByte() }) null else
    runCatching { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()

/**
 * One commit, kept as the archive GitHub sent and never unpacked, so no name inside
 * it can reach another place on the phone. Nothing ever writes to it.
 */
internal class Pack(file: File, private val papers: Papers? = null) : AutoCloseable {
    private val zip = ZipFile(file)
    // GitHub puts everything in one folder named after the commit.
    private val files = zip.entries().asSequence().filter { !it.isDirectory && '/' in it.name }.associateBy { it.name.substringAfter('/') }
    val paths: Set<String> get() = files.keys
    fun size(path: String) = files[path]?.size ?: 0
    /** The mark of a PDF, a Word file or a picture. null for a program or a very large file. */
    fun read(path: String): String? {
        val e = files[path] ?: return null
        Paper.of(path)?.let { kind -> return if (papers == null || e.size > Papers.MOST) null else zip.getInputStream(e).use { it.upTo(Papers.MOST) }?.let { papers.keep(it, kind) } }
        if (e.size > TEXT) return null
        val bytes = zip.getInputStream(e).use { it.readNBytesCompat(TEXT + 1) }
        return if (bytes.size > TEXT) null else text(bytes)
    }
    override fun close() = zip.close()
}

/** What one chat has done to a repository: where it began, and what GitHub already has. */
internal data class Work(
    val repo: String, val from: String, val base: String, val branch: String = "", val head: String = "", val pull: Int = 0, val url: String = "",
    /** Path to the ID of its new text, or "" where the file is deleted. sent: the same, as GitHub has it. */
    val files: Map<String, String> = emptyMap(), val sent: Map<String, String> = emptyMap()
) {
    fun encode(): String = JsonObject().apply {
        fun map(m: Map<String, String>) = JsonObject().apply { m.forEach { (k, v) -> addProperty(k, v) } }
        addProperty("repo", repo); addProperty("from", from); addProperty("base", base); addProperty("branch", branch); addProperty("head", head); addProperty("pull", pull); addProperty("url", url)
        add("files", map(files)); add("sent", map(sent))
    }.toString()
    companion object {
        fun decode(text: String): Work = JsonParser.parseString(text).asJsonObject.let { o ->
            fun map(key: String) = o.getAsJsonObject(key).entrySet().associate { it.key to it.value.asString }
            fun s(key: String) = o[key].asString
            Work(s("repo"), s("from"), s("base"), s("branch"), s("head"), o["pull"].asInt, s("url"), map("files"), map("sent"))
        }
    }
}

/** The repository as one chat sees it: a commit, with this chat's own changes over it. */
internal class Branch(private val dir: File, private val packs: (String) -> Pack) : Shelf {
    override val lock = Any()
    override val strict get() = false
    private val note = File(dir, "work.json")
    @Volatile var work = Work.decode(note.readText()); private set
    private var pack = packs(work.base)

    private fun save(next: Work) { replace(note, next.encode()); work = next }
    fun change(edit: (Work) -> Work) = synchronized(lock) { save(edit(work)) }
    private fun body(id: String) = File(dir, UUID.fromString(id).toString() + ".txt")

    override fun entries(): List<Entry> = synchronized(lock) {
        val mine = work.files
        ((pack.paths - mine.keys).map { Entry(work.base, it) } + mine.filter { it.value.isNotEmpty() }.map { Entry(it.value, it.key) }).sortedBy { it.path }
    }
    override fun at(path: String): Entry? = synchronized(lock) {
        val p = path.removePrefix("./").trimStart('/')
        when (val id = work.files[p]) { null -> if (p in pack.paths) Entry(work.base, p) else null; "" -> null; else -> Entry(id, p) }
    }
    fun size(path: String): Long = synchronized(lock) { work.files[path]?.takeIf { it.isNotEmpty() }?.let { body(it).let { f -> if (f.length() < 200) f.readText().let { s -> if (s.isMark) s.weight else f.length() } else f.length() } } ?: pack.size(path) }

    private fun text(path: String, id: String?): String? = when (id) { null -> pack.read(path); "" -> null; else -> body(id).readText() }

    override fun open(entry: Entry): String = synchronized(lock) {
        check(at(entry.path) == entry)
        text(entry.path, work.files[entry.path]) ?: throw java.io.IOException("${entry.path} is not a kind of file that can be read here, or is too large")
    }

    override fun put(path: String, text: String): String? = synchronized(lock) {
        val p = path.removePrefix("./").trimStart('/')
        require(p.length <= 400 && p.split('/').all { s -> s.isNotBlank() && s != "." && s != ".." && !s.equals(".git", true) && s.none { it.isISOControl() || it == '\\' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' } })
        require(suits(p, text) && Charsets.UTF_8.newEncoder().canEncode(text) && text.toByteArray().size <= TEXT)
        // A file cannot stand where a folder is, or inside another file.
        val now = entries()
        val parents = generateSequence(p.substringBeforeLast('/', "")) { it.substringBeforeLast('/', "") }.takeWhile { it.isNotEmpty() }.toSet()
        require(now.none { it.path in parents || it.path.startsWith("$p/") })
        val before = at(p)?.let(::open)
        check(p in work.files || work.files.size < CHANGES)
        write(p, text)
        before
    }
    private fun write(path: String, text: String) {
        // Back to how the commit has it: then it is no change at all.
        if (path in pack.paths && pack.read(path) == text) { save(work.copy(files = work.files - path)); return }
        val id = UUID.randomUUID().toString()
        replace(body(id), text)
        save(work.copy(files = work.files + (path to id)))
    }

    override fun remove(entry: Entry) = synchronized(lock) {
        check(at(entry.path) == entry)
        save(work.copy(files = if (entry.path in pack.paths) work.files + (entry.path to "") else work.files - entry.path))
    }

    /** What GitHub does not have yet. */
    fun pending(): List<Change> = synchronized(lock) {
        (work.files.keys + work.sent.keys).filter { work.files[it] != work.sent[it] }.sorted().map { p -> Change(p, text(p, work.sent[p]), text(p, work.files[p])) }.filter { it.before != it.after }
    }
    /** GitHub has the files as they were in at, and the branch points at head. What changed since stays pending. */
    fun sent(at: Work, head: String) = synchronized(lock) { save(work.copy(head = head, sent = at.files)) }

    /**
     * Moves this chat onto a later commit of its branch. Files that only the other side
     * changed are taken over, files that only this chat changed stay. clash: changed by both.
     * mine null: nothing is done when there is a clash, and the clashing paths come back.
     */
    fun follow(sha: String, mine: Boolean?): List<String> = synchronized(lock) {
        val next = packs(sha)
        val open = pending()
        val clash = open.filter { c -> next.read(c.path) != c.before && next.read(c.path) != c.after }.map { it.path }
        if (clash.isNotEmpty() && mine == null) return clash
        val keep = open.filter { mine == true || it.path !in clash }
        pack = next
        save(work.copy(base = sha, head = sha, files = emptyMap(), sent = emptyMap()))
        keep.forEach { c -> if (c.after != null) write(c.path, c.after) else if (c.path in pack.paths) save(work.copy(files = work.files + (c.path to ""))) }
        clash
    }

    fun tidy() = synchronized(lock) { val used = (work.files.values + work.sent.values).toSet(); dir.listFiles()?.filter { it.name.endsWith(".txt") && it.name.removeSuffix(".txt") !in used }?.forEach { it.delete() } }

    companion object {
        const val CHANGES = 300
        fun start(dir: File, work: Work) { check(dir.isDirectory || dir.mkdirs()); replace(File(dir, "work.json"), work.encode()) }
    }
}

/** The repositories that were opened, their commits, and each chat's branch. */
internal class Repos(private val root: File, private val papers: Papers? = null) {
    private val list = File(root, "list.json")
    private val packs = HashMap<String, Pack>()
    private val open = HashMap<String, Branch>()

    fun all(): List<Repo> = synchronized(this) {
        if (!list.isFile) return emptyList()
        runCatching {
            JsonParser.parseString(list.readText()).asJsonArray.map { it.asJsonObject }.map { Repo(it["number"].asLong, it["name"].asString, it["private"].asBoolean, it["branch"].asString, it["size"].asLong, it["push"].asBoolean) }
        }.getOrDefault(emptyList())
    }
    fun find(id: String) = all().find { it.id == id }

    /** The one used last comes first. */
    fun add(repo: Repo) = synchronized(this) { write(listOf(repo) + all().filter { it.number != repo.number }) }
    private fun write(repos: List<Repo>) {
        check(root.isDirectory || root.mkdirs())
        replace(list, JsonArray().apply { repos.take(50).forEach { r -> add(JsonObject().apply { addProperty("number", r.number); addProperty("name", r.name); addProperty("private", r.private); addProperty("branch", r.branch); addProperty("size", r.size); addProperty("push", r.push) }) } }.toString())
    }

    private fun file(sha: String): File { require(Regex("[0-9a-f]{40,64}").matches(sha)); return File(File(root, "packs").apply { check(isDirectory || mkdirs()) }, "$sha.zip") }
    fun has(sha: String) = file(sha).isFile
    /** Brings a commit to the phone once; every chat that starts from it shares it. */
    fun fetch(hub: GitHub, repo: Repo, sha: String, halt: Halt, seen: (Long) -> Unit = {}) {
        if (has(sha)) return
        hub.download(repo.name, sha, file(sha), halt, seen)
        runCatching { Pack(file(sha)).close() }.onFailure { file(sha).delete(); throw Trouble(Trouble.Kind.GITHUB, "The download was damaged.") }
    }
    private fun pack(sha: String): Pack = synchronized(packs) { packs.getOrPut(sha) { Pack(file(sha), papers) } }

    private fun dir(chat: String): File { require(UUID.fromString(chat).toString() == chat); return File(File(root, "work"), chat) }
    /** The commit a chat stands on. */
    fun base(chat: String): String? = File(dir(chat), "work.json").takeIf { it.isFile }?.let { Work.decode(it.readText()).base }
    /** The branch of a chat, one object for everyone who works on it. null: the chat has not begun. */
    fun branch(chat: String): Branch? = synchronized(open) {
        open[chat] ?: if (!File(dir(chat), "work.json").isFile) null else Branch(dir(chat), ::pack).also { open[chat] = it }
    }
    fun begin(chat: String, repo: Repo, from: String, sha: String): Branch = synchronized(open) {
        branch(chat) ?: run { Branch.start(dir(chat), Work(repo.id, from, sha)); branch(chat)!! }
    }
    /** A copy of a chat goes on from the same files, on a branch of its own. */
    fun copy(from: String, to: String) = synchronized(open) {
        val b = branch(from) ?: return
        synchronized(b.lock) {
            dir(from).copyRecursively(dir(to), overwrite = true)
            Branch.start(dir(to), b.work.copy(branch = "", head = "", pull = 0, url = "", sent = emptyMap()))
        }
    }
    fun drop(chat: String) = synchronized(open) { open.remove(chat); dir(chat).deleteRecursively() }

    /** The folder was replaced: nothing that was open before is true any more. */
    fun reset() = synchronized(open) { open.clear(); synchronized(packs) { packs.values.forEach { it.close() }; packs.clear() } }

    /** Lets go of commits that no chat stands on any more. */
    fun tidy(chats: Set<String>) = synchronized(open) {
        File(root, "work").listFiles()?.forEach { if (it.name !in chats) drop(it.name) else runCatching { branch(it.name)?.tidy() } }
        val used = File(root, "work").listFiles().orEmpty().mapNotNull { f -> runCatching { Work.decode(File(f, "work.json").readText()).base }.getOrNull() }.toSet()
        File(root, "packs").listFiles()?.forEach { f -> val sha = f.name.removeSuffix(".zip"); if (sha !in used) { synchronized(packs) { packs.remove(sha)?.close() }; f.delete() } }
    }
}

/** A name for a branch that says what it is about, in letters every tool accepts. */
internal fun branchName(title: String, chat: String): String {
    val words = title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-')
    return "alfa/" + (if (words.isEmpty()) "work" else words) + "-" + chat.take(6)
}
