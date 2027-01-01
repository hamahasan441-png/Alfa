package dev.alfa.prime.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** A message that breaks the rules. [code] is safe to log: it never holds content. */
class BadMessage(val code: String) : Exception(code)

/**
 * JSON for messages that cross a trust boundary. Stricter than the platform's
 * parsers: a key given twice, a lone surrogate, bad UTF-8, a number that
 * JavaScript cannot hold or nesting past [maxDepth] is an error, not a guess.
 * Values: Map (in order), List, String, Long, Double, Boolean, null.
 */
object Json {
    private const val MAX_SAFE = 9007199254740991L

    fun parse(bytes: ByteArray, maxDepth: Int = 16): Any? = parse(utf8(bytes), maxDepth)
    fun parse(text: String, maxDepth: Int = 16): Any? = Reader(text, maxDepth).run { val v = value(1); space(); if (at < text.length) bad("TRAILING_DATA"); v }

    /** Real UTF-8 only. String(bytes) would replace what is wrong and go on. */
    fun utf8(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) { throw BadMessage("BAD_UTF8") }

    private class Reader(val s: String, val maxDepth: Int) {
        var at = 0
        fun bad(code: String = "BAD_JSON"): Nothing = throw BadMessage(code)
        fun space() { while (at < s.length && s[at] in " \t\r\n") at++ }
        fun next(c: Char) { space(); if (at >= s.length || s[at] != c) bad(); at++ }
        fun peek(): Char { space(); if (at >= s.length) bad(); return s[at] }

        fun value(depth: Int): Any? {
            val c = peek()
            if ((c == '{' || c == '[') && depth > maxDepth) bad("TOO_DEEP")
            return when (c) {
                '{' -> obj(depth)
                '[' -> { at++; val out = ArrayList<Any?>(); if (peek() == ']') { at++; return out }; while (true) { out += value(depth + 1); if (peek() == ',') at++ else { next(']'); return out } }; @Suppress("UNREACHABLE_CODE") out }
                '"' -> string()
                't' -> word("true", true); 'f' -> word("false", false); 'n' -> word("null", null)
                else -> if (c == '-' || c in '0'..'9') number() else bad()
            }
        }
        private fun obj(depth: Int): Map<String, Any?> {
            at++
            val out = LinkedHashMap<String, Any?>()
            if (peek() == '}') { at++; return out }
            while (true) {
                if (peek() != '"') bad()
                val k = string()
                next(':')
                val v = value(depth + 1)
                if (k in out) bad("DUPLICATE_KEY")
                out[k] = v
                if (peek() == ',') at++ else { next('}'); return out }
            }
        }
        private fun word(w: String, v: Any?): Any? { if (!s.startsWith(w, at)) bad(); at += w.length; return v }
        private fun number(): Any {
            val m = NUMBER.matchAt(s, at) ?: bad()
            at = m.range.last + 1
            if (m.value.none { it in ".eE" }) { val n = m.value.toLongOrNull() ?: bad("NUMBER_RANGE"); if (n > MAX_SAFE || n < -MAX_SAFE) bad("NUMBER_RANGE"); return n }
            return m.value.toDouble().also { if (it.isInfinite()) bad("NUMBER_RANGE") }
        }
        fun string(): String {
            at++
            val b = StringBuilder()
            while (true) {
                if (at >= s.length) bad()
                when (val c = s[at++]) {
                    '"' -> break
                    '\\' -> { if (at >= s.length) bad(); when (val e = s[at++]) {
                        '"', '\\', '/' -> b.append(e); 'b' -> b.append('\b'); 'f' -> b.append('\u000c'); 'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                        'u' -> { if (at + 4 > s.length) bad(); val h = s.substring(at, at + 4); if (!h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) bad(); b.append(h.toInt(16).toChar()); at += 4 }
                        else -> bad() } }
                    else -> if (c < ' ') bad() else b.append(c)
                }
            }
            var i = 0
            while (i < b.length) { val c = b[i]; if (c.isHighSurrogate()) { if (i + 1 >= b.length || !b[i + 1].isLowSurrogate()) bad("LONE_SURROGATE"); i += 2 } else { if (c.isLowSurrogate()) bad("LONE_SURROGATE"); i++ } }
            return b.toString()
        }
    }
    private val NUMBER = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?")

    fun write(v: Any?): String = StringBuilder().also { put(it, v) }.toString()
    private fun put(b: StringBuilder, v: Any?) {
        when (v) {
            null -> b.append("null")
            is Boolean, is Int, is Long -> b.append(v)
            is Double -> { require(v.isFinite()); b.append(v) }
            is Map<*, *> -> { b.append('{'); var first = true; for ((k, x) in v) { if (!first) b.append(','); first = false; put(b, k as String); b.append(':'); put(b, x) }; b.append('}') }
            is Iterable<*> -> { b.append('['); var first = true; for (x in v) { if (!first) b.append(','); first = false; put(b, x) }; b.append(']') }
            is String -> { b.append('"'); for (c in v) when { c == '"' -> b.append("\\\""); c == '\\' -> b.append("\\\\"); c < ' ' || c == '\u2028' || c == '\u2029' || c == '\u007f' -> b.append("\\u%04x".format(java.util.Locale.ROOT, c.code)); else -> b.append(c) }; b.append('"') }
            else -> throw IllegalArgumentException("not JSON: ${v::class}")
        }
    }
}

@Suppress("UNCHECKED_CAST") fun Any?.asMap(): Map<String, Any?> = this as? Map<String, Any?> ?: throw BadMessage("BAD_SCHEMA")
@Suppress("UNCHECKED_CAST") fun Any?.asList(): List<Any?> = this as? List<Any?> ?: throw BadMessage("BAD_SCHEMA")
