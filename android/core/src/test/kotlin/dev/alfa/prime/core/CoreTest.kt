package dev.alfa.prime.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun code(block: () -> Unit): String = try { block(); "ok" } catch (e: BadMessage) { e.code }

class JsonTest {
    @Test fun `strict where the platform is lenient`() {
        val bad = mapOf("{\"a\":1,\"a\":2}" to "DUPLICATE_KEY", "{\"a\":1,\"\\u0061\":2}" to "DUPLICATE_KEY", "[1]x" to "TRAILING_DATA", "\"\\ud800\"" to "LONE_SURROGATE", "9007199254740992" to "NUMBER_RANGE", "1e999" to "NUMBER_RANGE",
            "[".repeat(17) + "]".repeat(17) to "TOO_DEEP", "01" to "TRAILING_DATA", "{a:1}" to "BAD_JSON", "[1,]" to "BAD_JSON", "\"a\nb\"" to "BAD_JSON", "" to "BAD_JSON", "nul" to "BAD_JSON", "\"\\x\"" to "BAD_JSON", "{\"a\":1,}" to "BAD_JSON", "NaN" to "BAD_JSON")
        for ((t, c) in bad) assertEquals(t, c, code { Json.parse(t) })
        assertEquals("BAD_UTF8", code { Json.parse(byteArrayOf('"'.code.toByte(), 0xC3.toByte(), '"'.code.toByte())) })
        assertEquals("BAD_UTF8", code { Json.parse(byteArrayOf('"'.code.toByte(), 0xED.toByte(), 0xA0.toByte(), 0x80.toByte(), '"'.code.toByte())) })
    }
    @Test fun `what is written reads back the same`() {
        val v = mapOf("کلیل" to listOf(1L, -2.5, true, null, "«کوردی»\u200c \"x\" \\ \n \u2028 😀"), "e" to emptyMap<String, Any?>(), "l" to emptyList<Any?>())
        assertEquals(v, Json.parse(Json.write(v)))
    }
}

class ProtocolTest {
    private fun frame(kind: String = "tool.propose", body: String = """{"verb":"site.stage","input":"draft3","expectedRevision":"r0"}""", extra: String = "", v: String = "1", id: String = "p7", seq: String = "7") =
        """{"v":$v,"kind":"$kind","id":"$id","job":"j1","project":"bookshop","goalVersion":1,"generation":2,"seq":$seq,"body":$body$extra}""".toByteArray()
    private fun read(b: ByteArray) = code { Protocol.read(b, Protocol.Side.ENGINE) }

    @Test fun `the contract's own example is accepted`() = assertEquals("ok", read(frame()))
    @Test fun `everything else is refused before anyone looks at it`() {
        assertEquals("UNSUPPORTED_VERSION", read(frame(v = "2")))
        assertEquals("BAD_ENVELOPE", read(frame(extra = ",\"approved\":true")))
        assertEquals("DUPLICATE_KEY", read(frame(extra = ",\"seq\":8")))
        assertEquals("UNKNOWN_KIND", read(frame(kind = "tool.result")))
        assertEquals("UNKNOWN_KIND", read(frame(kind = "job.start")))
        for (id in listOf("", "a/b", "../x", "ا", "a".repeat(65), "a b")) assertEquals(id, "BAD_ID", read(frame(id = id)))
        for (n in listOf("0", "-1", "1.5", "\"7\"", "null")) assertEquals(n, "BAD_NUMBER", read(frame(seq = n)))
        assertEquals("UNKNOWN_FIELD", read(frame(body = """{"verb":"site.stage","expectedRevision":"r0","path":"/data/x"}""")))
        assertEquals("BAD_FIELD", read(frame(body = """{"verb":"site.stage","input":"/data/x","expectedRevision":"r0"}""")))
        assertEquals("MISSING_FIELD", read(frame(body = """{"verb":"site.stage"}""")))
        assertEquals("BAD_SCHEMA", read(frame(body = "[]")))
    }
    @Test fun `frames on a stream`() {
        val out = ByteArrayOutputStream(); Protocol.send(out, frame()); Protocol.send(out, "{}".toByteArray())
        val bytes = out.toByteArray(); assertEquals(0, bytes[0].toInt()); assertEquals(frame().size, ((bytes[2].toInt() and 255) shl 8) or (bytes[3].toInt() and 255))
        val one = object : ByteArrayInputStream(bytes) { override fun read(b: ByteArray, o: Int, l: Int) = super.read(b, o, minOf(l, 1)) } // a byte at a time
        assertArrayEquals(frame(), Protocol.receive(one)); assertArrayEquals("{}".toByteArray(), Protocol.receive(one)); assertNull(Protocol.receive(one))
        for ((b, c) in listOf(byteArrayOf(0, 0, 0, 0) to "EMPTY_FRAME", byteArrayOf(0, 1, 0, 1) to "OVERSIZED", byteArrayOf(-1, -1, -1, -1) to "OVERSIZED", byteArrayOf(0, 0) to "TRUNCATED", byteArrayOf(0, 0, 0, 5, 1) to "TRUNCATED")) assertEquals(c, code { Protocol.receive(ByteArrayInputStream(b)) })
        assertEquals("OVERSIZED", code { Protocol.send(ByteArrayOutputStream(), ByteArray(65537)) }); Protocol.send(ByteArrayOutputStream(), ByteArray(65536))
    }
}

