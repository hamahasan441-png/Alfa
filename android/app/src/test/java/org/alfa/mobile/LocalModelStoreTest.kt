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
        assertEquals(listOf(model), store().all())
        assertArrayEquals(bytes, store().file(model).readBytes())
        // A copy that is no longer what was imported is never opened.
        store().file(model).appendText("changed")
        assertNull(store().find(model.sha))
        assertEquals(emptyList<LocalModel>(), store().all())
        assertFalse(store().file(model).exists())
    }

    @Test fun failedReplacementDoesNotPublishOrLoseThePreviousModel() {
        val old = install()
        assertFalse(old.verified)
        fun refused(issue: ModelIssue, block: () -> Unit) {
            assertEquals(issue, assertThrows(InvalidModel::class.java) { block() }.issue)
            assertFalse(File(dir, "model.part").exists())
            assertEquals(listOf(old), store().all())
        }
        refused(ModelIssue.FORMAT) { install(name = "bad.gguf") }
        refused(ModelIssue.FORMAT) { install(data = "<html>missing</html>".toByteArray()) }
        refused(ModelIssue.FORMAT) { install(data = gguf, name = "weights.litertlm") }
        refused(ModelIssue.FORMAT) { install(data = gguf, name = "weights.bin") }
        refused(ModelIssue.PART) { install(data = gguf, name = "Big-Q4_K_M-00001-of-00003.gguf") }
        refused(ModelIssue.PART) { install(data = gguf, name = "mmproj-model-f16.gguf") }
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
        assertEquals(listOf(old), store().all())
        assertFalse(File(dir, "model.part").exists())
    }

    private val gguf = "GGUFnot-a-real-model".toByteArray()

    @Test fun severalModelsLiveBesideEachOtherAndGoAlone() {
        val one = install()
        store().cache(one).mkdirs()
        File(store().cache(one), "compiled").writeText("data")
        val two = install(data = gguf, name = "Qwen3-0.6B-Q4_K_M.GGUF", sha = digest(gguf))
        assertTrue(two.gguf && two.verified)
        assertFalse(one.gguf)
        assertEquals("Qwen3-0.6B-Q4_K_M", two.title)
        assertEquals(two.sha + ".gguf", store().file(two).name)
        assertEquals(listOf(two, one), store().all())
        assertEquals(one, store().find(one.sha))
        assertTrue(File(store().cache(one), "compiled").exists())
        // The same file under another name is the same model.
        val again = install(data = gguf, name = "other.gguf")
        assertEquals(two.sha, again.sha)
        assertEquals(listOf(again, one), store().all())
        store().delete(one)
        assertEquals(listOf(again), store().all())
        assertFalse(store().file(one).exists())
        assertFalse(store().cache(one).exists())
        store().delete(again)
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test fun theModelOfAnEarlierVersionStays() {
        val old = install()
        assertTrue(File(dir, "${old.sha}.model").renameTo(File(dir, "active")))
        assertEquals(listOf(old), store().all())
        val two = install(data = gguf, name = "two.gguf")
        assertEquals(listOf(two, old), store().all())
        store().delete(old)
        assertEquals(listOf(two), store().all())
    }

    @Test fun aGgufFileNeedsNoRoomForACompiledCopy() {
        free = 500_000_000L + gguf.size
        assertEquals("a", install(data = gguf, name = "a.gguf").title)
        assertEquals(ModelIssue.STORAGE, assertThrows(InvalidModel::class.java) { install() }.issue)
    }

    @Test fun aRemovedModelIsNotSilentlyReplacedByAnother() {
        val old = install()
        val other = install(bytes + byteArrayOf(1))
        store().delete(old)
        assertEquals(Trouble.Kind.LOCAL, assertThrows(Trouble::class.java) {
            store().using(old) { fail("Unexpected inference") }
        }.kind)
        assertEquals("ok", store().using(other) { "ok" })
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
                assertEquals(listOf(model), store().all())
            }
        } finally { pool.shutdownNow() }
    }
}
