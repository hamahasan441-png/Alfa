package org.alfa.mobile

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalModelStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val dir by lazy { File(temp.root, "private") }
    private var free = 12_000_000_000L
    private fun store() = LocalModelStore(dir) { free }
    private val bytes = "LITERTLMnot-a-real-model".toByteArray()
    private fun digest(data: ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private fun install(
        data: ByteArray = bytes, name: String = "weights.litertlm",
        size: Long? = data.size.toLong(), sha: String = ""
    ) = store().install(name, size, sha, { ByteArrayInputStream(data) })

    @Test fun fragmentedReadsAndRestart() {
        val source = object : ByteArrayInputStream(bytes) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(1, len))
        }
        val model = store().install("../weights.litertlm", null, digest(bytes).uppercase(), { source })
        assertEquals("weights.litertlm", model.name)
        assertTrue(model.verified)
        assertEquals(model, store().load())
        assertArrayEquals(bytes, store().file(model).readBytes())
        store().file(model).appendText("changed")
        assertThrows(InvalidModel::class.java) { store().load() }
    }

    @Test fun failedReplacementDoesNotPublishOrLoseThePreviousModel() {
        val old = install()
        assertFalse(old.verified)
        fun refused(issue: ModelIssue, block: () -> Unit) {
            assertEquals(issue, assertThrows(InvalidModel::class.java) { block() }.issue)
            assertFalse(File(dir, "model.part").exists())
            assertEquals(old, store().load())
        }
        refused(ModelIssue.FORMAT) { install(name = "bad.gguf") }
        refused(ModelIssue.FORMAT) { install(data = "<html>missing</html>".toByteArray()) }
        refused(ModelIssue.TARGET) { install(name = "model_SM8850.litertlm") }
        refused(ModelIssue.HASH) { install(sha = "a".repeat(64)) }
        refused(ModelIssue.HASH) { install(name = "LFM3-1.7B_mixed_int4_ekv4096.litertlm") }
        refused(ModelIssue.SIZE) { install(size = bytes.size + 1L) }
        refused(ModelIssue.SIZE) { install(size = bytes.size - 1L) }
        refused(ModelIssue.SIZE) { install(size = Long.MAX_VALUE) }
        free = 500_000_022L
        refused(ModelIssue.STORAGE) { install() }
        refused(ModelIssue.STORAGE) { install(size = null) }
    }

    @Test fun cancelledAndBrokenStreamsAreCleanedUp() {
        val old = install()
        assertThrows(IOException::class.java) {
            store().install("new.litertlm", null, "", { object : InputStream() {
                override fun read(): Int = throw IOException()
            } })
        }
        var checks = 0
        assertThrows(CancellationException::class.java) {
            store().install("new.litertlm", null, "", { ByteArrayInputStream(bytes) },
                check = { if (++checks > 2) throw CancellationException() })
        }
        assertFalse(File(dir, "model.part").exists())
        File(dir, "model.part").writeText("abandoned")
        assertEquals(old, store().load())
        assertFalse(File(dir, "model.part").exists())
    }

    @Test fun replacementAndDeletionAlsoRemoveTheCompiledCopy() {
        val old = install()
        store().cache(old).mkdirs()
        File(store().cache(old), "compiled").writeText("data")
        val fresh = install(data = bytes + 1.toByte())
        assertFalse(store().file(old).exists())
        assertFalse(store().cache(old).exists())
        assertEquals(fresh, store().load())
        store().delete()
        assertNull(store().load())
        assertFalse(dir.exists())
    }

    @Test fun anAgentCannotSilentlySwitchModels() {
        val old = install()
        val replacement = install(bytes + byteArrayOf(1))
        assertEquals(Trouble.Kind.LOCAL, assertThrows(Trouble::class.java) {
            store().using(old) { fail("Unexpected inference") }
        }.kind)
        assertEquals("ok", store().using(replacement) { "ok" })
    }

    @Test fun queuedGenerationCanStopWithoutStoppingTheOwner() {
        val model = install()
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            store().using(model) {
                val waiting = Halt()
                val job = pool.submit<Boolean> {
                    try { store().using(model, waiting) { false } } catch (_: Stopped) { true }
                }
                waiting.stop()
                assertTrue(job.get(3, java.util.concurrent.TimeUnit.SECONDS))
                assertEquals(model, store().load())
            }
        } finally { pool.shutdownNow() }
    }
}
