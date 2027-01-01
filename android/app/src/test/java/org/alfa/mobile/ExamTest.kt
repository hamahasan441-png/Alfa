package org.alfa.mobile

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExamTest {
    @get:Rule val folder = TemporaryFolder()
    private val all = tasks(File("src/main/assets/exam/tasks.json").readText())
    private val start = Exam("e", 1, "m", "own", Level.AUTO, false)
    private val counted = mutableListOf<Used>()

    private fun brain(vararg steps: (Request) -> Answer): Brain { val left = steps.toMutableList(); return object : Brain { override val name = "m"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit) = (if (left.size > 1) left.removeAt(0) else left[0])(request) } }
    private fun write(path: String, text: String) = { _: Request -> Answer(Note(true, listOf(Part.Call("1", "write_file", JsonParser.parseString("""{"path":"$path","text":"$text"}""").asJsonObject))), Why.TOOLS, Used(100, 50, cost = 0.01)) }
    private val done = { _: Request -> Answer(Note(true, listOf(Part.Text("All done."))), Why.DONE, Used(100, 50, cost = 0.01)) }
    /** Solved when the file says so. */
    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit) = if (program.files["a.js"] == "good") Ended(0, "") else Ended(1, "x\nError: got 1, want 2\n    at a.js:1") }
    private fun task(id: String, language: Language = Language.JAVASCRIPT, path: String = "") = Task(id, id, id, "Fix a.js", mapOf("a.js" to "bad"), language, path, "check()")
    private fun go(tasks: List<Task>, brain: () -> Brain, lab: Lab = this.lab, cap: Long = 1_000_000, halt: Halt = Halt(), show: (Exam) -> Unit = {}) =
        Examiner(tasks, File(folder.root, "exam"), lab, Lang.EN, cap, brain, { null }, { counted += it }).run(start, halt, show)

    @Test fun theAppDecidesNotTheModel() {
        val brains = mutableListOf(brain(write("a.js", "good"), done), brain(done))
        val seen = mutableListOf<Exam>()
        val e = go(listOf(task("one"), task("two")), { brains.removeAt(0) }, show = { seen += it })
        assertEquals(listOf(true, false), e.marks.map { it.ok })
        assertEquals(listOf(false, true), e.marks.map { it.wrong })
        assertEquals("Error: got 1, want 2", e.marks[1].say)
        assertEquals(1 to 1, e.good to e.wrong)
        assertFalse(e.busy)
        assertEquals(listOf("one", "two"), seen.mapNotNull { it.now }.distinct())
        assertEquals(450, e.used.all)
        assertEquals(0.03, e.used.cost!!, 1e-9)
        assertEquals(450, counted.sumOf { it.all })
        // Nothing of the tasks stays on the phone.
        assertFalse(File(folder.root, "exam").exists())
    }

    @Test fun aLimitOrALostConnectionIsNotTheModelsFault() {
        val cap = go(listOf(task("one"), task("two"), task("three")), { brain(done) }, cap = 200)
        assertEquals(2, cap.marks.size)
        assertEquals(Trouble.Kind.CAP, cap.trouble!!.kind)
        val lost = go(listOf(task("one"), task("two")), { brain({ throw Trouble(Trouble.Kind.OFFLINE) }) })
        assertEquals(0, lost.marks.size)
        assertEquals(Trouble.Kind.OFFLINE, lost.trouble!!.kind)
        // No engine, no verdict.
        val dark = go(listOf(task("one")), { brain(done) }, lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit) = Ended(null, "", trouble = "no WebView") })
        assertEquals(0 to "no WebView", dark.marks.size to dark.trouble!!.say)
        assertFalse(go(listOf(task("one")), { brain({ throw Trouble(Trouble.Kind.REFUSED) }) }).marks.single().ok)
    }

    @Test fun aStopKeepsWhatWasFound() {
        val h = Halt()
        val brains = mutableListOf(brain(write("a.js", "good"), done), brain({ h.stop(); throw Stopped() }))
        val e = go(listOf(task("one"), task("two")), { brains.removeAt(0) }, halt = h)
        assertEquals(1, e.marks.size)
        assertFalse(e.busy)
    }

    @Test fun aPageThatWasNotMadeIsNotSolved() {
        val m = go(listOf(task("p", Language.PAGE, "index.html")), { brain(done) }).marks.single()
        assertEquals("There is no index.html", m.say)
        assertTrue(m.wrong)
    }

    @Test fun theTasksAreWhole() {
        assertEquals(10, all.size)
        assertEquals(10, all.map { it.id }.toSet().size)
        for (t in all) {
            val lib = Library(File(folder.root, t.id))
            t.files.forEach { (p, x) -> lib.save(p, x); assertNotNull(p, DocumentFormat.fromName(p)) }
            assertTrue(t.id, t.code.isNotBlank() && t.ask.length > 40 && t.title(Lang.KU) != t.title(Lang.EN))
            // The model is not told how its work will be checked.
            assertFalse(t.id, t.files.values.any { t.code in it })
        }
    }

    @Test fun resultsSurviveTheDisk() {
        val store = Exams(File(folder.root, "exams/list.json"))
        val e = start.copy(ultra = true, marks = listOf(Mark("a", false, End.LIMIT, Used(5, 6, true), 7, "x"), Mark("b", true, End.DONE, Used(5, 6, cost = 0.5), 7)), all = 10)
        store.put(e); store.put(start.copy(id = "f"))
        assertEquals(listOf("f", "e"), store.all().map { it.id })
        assertEquals(e, store.all()[1])
        store.remove("f")
        assertEquals(listOf("e"), store.all().map { it.id })
    }
}