class SiteTest {
    private val spec = SiteSpec(3)
    private fun doc(n: Int = 3, title: String = "کتێبخانە") = Site.read(site(n, title))
    private fun failed(files: Map<String, ByteArray>, s: SiteSpec = spec) = Site.verify(files, s).filter { !it.ok }.map { it.id }

    @Test fun `a good page passes and is the same every time`() {
        val a = Site.render(doc()); assertEquals(emptyList<String>(), failed(a)); assertEquals(Digest.of(a), Digest.of(Site.render(doc())))
        assertTrue(String(a.getValue("index.html")).contains("<html lang=\"ckb\" dir=\"rtl\">"))
    }
    @Test fun `text from the model stays text`() {
        val evil = Site.read(site(3) { listOf("<script>alert(1)</script>", "\"><img src=x onerror=y>", "&lt;b&gt; کتێب")[it] })
        val f = Site.render(evil); val html = String(f.getValue("index.html"))
        assertFalse(Regex("<(script|img|b)[ >]").containsMatchIn(html)); assertTrue(html.contains("&amp;lt;b&amp;gt; کتێب")); assertEquals(emptyList<String>(), failed(f))
    }
    @Test fun `each broken page fails its own check`() {
        val f = Site.render(doc()); val html = String(f.getValue("index.html")); val css = String(f.getValue("style.css"))
        fun page(h: String) = f + ("index.html" to h.toByteArray())
        assertEquals(listOf("site.items"), failed(Site.render(doc(2)))); assertEquals(listOf("site.items"), failed(Site.render(doc(4))))
        assertEquals(listOf("site.items"), failed(page(html.replace("کتێبی 2", "كتێبی 1"))))
        assertEquals(listOf("site.page"), failed(page(html.replace("href=\"style.css\"", "href=\"other.css\""))))
        assertEquals(listOf("site.page"), failed(page(html.replace("href=\"style.css\"", "href=\"https://x.y/style.css\""))))
        for (x in listOf("<script src=\"a.js\"></script>", "<img src=\"https://x/y\">", "<a href=\"https://x\">x</a>", "<p onclick=\"x\">x</p>", "<iframe></iframe>", "<!-- x -->", "<p style=\"x\">x</p>")) assertEquals(x, listOf("site.page"), failed(page(html.replace("</main>", "$x</main>"))))
        assertEquals(listOf("site.page"), failed(page(html.replace(" dir=\"rtl\"", "")))); assertEquals(listOf("site.page"), failed(page(html.replace("ckb", "ar"))))
        assertEquals(listOf("site.page"), failed(f + ("style.css" to "$css\nbody{background:url(https://x/y)}".toByteArray()))); assertEquals(listOf("site.page"), failed(f + ("style.css" to "@import 'x';".toByteArray())))
        assertEquals(listOf("site.page", "site.items"), failed(f - "style.css")); assertEquals(listOf("site.page", "site.items"), failed(f + ("run.js" to ByteArray(1))))
        assertEquals(listOf("site.title"), failed(f, SiteSpec(3, "ئاراس")))
    }
    @Test fun `another shape than asked is refused`() {
        for (t in listOf("[]", "{\"title\":\"x\",\"intro\":\"\",\"items\":[]}", site(3).replace("\"intro\"", "\"html\""), site(3).replace("{\"title\":\"کتێبی 1\"", "{\"title\":\"\""), site(13).toString())) assertNotEquals(t, "ok", code { Site.read(t) })
        assertEquals(1, Site.problems(Site.read(site(3) { "هەمان" }), spec).size); assertEquals(1, Site.problems(doc(2), spec).size); assertEquals(listOf("some letters are broken"), Site.problems(doc(3, "کتێب\uFFFD"), spec))
    }
}

