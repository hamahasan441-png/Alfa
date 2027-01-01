package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.util.Base64

/** How much a provider puts into one picture, and so what it costs. */
internal enum class Fine {
    QUICK, NORMAL, BEST;
    fun title(l: Lang) = when (this) { QUICK -> l.of("خێرا", "Quick"); NORMAL -> l.of("ئاسایی", "Normal"); BEST -> l.of("وردترین", "Finest") }
}

/** A picture to be made. from: pictures to change or to take after. only: nothing outside this part may change. size: of the first picture. */
internal class Wish(val prompt: String, val shape: String, val clear: Boolean, val from: List<ByteArray>, val only: Area? = null, val size: Pair<Int, Int>? = null) {
    /** What the provider reads. */
    val words get() = prompt + if (only == null) "" else "\n\nChange only what lies between $only percent of the picture (left, top, right, bottom). Keep everything else, the framing and the proportions exactly as they are."
}
/** One way to have it made. price: dollars for one picture, or null when nobody says. sent: what is asked of the provider. */
internal class Bid(val fine: Fine, val price: Double?, val sent: Map<String, String>)

/** What the person is asked before anything is sent or paid. They may pick another of the bids. */
internal class Quote(val title: String, val host: String, val model: String, val wish: Wish, val bids: List<Bid>, val from: List<String>) {
    @Volatile var fine: Fine = bids.firstOrNull { it.fine == Fine.NORMAL }?.fine ?: bids.first().fine
    val price get() = bids.find { it.fine == fine }?.price
}
internal class Painted(val pictures: List<ByteArray>, val used: Used, val say: String = "")

/** Providers whose own pages describe a way to make pictures, with the model that is taken unless the person picks another. */
internal val PAINTERS = linkedMapOf("openrouter" to "google/gemini-nano-banana-3", "openai" to "gpt-image-2.6-sunburst", "gemini" to "gemini-nano-banana-3", "xai" to "grok-imagine-image-2.0")
private val OPENAI = listOf("gpt-image-2.6-sunburst", "gpt-image-2.6-flare", "gpt-image-2.5-sunburst", "gpt-image-2.5-flare", "gpt-image-2")
/** Dollars for a million tokens: words in, words out, pictures out; then the tokens of a picture at 1K, 2K and 4K. */
private class Sheet(val input: Double, val output: Double, val picture: Double, vararg val tokens: Int)
private val GEMINI = linkedMapOf(
    "gemini-nano-banana-3" to Sheet(1.5, 7.5, 30.0, 1120, 1680, 3780), "gemini-3-pro-image" to Sheet(2.0, 12.0, 120.0, 1120, 1120, 2000), "gemini-nano-banana-2.1" to Sheet(1.5, 7.5, 30.0, 1120, 1680, 3780),
    "gemini-3.1-flash-image" to Sheet(0.5, 3.0, 60.0, 1120, 1680, 2520), "gemini-3.1-flash-lite-image" to Sheet(0.25, 1.5, 30.0, 1120)
)

/** Makes pictures at a provider, with the person's own key. Read on the providers' pages on [PRICED]. */
internal open class Painter(private val link: Link) {
    val title get() = link.provider.name
    val host get() = link.host
    val model get() = link.model
    private val id get() = link.provider.id
    private val short get() = link.model.substringAfterLast('/')

    // ---- what it would cost -----------------------------------------------------

    /** Tokens of one picture of OpenAI: quick, normal, finest; square or not. */
    private fun tokens(model: String, quality: String, square: Boolean): Int? = when {
        "gpt-image-2.6" in model -> when (quality) { "low" -> if (square) 824 else 664; "medium" -> if (square) 1449 else 1132; "high" -> if (square) 1756 else 1372; else -> null }
        "gpt-image-2.5" in model -> when (quality) { "low" -> if (square) 196 else 158; "medium" -> if (square) 439 else 343; "high" -> if (square) 1756 else 1372; else -> null }
        "gpt-image-2" in model -> when (quality) { "low" -> if (square) 196 else 158; "medium" -> if (square) 1756 else 1372; "high" -> if (square) 7024 else 5488; else -> null }
        else -> null
    }
    private fun square(wish: Wish) = wish.shape.let { s -> if (s.isEmpty()) wish.size?.let { (w, h) -> w.toDouble() / h in 0.9..1.1 } ?: true else s == "1:1" }
    private val qualities = listOf(Fine.QUICK to "low", Fine.NORMAL to "medium", Fine.BEST to "high")

