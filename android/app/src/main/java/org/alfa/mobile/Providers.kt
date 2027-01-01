package org.alfa.mobile

import java.net.InetAddress
import java.net.URI

internal enum class Protocol { OPENAI, ANTHROPIC }

/** usual: tried first in a new connection, when the provider's own list has it. */
internal class Provider(val id: String, val name: String, val protocol: Protocol, val base: String, val keys: String, val usual: List<String>) {
    val own get() = id == "own"
    fun say(l: Lang) = when (id) {
        "openrouter" -> l.of("سەدان مۆدێل بە یەک کلیل", "Hundreds of models with one key")
        "anthropic" -> l.of("مۆدێلەکانی Claude", "The Claude models")
        "openai" -> l.of("مۆدێلەکانی GPT", "The GPT models")
        "gemini" -> l.of("مۆدێلەکانی Gemini", "The Gemini models")
        "deepseek" -> l.of("بۆ کۆد و بیرکردنەوە، هەرزان", "Code and reasoning at low cost")
        "groq" -> l.of("وەڵامی زۆر خێرا", "Very fast answers")
        "mistral" -> l.of("مۆدێلەکانی Mistral", "The Mistral models")
        "xai" -> l.of("مۆدێلەکانی Grok", "The Grok models")
        else -> l.of("Ollama، LM Studio یان هەر سێرڤەرێکی گونجاو", "Ollama, LM Studio or any compatible server")
    }
}

/** Addresses as in the computer app's providers.js. */
internal val PROVIDERS = listOf(
    Provider("openrouter", "OpenRouter", Protocol.OPENAI, "https://openrouter.ai/api/v1", "https://openrouter.ai/keys", listOf("openrouter/auto")),
    Provider("anthropic", "Anthropic", Protocol.ANTHROPIC, "https://api.anthropic.com", "https://platform.claude.com/settings/keys", listOf("claude-opus-5-6")),
    Provider("openai", "OpenAI", Protocol.OPENAI, "https://api.openai.com/v1", "https://platform.openai.com/api-keys", listOf("gpt-5.6-terra", "gpt-5.6-luna", "gpt-6.2-sol")),
    Provider("gemini", "Google Gemini", Protocol.OPENAI, "https://generativelanguage.googleapis.com/v1beta/openai", "https://aistudio.google.com/apikey", listOf("gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.6-flash")),
    Provider("deepseek", "DeepSeek", Protocol.OPENAI, "https://api.deepseek.com/v1", "https://platform.deepseek.com/api_keys", listOf("deepseek-flash", "deepseek-chat")),
    Provider("groq", "Groq", Protocol.OPENAI, "https://api.groq.com/openai/v1", "https://console.groq.com/keys", listOf("openai/gpt-oss-120b", "llama-3.3-70b-versatile")),
    Provider("mistral", "Mistral", Protocol.OPENAI, "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys", listOf("mistral-large-latest")),
    Provider("xai", "xAI", Protocol.OPENAI, "https://api.x.ai/v1", "https://console.x.ai", listOf("grok-4.6", "grok-4.7")),
    Provider("own", "", Protocol.OPENAI, "", "", emptyList())
)
internal fun provider(id: String) = PROVIDERS.find { it.id == id }

/** A connection ready to use. toString leaves the key out, whatever prints it. */
internal class Link(val provider: Provider, val base: String, val key: String, val model: String, val price: Price? = null) {
    val host get() = URI(base).host.orEmpty()
    override fun toString() = "${provider.id} $host $model"
}

/**
 * The address a key and a chat may be sent to, or null. Plain http is allowed
 * only inside your own network, where a home server has no certificate.
 */
internal fun address(text: String): String? {
    val s = text.trim().trimEnd('/')
    val uri = runCatching { URI(if ("://" in s) s else "https://$s") }.getOrNull() ?: return null
    val host = uri.host ?: return null
    if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
    return when (uri.scheme?.lowercase()) {
        "https" -> uri.toString()
        "http" -> uri.toString().takeIf { nearby(host) }
        else -> null
    }
}

/** An address in this phone or its own network, written as numbers, or a .local name. */
internal fun nearby(host: String): Boolean {
    val h = host.trim('[', ']').lowercase()
    if (h == "localhost" || h.endsWith(".local")) return true
    if (!Regex("[0-9.]+|[0-9a-f:.]*:[0-9a-f:.]*").matches(h)) return false
    val ip = runCatching { InetAddress.getByName(h) }.getOrNull() ?: return false // numbers only, so no lookup
    return inside(ip)
}

/** Not an address of the public internet. */
internal fun inside(ip: InetAddress): Boolean {
    val b = ip.address.map { it.toInt() and 255 }
    return ip.isLoopbackAddress || ip.isSiteLocalAddress || ip.isLinkLocalAddress || ip.isAnyLocalAddress || ip.isMulticastAddress ||
        (b.size == 4 && ((b[0] == 100 && b[1] in 64..127) || b[0] == 0 || b[0] >= 240)) || (b.size == 16 && b[0] and 0xfe == 0xfc)
}

/** What each model accepts for thinking, as the computer app's thinking.js has it. */
internal fun effort(link: Link, level: Level): String? {
    val want = level.effort ?: return null
    val all = listOf("low", "medium", "high", "xhigh", "max")
    val offered = offered(link)
    val at = all.indexOf(want)
    return offered.minWithOrNull(compareBy({ kotlin.math.abs(all.indexOf(it) - at) }, { all.indexOf(it) }))
}

private fun offered(link: Link): List<String> {
    val all = listOf("low", "medium", "high", "xhigh", "max")
    val m = link.model.lowercase()
    fun claude(id: String): List<String> {
        val v = Regex("claude-(opus|sonnet|haiku|fable|mythos)-(\\d+)(?:[-.](\\d{1,2})(?!\\d))?").find(id) ?: return emptyList()
        val n = v.groupValues[2].toInt() * 100 + (v.groupValues[3].toIntOrNull() ?: 0)
        return if (n >= 407) all else if (n == 406) all - "xhigh" else if (n == 405 && v.groupValues[1] == "opus") all.take(3) else emptyList()
    }
    fun gpt(id: String): List<String> {
        if (Regex("^o1-(mini|preview)").containsMatchIn(id) || "-chat" in id) return emptyList()
        if (Regex("^o\\d").containsMatchIn(id)) return all.take(3)
        val v = Regex("^gpt-(\\d+)(?:\\.(\\d+))?").find(id) ?: return emptyList()
        val n = v.groupValues[1].toInt() * 100 + (v.groupValues[2].toIntOrNull() ?: 0)
        return if (n < 500) emptyList() else if (n < 502) all.take(3) else all.take(4)
    }
    return when {
        link.provider.protocol == Protocol.ANTHROPIC -> claude(m)
        link.provider.id == "openrouter" -> when {
            m.startsWith("anthropic/") -> claude(m).ifEmpty { if (Regex("claude-(2|3-|3\\.5)").containsMatchIn(m)) emptyList() else all.take(3) }
            m.startsWith("openai/") -> gpt(m.drop(7))
            Regex("^(meta-llama/|mistralai/|google/gemma|cohere/|openrouter/)").containsMatchIn(m) -> emptyList()
            else -> all.take(3)
        }
        link.provider.id == "openai" -> gpt(m)
        link.provider.id == "gemini" -> if (Regex("gemini-([3-9]|2\\.5)").containsMatchIn(m)) all.take(3) else emptyList()
        link.provider.id == "groq" && "gpt-oss" in m -> all.take(3)
        else -> emptyList()
    }
}
