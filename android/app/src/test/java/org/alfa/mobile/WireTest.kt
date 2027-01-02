package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A server on this machine that answers from a list, so the whole path to a provider is real but the provider. */
class WireTest {
    private class Got(val path: String, val headers: Map<String, String>, val body: JsonObject)
    private class Reply(val code: Int, val body: String, val type: String = "text/event-stream", val more: String = "", val hang: Boolean = false)
    private val server = ServerSocket(0, 20, InetAddress.getLoopbackAddress())
    private val replies = CopyOnWriteArrayList<Reply>()
    private val got = CopyOnWriteArrayList<Got>()
    init {
        thread(isDaemon = true) {
            while (true) {
                val s = try { server.accept() } catch (e: Exception) { break }
                thread(isDaemon = true) {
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
                        out.write("HTTP/1.1 ${r.code} X\r\ncontent-type: ${r.type}\r\n${r.more}connection: close\r\n\r\n${r.body}".toByteArray())
                        out.flush()
                        if (r.hang) Thread.sleep(20_000)
                    }
                }
            }
        }
    }
    @After fun close() = server.close()

    private val base = "http://127.0.0.1:${server.localPort}"
    private fun openai(model: String = "m${System.nanoTime()}", id: String = "own") = Wire(Link(Provider(id, "", Protocol.OPENAI, "", "", emptyList()), base, "secret-key", model))
    private fun claude(model: String = "claude-opus-5-6") = Wire(Link(provider("anthropic")!!, base, "secret-key", model))
    private val read = Toolbox.READ
    private fun ask(vararg notes: Note = arrayOf(Note(false, listOf(Part.Text("hi")))), tools: List<Tool> = listOf(read), level: Level = Level.AUTO) = Request("sys", notes.toList(), tools, level) { byteArrayOf(1, 2, 3) }
    private fun sse(vararg data: String) = data.joinToString("") { "data: $it\n\n" }
    private val heard = CopyOnWriteArrayList<Heard>()

    private val plain = sse("""{"choices":[{"delta":{"content":"سڵا"}}]}""", """{"choices":[{"delta":{"content":"و"},"finish_reason":"stop"}]}""", """{"choices":[],"usage":{"prompt_tokens":7,"completion_tokens":2}}""", "[DONE]")

    @Test fun openaiWordsAndCalls() {
        replies += Reply(200, plain)
        val a = openai().answer(ask(), Halt()) { heard += it }
        assertEquals("سڵاو", a.note.text)
        assertEquals(Why.DONE, a.why)
        assertEquals(Used(7, 2), a.used)
        assertEquals(listOf(Heard.Word("سڵا"), Heard.Word("و")), heard.toList())
        assertEquals("/chat/completions", got[0].path)
        assertEquals("Bearer secret-key", got[0].headers["authorization"])
        assertEquals("sys", got[0].body.getAsJsonArray("messages")[0].asJsonObject["content"].asString)

        replies += Reply(200, sse(
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"a","extra_content":{"google":{"thought_signature":"S"}},"function":{"name":"read_file","arguments":"{\"pa"}}]}}]}""",
            """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"th\":\"a\"}"}},{"index":1,"id":"b","function":{"name":"read_file","arguments":"{bad"}}]}}]}""",
            """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""", "[DONE]"))
        val w = openai()
        val t = w.answer(ask(), Halt()) { }
        assertEquals(Why.TOOLS, t.why)
        assertEquals(listOf("a" to false, "b" to true), t.note.calls.map { it.id to it.broken })
        assertEquals("a", t.note.calls[0].args["path"].asString)
        assertTrue(t.used.guessed)
        // The next request repeats the call in the provider's own form, with its signature, then the results.
        replies += Reply(200, plain)
        w.answer(ask(Note(false, listOf(Part.Text("hi"))), t.note, Note(false, t.note.calls.map { Part.Result(it.id, it.name, "r", false) })), Halt()) { }
        val m = got.last().body.getAsJsonArray("messages")
        assertEquals("S", m[2].asJsonObject.getAsJsonArray("tool_calls")[0].asJsonObject["extra_content"].asJsonObject["google"].asJsonObject["thought_signature"].asString)
        assertEquals(listOf("system", "user", "assistant", "tool", "tool"), m.map { it.asJsonObject["role"].asString })
    }

    @Test fun claudeThinkingIsReplayedUntouched() {
        replies += Reply(200, listOf(
            """{"type":"message_start","message":{"usage":{"input_tokens":5,"cache_read_input_tokens":100}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":"","signature":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"hm"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"signature_delta","signature":"SIG"}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"u","name":"read_file","input":{}}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"path\":"}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"\"a\"}"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":9}}""",
            """{"type":"message_stop"}""").joinToString("") { "event: x\ndata: $it\n\n" })
        val w = claude()
        val a = w.answer(ask(level = Level.DEEP), Halt()) { heard += it }
        assertEquals(Why.TOOLS, a.why)
        assertEquals(105L to 9L, a.used.input to a.used.output)
        assertEquals(listOf(Heard.Thinking("hm"), Heard.Calling("read_file")), heard.toList())
        val b = got[0].body
        assertEquals("/v1/messages", got[0].path)
        assertEquals("secret-key", got[0].headers["x-api-key"])
        assertNull(got[0].headers["authorization"])
        assertEquals("high", b["output_config"].asJsonObject["effort"].asString)
        assertEquals("adaptive", b["thinking"].asJsonObject["type"].asString)
        for (never in listOf("temperature", "tool_choice", "top_p")) assertFalse(b.has(never))
        replies += Reply(200, sse("""{"type":"message_start","message":{}}""", """{"type":"message_delta","delta":{"stop_reason":"refusal"}}""", """{"type":"message_stop"}"""))
        assertEquals(Why.REFUSED, w.answer(ask(Note(false, listOf(Part.Text("hi"))), a.note, Note(false, listOf(Part.Result("u", "read_file", "r", true)))), Halt()) { }.why)
        val m = got[1].body.getAsJsonArray("messages")
        assertEquals("SIG", m[1].asJsonObject.getAsJsonArray("content")[0].asJsonObject["signature"].asString)
        assertEquals("tool_result", m[2].asJsonObject.getAsJsonArray("content")[0].asJsonObject["type"].asString)
    }

    @Test fun anotherModelGetsThePlainForm() {
        replies += Reply(200, plain)
        val foreign = Note(true, listOf(Part.Text("t"), Part.Call("1", "read_file", JsonObject())), JsonParser.parseString("[{\"type\":\"thinking\"}]"), "anthropic/other")
        openai().answer(ask(Note(false, listOf(Part.Picture("p"), Part.Text("look"))), foreign, Note(false, listOf(Part.Result("1", "read_file", "r", false)))), Halt()) { }
        val m = got[0].body.getAsJsonArray("messages")
        // The name by which tools know the picture stands right before it.
        assertTrue(m[1].asJsonObject["content"].asJsonArray[0].asJsonObject["text"].asString.startsWith("Picture p"))
        assertTrue(m[1].asJsonObject["content"].asJsonArray[1].asJsonObject["image_url"].asJsonObject["url"].asString.startsWith("data:image/jpeg;base64,AQID"))
        assertEquals("t", m[2].asJsonObject["content"].asString)
        assertFalse("thinking" in got[0].body.toString())
    }

    @Test fun learnsWhatAServerRejects() {
        val w = openai()
        replies += Reply(400, """{"error":{"message":"Unknown field stream_options"}}""", "application/json")
        replies += Reply(200, plain); replies += Reply(200, plain)
        w.answer(ask(), Halt()) { }
        w.answer(ask(), Halt()) { }
        assertEquals(listOf(true, false, false), got.map { it.body.has("stream_options") })
    }

    @Test fun aModelWithoutEyesGoesOnWithWords() {
        val w = openai()
        replies += Reply(404, """{"error":{"message":"No endpoints found that support image input"}}""", "application/json")
        replies += Reply(200, plain)
        w.answer(ask(Note(false, listOf(Part.Text("look"), Part.Picture("p")))), Halt()) { }
        assertEquals(listOf(true, false), got.map { "image_url" in it.body.toString() })
        assertTrue("cannot be shown" in got[1].body.toString())
    }

    @Test fun failuresBecomeTroubleAndNeverCarryTheKey() {
        fun fails(code: Int, body: String): Trouble {
            replies += Reply(code, body, "application/json")
            return assertThrows(Trouble::class.java) { openai().answer(ask(), Halt()) { } }
        }
        val key = fails(401, """{"error":{"message":"Incorrect API key provided: sk-abcdef1234567890"}}""")
        assertEquals(Trouble.Kind.KEY, key.kind)
        assertFalse("abcdef" in key.say)
        assertEquals(Trouble.Kind.MONEY, fails(402, """{"error":{"message":"Insufficient credits"}}""").kind)
        assertEquals(Trouble.Kind.MODEL, fails(404, "<html>").kind)
        assertEquals(Trouble.Kind.LONG, fails(400, """{"error":{"message":"maximum context length is 8192 tokens"}}""").kind)
        // A redirect would hand the key to another address.
        assertEquals(Trouble.Kind.OTHER, run { replies += Reply(302, "", more = "location: $base/elsewhere\r\n"); assertThrows(Trouble::class.java) { openai().answer(ask(), Halt()) { } } }.kind)
        assertEquals(5, got.size)
        assertFalse("secret-key" in Link(provider("own")!!, base, "secret-key", "m").toString())
    }

    @Test fun busyIsTriedAgainButHalfAnAnswerIsNot() {
        replies += Reply(429, "{}", "application/json", "retry-after: 0\r\n")
        replies += Reply(200, plain)
        assertEquals("سڵاو", openai().answer(ask(), Halt()) { }.note.text)
        replies += Reply(200, "data: {\"type\":\"message_start\",\"message\":{}}\n\ndata: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\",\"text\":\"\"}}\n\ndata: {\"type\":\"content_block_delta\",\"index\":0,\"delta\":{\"type\":\"text_delta\",\"text\":\"half\"}}\n\n")
        assertEquals(Trouble.Kind.SLOW, assertThrows(Trouble::class.java) { claude().answer(ask(), Halt()) { } }.kind)
        assertEquals(3, got.size)
    }

    @Test fun anErrorInsideAnAnswerDoesNotRepeatItsWords() {
        replies += Reply(200, sse("""{"choices":[{"delta":{"content":"half"}}]}""", """{"error":{"code":503,"message":"overloaded"}}"""))
        replies += Reply(200, plain)
        assertEquals(Trouble.Kind.BUSY, assertThrows(Trouble::class.java) { openai().answer(ask(), Halt()) { heard += it } }.kind)
        assertEquals(listOf(Heard.Word("half")), heard.toList())
        assertEquals(1, got.size)
    }

    @Test fun stopClosesTheConnection() {
        replies += Reply(200, sse("""{"choices":[{"delta":{"content":"a"}}]}"""), hang = true)
        val halt = Halt()
        val from = System.nanoTime()
        assertThrows(Stopped::class.java) { openai().answer(ask(), halt) { thread { Thread.sleep(100); halt.stop() } } }
        assertTrue(System.nanoTime() - from < 5_000_000_000)
    }

    @Test fun whatAnAnswerCost() {
        // Claude: the page's price, with the cache apart.
        val start = """{"type":"message_start","message":{"usage":{"input_tokens":1000,"cache_read_input_tokens":8000,"cache_creation_input_tokens":1000}}}"""
        replies += Reply(200, sse(start, """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":100}}""", """{"type":"message_stop"}"""))
        val u = Wire(Link(provider("anthropic")!!, base, "k", "claude-opus-5-6", listed("anthropic", "claude-opus-5-6"))).answer(ask(), Halt()) { }.used
        assertEquals(listOf(10_000L, 8000L, 1000L, 100L), listOf(u.input, u.read, u.written, u.output))
        assertEquals(0.0126, u.cost!!, 1e-9)
        // OpenRouter says it itself, and a key of the person's own there is paid elsewhere as well.
        fun via(usage: String): Used { replies += Reply(200, sse("""{"choices":[{"delta":{"content":"a"},"finish_reason":"stop"}]}""", """{"choices":[],"usage":$usage}""", "[DONE]")); return openai(id = "openrouter").answer(ask(), Halt()) { }.used }
        assertEquals(0.002, via("""{"prompt_tokens":9,"completion_tokens":1,"total_tokens":10,"cost":0.002,"is_byok":false,"cost_details":{"upstream_inference_cost":0}}""").cost!!, 1e-9)
        assertEquals(0.012, via("""{"prompt_tokens":9,"completion_tokens":1,"cost":0.002,"is_byok":true,"cost_details":{"upstream_inference_cost":0.01}}""").cost!!, 1e-9)
        // Without a price there is none, and thinking that was left out of the answer is still counted.
        val x = via("""{"prompt_tokens":9,"completion_tokens":1,"total_tokens":110,"prompt_tokens_details":{"cached_tokens":4}}""")
        assertEquals(Used(9, 101, read = 4), x)
        // Tokens that were only guessed get no price.
        replies += Reply(200, sse("""{"choices":[{"delta":{"content":"a"},"finish_reason":"stop"}]}""", "[DONE]"))
        assertNull(Wire(Link(provider("openai")!!, base, "k", "gpt-5.5", listed("openai", "gpt-5.5"))).answer(ask(), Halt()) { }.used.cost)
    }

    @Test fun modelLists() {
        replies += Reply(200, """{"data":[{"id":"models/gemini-x"},{"id":"text-embedding-3"},{"id":"b","name":"B"}]}""", "application/json")
        val list = models(Link(provider("own")!!, base, "", ""))
        assertEquals(listOf("gemini-x" to "gemini-x", "b" to "B"), list.map { it.id to it.name })
        assertNull(got[0].headers["authorization"])
        assertEquals("gemini-x", usual(provider("own")!!, list, "gone"))
        replies += Reply(403, """{"error":{"message":"bad key"}}""", "application/json")
        assertEquals(Trouble.Kind.KEY, assertThrows(Trouble::class.java) { models(Link(provider("own")!!, base, "k", "")) }.kind)
        replies += Reply(200, "<html>hello", "text/html")
        assertEquals(Trouble.Kind.SERVER, assertThrows(Trouble::class.java) { models(Link(provider("own")!!, base, "k", "")) }.kind)
    }

    @Test fun plainHttpStaysInsideYourNetwork() {
        for (ok in listOf("https://api.example.com/v1/", "http://192.168.1.10:11434/v1", "http://10.0.0.2", "http://127.0.0.1:1", "http://localhost:8080", "http://nas.local/v1", "http://100.64.1.1", "http://[fd00::1]:80")) assertNotNull(ok, address(ok))
        for (bad in listOf("http://api.example.com", "http://8.8.8.8", "http://172.32.0.1", "http://192.168.1.1.example.com", "ftp://10.0.0.1", "https://user:pass@example.com", "https://a.com?x=1", "", "file:///etc")) assertNull(bad, address(bad))
        assertEquals("https://example.com/v1", address("example.com/v1/"))
    }

    @Test fun effortFitsTheModel() {
        fun e(p: String, m: String, l: Level) = effort(Link(provider(p)!!, "https://x", "", m), l)
        assertNull(e("anthropic", "claude-opus-5-6", Level.AUTO))
        assertEquals("max", e("anthropic", "claude-opus-5-6", Level.DEEPEST))
        assertEquals("high", e("anthropic", "claude-opus-4-5-20251101", Level.DEEPEST))
        assertNull(e("anthropic", "claude-haiku-4-5", Level.DEEP))
        assertEquals("high", e("openrouter", "anthropic/claude-opus-4.5", Level.DEEPEST))
        assertNull(e("openai", "gpt-4o", Level.DEEP))
        assertNull(e("mistral", "mistral-large-latest", Level.DEEP))
    }

    @Test fun webPagesBecomeTextAndPrivateAddressesStayClosed() {
        assertEquals("Title & more\nOne two", readable("<head><title>x</title></head><script>bad()</script><h1>Title &amp; more</h1><p>One <b>two</b></p>"))
        assertEquals(listOf("Alfa" to "https://example.org/a?b=1"), results("""<a rel="nofollow" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fa%3Fb%3D1&amp;rut=x" class='result-link'>Alfa</a><a href="/about">About</a>"""))
        val web = PublicWeb(Halt()) { arrayOf(InetAddress.getByName("10.0.0.1")) }
        for (url in listOf("https://intranet.example.com", "http://example.com", "https://example.com:8443", "file:///x", "nonsense")) assertThrows(url, java.io.IOException::class.java) { web.page(url) }
    }
}
