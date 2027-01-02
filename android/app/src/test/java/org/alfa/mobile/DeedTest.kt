package org.alfa.mobile

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What Alfa may do with the phone: read exactly, shown in full, and done only after a yes. */
class DeedTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = LocalDateTime.of(2026, 5, 31, 14, 30)
    private val apps = listOf(Opened("Camera", "com.a.camera"), Opened("Clock", "com.a.clock"), Opened("Clock", "org.b.clock"), Opened("YouTube", "com.google.android.youtube"), Opened("YouTube Music", "com.google.android.apps.youtube.music"))
    private fun act(json: String) = deed(false, JsonParser.parseString(json).asJsonObject, now) { apps }
    private fun see(json: String) = deed(true, JsonParser.parseString(json).asJsonObject, now) { apps }
    private fun no(json: String, see: Boolean = false) = try { if (see) see(json) else act(json); fail("went through: $json"); "" } catch (e: Refuse) { e.message!! }

    @Test fun eachWishIsReadExactly() {
        assertEquals(Deed.Alarm(LocalTime.of(7, 5), listOf(java.time.DayOfWeek.MONDAY, java.time.DayOfWeek.FRIDAY), "Up"), act("""{"action":"alarm","time":"7:05","days":["fri","Monday"],"title":"Up"}"""))
        assertEquals(Deed.Timer(90, ""), act("""{"action":"timer","minutes":1.5}"""))
        assertEquals(Deed.Call("Ali", "+9647501234567"), act("""{"action":"call","name":"Ali","to":"+964 (750) 123-4567"}"""))
        // Digits as they are written in Kurdish are the same number.
        assertEquals(Deed.Call("", "07501234567"), act("""{"action":"call","to":"٠٧٥٠ ١٢٣ ٤٥٦٧"}"""))
        assertEquals(Deed.Mail(listOf("a@b.co", "c@d.org"), "Hi", "x"), act("""{"action":"mail","to":"a@b.co, c@d.org","title":"Hi","text":"x"}"""))
        assertEquals(Deed.App("YouTube", "com.google.android.youtube"), act("""{"action":"app","app":"youtube"}"""))
        assertEquals(Deed.App("Clock", "org.b.clock"), act("""{"action":"app","app":"org.b.clock"}"""))
        assertEquals(Deed.Volume("media", 30), act("""{"action":"volume","level":30}"""))
        assertEquals(Deed.Calendar(LocalDate.of(2026, 5, 31), LocalDate.of(2026, 6, 7)), see("""{"what":"calendar"}"""))
        val e = (act("""{"action":"event","events":[{"title":"A","start":"2026-06-01T09:00","remind":30},{"title":"B","start":"2026-06-02","end":"2026-06-03"}]}""") as Deed.Events).all
        assertEquals(listOf(LocalDateTime.of(2026, 6, 1, 10, 0), LocalDateTime.of(2026, 6, 4, 0, 0)), e.map { it.end })
        assertEquals(listOf(30, null), e.map { it.remind })
    }

    @Test fun whatIsUnclearOrSlyIsSentBack() {
        for (bad in listOf("""{"action":"call","to":"*100*1234#"}""", """{"action":"call","to":"Ali"}""", """{"action":"message","to":"0750"}""", """{"action":"whatsapp","to":"07501234567","text":"x"}""", """{"action":"link","url":"http://a.b"}""", """{"action":"link","url":"intent://x#Intent;end"}""",
            """{"action":"link","url":"https:///x"}""", """{"action":"mail","to":"a@b.co?cc=c@d.org","text":"x"}""", """{"action":"alarm","time":"25:00"}""", """{"action":"alarm","time":"7:00","days":["someday"]}""", """{"action":"timer","minutes":2000}""", """{"action":"app","app":"Nothing"}""", """{"action":"settings","page":"root"}""",
            """{"action":"volume","level":130}""", """{"action":"erase"}""", """{"action":"torch"}""", """{"action":"contact","name":"Ali"}""", """{"action":"event","title":"x","start":"tomorrow"}""", """{"action":"event","title":"x","start":"2026-06-02T10:00","end":"2026-06-02T09:00"}"""))
            assertTrue(bad, no(bad).isNotEmpty())
        // A wrong year is the likeliest slip, so the model is told what day it is.
        assertTrue("2026-05-31 14:30" in no("""{"action":"event","title":"x","start":"2025-06-01T09:00"}"""))
        assertTrue("com.a.clock" in no("""{"action":"app","app":"clock"}"""))
        assertTrue(no("""{"what":"contacts","query":"a"}""", true).isNotEmpty() && no("""{"what":"messages"}""", true).isNotEmpty())
    }

    @Test fun everythingIsShownBeforeAYes() {
        val m = act("""{"action":"message","to":"07501234567","name":"Ali","text":"Line one\nLine two"}""")
        assertEquals(listOf("Ali · \u206607501234567\u2069", "Line one\nLine two"), m.lines(Lang.EN))
        val e = act("""{"action":"event","title":"Doctor","start":"2026-06-04T16:00","place":"Hewlêr","text":"Bring papers","remind":60}""").lines(Lang.EN)
        assertEquals(listOf("Doctor", "Thursday, 4 Jun 2026 · 16:00 – 17:00 · reminder 60 min before", "Hewlêr", "Bring papers"), e)
        assertTrue("پێنجشەممە" in act("""{"action":"event","title":"x","start":"2026-06-04T16:00"}""").lines(Lang.KU)[1])
        // Nothing that reaches somebody else, costs something or stays can be allowed for ever.
        for (never in listOf(m, act("""{"action":"call","to":"104"}"""), act("""{"action":"mail","text":"x"}"""), act("""{"action":"link","url":"https://a.b/?q=x"}"""), act("""{"action":"share","text":"x"}"""), act("""{"action":"event","title":"x","start":"2026-06-04"}"""), act("""{"action":"contact","name":"x","to":"104"}""")))
            assertNull(never.title(Lang.EN), never.ease)
    }

    private class Hand : Phone {
        val done = mutableListOf<Deed>()
        override fun apps() = emptyList<Opened>()
        override fun lacks(deed: Deed) = emptyList<String>()
        override fun run(deed: Deed) = Outcome("Done: ${deed.title(Lang.EN)}").also { done += deed }
    }
    private fun box(phone: Phone?) = Toolbox(Library(File(folder.root, "l")), Memories(File(folder.root, "m")), "default", null, phone = phone)
    private fun go(phone: Hand, yes: Boolean, mode: Mode, vararg calls: Pair<String, String>): Turn {
        var n = 0
        val brain = object : Brain { override val name = "x"; override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            val p = calls.getOrNull(n)?.let { (name, args) -> Part.Call("c$n", name, JsonParser.parseString(args).asJsonObject) } ?: Part.Text("ok"); n++
            return Answer(Note(true, listOf(p)), if (p is Part.Call) Why.TOOLS else Why.DONE, Used(1, 1))
        } }
        return Agent(brain, box(phone), object : Gate { override fun allow(call: Part.Call, about: String, halt: Halt) = yes.also { asked += about }; override fun spend(used: Used) { } }, Guide(Lang.EN, ""), { null }, show = { }).run(Turn("t", "x", 0, mode, Level.AUTO, "m"), emptyList(), listOf(Part.Text("x")), Halt())
    }
    private val asked = mutableListOf<String>()

    @Test fun nothingIsDoneWithoutAYes() {
        val hand = Hand()
        go(hand, false, Mode.AUTO, "use_phone" to """{"action":"torch","on":true}""", "see_phone" to """{"what":"contacts","query":"Ali"}""")
        assertTrue(hand.done.isEmpty() && asked.size == 2)
        go(hand, true, Mode.AUTO, "use_phone" to """{"action":"call","to":"104"}""")
        assertEquals(listOf<Deed>(Deed.Call("", "104")), hand.done)
        // What cannot be read is not put before the person.
        asked.clear()
        val t = go(hand, true, Mode.AUTO, "use_phone" to """{"action":"call","to":"*21*5#"}""")
        assertTrue(asked.isEmpty() && hand.done.size == 1 && t.blocks.filterIsInstance<Block.Did>().single().state == State.FAILED)
        // A plan looks but does nothing, and helpers do not have the phone at all.
        go(hand, true, Mode.PLAN, "use_phone" to """{"action":"call","to":"104"}""")
        assertEquals(1, hand.done.size)
        val b = box(hand)
        assertTrue(Toolbox.DO in b.tools(true) && Toolbox.SEE in b.tools(false) && Toolbox.DO !in b.tools(false))
        assertTrue(Toolbox.DO !in b.another().tools(true) && Toolbox.SEE !in b.another().tools(true) && Toolbox.DO !in box(null).tools(true))
    }

    @Test fun whatIsAllowedIsKept() {
        val kept = HashMap<String, String>()
        Choices(eased = setOf(Ease.SOUND, Ease.SEE_CALENDAR), phone = false).write { k, v -> kept[k] = v }
        val back = Choices.read(kept::get)
        assertEquals(setOf(Ease.SOUND, Ease.SEE_CALENDAR) to false, back.eased to back.phone)
        assertTrue(Choices.read { null }.let { it.phone && it.eased.isEmpty() })
    }
}
