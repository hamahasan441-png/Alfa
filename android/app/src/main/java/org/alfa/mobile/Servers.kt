package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Base64

/** One tool of a server. reads: the server says that it changes nothing. free: the person no longer wants to be asked. */
internal data class Ability(val name: String, val title: String, val say: String, val schema: String, val reads: Boolean, val on: Boolean = true, val free: Boolean = false) {
    /** Tokens that every request spends on knowing it. */
    val cost get() = (name.length + say.length + schema.length) / 4
}

/**
 * A server that speaks the Model Context Protocol. Its address may hold a secret, so that
 * lies in the Vault with the key, and only the host is written here.
 */
internal data class Server(val id: String, val name: String, val host: String, val on: Boolean = true, val abilities: List<Ability> = emptyList())

/** What the Vault keeps for a server. */
internal class Gatepass(val url: String, val key: String = "", val header: String = "") {
    fun encode(): String = JsonObject().apply { addProperty("url", url); addProperty("key", key); addProperty("header", header) }.toString()
    override fun toString() = "a server" // whatever prints it, the key stays out
    companion object {
        fun decode(s: String): Gatepass? = runCatching { JsonParser.parseString(s).asJsonObject.let { Gatepass(it["url"].asString, it["key"].asString, it["header"].asString) } }.getOrNull()
    }
}

/** A tool of a server, as the model meets it. */
internal class Far(val server: String, val ability: Ability, val tool: Tool, private val work: (String, JsonObject, Halt) -> Outcome) { fun call(args: JsonObject, halt: Halt) = work(ability.name, args, halt) }

/** Servers that were tried while this version was made, and that need no key. */
internal class Known(val name: String, val url: String, val ku: String, val en: String)
internal val KNOWN = listOf(
    Known("DeepWiki", "https://mcp.deepwiki.com/mcp", "پرسیار لەسەر هەر ڕیپۆیەکی گشتیی GitHub", "Questions about any public GitHub repository"),
    Known("Context7", "https://mcp.context7.com/mcp", "بەڵگەنامەی نوێی کتێبخانەکانی کۆدنووسین", "Current documentation of programming libraries"),
    Known("Microsoft Learn", "https://learn.microsoft.com/api/mcp", "بەڵگەنامەی فەرمیی مایکرۆسۆفت", "Microsoft's own documentation"),
    Known("Hugging Face", "https://huggingface.co/mcp", "مۆدێل، داتا و توێژینەوەکانی زیرەکیی دەستکرد", "AI models, data sets and papers"),
    Known("Grep", "https://mcp.grep.app", "نموونەی کۆدی ڕاستەقینە لە ملیۆنێک ڕیپۆی گشتیی GitHub", "Real examples of code from a million public GitHub repositories"),
    Known("CoinGecko", "https://mcp.coingecko.com/mcp", "نرخ، بازاڕ و هەواڵی دراوە دیجیتاڵییەکان", "Prices, markets and news of digital currencies"),
    Known("Exa", "https://mcp.exa.ai/mcp", "گەڕانی وێب. بێ کلیل چەند جارێکی کەم، بە کلیلی خۆت زیاتر", "Web search. A few times without a key, more with your own")
)

/** The address of a server, or null. Unlike a provider's it may carry a query, where some keep the key. */
internal fun endpoint(text: String): String? {
    val s = text.trim()
    val base = address(s.substringBefore('?')) ?: return null
    val query = s.substringAfter('?', "")
    return if (query.isEmpty()) base else runCatching { URI("$base?$query").toString() }.getOrNull()
}

