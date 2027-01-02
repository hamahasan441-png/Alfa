package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What Alfa does with a program's end. The programs themselves run in EngineTest, on a phone. */
class LabTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var library: Library
    private lateinit var memory: Memories
    private var asked: Program? = null
    private var end = Ended(0, "ok\n", 1200)
    private var during: () -> Unit = {}
    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended { asked = program; hear("half"); during(); return end } }

    @Before fun start() {
        library = ProjectStore(folder.newFolder("p")).let { it.library(it.state().active) }
        memory = Memories(folder.newFolder("m"))
        library.put("main.py", "print(1)")
        library.put("data/a.csv", "a,b\n1,2")
    }
    private fun box(lab: Lab? = this.lab) = Toolbox(library, memory, "default", null, null, lab)
    private fun call(args: String, name: String = "run_code") = Part.Call("1", name, JsonParser.parseString(args) as JsonObject)
    private val gate = object : Gate {
        val asks = mutableListOf<String>()
        override fun allow(call: Part.Call, about: String, halt: Halt) = true.also { asks += call.name }
        override fun spend(used: Used) {}
    }
    private fun agent(vararg answers: Answer, kept: MutableList<ByteArray> = mutableListOf()): Pair<(Mode) -> Turn, MutableList<Request>> {
        val seen = mutableListOf<Request>()
        val brain = object : Brain {
            override val name = "m"
            override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit) = answers[seen.size].also { seen += request }
        }
        val a = Agent(brain, box(), gate, Guide(Lang.EN, ""), { ByteArray(1) }, keep = { kept += it; "00000000-0000-0000-0000-00000000000${kept.size}.jpg" }) {}
        return { mode: Mode -> a.run(Turn("t", "go", 1, mode, Level.AUTO, "m"), emptyList(), listOf(Part.Text("go")), Halt()) } to seen
    }
    private fun use(c: Part.Call) = Answer(Note(true, listOf(c)), Why.TOOLS, Used())
    private val bye = Answer(Note(true, listOf(Part.Text("Done"))), Why.DONE, Used())

    @Test fun absentWithoutAnEngine() {
        assertFalse(Toolbox.RUN in box(null).tools(true))
        assertTrue(Toolbox.RUN in box().tools(false))
        assertTrue("cannot be run on this phone" in box(null).run(call("""{"path":"a.py","text":"x"}""", "write_file")).text)
        assertTrue("not been run yet" in box().run(call("""{"path":"b.py","text":"x"}""", "write_file")).text)
        assertTrue("cannot be run on this phone" in box().run(call("""{"path":"c.kt","text":"x"}""", "write_file")).text)
    }

    @Test fun givesTheProgramItsFiles() {
        val o = box().run(call("""{"path":"main.py","args":["x"],"input":"5","seconds":9999}"""))
        assertFalse(o.error)
        assertTrue(o.text, o.text.startsWith("Exit code 0 after 1.2 s.") && "ok" in o.text)
        val p = asked!!
        assertEquals(Language.PYTHON, p.language)
        assertEquals("main.py", p.path)
        assertNull(p.code)
        assertEquals(setOf("main.py", "data/a.csv"), p.files.keys)
        assertEquals(listOf("x"), p.args)
        assertEquals("5", p.input)
        assertEquals(300, p.seconds)
    }

    @Test fun refusesWhatCannotRun() {
        for (args in listOf("{}", """{"code":"x"}""", """{"path":"main.py","code":"x"}""", """{"path":"data/a.csv"}""", """{"language":"ruby","code":"x"}""", """{"path":"nothing.py"}""")) assertTrue(args, box().run(call(args)).error)
        assertNull(asked)
        library.put("p.html", "<p>")
        assertFalse(box().run(call("""{"path":"p.html","code":"return 1"}""")).error)
        assertEquals("return 1", asked!!.code)
    }

    @Test fun neverCallsAStopAnEnd() {
        end = Ended(null, "", late = true)
        box().run(call("""{"path":"main.py","seconds":3}""")).let { assertTrue(it.error); assertTrue(it.text, "Stopped after 3 seconds" in it.text && "Exit code" !in it.text) }
        end = Ended(null, "", trouble = "No WebView.")
        box().run(call("""{"path":"main.py"}""")).let { assertTrue(it.error); assertTrue("did not run to an end: No WebView." in it.text) }
        end = Ended(1, "x".repeat(50_000))
        box().run(call("""{"path":"main.py"}""")).let { assertTrue(it.error); assertTrue(it.text.length < 15_000 && "characters left out" in it.text) }
    }

    @Test fun keepsFilesOnlyWhenTold() {
        end = Ended(0, "", files = mapOf("out.txt" to "made", "bad.json" to "{", "x.exe" to "z", "main.py" to "print(2)"), gone = listOf("data/a.csv"))
        val (turn) = agent(use(call("""{"path":"main.py"}""")), use(call("""{"path":"main.py","keep":true}""")), bye).let { listOf(it.first) }
        val t = turn(Mode.AUTO)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf("run_code"), gate.asks)
        assertEquals(mapOf("out.txt" to null, "main.py" to "print(1)"), t.changes.associate { it.path to it.before })
        assertEquals("made", library.open(library.at("out.txt")!!))
        assertEquals("print(2)", library.open(library.at("main.py")!!))
        assertNull(library.at("x.exe")); assertNull(library.at("bad.json"))
        assertNotNull("a program never deletes in the project", library.at("data/a.csv"))
        val texts = t.notes.flatMap { it.parts }.filterIsInstance<Part.Result>().map { it.text }
        assertTrue(texts[0], "in its copy only: out.txt" in texts[0])
        assertTrue(texts[1], "Saved in the project: out.txt, main.py" in texts[1] && "bad.json" in texts[1].substringAfter("Not saved") && "use delete_file" in texts[1])
    }

    @Test fun someoneElsesWorkIsNotWrittenOver() {
        end = Ended(0, "", files = mapOf("main.py" to "print(3)"))
        during = { library.put("main.py", "print('theirs')") }
        val t = agent(use(call("""{"path":"main.py","keep":true}""")), bye).first(Mode.AUTO)
        assertEquals("print('theirs')", library.open(library.at("main.py")!!))
        assertTrue(t.changes.isEmpty())
    }

    /** The person's own check: what it finds goes back to the model, which repairs it, and it runs again. */
    private fun watched(ends: List<Ended>, mode: Mode, after: String?, vararg answers: Answer): Triple<Turn, List<Request>, Int> {
        val left = ends.toMutableList(); var runs = 0
        val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended { assertEquals("check.py", program.path); runs++; return left.removeAt(0) } }
        val seen = mutableListOf<Request>()
        val brain = object : Brain { override val name = "m"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit) = answers[seen.size].also { seen += Request(request.system, request.notes.toList(), request.tools, request.level) } }
        val t = Agent(brain, box(lab), gate, Guide(Lang.EN, ""), { null }, after = after) {}.run(Turn("t", "go", 1, mode, Level.AUTO, "m"), emptyList(), listOf(Part.Text("go")), Halt())
        return Triple(t, seen, runs)
    }
    private val good = Ended(0, "ok"); private val red = Ended(1, "AssertionError: 3 != 4")
    private fun write(text: String) = use(call("""{"path":"note.md","text":"$text"}""", "write_file"))

    @Test fun thePersonsCheckRunsAfterTheWork() {
        library.put("check.py", "assert True")
        val (t, seen, runs) = watched(listOf(red, good), Mode.AUTO, "check.py", write("a"), bye, write("b"), bye)
        assertEquals(End.DONE, t.end); assertEquals(2, runs); assertEquals(4, seen.size)
        assertTrue("the app itself runs check.py" in seen[0].system)
        val told = seen[2].notes.last()
        assertFalse(told.mine); assertTrue(told.text, "It failed" in told.text && "3 != 4" in told.text)
        seen.zipWithNext { x, y -> assertEquals(x.notes, y.notes.take(x.notes.size)) }
        t.notes.zipWithNext { a, b -> assertNotEquals(a.mine, b.mine) }
        assertEquals(listOf("write_file", "run_code", "write_file", "run_code"), t.blocks.filterIsInstance<Block.Did>().map { it.name })
        assertEquals(listOf(State.DONE, State.FAILED, State.DONE, State.DONE), t.blocks.filterIsInstance<Block.Did>().map { it.state })
    }

    @Test fun thePersonsCheckNeverClaimsMoreThanItSaw() {
        library.put("check.py", "assert False")
        // Nothing was changed, nothing is run. Without the file, or without the wish, nothing is run either.
        assertEquals(0, watched(emptyList(), Mode.AUTO, "check.py", bye).third)
        assertEquals(0, watched(emptyList(), Mode.AUTO, null, write("x"), bye).third)
        assertEquals(0, watched(emptyList(), Mode.AUTO, "gone.py", write("y"), bye).third)
        // The model gives up: it is said that the end is not sure.
        watched(listOf(red), Mode.AUTO, "check.py", write("z"), bye, bye).let { (t, _, runs) -> assertEquals(End.UNSURE, t.end); assertEquals(1, runs) }
        // It goes on failing: four looks and no more.
        watched(listOf(red, red, red, red), Mode.AGENT, "check.py", write("1"), bye, write("2"), bye, write("3"), bye, write("4"), bye).let { (t, _, runs) -> assertEquals(End.UNSURE, t.end); assertEquals(4, runs) }
        val kept = mutableMapOf<String, String>(); Choices(after = mapOf("default" to "a/check.py", "r 1" to "t.js")).write { k, v -> kept[k] = v }
        assertEquals(mapOf("default" to "a/check.py", "r 1" to "t.js"), Choices.read(kept::get).after)
        assertEquals(emptyMap<String, String>(), Choices.read { if (it == "after") "x\tnotes.md\n\ty.py\nz" else null }.after)
    }

    @Test fun aPlanMayRunButNotKeep() {
        end = Ended(0, "", files = mapOf("out.txt" to "made"))
        val t = agent(use(call("""{"path":"main.py","keep":true}""")), use(call("""{"path":"main.py"}""")), bye).first(Mode.PLAN)
        assertEquals(listOf(true, false), t.notes.flatMap { it.parts }.filterIsInstance<Part.Result>().map { it.error })
        assertNull(library.at("out.txt"))
        assertTrue(gate.asks.isEmpty())
    }

    @Test fun picturesAreShownAndSeen() {
        end = Ended(0, "", pictures = listOf(byteArrayOf(1), byteArrayOf(2)))
        val kept = mutableListOf<ByteArray>()
        val (turn, seen) = agent(use(call("""{"path":"main.py"}""")), bye, kept = kept)
        val t = turn(Mode.AUTO)
        assertEquals(2, kept.size)
        assertEquals(2, t.shots.size)
        assertEquals(2, seen[1].notes.single { n -> n.parts.any { it is Part.Result } }.parts.count { it is Part.Picture })
        assertTrue(seen[0].system, "run_code" in seen[0].system)
        // Stored with the chat, sent again with the next message, and only named after that.
        assertEquals(t.shots, decodeTalk("x", Talk("x", "p", turns = listOf(t)).encode()).turns[0].shots)
        assertEquals(2, Agent.history(listOf(t)).flatMap { it.parts }.count { it is Part.Picture })
        val later = Agent.history(listOf(t, Turn("n", "and now?", 1, Mode.AUTO, Level.AUTO, "m", blocks = listOf(Block.Said("ok")), end = End.DONE))).flatMap { it.parts }
        assertTrue(later.none { it is Part.Picture })
        assertEquals(2, later.count { it is Part.Text && it.text.startsWith("(Picture ") })
    }

    @Test fun aBigProjectIsCutNotRefused() {
        repeat(12) { library.put("n$it.txt", "x".repeat(40_000)) }
        val (files, left) = copies(library, "data/a.csv")
        assertEquals("data/a.csv", files.keys.first())
        assertEquals(0, left)
    }

    @Test fun knowsLanguages() {
        assertEquals(Language.PYTHON, Language.of("Python"))
        assertEquals(Language.TYPESCRIPT, Language.file("a/b.ts"))
        assertEquals(Language.PAGE, Language.file("i.html"))
        assertNull(Language.of("")); assertNull(Language.file("Makefile")); assertNull(Language.of("kotlin"))
    }

    @Test fun aPageKeepsItsLines() {
        assertEquals("<!doctype html>H\n<p>", first("<!doctype\nhtml><p>", "H"))
        assertTrue(closed("<p>").startsWith("<!doctype html>$CLOSED<p>"))
    }
}
