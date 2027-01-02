package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Takes everything and keeps nothing: reading a file to its end is how it is checked. */
private object Nowhere : OutputStream() { override fun write(b: Int) = Unit; override fun write(b: ByteArray, off: Int, len: Int) = Unit }

/** What a backup holds: written at its beginning, and counted again in what comes out of it. */
internal data class Kept(val at: Long, val chats: Int, val projects: Int, val files: Int, val bytes: Long)

/** Why a file cannot be restored, or a backup cannot be written. */
internal enum class Unfit {
    STRANGE, NEWER, DAMAGED, ROOM, IO;
    fun say(l: Lang) = when (this) {
        STRANGE -> l.of("ئەمە پاڵپشتێکی ئەلفا نییە.", "This is not a backup of Alfa.")
        NEWER -> l.of("ئەم پاڵپشتە بە وەشانێکی نوێتری ئەلفا کراوە. سەرەتا ئەپەکە نوێ بکەوە.", "This backup was made by a newer Alfa. Update the app first.")
        DAMAGED -> l.of("پاڵپشتەکە تەواو نییە یان تێکچووە. هیچ شتێک نەگۆڕدرا.", "The backup is incomplete or damaged. Nothing was changed.")
        ROOM -> l.of("شوێنی بەتاڵ لەسەر مۆبایلەکە بەس نییە.", "There is not enough free space on the phone.")
        IO -> l.of("فایلەکە نەخوێندرایەوە یان نەنووسرا. شوێنێکی تر تاقی بکەوە.", "The file could not be read or written. Try another place.")
    }
}
internal class Unfitting(val why: Unfit) : IOException(why.name)

/** Backing up and restoring, as the screen shows it. */
internal sealed interface Moving {
    data class Busy(val back: Boolean, val done: Long = 0, val all: Long = 0) : Moving
    /** The file is whole. Only now is the person asked whether it may replace what is here. */
    data class Ready(val kept: Kept) : Moving
    data class Done(val back: Boolean, val kept: Kept) : Moving
    data class Failed(val why: Unfit) : Moving
}

/**
 * Everything the person has made, as one ZIP file: chats with their pictures, projects, memory,
 * workflows, repository work and choices. Keys live in the Vault, which this class never sees.
 *
 * Restoring unpacks beside the real data and checks it there. Then whole folders change places,
 * and a note on disk lets the next start finish that if the phone goes off in the middle.
 */
internal class Backup(private val root: File) {
    private val area = File(root, "restore")
    private val stage = File(area, "new")
    private val note = File(area, "choices.json")
    private val go = File(area, "go")

