package org.alfa.mobile

import android.os.PowerManager
import com.fot.core.phonemodel.ModelAnswer
import com.google.gson.JsonObject
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AdaptiveAgentTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun matchingOlderNotesSurviveLongInstructionsAndArabicKeyboardVariants() {
        val fact = "ڕاپۆرتی کوردی بۆ بازاڕ"
        val notes = List(60) { if (it == 25) fact else "Archive $it " + "x".repeat(280) }
        val prompt = ProjectRecall.prompt("system".repeat(2000), notes, "كوردي")
        assertTrue(prompt.contains(fact))
        assertTrue(prompt.length <= LOCAL_SYSTEM)
        assertTrue(prompt.startsWith("system"))
        assertTrue(ProjectRecall.select(notes, "Archive").size <= 5)
        assertEquals("Archive 59", ProjectRecall.select(notes, "").first().take(10))
        assertEquals("test", ProjectRecall.prompt("test", emptyList(), "anything"))
    }

    @Test fun relevanceBeatsRecencyAndForgettingDoesNotLeaveAnIndex() {
        val store = Memories(folder.newFolder())
        val other = UUID.randomUUID().toString()
        val key = "market margin"
        store.add("default", key)
        store.add(other, "private margin")
        repeat(15) { store.add("default", "market note $it") }
        fun pick() = ProjectRecall.select(store.all("default"), "MARKET margin")
        assertEquals(key, pick().first())
        assertFalse("private margin" in pick())
        store.remove("default", key)
        assertFalse(key in pick())
        assertEquals(5, pick().size)
    }

    @Test fun memorySwitchSurvivesRestartAndDisabledToolCannotWrite() {
        val prefs = mutableMapOf<String, String>()
        assertTrue(Choices.read(prefs::get).projectMemory)
        Choices(projectMemory = false).write { k, v -> prefs[k] = v }
        assertFalse(Choices.read(prefs::get).projectMemory)
        val box = Toolbox(Library(folder.newFolder()), null, "default", null)
        assertFalse(Toolbox.REMEMBER in box.tools(true))
        assertFalse(box.another().has(Toolbox.REMEMBER))
        assertTrue(box.run(Part.Call("1", "remember", JsonObject().apply { addProperty("text", "hidden") })).error)
    }

    @Test fun phonePressureLowersAllowanceAndUnsafeStatesStopInference() {
        val load = PhoneLoad(6_000_000_000, false, 8, false, PowerManager.THERMAL_STATUS_NONE)
        val size = 1_000_000_000L
        assertEquals(24, load.limit(size))
        assertEquals(12, load.copy(cores = 6).limit(size))
        assertEquals(6, load.copy(thermal = PowerManager.THERMAL_STATUS_MODERATE).limit(size))
        assertEquals(6, load.copy(saving = true).limit(size))
        for (blocked in listOf(load.copy(low = true), load.copy(thermal = PowerManager.THERMAL_STATUS_SEVERE))) {
            assertEquals(0, blocked.limit(size))
            assertEquals(Trouble.Kind.LOCAL, (runCatching { blocked.available(Lang.EN) }.exceptionOrNull() as Trouble).kind)
        }
    }

    @Test fun inferenceRechecksPressureBeforeEveryCallAcrossHelpers() {
        var limit = 24
        var sent = 0
        val brain = LocalBrain("test", Lang.EN, 24, { limit }) { _, _ ->
            sent++
            ModelAnswer(ModelAnswer.State.DONE, "ok", 1, 0, 0)
        }
        val ask = Request("system", listOf(Note(false, listOf(Part.Text("hi")))), emptyList(), Level.AUTO)
        val helper = brain.another()
        repeat(5) { brain.answer(ask, Halt()) {} }
        limit = 6
        helper.answer(ask, Halt()) {}
        limit = 24
        val blocked = runCatching { brain.answer(ask, Halt()) {} }.exceptionOrNull()
        assertEquals(Trouble.Kind.LOCAL_LIMIT, (blocked as Trouble).kind)
        assertEquals(6, sent)
    }

    @Test fun helpersCannotRefillBudgetAfterCooling() {
        val allowance = PhoneAllowance(24)
        allowance.take(24)
        allowance.take(6)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val results = List(30) { pool.submit<Boolean> { runCatching { allowance.take(24) }.isSuccess } }
            assertEquals(4, results.count { it.get() })
        } finally { pool.shutdownNow() }
    }

    @Test fun successfulRunDoesNotProveUnrelatedOrSubsequentlyEditedFiles() {
        val trials = Trials()
        trials.changed(Change("a.py", null, "a"))
        trials.changed(Change("b.py", null, "b"))
        val from = trials.now()
        trials.ran(from, "other.py", "")
        trials.ran(from, "", "print('a'); print('pytest')")
        assertEquals(listOf("a.py", "b.py"), trials.untried)
        trials.changed(Change("b.py", "b", "new"))
        trials.ran(from, "./a.py", "")
        trials.ran(from, "b.py", "")
        assertEquals(listOf("b.py"), trials.untried)
        trials.ran(trials.now(), "", "from b import answer")
        assertTrue(trials.untried.isEmpty())
    }

    @Test fun readBackDistinguishesDeletionEmptyFilesAndUnreadableContent() {
        // Local projects reject empty documents. A repository workspace can hold them.
        val files = Aside(object : Shelf by Library(folder.newFolder()) { override val strict = false })
        files.put("empty.md", "")
        val changes = listOf(Change("empty.md", "old", ""), Change("gone.md", "old", null))
        assertEquals(mapOf("empty.md" to true, "gone.md" to true), files.readBack(changes, Halt()))
        val broken = object : Shelf by files { override fun open(entry: Entry): String = error("IO") }
        assertEquals(false, broken.readBack(changes, Halt())["empty.md"])
        files.put("gone.md", "returned")
        assertEquals(false, files.readBack(changes, Halt())["gone.md"])
        assertTrue(runCatching { files.readBack(changes, Halt().apply { stop() }) }.exceptionOrNull() is Stopped)
    }

    @Test fun changedBySomeoneElseIsNotReportedAsConfirmedAndEvidenceSurvivesReload() {
        val shelf = Library(File(folder.root, "files"))
        val note = "الموازنة"
        val memory = Memories(File(folder.root, "memory"))
        val box = Toolbox(shelf, memory, "default", null)
        val gate = object : Gate {
            override fun spend(used: Used) = Unit
            override fun allow(call: Part.Call, about: String, halt: Halt) = true
        }
        var runs = 0
        var sawNote = false
        val brain = LocalBrain("test", Lang.EN, 12) { q, _ ->
            sawNote = note in q.system
            val response = if (++runs == 1) {
                """ALFA_TOOL {"name":"write_file","args":{"path":"a.md","text":"first"}}"""
            } else {
                shelf.put("a.md", "second")
                "Done"
            }
            ModelAnswer(ModelAnswer.State.DONE, response, 20, 2, 1)
        }
        val guide = Guide(Lang.EN, "test", memory = listOf(note) + List(30) { "recent $it" })
        val start = Turn("turn", note, 1, Mode.AUTO, Level.AUTO, brain.name)
        val result = Agent(brain, box, gate, guide, { null }) {}
            .run(start, emptyList(), listOf(Part.Text(note)), Halt())
        assertTrue(sawNote)
        assertEquals(End.UNSURE, result.end)
        assertEquals(mapOf("a.md" to false), result.readBack)
        assertEquals("second", shelf.open(shelf.at("a.md")!!))
        val chat = Talk(UUID.randomUUID().toString(), "default", turns = listOf(result, start.copy(end = End.DONE)))
        val saved = decodeTalk(chat.id, chat.encode()).turns
        assertEquals(result.readBack, saved.first().readBack)
        assertTrue(saved.last().readBack.isEmpty())
    }
}
