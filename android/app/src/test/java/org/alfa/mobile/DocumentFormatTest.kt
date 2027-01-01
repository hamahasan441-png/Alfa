package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

class DocumentFormatTest {
    @get:Rule val folder = TemporaryFolder()

    private fun rejected(problem: Problem, block: () -> Unit) {
        assertEquals(problem, assertThrows(DocumentError::class.java, block).problem)
    }

    @Test fun exactRoundTripsAcrossAllFormats() {
        val samples = mapOf(
            DocumentFormat.TXT to "\uFEFFسڵاو 😀\r\n\tREADME.md\n",
            DocumentFormat.Markdown to "# تاقیکردنەوە\n\n[link](https://example.org)\n",
            DocumentFormat.JSON to """{"ناو":"کوردی","x":[true,null,-0.01e+3,"\u0628",9007199254740993]}""",
            DocumentFormat.CSV to "ناو,ژمارە\r\n\"ناو,\"\"ناو\"\"\nدوو\",-12.5\r\n,\r\n",
            DocumentFormat.Kotlin to "fun main() = println(1)",
            DocumentFormat.Python to "print('سڵاو')\n",
            DocumentFormat.JavaScript to "console.log('سڵاو');\n",
            DocumentFormat.HTML to "<!doctype html>\n<p dir=\"rtl\">سڵاو</p>\n",
            DocumentFormat.CSS to "body { color: teal }\n",
            DocumentFormat.TypeScript to "const x: string = 'سڵاو'\n",
            DocumentFormat.Java to "class A {}\n",
            DocumentFormat.XML to "<a>سڵاو</a>\n",
            DocumentFormat.YAML to "ناو: کوردی\n",
            DocumentFormat.SQL to "select 1;\n"
        )
        assertEquals(DocumentFormat.entries.toSet(), samples.keys)
        for ((format, text) in samples) {
            val file = folder.newFile("پەڕگە.${format.extension}")
            val expected = text.toByteArray()
            val document = Document.read(expected.inputStream(), file.name, "text/plain")
            assertEquals(Document(text, format), document)
            document.writeVerified({ file.outputStream() }, { file.inputStream() })
            assertArrayEquals(expected, file.readBytes())
            assertEquals(document, file.inputStream().use { Document.read(it, null, format.mime) })
        }
    }

    @Test fun metadataDoesNotHideStructuredTypes() {
        assertEquals(DocumentFormat.JSON, DocumentFormat.detect("داتا.JSON", "text/plain"))
        assertEquals(DocumentFormat.JSON, DocumentFormat.detect(null, "Application/JSON; charset=UTF-8"))
        assertEquals(DocumentFormat.JavaScript, DocumentFormat.detect(null, "application/javascript"))
        assertEquals(DocumentFormat.Markdown, DocumentFormat.detect("test.markdown", null))
        assertEquals(DocumentFormat.TXT, DocumentFormat.detect("test.log", "text/x-log"))
        rejected(Problem.TYPE) { DocumentFormat.detect("test.json", "text/csv") }
        rejected(Problem.TYPE) { DocumentFormat.detect("test.txt", "application/pdf") }
        assertEquals(DocumentFormat.Kotlin, DocumentFormat.detect("test.kt", "application/octet-stream"))
        rejected(Problem.TYPE) { DocumentFormat.detect("test.bin", "application/octet-stream") }
        rejected(Problem.JSON) { Document.read("not JSON".byteInputStream(), "test.json", "text/plain") }
    }

    @Test fun rejectInvalidOrAmbiguousJson() {
        for (text in listOf(
            "{key:1}", "{'key':1}", """{"a":1,"\u0061":2}""", """{"x":{"a":1,"a":2}}""",
            "[1,]", "true false", "[NaN]", "[01]", "[.1]", "[1e]", "NULL",
            "/*note*/true", "[true", """["\uD800"]""", """{"\uDC00":1}""",
            "\"line\nbreak\"", "[".repeat(33) + "]".repeat(33)
        )) {
            rejected(Problem.JSON) { Document(text, DocumentFormat.JSON).validate(export = true) }
        }
        Document("[".repeat(32) + "]".repeat(32), DocumentFormat.JSON).validate(export = true)
        Document("\uFEFF{\"x\":\"\\uD83D\\uDE00\"}\r\n", DocumentFormat.JSON).validate(export = true)
    }

