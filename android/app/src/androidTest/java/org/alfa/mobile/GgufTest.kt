package org.alfa.mobile

import androidx.test.platform.app.InstrumentationRegistry
import com.fot.core.phonemodel.ModelAnswer
import com.fot.core.phonemodel.ModelQuestion
import com.fot.core.phonemodel.ModelSetup
import com.fot.core.phonemodel.PhoneModelClient
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

/** A whole GGUF model of some 100 KB, written here. Whatever it is asked, it answers with the letter A. */
internal fun tinyGguf(): ByteArray {
    val wide = 32; val inner = 64
    val tokens = listOf("<unk>", "<s>", "</s>") + (0..255).map { "<0x%02X>".format(it) } + "\u2581"
    val out = ByteArrayOutputStream()
    fun raw(size: Int, put: ByteBuffer.() -> Unit) { out.write(ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(put).array()) }
    fun u32(v: Int) = raw(4) { putInt(v) }
    fun u64(v: Long) = raw(8) { putLong(v) }
    fun f32(v: Float) = raw(4) { putFloat(v) }
    fun text(s: String) { val b = s.toByteArray(); u64(b.size.toLong()); out.write(b) }
    fun number(key: String, v: Int) { text(key); u32(4); u32(v) }
    fun words(key: String, v: String) { text(key); u32(8); text(v) }
    fun list(key: String, type: Int, n: Int) { text(key); u32(9); u32(type); u64(n.toLong()) }
    val ones = FloatArray(wide) { 1f }
    val flat = FloatArray(wide * tokens.size) { 1f }
    val letter = 3 + 'A'.code
    // The size of a tensor: the length of a row first. Every layer adds nothing, so the last one alone decides.
    val tensors = listOf(
        Triple("token_embd.weight", listOf(wide, tokens.size), flat), Triple("output_norm.weight", listOf(wide), ones),
        Triple("output.weight", listOf(wide, tokens.size), FloatArray(wide * tokens.size) { if (it / wide == letter) 1f else 0f }),
        Triple("blk.0.attn_norm.weight", listOf(wide), ones), Triple("blk.0.ffn_norm.weight", listOf(wide), ones)
    ) + listOf("attn_q", "attn_k", "attn_v", "attn_output").map { Triple("blk.0.$it.weight", listOf(wide, wide), FloatArray(wide * wide)) } +
        listOf(Triple("blk.0.ffn_gate.weight", listOf(wide, inner), FloatArray(wide * inner)), Triple("blk.0.ffn_down.weight", listOf(inner, wide), FloatArray(wide * inner)), Triple("blk.0.ffn_up.weight", listOf(wide, inner), FloatArray(wide * inner)))
    out.write("GGUF".toByteArray()); u32(3); u64(tensors.size.toLong()); u64(13)
    words("general.architecture", "llama"); words("general.name", "tiny")
    number("llama.context_length", 2048); number("llama.embedding_length", wide); number("llama.block_count", 1); number("llama.feed_forward_length", inner); number("llama.attention.head_count", 4)
    text("llama.attention.layer_norm_rms_epsilon"); u32(6); f32(1e-5f)
    words("tokenizer.ggml.model", "llama")
    list("tokenizer.ggml.tokens", 8, tokens.size); tokens.forEach(::text)
    list("tokenizer.ggml.scores", 6, tokens.size); tokens.forEach { _ -> f32(0f) }
    list("tokenizer.ggml.token_type", 5, tokens.size); tokens.indices.forEach { u32(when (it) { 0 -> 2; 1, 2 -> 3; tokens.lastIndex -> 1; else -> 6 }) }
    words("tokenizer.chat_template", "{% for m in messages %}{{ m.role }}: {{ m.content }}\n{% endfor %}{% if add_generation_prompt %}assistant: {% endif %}")
    var at = 0L
    for ((name, shape, v) in tensors) { text(name); u32(shape.size); shape.forEach { u64(it.toLong()) }; u32(0); u64(at); at += (v.size * 4L + 31) / 32 * 32 }
    while (out.size() % 32 != 0) out.write(0)
    for ((_, _, v) in tensors) { raw(v.size * 4) { v.forEach { putFloat(it) } }; while (out.size() % 32 != 0) out.write(0) }
    return out.toByteArray()
}

/** The engine for GGUF files as the app carries it: its own process, the real library and a real file. */
class GgufTest {
    private fun question(text: String, most: Int = 12) = ModelQuestion("Be brief.", text, "", "", "", most, false)

    @Test fun aGgufFileAnswersInItsOwnProcess() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, "gguf-test").apply { mkdirs() }
        val store = LocalModelStore(File(dir, "models"))
        val bytes = tinyGguf()
        val client = PhoneModelClient(context)
        try {
            val model = store.install("tiny.gguf", bytes.size.toLong(), "", { bytes.inputStream() })
            val setup = ModelSetup(store.file(model).path, store.cache(model).path, false)
            val heard = mutableListOf<Int>()
            val a = client.ask(setup, question("Say something. سڵاو")) { heard += it }
            assertEquals(a.text, ModelAnswer.State.DONE, a.state)
            assertEquals("A".repeat(12), a.text.trim())
            assertTrue(a.tokens > 12)
            assertTrue(heard.isNotEmpty())
            // The same one goes on, shorter and longer.
            assertEquals("A".repeat(3), client.ask(setup, question("Again", 3)) { }.text.trim())
            assertEquals(ModelAnswer.State.TOO_LONG, client.ask(setup, question("x".repeat(9000))) { }.state)
            assertEquals("AAA", client.ask(setup, question("And again", 3)) { }.text.trim())
            // What is no model is told, and the process lives on.
            val bad = File(dir, "bad.gguf").apply { writeBytes(bytes.copyOf(2000)) }
            assertEquals(ModelAnswer.State.FAILED, client.ask(ModelSetup(bad.path, dir.path, false), question("x")) { }.state)
            assertEquals("AAA", client.ask(setup, question("Still there?", 3)) { }.text.trim())
        } finally {
            client.close()
            dir.deleteRecursively()
        }
    }
}
