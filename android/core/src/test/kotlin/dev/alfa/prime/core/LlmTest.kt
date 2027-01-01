package dev.alfa.prime.core

import org.junit.AfterClass
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * A complete, tiny llama model with RANDOM weights and one token per byte. It
 * shows that loading, prompts, the grammar, stopping and counting work. What
 * it writes is noise: nothing here says anything about any real model.
 */
object TinyModel {
    fun write(f: File, template: String? = "{% for m in messages %}<|im_start|>{{m.role}}\n{{m.content}}<|im_end|>\n{% endfor %}") {
        val b = ByteArrayOutputStream(); val r = java.util.Random(11)
        fun le(v: Long, n: Int) { for (k in 0 until n) b.write((v ushr (8 * k)).toInt() and 255) }
        fun str(s: String) { val x = s.toByteArray(); le(x.size.toLong(), 8); b.write(x) }
        val tokens = listOf("<unk>", "<s>", "</s>") + (0..255).map { "<0x%02X>".format(it) } + listOf("<|im_start|>", "<|im_end|>")
        val types = List(tokens.size) { when { it == 0 -> 2; it < 3 -> 3; it < 259 -> 6; else -> 3 } }
        val kv = ArrayList<() -> Unit>()
        fun s(k: String, v: String) { kv += { str(k); le(8, 4); str(v) } }
        fun u(k: String, v: Int) { kv += { str(k); le(4, 4); le(v.toLong(), 4) } }
        fun fl(k: String, v: Float) { kv += { str(k); le(6, 4); le(v.toRawBits().toLong(), 4) } }
        s("general.architecture", "llama"); s("general.name", "random"); u("llama.context_length", 4096); u("llama.embedding_length", 32); u("llama.block_count", 1); u("llama.feed_forward_length", 64); u("llama.attention.head_count", 4); u("llama.attention.head_count_kv", 4); u("llama.rope.dimension_count", 8); fl("llama.attention.layer_norm_rms_epsilon", 1e-5f)
        s("tokenizer.ggml.model", "llama"); u("tokenizer.ggml.bos_token_id", 1); u("tokenizer.ggml.eos_token_id", 260); u("tokenizer.ggml.unknown_token_id", 0)
        kv += { str("tokenizer.ggml.tokens"); le(9, 4); le(8, 4); le(tokens.size.toLong(), 8); tokens.forEach(::str) }
        kv += { str("tokenizer.ggml.scores"); le(9, 4); le(6, 4); le(tokens.size.toLong(), 8); tokens.forEach { le(0, 4) } }
        kv += { str("tokenizer.ggml.token_type"); le(9, 4); le(5, 4); le(tokens.size.toLong(), 8); types.forEach { le(it.toLong(), 4) } }
        template?.let { s("tokenizer.chat_template", it) }
        val n = tokens.size
        val t = listOf("token_embd.weight" to listOf(32, n), "output_norm.weight" to listOf(32), "output.weight" to listOf(32, n), "blk.0.attn_norm.weight" to listOf(32), "blk.0.attn_q.weight" to listOf(32, 32), "blk.0.attn_k.weight" to listOf(32, 32), "blk.0.attn_v.weight" to listOf(32, 32), "blk.0.attn_output.weight" to listOf(32, 32), "blk.0.ffn_norm.weight" to listOf(32), "blk.0.ffn_gate.weight" to listOf(32, 64), "blk.0.ffn_down.weight" to listOf(64, 32), "blk.0.ffn_up.weight" to listOf(32, 64))
        b.write("GGUF".toByteArray()); le(3, 4); le(t.size.toLong(), 8); le(kv.size.toLong(), 8); kv.forEach { it() }
        var off = 0L
        for ((name, d) in t) { str(name); le(d.size.toLong(), 4); d.forEach { le(it.toLong(), 8) }; le(0, 4); le(off, 8); off += (d.fold(1L) { a, x -> a * x } * 4 + 31) / 32 * 32 }
        while (b.size() % 32 != 0) b.write(0)
        for ((_, d) in t) { repeat(d.fold(1) { a, x -> a * x }) { le((r.nextGaussian() * 0.3).toFloat().toRawBits().toLong(), 4) }; while (b.size() % 32 != 0) b.write(0) }
        f.writeBytes(b.toByteArray())
    }
}

class LlmTest {
    @Before fun ready() = Native.llm()
    companion object {
        private val file by lazy { File.createTempFile("tiny", ".gguf").also { TinyModel.write(it) } }
        @JvmStatic @AfterClass fun clean() { if (NATIVE != null) file.delete() }
    }
    private fun open(context: Int = 1024) = NativeLlm().apply { load(file.path, context, 128, 2) }
    private val messages = listOf("system" to "تۆ ئەلفایت.", "user" to K01)

