package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.io.BufferedReader
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * A provider over HTTPS, in the two forms they all speak: OpenAI's chat
 * completions and Anthropic's messages. Answers arrive as a stream.
 */
internal class Wire(private val link: Link) : Brain {
    override val name get() = link.model
    private val by = "${link.provider.id}/${link.model}"
    private val claude = link.provider.protocol == Protocol.ANTHROPIC
    private var sent = 0
    override fun another() = Wire(link)

    override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
        var tries = 0
        while (true) {
            halt.check()
            var heard = false
            val body = if (claude) anthropic(request) else openai(request)
            try {
                return post(body, halt) { reader -> if (claude) readAnthropic(reader, halt) { heard = true; hear(it) } else readOpenai(reader, halt) { heard = true; hear(it) } }
            } catch (e: Rejected) {
                halt.check()
                if (!heard && learn(e, body)) continue
                val trouble = e.trouble()
                if (heard || !trouble.again || ++tries > RETRIES) throw trouble
                halt.sleep(e.wait ?: (1500L shl tries))
            } catch (e: IOException) {
                halt.check()
                // Words already on the screen would appear twice: leave a second try to the person.
                if (heard || ++tries > RETRIES) throw Trouble(if (e is SocketTimeoutException || heard) Trouble.Kind.SLOW else Trouble.Kind.OFFLINE)
                halt.sleep(1000L shl tries)
            }
        }
    }

    // ---- what goes out ------------------------------------------------------

    private fun openai(r: Request) = JsonObject().apply {
        val skip = refused[by].orEmpty()
        addProperty("model", link.model)
        addProperty("stream", true)
        if ("stream_options" !in skip) add("stream_options", obj("include_usage" to true))
        effort(link, r.level)?.let { level ->
            if (link.provider.id == "openrouter") { if ("reasoning" !in skip) add("reasoning", obj("effort" to level)) }
            else if ("reasoning_effort" !in skip) addProperty("reasoning_effort", level)
        }
        afford[by]?.let { addProperty("max_tokens", it) }
        add("messages", JsonArray().apply {
            add(obj("role" to "system", "content" to r.system))
            for (n in r.notes) {
                if (!n.mine) {
                    for (p in n.parts) if (p is Part.Result) add(obj("role" to "tool", "tool_call_id" to p.id, "content" to p.text))
                    val said = n.parts.filter { it !is Part.Result }
                    if (said.any { it is Part.Picture }) add(obj("role" to "user", "content" to JsonArray().apply {
                        for (p in said) if (p is Part.Text) add(obj("type" to "text", "text" to p.text))
                        else if (p is Part.Picture) {
                            add(obj("type" to "text", "text" to called(p, PICTURE in skip)))
                            if (PICTURE !in skip) r.picture(p.file)?.let { add(obj("type" to "image_url", "image_url" to obj("url" to "data:${kind(it)};base64," + Base64.getEncoder().encodeToString(it)))) }
                        }
                    })) else if (said.isNotEmpty()) add(obj("role" to "user", "content" to n.text))
                } else if (n.raw != null && n.by == by) add(n.raw)
                else add(obj("role" to "assistant", "content" to n.text).apply {
                    if (n.calls.isNotEmpty()) add("tool_calls", JsonArray().apply { n.calls.forEach { add(obj("id" to it.id, "type" to "function", "function" to obj("name" to it.name, "arguments" to it.args.toString()))) } })
                })
            }
        })
        if (r.tools.isNotEmpty()) add("tools", JsonArray().apply {
            r.tools.forEach { add(obj("type" to "function", "function" to obj("name" to it.name, "description" to it.say, "parameters" to it.schema()))) }
        })
    }

    private fun anthropic(r: Request) = JsonObject().apply {
        val skip = refused[by].orEmpty()
        val modern = Regex("claude-[a-z]+-([5-9]|4-[5-9])").containsMatchIn(link.model)
        addProperty("model", link.model)
        addProperty("stream", true)
        addProperty("max_tokens", afford[by] ?: if (modern) 64_000 else 8_000)
        addProperty("system", r.system)
        if (direct && "cache_control" !in skip) add("cache_control", obj("type" to "ephemeral"))
        effort(link, r.level)?.let { if ("output_config" !in skip) add("output_config", obj("effort" to it)) }
        if (Regex("claude-[a-z]+-([5-9]|4-[6-9])").containsMatchIn(link.model) && "thinking" !in skip) add("thinking", obj("type" to "adaptive", "display" to "summarized"))
        if (fallback && "fallbacks" !in skip) addProperty("fallbacks", "default")
        add("messages", JsonArray().apply {
            for (n in r.notes) add(obj("role" to if (n.mine) "assistant" else "user", "content" to when {
                n.raw != null && n.by == by -> n.raw
                else -> JsonArray().apply {
                    // Results answer the calls before them, so they come first.
                    for (p in n.parts.sortedBy { it !is Part.Result && !n.mine }) when (p) {
                        is Part.Text -> if (p.text.isNotBlank()) add(obj("type" to "text", "text" to p.text))
                        is Part.Picture -> {
                            add(obj("type" to "text", "text" to called(p, PICTURE in skip)))
                            if (PICTURE !in skip) r.picture(p.file)?.let { add(obj("type" to "image", "source" to obj("type" to "base64", "media_type" to kind(it), "data" to Base64.getEncoder().encodeToString(it)))) }
                        }
                        is Part.Call -> add(obj("type" to "tool_use", "id" to p.id, "name" to p.name, "input" to p.args))
                        is Part.Result -> add(obj("type" to "tool_result", "tool_use_id" to p.id, "content" to p.text, "is_error" to p.error))
                    }
                }
            }))
        })
        if (r.tools.isNotEmpty()) add("tools", JsonArray().apply {
            r.tools.forEach { add(obj("name" to it.name, "description" to it.say, "input_schema" to it.schema()).apply { if (direct) addProperty("eager_input_streaming", true) }) }
        })
    }

    private val direct get() = link.host == "api.anthropic.com"
    /** Models whose safety check can decline: the provider then answers with another of its models. */
    private val fallback get() = direct && Regex("claude-(opus-5|fable-5|sonnet-5-[56])").containsMatchIn(link.model)

    private fun <T> post(body: JsonObject, halt: Halt, read: (BufferedReader) -> T): T {
        val c = connect(link, if (claude) "/v1/messages" else "/chat/completions")
        return halt.closing({ c.disconnect() }) {
            try {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.setRequestProperty("accept", "text/event-stream")
                if (claude && body.has("fallbacks")) c.setRequestProperty("anthropic-beta", "server-side-fallback-2026-07-01")
                val bytes = body.toString().also { sent = it.length }.toByteArray()
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode != 200) throw rejected(c)
                c.inputStream.bufferedReader().use(read)
            } catch (e: RuntimeException) {
                // Closing the connection from the stop button can surface as almost anything.
                halt.check()
                throw e
            } finally { c.disconnect() }
        }
    }

    /** Some servers reject a field the others need. Leave it out from then on, and ask again. */
    private fun learn(e: Rejected, body: JsonObject): Boolean {
        if (e.code == 402) {
            val can = Regex("can only afford (\\d+)").find(e.say)?.groupValues?.get(1)?.toIntOrNull() ?: return false
            if (can < 300 || afford[by] != null) return false
            afford[by] = can - can / 20
            return true
        }
        // A model without eyes goes on with the words, and is told that there was a picture.
        if (e.code in setOf(400, 404, 415, 422) && PICTURE !in refused[by].orEmpty() && "\"image" in body.toString() && Regex("image|vision|multimodal", RegexOption.IGNORE_CASE).containsMatchIn(e.say)) { refused.merge(by, setOf(PICTURE)) { a, b -> a + b }; return true }
        if (e.code != 400 && e.code != 422) return false
        if ("max_tokens" in e.say && claude && afford[by] == null) { afford[by] = Regex("(\\d{4,6})").findAll(e.say).map { it.value.toInt() }.filter { it < 64_000 }.maxOrNull() ?: 4096; return true }
        val field = OPTIONAL.find { body.has(it) && it in e.say } ?: return false
        refused.merge(by, setOf(field)) { a, b -> a + b }
        return true
    }

    // ---- what comes back ----------------------------------------------------

    private class Piece(var id: String = "", var name: String = "", val args: StringBuilder = StringBuilder(), var more: JsonObject? = null)

    private fun readOpenai(reader: BufferedReader, halt: Halt, hear: (Heard) -> Unit): Answer {
        val text = StringBuilder()
        val thinking = StringBuilder()
        val calls = sortedMapOf<Int, Piece>()
        var finish = ""
        var used: Used? = null
        var any = false
        events(reader, halt) { data ->
            if (data == "[DONE]") return@events true
            val o = parse(data) ?: return@events false
            (o.get("error") as? JsonObject)?.let { throw Rejected(it.int("code") ?: 500, said(it), null) }
            (o.get("usage") as? JsonObject)?.let { used = counted(it) }
            val choice = (o.get("choices") as? JsonArray)?.firstOrNull() as? JsonObject ?: return@events false
            any = true
            choice.str("finish_reason")?.let { finish = it }
            val d = choice.get("delta") as? JsonObject ?: return@events false
            (d.str("reasoning_content") ?: d.str("reasoning"))?.takeIf { it.isNotEmpty() }?.let { thinking.append(it); hear(Heard.Thinking(it)) }
            d.str("content")?.takeIf { it.isNotEmpty() }?.let { text.append(it); hear(Heard.Word(it)) }
            (d.get("tool_calls") as? JsonArray)?.forEachIndexed { i, e ->
                val t = e.asJsonObject
                // Some servers send whole calls without an index, one after another.
                val at = t.int("index") ?: if (t.str("id") != null) calls.size + i else maxOf(0, calls.size - 1)
                val p = calls.getOrPut(at) { Piece() }
                t.str("id")?.takeIf { it.isNotEmpty() }?.let { p.id = it }
                t.get("extra_content")?.let { p.more = obj("extra_content" to it) }
                val f = t.get("function") as? JsonObject
                f?.str("name")?.takeIf { it.isNotEmpty() && p.name.isEmpty() }?.let { p.name = it; hear(Heard.Calling(it)) }
                f?.str("arguments")?.let { p.args.append(it) }
            }
            false
        }
        if (!any || (finish.isEmpty() && calls.isNotEmpty())) throw SocketTimeoutException("the answer ended early")
        val parts = mutableListOf<Part>()
        if (text.isNotEmpty()) parts += Part.Text(text.toString())
        calls.values.forEachIndexed { i, p -> parts += call(p.id.ifEmpty { "call_${System.nanoTime()}_$i" }, p.name, p.args.toString()) }
        val said = parts.filterIsInstance<Part.Call>()
        val raw = obj("role" to "assistant", "content" to text.toString()).apply {
            if (said.isNotEmpty()) {
                add("tool_calls", JsonArray().apply {
                    said.forEachIndexed { i, c -> add(obj("id" to c.id, "type" to "function", "function" to obj("name" to c.name, "arguments" to c.args.toString())).apply { calls.values.elementAt(i).more?.entrySet()?.forEach { (k, v) -> add(k, v) } }) }
                })
                // DeepSeek wants its reasoning back for as long as the same task uses tools.
                if (thinking.isNotEmpty() && link.provider.id == "deepseek") addProperty("reasoning_content", thinking.toString())
            }
        }
        val why = when {
            said.isNotEmpty() && finish != "length" -> Why.TOOLS
            finish == "length" -> Why.CUT
            finish == "content_filter" -> Why.REFUSED
            else -> Why.DONE
        }
        return Answer(Note(true, parts, raw, by), why, used?.let(::paid) ?: guess(text.length + thinking.length + calls.values.sumOf { it.args.length }))
    }

    private fun readAnthropic(reader: BufferedReader, halt: Halt, hear: (Heard) -> Unit): Answer {
        val blocks = sortedMapOf<Int, JsonObject>()
        val args = mutableMapOf<Int, StringBuilder>()
        var why = ""
        var input = 0L
        var output = 0L
        var read = 0L
        var written = 0L
        var ended = false
        events(reader, halt) { data ->
            val o = parse(data) ?: return@events false
            val i = o.int("index") ?: 0
            when (o.str("type")) {
                "error" -> (o.get("error") as JsonObject).let { throw Rejected(when (it.str("type")) { "overloaded_error" -> 529; "rate_limit_error" -> 429; else -> 500 }, said(it), null) }
                "message_start" -> ((o.get("message") as? JsonObject)?.get("usage") as? JsonObject)?.let {
                    read = it.long("cache_read_input_tokens")
                    written = it.long("cache_creation_input_tokens")
                    input = it.long("input_tokens") + written + read
                }
                "content_block_start" -> {
                    val b = o.getAsJsonObject("content_block")
                    blocks[i] = b
                    if (b.str("type") == "tool_use") { args[i] = StringBuilder(); hear(Heard.Calling(b.str("name").orEmpty())) }
                }
                "content_block_delta" -> {
                    val b = blocks[i] ?: return@events false
                    val d = o.getAsJsonObject("delta")
                    when (d.str("type")) {
                        "text_delta" -> { b.grow("text", d.str("text")); hear(Heard.Word(d.str("text").orEmpty())) }
                        "thinking_delta" -> { b.grow("thinking", d.str("thinking")); hear(Heard.Thinking(d.str("thinking").orEmpty())) }
                        "signature_delta" -> b.grow("signature", d.str("signature"))
                        "input_json_delta" -> args[i]?.append(d.str("partial_json").orEmpty())
                    }
                }
                "message_delta" -> {
                    (o.get("delta") as? JsonObject)?.str("stop_reason")?.let { why = it }
                    (o.get("usage") as? JsonObject)?.let { output = it.long("output_tokens") }
                }
                "message_stop" -> { ended = true; return@events true }
            }
            false
        }
        if (!ended) throw SocketTimeoutException("the answer ended early")
        val parts = mutableListOf<Part>()
        val raw = JsonArray()
        for ((i, b) in blocks) {
            when (b.str("type")) {
                "text" -> if (!b.str("text").isNullOrEmpty()) parts += Part.Text(b.str("text")!!)
                "tool_use" -> {
                    val c = call(b.str("id").orEmpty(), b.str("name").orEmpty(), args[i].toString())
                    parts += c
                    b.add("input", c.args)
                }
            }
            if (b.str("type") != "text" || !b.str("text").isNullOrEmpty()) raw.add(b)
        }
        return Answer(Note(true, parts, raw, by), when (why) {
            "tool_use" -> Why.TOOLS
            "max_tokens", "model_context_window_exceeded" -> Why.CUT
            "refusal" -> Why.REFUSED
            else -> Why.DONE
        }, paid(Used(input, output, read = read, written = written)))
    }

    /** Servers count in the same words but not the same way: some leave the tokens of thinking out of completion_tokens, never out of the total. */
    private fun counted(o: JsonObject): Used {
        val sent = o.long("prompt_tokens")
        val more = o.get("prompt_tokens_details") as? JsonObject
        val open = link.provider.id == "openrouter"
        // OpenRouter says what was taken from the account; with a key of your own there, the other provider's part comes on top.
        val cost = o.double("cost").takeIf { open }?.let { it + if ((o.get("is_byok") as? JsonPrimitive)?.asBoolean == true) (o.get("cost_details") as? JsonObject)?.double("upstream_inference_cost") ?: 0.0 else 0.0 }
        return Used(sent, maxOf(o.long("completion_tokens"), o.long("total_tokens") - sent), read = maxOf(more?.long("cached_tokens") ?: 0, o.long("prompt_cache_hit_tokens")), written = more?.long("cache_write_tokens") ?: 0, cost = cost)
    }
    private fun paid(used: Used) = if (used.cost != null) used else used.copy(cost = link.price?.of(used))

    private fun call(id: String, name: String, args: String): Part.Call {
        val parsed = if (args.isBlank()) JsonObject() else runCatching { JsonParser.parseString(args) as? JsonObject }.getOrNull()
        return Part.Call(id, name, parsed ?: JsonObject(), broken = parsed == null)
    }

    /** Server-sent events: data lines up to a blank one. take returns true at the end. */
    private fun events(reader: BufferedReader, halt: Halt, take: (String) -> Boolean) {
        val data = StringBuilder()
        while (true) {
            halt.check()
            val line = reader.readLine()
            if (line != null && line.startsWith("data:")) { if (data.isNotEmpty()) data.append('\n'); data.append(line.removePrefix("data:").removePrefix(" ")) }
            else if (line.isNullOrEmpty() && data.isNotEmpty()) { val done = take(data.toString()); data.clear(); if (done) return }
            if (line == null) return
        }
    }

    private fun guess(out: Int) = Used(sent / 3L, out / 3L, guessed = true)

    companion object {
        private const val RETRIES = 2
        private const val PICTURE = "picture"
        /** The name by which a tool can take the picture that follows. */
        private fun called(p: Part.Picture, blind: Boolean) = if (blind) "(Picture ${p.file.label} is here, which this model cannot be shown.)" else "Picture ${p.file.label}:"
        private fun kind(picture: ByteArray) = if (isPng(picture)) "image/png" else "image/jpeg"
        private val OPTIONAL = listOf("stream_options", "reasoning_effort", "reasoning", "output_config", "thinking", "fallbacks", "cache_control")
        private val refused = ConcurrentHashMap<String, Set<String>>()
        private val afford = ConcurrentHashMap<String, Int>()
    }
}

