package dev.alfa.prime.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/** What a GGUF file says about itself, read without loading it. */
data class GgufInfo(
    val name: String, val architecture: String, val fileSize: Long, val tensorBytes: Long, val contextTrain: Long,
    val layers: Long, val embedding: Long, val kvBytesPerToken: Long, val tokenizer: String, val hasTemplate: Boolean,
    val license: String, val quantization: String, val parameters: Long,
)

/**
 * Reads the header of a model file the user picked. The file is not trusted:
 * every length is bounded before anything is allocated. A file that passes is
 * worth trying; only loading it on the phone shows whether it works.
 */
object Gguf {
    /** Text models of llama.cpp v1.2.0 whose prompt formats it knows. */
    val ARCHITECTURES = setOf("llama", "qwen2", "qwen3", "gemma2", "gemma3", "gemma3n", "gemma4", "phi3", "granite", "smollm3", "lfm2", "cohere2", "olmo2", "exaone4", "mistral3", "hunyuan-dense", "apertus")
    // bytes per block and values per block, by ggml type number
    private val TYPES = mapOf(0 to (4 to 1), 1 to (2 to 1), 2 to (18 to 32), 3 to (20 to 32), 6 to (22 to 32), 7 to (24 to 32), 8 to (34 to 32), 10 to (84 to 256), 11 to (110 to 256), 12 to (144 to 256), 13 to (176 to 256), 14 to (210 to 256), 16 to (66 to 256), 17 to (74 to 256), 18 to (104 to 256), 19 to (50 to 256), 20 to (18 to 32), 21 to (110 to 256), 22 to (82 to 256), 23 to (136 to 256), 24 to (1 to 1), 25 to (2 to 1), 26 to (4 to 1), 27 to (8 to 1), 28 to (8 to 1), 29 to (56 to 256), 30 to (2 to 1), 34 to (54 to 256), 35 to (66 to 256), 39 to (17 to 32))
    private val NAMES = mapOf(0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 6 to "Q5_0", 7 to "Q5_1", 8 to "Q8_0", 10 to "Q2_K", 11 to "Q3_K", 12 to "Q4_K", 13 to "Q5_K", 14 to "Q6_K", 23 to "IQ4_XS", 30 to "BF16", 39 to "MXFP4")

    private class Source(input: InputStream) {
        val d = DataInputStream(input); var at = 0L
        fun raw(n: Int): ByteArray { val b = ByteArray(n); d.readFully(b); at += n; return b }
        fun le(n: Int): Long { var v = 0L; val b = raw(n); for (i in n - 1 downTo 0) v = (v shl 8) or (b[i].toLong() and 0xff); return v }
        fun count(max: Long, code: String): Long = le(8).also { if (it < 0 || it > max) throw BadMessage(code) }
        fun text(max: Long): String = String(raw(count(max, "GGUF_BAD_STRING").toInt()), Charsets.UTF_8)
        fun skip(n: Long) { var left = n; val b = ByteArray(65536); while (left > 0) { val r = d.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (r < 0) throw EOFException(); left -= r }; at += n }
    }
    private val WIDTH = mapOf(0 to 1, 1 to 1, 2 to 2, 3 to 2, 4 to 4, 5 to 4, 6 to 4, 7 to 1, 10 to 8, 11 to 8, 12 to 8)

    private fun value(s: Source, type: Int, keep: Boolean, depth: Int = 0): Any? = when (type) {
        in WIDTH -> { val v = s.le(WIDTH.getValue(type)); when (type) { 6 -> java.lang.Float.intBitsToFloat(v.toInt()).toDouble(); 12 -> java.lang.Double.longBitsToDouble(v); else -> v } }
        8 -> if (keep) s.text(4L shl 20) else { s.skip(s.count(4L shl 20, "GGUF_BAD_STRING")); null }
        9 -> {
            if (depth > 1) throw BadMessage("GGUF_BAD_ARRAY")
            val t = s.le(4).toInt(); val n = s.count(20_000_000, "GGUF_BAD_ARRAY")
            if (t != 8 && t != 9 && n > 1024) { s.skip(n * (WIDTH[t] ?: throw BadMessage("GGUF_BAD_TYPE"))); null }
            else { val out = ArrayList<Any?>(); for (i in 0 until n) { val v = value(s, t, keep && n <= 1024, depth + 1); if (n <= 1024) out += v }; out }
        }
        else -> throw BadMessage("GGUF_BAD_TYPE")
    }

