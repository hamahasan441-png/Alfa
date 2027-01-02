package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.Assert.*
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** Backup, prices and the trial of a model, as a person meets them. */
class KeepScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val roots = mutableListOf<File>()
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private lateinit var desk: Desk
    private val two = """[{"id":"one","ku":"یەک","en":"Repair the sum","ask":"Fix a.js","files":{"a.js":"bad"},"check":{"language":"javascript","code":"1"}},
        {"id":"two","ku":"دوو","en":"Repair the page","ask":"Fix a.js","files":{"a.js":"bad"},"check":{"language":"javascript","code":"1"}}]"""
    /** Solved when the file says so. */
    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit) = if (program.files["a.js"] == "good") Ended(0, "") else Ended(1, "Error: got 1, want 2") }

    @After fun clean() = roots.forEach { ui.activity.deleteSharedPreferences(it.name); it.deleteRecursively() }

    private fun show() {
        val root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}").also { check(it.mkdirs()); roots += it }
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("anthropic" to "very-secret-key")), connected = true, brainOf = { Fake(script) }, lab = lab, questions = { two })
            desk.choose(Choices(Lang.EN, provider = "anthropic", models = mapOf("anthropic" to "claude-opus-5-6")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready }
    }
    private fun wait(what: () -> Boolean) = ui.waitUntil(10_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun <T> main(what: () -> T): T { var out: T? = null; ui.runOnUiThread { out = what() }; return out!! }
    private fun ask(text: String) { main { desk.send(text) ?: Unit }; wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() } }
    private fun settings(line: String) {
        ui.onNodeWithContentDescription("Alfa's menu").performClick(); ui.waitForIdle()
        ui.onAllNodesWithText("Settings").onLast().performClick(); ui.waitForIdle()
        ui.onNodeWithText(line).performScrollTo()
    }

    @Test fun aBackupComesBackOnAnotherPhone() {
        show()
        script += says("Kept answer")
        ask("An old chat")
        main { desk.keepDraft(); desk.choose(desk.choices.copy(instructions = "I like tea")) }
        val out = ByteArrayOutputStream()
        main { desk.save({ out }, { ByteArrayInputStream(out.toByteArray()) }) }
        await("Backed up")
        await("read back", true)
        ui.onNodeWithText("OK").performClick()
        assertFalse("very-secret-key" in out.toByteArray().toString(Charsets.ISO_8859_1))

        show()
        script += says("New answer")
        ask("A new chat")
        main { desk.bring { ByteArrayInputStream(out.toByteArray()) } }
        await("Restore this backup?")
        ui.onNodeWithText("Cancel").performClick()
        wait { desk.moving == null }
        assertEquals("A new chat", desk.shown.turns.single().ask)
        main { desk.bring { ByteArrayInputStream(out.toByteArray()) } }
        await("Restore this backup?")
        ui.onNodeWithText("Restore").performClick()
        await("Restored")
        ui.onNodeWithText("OK").performClick()
        await("Kept answer")
        ui.onNodeWithText("New answer").assertDoesNotExist()
        assertEquals("I like tea", desk.choices.instructions)
        assertEquals(1, desk.heads.size)
        assertTrue(desk.ready)

        main { desk.bring { ByteArrayInputStream("not a backup".toByteArray()) } }
        await("Not done")
        ui.onNodeWithText("OK").performClick()
        assertEquals("An old chat", desk.shown.turns.single().ask)
    }

    @Test fun moneyIsShownAndLimited() {
        show()
        script += { _, _ -> Answer(Note(true, listOf(Part.Text("Cheap"))), Why.DONE, Used(1000, 100, cost = 0.6)) }
        ask("One")
        await("$0.6", true)
        script += { _, _ -> Answer(Note(true, listOf(Part.Text("Dear"))), Why.DONE, Used(1000, 100, cost = 0.6)) }
        main { desk.choose(desk.choices.copy(dollars = 1)) }
        main { desk.send("Two") ?: Unit }; wait { desk.runs.isEmpty() && desk.shown.turns.size == 2 }
        main { desk.send("Three") ?: Unit }; wait { desk.runs.isEmpty() && desk.shown.turns.size == 3 }
        assertEquals(Trouble.Kind.LIMIT, desk.shown.turns.last().trouble!!.kind)
        settings("Price of the model")
        ui.onNodeWithText("$1 · used:", true).assertExists()
        ui.onNodeWithText("Price of the model").performClick()
        await("A million tokens sent")
        ui.onNodeWithText("$4").assertExists()
        ui.onNodeWithText("Sent").performScrollTo().performTextInput("7")
        ui.onNodeWithText("Answered").performScrollTo().performTextInput("9.5")
        // The keyboard still slides in and moves the button, so a tap at a place may miss it.
        ui.onNodeWithText("Keep").assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        wait { desk.price(provider("anthropic")!!, "claude-opus-5-6")?.own == true }
        assertEquals(7.0, desk.price(provider("anthropic")!!, "claude-opus-5-6")!!.rate.input, 0.0)
    }

    @Test fun theTrialCountsOnlyWhatIsSolved() {
        show()
        settings("Try out the model")
        ui.onNodeWithText("Try out the model").performClick()
        script += calls("write_file", """{"path":"a.js","text":"good"}"""); script += says("Done."); script += says("Done as well.")
        await("Start")
        ui.onNodeWithText("Start").performScrollTo().performClick()
        wait { desk.exam?.busy == false && desk.exams.size == 1 }
        await("1 of 2")
        ui.onNodeWithText("1 time it said done when it was not.").assertExists()
        ui.onNodeWithText("\u2068Error: got 1, want 2\u2069").assertExists()
        // The trial is not a chat and leaves no files.
        assertEquals(0, desk.heads.size)
        script += { _, halt -> halt.sleep(60_000); error("not stopped") }
        ui.onNodeWithText("Start").performScrollTo().performClick()
        await("Stop")
        ui.onNodeWithText("Stop").performScrollTo().performClick()
        wait { desk.exam?.busy == false }
        assertEquals(1, desk.exams.size)
        ui.onNodeWithText("Delete this result").performScrollTo().performClick()
        wait { desk.exams.isEmpty() }
    }
}