    /** The ways this model offers, each with its price where the provider names one. */
    fun bids(wish: Wish, halt: Halt): List<Bid> {
        shape(wish)
        return when (id) {
            "openai" -> qualities.map { (f, q) -> Bid(f, tokens(short, q, square(wish))?.let { it * 30 / 1e6 }, mapOf("quality" to q)) }
            "gemini" -> {
                val sheet = GEMINI[short]
                if (wish.clear && short != "gemini-nano-banana-3") throw Refuse("$short cannot leave the background see-through. Have it made on one plain colour, and take that away with the step clear of edit_picture. Nothing was done.")
                listOf(Fine.QUICK to "1K", Fine.NORMAL to "2K", Fine.BEST to "4K").filterIndexed { i, _ -> i == 0 || sheet == null || sheet.tokens.size > i }.mapIndexed { i, (f, size) -> Bid(f, sheet?.let { it.tokens[i] * it.picture / 1e6 }, mapOf("image_size" to size)) }
            }
            "xai" -> {
                if (wish.clear) throw Refuse("$short cannot leave the background see-through. Have it made on one plain colour, and take that away with the step clear of edit_picture. Nothing was done.")
                if (wish.from.size > 5) throw Refuse("$short takes at most 5 pictures. Nothing was done.")
                // The list of models says what each size costs; without it the price is unknown, and then that is what the person is told.
                val tiers = runCatching { (ask("/image-generation-models", null, halt).list("models").find { it.word("id") == link.model || link.model in it.list2("aliases") })?.list("pricing") }.getOrNull().orEmpty()
                halt.check()
                listOf(Fine.NORMAL to "1k", Fine.BEST to "2k").map { (f, size) -> Bid(f, tiers.find { it.word("resolution") == size && it.word("quality") in setOf("medium", "") }?.number("price_per_image")?.let { it.toDouble() / 1e10 }, mapOf("resolution" to size)) }
            }
            else -> open(wish, halt)
        }
    }

