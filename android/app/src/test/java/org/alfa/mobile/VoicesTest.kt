package org.alfa.mobile

import com.google.gson.JsonParser
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Several models that answer the same message, and the one that speaks with the person. */
class VoicesTest {
    @get:Rule val temp = TemporaryFolder()
    private val library by lazy { Library(File(temp.root, "library")).apply { save("a.md", "facts") } }
    private val memory by lazy { Memories(File(temp.root, "memory")) }
    @Volatile private var spent = 0L
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    private val gate = object : Gate {
        override fun allow(call: Part.Call, about: String, halt: Halt): Boolean { asked += call.name; return true }
        override fun spend(used: Used) { synchronized(this@VoicesTest) { spent += used.all } }
    }
    private fun say(text: String) = Answer(Note(true, listOf(Part.Text(text))), Why.DONE, Used(10, 5))
    private fun use(name: String, args: String) = Answer(Note(true, listOf(Part.Call("c" + name, name, JsonParser.parseString(args).asJsonObject))), Why.TOOLS, Used(10, 5))

    private class Model(override val name: String, override val brief: Boolean = false, val work: Model.(Request) -> Answer) : Brain {
        val seen: MutableList<Request> = Collections.synchronizedList(mutableListOf())
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer { seen += Request(request.system, request.notes.toList(), request.tools, request.level); return work(request).also { a -> if (a.note.text.isNotEmpty()) hear(Heard.Word(a.note.text)) } }
    }
    private fun agent(lead: Brain, also: List<Voice>, show: (Turn) -> Unit = {}) = Agent(lead, Toolbox(library, memory, "default", null), gate, Guide(Lang.EN, "demo"), { null }, also = also, show = show)
    private fun Agent.go(mode: Mode = Mode.AUTO, before: List<Turn> = emptyList(), halt: Halt = Halt(), turn: Turn = Turn("t", "What is best?", 1, mode, Level.AUTO, "lead"), on: Boolean = false) = run(turn, before, listOf(Part.Text("What is best?")), halt, on)
    private fun Turn.voices() = blocks.filterIsInstance<Block.Team>().single().members

    @Test fun theyAnswerAtOnceAndTheLeadWeighsThem() {
        val both = CountDownLatch(2)
        val early = listOf(Turn("0", "Before", 0, Mode.CHAT, Level.AUTO, "m", notes = listOf(Note(false, listOf(Part.Text("Before"))), Note(true, listOf(Part.Text("Earlier answer")))), end = End.DONE))
        val one = Model("one") { r -> both.countDown(); check(both.await(5, TimeUnit.SECONDS)); assertTrue(r.tools.isNotEmpty()); assertTrue(r.tools.none { it.changes || it == Toolbox.ASK || it == Toolbox.HELPERS || it == Toolbox.PLAN }); say("Take A") }
        val two = Model("two") { both.countDown(); check(both.await(5, TimeUnit.SECONDS)); if (seen.size == 1) use("read_file", """{"path":"a.md"}""") else say("Take B") }
        val lead = Model("lead") { say("A, because") }
        val t = agent(lead, listOf(Voice("one", false) { one }, Voice("two", false) { two })).go(before = early)
        assertEquals(End.DONE, t.end)
        assertEquals("A, because", t.answer)
        assertEquals(listOf("Take A", "Take B"), t.voices().map { it.out })
        assertEquals(listOf(State.DONE, State.DONE), t.voices().map { it.state })
        // Each hears what was said before, and only the lead hears the others.
        for (m in listOf(one, two)) { assertTrue(m.seen[0].notes.any { it.text == "Earlier answer" }); assertFalse(m.seen[0].notes.any { "Take" in it.text }) }
        val heard = lead.seen.single().notes.last().text
        assertTrue("## one\nTake A" in heard && "## two\nTake B" in heard && "What is best?" in heard)
        assertEquals(60, spent); assertEquals(60L, t.used.all)
        // It survives being written down.
        assertEquals(t.voices(), decodeTalk("i", Talk("i", "p", turns = listOf(t)).encode()).turns.single().voices())
    }

