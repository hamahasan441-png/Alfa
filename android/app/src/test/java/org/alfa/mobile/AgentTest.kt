package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The engine against a scripted model and the real tools. */
class AgentTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var library: Library
    private lateinit var memory: Memories
    private var allow = true
    private val asked = mutableListOf<String>()
    private var spent = 0L

    @Before fun open() { library = Library(File(folder.root, "library")); memory = Memories(File(folder.root, "memory")) }

    private class Script(vararg steps: (Request) -> Answer) : Brain {
        override val name = "script"
        val left = steps.toMutableList()
        val seen = mutableListOf<Request>()
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            seen += Request(request.system, request.notes.toList(), request.tools, request.level)
            val a = left.removeAt(0)(request)
            a.note.parts.forEach { if (it is Part.Text) hear(Heard.Word(it.text)) else if (it is Part.Call) hear(Heard.Calling(it.name)) }
            return a
        }
    }
    private fun say(text: String, why: Why = Why.DONE) = { _: Request -> Answer(Note(true, listOf(Part.Text(text))), why, Used(10, 5)) }
    private var n = 0
    private fun call(name: String, args: String = "{}") = Part.Call("c${n++}", name, JsonParser.parseString(args).asJsonObject)
    private fun use(vararg calls: Part.Call) = { _: Request -> Answer(Note(true, calls.toList()), Why.TOOLS, Used(10, 5)) }
    private val gate = object : Gate {
        override fun allow(call: Part.Call, about: String, halt: Halt): Boolean { asked += "${call.name} $about"; return allow }
        override fun spend(used: Used) { spent += used.all }
    }
    private fun run(brain: Brain, mode: Mode = Mode.AUTO, before: List<Turn> = emptyList(), halt: Halt = Halt(), show: (Turn) -> Unit = {}): Turn =
        Agent(brain, Toolbox(library, memory, "default", null), gate, Guide(Lang.EN, "demo", "Be brief", listOf("likes tea")), { null }, show = show)
            .run(Turn("t", "do it", 0, mode, Level.AUTO, "m"), before, listOf(Part.Text("do it")), halt)

    /** Every call has its result in the very next note, which is what both protocols demand. */
    private fun paired(notes: List<Note>) = notes.forEachIndexed { i, note ->
        if (note.calls.isNotEmpty()) assertEquals(note.calls.map { it.id }, notes[i + 1].parts.filterIsInstance<Part.Result>().map { it.id })
    }

    @Test fun worksThroughToolsAndReportsWhatChanged() {
        val b = Script(use(call("write_file", """{"path":"a.md","text":"one"}"""), call("list_files")), use(call("edit_file", """{"path":"a.md","old":"one","new":"two"}""")), say("Done."))
        val t = run(b)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(Change("a.md", null, "two")), t.changes)
        assertEquals("Done.", t.answer)
        assertEquals(listOf(State.DONE, State.DONE, State.DONE), t.blocks.filterIsInstance<Block.Did>().map { it.state })
        assertEquals(Used(30, 15), t.used)
        assertEquals(45, spent)
        paired(t.notes)
        for (part in listOf("demo", "Be brief", "likes tea")) assertTrue(part in b.seen[0].system)
        // Append-only: each request begins with exactly the one before it.
        b.seen.zipWithNext { x, y -> assertEquals(x.notes, y.notes.take(x.notes.size)); assertEquals(x.system, y.system) }
    }

    @Test fun modesDecideWhatMayBeTouched() {
        val chat = Script(say("hi"))
        run(chat, Mode.CHAT)
        assertEquals(emptyList<Tool>(), chat.seen[0].tools)
        val plan = Script(use(call("write_file", """{"path":"a.md","text":"x"}""")), say("1. …"))
        val t = run(plan, Mode.PLAN)
        assertTrue(plan.seen[0].tools.none { it.changes })
        assertEquals(State.FAILED, t.blocks.filterIsInstance<Block.Did>().single().state)
        assertEquals(emptyList<Entry>(), library.state().entries)
    }

    @Test fun refusalLeavesTheFileAlone() {
        library.put("a.md", "keep")
        allow = false
        val t = run(Script(use(call("delete_file", """{"path":"a.md"}""")), say("You did not allow it.")))
        assertEquals(listOf("delete_file a.md"), asked)
        assertEquals("keep", library.open(library.at("a.md")!!))
        assertEquals(State.REFUSED, t.blocks.filterIsInstance<Block.Did>().single().state)
        assertEquals(emptyList<Change>(), t.changes)
    }

    @Test fun aQuestionEndsTheTurn() {
        val t = run(Script(use(call("ask_person", """{"question":"Which?","choices":["A","B"]}"""))))
        assertEquals(End.ASKED, t.end)
        assertEquals(Block.Question("Which?", listOf("A", "B")), t.blocks.last())
        paired(t.notes)
    }

    @Test fun repeatingAndEndlessWorkStops() {
        val same = Script(*Array(5) { use(call("list_files")) }, say("stuck"))
        assertEquals(listOf(State.DONE, State.DONE, State.DONE, State.FAILED, State.FAILED), run(same).blocks.filterIsInstance<Block.Did>().map { it.state })
        val endless = Script(*Array(40) { i -> { r: Request -> if ("Use no more tools" in r.notes.last().text) say("half done")(r) else use(call("search_files", """{"query":"$i"}"""))(r) } })
        val t = run(endless)
        assertEquals(End.LIMIT, t.end)
        assertEquals("half done", t.answer)
    }

    @Test fun agentGoesOnWhileItsPlanIsOpen() {
        fun plan(state: String) = call("set_plan", """{"steps":[{"text":"write","state":"$state"}]}""")
        val b = Script(use(plan("doing")), say("ok"), use(plan("done")), say("finished"))
        val t = run(b, Mode.AGENT)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(Step("write", State.DONE)), t.plan)
        assertTrue("open steps" in b.seen[2].notes.last().text)
        val never = run(Script(use(plan("doing")), say("a"), say("b"), say("c")), Mode.AGENT)
        assertEquals(End.UNSURE, never.end)
    }

    @Test fun metaChecksWithFreshEyesAndFixes() {
        val b = Script(
            say("1. write a.md"),
            use(call("write_file", """{"path":"a.md","text":"half"}""")), say("made it"),
            use(call("read_file", """{"path":"a.md"}""")), use(call("verdict", """{"ok":false,"say":"a.md is half empty"}""")),
            use(call("write_file", """{"path":"a.md","text":"whole"}""")), say("fixed"),
            use(call("verdict", """{"ok":true,"say":"complete"}"""))
        )
        val t = run(b, Mode.META)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(Role.PLANNER, Role.WORKER, Role.CHECKER, Role.WORKER, Role.CHECKER), t.blocks.filterIsInstance<Block.Now>().map { it.role })
        assertTrue(b.seen[0].tools.none { it.changes })
        assertTrue(b.seen[3].tools.none { it.changes } && Toolbox.VERDICT in b.seen[3].tools)
        assertEquals("the checker sees only the request and the report", 1, b.seen[3].notes.size)
        assertTrue("half empty" in b.seen[5].notes.last().text)
        assertEquals(listOf(Change("a.md", null, "whole")), t.changes)
        paired(t.notes)
    }

    @Test fun metaIsUnsureWithoutAVerdict() {
        val t = run(Script(say("plan"), say("did nothing"), say("looks fine to me")), Mode.META)
        assertEquals(End.UNSURE, t.end)
    }

    @Test fun cutOffCallsNeverRun() {
        val cut = { _: Request -> Answer(Note(true, listOf(call("write_file", """{"path":"a.md","text":"par"}"""))), Why.CUT, Used()) }
        val t = run(Script(cut, say("ok")))
        assertEquals(emptyList<Entry>(), library.state().entries)
        paired(t.notes)
        assertEquals(End.DONE, t.end)
    }

    @Test fun failuresAndStopsAreEndsToo() {
        val t = run(Script({ throw Trouble(Trouble.Kind.KEY, "no") }))
        assertEquals(End.FAILED, t.end)
        assertEquals(Trouble.Kind.KEY, t.trouble!!.kind)
        val halt = Halt()
        val stopped = run(Script({ r -> use(call("write_file", """{"path":"a.md","text":"x"}"""), call("list_files"))(r) }), halt = halt) { if (it.changes.isNotEmpty()) halt.stop() }
        assertEquals(End.STOPPED, stopped.end)
        // The next turn still gives the model a whole conversation.
        val next = Script(say("fine"))
        run(next, before = listOf(stopped))
        paired(next.seen[0].notes)
    }

    @Test fun oldTurnsLoseProviderFormAndShrink() {
        val raw = JsonArray().apply { add(JsonObject()) }
        fun turn(size: Int, sample: Boolean = false) = Turn("x", "ask", 0, Mode.AUTO, Level.AUTO, "", sample = sample, notes = listOf(
            Note(false, listOf(Part.Text("ask"))), Note(true, listOf(Part.Call("1", "read_file", JsonObject())), raw, "p"),
            Note(false, listOf(Part.Result("1", "read_file", "z".repeat(size), false))), Note(true, listOf(Part.Text("answer")), raw, "p")))
        val notes = Agent.history(listOf(turn(3000), turn(10), turn(10, sample = true)), room = 2000)
        assertTrue(notes.all { it.raw == null })
        assertEquals(6, notes.size) // the long one in brief, the short one whole, the sample not at all
        assertEquals("answer", notes[1].text)
        paired(notes)
    }

    @Test fun whatNeverGotAnAnswerIsStillRemembered() {
        fun texts(vararg t: Turn) = Agent.history(t.toList()).map { it.text }
        val asked = run(Script(use(call("ask_person", """{"question":"Which colour?","choices":["Red"]}"""))), Mode.META)
        assertEquals(End.ASKED, asked.end)
        assertEquals(listOf("do it", "Which colour?"), texts(asked))
        val failed = run(Script({ throw Trouble(Trouble.Kind.OFFLINE) }))
        assertEquals(listOf("do it", "(no answer)"), texts(failed))
        assertTrue(texts(run(Script(say("no", Why.REFUSED)))).isEmpty())
    }

    @Test fun anAnswerCutOffAgainAndAgainIsNotCalledDone() {
        val cut = say("part", Why.CUT)
        assertEquals(End.LIMIT, run(Script(cut, cut, cut, cut)).end)
        assertEquals(End.FAILED, run(Script({ Answer(Note(true, emptyList()), Why.DONE, Used(1, 0)) })).end)
    }

    @Test fun theSampleRunsOnTheRealEngine() {
        for (l in Lang.entries) {
            val t = run(Demo(l, 0))
            assertEquals(End.DONE, t.end)
            assertEquals(1, t.changes.size)
            assertTrue(undo(library, t.changes.single()))
            assertEquals(End.DONE, run(Demo(l, 0), Mode.CHAT).end)
            assertEquals(End.DONE, run(Demo(l, 0), Mode.PLAN).end)
        }
        assertEquals(emptyList<Entry>(), library.state().entries)
    }

    @Test fun toolErrorsSayWhatToDo() {
        val box = Toolbox(library, memory, "default", null)
        fun run(name: String, args: String) = box.run(call(name, args))
        assertTrue(run("read_file", "{}").error)
        assertTrue("Missing: path" in run("read_file", "{}").text)
        assertTrue(run("web_search", """{"query":"x"}""").error)
        assertTrue(run("write_file", """{"path":"../a.md","text":"x"}""").error)
        assertTrue(run("write_file", """{"path":"a.json","text":"{"}""").error)
        assertEquals(emptyList<Entry>(), library.state().entries)
        run("write_file", """{"path":"a.md","text":"x x"}""")
        assertTrue("2 times" in run("edit_file", """{"path":"a.md","old":"x","new":"y"}""").text)
        assertFalse(run("edit_file", """{"path":"a.md","old":"x","new":"y","all":true}""").error)
        assertTrue("1\ty y" in run("read_file", """{"path":"a.md"}""").text)
        run("remember", """{"text":"likes tea"}""")
        assertEquals(listOf("likes tea"), memory.all("default"))
    }

    @Test fun arithmeticIsExact() {
        assertEquals("0.3", calculate("0.1 + 0.2"))
        assertEquals("14", calculate("2+3*4"))
        assertEquals("-4", calculate("-2^2"))
        assertEquals("512", calculate("2^3^2"))
        assertEquals("25", calculate("(١٢٫٥ × ٢)"))
        for (bad in listOf("", "1/0", "2+", "(1", "1 2)", "x")) assertThrows(bad, IllegalArgumentException::class.java) { calculate(bad) }
    }
}
