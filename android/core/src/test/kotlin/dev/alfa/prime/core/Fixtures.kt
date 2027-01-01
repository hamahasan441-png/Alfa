package dev.alfa.prime.core

import org.junit.Assume.assumeTrue
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

val REPO = File(System.getProperty("alfa.repo") ?: "../..")
/** The folder of a native build for this computer, or null: then those tests are SKIPPED. */
val NATIVE: File? = System.getProperty("alfa.native")?.let { File(it) }

object Native {
    private var js = false; private var llm = false
    @Synchronized fun js() { assumeTrue("needs -PhostNative", NATIVE != null); if (!js) System.load(File(NATIVE, "libalfa_js.so").path); js = true }
    @Synchronized fun llm() { assumeTrue("needs -PhostNative", NATIVE != null); if (!llm) { System.load(File(NATIVE, "libalfa_llm.so").path); NativeLlm.init("") }; llm = true }
}
val MODULES by lazy { JsEngine.modules(File(REPO, "mobile/modules.json").readBytes()) { File(REPO, it).readBytes() } }

/** Answers in turn; a null answer blocks until stop(). Counts what it was asked. */
class FakeModel(private vararg val answers: Any) : ModelPort {
    override val profile = "test"; override val schemas = setOf("text", "site.v1")
    val asked = ArrayList<Triple<List<Pair<String, String>>, String, Int>>(); @Volatile var stopped = false
    var during: () -> Unit = {}
    override fun ready() { stopped = false }
    override fun answer(messages: List<Pair<String, String>>, schema: String, items: Int, maxOutput: Int, onText: (String) -> Unit): ModelAnswer {
        val a = answers.getOrElse(asked.size) { answers.last() }; asked += Triple(messages, schema, items)
        if (a is ModelAnswer) return a
        val t = a as String
        t.chunked(7).forEachIndexed { i, p -> onText(p); if (i == 1) during() }
        return ModelAnswer("stop", t.length / 4)
    }
    override fun stop() { stopped = true }
}

/** Destinations in memory, with the ways a storage provider can fail. */
class FakeExports : ExportPort {
    val files = HashMap<String, ByteArray>(); var writes = 0; var onWrite: (String, ByteArray) -> Unit = { d, b -> files[d] = b }; var readable = true
    override fun size(destination: String) = files[destination]?.size?.toLong()
    override fun write(destination: String, bytes: ByteArray) { writes++; onWrite(destination, bytes) }
    override fun read(destination: String): ByteArray { if (!readable) throw IOException("gone"); return files[destination] ?: throw IOException("missing") }
}

/** An engine written by the test: a list of answers, each made from the frame it got. */
class ScriptedEngine(private val understood: String, private vararg val steps: (Protocol.Frame) -> List<Any>) : EnginePort {
    val got = ArrayList<Protocol.Frame>(); var closed = false; private var seq = 0L
    override fun understand(text: String) = understood
    override fun step(frame: ByteArray): ByteArray {
        val f = Protocol.read(frame, Protocol.Side.HOST); got += f
        val out = ByteArrayOutputStream()
        for (x in steps.getOrNull(got.size - 1)?.invoke(f) ?: emptyList()) when (x) {
            is ByteArray -> out.write(x)
            is Protocol.Frame -> Protocol.send(out, x.json().toByteArray())
            else -> error("?")
        }
        return out.toByteArray()
    }
    override fun close() { closed = true }
    fun say(to: Protocol.Frame, kind: String, body: Map<String, Any?>, id: String? = null, at: Long? = null): Protocol.Frame { val n = at ?: ++seq; return Protocol.Frame(kind, id ?: "x$n", to.job, to.project, to.goalVersion, to.generation, n, body) }
}

const val K01 = "بەبێ ئینتەرنێت، بۆ کتێبفرۆشییەک ماڵپەڕێکی ستاتیکی تاک‌لاپەڕە بە کوردیی سۆرانی دروست بکە. سێ کتێبی نموونەیی تێدا پیشان بدە، پێشبینینی ماڵپەڕەکەم پیشان بدە و بە ZIP هەناردەی بکە."
fun site(n: Int, title: String = "کتێبخانەی ڕووناکی", make: (Int) -> String = { "کتێبی ${it + 1}" }) = Site.json(SiteDocument(title, "بەخێربێن", List(n) { SiteDocument.Item(make(it), "باسی کتێبی ${it + 1}") }))
const val SITE_GOAL = """{"language":"ckb","limits":[],"requirements":["site.items","site.page","site.preview","site.zip"],"goal":{"type":"site","count":3,"title":"","noun":"کتێب","zip":true,"waitFirst":false}}"""
