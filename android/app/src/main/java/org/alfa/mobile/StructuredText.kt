package org.alfa.mobile

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException

// Stream the complete document, retaining only the active objects' keys.
// JSON object names are compared after unescaping.
internal fun validateJson(body: String) {
    fun invalid(): Nothing = throw DocumentError(Problem.JSON)
    fun String.checked(): String {
        if (!Charsets.UTF_8.newEncoder().canEncode(this)) invalid()
        return this
    }

    fun JsonReader.value(depth: Int) {
        when (peek()) {
            JsonToken.BEGIN_ARRAY -> {
                if (depth >= 32) invalid()
                beginArray()
                while (hasNext()) value(depth + 1)
                endArray()
            }
            JsonToken.BEGIN_OBJECT -> {
                if (depth >= 32) invalid()
                val keys = mutableSetOf<String>()
                beginObject()
                while (hasNext()) {
                    if (!keys.add(nextName().checked())) invalid()
                    value(depth + 1)
                }
                endObject()
            }
            JsonToken.STRING -> nextString().checked()
            JsonToken.NUMBER, JsonToken.BOOLEAN, JsonToken.NULL -> skipValue()
            else -> invalid()
        }
    }

    if (body.startsWith('\uFEFF')) invalid()
    try {
        JsonReader(body.reader()).use {
            it.setStrictness(Strictness.STRICT)
            it.value(0)
            if (it.peek() != JsonToken.END_DOCUMENT) invalid()
        }
    } catch (_: IOException) {
        invalid()
    } catch (_: NumberFormatException) {
        invalid()
    }
}

private val signedNumber = Regex("""[+-][0-9]+(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

private fun formulaLike(cell: String): Boolean {
    val value = cell.trimStart { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT }
    return value.isNotEmpty() && value.first() in "=+-@＝＋－＠" && !signedNumber.matches(value)
}

// Comma-separated records, LF or CRLF. Newlines and doubled quotes inside
// quoted cells are data. A trailing comma still contributes an empty cell.
internal fun validateCsv(body: String, export: Boolean) {
    fun invalid(): Nothing = throw DocumentError(Problem.CSV)
    var pos = 0
    var width = 0
    var columns = 0
    fun take(c: Char): Boolean {
        if (body.getOrNull(pos) != c) return false
        pos++
        return true
    }
    while (true) {
        val cell = if (take('"')) {
            buildString {
                while (true) {
                    if (pos == body.length) invalid()
                    val c = body[pos++]
                    if (c == '"' && !take('"')) break
                    append(c)
                }
            }
        } else {
            val start = pos
            while (pos < body.length && body[pos] !in ",\r\n") {
                if (body[pos++] == '"') invalid()
            }
            body.substring(start, pos)
        }
        if (export && formulaLike(cell)) throw DocumentError(Problem.FORMULA)
        columns++
        if (take(',')) continue
        if (width == 0) width = columns
        if (columns != width) invalid()
        columns = 0
        if (pos == body.length) return
        take('\r')
        if (!take('\n')) invalid()
        if (pos == body.length) return
    }
}
