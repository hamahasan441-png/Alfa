package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID

/** Papers in a chat and on the files screen. The programs that open them are played here; OfficeTest has the real ones. */
class PaperScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private val sent = mutableListOf<Request>()
    private var made: String? = null
    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit) = Ended(0, "", 5, files = mapOf("said.json" to """{"blocks":2,"pictures":0,"told":["1 place changed"],"text":[{"n":1,"text":"# نامەی فەرمی"},{"n":2,"text":"سڵاو لە هەمووان"}]}""") + (made?.let { mapOf("out.docx" to it) } ?: emptyMap())) }
    private fun word(n: Int) = desk.projects.papers.keep("PK\u0003\u0004 $n".toByteArray(), Paper.WORD)!!

    @Before fun show() {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}").also { check(it.mkdirs()) }
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("openai" to "k")), connected = true, brainOf = { Fake(script) }, lab = lab, press = AndroidPress(a), asset = { "" })
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "m")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready }
    }
    @After fun clean() { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun wait(what: () -> Boolean) = ui.waitUntil(10_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun press(label: String) = ui.onNodeWithContentDescription(label).performClick()

    @Test fun aWordFileIsSentReadChangedAndOpened() {
        val first = word(1)
        made = word(2)
        ui.runOnUiThread { desk.files = listOf(Attached("letter.docx", first)) }
        await("letter.docx")
        script += { r, _ -> sent += r; calls("read_file", """{"path":"letter.docx"}""")(r, Halt()) }
        script += { r, _ -> sent += r; calls("edit_document", """{"path":"letter.docx","steps":[{"do":"replace","old":"a","new":"b"}]}""")(r, Halt()) }
        script += says("I changed it.")
        ui.onNodeWithContentDescription("Message Alfa…").performTextInput("Fix this letter")
        press("Send")
        wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() }
        await("I changed it.")
        // The model hears of the file and how to read it, and never of the mark that stands for it.
        val told = sent[0].notes.flatMap { it.parts }.filterIsInstance<Part.Text>().joinToString { it.text }
        assertTrue(told, "letter.docx" in told && "read_file" in told && '\u0000' !in told)
        val turn = desk.shown.turns.single()
        assertEquals(mapOf("letter.docx" to first), turn.papers)
        assertEquals(listOf(Change("letter.docx", null, made)), turn.changes)
        // The sent file opens from the message.
        ui.onAllNodesWithText("letter.docx").onFirst().performScrollTo().performClick()
        await("نامەی فەرمی", true)
        await("سڵاو لە هەمووان", true)
        for (x in listOf("Save to phone", "Open in another app")) ui.onNodeWithContentDescription(x).assertIsDisplayed()
        press("Close")
        // A chat that is opened again still has it.
        assertEquals(mapOf("letter.docx" to first), desk.chats.open(desk.open.id)!!.turns.single().papers)
        ui.onNodeWithText("Undo").performScrollTo().performClick()
        await("Undone")
        assertNull(desk.projects.library(DEFAULT_PROJECT).at("letter.docx"))
    }

    @Test fun filesOfAProjectAreOpenedAsWhatTheyAre() {
        desk.projects.library(DEFAULT_PROJECT).save("cv.docx", word(3))
        press("Alfa's menu")
        await("Projects and files")
        ui.onNodeWithText("Projects and files").performClick()
        await("cv.docx")
        ui.onNodeWithText("Add a file or ZIP").assertIsDisplayed()
        ui.onNodeWithText("cv.docx").performClick()
        await("نامەی فەرمی", true)
        assertTrue(ui.onAllNodesWithText("DOCX", true).fetchSemanticsNodes().isNotEmpty())
        press("Close")
        wait { ui.onAllNodesWithText("نامەی فەرمی", true).fetchSemanticsNodes().isEmpty() }
    }
}