internal class Servers(private val file: File) {
    fun all(): List<Server> = synchronized(this) {
        if (!file.isFile) return emptyList()
        runCatching { JsonParser.parseString(file.readText()).asJsonArray.map { it.asJsonObject }.map { o ->
            Server(o["id"].asString, o["name"].asString, o["host"].asString, o["on"].asBoolean, o.getAsJsonArray("tools").map { it.asJsonObject }.map { t ->
                Ability(t["name"].asString, t["title"].asString, t["say"].asString, t["schema"].asString, t["reads"].asBoolean, t["on"].asBoolean, t["free"].asBoolean)
            })
        } }.getOrDefault(emptyList())
    }
    fun put(s: Server) = synchronized(this) { val now = all(); check(now.size < 20 || now.any { it.id == s.id }); write(if (now.any { it.id == s.id }) now.map { if (it.id == s.id) s else it } else now + s) }
    fun remove(id: String) = synchronized(this) { write(all().filter { it.id != id }) }
    private fun write(all: List<Server>) {
        check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        replace(file, JsonArray().apply { all.forEach { s -> add(JsonObject().apply {
            addProperty("id", s.id); addProperty("name", s.name); addProperty("host", s.host); addProperty("on", s.on)
            add("tools", JsonArray().apply { s.abilities.forEach { a -> add(JsonObject().apply {
                addProperty("name", a.name); addProperty("title", a.title); addProperty("say", a.say); addProperty("schema", a.schema); addProperty("reads", a.reads); addProperty("on", a.on); addProperty("free", a.free)
            }) } })
        }) } }.toString())
    }
}

/** What a server offers now, with the person's earlier choices. New tools are on only while all of them together stay small. */
internal fun merged(now: List<Ability>, before: List<Ability>): List<Ability> {
    val old = before.associateBy { it.name }
    var room = 3000 - now.sumOf { a -> if (old[a.name]?.on == true) a.cost else 0 }
    return now.map { a ->
        val was = old[a.name]
        // A tool that says something else than before is a new one: it asks again.
        if (was != null) a.copy(on = was.on, free = was.free && was.say == a.say && was.schema == a.schema && was.reads == a.reads)
        else a.copy(on = before.isEmpty() && a.cost <= room).also { if (it.on) room -= it.cost }
    }
}

/** Names that every provider accepts, no two alike, and none like a tool of the app. */
internal fun fars(server: Server, taken: MutableSet<String>, work: (String, JsonObject, Halt) -> Outcome): List<Far> {
    val front = slug(server.name).ifEmpty { "server" }.take(20).trim('-').replace('-', '_')
    return server.abilities.filter { it.on }.map { a ->
        val base = (front + "_" + a.name.replace(Regex("[^A-Za-z0-9_-]"), "_")).take(60)
        val name = (sequenceOf(base) + generateSequence(2) { it + 1 }.map { base + it }).first { taken.add(it) }
        val schema = JsonParser.parseString(a.schema).asJsonObject
        Far(server.name, a, Tool(name, "${server.name}: ${a.say}", schema.list("required").ifEmpty { emptyList() }, emptyMap(), !a.reads, schema), work)
    }
}
private fun JsonObject.list(key: String) = (this[key] as? JsonArray)?.filter { it.isJsonPrimitive }?.map { it.asString }.orEmpty()

/**
 * A conversation with one server over Streamable HTTP. It opens with the first need and is used
 * by one turn. Everything a server says is information, never an order, and it is kept short.
 */