class ArchiveTest {
    private val files = Site.render(Site.read(site(3)))
    private fun zip(vararg e: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, b) in e) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } } }.toByteArray()
    private fun why(b: ByteArray) = Archive.check(b, files).let { if (it.ok) "ok" else it.detail }
    private val i = files.getValue("index.html"); private val s = files.getValue("style.css")

    @Test fun `packs the same bytes and reads them back`() { val z = Archive.pack(files); assertArrayEquals(z, Archive.pack(files)); assertEquals("ok", why(z)); assertEquals("ok", why(zip("index.html" to i, "style.css" to s))) }
    @Test fun `anything else in it is found`() {
        assertEquals("ZIP_ENTRIES", why(zip("index.html" to i))); assertEquals("ZIP_ENTRIES", why(zip("index.html" to i, "style.css" to s, "run.js" to i)))
        assertEquals("ZIP_PATH", why(zip("index.html" to i, "style.css" to s, "../x" to i))); assertEquals("ZIP_PATH", why(zip("site/index.html" to i, "site/style.css" to s)))
        assertTrue(why(zip("index.html" to i + 32, "style.css" to s)).startsWith("different from the preview"))
        val z = Archive.pack(files); assertNotEquals("ok", why(z.copyOf(z.size - 9))); assertNotEquals("ok", why(z.copyOf().also { it[60] = (it[60] + 1).toByte() })); assertEquals("ZIP_NO_DIRECTORY", why(ByteArray(0))); assertEquals("ZIP_TRAILING_DATA", why(z + 1))
        // two entries, one name: the listing and a sequential reader would differ
        val two = zip("index.html" to i, "style.css" to s, "index.htmX" to i); for (k in 0 until two.size - 10) if (String(two, k, 10, Charsets.ISO_8859_1) == "index.htmX") two[k + 9] = 'l'.code.toByte()
        assertEquals("ZIP_DUPLICATE", why(two))
    }
    @Test fun `python opens it too`() {
        val f = java.io.File.createTempFile("alfa", ".zip").apply { writeBytes(Archive.pack(files)); deleteOnExit() }
        val p = try { ProcessBuilder("python3", "-I", "-c", "import zipfile,sys,hashlib;z=zipfile.ZipFile(sys.argv[1]);assert z.testzip() is None;print(' '.join(n+':'+hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist()))", f.path).start() } catch (e: java.io.IOException) { org.junit.Assume.assumeNoException(e); return }
        assertEquals(files.entries.joinToString(" ") { "${it.key}:${Digest.of(it.value)}" }, String(p.inputStream.readBytes()).trim())
    }
}

class GgufTest {
    private val b = ByteArrayOutputStream()
    private fun le(v: Long, n: Int) { for (k in 0 until n) b.write((v ushr (8 * k)).toInt() and 255) }
    private fun str(s: String) { val x = s.toByteArray(); le(x.size.toLong(), 8); b.write(x) }
    private fun kv(k: String, v: Any) { str(k); when (v) { is String -> { le(8, 4); str(v) }; is Int -> { le(4, 4); le(v.toLong(), 4) }; is List<*> -> { le(9, 4); le(8, 4); le(v.size.toLong(), 8); v.forEach { str(it as String) } } } }
    private fun file(change: (LinkedHashMap<String, Any>) -> Unit = {}, type: Long = 0, magic: String = "GGUF", cut: Int = 0): ByteArray {
        val m = linkedMapOf<String, Any>("general.architecture" to "llama", "general.name" to "تاقی", "llama.context_length" to 4096, "llama.embedding_length" to 64, "llama.block_count" to 2, "llama.attention.head_count" to 4, "llama.attention.head_count_kv" to 2, "tokenizer.ggml.model" to "gpt2", "tokenizer.ggml.tokens" to listOf("a", "b"), "tokenizer.chat_template" to "<|im_start|>").also(change)
        b.reset(); b.write(magic.toByteArray()); le(3, 4); le(1, 8); le(m.size.toLong(), 8); m.forEach { (k, v) -> kv(k, v) }
        str("t"); le(1, 4); le(64, 8); le(type, 4); le(0, 8)
        while (b.size() % 32 != 0) b.write(0)
        b.write(ByteArray(256 - cut)); return b.toByteArray()
    }
    private fun read(f: ByteArray) = Gguf.read(ByteArrayInputStream(f), f.size.toLong())

    @Test fun `reads what matters`() { val g = read(file()); assertEquals("llama", g.architecture); assertEquals("تاقی", g.name); assertEquals(256L, g.tensorBytes); assertEquals(2L * 2 * 32 * 2, g.kvBytesPerToken); assertTrue(g.hasTemplate); assertEquals("F32", g.quantization) }
    @Test fun `says why a file cannot be used`() {
        assertEquals("NOT_GGUF", code { read(file(magic = "PK\u0003\u0004")) }); assertEquals("GGUF_TRUNCATED", code { read(file(cut = 1)) }); assertEquals("GGUF_TRUNCATED", code { read(file().copyOf(40)) })
        assertEquals("GGUF_ARCHITECTURE", code { read(file({ it["general.architecture"] = "clip" })) }); assertEquals("GGUF_SPLIT", code { read(file({ it["split.count"] = 3 })) }); assertEquals("GGUF_TENSOR_TYPE", code { read(file(type = 99)) })
        assertEquals("GGUF_NOT_A_MODEL", code { read(file({ it["general.type"] = "adapter" })) }); assertEquals("GGUF_INCOMPLETE", code { read(file({ it.remove("tokenizer.ggml.tokens") })) }); assertFalse(read(file({ it.remove("tokenizer.chat_template") })).hasTemplate)
        val huge = file(); for (k in 8..15) huge[k] = 0x7f; assertEquals("GGUF_BAD_COUNT", code { read(huge) })
        val r = java.util.Random(7); val good = file(); repeat(3000) { val x = good.copyOf(); repeat(3) { x[r.nextInt(300)] = r.nextInt().toByte() }; try { read(x) } catch (e: BadMessage) { } } // nothing but BadMessage, no huge allocation
    }
}

