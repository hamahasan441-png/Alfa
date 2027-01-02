package org.alfa.mobile

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal const val MAX_FILES = 500
internal const val MAX_ARCHIVE = 64 * 1024 * 1024
private const val MAX_RECORDS = 1000 // includes explicit directories
private const val MAX_DEPTH = 16

/** text: what it holds, or the mark of a file that is not text. */
internal data class ProjectFile(val path: String, val text: String)

internal fun pathKey(name: String): String =
    Normalizer.normalize(name.uppercase(), Normalizer.Form.NFC)

internal fun checkSegment(name: String) {
    require(name.isNotBlank() && name == name.trim() && !name.endsWith('.'))
    require(name.none {
        it.isISOControl() || it in "/\\:*?\"<>|" || it in '\u202a'..'\u202e' ||
            it in '\u2066'..'\u2069' || it in "\u200e\u200f\u061c\u2028\u2029"
    })
    require(!reserved.matches(name.substringBefore('.').trimEnd().uppercase()))
}

private val reserved = Regex("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")

// All paths remain labels. Reject aliases even in parent segments, and files
// that would need to be directories on a case-insensitive filesystem.
internal class Paths {
    private val seen = mutableSetOf<String>()
    private val names = mutableMapOf<String, String>()

    fun add(path: String) {
        require(path.toByteArray().size <= 150 && Charsets.UTF_8.newEncoder().canEncode(path))
        require(seen.add(pathKey(path)))
        val parts = path.removeSuffix("/").split('/')
        require(parts.size <= MAX_DEPTH)
        var prefix = ""
        for ((i, part) in parts.withIndex()) {
            checkSegment(part)
            prefix += part
            val key = pathKey(prefix)
            if (i < parts.lastIndex || path.endsWith('/')) prefix += "/"
            require(names.getOrPut(key) { prefix } == prefix)
        }
    }
}

internal fun validateProject(files: List<ProjectFile>, export: Boolean) {
    require(files.size in 1..MAX_FILES)
    val paths = Paths()
    for (file in files) {
        paths.add(file.path)
        validate(file.path, file.text, export)
    }
}

/** bytes: what a mark stands for. */
internal fun encodeProject(files: List<ProjectFile>, bytes: (String) -> ByteArray = { throw DocumentError(Problem.TYPE) }): ByteArray {
    validateProject(files, export = true)
    require(files.sumOf { it.text.weight } <= MAX_ARCHIVE)
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        for (file in files.sortedBy { it.path }) {
            // Fixed timestamp for stable approval across picker recreation.
            zip.putNextEntry(ZipEntry(file.path).apply { time = 946684800000L })
            zip.write(if (file.text.isMark) bytes(file.text) else file.text.toByteArray())
            zip.closeEntry()
        }
    }
    return output.toByteArray().also { require(it.size <= MAX_ARCHIVE) }
}

/** keep: takes a file that is not text and gives its mark, or null when it is not what its name says. */
internal fun readProject(input: InputStream, keep: (ByteArray, Paper) -> String? = { _, _ -> null }): List<ProjectFile> {
    val bytes = requireNotNull(input.upTo(MAX_ARCHIVE))
    val length = bytes.size
    require(length >= 22)
    val records = ZipIndex(ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)).records()
    val files = mutableListOf<ProjectFile>()
    ZipInputStream(bytes.inputStream(0, length)).use { zip ->
        for (record in records) {
            val entry = requireNotNull(zip.nextEntry)
            require(entry.name == record.name)
            if (entry.isDirectory) {
                require(zip.read() == -1)
            } else {
                require(files.size < MAX_FILES)
                // Bound actual bytes even if a local header lies about size.
                val paper = Paper.of(entry.name)
                files.add(ProjectFile(entry.name, if (paper == null) readTextFile(zip) else keep(requireNotNull(zip.upTo(record.size.toInt())), paper) ?: throw DocumentError(Problem.TYPE)))
            }
            require(entry.size == record.size && entry.compressedSize == record.compressed && entry.crc == record.crc)
        }
        require(zip.nextEntry == null)
    }
    validateProject(files, export = false)
    return files.sortedBy { it.path }
}

