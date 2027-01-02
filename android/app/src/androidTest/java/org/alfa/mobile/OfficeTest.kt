package org.alfa.mobile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.*
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** PDF and Word with the phone's own drawing and the real programs: what is made is read back, and looked at. */
class OfficeTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(app.cacheDir, "office-${UUID.randomUUID()}").also { check(it.mkdirs()) }
    private val store = ProjectStore(root)
    private val papers = store.papers
    private val press = AndroidPress(app)
    private val office = Office(papers, Engine(app, papers), press) { name -> app.assets.open(name).use { it.readBytes().decodeToString() } }
    private val kept = mutableMapOf<String, ByteArray>()
    private val gallery = Gallery(emptyList(), Darkroom(app), { kept[it] }, { b -> "${UUID.randomUUID()}.jpg".also { kept[it] = b } })
    private val library = store.library(DEFAULT_PROJECT)
    private val box = Toolbox(library, Memories(File(root, "memory")), "default", null, null, Engine(app, papers), gallery = gallery, office = office)
    @After fun clean() { root.deleteRecursively() }

    private fun does(name: String, args: String) = box.run(Part.Call("1", name, JsonParser.parseString(args) as JsonObject))
    private fun good(name: String, args: String) = does(name, args).also { assertFalse("$name: ${it.text}", it.error) }
    private fun reads(path: String) = good("read_file", """{"path":"$path"}""").text
    private fun has(text: String, vararg all: String) = all.forEach { assertTrue("\"$it\" is not in:\n$text", it in text) }
    /** How much of a part of a page, in percent, is darker than paper. */
    private fun ink(shot: ByteArray, left: Int, top: Int, right: Int, bottom: Int): Float {
        val b = BitmapFactory.decodeByteArray(shot, 0, shot.size)
        var dark = 0; var all = 0
        for (y in b.height * top / 100 until b.height * bottom / 100) for (x in b.width * left / 100 until b.width * right / 100) { all++; if (Color.luminance(b.getPixel(x, y)) < 0.5f) dark++ }
        return 100f * dark / all
    }
    private val paragraph = "ئەم ڕاپۆرتە بۆ کۆمپانیای Alfa ئامادە کراوە و باسی گەشەکردنی ساڵی ٢٠٢٦ دەکات."

    @Test fun aKurdishPdfIsMadeReadSeenAndChanged() {
        val picture = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        library.put("red.png", papers.keep(ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(), Paper.PNG)!!)
        val text = "# ڕاپۆرتی ساڵانە\\n\\n$paragraph\\n\\n| کاڵا | نرخ |\\n|---|---|\\n| کتێب | 12,500 |\\n\\n[لینک](https://example.com)\\n\\n![وێنە](red.png 50%)\\n\\n[page]\\n\\n## بەشی دووەم\\n\\nEnglish words too."
        val made = good("make_document", """{"path":"report.pdf","text":"$text","header":"ئەلفا"}""")
        has(made.text, "It has 2 page(s)")
        assertEquals(2, made.pictures.size)
        assertNotNull(made.change)
        // The title stands at the right, and the left of its line is empty.
        assertTrue(ink(made.pictures[0], 60, 6, 92, 16) > 0.5f)
        assertEquals(0f, ink(made.pictures[0], 0, 6, 30, 12), 0.1f)
        val read = reads("report.pdf")
        has(read, "2 page(s)", "Title: ڕاپۆرتی ساڵانە", "ڕاپۆرتی ساڵانە", "گەشەکردنی", "کۆمپانیای Alfa", "کتێب", "12,500", "بەشی دووەم", "English words too.", "ئەلفا")
        // Nothing that only the font knows is left in the words.
        assertFalse(read, read.any { it in '\uE000'..'\uF8FF' })

        good("edit_document", """{"path":"report.pdf","steps":[{"do":"write","pages":"1","text":"پەسەندکرا","left":5,"top":85,"right":40,"bottom":92,"size":16},{"do":"watermark","text":"ڕەشنووس"}]}""")
        has(reads("report.pdf"), "پەسەندکرا", "ڕەشنووس", "گەشەکردنی")
        val turned = good("edit_document", """{"path":"report.pdf","to":"b.pdf","steps":[{"do":"pages","pages":"2,1"},{"do":"add","from":"report.pdf","pages":"1"},{"do":"turn","pages":"3","by":90}]}""")
        has(turned.text, "3 page(s)")
        has(reads("b.pdf"), "3 page(s)")
        val (w, h) = press.sizes(papers.file(library.open(library.at("b.pdf")!!)))[2]
        assertTrue(w > h)
        val seen = good("see_pages", """{"path":"b.pdf","pages":"1-3"}""")
        assertEquals(3, seen.pictures.size)
        assertTrue(does("see_pages", """{"path":"b.pdf","pages":"9"}""").error)
    }

    /** A form as small as one can be, with fields that hold nothing yet. */
    private fun form(): ByteArray {
        val look = "/Type /XObject /Subtype /Form /BBox [0 0 20 20]"
        fun stream(head: String, body: String) = "<< $head /Length ${body.length} >>\nstream\n$body\nendstream"
        val parts = listOf(
            "<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [4 0 R 5 0 R 7 0 R] /DR << /Font << /Helv 6 0 R >> >> /DA (/Helv 14 Tf 0 g) >> >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 400] /Resources << /Font << /Helv 6 0 R >> >> /Annots [4 0 R 5 0 R 7 0 R] >>",
            "<< /Type /Annot /Subtype /Widget /FT /Tx /T (name) /Rect [40 300 360 340] /DA (/Helv 24 Tf 0 g) /F 4 /P 3 0 R >>",
            "<< /Type /Annot /Subtype /Widget /FT /Tx /T (city) /Rect [40 200 360 240] /DA (/Helv 24 Tf 0 g) /F 4 /P 3 0 R >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
            "<< /Type /Annot /Subtype /Widget /FT /Btn /T (agree) /Rect [40 100 80 140] /F 4 /P 3 0 R /V /Off /AS /Off /AP << /N << /Yes 8 0 R /Off 9 0 R >> >> >>",
            stream(look, "0 0 20 20 re f"), stream(look, "")
        )
        val out = StringBuilder("%PDF-1.4\n")
        val at = parts.mapIndexed { i, p -> out.length.also { out.append("${i + 1} 0 obj\n$p\nendobj\n") } }
        val start = out.length
        out.append("xref\n0 ${parts.size + 1}\n0000000000 65535 f \n"); at.forEach { out.append("%010d 00000 n \n".format(java.util.Locale.ROOT, it)) }
        return out.append("trailer\n<< /Size ${parts.size + 1} /Root 1 0 R >>\nstartxref\n$start\n%%EOF\n").toString().toByteArray(Charsets.ISO_8859_1)
    }

    @Test fun aFormIsFilledInKurdishAndItShows() {
        library.put("form.pdf", papers.keep(form(), Paper.PDF)!!)
        has(reads("form.pdf"), "name (text, page 1) = empty", "agree (check, page 1")
        val empty = good("see_pages", """{"path":"form.pdf"}""").pictures.single()
        assertEquals(0f, ink(empty, 0, 0, 100, 100), 0.1f)
        val o = good("edit_document", """{"path":"form.pdf","to":"filled.pdf","steps":[{"do":"fill","fields":{"name":"Ali Ahmed","city":"هەولێر، گەڕەکی ئازادی","agree":true}}]}""")
        val shot = o.pictures.single()
        // Each in its own place, as the person will see it.
        assertTrue("name ${ink(shot, 10, 15, 90, 25)}", ink(shot, 10, 15, 90, 25) > 0.5f)
        assertTrue("city ${ink(shot, 10, 40, 90, 50)}", ink(shot, 10, 40, 90, 50) > 0.5f)
        assertTrue("agree ${ink(shot, 11, 66, 19, 74)}", ink(shot, 11, 66, 19, 74) > 80f)
        has(reads("filled.pdf"), "name (text, page 1) = Ali Ahmed", "city (text, page 1) = هەولێر، گەڕەکی ئازادی", "= Yes")
        assertTrue("The form has no field" in does("edit_document", """{"path":"form.pdf","steps":[{"do":"fill","fields":{"nobody":"x"}}]}""").text)
    }

    @Test fun aKurdishWordFileIsMadeReadAndChanged() {
        val made = good("make_document", """{"path":"cv.docx","text":"# ژیاننامە\n\n$paragraph\n\n- **یەکەم**\n- دووەم\n\n| ناو | ساڵ |\n|---|---|\n| ئەلفا | 2026 |"}""")
        has(made.text, "Made: cv.docx")
        has(reads("cv.docx"), "ژیاننامە", paragraph, "**یەکەم**", "| ئەلفا | 2026 |")
        good("edit_document", """{"path":"cv.docx","steps":[{"do":"replace","old":"Alfa","new":"Beta"},{"do":"insert","at":1,"text":"دێڕێکی تازە"}]}""")
        val read = reads("cv.docx")
        has(read, "کۆمپانیای Beta", "دێڕێکی تازە", "**یەکەم**")
        assertTrue(does("edit_document", """{"path":"cv.docx","steps":[{"do":"replace","old":"نییە لێرە","new":"x"}]}""").error)
        // From Word to PDF, with the same words.
        good("make_document", """{"path":"cv.pdf","from":"cv.docx"}""")
        has(reads("cv.pdf"), "ژیاننامە", "دێڕێکی تازە", "ئەلفا")
    }

    @Test fun aProgramOfAChatOpensAndMakesPapers() {
        good("make_document", """{"path":"a.pdf","text":"# One\n\n[page]\n\n# Two"}""")
        val o = good("run_code", """{"language":"python","keep":true,"code":"import pypdf\nr = pypdf.PdfReader('a.pdf')\nprint(len(r.pages))\nw = pypdf.PdfWriter()\nw.add_page(r.pages[1])\nw.write('two.pdf')"}""")
        has(o.text, "2")
        // What a program made is saved only after the person was asked, so the run hands that over as a step of its own.
        has(o.keep!!().text, "Saved in the project: two.pdf")
        has(reads("two.pdf"), "1 page(s)", "Two")
    }
}
