package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Providers of pictures, played by a server on this machine: what is asked, what is understood, and what it costs. */
class PainterTest {
    private class Got(val path: String, val headers: Map<String, String>, val body: JsonObject)
    private class Reply(val code: Int, val body: String, val cut: Boolean = false)
    private val server = ServerSocket(0, 20, InetAddress.getLoopbackAddress())
    private val replies = CopyOnWriteArrayList<Reply>()
    private val got = CopyOnWriteArrayList<Got>()
    init {
        thread(isDaemon = true) {
            while (true) {
                val s = try { server.accept() } catch (e: Exception) { break }
                s.use {
                    val input = s.getInputStream()
                    fun line(): String { val b = StringBuilder(); while (true) { val c = input.read(); if (c == '\n'.code || c < 0) return b.toString().trimEnd('\r'); b.append(c.toChar()) } }
                    val first = line()
                    val headers = HashMap<String, String>()
                    while (true) { val h = line(); if (h.isEmpty()) break; headers[h.substringBefore(':').lowercase()] = h.substringAfter(':').trim() }
                    val body = input.readNBytes(headers["content-length"]?.toInt() ?: 0).decodeToString()
                    got += Got(first.split(' ')[1], headers, if (body.isEmpty()) JsonObject() else JsonParser.parseString(body).asJsonObject)
                    val r = replies.removeAt(0)
                    val out = s.getOutputStream()
                    val bytes = r.body.toByteArray()
                    if (!r.cut) { out.write("HTTP/1.1 ${r.code} X\r\ncontent-type: application/json\r\ncontent-length: ${bytes.size}\r\nconnection: close\r\n\r\n".toByteArray()); out.write(bytes); out.flush() }
                }
            }
        }
    }
    @After fun close() = server.close()

