package org.alfa.mobile

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.UUID

internal data class Entry(val id: String, val path: String)
internal data class Question(val id: String, val choices: List<Entry>)
internal data class LibraryState(val entries: List<Entry>, val pending: Question?)

internal fun readTextFile(input: InputStream, stripBom: Boolean = true): String {
    val bytes = ByteArray(LIMIT * 3 + 4)
    var n = 0
    while (n < bytes.size) {
        val count = input.read(bytes, n, bytes.size - n)
        if (count < 0) break
        require(count > 0)
        n += count
    }
    require(n < bytes.size)
    val decoded = bytes.decodeToString(0, n, throwOnInvalidSequence = true)
    val text = if (stripBom) decoded.removePrefix("\uFEFF") else decoded
    require(text.length <= LIMIT && '\u0000' !in text)
    return text
}

// A private library with immutable versions. User paths are display names only.
// Directory listing never opens the documents themselves.
internal class Library(private val dir: File) {
    private val pending = File(dir, "pending")
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private fun filename(entry: Entry) =
        File(dir, entry.id + "." + encoder.encodeToString(entry.path.toByteArray()))
    private fun entries(): List<Entry> {
        val files = checkNotNull(dir.listFiles())
        return files.filter { it.name.indexOf('.') == 36 }.map {
            val name = Base64.getUrlDecoder().decode(it.name.substringAfter('.')).decodeToString()
            Entry(it.name.take(36), name)
        }.sortedBy { it.path }
    }

    private fun replace(file: File, value: String) {
        val tmp = File.createTempFile("staging", ".tmp", dir)
        try {
            tmp.outputStream().use { it.write(value.toByteArray()); it.fd.sync() }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    private fun clear() { Files.deleteIfExists(pending.toPath()) }

    fun state(): LibraryState = synchronized(mutex) {
        check(dir.isDirectory || dir.mkdirs())
        val all = entries()
        if (!pending.exists()) return LibraryState(all, null)
        val lines = pending.readLines()
        val choices = all.filter { it.id in lines.drop(1) }
        if (choices.size < 2 || choices.map { it.id } != lines.drop(1)) {
            clear()
            return LibraryState(all, null)
        }
        LibraryState(all, Question(lines.first(), choices))
    }

    fun save(path: String, text: String) = synchronized(mutex) {
        require(path.toByteArray().size <= 150 && path.split('/').all { part ->
            part.isNotBlank() && part == part.trim() && part != "." && part != ".." &&
                part.none { it.isISOControl() || it == '\\' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
        })
        require(text.isNotBlank() && text.length <= LIMIT && '\u0000' !in text)
        val current = state()
        check(current.pending == null && current.entries.size < 32)
        require(current.entries.none { it.path == path })
        replace(filename(Entry(UUID.randomUUID().toString(), path)), text)
    }

    fun remove(entry: Entry) = synchronized(mutex) {
        val current = state()
        check(current.pending == null && entry in current.entries)
        Files.delete(filename(entry).toPath())
    }

    // Only the basename lookup can yield a question. Exact selections carry
    // the immutable entry ID so a replacement at the same path cannot be read.
    fun find(name: String): Entry? = synchronized(mutex) {
        val current = state()
        check(current.pending == null)
        val matches = current.entries.filter {
            if ('/' in name) it.path == name.removePrefix("./") else it.path.substringAfterLast('/') == name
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

    fun open(entry: Entry, answer: String? = null): String = synchronized(mutex) {
        val current = state()
        if (answer != null) {
            val question = checkNotNull(current.pending)
            check(question.id == answer && entry in question.choices)
            clear()
        } else check(current.pending == null && entry in current.entries)
        filename(entry).inputStream().use { readTextFile(it, stripBom = false) }
    }

    private companion object { val mutex = Any() }
}
