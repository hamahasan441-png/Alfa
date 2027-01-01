package dev.alfa.prime.core

import java.io.ByteArrayOutputStream

/** Alfa's packaged modules in QuickJS, answering in length-prefixed frames. */
class JsEngine(modules: Map<String, ByteArray>) : EnginePort {
    private val js = NativeJs.open(modules)
    override fun understand(text: String): String = js.call("understand", text)
    override fun step(frame: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (line in js.call("step", String(frame, Charsets.UTF_8)).split('\n')) if (line.isNotEmpty()) Protocol.send(out, line.toByteArray())
        return out.toByteArray()
    }
    fun cancel() = js.cancel()
    override fun close() = js.close()

    companion object {
        /** The modules named in mobile/modules.json, each read with [source]. */
        fun modules(list: ByteArray, source: (String) -> ByteArray): Map<String, ByteArray> {
            val m = Json.parse(list).asMap()
            check(m["entry"] == NativeJs.ENTRY)
            return m["modules"].asMap().mapValues { source(it.value as String) }
        }
    }
}

/** A loaded model as the host sees it: messages in, text out, one at a time. */
class LlmModel(override val profile: String, private val llm: NativeLlm, private val seed: () -> Long = System::nanoTime) : ModelPort {
    override val schemas = setOf("text", "site.v1")
    var last: RunStats? = null; private set
    override fun answer(messages: List<Pair<String, String>>, schema: String, items: Int, maxOutput: Int, onText: (String) -> Unit): ModelAnswer {
        val prompt = llm.format(messages) ?: return ModelAnswer("error", 0, "TEMPLATE")
        val utf8 = Utf8Stream()
        val r = llm.generate(prompt, if (schema == "site.v1") Site.grammar(items) else null, maxOutput, if (schema == "site.v1") 0.7f else 0.6f, seed()) { b -> utf8.add(b).let { if (it.isNotEmpty()) onText(it) } }
        last = llm.stats()
        val n = last!!.outputTokens
        return when (r) {
            NativeLlm.ENDED -> ModelAnswer("stop", n)
            NativeLlm.LENGTH -> ModelAnswer("length", n)
            NativeLlm.STOPPED -> ModelAnswer("error", n, "STOPPED")
            NativeLlm.TOO_LONG -> ModelAnswer("error", n, "CONTEXT_FULL")
            else -> ModelAnswer("error", n, "DECODER $r")
        }
    }
    override fun ready() = llm.stop(false)
    override fun stop() = llm.stop()
}