    /** OpenRouter describes every model: what it accepts, and how each place that runs it is paid. */
    private fun open(wish: Wish, halt: Halt): List<Bid> {
        val ends = ask("/images/models/${link.model}/endpoints", null, halt).list("endpoints")
        if (ends.isEmpty()) throw Refuse("Nobody offers ${link.model} at the moment. Nothing was done.")
        fun values(key: String) = ends.map { e -> ((e.get("supported_parameters") as? JsonObject)?.get(key) as? JsonObject)?.list2("values").orEmpty() }.reduce { a, b -> if (a.isEmpty()) b else if (b.isEmpty()) a else a.filter { it in b } }
        val refs = ends.maxOf { e -> ((e.get("supported_parameters") as? JsonObject)?.get("input_references") as? JsonObject)?.number("max")?.toInt() ?: 0 }
        if (wish.from.size > refs) throw Refuse("${link.model} takes ${if (refs == 0) "no pictures, only words" else "at most $refs pictures"}. Nothing was done.")
        if (wish.clear && "transparent" !in values("background")) throw Refuse("${link.model} cannot leave the background see-through. Have it made on one plain colour, and take that away with the step clear of edit_picture. Nothing was done.")
        val quality = values("quality"); val size = values("resolution")
        val ways = qualities.filter { it.second in quality }.map { (f, q) -> f to mapOf("quality" to q) }.ifEmpty { listOf(Fine.QUICK to "1K", Fine.NORMAL to "2K", Fine.BEST to "4K").filter { it.second in size }.map { (f, s) -> f to mapOf("resolution" to s) } }.ifEmpty { listOf(Fine.NORMAL to emptyMap()) }
        return ways.map { (f, sent) ->
            // The dearest of the places that may run it, so that the person is not told too little.
            val prices = ends.map { e -> cost(e.list("pricing").filter { it.word("billable") == "output_image" }, sent, wish)?.plus(e.list("pricing").find { it.word("billable") == "input_image" && it.word("unit") == "image" }?.number("cost_usd")?.times(wish.from.size) ?: 0f) }
            Bid(f, if (prices.any { it == null }) null else prices.maxOf { it!!.toDouble() }, sent)
        }
    }
    private fun cost(lines: List<JsonObject>, sent: Map<String, String>, wish: Wish): Float? {
        val way = (sent["quality"] ?: sent["resolution"]).orEmpty().lowercase()
        // Some are priced by size, some by care, some by both: where the name does not tell, the dearest counts.
        val fits = lines.filter { it.word("variant").let { v -> v.isEmpty() || way.isEmpty() || way in v.split('_') } }.ifEmpty { lines }
        return fits.mapNotNull { p ->
            val each = p.number("cost_usd") ?: return null
            when (p.word("unit")) {
                "image" -> each
                "megapixel" -> each * when (sent["resolution"]) { "2K" -> 4.2f; "4K" -> 16.8f; else -> 1.05f }
                "token" -> (tokens(short, sent["quality"].orEmpty(), square(wish)) ?: GEMINI[short]?.tokens?.let { it.getOrNull(listOf("1K", "2K", "4K").indexOf(sent["resolution"]).coerceAtLeast(0)) })?.let { it * each } ?: return null
                else -> return null
            }
        }.maxOrNull()
    }

    // ---- making it -----------------------------------------------------------------

    private fun shape(wish: Wish): String {
        if (wish.shape.isEmpty() || wish.shape in SHAPES) return wish.shape
        throw Refuse("shape is one of ${SHAPES.keys.joinToString()}. Nothing was done.")
    }
    /** Pixels for a provider that wants them: as the picture that is changed, in steps of 16. */
    private fun pixels(wish: Wish): String {
        SHAPES[wish.shape]?.let { return it }
        val (w, h) = wish.size ?: return "1024x1024"
        val r = (w.toDouble() / h).coerceIn(1 / 3.0, 3.0)
        val by = kotlin.math.sqrt(1_500_000 / r)
        fun step(x: Double) = (kotlin.math.round(x / 16) * 16).toInt()
        return "${step(by * r)}x${step(by)}"
    }
    private fun data(picture: ByteArray) = "data:" + (if (isPng(picture)) "image/png" else "image/jpeg") + ";base64," + Base64.getEncoder().encodeToString(picture)