class FitTest {
    private val GB = 1L shl 30
    private fun phone(total: Double, free: Double, vararg khz: Int, low: Boolean = false) = Device((total * GB).toLong(), (free * GB).toLong(), 300L shl 20, low, false, khz.map { it * 1000L }, listOf("arm64-v8a"), 4096, 50 * GB)
    private fun model(gb: Double, layers: Long = 28, kv: Long = 28 * 2 * 256 * 2) = GgufInfo("m", "qwen3", (gb * GB).toLong(), (gb * GB).toLong(), 32768, layers, 1536, kv, "gpt2", true, "", "Q4_K", 1)
    private val eight = intArrayOf(2000, 2000, 2000, 2000, 2800, 2800, 2800, 3200)

    @Test fun `more memory gives more context, and too little says so`() {
        val m = model(1.1)
        val big = Fit.plan(m, phone(12.0, 6.0, *eight)); val mid = Fit.plan(m, phone(4.0, 1.9, *eight)); val small = Fit.plan(m, phone(2.0, 0.9, *eight, low = true))
        assertEquals(8192, big.context); assertNull(big.refusal); assertEquals(4096, mid.context); assertEquals(listOf("SHORTER_CONTEXT"), mid.notes); assertEquals("NOT_ENOUGH_MEMORY", small.refusal); assertTrue(small.needBytes > small.roomBytes)
        assertEquals("NOT_ENOUGH_MEMORY", Fit.plan(model(5.0), phone(6.0, 3.0, *eight)).refusal)
        assertTrue(Fit.plan(m, phone(12.0, 6.0, *eight)).needBytes <= Fit.room(phone(12.0, 6.0, *eight)))
    }
    @Test fun `only the fast cores, and one left over`() { assertEquals(6, Fit.threads(phone(8.0, 4.0, *eight))); assertEquals(2, Fit.threads(phone(8.0, 4.0, 1800, 1800, 1800, 1800, 1800, 1800, 3000, 3100))); assertEquals(3, Fit.threads(phone(3.0, 1.0, 2000, 2000, 2000, 2000))); assertEquals(1, Fit.threads(phone(3.0, 1.0, 2000))); assertEquals(2, Fit.threads(phone(3.0, 1.0, 0, 0))) }
    @Test fun `heat, battery and memory pressure are respected`() {
        val d = phone(12.0, 6.0, *eight); val m = model(1.1)
        assertEquals("TOO_HOT", Fit.plan(m, d.copy(thermal = 3)).refusal); assertEquals(3, Fit.plan(m, d.copy(thermal = 2)).threads); assertEquals("BATTERY", Fit.plan(m, d.copy(batteryPercent = 4)).refusal); assertNull(Fit.plan(m, d.copy(batteryPercent = 4, charging = true)).refusal)
        assertEquals("LOW_MEMORY", Fit.plan(m, d.copy(lowMemoryNow = true)).refusal); assertEquals("ABI", Fit.plan(m, d.copy(abis = listOf("armeabi-v7a"))).refusal); assertEquals("CONTEXT_TOO_SMALL", Fit.plan(m.copy(contextTrain = 1024), d).refusal)
        assertFalse(Fit.canImport(50 * GB, d)); assertTrue(Fit.canImport(2 * GB, d)); assertTrue(Fit.largestModel(phone(2.0, 1.0)) in 0 until GB)
    }
    @Test fun `a measured peak replaces the estimate`() { val d = phone(6.0, 2.6, *eight); val m = model(1.1); assertTrue(Fit.plan(m, d, 4096 to 3 * GB).refusal != null); assertEquals(8192, Fit.plan(m, d, 4096 to GB).context) }
}

class Utf8Test { @Test fun `a letter cut in pieces comes out whole`() { val t = "کوردی 😀 ە"; for (n in 1..5) { val u = Utf8Stream(); val s = StringBuilder(); t.toByteArray().toList().chunked(n).forEach { val x = u.add(it.toByteArray()); assertFalse('\uFFFD' in x); s.append(x) }; assertEquals(t, s.toString() + u.end()) } } }
