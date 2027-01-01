package org.alfa.mobile

import com.google.gson.JsonObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

/** Dollars for a million tokens. read: from the provider's cache. write: into it. */
internal data class Rate(val input: Double, val output: Double, val read: Double = input, val write: Double = input) {
    val free get() = input == 0.0 && output == 0.0
}

/** over: a prompt longer than this makes the whole request cost the rate of long. */
internal data class Price(val rate: Rate, val over: Long = 0, val long: Rate? = null, val own: Boolean = false) {
    fun of(u: Used): Double {
        val r = if (long != null && u.input > over) long else rate
        return ((u.input - u.read - u.written).coerceAtLeast(0) * r.input + u.read * r.read + u.written * r.write + u.output * r.output) / 1_000_000
    }
}

/** When the prices below were read on the providers' own pages. */
internal const val PRICED = "2027-01-01"

/** Where a price can be checked. */
internal fun pricePage(p: Provider) = when (p.id) {
    "anthropic" -> "https://platform.claude.com/docs/en/about-claude/pricing"
    "openai" -> "https://developers.openai.com/api/docs/pricing"
    "gemini" -> "https://ai.google.dev/gemini-api/docs/pricing"
    "deepseek" -> "https://api-docs.deepseek.com/quick_start/pricing"
    "groq" -> "https://console.groq.com/docs/models"
    "mistral" -> "https://docs.mistral.ai/inference/pricing"
    "xai" -> "https://docs.x.ai/docs/models"
    "openrouter" -> "https://openrouter.ai/models"
    else -> null
}

/**
 * Provider, model, input, output, cached input, writing to the cache; then, where there is one, the
 * length of prompt above which the other four apply. A model that its provider's page does not
 * name with a price is not here, and then the app says that it does not know.
 */
private const val LIST = """
anthropic claude-fable-5-2 8 40 0.2 10
anthropic claude-fable-5-1 10 50 0.25 12.5
anthropic claude-opus-5-6 4 20 0.2 5
anthropic claude-opus-5-5 4 20 0.2 5
anthropic claude-opus-5 5 25 0.5 6.25
anthropic claude-opus-4-8 5 25 0.5 6.25
anthropic claude-sonnet-5-6 2 10 0.1 2.5
anthropic claude-sonnet-5-5 2 10 0.1 2.5
anthropic claude-sonnet-4-6 3 15 0.3 3.75
anthropic claude-haiku-5-5 0.1 0.5 0.01 0.125 100000 0.5 2.5 0.05 0.625
anthropic claude-haiku-4-5 1 5 0.1 1.25
openai gpt-6.3-astra 8 40 0.4 10 272000 16 60 0.8 20
openai gpt-6.2-sol 2 10 0.1 2.5 272000 4 15 0.2 5
openai gpt-6.1-terra 1 5 0.05 1.25 272000 2 7.5 0.1 2.5
openai gpt-6-luna 0.1 0.5 0.01 0.125 272000 0.2 0.75 0.02 0.25
openai gpt-6.2-astra 8 40 0.4 10 272000 16 60 0.8 20
openai gpt-6-astra 10 50 1 12.5 272000 20 75 2 25
openai gpt-6.1-sol 2 10 0.1 2.5 272000 4 15 0.2 5
openai gpt-6-sol 2 10 0.2 2.5 272000 4 15 0.4 5
openai gpt-5.6-sol 5 30 0.5 6.25 272000 10 45 1 12.5
openai gpt-5.6-terra 2 12 0.2 2.5 272000 4 18 0.4 5
openai gpt-5.6-luna 0.2 1.2 0.02 0.25 272000 0.4 1.8 0.04 0.5
openai gpt-5.5 5 30 0.5 5 272000 10 45 1 10
openai gpt-5.4 2.5 15 0.25 2.5 272000 5 22.5 0.5 5
openai gpt-5.4-mini 0.75 4.5 0.075 0.75
openai gpt-5.4-nano 0.2 1.25 0.02 0.2
openai gpt-5.2 1.75 14 0.175 1.75
openai gpt-5.1 1.25 10 0.125 1.25
openai gpt-4.1 2 8 0.5 2
openai gpt-4.1-mini 0.4 1.6 0.1 0.4
openai gpt-4o 2.5 10 1.25 2.5
openai gpt-4o-mini 0.15 0.6 0.075 0.15
gemini gemini-4-carbon 4 20 0.2 4
gemini gemini-4-neon 3 15 0.15 3
gemini gemini-helium 1.5 7.5 0.075 1.5
gemini gemini-4-hydrogen 1.5 7.5 0.075 1.5
gemini gemini-3.8-flash 1.5 7.5 0.15 1.5
gemini gemini-3.6-flash 1.5 7.5 0.15 1.5
gemini gemini-3.5-flash-lite 0.3 2.5 0.03 0.3
gemini gemini-3.1-pro-preview 2 12 0.2 2 200000 4 18 0.4 4
gemini gemini-3.1-flash-lite 0.25 1.5 0.025 0.25
gemini gemini-3-flash-preview 0.5 3 0.05 0.5
gemini gemini-2.5-flash-lite 0.1 0.4 0.01 0.1
deepseek deepseek-flash 0.3 1.2 0.006 0.3
deepseek deepseek-v4-flash 0.3 1.2 0.006 0.3
deepseek deepseek-v4-pro 1.32 3.96 0.044 1.32
groq openai/gpt-oss-120b 0.33 0.71 0.33 0.33
groq openai/gpt-oss-20b 0.17 0.36 0.17 0.17
xai grok-4.7 2 6 0.5 2 199999 4 12 1 4
xai grok-4.6 2 6 0.5 2 199999 4 12 1 4
xai grok-4.5 2 6 0.3 2 199999 4 12 0.6 4
xai grok-4.3 1.25 2.5 0.2 1.25 199999 2.5 5 0.4 2.5
"""

