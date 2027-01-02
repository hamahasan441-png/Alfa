package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

/** A model made of a list of answers, for tests that must not reach one. */
internal class Fake(private val answers: MutableList<(Request, Halt) -> Answer>) : Brain {
    override val name = "test/model"
    override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
        val a = synchronized(answers) { answers.removeAt(0) }(request, halt)
        a.note.parts.forEach { if (it is Part.Text) hear(Heard.Word(it.text)) }
        return a
    }
}
internal fun says(text: String) = { _: Request, _: Halt -> Answer(Note(true, listOf(Part.Text(text))), Why.DONE, Used(1200, 80)) }
internal fun calls(name: String, args: String) = { _: Request, _: Halt -> Answer(Note(true, listOf(Part.Call(UUID.randomUUID().toString(), name, JsonParser.parseString(args).asJsonObject))), Why.TOOLS, Used(900, 40)) }
internal class FakeVault(private val keys: MutableMap<String, String> = mutableMapOf()) : Vault {
    override fun get(id: String) = keys[id]
    override fun put(id: String, key: String) { keys[id] = key }
    override fun remove(id: String) { keys.remove(id) }
}

/** The whole app on a desk of its own, so the person's chats are never touched. */
class ChatScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private lateinit var desk: Desk

    @Before fun make() {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}")
        check(root.mkdirs())
    }
    @After fun clean() {
        ui.activity.deleteSharedPreferences(root.name)
        root.deleteRecursively()
    }
    private fun show(linked: Boolean = true, choices: Choices = Choices(Lang.EN)) {
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(if (linked) mutableMapOf("openai" to "k") else mutableMapOf()), connected = true, brainOf = { Fake(script) })
            desk.choose(if (linked) choices.copy(provider = "openai", models = mapOf("openai" to "test/model")) else choices)
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready == linked }
    }
    private fun wait(what: () -> Boolean) = ui.waitUntil(10_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun type(text: String) = ui.onNodeWithContentDescription("Message Alfa…").performTextInput(text)
    private fun press(label: String) = ui.onNodeWithContentDescription(label).performClick()
    private fun ask(text: String) { type(text); press("Send"); wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() } }

    /** Its window is measured with the bars of the system, and nothing may be lost under them. */
    @Test fun theLastLineOfALongFileIsInSight() {
        ui.runOnUiThread { ui.activity.setContent { AlfaTheme(false, Lang.EN) { FileView("a.txt", (1..300).joinToString("\n") { "line $it" }) { } } } }
        await("line 1")
        // A new window is told a moment later where the bars are, and the list gets shorter then.
        wait { ui.onNode(hasScrollToIndexAction()).performScrollToIndex(299); ui.onNodeWithText("line 300").isDisplayed() }
        ui.onNodeWithContentDescription("Close").assertIsDisplayed()
    }

    @Test fun chatsAreSeparateAndComeBack() {
        show()
        script += says("First answer"); script += says("Second answer")
        ask("Apples")
        await("First answer")
        press("New chat")
        await("How can I help?")
        ask("Pears")
        await("Second answer")
        ui.onNodeWithText("First answer").assertDoesNotExist()
        press("Alfa's menu")
        await("Today")
        ui.onNodeWithText("Apples").performClick()
        await("First answer")
        ui.onNodeWithText("Second answer").assertDoesNotExist()
        // A second desk on the same storage opens where the first one was.
        ui.activityRule.scenario.onActivity { a ->
            val again = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(), connected = true)
            a.setContent { AlfaTheme(false, again.lang) { Alfa(again) } }
        }
        await("First answer")
    }

    @Test fun workIsShownAndUndone() {
        show()
        script += calls("write_file", """{"path":"notes/plan.md","text":"# Plan"}"""); script += says("It is ready.")
        ask("Write a plan")
        await("1 file changed")
        val library = desk.projects.library(DEFAULT_PROJECT)
        assertEquals("# Plan", library.open(library.at("notes/plan.md")!!))
        ui.onNodeWithText("Undo").performScrollTo().performClick()
        await("Undone")
        assertNull(library.at("notes/plan.md"))
    }

    @Test fun deletingWaitsForTheAnswer() {
        show()
        val library = desk.projects.library(DEFAULT_PROJECT)
        library.put("keep.md", "text")
        script += calls("delete_file", """{"path":"keep.md"}"""); script += says("I left it.")
        type("Delete it"); press("Send")
        await("Alfa wants to delete this file")
        assertNotNull(library.at("keep.md"))
        ui.onNodeWithText("Don't allow").performClick()
        await("I left it.")
        assertNotNull(library.at("keep.md"))
    }

    @Test fun aRunningTurnCanBeStopped() {
        show()
        script += { _, halt -> halt.sleep(60_000); error("not stopped") }
        type("Long work"); press("Send")
        wait { ui.onAllNodesWithContentDescription("Stop").fetchSemanticsNodes().isNotEmpty() }
        press("Stop")
        await("Stopped")
        assertTrue(desk.runs.isEmpty())
    }

    @Test fun withoutAModelNothingIsSentAndTheMessageStays() {
        show(linked = false)
        type("My words"); press("Send")
        await("See a sample")
        assertEquals(0, desk.shown.turns.size)
        assertEquals("My words", desk.shown.draft)
        ui.onNodeWithText("See a sample").performClick()
        await("Sample, not a model's answer")
        wait { desk.runs.isEmpty() }
        assertTrue(desk.shown.turns.single().sample)
    }

    @Test fun bothLanguages() {
        show()
        press("گۆڕین بۆ کوردی")
        await("چۆن یارمەتیت بدەم؟")
        press("بەشەکانی ئەلفا")
        await("چاتی نوێ")
        ui.onNodeWithText("سێتینگ").performClick()
        await("زمان")
        ui.onNodeWithText("زمان").performScrollTo().performClick()
        ui.onNodeWithText("English").performClick()
        await("Settings")
        assertEquals(Lang.EN, desk.lang)
    }

    @Test fun aChatIsSentOnlyAfterAYes() {
        show(choices = Choices(Lang.EN, outside = Outside.ASK))
        script += says("Hello")
        type("Hi"); press("Send")
        await("Send this chat?")
        assertEquals(1, script.size)
        ui.onNodeWithText("Send").performClick()
        await("Hello")
    }
}
