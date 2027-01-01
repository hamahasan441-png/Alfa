package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A server on this machine that speaks the protocol; the requests, sessions and streams are real. */
class ServerTest {
    @get:Rule val folder = TemporaryFolder()
    private class Got(val headers: Map<String, String>, val json: JsonObject) { val method get() = json["method"].asString; val id get() = json["id"]?.toString() }
    private class Reply(val code: Int, val body: String, val type: String = "application/json", val more: String = "")
    private val got = CopyOnWriteArrayList<Got>()
    private fun result(g: Got, text: String) = Reply(200, """{"jsonrpc":"2.0","id":${g.id},"result":$text}""")
    private val tools = """{"name":"look up","title":"Look up","description":"Finds","annotations":{"readOnlyHint":true},"inputSchema":{"${'$'}schema":"x","type":"object","properties":{"q":{"type":"string"}},"required":["q"]}},{"name":"send","description":"Sends"}"""
    private fun usual(g: Got): Reply = when (g.method) {
        "initialize" -> result(g, """{"protocolVersion":"2025-03-26","capabilities":{},"serverInfo":{"name":"demo"}}""").let { Reply(200, it.body, more = "Mcp-Session-Id: s1\r\n") }
        "notifications/initialized" -> Reply(202, "")
        "tools/list" -> result(g, """{"tools":[$tools]}""")
        else -> result(g, """{"content":[{"type":"text","text":"found it"}]}""")
    }
    @Volatile private var answer: (Got) -> Reply = ::usual
    private val server = ServerSocket(0, 20, InetAddress.getLoopbackAddress()).also { server -> thread(isDaemon = true) { while (true) {
        val s = try { server.accept() } catch (e: Exception) { break }
        thread(isDaemon = true) { s.use {
            val input = s.getInputStream()
            fun line(): String { val b = StringBuilder(); while (true) { val c = input.read(); if (c == '\n'.code || c < 0) return b.toString().trimEnd('\r'); b.append(c.toChar()) } }
            line()
            val headers = HashMap<String, String>()
            while (true) { val h = line(); if (h.isEmpty()) break; headers[h.substringBefore(':').lowercase()] = h.substringAfter(':').trim() }
            val g = Got(headers, JsonParser.parseString(input.readNBytes(headers["content-length"]!!.toInt()).decodeToString()).asJsonObject)
            got += g
            val r = answer(g)
            val body = r.body.toByteArray()
            s.getOutputStream().apply { write("HTTP/1.1 ${r.code} X\r\ncontent-type: ${r.type}\r\ncontent-length: ${body.size}\r\n${r.more}connection: close\r\n\r\n".toByteArray()); write(body); flush() }
        } }
    } } }
    @After fun close() = server.close()
    private val url = "http://127.0.0.1:${server.localPort}/mcp"
    private fun trouble(work: () -> Unit): Trouble { try { work() } catch (e: Trouble) { return e }; throw AssertionError("no trouble") }
    private fun args(s: String = "{}") = JsonParser.parseString(s).asJsonObject

    @Test fun introducesItselfAndLearnsTheTools() {
        val (name, all) = Mcp(Gatepass(url, "k")).tools(Halt())
        assertEquals("demo", name)
        assertEquals(listOf("initialize", "notifications/initialized", "tools/list"), got.map { it.method })
        assertEquals(listOf(null, "s1", "s1"), got.map { it.headers["mcp-session-id"] })
        // The version that was agreed on, not the one that was asked for.
        assertEquals(listOf(null, "2025-03-26", "2025-03-26"), got.map { it.headers["mcp-protocol-version"] })
        assertTrue(got.all { it.headers["authorization"] == "Bearer k" && it.headers["accept"] == "application/json, text/event-stream" })
        assertEquals(listOf("look up" to true, "send" to false), all.map { it.name to it.reads })
        val schema = args(all[0].schema)
        assertFalse(schema.has("\$schema"))
        assertEquals("object", args(all[1].schema)["type"].asString)
        assertEquals("q", schema.getAsJsonArray("required")[0].asString)
    }

    @Test fun aKeyMayHaveItsOwnHeaderAndListsMayHavePages() {
        answer = { g -> if (g.method != "tools/list") usual(g) else if (g.json.getAsJsonObject("params").has("cursor")) result(g, """{"tools":[{"name":"b"}]}""") else result(g, """{"tools":[{"name":"a"}],"nextCursor":"2"}""") }
        assertEquals(listOf("a", "b"), Mcp(Gatepass(url, "k", "X-Api-Key")).tools(Halt()).second.map { it.name })
        assertTrue(got.all { it.headers["x-api-key"] == "k" && "authorization" !in it.headers })
    }

