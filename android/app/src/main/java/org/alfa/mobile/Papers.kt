package org.alfa.mobile

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Files that are not text and that a project, a chat or a run may hold. */
internal enum class Paper(val ending: String, val mime: String, private vararg val starts: String) {
    PDF("pdf", "application/pdf", "%PDF-"),
    WORD("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "PK\u0003\u0004"),
    PNG("png", "image/png", "\u0089PNG"), JPG("jpg", "image/jpeg", "\u00ff\u00d8\u00ff"),
    GIF("gif", "image/gif", "GIF8"), WEBP("webp", "image/webp", "RIFF"),
    /** Made from files of a project. One that a person brings is unpacked, and not kept whole. */
    ZIP("zip", "application/zip", "PK\u0003\u0004", "PK\u0005\u0006");

    val picture get() = this != PDF && this != WORD && this != ZIP
    /** By what stands at the beginning, never by the name alone. A PDF may have a little before it. */
    fun fits(bytes: ByteArray): Boolean {
        fun at(i: Int, s: String) = i + s.length <= bytes.size && s.indices.all { bytes[i + it] == s[it].code.toByte() }
        return if (this == PDF) (0..minOf(1024, bytes.size)).any { at(it, starts[0]) } else starts.any { at(0, it) }
    }
    companion object {
        fun of(path: String): Paper? = path.substringAfterLast('.', "").lowercase().let { e -> if (e == "jpeg") JPG else entries.find { it.ending == e } }
        fun typed(mime: String?): Paper? = entries.find { it.mime == mime?.substringBefore(';')?.trim()?.lowercase() }
        val kept = entries.joinToString("|") { it.ending }
    }
}

/**
 * What stands for such a file wherever a text could: its fingerprint, kind and size behind a character that no text
 * may hold. So a change, its undo, a copy for a helper and a branch treat it like any other file.
 */
private val MARK = Regex("\u0000([0-9a-f]{64})\\.(${Paper.kept}) (\\d{1,9})")
internal val String.isMark get() = startsWith('\u0000') && MARK.matches(this)
internal val String.paper: Paper? get() = if (startsWith('\u0000')) MARK.matchEntire(this)?.let { m -> Paper.entries.find { it.ending == m.groupValues[2] } } else null
/** Bytes of the file that a mark stands for. */
internal val String.weight: Long get() = MARK.matchEntire(this)?.groupValues?.get(3)?.toLong() ?: 0
/** Whether text may be kept under this name: a mark of the same kind for a paper, and no mark for anything else. */
internal fun suits(path: String, text: String) = Paper.of(path) == text.paper && (text.paper != null || '\u0000' !in text)

internal fun size(bytes: Long): String = if (bytes < 1000) "$bytes B" else if (bytes < 1_000_000) "${(bytes + 500) / 1000} KB" else if (bytes < 1_000_000_000) "%.1f MB".format(java.util.Locale.ROOT, bytes / 1e6) else "%.1f GB".format(java.util.Locale.ROOT, bytes / 1e9)

/** Each such file once, under its fingerprint. What is written here never changes. */
internal class Papers(private val dir: File) {
    private fun name(mark: String) = (MARK.matchEntire(mark) ?: throw IOException("That is not such a file.")).let { "${it.groupValues[1]}.${it.groupValues[2]}" }
    fun file(mark: String): File = File(dir, name(mark)).also { if (!it.isFile) throw IOException("The file is no longer on this phone.") }
    fun bytes(mark: String): ByteArray = file(mark).readBytes()

    /** Keeps the bytes and gives their mark. null: this is not such a file, or it is too large. */
    fun keep(bytes: ByteArray, kind: Paper): String? {
        if (bytes.isEmpty() || bytes.size > MOST || !kind.fits(bytes)) return null
        val name = "${hash(bytes)}.${kind.ending}"
        check(dir.isDirectory || dir.mkdirs())
        val at = File(dir, name)
        // Used again: it must not look forgotten.
        if (at.isFile && at.length() == bytes.size.toLong()) at.setLastModified(System.currentTimeMillis())
        else {
            val tmp = File.createTempFile("staging", ".tmp", dir)
            try { tmp.outputStream().use { it.write(bytes); it.fd.sync() }; check(tmp.renameTo(at)) } finally { tmp.delete() }
        }
        return "\u0000$name ${bytes.size}"
    }

    /** Lets go of what nothing names any more. Younger ones may belong to work that is not written down yet. */
    fun tidy(places: Sequence<File>, now: Long = System.currentTimeMillis()) {
        val all = dir.listFiles().orEmpty().filter { now - it.lastModified() > 86_400_000 }
        if (all.isEmpty()) return
        val used = HashSet<String>()
        // A chat writes the character before a name as an escape, so only the name itself is looked for.
        places.filter { it.isFile }.forEach { f -> f.useLines { lines -> lines.forEach { line -> if ('.' in line) NAME.findAll(line).forEach { used += it.value } } } }
        all.forEach { if (it.name !in used && now - it.lastModified() > 86_400_000) it.delete() }
    }

    /** Whether each file is what its name says, as after a restore. */
    fun sound() = dir.listFiles().orEmpty().all { f -> Regex("[0-9a-f]{64}\\.(${Paper.kept})").matches(f.name) && f.length() <= MOST && hash(f.readBytes()) == f.name.take(64) }

    companion object {
        const val MOST = 20_000_000
        private val NAME = Regex("[0-9a-f]{64}\\.(${Paper.kept})")
        private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

/** At most this many bytes, or null when there are more. */
internal fun java.io.InputStream.upTo(most: Int): ByteArray? = readNBytesCompat(most + 1).takeIf { it.size <= most }
