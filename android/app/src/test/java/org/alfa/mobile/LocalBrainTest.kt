package org.alfa.mobile

import com.fot.core.phonemodel.ModelAnswer
import com.fot.core.phonemodel.ModelQuestion
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalBrainTest {
    @get:Rule val folder = TemporaryFolder()
    private val seen = mutableListOf<ModelQuestion>()
    private val asked = mutableListOf<String>()
    private fun answer(text: String) = ModelAnswer(ModelAnswer.State.DONE, text, 41, 5, 6)
    private fun run(vararg replies: String, allow: Boolean = true, mode: Mode = Mode.AGENT, budget: Int = 6): Turn {
        val box = Toolbox(Library(File(folder.root, "files")), Memories(File(folder.root, "memory")), "default", null,
            skills = listOf(Skill("test-skill", "Use for tests", "Use arithmetic twice.")))
        val gate = object : Gate {
            override fun spend(used: Used) = Unit
            override fun allow(call: Part.Call, about: String, halt: Halt): Boolean { asked += call.name; return allow }
        }
        val script = replies.iterator()
        val brain = LocalBrain("test", Lang.EN, budget) { q, _ -> seen += q; answer(script.next()) }
        return Agent(brain, box, gate, Guide(Lang.EN, "example"), { null }) {}
            .run(Turn("id", "task", 0, mode, Level.AUTO, brain.name), emptyList(), listOf(Part.Text("task")), Halt())
    }
    private val write = """ALFA_TOOL {"name":"write_file","args":{"path":"a.md","text":"ok"}}"""
    private val sum = """ALFA_TOOL {"name":"calculate","args":{"expression":"17*9"}}"""

    @Test fun agentReadsSkillCalculatesAndWritesWithApproval() {
        val t = run("""ALFA_TOOL {"name":"use_skill","args":{"name":"test-skill"}}""", sum, write, "Finished")
        assertEquals(End.DONE, t.end)
        assertEquals("Finished", t.answer)
        assertTrue(seen[1].user.contains("Use arithmetic twice."))
        assertTrue(seen[2].user.contains("153"))
        assertTrue(seen.last().user.contains("User: task"))
        assertTrue(seen.first().system.contains("backtest_csv{"))
        assertFalse(seen.first().system.contains("web_search"))
        assertEquals(listOf("write_file"), asked)
        assertEquals(listOf(Change("a.md", null, "ok")), t.changes)
        assertEquals(mapOf("a.md" to true), t.readBack)
        assertEquals(164L, t.used.all)
        assertEquals(0.0, t.used.cost!!, 0.0)
    }
    @Test fun declinedWritesAreReturnedAsErrors() {
        val t = run(write, "Declined", allow = false)
        assertTrue(t.changes.isEmpty())
        assertTrue(seen.last().user.contains("Error write_file"))
        assertEquals(State.REFUSED, t.blocks.filterIsInstance<Block.Did>().single().state)
    }
    @Test fun planCannotWrite() {
        val t = run(write, mode = Mode.PLAN)
        assertEquals(Trouble.Kind.LOCAL, t.trouble?.kind)
        assertTrue(asked.isEmpty() && t.changes.isEmpty())
    }
    @Test fun chatNeverParsesCallsAndQuotedExamplesAreInert() {
        assertEquals(write, run(write, mode = Mode.CHAT).answer)
        val example = "Example\n$write"
        assertEquals(example, run(example).answer)
        assertTrue(asked.isEmpty())
    }
    @Test fun onlyOneWellTypedCompleteCallIsAccepted() {
        val valid = write.removePrefix("ALFA_TOOL ")
        for (invalid in listOf(valid.dropLast(1), "$valid $valid", "$valid after", valid.replace("\"path\"", "\"path\":\"b.md\",\"path\""),
            valid.replace("\"ok\"", "false"), valid.replace("\"text\"", "\"unknown\""), valid.replace("\"ok\"", "null"),
            valid.replace("write_file", "open_page"), valid.replace("write_file", "mcp_remote"), valid.replace("write_file", "run_code"),
            """{"name":"set_plan","args":{"steps":[{"state":"fake","text":"hi"}]}}""",
            """{"name":"backtest_csv","args":{"path":"a.csv","strategy":"INVALID"}}""")) {
            assertTrue(invalid, runCatching { localCall(invalid, Toolbox.ALL.filter { it !in Toolbox.WEB }) }.isFailure)
        }
        val plan = """{"name":"set_plan","args":{"steps":[{"state":"doing","text":"hi"}]}}"""
        assertEquals("set_plan", localCall(plan, listOf(Toolbox.PLAN)).name)
    }
    @Test fun everyToolOfTheAppCanBeDescribedAndCalled() {
        // Some tools have optional parts, decimals, and fields that the model names itself.
        for (t in Toolbox.ALL) assertTrue(t.name, localQuestion(Request("s", listOf(Note(false, listOf(Part.Text("x")))), listOf(t), Level.AUTO)).system.contains(t.name + "{"))
        val form = """{"name":"edit_document","args":{"path":"a.pdf","steps":[{"do":"fill","fields":{"Name":"Ali"}}]}}"""
        assertEquals("edit_document", localCall(form, listOf(Toolbox.CHANGE)).name)
        assertTrue(runCatching { localCall(form.replace("\"Ali\"", "[]"), listOf(Toolbox.CHANGE)) }.isFailure)
        assertTrue(runCatching { localCall("""{"name":"read_file","args":{"path":"a.md","from":1.5}}""", listOf(Toolbox.READ)) }.isFailure)
    }
    @Test fun requestsAreBoundedAcrossTools() {
        val t = run(sum, sum, budget = 2)
        assertEquals(End.LIMIT, t.end)
        assertEquals(Trouble.Kind.LOCAL_LIMIT, t.trouble?.kind)
        assertEquals(2, seen.size)
    }
    @Test fun noInferenceWhenAlreadyStopped() {
        val b = LocalBrain("model", Lang.EN, 6) { _, _ -> error("Should not run") }
        val r = Request("system", listOf(Note(false, listOf(Part.Text("hello")))), emptyList(), Level.AUTO)
        assertTrue(runCatching { b.answer(r, Halt().apply { stop() }) {} }.exceptionOrNull() is Stopped)
    }
    @Test fun preservesTaskAndBoundsLargeResults() {
        val notes = List(25) { Note(true, listOf(Part.Text("x".repeat(9000)))) } +
            Note(false, listOf(Part.Text("current question"))) +
            Note(false, listOf(Part.Result("id", "read_file", "y".repeat(60000) + "end", false)))
        val q = localQuestion(Request("s".repeat(50000), notes, Toolbox.ALL, Level.AUTO, 25))
        assertTrue(q.user.contains("current question"))
        assertTrue(q.user.endsWith("end"))
        assertTrue(q.system.length + q.user.length <= 11500)
    }
    @Test fun rejectsOversizeInputAndPictures() {
        fun cause(part: Part) = (runCatching { localQuestion(Request("s", listOf(Note(false, listOf(part))), emptyList(), Level.AUTO)) }.exceptionOrNull() as Trouble).kind
        assertEquals(Trouble.Kind.LONG, cause(Part.Text("x".repeat(20000))))
        assertEquals(Trouble.Kind.LOCAL_IMAGE, cause(Part.Picture("file")))
    }
    /** PDF, Word and the helpers together still leave room for the request. */
    @Test fun theToolsFitBesideALongRequest() {
        val away = Toolbox.WEB + Toolbox.FORGE + listOf(Toolbox.FINDER, Toolbox.ADDER, Toolbox.PAINT, Toolbox.SEE, Toolbox.DO, Toolbox.LOOK, Toolbox.TOUCH, Toolbox.JOIN, Toolbox.SHEETS, Toolbox.CHATS)
        val tools = Toolbox.ALL - away.toSet() + listOf(Toolbox.HELPERS, Toolbox.PROOFS, Toolbox.WAYS, Toolbox.KEEP)
        val ask = "x".repeat(2000)
        val q = localQuestion(Request("s".repeat(50000), listOf(Note(false, listOf(Part.Text(ask)))), tools, Level.AUTO))
        assertTrue("${q.system.length}", ask in q.user)
    }
    @Test fun resourceBudgetAdaptsToThePhone() {
        assertEquals(6, phoneBudget(8_000_000_000, 1_000_000_000, 8, true))
        assertEquals(6, phoneBudget(1_500_000_000, 1_000_000_000, 8, false))
        assertEquals(12, phoneBudget(3_000_000_000, 1_500_000_000, 6, false))
        assertEquals(24, phoneBudget(8_000_000_000, 1_000_000_000, 8, false))
    }
}