    @Test fun csvShapeAndQuotes() {
        for (text in listOf("a,b\n1", "a,b\r1,2", "a\"b", "\"missing", "\"a\"b", "x,y\n1,2,3")) {
            rejected(Problem.CSV) { Document.read(text.byteInputStream(), "file.csv", "text/csv") }
        }
        Document("a,b,\r\n\",\",\"\",", DocumentFormat.CSV).validate(export = true)
    }

    @Test fun formulaLikeCellsAreInertOnImportAndBlockedBeforeOpeningDestination() {
        for (cell in listOf("\"=1+1\"", "\t+X", " -1+1", "\uFEFF@TEST", "＝1", "\"\n=42\"")) {
            val csv = "x,y\n1,$cell"
            val doc = Document.read(csv.byteInputStream(), "sample.csv", "text/csv")
            assertEquals(csv, doc.text)
            rejected(Problem.FORMULA) {
                doc.writeVerified({ error("opened output") }, { error("read destination") })
            }
            doc.copy(format = DocumentFormat.TXT).validate(export = true)
        }
        Document("-1,+2.1e-2", DocumentFormat.CSV).validate(export = true)
    }

    @Test fun partialReadsAndMalformedText() {
        val source = "\uFEFFکوردی\r\n".toByteArray()
        val stream = object : java.io.ByteArrayInputStream(source) {
            override fun read(bytes: ByteArray, off: Int, len: Int) = super.read(bytes, off, minOf(1, len))
        }
        assertArrayEquals(source, Document.read(stream, "file.txt", null).text.toByteArray())
        for (bytes in listOf(byteArrayOf(0), byteArrayOf(-42), " ".toByteArray(), "x".repeat(LIMIT + 1).toByteArray())) {
            rejected(Problem.TEXT) { Document.read(bytes.inputStream(), "file.txt", null) }
        }
        rejected(Problem.TEXT) { Document("\uD800", DocumentFormat.TXT).validate(export = true) }
        val huge = ByteArray(200000).inputStream()
        rejected(Problem.TEXT) { Document.read(huge, "file.txt", null) }
        assertEquals(200000 - (LIMIT * 3 + 1), huge.available())
    }

    @Test fun partialOrUnreadableExportsNeverReportSuccessOrRetry() {
        val doc = Document("سڵاو", DocumentFormat.TXT)
        val providers = listOf<() -> InputStream>(
            { "سڵ".byteInputStream() }, { "سڵاو!".byteInputStream() }, { "سڵام".byteInputStream() },
            { throw IOException() }, { throw SecurityException() }
        )
        for (provider in providers) {
            val output = ByteArrayOutputStream()
            rejected(Problem.VERIFY) { doc.writeVerified({ output }, provider) }
            assertArrayEquals(doc.text.toByteArray(), output.toByteArray())
        }
        assertThrows(IOException::class.java) {
            doc.writeVerified({ throw IOException() }, { error("read after failed write") })
        }
    }

    @Test fun normalizedDuplicatesCannotReplacePrivateCopy() {
        val library = Library(folder.root)
        library.save("کوردی/é.md", "سڵاو")
        assertThrows(IllegalArgumentException::class.java) { library.save("کوردی/e\u0301.md", "new") }
        assertEquals("سڵاو", library.open(library.find("کوردی/e\u0301.md")!!))
        library.save("other/e\u0301.md", "other")
        assertNull(library.find("é.md"))
        assertEquals(2, library.state().pending!!.choices.size)
    }
}
