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

internal data class LocalModel(val name: String, val size: Long, val sha: String, val verified: Boolean)
internal enum class ModelIssue { FORMAT, TARGET, SIZE, STORAGE, HASH }
internal class InvalidModel(val issue: ModelIssue) : IOException()

/**
 * Adapted from FOT @ 8b5295ab, core/p23/omega/ai/phone/PhoneModelStore.
 * A private, no-backup directory holds one model. Only the atomic switch of the
 * index publishes an import. A cancelled copy never points the reader at a partial file.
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
        val digestPattern = Regex("[0-9a-fA-F]{64}")
    }

    private val current = File(root, "active")
    fun file(model: LocalModel) = File(root, model.sha + ".litertlm")
    fun cache(model: LocalModel) = File(root, "cache-" + model.sha)

    private fun read(): LocalModel? {
        if (!current.isFile) return null
        val model = DataInputStream(current.inputStream()).use {
            LocalModel(it.readUTF(), it.readLong(), it.readUTF(), it.readBoolean())
        }
        if (!digestPattern.matches(model.sha) || model.size !in 9..LIMIT || file(model).length() != model.size)
            throw InvalidModel(ModelIssue.SIZE)
        return model
    }

    private fun tidy(active: LocalModel?) {
        val keep = listOfNotNull(current, active?.let(::file), active?.let(::cache))
        root.listFiles()?.forEach { if (it !in keep) it.deleteRecursively() }
    }

    // Keep an active model and GPU cache stable while the service reads them.
    fun <T> using(model: LocalModel, halt: Halt? = null, work: () -> T): T {
        while (!lock.tryLock(150, TimeUnit.MILLISECONDS)) halt?.check()
        try {
            halt?.check()
            if (read()?.sha != model.sha) throw Trouble(Trouble.Kind.LOCAL)
            return work()
        } finally { lock.unlock() }
    }

    // The index is published atomically. Avoid waiting for a long generation to open settings.
    fun load(): LocalModel? {
        if (!lock.tryLock()) return read()
        return try { read().also(::tidy) } finally { lock.unlock() }
    }

    fun delete() = lock.withLock {
        if (root.exists() && !root.deleteRecursively()) throw IOException()
    }

    fun install(
        displayName: String, size: Long?, expected: String, open: () -> InputStream?,
        check: () -> Unit = {}, progress: (Long) -> Unit = {}
    ): LocalModel = lock.withLock {
        val name = displayName.substringAfterLast('/').trim().replace(Regex("[\\p{Cc}\\p{Cf}]"), "")
        if (!name.endsWith(".litertlm", true) || name.length > 255) throw InvalidModel(ModelIssue.FORMAT)
        if (CHIP.containsMatchIn(name)) throw InvalidModel(ModelIssue.TARGET)
        if (expected.isNotEmpty() && !digestPattern.matches(expected)) throw InvalidModel(ModelIssue.HASH)
        if (size != null && size !in 9..LIMIT) throw InvalidModel(ModelIssue.SIZE)
        if (!root.isDirectory && !root.mkdirs()) throw IOException()
        // Reserve room for a compiled GPU copy even if the provider did not declare a size.
        val budget = (free() - SPARE) / 2
        if (budget < (size ?: 9L)) throw InvalidModel(ModelIssue.STORAGE)
        val part = File(root, "model.part")
        val index = File(root, "index.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        try {
            check()
            (open() ?: throw IOException()).buffered(64 * 1024).use { input ->
                FileOutputStream(part).use { output ->
                    input.mark(8)
                    for (ch in "LITERTLM") if (input.read() != ch.code) throw InvalidModel(ModelIssue.FORMAT)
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
                            if (free() < SPARE + count) throw InvalidModel(ModelIssue.STORAGE)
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
            FileOutputStream(index).use { output ->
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
                Files.move(index.toPath(), current.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                if (read()?.sha != sha) place.delete()
                throw e
            }
            tidy(model)
            model
        } finally {
            part.delete()
            index.delete()
        }
    }
}
