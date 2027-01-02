package org.alfa.mobile

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal data class LocalModel(val name: String, val size: Long, val sha: String, val verified: Boolean) {
    /** A GGUF file, for llama.cpp. Any other is for LiteRT-LM. */
    val gguf get() = name.endsWith(GGUF, true)
    val title get() = name.substringBeforeLast('.')
}
internal enum class ModelIssue { FORMAT, TARGET, PART, SIZE, STORAGE, HASH }
internal class InvalidModel(val issue: ModelIssue) : IOException()
private const val GGUF = ".gguf"
private const val LITERT = ".litertlm"

/**
 * Adapted from FOT @ 8b5295ab, core/p23/omega/ai/phone/PhoneModelStore.
 * A private, no-backup directory holds the models that the person imported. Each has an index of its own, and only the
 * atomic switch of that index publishes an import. A cancelled copy never points the reader at a partial file.
 */
internal class LocalModelStore(private val root: File, private val free: () -> Long = { root.usableSpace }) {
    companion object {
        private val lock = ReentrantLock(true) // Shared across screen recreation, including an import winding down.
        private const val LFM_FILE = "LFM3-1.7B_mixed_int4_ekv4096.litertlm"
        private const val LFM_SIZE = 1_441_693_696L
        private const val LFM_SHA = "662dd1c3d844081ccfaaac8ee26daf477788f08aedbc7588d52465296064de64"
        private const val LIMIT = 8L * 1024 * 1024 * 1024
        private const val SPARE = 500_000_000L
        private val CHIP = Regex("Qualcomm|Google_Tensor|MediaTek|_(SM|MT)[0-9]{4}", RegexOption.IGNORE_CASE)
        /** One piece of a model that was cut up, or the eyes of one without the rest. */
        private val PIECE = Regex("-[0-9]{5}-of-[0-9]{5}\\.gguf$|^mmproj|[-_.]mmproj", RegexOption.IGNORE_CASE)
        val digestPattern = Regex("[0-9a-fA-F]{64}")
    }

    /** The one model of earlier versions. */
    private val first = File(root, "active")
    private fun index(sha: String) = File(root, "$sha.model")
    fun file(model: LocalModel) = File(root, model.sha + if (model.gguf) GGUF else LITERT)
    fun cache(model: LocalModel) = File(root, "cache-" + model.sha)

    private fun read(index: File): LocalModel? = try {
        DataInputStream(index.inputStream()).use { LocalModel(it.readUTF(), it.readLong(), it.readUTF(), it.readBoolean()) }
            .takeIf { digestPattern.matches(it.sha) && it.size in 9..LIMIT && file(it).length() == it.size }
    } catch (_: IOException) { null }

    private fun listed(): List<Pair<File, LocalModel>> = root.listFiles().orEmpty()
        .filter { it == first || it.name.endsWith(".model") }.sortedBy { it.name }.mapNotNull { f -> read(f)?.let { f to it } }.distinctBy { it.second.sha }

    /** What no whole model belongs to is let go: cut off imports, and copies that are no longer what they were. */
    private fun tidy(): List<LocalModel> {
        val all = listed()
        val keep = all.flatMap { (f, m) -> listOf(f, file(m), cache(m)) }.toSet()
        root.listFiles()?.forEach { if (it !in keep) it.deleteRecursively() }
        return all.map { it.second }
    }

    // Keep a model and its GPU cache stable while the service reads them.
    fun <T> using(model: LocalModel, halt: Halt? = null, work: () -> T): T {
        while (!lock.tryLock(150, TimeUnit.MILLISECONDS)) halt?.check()
        try {
            halt?.check()
            if (find(model.sha) == null) throw Trouble(Trouble.Kind.LOCAL)
            return work()
        } finally { lock.unlock() }
    }

    fun find(sha: String): LocalModel? = listed().find { it.second.sha == sha }?.second

