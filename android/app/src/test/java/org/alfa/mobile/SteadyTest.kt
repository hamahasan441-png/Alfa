package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

/** Work that goes on: through a lost connection, a closed app, and a chat that has grown too long. */
class SteadyTest {
    @get:Rule val dir = TemporaryFolder()
    private lateinit var library: Library
    private lateinit var memory: Memories
    @Before fun start() { library = Library(dir.newFolder()); memory = Memories(dir.newFolder()) }

    private class Script(vararg val answers: (Request) -> Answer) : Brain {
        val asked = mutableListOf<Request>()
        override val name = "m"
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            asked += request
            val a = answers[asked.size - 1]
            hear(Heard.Word("half "))
            return a(request).also { x -> x.note.parts.filterIsInstance<Part.Text>().forEach { hear(Heard.Word(it.text)) } }
        }
    }
    private fun say(text: String) = { _: Request -> Answer(Note(true, listOf(Part.Text(text))), Why.DONE, Used(10, 1)) }
    private fun use(name: String, args: String, id: String = UUID.randomUUID().toString()) = { _: Request -> Answer(Note(true, listOf(Part.Call(id, name, JsonParser.parseString(args).asJsonObject))), Why.TOOLS, Used(10, 1)) }
    private fun fail(kind: Trouble.Kind) = { _: Request -> throw Trouble(kind) }
    private val asks = mutableListOf<String>()
    private val gate = object : Gate {
        override fun allow(call: Part.Call, about: String, halt: Halt) = true.also { asks += "allow ${call.name}" }
        override fun again(call: Part.Call, about: String, halt: Halt) = false.also { asks += "again ${call.name}" }
        override fun spend(used: Used) { }
    }
    private fun turn(ask: String = "do it", mode: Mode = Mode.AUTO) = Turn(UUID.randomUUID().toString(), ask, 1, mode, Level.AUTO, "m")
    private val calls = mutableListOf<String>()
    private val far = Far("Shop", Ability("order", "Order", "", "{}", false), Tool("shop_order", "", emptyList(), emptyMap())) { _, args, _ -> calls += args.toString(); Outcome("ordered") }
    private fun box(vararg far: Far) = Toolbox(library, memory, "default", null, far = far.toList())
    private fun agent(brain: Brain, box: Toolbox = box(), rest: Rest = { k, n -> if (PATIENT(k, n) != null) 1 else null }, digest: Digest? = null, digested: (Digest) -> Unit = {}, firm: (Turn) -> Unit = {}, show: (Turn) -> Unit = {}) =
        Agent(brain, box, gate, Guide(Lang.EN, ""), { null }, rest = rest, digest = digest, digested = digested, firm = firm, show = show)
    private fun Agent.go(t: Turn, before: List<Turn> = emptyList(), on: Boolean = false) = run(t, before, t.given.ifEmpty { listOf(Part.Text(t.ask)) }, Halt(), on)

    @Test fun waitsForTheConnectionAndAsksTheSameAgain() {
        val brain = Script(use("write_file", """{"path":"a.txt","text":"1"}"""), fail(Trouble.Kind.OFFLINE), fail(Trouble.Kind.OFFLINE), fail(Trouble.Kind.BUSY), say("done"))
        val pauses = mutableListOf<Pause>()
        val t = agent(brain) { x -> x.pause?.let { if (pauses.lastOrNull() != it) pauses += it } }.go(turn())
        assertEquals(End.DONE, t.end); assertNull(t.pause); assertNull(t.trouble)
        assertEquals(listOf(Pause.NET, Pause.BUSY), pauses.filter { it != Pause.DIGEST })
        // Half an answer that broke off is not shown twice, and the file was written once.
        assertEquals(listOf("half ", "half done"), t.blocks.filterIsInstance<Block.Said>().map { it.text })
        assertEquals(1, t.blocks.count { it is Block.Did })
        assertEquals(brain.asked[1].notes, brain.asked[4].notes)
        // A wrong key is not a matter of time, and a provider that keeps breaking off is given up.
        assertEquals(Trouble.Kind.KEY, agent(Script(fail(Trouble.Kind.KEY))).go(turn()).trouble!!.kind)
        val lost = Script(*Array(4) { fail(Trouble.Kind.SLOW) })
        assertEquals(Trouble.Kind.SLOW, agent(lost).go(turn()).trouble!!.kind); assertEquals(4, lost.asked.size)
        assertEquals(End.STOPPED, Halt().let { h -> agent(Script({ h.stop(); throw Trouble(Trouble.Kind.OFFLINE) })).run(turn(), emptyList(), listOf(Part.Text("x")), h).end })
        assertTrue((0..249).sumOf { PATIENT(Trouble.Kind.OFFLINE, it)!! } in 6_000_000..8_000_000); assertNull(PATIENT(Trouble.Kind.OFFLINE, 250)); assertNull(PATIENT(Trouble.Kind.BUSY, 11))
    }

    @Test fun goesOnAfterTheAppWasClosed() {
        // The file was written; then the app was closed while a server was being asked.
        var saved: Turn? = null
        val brain = Script(use("write_file", """{"path":"a.txt","text":"1"}""", "c1"), use("shop_order", """{"what":"tea"}""", "c2"), say("never heard"))
        agent(brain, box(far), firm = { if (saved == null || calls.isEmpty()) saved = it }).go(turn())
        val t = decodeTalk("x", Talk("x", "p", turns = listOf(saved!!)).encode()).turns.single()
        assertTrue(t.cut); assertEquals(End.STOPPED, t.end); assertEquals(1, t.sent.size); assertEquals(1, calls.size)
        asks.clear()
        val next = Script(use("shop_order", """{"what":"tea"}"""), use("shop_order", """{"what":"milk"}"""), say("All done."))
        val end = agent(next, box(far)).go(t.copy(end = End.RUNNING, cut = false), on = true)
        val seen = next.asked[0].notes
        assertEquals(1, seen.count { !it.mine && it.text == "do it" })
        val results = seen.flatMap { it.parts }.filterIsInstance<Part.Result>()
        assertEquals(listOf("c1", "c2"), results.map { it.id })
        assertFalse(results[0].error); assertTrue("may or may not" in results[1].text)
        assertTrue("go on" in seen.last().text)
        // The same order is not placed again without asking; another one goes its usual way.
        assertEquals(listOf("again shop_order", "allow shop_order"), asks)
        assertEquals(listOf("""{"what":"tea"}""", """{"what":"milk"}"""), calls)
        assertEquals(End.DONE, end.end); assertEquals("half All done.", end.answer)
        assertEquals(listOf("a.txt"), end.changes.map { it.path }); assertTrue(end.given.isEmpty() && end.sent.isEmpty())
        // Later messages know the whole turn, each call with its result.
        val later = Agent.history(listOf(end))
        assertEquals(later.flatMap { it.calls }.map { it.id }.toSet(), later.flatMap { it.parts }.filterIsInstance<Part.Result>().map { it.id }.toSet())
    }

    @Test fun aChatAndAWayOfWorkingInPhasesBeginAgain() {
        val half = turn(mode = Mode.CHAT).copy(blocks = listOf(Block.Said("half an ans")), notes = listOf(Note(false, listOf(Part.Text("do it")))))
        val t = agent(Script(say("whole"))).go(half, on = true)
        assertEquals("half whole", t.answer); assertEquals(1, t.blocks.size)
        library.put("a.txt", "2")
        val meta = turn(mode = Mode.META).copy(changes = listOf(Change("a.txt", null, "2")), blocks = listOf(Block.Now(Role.PLANNER), Block.Said("plan")))
        val brain = Script(say("a plan"), fail(Trouble.Kind.KEY))
        agent(brain).go(meta, on = true)
        assertTrue("a.txt" in brain.asked[0].notes.last().text && "cut off" in brain.asked[0].notes.last().text)
    }

    @Test fun aLongChatIsSummedUpAndKept() {
        fun old(i: Int) = turn("question $i").copy(blocks = listOf(Block.Said("a")), notes = listOf(Note(false, listOf(Part.Text("question $i"))), Note(true, listOf(Part.Text("answer $i " + "x".repeat(40_000))))), end = End.DONE)
        val before = (1..12).map(::old)
        var kept: Digest? = null
        val parts = mutableListOf<String>()
        val brain = object : Brain {
            override val name = "m"
            var last: Request? = null
            override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
                last = request
                return if (request.system == DIGESTER) { parts += request.notes.single().text; say("memory ${parts.size}")(request) } else say("ok")(request)
            }
        }
        agent(brain, digested = { kept = it }).go(turn(), before)
        assertTrue("${parts.size}", parts.size in 5..8)
        assertTrue("question 1" in parts[0] && "(none)" in parts[0] && "memory 1" in parts[1])
        assertEquals("memory ${parts.size}", kept!!.text)
        val at = before.indexOfFirst { it.id == kept!!.upto }
        assertTrue("$at", at in 8..10)
        val notes = brain.last!!.notes
        assertTrue(kept!!.text in notes[0].text && notes[1].mine)
        assertEquals((at + 2..12).map { "question $it" }, notes.filter { !it.mine && it.text.startsWith("question") }.map { it.text })
        // The next message uses what was kept, and nothing is summed up again.
        parts.clear()
        agent(brain, digest = kept, digested = { fail() }).go(turn(), before)
        assertTrue(parts.isEmpty())
        // It is stored with the chat.
        val talk = Talk("x", "p", turns = before, digest = kept)
        assertEquals(kept, decodeTalk("x", talk.encode()).digest)
        // Without a model that answers, the app shortens by itself.
        val bare = bare("old", told(before.flatMap { it.notes }))
        assertTrue(bare.startsWith("old") && "question 1\n" in bare && "question 12" in bare && bare.length < 30_000)
    }

    @Test fun whenTheModelCanTakeNoMoreTheRequestStaysWordForWord() {
        val brain = Script(use("write_file", """{"path":"a.txt","text":"1"}"""), fail(Trouble.Kind.LONG), { r -> assertEquals(DIGESTER, r.system); assertTrue("write_file" in r.notes[0].text && "earlier" in r.notes[0].text); say("a.txt was written")(r) }, { r ->
            assertEquals(3, r.notes.size); assertTrue("a.txt was written" in r.notes[0].text); assertTrue(r.notes[2].text.startsWith("do it")); say("finished")(r)
        })
        val was = turn("earlier").copy(notes = listOf(Note(false, listOf(Part.Text("earlier"))), Note(true, listOf(Part.Text("yes")))), end = End.DONE)
        var kept: Digest? = null
        val t = agent(brain, digested = { kept = it }).go(turn(), listOf(was))
        assertEquals(End.DONE, t.end); assertEquals(was.id, kept!!.upto)
        assertEquals(listOf("a.txt"), t.changes.map { it.path })
        // What can never fit ends honestly.
        val never = object : Brain { override val name = "m"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit) = if (request.system == DIGESTER) say("s")(request) else throw Trouble(Trouble.Kind.LONG) }
        assertEquals(Trouble.Kind.LONG, agent(never).go(turn()).trouble!!.kind)
    }

    @Test fun piecesAreNeverTooLong() {
        val lines = listOf("a".repeat(25), "b", "c".repeat(9))
        assertEquals(lines.joinToString(""), chunks(lines, 10).joinToString("").replace("\n", ""))
        assertTrue(chunks(lines, 10).all { it.trim().length <= 12 })
        assertEquals(mark(Part.Call("1", "x", JsonObject())), mark(Part.Call("2", "x", JsonObject())))
        assertNotEquals(mark(Part.Call("1", "x", JsonObject())), mark(Part.Call("1", "y", JsonObject())))
    }

    @Test fun earlierChatsOfTheProjectAreFound() {
        val chats = Chats(dir.newFolder())
        fun talk(project: String, title: String, ask: String, answer: String, sample: Boolean = false) = Talk(UUID.randomUUID().toString(), project, title, at = 1_700_000_000_000, turns = listOf(turn(ask).copy(blocks = listOf(Block.Said(answer)), end = End.DONE, sample = sample))).also(chats::save)
        val tea = talk("p", "Tea shop", "Which colour did we choose?", "We chose " + "deep green ".repeat(3000) + "for the چایخانە sign.")
        talk("q", "Other", "secret of another project", "green")
        val now = talk("p", "Now", "green?", "")
        talk("p", "Sample", "green sample", "green", sample = true)
        // What was said with the model of the phone is not told to a provider, not even as a title.
        val home = talk("p", "At home", "green at home", "green").let { t -> t.copy(turns = t.turns + t.turns[0].copy(id = "2", model = LOCAL_PREFIX + "CPU")) }.also(chats::save)
        val a = Archive(chats, "p", now.id)
        assertTrue("At home" !in a.search("green") && "At home" !in a.search("")); assertThrows(Refuse::class.java) { a.read(home.id.take(8), 1) }
        a.search("چایخانە green").let { assertTrue(it, tea.id.take(8) in it && "چایخانە" in it && "another" !in it && now.id.take(8) !in it && "sample" !in it) }
        assertTrue("No earlier chat" in a.search("zebra")); assertTrue("Tea shop" in a.search(""))
        assertTrue("page 1 of 4" in a.read(tea.id.take(8), 1)); assertTrue("چایخانە" in a.read("[${tea.id.take(8)}]", 4))
        for ((l, p) in listOf(now.id.take(8) to 1, "" to 1, "12" to 1, tea.id.take(8) to 9)) assertThrows(Refuse::class.java) { a.read(l, p) }
        val box = Toolbox(library, memory, "p", null, archive = a)
        assertTrue(Toolbox.CHATS in box.tools(false)); assertFalse(Toolbox.CHATS in box().tools(true))
        assertTrue("Tea shop" in box.run(Part.Call("1", "search_chats", JsonParser.parseString("""{"query":"tea"}""").asJsonObject)).text)
    }

    @Test fun aNoticeAsksOnlyWhatItCanShow() {
        fun p(name: String, twice: Boolean = false, far: Far? = null, quote: Quote? = null) = Permit(Part.Call("1", name, JsonObject()), "a.txt", null, java.util.concurrent.CompletableFuture(), far, null, quote, twice)
        fun quote(from: List<String>) = Quote("t", "h", "m", Wish("A red cat", "", false, emptyList(), null, null), listOf(Bid(Fine.NORMAL, 0.05, emptyMap())), from)
        assertTrue(question(Lang.EN, p("delete_file"))!!.let { it.second && "Delete" in it.first && "a.txt" in it.first })
        assertTrue(question(Lang.EN, p("write_file"))!!.second)
        assertTrue(question(Lang.EN, p("make_picture", quote = quote(emptyList())))!!.let { it.second && "A red cat" in it.first && "0.05" in it.first })
        assertFalse(question(Lang.EN, p("make_picture", quote = quote(listOf("x"))))!!.second)
        for (x in listOf(null, p("shop_order", far = far), p("write_file", twice = true), p("run_code"), p("use_phone"))) assertNull(question(Lang.KU, x))
    }

    @Test fun theErrorRecordHoldsNoWords() {
        val e = IllegalStateException("the person's words", RuntimeException("a key"))
        val said = Faults.describe(e, true)
        assertTrue("java.lang.IllegalStateException" in said && "from java.lang.RuntimeException" in said && "SteadyTest" in said)
        assertFalse("words" in said || "a key" in said)
    }
}