    fun paint(wish: Wish, fine: Fine, halt: Halt): Painted {
        val bid = bids(wish, halt).let { all -> all.find { it.fine == fine } ?: all.first() }
        val body = obj("model" to link.model, "prompt" to wish.words)
        bid.sent.forEach { (k, v) -> body.addProperty(k, v) }
        val o = when (id) {
            "openai" -> {
                body.addProperty("size", pixels(wish))
                body.addProperty("output_format", if (wish.clear) "png" else "jpeg")
                if (wish.clear) body.addProperty("background", "transparent")
                if (wish.from.isNotEmpty()) body.add("images", JsonArray().apply { wish.from.forEach { add(obj("image_url" to data(it))) } })
                ask(if (wish.from.isEmpty()) "/images/generations" else "/images/edits", body, halt)
            }
            "gemini" -> ask("/interactions", obj("model" to link.model, "store" to false, "input" to JsonArray().apply {
                add(obj("type" to "text", "text" to wish.words))
                wish.from.forEach { add(obj("type" to "image", "mime_type" to if (isPng(it)) "image/png" else "image/jpeg", "data" to Base64.getEncoder().encodeToString(it))) }
            }, "response_format" to obj("type" to "image", "mime_type" to if (wish.clear) "image/png" else "image/jpeg").apply {
                bid.sent.forEach { (k, v) -> addProperty(k, v) }
                if (wish.shape.isNotEmpty()) addProperty("aspect_ratio", wish.shape)
                if (wish.clear) addProperty("background", "transparent")
            }), halt)
            "xai" -> {
                body.addProperty("response_format", "b64_json")
                // One picture that is changed keeps its own shape.
                if (wish.shape.isNotEmpty() && wish.from.size != 1) body.addProperty("aspect_ratio", wish.shape)
                if (wish.from.size == 1) body.add("image", obj("url" to data(wish.from[0]), "type" to "image_url"))
                else if (wish.from.size > 1) body.add("images", JsonArray().apply { wish.from.forEach { add(obj("url" to data(it), "type" to "image_url")) } })
                ask(if (wish.from.isEmpty()) "/images/generations" else "/images/edits", body, halt)
            }
            else -> {
                if (wish.shape.isNotEmpty()) body.addProperty("aspect_ratio", wish.shape)
                else if (wish.size != null && "gpt-image" in link.model) body.addProperty("size", pixels(wish))
                if (wish.clear) { body.addProperty("background", "transparent"); body.addProperty("output_format", "png") }
                if (wish.from.isNotEmpty()) body.add("input_references", JsonArray().apply { wish.from.forEach { add(obj("type" to "image_url", "image_url" to obj("url" to data(it)))) } })
                ask("/images", body, halt)
            }
        }
        val usage = o.get("usage") as? JsonObject
        fun n(from: JsonObject?, key: String) = from?.number(key)?.toLong() ?: 0L
        if (id == "gemini") {
            val parts = o.list("steps").filter { it.word("type") == "model_output" }.flatMap { it.list("content") }
            val say = parts.filter { it.word("type") == "text" }.joinToString(" ") { it.word("text") }
            val pictures = parts.filter { it.word("type") == "image" }.mapNotNull { bytes(it.word("data")) }
            if (pictures.isEmpty()) throw Trouble(Trouble.Kind.REFUSED, say.ifBlank { "No picture came back." }.take(300))
            val drawn = usage?.list("output_tokens_by_modality")?.filter { it.word("modality") == "image" }?.sumOf { n(it, "tokens") } ?: 0
            val out = n(usage, "total_output_tokens") + n(usage, "total_thought_tokens"); val sent = n(usage, "total_input_tokens")
            val sheet = GEMINI[short]
            // Only what was counted: when nothing says how much of it was the picture, the price named before stands.
            val cost = if (sheet == null) null else if (drawn > 0) (sent * sheet.input + (out - drawn).coerceAtLeast(0) * sheet.output + drawn * sheet.picture) / 1e6 else bid.price
            return Painted(pictures, Used(sent, out, cost = cost), say)
        }
        val pictures = o.list("data").mapNotNull { bytes(it.word("b64_json")) }
        if (pictures.isEmpty()) throw Trouble(Trouble.Kind.REFUSED, "No picture came back.")
        val used = when (id) {
            "openai" -> {
                val seen = n(usage?.get("input_tokens_details") as? JsonObject, "image_tokens"); val sent = n(usage, "input_tokens"); val out = n(usage, "output_tokens")
                Used(sent, out, cost = if (link.model !in OPENAI) null else if (out > 0) ((sent - seen) * 5 + seen * 8 + out * 30) / 1e6 else bid.price)
            }
            // A cent has a hundred million ticks.
            "xai" -> Used(n(usage, "input_tokens"), n(usage, "output_tokens"), cost = usage?.get("cost_in_usd_ticks")?.takeIf { it.isJsonPrimitive }?.asLong?.let { it / 1e10 } ?: bid.price)
            else -> Used(n(usage, "prompt_tokens"), n(usage, "completion_tokens"), cost = usage?.get("cost")?.takeIf { it.isJsonPrimitive }?.asDouble ?: bid.price)
        }
        return Painted(pictures, used, o.list("data").firstOrNull()?.word("revised_prompt").orEmpty().let { if (it.isEmpty() || it == wish.prompt) "" else "It was understood as: $it" })
    }
    private fun bytes(text: String) = if (text.isEmpty()) null else runCatching { Base64.getMimeDecoder().decode(text) }.getOrNull()

