package dev.alfa.prime.core

/** alfa_js: QuickJS with the packaged modules. See android/native/alfa_js.cpp. */
class NativeJs private constructor(private var handle: Long) : AutoCloseable {
    /** Calls one exported function with text and returns its text. */
    @Synchronized fun call(function: String, argument: String, deadlineMs: Long = 5_000): String {
        check(handle != 0L) { "closed" }
        return String(call(handle, function, argument.toByteArray(), deadlineMs), Charsets.UTF_8)
    }
    /** From any thread. The engine cannot be used afterwards. */
    fun cancel() { val h = handle; if (h != 0L) cancel(h) }
    @Synchronized override fun close() { if (handle != 0L) destroy(handle); handle = 0 }

    companion object {
        const val ENTRY = "mobile/entry.mjs"
        fun open(modules: Map<String, ByteArray>, memory: Long = 48L shl 20): NativeJs = NativeJs(create(
            modules.keys.toTypedArray(), modules.values.toTypedArray(),
            "import{understand,step}from\"$ENTRY\";globalThis.alfa=Object.freeze({understand,step})", memory, 512L shl 10))
        @JvmStatic private external fun create(names: Array<String>, sources: Array<ByteArray>, boot: String, memory: Long, stack: Long): Long
        @JvmStatic private external fun call(handle: Long, function: String, argument: ByteArray, deadlineMs: Long): ByteArray
        @JvmStatic private external fun cancel(handle: Long)
        @JvmStatic private external fun destroy(handle: Long)
    }
}

data class ModelText(val architecture: String, val description: String, val contextTrain: Int, val vocabulary: Int, val context: Int, val hasTemplate: Boolean)
data class RunStats(val loadMs: Double, val promptTokens: Int, val reusedTokens: Int, val promptMs: Double, val outputTokens: Int, val outputMs: Double)

/** alfa_llm: one open model. See android/native/alfa_llm.cpp. */
class NativeLlm : AutoCloseable {
    fun interface Sink { fun bytes(piece: ByteArray) }
    private var handle = create()
    private val gate = Any() // stop() may come from any thread, also during close()

    @Synchronized fun load(path: String, context: Int, batch: Int, threads: Int, vocabularyOnly: Boolean = false) = load(open(), path.toByteArray(), context, batch, threads, vocabularyOnly)
    @Synchronized fun describe(): ModelText = String(describe(open()), Charsets.UTF_8).split("\n").let { ModelText(it[0], it[1], it[2].toInt(), it[3].toInt(), it[4].toInt(), it[5] == "1") }
    @Synchronized fun format(messages: List<Pair<String, String>>): String? = format(open(), Array(messages.size) { messages[it].first.toByteArray() }, Array(messages.size) { messages[it].second.toByteArray() })?.let { String(it, Charsets.UTF_8) }
    @Synchronized fun count(text: String): Int = count(open(), text.toByteArray())
    @Synchronized fun generate(prompt: String, grammar: String?, max: Int, temperature: Float, seed: Long, sink: Sink): Int = generate(open(), prompt.toByteArray(), grammar?.toByteArray(), max, temperature, 40, 0.95f, seed, sink)
    @Synchronized fun stats(): RunStats = stats(open()).let { RunStats(it[0], it[1].toInt(), it[2].toInt(), it[3], it[4].toInt(), it[5]) }
    fun stop(on: Boolean = true) = synchronized(gate) { if (handle != 0L) stop(handle, on) }
    @Synchronized override fun close() { val h = handle; synchronized(gate) { handle = 0 }; if (h != 0L) close(h) }
    private fun open(): Long { check(handle != 0L) { "closed" }; return handle }

    companion object {
        const val ENDED = 0; const val LENGTH = 1; const val STOPPED = 2; const val TOO_LONG = 3
        fun init(backendDir: String) = init(backendDir.toByteArray())
        fun systemInfo() = String(system(), Charsets.UTF_8)
        @JvmStatic private external fun init(dir: ByteArray)
        @JvmStatic private external fun system(): ByteArray
        @JvmStatic private external fun create(): Long
        @JvmStatic private external fun load(h: Long, path: ByteArray, context: Int, batch: Int, threads: Int, vocabularyOnly: Boolean)
        @JvmStatic private external fun describe(h: Long): ByteArray
        @JvmStatic private external fun format(h: Long, roles: Array<ByteArray>, contents: Array<ByteArray>): ByteArray?
        @JvmStatic private external fun count(h: Long, text: ByteArray): Int
        @JvmStatic private external fun generate(h: Long, prompt: ByteArray, grammar: ByteArray?, max: Int, temperature: Float, topK: Int, topP: Float, seed: Long, sink: Sink): Int
        @JvmStatic private external fun stats(h: Long): DoubleArray
        @JvmStatic private external fun stop(h: Long, on: Boolean)
        @JvmStatic private external fun close(h: Long)
    }
}

/** Pieces of a model's answer end in the middle of a letter. This gives out
 *  whole ones only, and never a replacement character for a cut. */
class Utf8Stream {
    private var held = ByteArray(0)
    fun add(piece: ByteArray): String {
        val b = held + piece
        var cut = b.size
        for (back in 1..minOf(3, b.size)) {
            val x = b[b.size - back].toInt() and 0xff
            if (x and 0xC0 == 0x80) continue
            val need = when { x >= 0xF0 -> 4; x >= 0xE0 -> 3; x >= 0xC0 -> 2; else -> 1 }
            if (need > back) cut = b.size - back
            break
        }
        held = b.copyOfRange(cut, b.size)
        return String(b, 0, cut, Charsets.UTF_8)
    }
    fun end(): String = String(held, Charsets.UTF_8).also { held = ByteArray(0) }
}