    @Test fun anAnswerMayComeAsAStreamAmongNotices() {
        answer = { g -> if (g.method != "tools/call") usual(g) else Reply(200,
            ": hi\n\nevent: message\ndata: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\",\"params\":{}}\n\ndata: {\"jsonrpc\":\"2.0\",\"id\":${g.id},\"method\":\"sampling/createMessage\"}\n\n" +
                "data: {\"jsonrpc\":\"2.0\",\ndata: \"id\":${g.id},\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"سڵاو\"},{\"type\":\"image\",\"data\":\"AQI=\"},{\"type\":\"resource_link\",\"name\":\"n\",\"uri\":\"u\"}]}}\n\n", "text/event-stream; charset=utf-8") }
        val out = Mcp(Gatepass(url), { it.reversedArray() }).call("x", args(), Halt())
        assertEquals("سڵاو\nn: u", out.text)
        assertArrayEquals(byteArrayOf(2, 1), out.pictures.single())
        answer = { g -> if (g.method != "tools/call") usual(g) else Reply(200, "data: {\"jsonrpc\":\"2.0\"", "text/event-stream") }
        assertEquals(Trouble.Kind.SERVER, trouble { Mcp(Gatepass(url)).call("x", args(), Halt()) }.kind)
    }

    @Test fun aForgottenSessionIsOpenedAgainOnce() {
        var calls = 0
        answer = { g -> if (g.method == "tools/call" && calls++ == 1) Reply(404, "") else usual(g) }
        val m = Mcp(Gatepass(url))
        m.call("x", args(), Halt())
        assertEquals("found it", m.call("x", args(), Halt()).text)
        assertEquals(listOf("initialize", "notifications/initialized", "tools/call", "tools/call", "initialize", "notifications/initialized", "tools/call"), got.map { it.method })
    }

    @Test fun whatGoesWrongIsToldApart() {
        fun with(code: Int, body: String = "", more: String = ""): Trouble { answer = { Reply(code, body, more = more) }; return trouble { Mcp(Gatepass(url, "very-secret")).tools(Halt()) } }
        assertEquals(Trouble.Kind.KEY, with(401).kind)
        assertEquals(Trouble.Kind.MODEL, with(404).kind)
        assertEquals(Trouble.Kind.BUSY, with(429).kind)
        assertEquals("HTTP 500 broken", with(500, """{"error":{"message":"broken"}}""").say)
        assertEquals(Trouble.Kind.SERVER, with(200, "<html>").kind)
        // A key does not follow a server to another address.
        got.clear()
        val moved = with(307, more = "location: http://127.0.0.1:1/else\r\n")
        assertEquals(1, got.size)
        assertTrue(moved.say, "127.0.0.1" in moved.say)
        assertFalse("very-secret" in Gatepass(url, "very-secret").toString())

        answer = { g -> if (g.method == "tools/call") Reply(200, """{"jsonrpc":"2.0","id":${g.id},"error":{"code":-32602,"message":"no such tool"}}""") else usual(g) }
        val box = Toolbox(Library(File(folder.root, "l")), Memories(File(folder.root, "m")), "default", null, far = fars(Server("i", "Demo", "h", abilities = listOf(Ability("x", "", "", "{}", true))), mutableSetOf()) { n, a, h -> Mcp(Gatepass(url)).call(n, a, h) })
        val out = box.run(Part.Call("1", "demo_x", args()))
        assertTrue(out.text, out.error && "no such tool" in out.text)
    }

    @Test fun aLongAnswerIsCutAndAStopIsObeyed() {
        answer = { g -> if (g.method == "tools/call") result(g, """{"content":[{"type":"text","text":"${"a".repeat(40_000)}"}],"isError":true}""") else usual(g) }
        val out = Mcp(Gatepass(url)).call("x", args(), Halt())
        assertTrue(out.error && out.text.length < 17_000 && "24000 characters left out" in out.text)
        answer = { g -> if (g.method == "tools/call") Thread.sleep(20_000); usual(g) }
        val halt = Halt()
        thread { while (got.count { it.method == "tools/call" } < 2) Thread.sleep(5); halt.stop() }
        val start = System.nanoTime()
        try { Mcp(Gatepass(url)).call("x", args(), halt); fail() } catch (_: Stopped) { }
        assertTrue(System.nanoTime() - start < 5_000_000_000)
    }