    /** What was sent may already be paid for, so only a plain refusal to begin is tried again. */
    protected open fun ask(path: String, body: JsonObject?, halt: Halt): JsonObject {
        val to = if (id == "gemini") Link(link.provider, link.base.removeSuffix("/openai"), link.key, link.model) else link
        var tries = 0
        while (true) {
            val c = connect(to, path, if (id == "gemini") "x-goog-api-key" else "")
            try {
                return halt.closing({ c.disconnect() }) { one(c, body) }
            } catch (e: Rejected) {
                halt.check()
                val t = e.trouble()
                // A picture that the provider's rules do not allow is the model's business to explain, not a broken key.
                if (Regex("moderation|safety|policy|content_filter", RegexOption.IGNORE_CASE).containsMatchIn(e.say) && e.code in setOf(400, 403, 422)) throw Trouble(Trouble.Kind.REFUSED, e.say)
                if (t.kind != Trouble.Kind.BUSY || ++tries > 2) throw t
                halt.sleep(e.wait ?: (2000L shl tries))
            } catch (e: IOException) {
                halt.check()
                throw Trouble(if (e is SocketTimeoutException) Trouble.Kind.SLOW else Trouble.Kind.OFFLINE, if (body == null) "" else "The connection ended before the picture came. It may have been paid for all the same; do not simply try again, tell the person.")
            } catch (e: RuntimeException) {
                halt.check()
                if (e is IllegalStateException || e is com.google.gson.JsonParseException) throw Trouble(Trouble.Kind.SERVER, "The answer could not be read.")
                throw e
            } finally { c.disconnect() }
        }
    }
    private fun one(c: HttpURLConnection, body: JsonObject?): JsonObject {
        c.readTimeout = if (body == null) 30_000 else 300_000
        if (id == "gemini") c.setRequestProperty("Api-Revision", "2026-05-20")
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            val bytes = body.toString().toByteArray()
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
        }
        if (c.responseCode !in 200..299) throw rejected(c)
        return c.inputStream.use { JsonParser.parseString(it.readNBytesCompat(48_000_000).decodeToString()).asJsonObject }.let { o -> (o.get("data") as? JsonObject)?.takeIf { it.has("endpoints") } ?: o }
    }

    /** What this provider can be asked to make pictures with. */
    fun models(halt: Halt): List<Offer> = when (id) {
        "openai" -> OPENAI.map { Offer(it, it) }
        "gemini" -> GEMINI.keys.map { Offer(it, it) }
        "xai" -> ask("/image-generation-models", null, halt).list("models").map { Offer(it.word("id"), it.word("id")) }
        else -> ask("/images/models", null, halt).list("data").filter { m -> !m.word("id").let { it.endsWith(":batch") || "vector" in it } }.map { Offer(it.word("id"), it.word("name").ifEmpty { it.word("id") }) }
    }.filter { it.id.isNotEmpty() }

    companion object {
        /** And what each is in pixels for OpenAI. */
        val SHAPES = linkedMapOf("1:1" to "1024x1024", "3:2" to "1536x1024", "2:3" to "1024x1536", "4:3" to "1344x1008", "3:4" to "1008x1344", "16:9" to "1536x864", "9:16" to "864x1536")
    }
}

private fun JsonObject.list(key: String): List<JsonObject> = (get(key) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
private fun JsonObject.list2(key: String): List<String> = (get(key) as? JsonArray)?.mapNotNull { e: JsonElement -> e.takeIf { it.isJsonPrimitive }?.asString }.orEmpty()
