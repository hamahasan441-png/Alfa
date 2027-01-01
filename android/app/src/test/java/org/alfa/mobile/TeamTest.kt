package org.alfa.mobile

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Helpers that work at once, and everything that keeps them honest. */
class TeamTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var library: Library
    private lateinit var memory: Memories
    @Before fun open() { library = Library(File(folder.root, "library")); memory = Memories(File(folder.root, "memory")) }

    /** The leader answers from a list; a helper is known by its instructions and answers by its job. */
    private inner class Crew(val leader: MutableList<(Request) -> Answer>, val helper: (String, Request) -> Answer) : Brain {
        override val name = "crew"
        val asked = CopyOnWriteArrayList<String>()
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            halt.check()
            val job = request.notes.first().text
            if ("helpers on a larger task" !in request.system && "You are a checker and" !in request.system) return synchronized(leader) { leader.removeAt(0) }(request).also { a -> a.note.parts.forEach { if (it is Part.Text) hear(Heard.Word(it.text)) } }
            if (request.notes.size == 1) asked += job
            return helper(job, request)
        }
    }
    private val n = AtomicInteger()
    private fun call(name: String, args: String) = Part.Call("c${n.incrementAndGet()}", name, JsonParser.parseString(args).asJsonObject)
    private fun use(name: String, args: String) = Answer(Note(true, listOf(call(name, args))), Why.TOOLS, Used(10, 5))
    private fun say(text: String) = Answer(Note(true, listOf(Part.Text(text))), Why.DONE, Used(10, 5))
    private fun verdict(ok: Boolean) = use("verdict", """{"ok":$ok,"say":"${if (ok) "right" else "wrong: a.md"}"}""")
    private fun jobs(vararg j: Pair<String, String>) = """{"title":"Round","jobs":[${j.joinToString { (k, a) -> """{"name":"$a","kind":"$k","role":"Does $k","ask":"$a"}""" }}]}"""
    private val spent = java.util.concurrent.atomic.AtomicLong()
    private val gate = object : Gate { override fun allow(call: Part.Call, about: String, halt: Halt) = true; override fun spend(used: Used) { spent.addAndGet(used.all) } }
    private fun run(brain: Brain, flow: Flow? = null, mode: Mode = Mode.AUTO, old: Turn? = null, halt: Halt = Halt(), show: (Turn) -> Unit = {}) =
        Agent(brain, Toolbox(library, memory, "default", null), gate, Guide(Lang.EN, ""), { null }, flow, show = show).also { a -> old?.let(a::reuse) }
            .run(Turn("t", "do it", 0, mode, Level.NORMAL, "m", ultra = flow == null, flow = flow?.name.orEmpty()), emptyList(), listOf(Part.Text("do it")), halt)
    private fun teams(t: Turn) = t.blocks.filterIsInstance<Block.Team>()

    @Test fun helpersWorkAtOnceAndAreCounted() {
        val together = CountDownLatch(3)
        val levels = CopyOnWriteArrayList<Level>()
        val b = Crew(mutableListOf({ _ -> use("run_helpers", jobs("read" to "x", "read" to "y", "read" to "z")) }, { r ->
            val told = r.notes.last().parts.filterIsInstance<Part.Result>().single().text
            assertTrue(told, told.indexOf("report x") < told.indexOf("report y") && "## z (read): done" in told)
            say("Done")
        })) { job, r -> levels += r.level; together.countDown(); check(together.await(5, TimeUnit.SECONDS)); assertTrue(r.tools.none { it.changes || it == Toolbox.HELPERS || it == Toolbox.ASK }); say("report $job") }
        val t = run(b)
        assertEquals(End.DONE, t.end)
        assertEquals(List(3) { State.DONE }, teams(t).single().members.map { it.state })
        assertEquals(75, t.used.all)
        assertEquals(75, spent.get())
        assertEquals(listOf(Level.DEEPER, Level.DEEPER, Level.DEEPER), levels.toList())
        // The chat remembers the leader's words, not every helper's.
        assertEquals(4, t.notes.size)
    }

    @Test fun smallQuestionsAreAnsweredDirectly() {
        val b = Crew(mutableListOf({ r -> assertTrue(Toolbox.HELPERS in r.tools); say("Four") })) { _, _ -> error("no helper") }
        assertEquals(End.DONE, run(b).end)
        assertEquals(0, b.asked.size)
    }

    @Test fun changesAreCheckedOrCalledUnsure() {
        val write = { _: Request -> use("run_helpers", jobs("write" to "w")) }
        val helper = { job: String, r: Request -> if (job == "w") if (r.notes.size == 1) use("write_file", """{"path":"a.md","text":"x"}""") else say("wrote a.md") else verdict(job == "good") }
        val good = Crew(mutableListOf(write, { _ -> say("Finished") }, { r -> assertTrue("kind check" in r.notes.last().text); use("run_helpers", jobs("check" to "good")) }, { _ -> say("Checked") }), helper)
        val t = run(good)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(Change("a.md", null, "x")), t.changes)
        library.remove(library.at("a.md")!!)
        val bad = Crew(mutableListOf(write, { _ -> use("run_helpers", jobs("check" to "bad")) }, { _ -> say("Finished") }), helper)
        assertEquals(End.UNSURE, run(bad).end)
    }

    @Test fun thereIsAnEndToHelpers() {
        val b = Crew(mutableListOf({ _ -> use("run_helpers", jobs(*Array(20) { "read" to "a$it" })) }, { _ -> use("run_helpers", jobs(*Array(6) { "read" to "b$it" })) }, { r -> assertTrue("may use 25" in r.notes.last().parts.filterIsInstance<Part.Result>().single().text); say("ok") })) { _, _ -> say("r") }
        run(b)
        assertEquals(20, b.asked.size)
        val plan = Crew(mutableListOf({ _ -> use("run_helpers", jobs("write" to "w")) }, { r -> assertTrue("nothing may be changed" in r.notes.last().parts.filterIsInstance<Part.Result>().single().text); say("plan") })) { _, _ -> error("no") }
        run(plan, mode = Mode.PLAN)
    }

    @Test fun oneFailureIsToldAndAllFailuresEndTheTurn() {
        val b = Crew(mutableListOf({ _ -> use("run_helpers", jobs("read" to "x", "read" to "y")) }, { r -> assertTrue("## y (read): did not finish" in r.notes.last().parts.filterIsInstance<Part.Result>().single().text); say("x only") })) { job, _ -> if (job == "y") throw Trouble(Trouble.Kind.BUSY) else say("r") }
        assertEquals(End.DONE, run(b).end)
        val none = Crew(mutableListOf({ _ -> use("run_helpers", jobs("read" to "x", "read" to "y")) })) { _, _ -> throw Trouble(Trouble.Kind.MONEY) }
        val t = run(none)
        assertEquals(End.FAILED, t.end)
        assertEquals(Trouble.Kind.MONEY, t.trouble!!.kind)
    }

    private val flow = Flow("f", "Mine", "", listOf(Phase("Look", listOf(Job("p", Sort.READ, "", "look p"), Job("q", Sort.READ, "", "look q"))), Phase("Do", listOf(Job("w", Sort.WRITE, "", "write it"))), Phase("Check", listOf(Job("c", Sort.CHECK, "", "check it")))))

    @Test fun aWorkflowGoesPhaseByPhaseAndRepairs() {
        var checks = 0
        val b = Crew(mutableListOf({ r -> assertTrue(r.tools.none { it.changes }); assertTrue("repaired" in r.notes.last().text || "right" in r.notes.last().text); say("Report") })) { job, r -> when {
            "Your job: look" in job -> say("seen " + job.last())
            "Your job: write it" in job -> { assertTrue("seen p" in job && "seen q" in job); if (r.notes.size == 1) use("write_file", """{"path":"a.md","text":"x"}""") else say("written") }
            "Checkers read" in job -> { assertTrue("wrong: a.md" in job); if (r.notes.size == 1) use("edit_file", """{"path":"a.md","old":"x","new":"y"}""") else say("repaired") }
            else -> verdict(checks++ > 0)
        } }
        val t = run(b, flow)
        assertEquals(End.DONE, t.end)
        assertEquals(listOf("Look", "Do", "Check", "Fix", "Check"), teams(t).map { it.title })
        assertEquals(listOf(Change("a.md", null, "y")), t.changes)
        assertEquals("Report", t.answer)
        assertEquals("do it", t.notes.first().text.lines().first())
    }

    @Test fun aWorkflowThatNeverPassesIsUnsure() {
        val b = Crew(mutableListOf({ _ -> say("Still wrong") })) { job, _ -> if ("Your job: check it" in job) verdict(false) else say("r") }
        val t = run(b, flow)
        assertEquals(End.UNSURE, t.end)
        assertEquals(4, teams(t).count { it.title == "Check" })
    }

    @Test fun aWorkflowWithoutAWriterChangesNothing() {
        val b = Crew(mutableListOf({ _ -> say("Report") })) { job, r -> assertTrue(r.tools.none { it.changes }); if ("Your job: check it" in job) verdict(false) else say("r") }
        val t = run(b, flow.copy(phases = flow.phases.filter { it.title != "Do" }))
        assertEquals(End.UNSURE, t.end)
        assertEquals(2, teams(t).size)
    }

    @Test fun finishedHelpersAreNotAskedAgainAfterAStop() {
        val halt = Halt()
        val first = Crew(mutableListOf()) { job, _ -> if ("look" in job.lines().last()) say("seen " + job.last()) else { halt.stop(); halt.check(); error("") } }
        val t = run(first, flow, halt = halt)
        assertEquals(End.STOPPED, t.end)
        // Also when the app was closed in between.
        val kept = decodeTalk("x", Talk("x", "default", turns = listOf(t)).encode()).turns.single()
        assertEquals(teams(t).map { b -> b.members.map { it.job to it.out } }, teams(kept).map { b -> b.members.map { it.job to it.out } })
        val second = Crew(mutableListOf({ _ -> say("Report") })) { job, _ -> if ("check it" in job) verdict(true) else say("did") }
        val again = run(second, flow, old = kept)
        assertEquals(End.DONE, again.end)
        assertEquals(2, second.asked.size)
        assertTrue(second.asked.none { "Your job: look" in it })
    }

    @Test fun onlyTheKindsOfWorkAreSaved() {
        val secret = Job("Login", Sort.READ, "Finds the cause", "Look at Login.kt of customer X")
        fun team(vararg j: Job) = Block.Team("i", "Understand", j.map { Member(it, State.DONE) })
        val t = Turn("t", "a", 0, Mode.AUTO, Level.AUTO, "m", blocks = listOf(team(secret), team(secret.copy(ask = "again")), team(Job("no role", Sort.READ, "", "x"))))
        val f = t.asFlow(" Mine ")!!
        assertEquals(listOf(Phase("Understand", listOf(secret.copy(ask = "Finds the cause")))), f.phases)
        assertNull(t.copy(blocks = emptyList()).asFlow("x"))
        val flows = Flows(File(folder.root, "f/own.json"))
        flows.put(f); flows.put(f.copy(name = "Renamed"))
        assertEquals(listOf(f.copy(name = "Renamed")), flows.all())
        flows.remove(f.id)
        assertEquals(emptyList<Flow>(), flows.all())
        for (l in Lang.entries) for (x in builtIn(l)) assertTrue(x.phases.sumOf { it.jobs.size } in 1..Agent.HELPERS)
    }

    @Test fun anotherChatsWorkIsNotOverwritten() {
        library.put("a.md", "one")
        val mine = Toolbox(library, memory, "default", null)
        val theirs = mine.another()
        fun Toolbox.go(name: String, args: String) = run(call(name, args))
        assertFalse(mine.go("read_file", """{"path":"a.md"}""").error)
        assertFalse(theirs.go("write_file", """{"path":"a.md","text":"two"}""").error)
        for (o in listOf(mine.go("write_file", """{"path":"a.md","text":"mine"}"""), mine.go("delete_file", """{"path":"a.md"}"""))) { assertTrue(o.error); assertTrue("changed by someone else" in o.text) }
        assertEquals("two", library.open(library.at("a.md")!!))
        // An exact replacement works on the text as it is now.
        assertFalse(mine.go("edit_file", """{"path":"a.md","old":"two","new":"three"}""").error)
        assertFalse(mine.go("write_file", """{"path":"a.md","text":"mine"}""").error)
        // A file that appeared since is not written over either.
        theirs.go("write_file", """{"path":"b.md","text":"theirs"}""")
        assertTrue(mine.go("write_file", """{"path":"b.md","text":"mine"}""").error)
    }

    @Test fun manyHelpersOnOneFileLoseNothing() {
        library.put("a.md", (1..12).joinToString("\n") { "<$it>" })
        val b = Crew(mutableListOf({ _ -> use("run_helpers", jobs(*Array(12) { "write" to "${it + 1}" })) }, { _ -> use("run_helpers", jobs("check" to "c")) }, { _ -> say("ok") })) { job, r ->
            if (job == "c") verdict(true) else if (r.notes.size == 1) use("edit_file", """{"path":"a.md","old":"<$job>","new":"[$job]"}""") else say("ok")
        }
        val t = run(b)
        val want = (1..12).joinToString("\n") { "[$it]" }
        assertEquals(want, library.open(library.at("a.md")!!))
        assertEquals(want, t.changes.single().after)
        assertEquals(End.DONE, t.end)
    }
}