    @Test fun namesFitEveryProviderAndTheAppsOwnToolsStay() {
        val odd = Server("i", "My server!", "h", abilities = listOf("a.b", "a/b", "off", "x".repeat(100)).map { Ability(it, "", "", """{"required":["q"]}""", false, on = it != "off") })
        val taken = mutableSetOf("my_server_a_b")
        val names = fars(odd, taken) { _, _, _ -> Outcome("") }.map { it.tool.name }
        assertEquals(listOf("my_server_a_b2", "my_server_a_b3"), names.take(2))
        assertTrue(names.size == 3 && names.all { Regex("[A-Za-z0-9_-]{1,64}").matches(it) })
        assertTrue(fars(odd, mutableSetOf()) { _, _, _ -> Outcome("") }.all { it.tool.changes && it.tool.schema()["required"] != null })
        assertTrue(fars(Server("i", "سێرڤەر", "h", abilities = odd.abilities), mutableSetOf()) { _, _, _ -> Outcome("") }[0].tool.name.startsWith("server_"))
    }

    @Test fun onlyReadingToolsAreThereWhenNothingMayChange() {
        val s = Server("i", "Demo", "h", abilities = listOf(Ability("r", "", "", "{}", true), Ability("w", "", "", "{}", false)))
        val box = Toolbox(Library(File(folder.root, "l")), Memories(File(folder.root, "m")), "default", null, far = fars(s, mutableSetOf()) { _, _, _ -> Outcome("ok") })
        assertEquals(listOf("demo_r"), box.tools(false).map { it.name }.filter { "demo" in it })
        assertEquals(listOf("demo_r", "demo_w"), box.another().tools(true).map { it.name }.filter { "demo" in it })
    }

    @Test fun nothingLeavesWithoutAYes() {
        var allow = false; var calls = 0
        val asked = mutableListOf<String>()
        val s = Server("i", "Demo", "h", abilities = listOf(Ability("r", "", "", "{}", true)))
        val box = Toolbox(Library(File(folder.root, "l")), Memories(File(folder.root, "m")), "default", null, far = fars(s, mutableSetOf()) { _, _, _ -> calls++; Outcome("ok") })
        val gate = object : Gate { override fun allow(call: Part.Call, about: String, halt: Halt): Boolean { asked += "${call.name} $about"; return allow }; override fun spend(used: Used) { } }
        fun go(): Turn {
            val steps = mutableListOf(Answer(Note(true, listOf(Part.Call("1", "demo_r", args("""{"q":"react hooks"}""")))), Why.TOOLS, Used(1, 1)), Answer(Note(true, listOf(Part.Text("ok"))), Why.DONE, Used(1, 1)))
            val brain = object : Brain { override val name = "x"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit) = steps.removeAt(0) }
            return Agent(brain, box, gate, Guide(Lang.EN, ""), { null }, show = { }).run(Turn("t", "x", 0, Mode.AUTO, Level.AUTO, "m"), emptyList(), listOf(Part.Text("x")), Halt())
        }
        assertEquals(State.REFUSED, go().blocks.filterIsInstance<Block.Did>().single().state)
        assertEquals(0, calls)
        allow = true
        assertEquals(State.DONE, go().blocks.filterIsInstance<Block.Did>().single().state)
        assertEquals(1 to listOf("demo_r react hooks", "demo_r react hooks"), calls to asked)
    }

    @Test fun theListIsKeptAndEarlierChoicesCount() {
        val a = Ability("a", "A", "say", "{}", true); val b = Ability("b", "B", "say", "{}", false)
        val before = listOf(a.copy(on = false), b.copy(free = true))
        assertEquals(listOf(false to false, true to true, false to false), merged(listOf(a, b, a.copy(name = "new")), before).map { it.on to it.free })
        // What a tool says about itself changed, so the yes that was given no longer counts.
        assertEquals(listOf(true to false), merged(listOf(b.copy(say = "other")), before).map { it.on to it.free })
        assertEquals(listOf(true, false, true), merged(listOf(a, a.copy(name = "big", say = "x".repeat(13_000)), b), emptyList()).map { it.on })

        val store = Servers(File(folder.root, "servers/list.json"))
        store.put(Server("1", "One", "h", abilities = listOf(a))); store.put(Server("2", "Two", "h")); store.put(Server("1", "Uno", "h", false, before))
        assertEquals(listOf(Server("1", "Uno", "h", false, before), Server("2", "Two", "h")), Servers(File(folder.root, "servers/list.json")).all())
        store.remove("1")
        assertEquals(listOf("2"), store.all().map { it.id })
        assertEquals(listOf("u?k=1", "k", "X"), Gatepass.decode(Gatepass("u?k=1", "k", "X").encode())!!.let { listOf(it.url, it.key, it.header) })
        assertNull(Gatepass.decode("{"))
        assertEquals("https://a.b/mcp?key=1", endpoint(" a.b/mcp?key=1 "))
        assertNull(endpoint("http://example.com/mcp"))
        assertNull(endpoint("https://user:pw@a.b/mcp"))
        assertEquals("http://192.168.1.4:3000/mcp", endpoint("http://192.168.1.4:3000/mcp"))
    }
}
