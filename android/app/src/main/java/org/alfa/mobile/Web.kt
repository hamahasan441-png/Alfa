package org.alfa.mobile

import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Public pages as text. Off until the person switches it on. */
internal class PublicWeb(private val halt: Halt, private val lookup: (String) -> Array<InetAddress> = InetAddress::getAllByName) : Web {
    override fun search(query: String): String {
        require(query.isNotBlank() && query.length <= 300)
        val html = fetch("https://lite.duckduckgo.com/lite/?q=" + URLEncoder.encode(query, "UTF-8"))
        val found = results(html)
        if (found.isEmpty()) throw IOException("the search page gave no results; it may be refusing automatic searches")
        return found.joinToString("\n") { (title, url) -> "- $title\n  $url" }
    }

    override fun page(url: String): String = readable(fetch(url)).take(PAGE).ifBlank { throw IOException("the page has no readable text") }

    /** Follows redirects itself, so every new address passes the same checks. */
    private fun fetch(first: String): String {
        var at = first
        repeat(5) {
            halt.check()
            val uri = runCatching { URI(at) }.getOrNull()
            val host = uri?.host ?: throw IOException("not a web address")
            if (uri.scheme != "https" || uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443)) throw IOException("only https pages can be opened")
            if (lookup(host).any(::inside)) throw IOException("that address is not on the public internet")
            val c = URL(at).openConnection() as HttpURLConnection
            var page: String? = null
            val next = halt.closing({ c.disconnect() }) {
                try {
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15_000
                    c.readTimeout = 20_000
                    c.setRequestProperty("user-agent", "Mozilla/5.0 (Linux; Android) Alfa")
                    c.setRequestProperty("accept", "text/html,text/plain;q=0.9,application/json;q=0.8")
                    when (val code = c.responseCode) {
                        200 -> {
                            val type = c.contentType.orEmpty().lowercase()
                            if (!type.startsWith("text/") && "json" !in type && "xml" !in type) throw IOException("the address holds ${type.substringBefore(';')}, not text")
                            val out = java.io.ByteArrayOutputStream()
                            c.inputStream.use { input ->
                                val buffer = ByteArray(8192)
                                while (out.size() < BYTES) { halt.check(); val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
                            }
                            page = out.toByteArray().decodeToString()
                            at
                        }
                        301, 302, 303, 307, 308 -> c.getHeaderField("location") ?: throw IOException("HTTP $code")
                        else -> throw IOException("HTTP $code")
                    }
                } finally { c.disconnect() }
            }
            page?.let { return it }
            at = URI(at).resolve(next).toString()
        }
        throw IOException("too many redirects")
    }

    companion object { private const val PAGE = 14_000; private const val BYTES = 1_500_000 }
}

internal fun results(html: String): List<Pair<String, String>> =
    Regex("<a[^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { m ->
        val tag = m.value.substringBefore('>')
        if ("result-link" !in tag && "nofollow" !in tag) return@mapNotNull null
        val href = Regex("href=[\"']([^\"']+)").find(tag)?.groupValues?.get(1)?.let(::entities) ?: return@mapNotNull null
        val url = Regex("[?&]uddg=([^&]+)").find(href)?.let { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") } ?: href
        if (!url.startsWith("http") || "duckduckgo.com" in url) null else readable(m.groupValues[1]).take(140) to url
    }.distinctBy { it.second }.take(8).toList()

/** The words of a page, without its scripts, styles and menus. */
internal fun readable(html: String): String = entities(
    html.replace(Regex("<(script|style|noscript|svg|nav|footer|head)\\b[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<!--[\\s\\S]*?-->"), " ")
        .replace(Regex("<(br|/p|/div|/li|/h[1-6]|/tr)\\b[^>]*>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), " ")
).lineSequence().map { it.replace(Regex("[ \\t\\u00a0]+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")

private fun entities(s: String) = Regex("&(#x?[0-9a-fA-F]+|[a-z]+);").replace(s) { m ->
    val e = m.groupValues[1]
    when (e) {
        "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
        else -> if (e[0] != '#') m.value else runCatching {
            String(Character.toChars(if (e[1] == 'x' || e[1] == 'X') e.drop(2).toInt(16) else e.drop(1).toInt()))
        }.getOrDefault(m.value)
    }
}