    fun read(input: InputStream, fileSize: Long): GgufInfo {
        val s = Source(input)
        try {
            if (String(s.raw(4), Charsets.ISO_8859_1) != "GGUF") throw BadMessage("NOT_GGUF")
            if (s.le(4) !in 2L..3L) throw BadMessage("GGUF_VERSION")
            val tensors = s.count(100_000, "GGUF_BAD_COUNT"); val pairs = s.count(100_000, "GGUF_BAD_COUNT")
            val kv = HashMap<String, Any?>()
            for (i in 0 until pairs) {
                val k = s.text(65535)
                val t = s.le(4).toInt()
                val v = value(s, t, !k.startsWith("tokenizer.ggml.") || k == "tokenizer.ggml.model")
                if (k in kv) throw BadMessage("GGUF_DUPLICATE_KEY")
                kv[k] = if (k == "tokenizer.ggml.tokens") true else v
            }
            val align = (kv["general.alignment"] as? Long ?: 32L).also { if (it <= 0 || it > 65536 || it % 8 != 0L) throw BadMessage("GGUF_BAD_ALIGNMENT") }
            var end = 0L; var params = 0L
            val byType = HashMap<Int, Long>()
            for (i in 0 until tensors) {
                s.text(256)
                val nd = s.le(4).toInt(); if (nd !in 1..4) throw BadMessage("GGUF_BAD_TENSOR")
                var n = 1L
                repeat(nd) { val x = s.le(8); if (x <= 0 || x > 1L shl 34) throw BadMessage("GGUF_BAD_TENSOR"); n = Math.multiplyExact(n, x) }
                val t = s.le(4).toInt(); val off = s.le(8)
                val (size, per) = TYPES[t] ?: throw BadMessage("GGUF_TENSOR_TYPE")
                if (off < 0 || off % align != 0L || n % per != 0L) throw BadMessage("GGUF_BAD_TENSOR")
                val bytes = Math.multiplyExact(n / per, size.toLong())
                end = maxOf(end, Math.addExact(off, bytes)); params += n
                byType.merge(t, bytes, Long::plus)
            }
            val data = (s.at + align - 1) / align * align
            if (Math.addExact(data, end) > fileSize) throw BadMessage("GGUF_TRUNCATED")

            val arch = kv["general.architecture"] as? String ?: throw BadMessage("GGUF_NO_ARCHITECTURE")
            if ((kv["split.count"] as? Long ?: 0) > 1) throw BadMessage("GGUF_SPLIT")
            if (kv["general.type"].let { it is String && it != "model" }) throw BadMessage("GGUF_NOT_A_MODEL")
            if (arch !in ARCHITECTURES) throw BadMessage("GGUF_ARCHITECTURE")
            if (tensors == 0L || "tokenizer.ggml.tokens" !in kv) throw BadMessage("GGUF_INCOMPLETE")
            fun num(k: String): Long? = when (val v = kv["$arch.$k"]) { is Long -> v; is List<*> -> v.filterIsInstance<Long>().maxOrNull(); else -> null }
            val layers = num("block_count") ?: throw BadMessage("GGUF_INCOMPLETE")
            val embd = num("embedding_length") ?: throw BadMessage("GGUF_INCOMPLETE")
            val heads = num("attention.head_count")?.takeIf { it > 0 } ?: throw BadMessage("GGUF_INCOMPLETE")
            val kvHeads = num("attention.head_count_kv") ?: heads
            val key = num("attention.key_length") ?: (embd / heads); val value = num("attention.value_length") ?: (embd / heads)
            if (layers !in 1..1000 || embd !in 1..1_000_000 || kvHeads !in 1..4096 || key !in 1..65536 || value !in 1..65536) throw BadMessage("GGUF_INCOMPLETE")
            val main = byType.maxByOrNull { it.value }!!.key
            return GgufInfo(
                name = (kv["general.name"] as? String).orEmpty().take(120), architecture = arch, fileSize = fileSize, tensorBytes = end,
                contextTrain = num("context_length") ?: 2048, layers = layers, embedding = embd, kvBytesPerToken = layers * kvHeads * (key + value) * 2,
                tokenizer = (kv["tokenizer.ggml.model"] as? String).orEmpty(), hasTemplate = !(kv["tokenizer.chat_template"] as? String).isNullOrBlank(),
                license = (kv["general.license"] as? String).orEmpty().take(120), quantization = NAMES[main] ?: "type $main", parameters = params,
            )
        } catch (e: EOFException) { throw BadMessage("GGUF_TRUNCATED") } catch (e: ArithmeticException) { throw BadMessage("GGUF_BAD_TENSOR") }
    }
}
