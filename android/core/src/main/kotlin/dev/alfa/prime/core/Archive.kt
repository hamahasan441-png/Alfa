package dev.alfa.prime.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object Digest {
    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
    fun of(b: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(b))
    /** One digest for a set of files: names and contents, in name order. */
    fun of(files: Map<String, ByteArray>): String = of(files.toSortedMap().entries.joinToString("\n") { "${it.key} ${of(it.value)}" }.toByteArray())
}

object Archive {
    /** Same files, same bytes: fixed order, fixed time, stored without compression. */
    fun pack(files: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in files.toSortedMap()) {
                z.putNextEntry(ZipEntry(name).apply { method = ZipEntry.STORED; size = data.size.toLong(); compressedSize = size; crc = CRC32().apply { update(data) }.value; time = 315_619_200_000L })
                z.write(data)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private class Listed(val name: String, val offset: Int, val attributes: Long)

    /** The central directory, which is what a file manager shows. */
    private fun directory(b: ByteArray): List<Listed> {
        fun u16(i: Int) = (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8)
        fun u32(i: Int) = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
        val end = (b.size - 22 downTo maxOf(0, b.size - 22 - 65535)).firstOrNull { u32(it) == 0x06054b50L } ?: throw BadMessage("ZIP_NO_DIRECTORY")
        if (end + 22 + u16(end + 20) != b.size) throw BadMessage("ZIP_TRAILING_DATA")
        var at = u32(end + 16).toInt()
        return List(u16(end + 10)) {
            if (at < 0 || at + 46 > end || u32(at) != 0x02014b50L) throw BadMessage("ZIP_BAD_DIRECTORY")
            val n = u16(at + 28); if (at + 46 + n > end) throw BadMessage("ZIP_BAD_DIRECTORY")
            Listed(Json.utf8(b.copyOfRange(at + 46, at + 46 + n)), u32(at + 42).toInt(), u32(at + 38) ushr 16).also { at += 46 + n + u16(at + 30) + u16(at + 32) }
        }.also { if (at != end) throw BadMessage("ZIP_BAD_DIRECTORY") }
    }

    /** Opens an archive that came back from outside and returns its files.
     *  Exactly [expected] at the root; anything else is an error. */
    fun open(bytes: ByteArray, expected: Set<String>, maxFile: Int = 4 * 1024 * 1024): Map<String, ByteArray> {
        val listed = directory(bytes)
        val names = listed.map { it.name }
        if (names.toSet().size != names.size) throw BadMessage("ZIP_DUPLICATE")
        if (names.any { '/' in it || '\\' in it || it == ".." }) throw BadMessage("ZIP_PATH")
        if (listed.any { (it.attributes and 0xF000L) == 0xA000L }) throw BadMessage("ZIP_LINK")
        if (names.toSet() != expected) throw BadMessage("ZIP_ENTRIES")
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name in out || e.name !in expected) throw BadMessage("ZIP_ENTRIES")
                out[e.name] = z.limited(maxFile)
            }
        }
        if (out.keys != expected) throw BadMessage("ZIP_ENTRIES")
        return out
    }

    private fun InputStream.limited(max: Int): ByteArray {
        val o = ByteArrayOutputStream(); val b = ByteArray(8192)
        while (true) { val n = read(b); if (n < 0) return o.toByteArray(); o.write(b, 0, n); if (o.size() > max) throw BadMessage("ZIP_TOO_LARGE") }
    }

    fun check(bytes: ByteArray, snapshot: Map<String, ByteArray>): Check = try {
        val back = open(bytes, snapshot.keys)
        val bad = snapshot.filter { (k, v) -> Digest.of(back.getValue(k)) != Digest.of(v) }.keys
        Check("site.zip", bad.isEmpty(), if (bad.isEmpty()) "" else "different from the preview: ${bad.joinToString()}")
    } catch (e: BadMessage) { Check("site.zip", false, e.code) } catch (e: java.io.IOException) { Check("site.zip", false, "ZIP_UNREADABLE") } catch (e: IllegalArgumentException) { Check("site.zip", false, "ZIP_UNREADABLE") }
}