    @Test fun oneThatFailsIsToldAndTheOthersGoOn() {
        val t = agent(Model("lead") { r -> assertTrue("1 other model" in r.notes.last().text); say("Fine") }, listOf(
            Voice("no key", false) { throw Trouble(Trouble.Kind.KEY) }, Voice("empty", false) { Model("empty") { say(" ") } }, Voice("good", false) { Model("good") { say("Yes") } })).go()
        assertEquals(End.DONE, t.end)
        assertEquals(listOf(State.FAILED, State.FAILED, State.DONE), t.voices().map { it.state })
        assertTrue(t.voices()[0].out.isNotEmpty())
        // When none answers, the lead is asked as if it were alone.
        val alone = Model("lead") { r -> assertEquals("What is best?", r.notes.last().text); say("Alone") }
        assertEquals("Alone", agent(alone, listOf(Voice("x", false) { throw Trouble(Trouble.Kind.OFFLINE) })).go().answer)
    }

    @Test fun theyChangeNothingEvenWhenTheyTry() {
        val bad = Model("bad") { if (seen.size == 1) use("write_file", """{"path":"a.md","text":"gone"}""") else say("I tried") }
        val t = agent(Model("lead") { say("Done") }, listOf(Voice("bad", false) { bad })).go(Mode.AGENT)
        assertEquals("facts", library.open(library.at("a.md")!!))
        assertEquals(emptyList<Change>(), t.changes)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun aModelOnThePhoneGetsNoToolsAndCostsNothing() {
        val near = Model("near", brief = true) { r -> assertTrue(r.tools.isEmpty()); say("Short") }
        val t = agent(Model("lead") { say("Done") }, listOf(Voice("near", true) { near })).go()
        assertEquals("Short", t.voices().single().out)
        assertEquals(15, spent)
        val chat = Model("chat") { r -> assertTrue(r.tools.isEmpty()); say("Hi") }
        agent(Model("lead") { say("Done") }, listOf(Voice("chat", false) { chat })).go(Mode.CHAT)
        assertEquals(1, chat.seen.size)
    }

    @Test fun aStopEndsAllAndWhatWasAnsweredIsNotAskedAgain() {
        val halt = Halt()
        val first = Model("first") { say("First") }
        val stopped = try { agent(Model("lead") { error("not yet") }, listOf(Voice("first", false) { first }, Voice("slow", false) { Model("slow") { Thread.sleep(300); halt.stop(); throw Stopped() } })).go(halt = halt) } catch (e: Stopped) { null }
        assertEquals(End.STOPPED, stopped!!.end)
        assertEquals(State.DONE, stopped.voices()[0].state)
        val slow = Model("slow") { say("Slow") }
        val again = agent(Model("lead") { r -> assertTrue("First" in r.notes.last().text && "Slow" in r.notes.last().text); say("Both") }, listOf(Voice("first", false) { first }, Voice("slow", false) { slow }))
        again.reuse(stopped)
        val t = again.go(turn = stopped.copy(end = End.RUNNING), on = true)
        assertEquals("Both", t.answer)
        assertEquals(1, first.seen.size)
    }

    @Test fun theChoiceIsKeptAndChecked() {
        val sha = "a".repeat(64)
        val near = PhoneSelection(sha, true, "My | model")
        assertEquals(near, phoneSelection(near.key))
        assertNull(phoneSelection("phone|short|cpu|x"))
        fun read(text: String): List<String> { val m = mutableMapOf<String, String>(); Choices(together = text.split('\n')).write { k, v -> m[k] = v }; return Choices.read { m[it] }.together }
        assertEquals(listOf("openai|gpt", near.key), read("openai|gpt\n${near.key}\nnobody|x\nopenai|gpt\nphone|zz|cpu|\nrubbish"))
        assertEquals(TOGETHER, read((1..9).joinToString("\n") { "openai|m$it" }).size)
    }
}