    private fun painter(id: String, model: String = PAINTERS[id]!!) = Painter(Link(provider(id)!!, "http://127.0.0.1:${server.localPort}" + if (id == "gemini") "/openai" else "", "secret", model))
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3, 4, 5)
    private val b64 = Base64.getEncoder().encodeToString(png)
    private fun wish(shape: String = "", clear: Boolean = false, from: List<ByteArray> = emptyList(), only: Area? = null, size: Pair<Int, Int>? = null) = Wish("a cat", shape, clear, from, only, size)
    private fun JsonObject.at(vararg path: String): com.google.gson.JsonElement { var e: com.google.gson.JsonElement = this; for (p in path) e = p.toIntOrNull()?.let { e.asJsonArray[it] } ?: e.asJsonObject[p]; return e }
    private fun kind(want: Trouble.Kind, run: () -> Unit) = assertEquals(want, assertThrows(Trouble::class.java) { run() }.kind)

    @Test fun openaiMakesAndChanges() {
        val p = painter("openai")
        val bids = p.bids(wish(), Halt())
        assertEquals(listOf(0.02472, 0.04347, 0.05268), bids.map { it.price!! })
        assertTrue(got.isEmpty())
        replies += Reply(200, """{"data":[{"b64_json":"$b64"}],"usage":{"input_tokens":1000,"output_tokens":1449,"input_tokens_details":{"image_tokens":200,"text_tokens":800}}}""")
        val made = p.paint(wish(), Fine.NORMAL, Halt())
        assertArrayEquals(png, made.pictures.single())
        assertEquals((800 * 5 + 200 * 8 + 1449 * 30) / 1e6, made.used.cost!!, 1e-12)
        with(got.single()) {
            assertEquals("/images/generations", path); assertEquals("Bearer secret", headers["authorization"])
            assertEquals("medium", body["quality"].asString); assertEquals("1024x1024", body["size"].asString); assertEquals("jpeg", body["output_format"].asString); assertFalse(body.has("images"))
        }
        // A picture that is changed keeps its shape, in steps of 16.
        replies += Reply(200, """{"data":[{"b64_json":"$b64"}]}""")
        val again = p.paint(wish(clear = true, from = listOf(jpeg, png), size = 1000 to 2000), Fine.BEST, Halt())
        with(got.last()) {
            assertEquals("/images/edits", path)
            assertTrue(body.at("images", "0", "image_url").asString.startsWith("data:image/jpeg;base64,")); assertTrue(body.at("images", "1", "image_url").asString.startsWith("data:image/png;base64,"))
            assertEquals("transparent", body["background"].asString); assertEquals("png", body["output_format"].asString)
            val (w, h) = body["size"].asString.split('x').map { it.toInt() }
            assertTrue("$w $h", w % 16 == 0 && h % 16 == 0 && w * h in 655_360..8_294_400 && kotlin.math.abs(w.toDouble() / h - 0.5) < 0.02)
        }
        // Without numbers from the provider the price that the person agreed to counts.
        assertEquals(0.04116, again.used.cost!!, 1e-9)
    }

    @Test fun geminiMakesAndChanges() {
        val p = painter("gemini")
        assertEquals(listOf(0.0336, 0.0504, 0.1134), p.bids(wish(), Halt()).map { it.price!! })
        replies += Reply(200, """{"status":"completed","steps":[{"type":"thought"},{"type":"model_output","content":[{"type":"text","text":"Here."},{"type":"image","mime_type":"image/png","data":"$b64"}]}],"usage":{"total_input_tokens":300,"total_output_tokens":1700,"total_thought_tokens":100,"output_tokens_by_modality":[{"modality":"image","tokens":1680}]}}""")
        val made = p.paint(wish("16:9", from = listOf(jpeg), only = Area(10f, 20f, 30f, 40f)), Fine.NORMAL, Halt())
        assertEquals("Here.", made.say)
        assertEquals((300 * 1.5 + 120 * 7.5 + 1680 * 30) / 1e6, made.used.cost!!, 1e-12)
        with(got.single()) {
            assertEquals("/interactions", path); assertEquals("secret", headers["x-goog-api-key"]); assertNull(headers["authorization"]); assertEquals("2026-05-20", headers["api-revision"])
            assertFalse(body["store"].asBoolean)
            assertTrue(body.at("input", "0", "text").asString.contains("Change only what lies between 10, 20, 30, 40 percent"))
            assertEquals("image/jpeg", body.at("input", "1", "mime_type").asString)
            assertEquals("2K", body.at("response_format", "image_size").asString); assertEquals("16:9", body.at("response_format", "aspect_ratio").asString)
        }
        replies += Reply(200, """{"steps":[{"type":"model_output","content":[{"type":"text","text":"I cannot draw that."}]}]}""")
        val e = assertThrows(Trouble::class.java) { p.paint(wish(), Fine.QUICK, Halt()) }
        assertEquals(Trouble.Kind.REFUSED, e.kind); assertEquals("I cannot draw that.", e.say)
        assertThrows(Refuse::class.java) { painter("gemini", "gemini-3-pro-image").bids(wish(clear = true), Halt()) }
    }

    @Test fun openrouterIsAskedWhatItsModelsTake() {
        val ends = """{"data":{"endpoints":[
            {"supported_parameters":{"resolution":{"type":"enum","values":["1K","2K","4K"]},"input_references":{"type":"range","min":0,"max":2},"background":{"type":"enum","values":["auto","opaque"]}},"pricing":[{"billable":"output_image","unit":"token","cost_usd":0.00003},{"billable":"input_image","unit":"token","cost_usd":0.0000015}]},
            {"supported_parameters":{"resolution":{"type":"enum","values":["1K","2K"]}},"pricing":[{"billable":"output_image","unit":"token","cost_usd":0.00004}]}]}}"""
        val p = painter("openrouter")
        replies += Reply(200, ends)
        val bids = p.bids(wish(), Halt())
        // Only what every place offers, at the price of the dearest.
        assertEquals(listOf(Fine.QUICK, Fine.NORMAL), bids.map { it.fine })
        assertEquals(1120 * 0.00004, bids[0].price!!, 1e-6)
        assertEquals("/images/models/google/gemini-nano-banana-3/endpoints", got[0].path)
        replies += Reply(200, ends); replies += Reply(200, """{"data":[{"b64_json":"$b64","media_type":"image/png"}],"usage":{"prompt_tokens":10,"completion_tokens":1120,"cost":0.0421}}""")
        val made = p.paint(wish("1:1", from = listOf(png)), Fine.QUICK, Halt())
        assertEquals(0.0421, made.used.cost!!, 0.0)
        with(got.last()) {
            assertEquals("/images", path); assertEquals("1K", body["resolution"].asString); assertFalse(body.has("quality")); assertFalse(body.has("background"))
            assertTrue(body.at("input_references", "0", "image_url", "url").asString.startsWith("data:image/png"))
        }
        replies += Reply(200, ends); assertThrows(Refuse::class.java) { p.bids(wish(clear = true), Halt()) }
        replies += Reply(200, ends); assertThrows(Refuse::class.java) { p.bids(wish(from = listOf(jpeg, jpeg, jpeg)), Halt()) }
        // Priced by size under names of its own.
        replies += Reply(200, """{"data":{"endpoints":[{"supported_parameters":{"quality":{"values":["low","medium"]},"input_references":{"min":0,"max":3}},"pricing":[{"billable":"output_image","unit":"image","cost_usd":0.04,"variant":"low_1k"},{"billable":"output_image","unit":"image","cost_usd":0.06,"variant":"low_2k"},{"billable":"output_image","unit":"image","cost_usd":0.08,"variant":"medium_2k"},{"billable":"input_image","unit":"image","cost_usd":0.01}]}]}}""")
        assertEquals(listOf(0.07, 0.09), painter("openrouter", "x-ai/grok-imagine-image-2.0").bids(wish(from = listOf(jpeg)), Halt()).map { Math.round(it.price!! * 1000) / 1000.0 })
        replies += Reply(200, """{"data":[{"id":"a/b","name":"B"},{"id":"a/b:batch","name":"B batch"}]}""")
        assertEquals(listOf("a/b"), p.models(Halt()).map { it.id })
    }

    @Test fun xaiNamesItsPrices() {
        val list = """{"models":[{"id":"grok-imagine-image-2.0","aliases":[],"pricing":[{"quality":"medium","resolution":"1k","price_per_image":600000000},{"quality":"medium","resolution":"2k","price_per_image":800000000},{"quality":"low","resolution":"1k","price_per_image":400000000}]}]}"""
        val p = painter("xai")
        replies += Reply(200, list)
        assertEquals(listOf(0.06, 0.08), p.bids(wish(), Halt()).map { Math.round(it.price!! * 1000) / 1000.0 })
        replies += Reply(200, list); replies += Reply(200, """{"data":[{"b64_json":"$b64","mime_type":"image/jpeg"}],"usage":{"cost_in_usd_ticks":610000000}}""")
        val made = p.paint(wish("3:2", from = listOf(jpeg)), Fine.BEST, Halt())
        assertEquals(0.061, made.used.cost!!, 1e-12)
        with(got.last()) { assertEquals("/images/edits", path); assertFalse(body.has("aspect_ratio")); assertEquals("2k", body["resolution"].asString); assertTrue(body.at("image", "url").asString.startsWith("data:image/jpeg")) }
        // When the list cannot be read the price is unknown, and nothing is made up.
        replies += Reply(500, "{}")
        assertTrue(p.bids(wish(), Halt()).all { it.price == null })
    }

    @Test fun whatMayHaveBeenPaidIsNotAskedTwice() {
        val p = painter("openai")
        replies += Reply(200, "", cut = true)
        val e = assertThrows(Trouble::class.java) { p.paint(wish(), Fine.QUICK, Halt()) }
        assertTrue(e.kind == Trouble.Kind.OFFLINE && "paid" in e.say)
        // The platform may open a dropped connection again by itself only when nothing was sent in full; here it was.
        assertEquals(1, got.size)
        replies += Reply(400, """{"error":{"message":"Your request was rejected by the safety system.","type":"image_generation_user_error","code":"moderation_blocked"}}""")
        kind(Trouble.Kind.REFUSED) { p.paint(wish(), Fine.QUICK, Halt()) }
        replies += Reply(401, """{"error":{"message":"bad key"}}""")
        kind(Trouble.Kind.KEY) { p.paint(wish(), Fine.QUICK, Halt()) }
        assertEquals(3, got.size)
        assertThrows(Refuse::class.java) { p.bids(wish("7:5"), Halt()) }
    }
}