private val LISTED: Map<String, Price> = LIST.trim().lines().associate { line ->
    val w = line.split(' ')
    fun rate(at: Int) = Rate(w[at].toDouble(), w[at + 1].toDouble(), w[at + 2].toDouble(), w[at + 3].toDouble())
    "${w[0]}|${w[1]}" to Price(rate(2), w.getOrNull(6)?.toLong() ?: 0, if (w.size > 7) rate(7) else null)
}

/** The price a provider's page names for a model, or null. A date at the end of the name is the same model. */
internal fun listed(provider: String, model: String, now: Instant = Instant.now()): Price? {
    val name = model.removePrefix("models/").replace(Regex("-(\\d{8}|\\d{4}-\\d{2}-\\d{2}|latest)$"), "")
    val price = LISTED["$provider|$name"] ?: return null
    if (provider != "deepseek") return price
    // DeepSeek takes half outside its busy hours: 01 to 04 and 06 to 10 UTC on weekdays.
    val t = now.atZone(ZoneOffset.UTC)
    val busy = t.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) && (t.hour in 1..3 || t.hour in 6..9)
    return if (busy) price else price.rate.let { price.copy(rate = Rate(it.input / 2, it.output / 2, it.read / 2, it.write / 2)) }
}

/** The price in OpenRouter's list of models, in dollars for one token there. */
internal fun offered(o: JsonObject?): Price? {
    fun d(o: JsonObject, key: String) = o[key]?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull()?.times(1_000_000)
    fun rate(o: JsonObject): Rate? { val i = d(o, "prompt") ?: return null; val out = d(o, "completion") ?: return null; return if (i < 0 || out < 0) null else Rate(i, out, d(o, "input_cache_read") ?: i, d(o, "input_cache_write") ?: i) }
    val rate = rate(o ?: return null) ?: return null
    val more = (o["overrides"] as? com.google.gson.JsonArray)?.firstOrNull() as? JsonObject
    return Price(rate, more?.get("min_prompt_tokens")?.asLong ?: 0, more?.let(::rate))
}

/** What the person wrote for a model: two numbers. */
internal fun ownPrice(text: String): Price? {
    val w = text.split(' ').map { it.toDoubleOrNull()?.takeIf { d -> d in 0.0..10_000.0 } ?: return null }
    return if (w.size == 2) Price(Rate(w[0], w[1]), own = true) else null
}

/** Latin digits and a point, whichever keyboard the number was typed on. */
internal fun plainNumber(text: String) = text.trim().map {
    when (it) { in '٠'..'٩' -> '0' + (it - '٠'); in '۰'..'۹' -> '0' + (it - '۰'); '٫', ',' -> '.'; else -> it }
}.joinToString("")

/** Small amounts need more digits: most answers cost less than a cent. */
internal fun Lang.money(dollars: Double): String {
    val text = "%.${if (dollars == 0.0 || dollars >= 1) 2 else if (dollars >= 0.01) 3 else 4}f".format(Locale.ROOT, dollars).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }
    return if (dollars > 0 && text.toDouble() == 0.0) of("کەمتر لە " + num("0.0001") + " دۆلار", "under $0.0001") else of(num(text) + " دۆلار", "$$text")
}
/** What was used, as a price where that is known; a plus sign says that a part of it is not. */
internal fun Used.price(l: Lang): String? = cost?.let { l.money(it) + if (part) "+" else "" }
internal fun Price.say(l: Lang) = if (rate.free) l.of("بێ بەرامبەر", "Free") else l.of("${l.money(rate.input)} ناردن، ${l.money(rate.output)} وەڵام", "${l.money(rate.input)} in, ${l.money(rate.output)} out")