    private fun parts() = PARTS.map { File(root, it) }.flatMap { p -> p.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).invariantSeparatorsPath to it } }.filter { (name, _) -> fits(name) }.sortedBy { it.first }

    fun write(out: OutputStream, at: Long, choices: Map<String, String>, seen: (Long, Long) -> Unit = { _, _ -> }): Kept {
        val files = parts()
        val kept = count(root, at).copy(bytes = files.sumOf { it.second.length() })
        var done = 0L
        ZipOutputStream(out.buffered(1 shl 16)).use { z ->
            fun text(name: String, o: JsonObject) { z.putNextEntry(ZipEntry(name)); z.write(o.toString().toByteArray()); z.closeEntry() }
            text(NOTE, JsonObject().apply {
                addProperty("alfa", FORMAT); addProperty("at", at); addProperty("chats", kept.chats); addProperty("projects", kept.projects); addProperty("files", kept.files); addProperty("bytes", kept.bytes)
            })
            text(CHOICES, JsonObject().apply { choices.forEach { (k, v) -> addProperty(k, v) } })
            for ((name, file) in files) {
                z.putNextEntry(ZipEntry("data/$name"))
                file.inputStream().use { done += it.copyTo(z, 1 shl 16) }
                z.closeEntry()
                seen(done, kept.bytes)
            }
        }
        return kept
    }

    /** Unpacks beside the real data, and refuses whatever is not exactly what was backed up. */
    fun open(input: InputStream, keep: Boolean = true, seen: (Long, Long) -> Unit = { _, _ -> }): Kept {
        drop()
        try {
            ZipInputStream(input.buffered(1 shl 16)).use { z ->
                val said = first(z)
                if (keep && said.bytes > area.apply { mkdirs() }.usableSpace) throw Unfitting(Unfit.ROOM)
                if (keep) PARTS.forEach { check(File(stage, it).mkdirs()) }
                val names = HashSet<String>()
                var bytes = 0L
                while (true) {
                    val e = z.nextEntry ?: break
                    if (!names.add(e.name)) throw Unfitting(Unfit.DAMAGED)
                    if (e.name == CHOICES) { val o = json(z); if (keep) replace(note, o.toString()); continue }
                    val name = e.name.removePrefix("data/")
                    if (name == e.name || !fits(name)) throw Unfitting(Unfit.DAMAGED)
                    val out = if (keep) File(stage, name).apply { parentFile!!.mkdirs() }.outputStream() else Nowhere
                    out.use { o ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) {
                            val n = z.read(buffer)
                            if (n < 0) break
                            bytes += n
                            if (bytes > said.bytes) throw Unfitting(Unfit.DAMAGED)
                            o.write(buffer, 0, n)
                        }
                    }
                    seen(bytes, said.bytes)
                }
                if (bytes != said.bytes || CHOICES !in names) throw Unfitting(Unfit.DAMAGED)
                if (keep && !Papers(File(stage, "papers")).sound()) throw Unfitting(Unfit.DAMAGED)
                if (keep && count(stage, said.at).copy(bytes = bytes) != said) throw Unfitting(Unfit.DAMAGED)
                return said
            }
        } catch (e: Exception) {
            drop()
            throw when (e) { is Unfitting -> e; is ZipException, is java.io.EOFException, is RuntimeException -> Unfitting(Unfit.DAMAGED); else -> Unfitting(Unfit.IO) }
        }
    }

    private fun first(z: ZipInputStream): Kept {
        val e = try { z.nextEntry } catch (_: ZipException) { null }
        if (e?.name != NOTE) throw Unfitting(Unfit.STRANGE)
        val o = json(z)
        if (o["alfa"].asInt > FORMAT) throw Unfitting(Unfit.NEWER)
        return Kept(o["at"].asLong, o["chats"].asInt, o["projects"].asInt, o["files"].asInt, o["bytes"].asLong)
    }
    private fun json(z: ZipInputStream): JsonObject { val b = z.readNBytesCompat(1_000_001); check(b.size <= 1_000_000); return JsonParser.parseString(b.decodeToString()).asJsonObject }

    /** Puts the checked copy in the place of what is here. */
    fun swap(keep: (Map<String, String>) -> Unit) { check(stage.isDirectory); replace(go, ""); mend(keep) }

    /** Finishes a swap that was cut off. Every step can be taken again. */
    fun mend(keep: (Map<String, String>) -> Unit) {
        if (!go.isFile) return
        for (p in PARTS) {
            val next = File(stage, p)
            if (!next.exists()) continue
            val now = File(root, p)
            if (now.exists()) { val old = File(area, "old/$p"); old.deleteRecursively(); old.parentFile!!.mkdirs(); check(now.renameTo(old)) }
            check(next.renameTo(now))
        }
        keep(JsonParser.parseString(note.readText()).asJsonObject.entrySet().associate { it.key to it.value.asString })
        check(go.delete())
    }

    /** Lets go of a copy that was not used, and of what was replaced. */
    fun drop() { if (!go.isFile) area.deleteRecursively() }

    companion object {
        private const val FORMAT = 3
        private const val NOTE = "alfa-backup.json"
        private const val CHOICES = "choices.json"
        private val PARTS = listOf("chats", "memory", "library", "projects", "flows", "exams", "skills", "servers", "repos", "papers", "bench")
        private const val ID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
        private val PLACES = Regex(
            "chats/$ID\\.(json|jpg|png)|memory/(default|$ID)\\.txt|library/($ID\\.[A-Za-z0-9_-]+)|projects/(selected|$ID/title|$ID/$ID\\.[A-Za-z0-9_-]+)|" +
                "(flows/own|exams/list|servers/list|skills/[a-z0-9][a-z0-9-]{0,63})\\.json|repos/(list\\.json|packs/[0-9a-f]{40,64}\\.zip|work/$ID/(work\\.json|$ID\\.txt))|papers/[0-9a-f]{64}\\.(${Paper.kept})|bench/(book\\.json|paper/$ID\\.(json|csv))"
        )
        /** Only what the app itself would write, at the place where it would write it. */
        private fun fits(name: String): Boolean {
            if (!PLACES.matches(name)) return false
            val file = name.substringAfterLast('/')
            if (!(name.startsWith("library/") || name.startsWith("projects/")) || file.length < 38 || file[36] != '.') return true
            return runCatching { fair(Base64.getUrlDecoder().decode(file.drop(37)).decodeToString()) }.getOrDefault(false)
        }

        /** What can be read of the data under a folder. A chat that was damaged before counts neither time. */
        private fun count(root: File, at: Long): Kept {
            val chats = Chats(File(root, "chats"))
            val store = ProjectStore(root)
            val all = store.state().projects
            Repos(File(root, "repos")).all(); Flows(File(root, "flows/own.json")).all()
            return Kept(at, chats.heads().count { chats.open(it.id) != null }, all.size - 1, all.sumOf { store.library(it).state().entries.size }, 0)
        }
    }
}