/** An answer that was not 200. wait: what the server asked for, in milliseconds. */
internal class Rejected(val code: Int, val say: String, val wait: Long?) : IOException("HTTP $code") {
    fun trouble() = Trouble(when {
        code == 401 || code == 403 && Regex("key|auth|credential|permission", RegexOption.IGNORE_CASE).containsMatchIn(say) -> Trouble.Kind.KEY
        code == 402 || Regex("insufficient|credit balance|quota|billing", RegexOption.IGNORE_CASE).containsMatchIn(say) && code in setOf(400, 403, 429) -> Trouble.Kind.MONEY
        code == 404 -> Trouble.Kind.MODEL
        code == 408 || code == 504 -> Trouble.Kind.SLOW
        code == 429 || code == 529 || code == 503 -> Trouble.Kind.BUSY
        code == 413 || code == 400 && Regex("context|too long|maximum.*tokens|prompt is too", RegexOption.IGNORE_CASE).containsMatchIn(say) -> Trouble.Kind.LONG
        code >= 500 -> Trouble.Kind.SERVER
        else -> Trouble.Kind.OTHER
    }, say)
}

/** Every request goes through here: the address is checked again, and a redirect never carries the key away. */
internal fun connect(link: Link, path: String, header: String = ""): HttpURLConnection {
    val base = address(link.base) ?: throw Trouble(Trouble.Kind.OTHER, "address")
    return (URL(base + path).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        connectTimeout = 20_000
        readTimeout = 180_000
        useCaches = false
        setRequestProperty("user-agent", "Alfa")
        if (link.provider.protocol == Protocol.ANTHROPIC) setRequestProperty("anthropic-version", "2023-06-01")
        if (link.key.isNotEmpty()) {
            if (header.isNotEmpty()) setRequestProperty(header, link.key)
            else if (link.provider.protocol == Protocol.ANTHROPIC) setRequestProperty("x-api-key", link.key) else setRequestProperty("authorization", "Bearer ${link.key}")
        }
    }
}