// ZipInputStream validates the data and CRC but does not expose Unix modes
// or consult the central directory. Cross-check a bounded classic ZIP before
// inflating. No split archives, encryption, alternate path extras or ZIP64.
private class ZipIndex(private val data: ByteBuffer) {
    data class Record(val name: String, val size: Long, val compressed: Long, val crc: Long)

    private fun u16(at: Int) = data.getShort(at).toInt() and 0xffff
    private fun u32(at: Int) = data.getInt(at).toLong() and 0xffffffffL
    private fun offset(at: Int) = u32(at).also { require(it <= data.limit()) }.toInt()
    private fun name(start: Int, length: Int): String {
        require(length in 1..150 && start + length <= data.limit())
        return data.array().decodeToString(start, start + length, throwOnInvalidSequence = true)
    }

    private fun extras(start: Int, length: Int) {
        var p = start
        val end = start + length
        require(end <= data.limit())
        while (p < end) {
            require(p + 4 <= end)
            // Timestamp and numeric Unix ownership metadata only. Never applied.
            require(u16(p) in setOf(0x5455, 0x000a, 0x7875))
            p += 4 + u16(p + 2)
        }
        require(p == end)
    }

    fun records(): List<Record> {
        val end = data.limit() - 22
        require(data.getInt(end) == 0x06054b50 && u16(end + 20) == 0)
        val count = u16(end + 10)
        require(data.getInt(end + 4) == 0 && count in 1..MAX_RECORDS && count == u16(end + 8))
        val central = offset(end + 16)
        require(central + offset(end + 12) == end)
        var p = central
        var local = 0
        val paths = Paths()
        var whole = 0L
        val records = mutableListOf<Record>()
        repeat(count) {
            require(p + 46 <= end && data.getInt(p) == 0x02014b50 && u16(p + 34) == 0)
            val flags = u16(p + 8)
            val method = u16(p + 10)
            require(flags and 0x080e.inv() == 0 && (method == ZipEntry.STORED || method == ZipEntry.DEFLATED))
            val path = name(p + 46, u16(p + 28))
            paths.add(path)
            val directory = path.endsWith('/')
            val kind = u16(p + 40) and 0xf000
            require(kind == 0 || kind == (if (directory) 0x4000 else 0x8000))
            require(u16(p + 38) and 0x08 == 0 && (directory || u16(p + 38) and 0x10 == 0))
            extras(p + 46 + u16(p + 28), u16(p + 30))
            val record = Record(path, u32(p + 24), u32(p + 20), u32(p + 16))
            require(record.size <= (if (Paper.of(path) == null) LIMIT * 3 else Papers.MOST) && record.compressed <= MAX_ARCHIVE)
            whole += record.size
            require(whole <= 3L * MAX_ARCHIVE)
            if (directory) require(record.size == 0L)
            require(local == offset(p + 42) && local + 30 <= central && data.getInt(local) == 0x04034b50)
            require(flags == u16(local + 6) && method == u16(local + 8))
            require(name(local + 30, u16(local + 26)) == path)
            val extra = local + 30 + u16(local + 26)
            extras(extra, u16(local + 28))
            val bodyEnd = extra + u16(local + 28) + record.compressed.toInt()
            require(bodyEnd <= central)
            if (flags and 8 != 0) {
                require(method == ZipEntry.DEFLATED)
                val descriptor = if (data.getInt(bodyEnd) == 0x08074b50) bodyEnd + 4 else bodyEnd
                require(descriptor + 12 <= central)
                checkSizes(descriptor, record)
                local = descriptor + 12
            } else {
                checkSizes(local + 14, record)
                local = bodyEnd
            }
            records.add(record)
            p += 46 + u16(p + 28) + u16(p + 30) + u16(p + 32)
        }
        require(local == central && p == end)
        return records
    }

    private fun checkSizes(at: Int, record: Record) {
        require(u32(at) == record.crc && u32(at + 4) == record.compressed && u32(at + 8) == record.size)
    }
}
