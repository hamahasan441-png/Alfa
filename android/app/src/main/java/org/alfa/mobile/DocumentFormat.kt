package org.alfa.mobile

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.Serializable
import java.nio.charset.CharacterCodingException

internal enum class DocumentFormat(val extension: String, val mime: String) {
    TXT("txt", "text/plain"),
    Markdown("md", "text/markdown"),
    JSON("json", "application/json"),
    CSV("csv", "text/csv"),
    Kotlin("kt", "text/x-kotlin"),
    Python("py", "text/x-python"),
    JavaScript("js", "text/javascript"),
    HTML("html", "text/html"),
    CSS("css", "text/css"),
    TypeScript("ts", "text/x-typescript"),
    Java("java", "text/x-java"),
    XML("xml", "text/xml"),
    YAML("yaml", "text/x-yaml"),
    SQL("sql", "text/x-sql");

    companion object {
        private val aliases = mapOf(
            "application/javascript" to JavaScript, "text/json" to JSON,
            "application/x-python" to Python, "application/x-kotlin" to Kotlin,
            "text/x-markdown" to Markdown, "application/csv" to CSV,
            "application/xml" to XML, "application/yaml" to YAML, "application/sql" to SQL,
            "video/mp2t" to TypeScript // what phones call .ts
        )
        private const val BINARY = "application/octet-stream"
        val inputTypes = (listOf("text/*", JSON.mime, BINARY) +
            aliases.keys.filter { !it.startsWith("text/") }).toTypedArray()

        fun fromName(name: String?): DocumentFormat? {
            val suffix = name?.substringAfterLast('.', "")?.lowercase()
            when (suffix) {
                "markdown" -> return Markdown
                "htm" -> return HTML
                "yml" -> return YAML
            }
            return entries.find { it.extension == suffix }
        }

        fun detect(name: String?, contentType: String?): DocumentFormat {
            val type = contentType?.substringBefore(';')?.trim()?.lowercase()
            val named = fromName(name)
            val typed = entries.find { it.mime == type } ?: aliases[type]
            if (typed == null && type != null && type != BINARY && !type.startsWith("text/")) {
                throw DocumentError(Problem.TYPE)
            }
            if (typed != null && typed != TXT && named != null && typed != named) {
                throw DocumentError(Problem.TYPE)
            }
            // Some document providers label every textual file as text/plain.
            return named ?: typed ?: if (type?.startsWith("text/") == true) TXT else throw DocumentError(Problem.TYPE)
        }
    }
}

internal enum class Problem { TYPE, TEXT, JSON, CSV, FORMULA, VERIFY }

internal class DocumentError(val problem: Problem) : IllegalArgumentException(problem.name)

// Keep the BOM and original line endings in the editable snapshot. Validators
// inspect the body only. Do not reserialize numbers, escapes or CSV cells.
internal data class Document(val text: String, val format: DocumentFormat) : Serializable {
    fun validate(export: Boolean) {
        val body = text.removePrefix("\uFEFF")
        if (body.isBlank() || text.length > LIMIT || '\u0000' in text || !Charsets.UTF_8.newEncoder().canEncode(text)) {
            throw DocumentError(Problem.TEXT)
        }
        when (format) {
            DocumentFormat.JSON -> validateJson(body)
            DocumentFormat.CSV -> validateCsv(body, export)
            else -> Unit // inert text, never render markup or execute source
        }
    }

    // Validate before asking the provider for a truncating output stream.
    // Success requires exact read-back, including EOF. Never retry a write.
    fun writeVerified(output: () -> OutputStream, reopen: () -> InputStream) {
        validate(export = true)
        writeAndVerify(text.toByteArray(), output, reopen)
    }

    companion object {
        fun read(input: InputStream, name: String?, type: String?): Document {
            val format = DocumentFormat.detect(name, type)
            return Document(readTextFile(input), format).also { it.validate(export = false) }
        }
    }
}

/** What a project takes: text of a kind that it knows, or the mark of a file that is not text. */
internal fun validate(path: String, text: String, export: Boolean) {
    if (Paper.of(path) != null) { if (!suits(path, text)) throw DocumentError(Problem.TYPE) }
    else Document(text, DocumentFormat.fromName(path) ?: throw DocumentError(Problem.TYPE)).validate(export)
}

internal fun writeAndVerify(bytes: ByteArray, output: () -> OutputStream, reopen: () -> InputStream) {
    output().use { it.write(bytes) }
    val matches = try {
        reopen().buffered().use { input ->
            bytes.all { input.read() == (it.toInt() and 255) } && input.read() == -1
        }
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
    if (!matches) throw DocumentError(Problem.VERIFY)
}

internal fun readTextFile(input: InputStream): String {
    // At most three UTF-8 bytes per UTF-16 code unit plus an overflow probe.
    val bytes = ByteArray(LIMIT * 3 + 1)
    var n = 0
    while (n < bytes.size) {
        val count = input.read(bytes, n, bytes.size - n)
        if (count < 0) break
        if (count == 0) throw DocumentError(Problem.TEXT)
        n += count
    }
    if (n == bytes.size) throw DocumentError(Problem.TEXT)
    val text = try {
        bytes.decodeToString(0, n, throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        throw DocumentError(Problem.TEXT)
    }
    if (text.length > LIMIT || '\u0000' in text) throw DocumentError(Problem.TEXT)
    return text
}