    // An index is published atomically. Avoid waiting for a long generation to open settings.
    fun all(): List<LocalModel> {
        if (!lock.tryLock()) return listed().map { it.second }.sortedBy { it.name.lowercase() }
        return try { tidy().sortedBy { it.name.lowercase() } } finally { lock.unlock() }
    }

    /** Waits until no question runs, as the file may be open. */
    fun delete(model: LocalModel) = lock.withLock {
        root.listFiles().orEmpty().filter { (it == first || it.name.endsWith(".model")) && read(it)?.sha == model.sha }.forEach { Files.delete(it.toPath()) }
        tidy()
        if (file(model).exists()) throw IOException()
    }

    fun install(
        displayName: String, size: Long?, expected: String, open: () -> InputStream?,
        check: () -> Unit = {}, progress: (Long) -> Unit = {}
    ): LocalModel = lock.withLock {
        val name = displayName.substringAfterLast('/').trim().replace(Regex("[\\p{Cc}\\p{Cf}]"), "")
        val gguf = name.endsWith(GGUF, true)
        if (!gguf && !name.endsWith(LITERT, true) || name.length > 255) throw InvalidModel(ModelIssue.FORMAT)
        if (gguf && PIECE.containsMatchIn(name)) throw InvalidModel(ModelIssue.PART)
        if (!gguf && CHIP.containsMatchIn(name)) throw InvalidModel(ModelIssue.TARGET)
        if (expected.isNotEmpty() && !digestPattern.matches(expected)) throw InvalidModel(ModelIssue.HASH)
        if (size != null && size !in 9..LIMIT) throw InvalidModel(ModelIssue.SIZE)
        if (!root.isDirectory && !root.mkdirs()) throw IOException()
        // Reserve room for a compiled GPU copy even if the provider did not declare a size. A GGUF file is read as it is.
        val budget = (free() - SPARE) / if (gguf) 1 else 2
        if (budget < (size ?: 9L)) throw InvalidModel(ModelIssue.STORAGE)
        val part = File(root, "model.part")
        val note = File(root, "index.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        try {
            check()
            (open() ?: throw IOException()).buffered(64 * 1024).use { input ->
                FileOutputStream(part).use { output ->
                    input.mark(8)
                    for (ch in if (gguf) "GGUF" else "LITERTLM") if (input.read() != ch.code) throw InvalidModel(ModelIssue.FORMAT)
                    input.reset()
                    val buffer = ByteArray(1024 * 1024)
                    var reported = 0L
                    while (true) {
                        check()
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                        if (count > (size ?: LIMIT)) throw InvalidModel(ModelIssue.SIZE)
                        if (count > budget) throw InvalidModel(ModelIssue.STORAGE)
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                        if (count - reported >= 8 * 1024 * 1024) {
                            if (free() < SPARE + (if (gguf) 0 else count)) throw InvalidModel(ModelIssue.STORAGE)
                            progress(count)
                            reported = count
                        }
                    }
                    output.fd.sync()
                }
            }
            if (count < 9 || (size != null && size != count)) throw InvalidModel(ModelIssue.SIZE)
            val sha = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            if (name.equals(LFM_FILE, true) && (sha != LFM_SHA || count != LFM_SIZE)) throw InvalidModel(ModelIssue.HASH)
            if (expected.isNotEmpty() && !expected.equals(sha, true)) throw InvalidModel(ModelIssue.HASH)
            val model = LocalModel(name, count, sha, sha == LFM_SHA || expected.isNotEmpty())
            FileOutputStream(note).use { output ->
                DataOutputStream(output).apply {
                    writeUTF(name)
                    writeLong(count)
                    writeUTF(sha)
                    writeBoolean(model.verified)
                    flush()
                }
                output.fd.sync()
            }
            check()
            val place = file(model)
            Files.move(part.toPath(), place.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            try {
                Files.move(note.toPath(), index(sha).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                if (find(sha) == null) place.delete()
                throw e
            }
            tidy()
            model
        } finally {
            part.delete()
            note.delete()
        }
    }
}
