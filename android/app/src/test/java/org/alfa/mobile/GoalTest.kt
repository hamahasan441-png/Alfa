package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/** A goal is reached when programs say so, and not when a model does. */
class GoalTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var library: Library
    private lateinit var memory: Memories
    private val ran = CopyOnWriteArrayList<Program>()
    /** A program is "need WORD": it ends well when app.py holds that word. Any other ends well. */
    private val lab = object : Lab {
        override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended {
            halt.check()
            ran += program
            val want = program.code.orEmpty().split(' ').takeIf { it.size == 2 && it[0] == "need" }?.get(1) ?: return Ended(0, "ok")
            return if (want in program.files["app.py"].orEmpty()) Ended(0, "ok") else Ended(1, "$want is missing")
        }
    }
    private var spend: () -> Unit = {}
    private val asks = CopyOnWriteArrayList<String>()
    private var allow = true
    private val gate = object : Gate {
        override fun allow(call: Part.Call, about: String, halt: Halt): Boolean { asks += "${call.name} $about"; return allow }
        override fun spend(used: Used) { if (used.all == 0L) spend() }
    }

    @Before fun start() { library = ProjectStore(folder.newFolder("p")).let { it.library(it.state().active) }; memory = Memories(folder.newFolder("m")) }

    /** Who asks is known by the instructions; each has a list of answers of its own. */
    private inner class Cast(vararg parts: Pair<String, List<(Request) -> Answer>>, override val name: String = "m") : Brain {
        val left = parts.associate { (who, steps) -> who to java.util.Collections.synchronizedList(steps.toMutableList()) }
        val seen = CopyOnWriteArrayList<Pair<String, Request>>()
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            halt.check()
            val s = request.system
            val who = when { "Right now you plan" in s -> "plan"; "one round of it" in s -> "work"; "You are a checker and" in s -> "check"; "no longer gets anywhere" in s -> "review"; "has ended and they" in s -> "end"; "You are one of several helpers" in s -> "help"; else -> "lead" }
            seen += who to Request(request.system, request.notes.toList(), request.tools, request.level)
            val a = synchronized(this) { left.getValue(who).let { if (it.size > 1) it.removeAt(0) else it[0] } }(request)
            a.note.parts.forEach { if (it is Part.Text) hear(Heard.Word(it.text)) }
            return a
        }
        fun of(who: String) = seen.filter { it.first == who }.map { it.second }
    }
    private val n = AtomicInteger()
    private fun use(name: String, args: String): (Request) -> Answer = { _ -> Answer(Note(true, listOf(Part.Call("c${n.incrementAndGet()}", name, JsonParser.parseString(args) as JsonObject))), Why.TOOLS, Used(10, 5)) }
    private fun say(text: String): (Request) -> Answer = { _ -> Answer(Note(true, listOf(Part.Text(text))), Why.DONE, Used(10, 5)) }
    private fun write(text: String) = use("write_file", """{"path":"app.py","text":"$text"}""")
    private fun proofs(vararg words: String) = use("set_proofs", """{"proofs":[${words.joinToString { """{"text":"has $it","language":"python","code":"need $it"}""" }}]}""")
    private val right = listOf(use("run_code", """{"language":"python","code":"import app"}"""), use("verdict", """{"ok":true,"say":"right"}"""))

    private fun run(brain: Brain, mode: Mode = Mode.GOAL, goal: Goal? = null, ultra: Boolean = false, halt: Halt = Halt(), lab: Lab? = this.lab, team: ((Sort) -> Brain)? = null, show: (Turn) -> Unit = {}) =
        Agent(brain, Toolbox(library, memory, "default", null, null, lab), gate, Guide(Lang.EN, ""), { null }, team = team ?: { brain.another() }, show = show)
            .run(Turn("t", "make it", 0, mode, Level.NORMAL, "m", goal = goal, ultra = ultra), emptyList(), listOf(Part.Text("make it")), halt)
    private fun last(r: Request) = r.notes.last().parts.joinToString { if (it is Part.Result) it.text else (it as? Part.Text)?.text.orEmpty() }
    private fun app() = library.at("app.py")?.let { library.open(it) }

    @Test fun goesOnUntilProgramsProveIt() {
        val b = Cast("plan" to listOf(proofs("one", "two"), say("The plan")), "work" to listOf(write("one"), say("first part"), write("one two"), say("second part")), "check" to right + right, "end" to listOf(say("Reached")))
        val stages = mutableSetOf<Stage>()
        val t = run(b) { it.goal?.let { g -> stages += g.stage } }
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(true, true), t.goal!!.proofs.map { it.ok })
        assertTrue(t.goal!!.confirmed && !t.goal!!.revised)
        assertEquals(Stage.entries.toSet(), stages)
        assertEquals(listOf(Block.Round(1, 1, 2), Block.Round(2, 2, 2)), t.blocks.filterIsInstance<Block.Round>())
        assertEquals("Reached", t.answer)
        assertEquals(true, t.tried)
        assertTrue("FAILS] has one" in last(b.of("plan")[1]))
        // Each round begins afresh, with how things stand and what came before.
        val second = b.of("work")[2]
        assertEquals(1, second.notes.size)
        assertTrue(last(second), "1. [holds] has one" in last(second) && "two is missing" in last(second) && "first part" in last(second) && "make it" in last(second))
        assertTrue(Toolbox.PROOFS !in second.tools && Toolbox.ASK !in second.tools)
        // The chat remembers the report, not every step of every round.
        assertEquals(2, t.notes.size)
    }

    @Test fun aWorseRoundIsTakenBack() {
        library.put("app.py", "one")
        val b = Cast("plan" to listOf(proofs("one", "two"), say("p")), "work" to listOf(write("nothing"), say("broke it"), { r -> assertTrue("taken back" in last(r)); use("read_file", """{"path":"app.py"}""")(r) }, write("one two"), say("ok")), "check" to right + right, "end" to listOf(say("Reached")))
        val t = run(b)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(Block.Round(1, 0, 2, back = true), Block.Round(2, 2, 2)), t.blocks.filterIsInstance<Block.Round>())
        assertEquals(listOf(Change("app.py", "one", "one two")), t.changes)
    }

    @Test fun stopsWhenNothingMoves() {
        val b = Cast("plan" to listOf(proofs("two"), say("p")), "work" to listOf(say("tried")), "review" to listOf(say("The conditions are right")), "end" to listOf({ r -> assertTrue("0 of 1" in last(r)); say("Not reached")(r) }))
        val t = run(b)
        assertEquals(End.UNSURE, t.end)
        assertEquals(6, t.goal!!.rounds)
        assertEquals(1, b.of("review").size)
        assertFalse(t.goal!!.revised)
        assertEquals("Not reached", t.answer)
    }

    @Test fun aMistakenConditionIsPutRightOnceAndTold() {
        val b = Cast("plan" to listOf(proofs("impossible"), say("p")), "work" to listOf(write("one"), say("done"), say("done")), "review" to listOf(proofs("one"), say("The program was wrong")), "check" to right + right, "end" to listOf(say("Reached")))
        val t = run(b)
        assertEquals(End.DONE, t.end)
        assertTrue(t.goal!!.revised)
    }

    @Test fun checkersCanStillObject() {
        val no = listOf(use("run_code", """{"language":"python","code":"import app"}"""), use("verdict", """{"ok":false,"say":"an empty list breaks it"}"""))
        val checks = object { var round = 0 }
        val b = Cast("plan" to listOf(proofs("one"), say("p")), "work" to listOf(write("one"), say("a"), { r -> assertTrue("an empty list breaks it" in last(r)); checks.round = 1; write("one better")(r) }, say("b")),
            "check" to listOf { r -> (if (checks.round == 0) no else right)[if (r.notes.size == 1) 0 else 1](r) }, "end" to listOf(say("Reached")))
        val t = run(b)
        assertEquals(End.DONE, t.end)
        assertEquals("one better", app())
        assertEquals(listOf(false, true), t.blocks.filterIsInstance<Block.Team>().map { it.members.all { m -> m.good == true } })
    }

    @Test fun aLimitEndsItAndSaysHowFarItCame() {
        val b = Cast("plan" to listOf(proofs("one", "two"), say("p")), "work" to listOf(write("one"), { _ -> throw Trouble(Trouble.Kind.CAP) }))
        val t = run(b)
        assertEquals(End.LIMIT, t.end)
        assertEquals(Trouble.Kind.CAP, t.trouble!!.kind)
        assertEquals(listOf(true, false), t.goal!!.proofs.map { it.ok })
        // Going on starts from there, without planning again.
        val more = Cast("work" to listOf({ r -> assertTrue("[holds] has one" in last(r) && "the goal" in last(r)); write("one two")(r) }, say("ok")), "check" to right + right, "end" to listOf(say("Reached")))
        val u = run(more, goal = t.goal!!.copy(text = "the goal").stale())
        assertEquals(End.DONE, u.end)
        assertEquals(2, u.goal!!.rounds)
    }

    @Test fun aStopOrACrashLeavesNoOldProof() {
        val halt = Halt()
        val b = Cast("plan" to listOf(proofs("one"), say("p")), "work" to listOf(write("one"), { _ -> halt.stop(); throw Stopped() }))
        val t = run(b, halt = halt)
        assertEquals(End.STOPPED, t.end)
        assertEquals(listOf<Boolean?>(null), t.goal!!.proofs.map { it.ok })
        val g = Goal("g", listOf(Proof("x", Language.PAGE, "a.html", "return 1", false, "no"), Proof("y", ok = true)), 3, Stage.WORK, listOf("one"), revised = true)
        val full = Turn("t", "a", 1, Mode.GOAL, Level.AUTO, "m", end = End.LIMIT, goal = g, tried = false, blocks = listOf(Block.Round(1, 0, 2, true), Block.Team("i", "T", listOf(Member(Job("n", Sort.CHECK, "", "a"), State.DONE, model = "other")))))
        assertEquals(full, decodeTalk("x", Talk("x", "p", turns = listOf(full)).encode()).turns.single())
        // The app was closed while it worked.
        val cut = decodeTalk("x", Talk("x", "p", turns = listOf(full.copy(end = End.RUNNING))).encode()).turns.single()
        assertEquals(End.STOPPED, cut.end)
        assertEquals(listOf<Boolean?>(null, null), cut.goal!!.proofs.map { it.ok })
    }

    @Test fun aQuestionIsNoGoalAndAskingComesFirst() {
        val t = run(Cast("plan" to listOf(say("Four"))))
        assertEquals(End.DONE, t.end)
        assertNull(t.goal)
        val q = run(Cast("plan" to listOf(use("ask_person", """{"question":"Which?","choices":["A","B"]}"""))))
        assertEquals(End.ASKED, q.end)
        assertEquals("make it", q.goal!!.text)
        val none = run(Cast("plan" to listOf(use("set_plan", """{"steps":[{"text":"a","state":"waiting"}]}"""), say("I will"), say("I will"))))
        assertEquals("a plan without proof is not done", End.UNSURE, none.end)
    }

    @Test fun conditionsAreTriedWhenTheyAreSet() {
        library.put("app.py", "one")
        val b = Cast("plan" to listOf(use("set_proofs", """{"proofs":[{"text":"x","language":"ruby","code":"p 1"}]}"""), proofs("one"), { r -> assertTrue(last(r), "none of them can show" in last(r)); proofs("two")(r) }, say("p")), "work" to listOf(write("one two"), say("ok")), "check" to right + right, "end" to listOf(say("Reached")))
        val t = run(b)
        assertTrue("without a language that runs here" in last(b.of("plan")[1]))
        assertEquals(End.DONE, t.end)
        // Nothing can run at all: then it ends at once, and says why.
        val broken = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit) = Ended(null, "", trouble = "Python did not start. Updating Android System WebView may help.") }
        val f = run(Cast("plan" to listOf(proofs("one"), say("p"))), lab = broken)
        assertEquals(End.FAILED, f.end)
        assertTrue("WebView" in f.trouble!!.say)
    }

    @Test fun withoutAnEngineCheckersDecide() {
        val b = Cast("plan" to listOf(use("set_proofs", """{"proofs":[{"text":"reads well"}]}"""), say("p")), "work" to listOf(use("write_file", """{"path":"a.md","text":"x"}"""), say("ok")), "check" to listOf(use("verdict", """{"ok":true,"say":"right"}""")), "end" to listOf(say("Done")))
        val t = run(b, lab = null)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(true), t.goal!!.proofs.map { it.ok })
        assertNull("nothing here can run, so nothing is claimed about it", t.tried)
    }

    private fun ways(vararg w: String, proof: String = ""","language":"python","code":"need two"""") = use("try_ways", """{"title":"T","ask":"solve it"$proof,"ways":[${w.joinToString { """{"name":"$it","ask":"way $it"}""" }}]}""")
    private val builder: (Request) -> Answer = { r ->
        val name = Regex("like this: way (\\w+)").find(r.notes.first().text)!!.groupValues[1]
        if (r.notes.size == 1) write(if (name == "good") "one two" else "only $name")(r) else say("built $name")(r)
    }

    @Test fun waysStayApartAndOnlyOneThatPassedIsTaken() {
        library.put("app.py", "one")
        val b = Cast("lead" to listOf(ways("good", "bad"),
            { r -> assertEquals("one", app()); assertTrue(last(r), "## good: your program ended well" in last(r) && "## bad: your program FAILED" in last(r) && "+only bad" in last(r)); use("keep_way", """{"name":"bad"}""")(r) },
            { r -> assertTrue("failed on that way" in last(r)); use("keep_way", """{"name":"good"}""")(r) },
            { r -> assertTrue("Taken over: app.py" in last(r)); use("run_helpers", """{"title":"C","jobs":[{"name":"c","kind":"check","role":"r","ask":"look"}]}""")(r) }, say("Done")),
            "help" to listOf(builder), "check" to right)
        val t = run(b, Mode.AUTO, ultra = true)
        assertEquals(End.DONE, t.end)
        assertEquals("one two", app())
        assertEquals(listOf(Change("app.py", "one", "one two")), t.changes)
        assertEquals("only what is taken over is asked for", listOf("write_file app.py"), asks.toList())
        assertEquals(listOf(true, false), t.blocks.filterIsInstance<Block.Team>().first().members.map { it.good })
        assertEquals(true, t.tried)
    }

    @Test fun takingOverNeedsPermissionAndUnchangedFiles() {
        library.put("app.py", "one")
        allow = false
        run(Cast("lead" to listOf(ways("good", "bad"), use("keep_way", """{"name":"good"}"""), { r -> assertTrue("did not allow" in last(r)); allow = true; library.put("app.py", "theirs"); use("keep_way", """{"name":"good"} """)(r) }, { r -> assertTrue(last(r), "changed in the project meanwhile" in last(r)); say("ok")(r) }), "help" to listOf(builder)), Mode.AUTO, ultra = true)
        assertEquals("theirs", app())
    }

    @Test fun anOpinionIsNoProof() {
        // The checker is sent back once to try it; the leader once more when nobody did.
        val check = listOf(use("verdict", """{"ok":true,"say":"looks fine"}"""))
        val b = Cast("lead" to listOf(write("x"), use("run_helpers", """{"title":"C","jobs":[{"name":"c","kind":"check","role":"r","ask":"look"}]}"""), say("Done")), "check" to check)
        val t = run(b, Mode.AUTO, ultra = true)
        assertTrue("Not yet" in last(b.of("check")[1]))
        assertEquals(End.UNSURE, t.end)
        assertEquals(false, t.tried)
        assertTrue(b.of("lead").any { "nobody has run them" in last(it) })
        // A program that has nothing to do with the change proves nothing.
        library.remove(library.at("app.py")!!)
        assertEquals(false, run(Cast("lead" to listOf(write("y"), use("run_code", """{"language":"python","code":"print(1)"}"""), say("ok")))  , Mode.AUTO).tried)
        assertEquals(true, run(Cast("lead" to listOf(write("z"), use("run_code", """{"path":"app.py"}"""), say("ok"))), Mode.AUTO).tried)
    }

    @Test fun helpersMayHaveAModelOfTheirOwn() {
        val other = Cast("check" to right, name = "judge")
        val b = Cast("lead" to listOf(write("x"), use("run_helpers", """{"title":"C","jobs":[{"name":"c","kind":"check","role":"r","ask":"look"},{"name":"d","kind":"read","role":"r","ask":"look"}]}"""), say("Done")), "help" to listOf(say("seen")))
        val t = run(b, Mode.AUTO, ultra = true, team = { if (it == Sort.CHECK) other else b })
        assertEquals(End.DONE, t.end)
        assertEquals(listOf("judge", ""), t.blocks.filterIsInstance<Block.Team>().single().members.map { it.model })
        assertEquals(2, other.seen.size)
    }

    @Test fun aCopyLeavesTheFilesAlone() {
        library.put("a.md", "a"); library.put("b.md", "b")
        val x = Aside(library)
        assertEquals("a", x.put("a.md", "2")); assertNull(x.put("new/c.md", "c")); x.remove(x.at("b.md")!!)
        assertEquals(listOf("a.md", "new/c.md"), x.entries().map { it.path })
        assertNull(x.at("b.md"))
        assertEquals("2", x.open(x.at("./a.md")!!))
        assertEquals(listOf("a.md", "b.md"), library.entries().map { it.path })
        assertEquals(listOf(Change("a.md", "a", "2"), Change("new/c.md", null, "c"), Change("b.md", "b", null)), x.changes())
        for (bad in listOf("../x.md", "a//b.md")) assertThrows(IllegalArgumentException::class.java) { x.put(bad, "x") }
        assertThrows(DocumentError::class.java) { x.put("x.json", "{") }
    }

    @Test fun choicesAreKept() {
        val kept = HashMap<String, String>()
        val c = Choices(cap = 500, minutes = 240, ways = false, helpers = mapOf(Sort.CHECK to "openai|gpt-x"))
        c.write { k, v -> kept[k] = v }
        assertEquals(c, Choices.read { kept[it] })
        kept["cap"] = "7"; kept["helper.READ"] = "nobody|x"
        assertEquals(2000, Choices.read { kept[it] }.cap)
        assertEquals(setOf(Sort.CHECK), Choices.read { kept[it] }.helpers.keys)
    }
}