    @Test fun `opens, describes itself and uses its own prompt format`() = open().use { m ->
        val d = m.describe(); assertEquals("llama", d.architecture); assertEquals(1024, d.context); assertEquals(261, d.vocabulary); assertTrue(d.hasTemplate)
        assertEquals("<|im_start|>system\nتۆ ئەلفایت.<|im_end|>\n<|im_start|>user\n$K01<|im_end|>\n<|im_start|>assistant\n", m.format(messages))
        val g = file.inputStream().use { Gguf.read(it, file.length()) }; assertEquals("llama", g.architecture); assertEquals(1L * 4 * 16 * 2, g.kvBytesPerToken)
    }
    @Test fun `counts, streams, stops at the limit and reuses the beginning`() = open().use { m ->
        val p = m.format(messages)!!; var pieces = 0
        assertEquals(NativeLlm.LENGTH, m.generate(p, "root ::= " + "[a-z] ".repeat(30), 20, 0.8f, 1) { pieces++ }) // the grammar keeps noise from ending early
        val a = m.stats(); assertEquals(20, a.outputTokens); assertEquals(m.count(p), a.promptTokens); assertTrue(pieces in 1..20); assertEquals(0, a.reusedTokens)
        m.generate(p + "x", null, 5, 0.8f, 1) { }; assertEquals("only the new part is read again", a.promptTokens, m.stats().reusedTokens)
        assertEquals(NativeLlm.TOO_LONG, m.generate("ا".repeat(1200), null, 5, 0.8f, 1) { })
    }
    @Test fun `the same seed gives the same text, with a fresh and with a used cache`() = open().use { m ->
        val p = m.format(messages)!!; fun t(seed: Long) = ByteArrayOutputStream().also { o -> m.generate(p, null, 40, 0.8f, seed) { o.write(it) } }.toByteArray().toList()
        val a = t(5); assertEquals(a, t(5)); assertNotEquals(a, t(6))
    }
    @Test fun `the grammar holds, whatever the model wants to write`() = open(4096).use { m ->
        // short strings, so that noise can finish the document
        val g = Site.grammar(3).replace("c+", "c c c c")
        val o = ByteArrayOutputStream(); val r = m.generate(m.format(messages)!!, g, 600, 0.9f, 3) { o.write(it) }
        assertEquals(NativeLlm.ENDED, r); // one token is one byte here, so noise also makes broken letters: read it the way the app does
        val u = Utf8Stream(); val d = Site.read(u.add(o.toByteArray()) + u.end()); assertEquals(3, d.items.size)
        val cut = ByteArrayOutputStream(); assertEquals(NativeLlm.LENGTH, m.generate(m.format(messages)!!, Site.grammar(4), 60, 0.9f, 3) { cut.write(it) }); assertTrue(String(cut.toByteArray()).startsWith("{\"title\":\""))
        assertEquals(-2, m.generate("x", "root ::= (", 5, 0f, 1) { })
    }
    @Test fun `stop ends it at once, and it can be used again`() = open(4096).use { m ->
        var n = 0; val t = Thread { while (n < 3) Thread.sleep(1); m.stop() }.apply { start() }
        assertEquals(NativeLlm.STOPPED, m.generate("x", null, 3000, 0.8f, 1) { n++ }); t.join(); assertTrue("$n", n < 2900)
        assertEquals("until it is told otherwise", NativeLlm.STOPPED, m.generate("x", null, 5, 0.8f, 1) { }); m.stop(false); assertEquals(NativeLlm.LENGTH, m.generate("x", null, 5, 0.8f, 1) { })
    }
    @Test fun `says why it cannot be opened`() {
        val broken = File.createTempFile("broken", ".gguf"); try { broken.writeBytes(file.readBytes().copyOf(3000)); NativeLlm().use { m -> assertThrows(IllegalStateException::class.java) { m.load(broken.path, 512, 128, 1) } }
            TinyModel.write(broken, null); NativeLlm().use { m -> m.load(broken.path, 512, 128, 1); assertNull(m.format(messages)); assertEquals("TEMPLATE", LlmModel("p", m).answer(messages, "text", 0, 5) { }.error) }
            TinyModel.write(broken, "{{ some_unknown_format }}"); NativeLlm().use { m -> m.load(broken.path, 512, 128, 1); assertNull(m.format(messages)) } } finally { broken.delete() }
        NativeLlm().use { m -> m.stop(); assertEquals("cancelled", assertThrows(IllegalStateException::class.java) { m.load(file.path, 512, 128, 1) }.message) }
        val m = open(); m.close(); m.close(); m.stop(); assertThrows(IllegalStateException::class.java) { m.count("x") }
    }
    @Test fun `twenty times open and closed keeps nothing`() {
        fun rss() = File("/proc/self/status").readLines().first { it.startsWith("VmRSS") }.filter { it.isDigit() }.toLong()
        repeat(5) { open().use { m -> m.generate("x", null, 5, 0f, 1) { } } }; val a = rss(); repeat(20) { open().use { m -> m.generate("x", null, 5, 0f, 1) { } } }; assertTrue("${rss() - a} KB", rss() - a < 20_000)
    }
    @Test fun `noise from a real decoder does not become a page`() {
        Native.js()
        open(4096).use { m ->
            val store = InMemoryStore(); val host = Host(store, InMemoryBlobs(), FakeExports(), { JsEngine(MODULES) }, { "j" }, limits = Host.Limits(outputTokens = 400)); val id = host.submit("p", K01, "t").id
            var heard = 0; host.watcher = object : Host.Watcher { override fun text(job: String, piece: String) { heard++ } }
            host.run(id, LlmModel("t", m) { 4 }); val j = host.job(id)!!; assertEquals(State.FAILED, j.state); assertNull(j.snapshot); assertTrue(heard > 0); assertTrue(j.outputTokens in 1..400)
        }
    }
}
