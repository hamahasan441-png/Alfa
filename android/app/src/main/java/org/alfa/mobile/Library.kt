package org.alfa.mobile

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.Normalizer
import java.util.Base64
import java.util.UUID

/** id changes with every new text, so an ID seen earlier never stands for a later version. */
internal data class Entry(val id: String, val path: String)

/** The files one chat works on: a project kept in the app, or one branch of a GitHub repository. */
internal interface Shelf {
    /** Held from reading a file to writing it, so two agents cannot do both at once. */
    val lock: Any
    /** JSON and CSV were parsed in full before they were stored. */
    val strict: Boolean
    fun entries(): List<Entry>
    fun at(path: String): Entry?
    fun open(entry: Entry): String
    /** Writes a file whether or not it exists and returns what was there. */
    fun put(path: String, text: String): String?
    fun remove(entry: Entry)
}
internal data class Question(val id: String, val choices: List<Entry>)
internal data class LibraryState(val entries: List<Entry>, val pending: Question?)

internal fun replace(file: File, value: String) {
    val tmp = File.createTempFile("staging", ".tmp", file.parentFile)
    try {
        tmp.outputStream().use { it.write(value.toByteArray()); it.fd.sync() }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally { tmp.delete() }
}

/** A name that a file of a project may have: short, without tricks, and inside its folder. */
internal fun fair(path: String) = Charsets.UTF_8.newEncoder().canEncode(path) && path.toByteArray().size <= 150 && path.split('/').all { part ->
    part.isNotBlank() && part == part.trim() && part != "." && part != ".." &&
        part.none { it.isISOControl() || it == '\\' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
}

// A private library with immutable versions. User paths are display names only.
// Directory listing never opens the documents themselves.
internal class Library(private val dir: File, private val project: Boolean = false) : Shelf {
    override val lock get() = mutex
    override val strict get() = true
    override fun entries() = state().entries
    override fun open(entry: Entry) = open(entry, null)
    private val pending = File(dir, "pending")
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private fun filename(entry: Entry) =
        File(dir, entry.id + "." + encoder.encodeToString(entry.path.toByteArray()))
    private fun listed(): List<Entry> {
        val files = checkNotNull(dir.listFiles())
        return files.filter { it.name.indexOf('.') == 36 }.map {
            val name = Base64.getUrlDecoder().decode(it.name.substringAfter('.')).decodeToString()
            Entry(it.name.take(36), name)
        }.sortedBy { it.path }
    }

    private fun clear() { Files.deleteIfExists(pending.toPath()) }

    fun state(): LibraryState = synchronized(mutex) {
        check(dir.isDirectory || (!project && dir.mkdirs()))
        val all = listed()
        if (!pending.exists()) return LibraryState(all, null)
        val lines = pending.readLines()
        val choices = all.filter { it.id in lines.drop(1) }
        if (choices.size < 2 || choices.map { it.id } != lines.drop(1)) {
            clear()
            return LibraryState(all, null)
        }
        LibraryState(all, Question(lines.first(), choices))
    }

    private fun canonical(path: String) = Normalizer.normalize(path, Normalizer.Form.NFC)

    fun save(path: String, text: String) = synchronized(mutex) {
        require(fair(path))
        require(Charsets.UTF_8.newEncoder().canEncode(text) && text.isNotBlank() && text.length <= LIMIT && suits(path, text))
        val current = state()
        check(current.pending == null && current.entries.size < MAX_FILES)
        if (project) {
            val paths = Paths()
            current.entries.forEach { paths.add(it.path) }
            paths.add(path)
            validate(path, text, export = false)
        }
        val key = canonical(path)
        require(current.entries.none { canonical(it.path) == key })
        replace(filename(Entry(UUID.randomUUID().toString(), path)), text)
    }

    /**
     * The new text gets a new ID first, so nothing that chose the old version can read
     * this one, and a crash between the two steps leaves the old text whole.
     */
    override fun put(path: String, text: String): String? = synchronized(mutex) {
        validate(path, text, export = false)
        val old = state().entries.find { canonical(it.path) == canonical(path) } ?: run { save(path, text); return null }
        check(state().pending == null)
        val before = open(old)
        val next = Entry(UUID.randomUUID().toString(), old.path)
        Files.move(filename(old).toPath(), filename(next).toPath(), StandardCopyOption.ATOMIC_MOVE)
        replace(filename(next), text)
        before
    }

    /** The file at exactly this path. Never asks which one was meant. */
    override fun at(path: String): Entry? = state().entries.find { canonical(it.path) == canonical(path.removePrefix("./").trimStart('/')) }

    override fun remove(entry: Entry) = synchronized(mutex) {
        val current = state()
        check(current.pending == null && entry in current.entries)
        Files.delete(filename(entry).toPath())
    }

    // Only the basename lookup can yield a question. Exact selections carry
    // the immutable entry ID so a replacement at the same path cannot be read.
    fun find(name: String): Entry? = synchronized(mutex) {
        val current = state()
        check(current.pending == null)
        val key = canonical(name.removePrefix("./"))
        val matches = current.entries.filter {
            canonical(if ('/' in name) it.path else it.path.substringAfterLast('/')) == key
        }
        require(matches.isNotEmpty())
        if (matches.size == 1) return matches.single()
        replace(pending, (listOf(UUID.randomUUID().toString()) + matches.map { it.id }).joinToString("\n"))
        null
    }

    fun cancel(id: String) = synchronized(mutex) {
        check(state().pending?.id == id)
        clear()
    }

    fun open(entry: Entry, answer: String?): String = synchronized(mutex) {
        val current = state()
        if (answer != null) {
            val question = checkNotNull(current.pending)
            check(question.id == answer && entry in question.choices)
            clear()
        } else check(current.pending == null && entry in current.entries)
        filename(entry).let { f -> if (f.length() < 200) f.readText().takeIf { it.isMark }?.let { return it }; f.inputStream().use { readTextFile(it) } }
    }

    companion object { val mutex = Any() }
}

/** One locked snapshot of the final project state. A document mark checks the stored reference only. */
internal fun Shelf.readBack(changes: List<Change>, halt: Halt): Map<String, Boolean> = synchronized(lock) {
    changes.filterNot { it.undone }.associate { change ->
        halt.check()
        val matches = try {
            val entry = at(change.path)
            if (change.after == null) entry == null else entry != null && open(entry) == change.after
        } catch (e: Stopped) {
            throw e
        } catch (_: Exception) {
            false
        }
        change.path to matches
    }
}