internal fun rejected(c: HttpURLConnection): Rejected {
    val body = runCatching { c.errorStream?.use { it.readNBytesCompat(20_000).decodeToString() } }.getOrNull().orEmpty()
    val parsed = parse(body) ?: runCatching { JsonParser.parseString(body).asJsonArray.first().asJsonObject }.getOrNull()
    val say = (parsed?.get("error") as? JsonObject)?.let(::said) ?: parsed?.str("error") ?: parsed?.str("message") ?: ""
    return Rejected(c.responseCode, say, c.getHeaderField("retry-after")?.toLongOrNull()?.takeIf { it in 0..60 }?.times(1000))
}

internal fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (out.size() < max) { val n = read(buffer, 0, minOf(buffer.size, max - out.size())); if (n < 0) break; out.write(buffer, 0, n) }
    return out.toByteArray()
}

private fun said(error: JsonObject): String {
    val inner = (error.get("metadata") as? JsonObject)?.str("raw")?.take(200)
    return listOfNotNull(error.str("message"), inner).joinToString(" ").replace(Regex("\\b(sk|key|gsk|xai|AIza)[-_A-Za-z0-9*.]{6,}"), "…").take(400)
}

internal class Offer(val id: String, val name: String, val price: Price? = null)

/** The provider's own list of models: also the test that the key works. */
internal fun models(link: Link, halt: Halt = Halt()): List<Offer> {
    val claude = link.provider.protocol == Protocol.ANTHROPIC
    val c = connect(link, if (claude) "/v1/models?limit=1000" else "/models")
    try {
        return halt.closing({ c.disconnect() }) {
            c.readTimeout = 30_000
            if (c.responseCode != 200) throw rejected(c).trouble()
            val o = JsonParser.parseString(c.inputStream.use { it.readNBytesCompat(12_000_000).decodeToString() })
            val list = (o as? JsonArray) ?: o.asJsonObject.getAsJsonArray("data") ?: JsonArray()
            list.mapNotNull { e ->
                val m = e as? JsonObject
                val id = m?.str("id")?.removePrefix("models/") ?: return@mapNotNull null
                if (Regex("embed|whisper|tts|dall-e|moderation|transcribe|guard|rerank|image-|imagen|veo|lyria").containsMatchIn(id.lowercase())) null
                else Offer(id, m.str("display_name") ?: m.str("name") ?: id, if (link.provider.id == "openrouter") offered(m.get("pricing") as? JsonObject) else listed(link.provider.id, id))
            }.distinctBy { it.id }
        }
    } catch (e: SocketTimeoutException) { halt.check(); throw Trouble(Trouble.Kind.SLOW)
    } catch (e: IOException) { halt.check(); throw Trouble(Trouble.Kind.OFFLINE)
    } catch (e: IllegalStateException) { throw Trouble(Trouble.Kind.SERVER, "not a model list")
    } catch (e: com.google.gson.JsonParseException) { throw Trouble(Trouble.Kind.SERVER, "not a model list")
    } finally { c.disconnect() }
}

internal fun obj(vararg items: Pair<String, Any?>) = JsonObject().apply {
    for ((k, v) in items) when (v) {
        is JsonElement -> add(k, v)
        is Boolean -> addProperty(k, v)
        is Number -> addProperty(k, v)
        else -> addProperty(k, v?.toString())
    }
}
private fun parse(data: String) = runCatching { JsonParser.parseString(data) as? JsonObject }.getOrNull()
private fun JsonObject.str(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString
private fun JsonObject.int(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
private fun JsonObject.long(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() } ?: 0L
private fun JsonObject.double(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble }.getOrNull() }
private fun JsonObject.grow(key: String, more: String?) { if (!more.isNullOrEmpty()) addProperty(key, str(key).orEmpty() + more) }
