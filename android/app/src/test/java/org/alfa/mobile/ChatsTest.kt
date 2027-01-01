package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class ChatsTest {
    @get:Rule val folder = TemporaryFolder()
    private fun id() = UUID.randomUUID().toString()
    private val full = Turn(
        "t", "سڵاو\n\"x\"", 5, Mode.META, Level.DEEP, "m", listOf("a.txt"), listOf("00000000-0000-0000-0000-000000000000.jpg"),
        listOf(Block.Now(Role.CHECKER), Block.Thought("…"), Block.Did("1", "read_file", "a", "out", State.REFUSED), Block.Question("?", listOf("a", "b")), Block.Said("ok")),
        listOf(Step("one", State.DONE), Step("two", null)), listOf(Change("a", null, ""), Change("b", "", null, true)),
        listOf(
            Note(false, listOf(Part.Text("hi"), Part.Picture("p"))),
            Note(true, listOf(Part.Call("1", "n", JsonObject().apply { addProperty("x", 1) }, true)), JsonParser.parseString("[{\"type\":\"thinking\",\"signature\":\"s\",\"thinking\":\"\"}]"), "anthropic/m"),
            Note(false, listOf(Part.Result("1", "n", "t", true)))
        ), End.LIMIT, null, Used(3, 4, true, 1, 2, 0.25, true), 99, true
    )

    @Test fun everythingInAChatSurvivesTheDisk() {
        val talk = Talk(id(), "default", "ناو", true, true, 7, "نەنێردراو", listOf(full))
        val store = Chats(folder.root)
        store.save(talk)
        assertEquals(talk, Chats(folder.root).open(talk.id))
        assertEquals(listOf(talk.head), store.heads())
    }

    @Test fun aTurnCutOffByTheSystemIsStoppedNotRunning() {
        val busy = full.copy(end = End.RUNNING, blocks = listOf(Block.Did("1", "write_file", "a")))
        val talk = Talk(id(), "default", turns = listOf(busy))
        val back = decodeTalk(talk.id, talk.encode()).turns.single()
        assertEquals(End.STOPPED, back.end)
        assertEquals(State.FAILED, (back.blocks.single() as Block.Did).state)
    }

    @Test fun chatsStayApart() {
        val store = Chats(folder.root)
        val picture = store.keep(byteArrayOf(1))
        val a = Talk(id(), "default", "One", at = 1, turns = listOf(full.copy(ask = "apple", pictures = listOf(picture))))
        val b = Talk(id(), "default", "Two", at = 2, turns = listOf(full.copy(ask = "pear", pictures = emptyList())))
        store.save(a); store.save(b)
        assertEquals(listOf(b.id, a.id), store.heads().map { it.id })
        store.change(a.id) { it.copy(pinned = true) }
        assertEquals(a.id, store.heads().first().id)
        assertEquals(listOf(a.id), store.search("APPLE").map { it.id })
        assertEquals(listOf(b.id), store.search("two").map { it.id })
        store.delete(a.id)
        assertFalse(store.picture(picture).exists())
        assertEquals(b, store.open(b.id))
        assertNull(store.open(a.id))
    }

    @Test fun damagedFilesAndStrangeNamesAreRefused() {
        val store = Chats(folder.root)
        folder.newFile("${id()}.json").writeText("{broken")
        assertEquals(emptyList<Head>(), store.heads())
        assertThrows(IllegalArgumentException::class.java) { store.open("../x") }
        assertThrows(IllegalArgumentException::class.java) { store.picture("../x.jpg") }
    }

    @Test fun titlesComeFromTheFirstWords() {
        assertEquals("سڵاو", titleOf("\n# سڵاو\nدووەم"))
        val long = titleOf("word ".repeat(40))
        assertTrue(long.length <= TITLE + 1 && long.endsWith("word…"))
    }

    @Test fun memoryIsPerProject() {
        val m = Memories(folder.root)
        val other = id()
        m.add("default", " likes\nshort answers ")
        m.add("default", "likes short answers")
        m.add(other, "uses Kotlin")
        assertEquals(listOf("likes short answers"), m.all("default"))
        m.remove("default", "likes short answers")
        assertEquals(emptyList<String>(), m.all("default"))
        assertEquals(listOf("uses Kotlin"), m.all(other))
        assertThrows(IllegalArgumentException::class.java) { m.all("../x") }
    }

    @Test fun unknownChoicesFallBack() {
        val kept = HashMap<String, String>()
        val c = Choices(Lang.EN, Look.DARK, Mode.META, Level.DEEPEST, "openai", mapOf("openai" to "m"), "s", Ask.NEVER, Outside.ASK, true, 25, false, "short", "Iv23liABCDEF")
        c.write { k, v -> kept[k] = v }
        assertEquals(c, Choices.read(kept::get))
        assertEquals(Choices(), Choices.read { "nonsense" }.copy(models = emptyMap(), server = "", instructions = ""))
        assertEquals(Choices(), Choices.read { null })
    }

    @Test fun daysAreNamed() {
        val today = LocalDate.of(2027, 1, 10)
        fun at(days: Long) = today.minusDays(days).atTime(23, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(listOf("Today", "Yesterday", "Previous 7 days", "Previous 30 days", "Older"), listOf(0L, 1, 7, 8, 31).map { age(at(it), today, ZoneOffset.UTC, Lang.EN) })
        assertEquals("١٫٢ ملیۆن", Lang.KU.short(1_234_567))
        assertEquals("1.2M", Lang.EN.short(1_234_567))
    }
}