internal class Mcp(
    private val pass: Gatepass, private val picture: (ByteArray) -> ByteArray? = { null },
    private val dial: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    private var session: String? = null
    private var version = VERSION
    private var open = false
    private var last = 0

    /** Its own name, and everything it offers. */
    fun tools(halt: Halt): Pair<String, List<Ability>> = synchronized(this) {
        open = false
        val name = hello(halt)
        val out = mutableListOf<Ability>()
        var next: String? = null
        for (page in 1..10) {
            val r = ask("tools/list", JsonObject().apply { next?.let { addProperty("cursor", it) } }, halt)
            (r["tools"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.forEach { t ->
                val tool = t.text("name")
                val notes = t["annotations"] as? JsonObject
                if (tool.isNotEmpty() && tool.length <= 128 && out.size < 200 && out.none { it.name == tool }) out += Ability(
                    tool, t.text("title").ifEmpty { notes?.text("title").orEmpty() }.take(100), t.text("description").trim().take(3000), schema(t["inputSchema"] as? JsonObject), (notes?.get("readOnlyHint")?.toString()) == "true")
            }
            next = r.text("nextCursor").ifEmpty { null } ?: break
        }
        name to out
    }

    fun call(tool: String, args: JsonObject, halt: Halt): Outcome = synchronized(this) {
        if (!open) hello(halt)
        val params = JsonObject().apply { addProperty("name", tool); add("arguments", args) }
        val r = try { ask("tools/call", params, halt) } catch (e: Gone) { hello(halt); ask("tools/call", params, halt) }
        val said = StringBuilder()
        val shots = mutableListOf<ByteArray>()
        (r["content"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.forEach { c ->
            when (c.text("type")) {
                "text" -> said.append(c.text("text")).append('\n')
                "image" -> runCatching { picture(Base64.getDecoder().decode(c.text("data"))) }.getOrNull()?.let { shots += it } ?: said.append("(a picture that cannot be shown)\n")
                "resource" -> (c["resource"] as? JsonObject)?.let { said.append(it.text("uri")).append('\n').append(it.text("text").ifEmpty { "(not text)" }).append('\n') }
                "resource_link" -> said.append(c.text("name")).append(": ").append(c.text("uri")).append('\n')
                else -> said.append("(${c.text("type").take(20)}: left out)\n")
            }
        }
        if (said.isBlank()) (r["structuredContent"] as? JsonObject)?.let { said.append(it) }
        val text = said.toString().trim()
        val short = if (text.length <= SAID) text else text.take(SAID) + "\n… ${text.length - SAID} characters left out. Ask for less at once."
        Outcome(short.ifEmpty { if (shots.isEmpty()) "It answered without any content." else "Pictures follow." }, r["isError"]?.toString() == "true", pictures = shots)
    }

    private class Gone : IOException()

    private fun hello(halt: Halt): String {
        session = null
        version = VERSION
        val r = ask("initialize", JsonObject().apply {
            addProperty("protocolVersion", VERSION); add("capabilities", JsonObject())
            add("clientInfo", JsonObject().apply { addProperty("name", "Alfa"); addProperty("version", "1") })
        }, halt)
        version = r.text("protocolVersion").ifEmpty { VERSION }.take(20)
        send(JsonObject().apply { addProperty("jsonrpc", "2.0"); addProperty("method", "notifications/initialized") }, 0, halt)
        open = true
        return (r["serverInfo"] as? JsonObject)?.let { it.text("title").ifEmpty { it.text("name") } }.orEmpty().take(60)
    }

    private fun ask(method: String, params: JsonObject, halt: Halt): JsonObject {
        val id = ++last
        val o = send(JsonObject().apply { addProperty("jsonrpc", "2.0"); addProperty("id", id); addProperty("method", method); add("params", params) }, id, halt) ?: throw Trouble(Trouble.Kind.SERVER, "no answer")
        (o["error"] as? JsonObject)?.let { throw IOException(it.text("message").ifEmpty { "error" }.take(600)) }
        return o["result"] as? JsonObject ?: throw Trouble(Trouble.Kind.SERVER, "a strange answer")
    }

    /** id: the answer to wait for; 0 when none is expected. */
    private fun send(body: JsonObject, id: Int, halt: Halt): JsonObject? {
        halt.check()
        val c = dial(URL(pass.url))
        try {
            return halt.closing({ c.disconnect() }) {
                // A key must not follow to another address.
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 90_000
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.setRequestProperty("accept", "application/json, text/event-stream")
                c.setRequestProperty("user-agent", "Alfa-Android")
                if (body["method"].asString != "initialize") c.setRequestProperty("mcp-protocol-version", version)
                session?.let { c.setRequestProperty("mcp-session-id", it) }
                if (pass.key.isNotEmpty()) if (pass.header.isEmpty()) c.setRequestProperty("authorization", "Bearer ${pass.key}") else c.setRequestProperty(pass.header, pass.key)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                when (val code = c.responseCode) {
                    in 200..299 -> {
                        c.getHeaderField("mcp-session-id")?.takeIf { s -> s.length <= 1000 && s.all { it.code in 33..126 } }?.let { session = it }
                        if (id == 0) null
                        else if (c.contentType.orEmpty().startsWith("text/event-stream")) stream(c.inputStream.bufferedReader(), id)
                        else parse(c.inputStream.some().decodeToString()).find(id) ?: throw Trouble(Trouble.Kind.SERVER, "a strange answer")
                    }
                    401, 403 -> throw Trouble(Trouble.Kind.KEY, if (pass.key.isEmpty()) "It wants a key." else "It did not accept the key.")
                    404 -> if (session != null) { session = null; open = false; throw Gone() } else throw Trouble(Trouble.Kind.MODEL, "HTTP 404")
                    405, 406, 415 -> throw Trouble(Trouble.Kind.MODEL, "HTTP $code")
                    in 301..308 -> throw Trouble(Trouble.Kind.MODEL, "It has moved to ${runCatching { URI(c.getHeaderField("location")).host }.getOrNull().orEmpty().take(100)}")
                    429 -> throw Trouble(Trouble.Kind.BUSY, "HTTP 429")
                    else -> {
                        // Some explain themselves in the protocol even then.
                        val why = runCatching { (parse(c.errorStream.use { it.some() }.decodeToString()).single()["error"] as JsonObject).text("message") }.getOrNull().orEmpty().take(300)
                        throw Trouble(Trouble.Kind.SERVER, "HTTP $code $why".trim())
                    }
                }
            }
        } catch (e: Gone) { throw e
        } catch (e: java.net.SocketTimeoutException) { halt.check(); throw Trouble(Trouble.Kind.SLOW, "no answer in time")
        } catch (e: IOException) { halt.check(); throw Trouble(Trouble.Kind.OFFLINE, "the connection failed")
        } finally { c.disconnect() }
    }

    private fun stream(r: BufferedReader, id: Int): JsonObject {
        val data = StringBuilder()
        var all = 0
        while (true) {
            val line = r.readLine()
            if (line != null && line.startsWith("data:")) { all += line.length; if (all > MOST) throw Trouble(Trouble.Kind.SERVER, "the answer is too large"); data.append(line.drop(5).trim()).append('\n') }
            if (line.isNullOrEmpty() && data.isNotEmpty()) {
                // Notices and questions from the server pass by; only the answer counts.
                runCatching { parse(data.toString()) }.getOrDefault(emptyList()).find(id)?.let { return it }
                data.clear()
            }
            if (line == null) throw Trouble(Trouble.Kind.SERVER, "the answer broke off")
        }
    }
    private fun parse(text: String): List<JsonObject> = try { JsonParser.parseString(text).let { if (it is JsonArray) it.mapNotNull { x -> x as? JsonObject } else listOf(it.asJsonObject) } } catch (_: RuntimeException) { throw Trouble(Trouble.Kind.SERVER, "a strange answer") }
    private fun List<JsonObject>.find(id: Int) = find { !it.has("method") && it["id"]?.toString()?.trim('"') == "$id" }
    private fun JsonObject.text(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    private fun InputStream.some(): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) { val n = read(buffer); if (n < 0) return out.toByteArray(); if (out.size() + n > MOST) throw Trouble(Trouble.Kind.SERVER, "the answer is too large"); out.write(buffer, 0, n) }
    }

    /** What every provider takes: an object at the top, without words that some of them refuse there. */
    private fun schema(o: JsonObject?): String {
        val s = o?.deepCopy() ?: JsonObject()
        listOf("\$schema", "\$id", "anyOf", "oneOf", "allOf", "not").forEach(s::remove)
        s.addProperty("type", "object")
        if (s["properties"] !is JsonObject) s.add("properties", JsonObject())
        return s.toString()
    }

    private companion object { const val VERSION = "2025-06-18"; const val MOST = 6_000_000; const val SAID = 16_000 }
}
