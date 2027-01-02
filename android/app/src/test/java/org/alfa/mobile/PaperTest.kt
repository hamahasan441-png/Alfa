package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

/** PDF, Word and pictures as files of a project and a chat. What is inside them is tried by OfficeTest, on a phone. */
class PaperTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var root: File
    private lateinit var store: ProjectStore
    private val papers get() = store.papers
    private val pdf = "%PDF-1.7 one".toByteArray()
    private val word = "PK\u0003\u0004 a document".toByteArray()
    /** Stands in for the programs: it gives back what the test says. */
    private var said = "{}"
    private var made: String? = null
    private val jobs = mutableListOf<Program>()
    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended {
        jobs += program
        return Ended(0, "", 5, files = mapOf("said.json" to said) + (made?.let { mapOf((if (it.paper == Paper.WORD) "out.docx" else "out.pdf") to it) } ?: emptyMap()))
    } }
    private val press = object : Press {
        override val printer get() = error("no pages are drawn here")
        override fun sizes(pdf: File) = listOf(595f to 842f, 595f to 842f)
        override fun shots(pdf: File, pages: List<Int>, long: Int) = pages.map { "shot $it".toByteArray() }
        override fun pdf(p: Printed) = error("no pages are drawn here")
        override fun shot(picture: ByteArray) = error("no pages are drawn here")
        override fun plain(picture: ByteArray) = picture
    }

    @Before fun start() { root = folder.newFolder("p"); store = ProjectStore(root) }
    private fun box(given: Map<String, String> = emptyMap(), office: Boolean = true) =
        Toolbox(store.library(DEFAULT_PROJECT), Memories(File(root, "memory")), "default", null, null, lab, office = if (office) Office(papers, lab, press) { "" } else null, given = given)
    private fun call(name: String, args: String) = Part.Call("1", name, JsonParser.parseString(args) as JsonObject)
    private fun job(at: Int = jobs.lastIndex) = JsonParser.parseString(jobs[at].files.getValue("job.json")).asJsonObject

    @Test fun aFileIsWhatItBeginsWithNotWhatItIsCalled() {
        val mark = papers.keep(pdf, Paper.PDF)!!
        assertTrue(mark.isMark)
        assertEquals(Paper.PDF, mark.paper)
        assertEquals(pdf.size.toLong(), mark.weight)
        assertArrayEquals(pdf, papers.bytes(mark))
        assertNull(papers.keep(pdf, Paper.WORD))
        assertNull(papers.keep(ByteArray(0), Paper.PDF))
        assertNull(papers.keep(pdf + ByteArray(Papers.MOST), Paper.PDF))
        assertNotNull(papers.keep("\n\n".toByteArray() + pdf, Paper.PDF))
        for (s in listOf("", "text", "\u0000", "\u0000abc.pdf 3", "$mark ", mark.drop(1))) assertFalse(s, s.isMark)
        assertEquals(Paper.JPG, Paper.of("A/B.JPEG"))
        assertNull(Paper.of("pdf"))
        assertEquals(Paper.PDF, Paper.typed("application/pdf; x=1"))
    }

    @Test fun aProjectKeepsTheMarkAndRefusesTextInItsPlace() {
        val library = store.library(DEFAULT_PROJECT)
        val mark = papers.keep(pdf, Paper.PDF)!!
        library.save("a/form.pdf", mark)
        assertEquals(mark, library.open(library.at("a/form.pdf")!!))
        assertThrows(DocumentError::class.java) { library.put("b.pdf", "only text") }
        assertThrows(DocumentError::class.java) { library.put("b.docx", mark) }
        assertThrows(Exception::class.java) { library.put("b.txt", mark) }
    }

    @Test fun aZipCarriesTheFileItselfAndNotItsMark() {
        val files = listOf(ProjectFile("a.pdf", papers.keep(pdf, Paper.PDF)!!), ProjectFile("b.md", "سڵاو"), ProjectFile("c.docx", papers.keep(word, Paper.WORD)!!))
        val zip = encodeProject(files, papers::bytes)
        java.util.zip.ZipInputStream(zip.inputStream()).use { z -> z.nextEntry; assertArrayEquals(pdf, z.readBytes()) }
        assertEquals(files, readProject(zip.inputStream(), papers::keep))
        assertThrows(DocumentError::class.java) { readProject(zip.inputStream()) }
        // A text that only looks like a paper by its name does not come in.
        val wrong = java.io.ByteArrayOutputStream().also { o -> java.util.zip.ZipOutputStream(o).use { it.putNextEntry(java.util.zip.ZipEntry("x.pdf")); it.write("hello".toByteArray()) } }.toByteArray()
        assertThrows(Exception::class.java) { readProject(wrong.inputStream(), papers::keep) }
    }

    @Test fun onlyWhatNothingNamesIsLetGo() {
        val (a, b, c, d) = (1..4).map { papers.keep("%PDF-$it".toByteArray(), Paper.PDF)!! }
        store.library(DEFAULT_PROJECT).save("a.pdf", a)
        val chats = Chats(File(root, "chats"))
        val talk = Talk(UUID.randomUUID().toString(), "default", "t", at = 1, turns = listOf(Turn("t", "hi", 1, Mode.AUTO, Level.AUTO, "m", files = listOf("b.pdf"), papers = mapOf("b.pdf" to b), end = End.DONE)))
        chats.save(talk)
        assertEquals(talk, chats.open(talk.id))
        listOf(a, b, c).forEach { papers.file(it).setLastModified(System.currentTimeMillis() - 2 * 86_400_000L) }
        papers.tidy(sequenceOf("chats", "library").flatMap { File(root, it).walk() })
        papers.file(a); papers.file(b); papers.file(d)
        assertThrows(java.io.IOException::class.java) { papers.file(c) }
        assertTrue(papers.sound())
        papers.file(a).writeText("%PDF-other")
        assertFalse(papers.sound())
    }

    @Test fun aPdfIsReadByPageAndItsFormIsNamed() {
        store.library(DEFAULT_PROJECT).save("form.pdf", papers.keep(pdf, Paper.PDF)!!)
        said = """{"pages":9,"title":"فۆڕم","text":[{"n":3,"text":"ناو: ئاراس کەریم محەمەد","pictures":false},{"n":4,"text":"","pictures":true}],"fields":[{"name":"plan","kind":"choice","page":1,"choices":["Basic","Pro"],"value":""}]}"""
        val o = box().run(call("read_file", """{"path":"form.pdf","from":3}"""))
        assertFalse(o.text, o.error)
        for (s in listOf("9 page(s)", "Title: فۆڕم", "[page 3]", "ئاراس کەریم", "Page 4 is a picture", "5 more page(s). Read on with from=5", "plan (choice, page 1: Basic, Pro) = empty")) assertTrue("$s in ${o.text}", s in o.text)
        assertFalse('\u0000' in o.text)
        assertEquals(3, job()["from"].asInt)
        assertTrue(jobs.last().files.getValue("in.pdf").isMark)
        said = """{"refuse":"This PDF is locked with a password."}"""
        box().run(call("read_file", """{"path":"form.pdf"}""")).let { assertTrue(it.error); assertEquals("This PDF is locked with a password. Nothing was done.", it.text) }
        // Where no program runs, the file is named and nothing else is claimed.
        assertTrue(box(office = false).run(call("read_file", """{"path":"form.pdf"}""")).error)
        assertFalse(Toolbox.MAKE in box(office = false).tools(true))
        assertFalse(Toolbox.MAKE in box().tools(false))
        assertTrue(Toolbox.SHEETS in box().tools(false))
        // A model that reads text only is offered the papers, and no pictures of them.
        Toolbox(store.library(DEFAULT_PROJECT), Memories(File(root, "memory")), "default", null, null, lab, office = Office(papers, lab, press) { "" }, blind = true).let { b ->
            for (x in listOf(b, b.another())) { assertTrue(Toolbox.MAKE in x.tools(true)); assertFalse(Toolbox.SHEETS in x.tools(true)) }
        }
    }

    @Test fun aFileOfAMessageIsReadWithoutBeingInTheProject() {
        val mark = papers.keep(word, Paper.WORD)!!
        said = """{"blocks":2,"text":[{"n":1,"text":"# نامە"},{"n":2,"text":"سڵاو"}],"pictures":0}"""
        val box = box(mapOf("My letter.docx" to mark))
        assertTrue("[2] سڵاو" in box.run(call("read_file", """{"path":"my letter.docx"}""")).text)
        assertTrue("no files yet" in box.run(call("list_files", "{}")).text)
        box.run(call("run_code", """{"language":"python","code":"print(1)"}"""))
        assertEquals(mark, jobs.last().files["My letter.docx"])
        // Changed, it lands in the project, and what was sent stays as it was.
        made = papers.keep(word + 1, Paper.WORD)
        said = """{"told":["1 place changed"],"blocks":2}"""
        val o = box.run(call("edit_document", """{"path":"My letter.docx","steps":[{"do":"replace","old":"a","new":"b"}]}"""))
        assertFalse(o.text, o.error)
        assertEquals(Change("My letter.docx", null, made), o.change)
        assertEquals(made, store.library(DEFAULT_PROJECT).let { it.open(it.at("My letter.docx")!!) })
    }

    @Test fun aWordFileIsMadeAndChangedAndCanGoBack() {
        made = papers.keep(word, Paper.WORD)
        said = """{"blocks":3}"""
        val box = box()
        val o = box.run(call("make_document", """{"path":"cv.docx","text":"# ژیاننامە\n\n- **یەک**\n\n[page]\n\nEnd","paper":"a5","header":"CV"}"""))
        assertFalse(o.text, o.error)
        assertEquals(Change("cv.docx", null, made), o.change)
        assertEquals(listOf("make_word", "a5", "CV"), listOf("do", "paper", "head").map { job()[it].asString })
        assertEquals(4, job().getAsJsonArray("blocks").size())
        val first = made!!
        made = papers.keep(word + 2, Paper.WORD)
        said = """{"told":["part 2 set"],"blocks":3}"""
        val e = box.run(call("edit_document", """{"path":"cv.docx","steps":[{"do":"set","at":2,"text":"**دوو**"},{"do":"cell","at":3,"row":1,"column":2,"text":"x"}]}"""))
        assertEquals(Change("cv.docx", first, made), e.change)
        val steps = job().getAsJsonArray("steps").map { it.asJsonObject }
        assertTrue(steps[0].has("blocks") && steps[1].has("spans"))
        for (bad in listOf("""{"path":"cv.docx","steps":[{"do":"explode"}]}""", """{"path":"cv.docx","steps":[]}""", """{"path":"cv.docx","to":"cv.pdf","steps":[{"do":"remove","at":"1"}]}""", """{"path":"no.docx","steps":[{"do":"remove","at":"1"}]}""")) {
            val before = jobs.size
            assertTrue(bad, box.run(call("edit_document", bad)).error)
            assertEquals(before, jobs.size)
        }
        for (bad in listOf("""{"path":"a.txt","text":"x"}""", """{"path":"a.docx"}""", """{"path":"a.docx","text":"x","from":"cv.docx"}""")) assertTrue(bad, box.run(call("make_document", bad)).error)
    }

    @Test fun textToolsLeavePapersAlone() {
        val library = store.library(DEFAULT_PROJECT)
        val mark = papers.keep(pdf, Paper.PDF)!!
        library.save("a.pdf", mark)
        val box = box()
        box.run(call("write_file", """{"path":"a.pdf","text":"%PDF hello"}""")).let { assertTrue(it.error); assertTrue("make_document" in it.text) }
        box.run(call("edit_file", """{"path":"a.pdf","old":"a","new":"b"}""")).let { assertTrue(it.error); assertTrue("edit_document" in it.text) }
        assertEquals(mark, library.open(library.at("a.pdf")!!))
        assertTrue("a.pdf  (PDF, 12 B)" in box.run(call("list_files", "{}")).text)
        assertEquals("Nothing contains \"${mark.substring(1, 9)}\".", box.run(call("search_files", """{"query":"${mark.substring(1, 9)}"}""")).text)
    }

    @Test fun pagesAreNamedTheWayPeopleWriteThem() {
        assertEquals(listOf(0, 1, 2), Office.pages("", 3))
        assertEquals(listOf(0, 2, 4, 5), Office.pages("1, 3,5-6", 6))
        assertEquals(listOf(2, 1, 0), Office.pages("3-1", 3))
        assertEquals(listOf(4, 5), Office.pages("5-", 6))
        assertEquals(listOf(5), Office.pages("last", 6))
        for (s in listOf("0", "7", "x", "1;2", "999999")) assertThrows(s, Refuse::class.java) { Office.pages(s, 6) }
    }

    @Test fun aDocumentIsSplitIntoPagesAndPictures() {
        val all = leaves("# A\n\n![کورتە](chart.png 60%)\n[page]\n```\n[page]\n![x](y)\n```\nend ![in](line.png)")
        assertEquals(listOf(Leaf.Shot("chart.png", "کورتە", 60), Leaf.Turn), all.filter { it !is Leaf.Part })
        assertEquals(3, all.count { it is Leaf.Part })
        assertEquals(listOf(Bit("a "), Bit("b ", bold = true), Bit("c", bold = true, slant = true), Bit(" x", bold = true), Bit(" "), Bit("d", url = "https://x.org")), bits("a **b *c* x** [d](https://x.org)"))
    }

    @Test fun aDamagedOrMissingFileIsSaidPlainly() {
        store.library(DEFAULT_PROJECT).save("a.pdf", papers.keep(pdf, Paper.PDF)!!)
        said = "nonsense"
        box().run(call("read_file", """{"path":"a.pdf"}""")).let { assertTrue(it.error); assertTrue(it.text, "could not be handled" in it.text) }
        File(root, "papers").listFiles()!!.forEach { it.delete() }
        said = "{}"
        box().run(call("see_pages", """{"path":"a.pdf"}""")).let { assertTrue(it.text, it.error) }
    }
}
