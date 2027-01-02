package org.alfa.mobile

import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ZIP files as people really have them, and projects that leave as one. */
class ZipTest {
    @get:Rule val temp = TemporaryFolder()
    private val root by lazy { temp.newFolder() }
    private val papers by lazy { Papers(File(root, "papers")) }
    private val library by lazy { Library(File(root, "library")) }
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 1, 2, 3)

    private fun zip(vararg all: Pair<String, Any>, note: String = "", to: String = "in.zip"): File = File(root, to).also { f ->
        ZipOutputStream(f.outputStream()).use { z ->
            if (note.isNotEmpty()) z.setComment(note)
            all.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); if (!n.endsWith("/")) z.write(if (b is ByteArray) b else "$b".toByteArray()); z.closeEntry() }
        }
    }
    private fun paths() = library.state().entries.map { it.path }
    private fun text(path: String) = library.open(library.at(path)!!)

    @Test fun anArchiveOfGitHubIsUnpackedIntoOneFolder() {
        library.save("index.html", "<p>mine</p>")
        val f = zip("site-main/" to "", "site-main/index.html" to "<p>theirs</p>", "site-main/src/App.tsx" to "export {}", "site-main/Dockerfile" to "FROM x", "site-main/.gitignore" to "out",
            "site-main/logo.png" to png, "site-main/app.exe" to "MZ", "site-main/node_modules/x/index.js" to "x", "site-main/.DS_Store" to "x", "site-main/bad.json" to "{oops", "site-main/ناو.md" to "سڵاو", note = "0123456789abcdef")
        val z = library.unpack("site.zip", f, papers)
        assertEquals("site", z.folder)
        assertEquals(listOf("index.html", "site/.gitignore", "site/Dockerfile", "site/index.html", "site/logo.png", "site/src/App.tsx", "site/ناو.md"), paths())
        assertEquals(mapOf("app.exe" to Left.KIND, "bad.json" to Left.TEXT), z.left.toMap())
        assertEquals("<p>mine</p>", text("index.html"))
        assertEquals("<p>theirs</p>", text("site/index.html"))
        assertArrayEquals(png, papers.bytes(text("site/logo.png")))
        assertTrue("app.exe" in z.title(Lang.EN) && "2 left out" in z.title(Lang.EN))
        // Once more: beside the first, never over it.
        assertEquals("site (2)", library.unpack("site.zip", f, papers).folder)
        assertEquals("<p>theirs</p>", text("site/index.html"))
    }

    @Test fun namesAreOnlyLabelsAndNothingLeavesTheFolder() {
        val z = library.unpack("../../evil\u202e.zip", zip("../../up.txt" to "x", "/etc/passwd.txt" to "x", "a\\b.txt" to "x", "CON.txt" to "x", "a/../../c.txt" to "x", "ok.txt" to "fine"), papers)
        assertEquals("evil", z.folder)
        assertEquals(listOf("evil/a/b.txt", "evil/ok.txt"), paths())
        assertEquals(4, z.left.count { it.second == Left.NAME })
        assertEquals(setOf("in.zip", "library", "papers").minus(if (File(root, "papers").exists()) emptySet() else setOf("papers")), root.list()!!.toSet())
    }

    @Test fun whatIsTooLargeOrBrokenIsToldAndNotBelieved() {
        val huge = zip("big.txt" to ByteArray(LIMIT * 3 + 50) { 'a'.code.toByte() }, "small.txt" to "x")
        val z = library.unpack("a.zip", huge, papers)
        assertEquals(listOf("big.txt" to Left.LARGE), z.left)
        assertEquals(listOf("a/small.txt"), paths())
        fun refused(f: File) = assertEquals(Problem.ZIP, assertThrows(DocumentError::class.java) { library.unpack("b.zip", f, papers) }.problem)
        refused(File(root, "no.zip").apply { writeText("PK\u0003\u0004 not really") })
        refused(zip("only/" to "", to = "empty.zip"))
        refused(zip(".git/config" to "x", "__MACOSX/a.txt" to "x", to = "junk.zip"))
        // One damaged file does not take the others with it.
        val f = zip("one.txt" to "a".repeat(400), "two.txt" to "b".repeat(400), to = "hurt.zip")
        val b = f.readBytes(); val at = String(b, Charsets.ISO_8859_1).indexOf("one.txt") + 7
        for (i in at until at + 4) b[i] = 0x55
        f.writeBytes(b)
        val hurt = library.unpack("c.zip", f, papers)
        assertEquals(listOf("c/two.txt"), hurt.files)
        assertEquals("one.txt", hurt.left.single().first)
    }

    @Test fun aFullProjectTakesWhatFits() {
        repeat(MAX_FILES - 2) { library.save("f$it.txt", "x") }
        val z = library.unpack("more.zip", zip(*(1..5).map { "$it.txt" to "x" }.toTypedArray()), papers)
        assertEquals(2, z.files.size)
        assertEquals(3, z.left.count { it.second == Left.MANY })
    }

    @Test fun aProjectLeavesAndComesBackWhole() {
        library.save("a/one.md", "سڵاو\r\n"); library.save("t.csv", "a,b\n1,2"); library.save("logo.png", papers.keep(png, Paper.PNG)!!)
        library.save("risky.csv", "a\n=HYPERLINK(1)")
        val out = File(root, "out.zip")
        val z = library.pack(out, papers)
        assertEquals(listOf("a/one.md", "logo.png", "t.csv"), z.files)
        assertEquals(listOf("risky.csv" to Left.FORMULA), z.left)
        ZipFile(out).use { assertArrayEquals(png, it.getInputStream(it.getEntry("logo.png")).readBytes()) }
        val back = Library(File(root, "other"))
        back.unpack("out.zip", out, papers)
        assertEquals("سڵاو\r\n", back.open(back.at("out/a/one.md")!!))
        assertEquals(listOf("a/one.md"), library.pack(out, papers, listOf("a/")).files)
        assertThrows(Refuse::class.java) { library.pack(out, papers, listOf("gone")) }
        assertEquals(2, zipNames(File(root, "two.zip").also { library.pack(it, papers, listOf("a", "t.csv")) }).size)
    }

    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit) = Ended(0, "") }
    private val press = object : Press {
        override val printer get() = error("no pages are drawn here")
        override fun sizes(pdf: File) = error("no pages are drawn here")
        override fun shots(pdf: File, pages: List<Int>, long: Int) = error("no pages are drawn here")
        override fun pdf(p: Printed) = error("no pages are drawn here")
        override fun shot(picture: ByteArray) = error("no pages are drawn here")
        override fun plain(picture: ByteArray) = picture
    }

    @Test fun alfaMakesAZipAndLooksIntoOne() {
        library.save("site/index.html", "<p>x</p>"); library.save("notes.md", "n")
        val box = Toolbox(library, null, "default", null, lab = lab, office = Office(papers, lab, press) { "" })
        fun run(name: String, args: String) = box.run(Part.Call("1", name, JsonParser.parseString(args).asJsonObject))
        val made = run("make_zip", """{"path":"site.zip","files":["site"]}""")
        assertFalse(made.text, made.error)
        assertEquals("site.zip", made.change!!.path)
        assertEquals(Paper.ZIP, text("site.zip").paper)
        assertEquals(listOf("site/index.html"), zipNames(papers.file(text("site.zip"))).map { it.first })
        assertTrue("site/index.html" in run("read_file", """{"path":"site.zip"}""").text)
        // Everything, and never itself.
        run("make_zip", """{"path":"site.zip"}""")
        assertEquals(listOf("notes.md", "site/index.html"), zipNames(papers.file(text("site.zip"))).map { it.first })
        assertTrue(run("make_zip", """{"path":"site.txt"}""").error)
        assertTrue(run("make_zip", """{"path":"b.zip","files":["nothing"]}""").error)
        assertTrue(run("write_file", """{"path":"b.zip","text":"x"}""").error)
        assertTrue(run("edit_document", """{"path":"site.zip","steps":[{"do":"remove","at":"1"}]}""").error)
        assertNull(library.at("b.zip"))
    }

    @Test fun codeIsTextAndProgramsAreNot() {
        for (p in listOf("a.tsx", "b/Cargo.toml", "Makefile", "LICENSE", ".env.example", "x.sh")) assertTrue(p, isCode(p))
        for (p in listOf("a.exe", "b.so", "c.dex", "d.apk", "noending", "x.class", "y.jar")) assertFalse(p, isCode(p))
        validate("a.sh", "echo", true)
        assertThrows(DocumentError::class.java) { validate("a.apk", "x", false) }
    }
}
