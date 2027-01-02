package org.alfa.mobile

import com.google.gson.stream.JsonReader
import java.io.File
import java.util.UUID

/** Every chat is one file in the app's private storage, written whole and replaced at once. */
internal class Chats(private val dir: File) {
    private fun file(id: String): File {
        require(UUID.fromString(id).toString() == id)
        return File(dir, "$id.json")
    }
    private fun files() = synchronized(this) {
        check(dir.isDirectory || dir.mkdirs())
        checkNotNull(dir.listFiles()).filter { it.name.endsWith(".json") }
    }

    /** Pinned first, then the latest. A damaged file is left alone and not listed. */
    fun heads(): List<Head> = files().mapNotNull { runCatching { head(it) }.getOrNull() }
        .sortedWith(compareByDescending<Head> { it.pinned }.thenByDescending { it.at })

    // The turns come last in the file, so a list of long chats reads only their beginnings.
    private fun head(file: File): Head = JsonReader(file.reader().buffered()).use { r ->
        var title = ""; var pinned = false; var at = 0L; var project = ""; var count = 0
        r.beginObject()
        while (r.hasNext()) when (r.nextName()) {
            "title" -> title = r.nextString()
            "pinned" -> pinned = r.nextBoolean()
            "at" -> at = r.nextLong()
            "project" -> project = r.nextString()
            "count" -> count = r.nextInt()
            "turns" -> break
            else -> r.skipValue()
        }
        Head(file.name.removeSuffix(".json"), project, title, pinned, at, count)
    }

    fun open(id: String): Talk? = file(id).takeIf { it.isFile }?.let { runCatching { decodeTalk(id, it.readText()) }.getOrNull() }

    fun save(talk: Talk) = synchronized(this) {
        check(dir.isDirectory || dir.mkdirs())
        replace(file(talk.id), talk.encode())
    }

    /** Only the name, the pin or the draft: the turns stay as they are on disk. */
    fun change(id: String, edit: (Talk) -> Talk) = synchronized(this) { open(id)?.let { save(edit(it)) } }

    fun delete(id: String) = synchronized(this) {
        open(id)?.turns?.flatMap { t -> t.pictures + t.shots }?.forEach { picture(it).delete() }
        check(file(id).delete() || !file(id).exists())
    }

    /** Titles first, then the words inside the chats. */
    fun search(query: String): List<Head> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return heads()
        val all = heads()
        val named = all.filter { h -> words.all { it in h.title.lowercase() } }
        return named + (all - named.toSet()).filter { h ->
            val talk = open(h.id) ?: return@filter false
            val text = talk.turns.joinToString("\n") { t -> t.ask + "\n" + t.blocks.filterIsInstance<Block.Said>().joinToString("\n") { it.text } }.lowercase()
            words.all { it in text }
        }
    }

    fun picture(name: String): File {
        require(Regex("[0-9a-f-]{36}\\.(jpg|png)").matches(name))
        return File(dir, name)
    }
    fun keep(picture: ByteArray): String {
        check(dir.isDirectory || dir.mkdirs())
        return "${UUID.randomUUID()}.${if (isPng(picture)) "png" else "jpg"}".also { File(dir, it).writeBytes(picture) }
    }

    fun clear() = heads().forEach { delete(it.id) }
}

/** A conversation as plain Markdown, for sharing or keeping. */
internal fun Talk.markdown(l: Lang): String = buildString {
    append("# ").append(title.ifBlank { l.of("چاتی نوێ", "New chat") }).append("\n")
    for (t in turns) {
        append("\n## ").append(l.of("تۆ", "You")).append("\n\n").append(t.ask.trim()).append("\n\n## ").append(l.of("ئەلفا", "Alfa"))
        if (t.sample) append(l.of(" (نموونە)", " (sample)"))
        append("\n")
        for (b in t.blocks) if (b is Block.Said && b.text.isNotBlank()) append("\n").append(b.text.trim()).append("\n")
        t.blocks.filterIsInstance<Block.Question>().forEach { append("\n").append(it.text).append("\n") }
        for (c in t.changes) append("\n- ").append(if (c.before == null) "+ " else if (c.after == null) "− " else "± ").append(c.path)
        if (t.changes.isNotEmpty()) append("\n")
    }
}

/** What Alfa was asked to remember, apart for each project. */
internal class Memories(private val dir: File) {
    private fun file(project: String): File {
        require(project == DEFAULT_PROJECT.id || UUID.fromString(project).toString() == project)
        return File(dir, "$project.txt")
    }
    fun all(project: String): List<String> = synchronized(this) {
        file(project).takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }.orEmpty()
    }
    fun add(project: String, text: String) = synchronized(this) {
        val line = text.replace(Regex("\\s+"), " ").trim()
        require(line.isNotEmpty() && line.length <= 300)
        val now = all(project)
        check(now.size < MEMORY)
        if (line !in now) write(project, now + line)
    }
    fun remove(project: String, line: String) = synchronized(this) { write(project, all(project) - line) }
    private fun write(project: String, lines: List<String>) {
        check(dir.isDirectory || dir.mkdirs())
        if (lines.isEmpty()) file(project).delete() else replace(file(project), lines.joinToString("\n"))
    }
    companion object { const val MEMORY = 60 }
}
