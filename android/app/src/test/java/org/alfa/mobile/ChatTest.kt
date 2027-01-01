package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Test

class ChatTest {
    private fun ask(text: String, mode: Mode = Mode.AUTO, level: Level = Level.NORMAL, route: Runtime? = null, from: Chat = Chat()) =
        from.send(text, mode, level, route)
    private fun Chat.run(millis: Int): Chat { var c = this; repeat(millis / 80) { c = c.tick(80) }; return c }
    private fun idea(kind: Kind) = IDEAS.first { it.kind == kind }

    @Test fun autoPicksModeAndRuntime() {
        val talk = ask("سڵاو").turns.single()
        assertEquals(Mode.CHAT to Runtime.TALK, talk.mode to talk.runtime)
        val code = ask("هەڵەی کۆدەکە چاک بکە").turns.single()
        assertEquals(Mode.AGENT to Runtime.TALK, code.mode to code.runtime)
        assertEquals(Runtime.IMAGE, ask("وێنەیەک دروست بکە").turns.single().runtime)
        assertEquals(Runtime.VOICE, ask("ئەم تۆمارە بنووسەوە").turns.single().runtime)
        // a plan only reads, whatever it is a plan for
        assertEquals(Runtime.TALK, ask("وێنەیەک دروست بکە", Mode.PLAN).turns.single().runtime)
        assertEquals(Mode.CHAT, ask("هەڵەی کۆدەکە", Mode.CHAT).turns.single().mode)
    }

    @Test fun everyIdeaReachesItsOwnSample() = IDEAS.forEach {
        val done = ask(it.ask).run(12_000)
        assertEquals(it.kind, kindOf(it.ask))
        assertEquals(it.reply, done.written(0))
        assertEquals("تەواو", done.status(0))
    }

    @Test fun neverPretendsToAnswerWhatNoModelRead() {
        val done = ask("پایتەختی کوردستان کوێیە؟").run(12_000)
        assertNull(done.turns.single().sample)
        assertTrue(done.written(0).startsWith("هێشتا هیچ مۆدێلێک نەبەستراوە"))
        val wrong = ask(idea(Kind.IMAGE).ask, route = Runtime.VOICE).run(12_000)
        assertNull(wrong.turns.single().sample)
        assertTrue(wrong.written(0).contains("ناگونجێت"))
    }

    @Test fun oneRuntimeAtATimeAndItLeavesAfterwards() {
        val first = ask(idea(Kind.TALK).ask)
        assertEquals("زمان باردەکرێت", first.memory().text)
        assertEquals(0, first.memory().cells)
        val done = first.run(LOAD_MS + Level.NORMAL.millis + 80)
        assertFalse(done.busy)
        assertEquals("زمان ئامادەیە", done.memory().text)
        val next = ask(idea(Kind.IMAGE).ask, from = done)
        assertEquals("زمان لە بیرگە دەردەچێت", next.memory().text)
        assertEquals(2 * LOAD_MS, next.turns.last().wait)
        var c = next
        while (c.busy) {
            assertTrue(SYSTEM_CELLS + c.memory().cells <= 32)
            c = c.tick(80)
        }
        val quiet = c.run(IDLE_MS + 160)
        assertNull(quiet.loaded)
        assertFalse(quiet.active)
        assertSame(quiet, quiet.tick(80))
        // the same runtime again does not load twice
        assertEquals(0, ask(idea(Kind.TALK).ask, from = done).turns.last().wait)
    }

    @Test fun stopKeepsWhatWasWrittenAndFreesTheChat() {
        val half = ask(idea(Kind.TALK).ask).run(3_400)
        val text = half.written(0)
        assertTrue(text.isNotEmpty() && text != idea(Kind.TALK).reply)
        val stopped = half.stop()
        assertEquals(text, stopped.written(0))
        assertEquals("وەستێنرا", stopped.status(0))
        assertEquals(text, stopped.run(9_000).written(0))
        assertEquals(2, ask("سڵاو", from = stopped).turns.size)
        assertSame(stopped, stopped.stop())
    }

    @Test fun refusesEmptyAndSecondRequest() {
        assertTrue(ask(" \n").turns.isEmpty())
        val busy = ask("یەک")
        assertSame(busy, ask("دوو", from = busy))
        assertEquals(ASK_LIMIT, ask("ی".repeat(ASK_LIMIT + 9)).turns.single().ask.length)
    }

    @Test fun planChangesNothingAndWaits() {
        val done = ask(idea(Kind.CODE).ask, Mode.PLAN).run(9_000)
        assertNull(done.turns.single().sample)
        assertTrue(done.written(0).endsWith("هێشتا هیچم نەگۆڕیوە."))
    }

    @Test fun deeperLevelsTakeLonger() {
        val times = Level.entries.map { ask("سڵاو", level = it).turns.single().length }
        assertEquals(times.sorted().distinct(), times)
    }

    @Test fun survivesRecreationHalfWay() {
        val c = ask(idea(Kind.IMAGE).ask, from = ask("یەک\n\"دوو\"").run(3_000).stop()).run(2_000)
        assertEquals(c, decodeChat(c.encode()))
        assertEquals(Chat(), decodeChat(Chat().encode()))
        assertNull(decodeChat(listOf("شکاو")))
        var long = Chat()
        repeat(60) { long = ask("نامە $it", from = long).tick(99_999) }
        assertEquals(40, long.turns.size)
        assertEquals("نامە 59", long.turns.last().ask)
    }

    @Test fun choicesAreKeptAndUnknownOnesIgnored() {
        val kept = mutableMapOf<String, String>()
        val c = Choices(Mode.META, Level.DEEPEST, Runtime.VOICE, Look.DARK)
        c.write { k, v -> kept[k] = v }
        assertEquals(c, Choices.read(kept::get))
        assertEquals(Choices(), Choices.read { null })
        assertEquals(Choices(), Choices.read { "FUTURE" })
    }

    @Test fun soraniNumbers() {
        assertEquals("٤٫٥ / ١٠", fa("4.5 / 10"))
        assertEquals("٣", fa(3f))
    }
}
