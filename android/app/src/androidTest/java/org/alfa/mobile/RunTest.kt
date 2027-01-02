package org.alfa.mobile

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Running code from the chat, with an engine played by a few lines. The real one is in EngineTest. */
class RunTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private val ran = CopyOnWriteArrayList<Program>()
    @Volatile private var play: (Program, Halt, (String) -> Unit) -> Ended = { _, _, _ -> Ended(0, "42\n", 1300) }
    private val lab = object : Lab { override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended { ran += program; return play(program, halt, hear) } }

    @Before fun make() {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}")
        check(root.mkdirs())
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("openai" to "k")), connected = true, brainOf = { Fake(script) }, lab = lab)
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "test/model")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready }
    }
    @After fun clean() {
        ui.activity.deleteSharedPreferences(root.name)
        root.deleteRecursively()
    }
    private fun wait(what: () -> Boolean) = ui.waitUntil(10_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun ask(text: String) {
        ui.onNodeWithContentDescription("Message Alfa…").performTextInput(text)
        // The IME can still be resizing the window. Activate the visible button by its semantics.
        wait { desk.shown.draft == text }
        ui.onNodeWithContentDescription("Send").assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() }
    }
    private fun picture() = ByteArrayOutputStream().also { Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    @Test fun aProgramIsChosenToRunAfterTheWork() {
        val project = DEFAULT_PROJECT.id
        desk.projects.library(DEFAULT_PROJECT).save("check.py", "print('fine')")
        ui.activityRule.scenario.onActivity { a -> a.setContent { AlfaTheme(false, desk.lang) { androidx.compose.runtime.CompositionLocalProvider(LocalBench provides desk.bench(Talk("", project))) { FileView("check.py", "print('fine')") {} } } } }
        ui.onNodeWithTag("after").performClick()
        wait { desk.choices.after[project] == "check.py" }
        ui.onNodeWithTag("after").performClick()
        wait { desk.choices.after.isEmpty() }
    }

    @Test fun aCodeBlockRunsAndStops() {
        script += says("Here:\n\n```python\nprint(6 * 7)\n```")
        ask("Six times seven?")
        ui.onNodeWithText("Run").performScrollTo().assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        wait { ran.isNotEmpty() }
        await("42")
        await("Finished in 1.3 s")
        assertEquals("print(6 * 7)", ran.single().code)
        play = { _, halt, hear -> hear("half way\n"); while (true) { halt.check(); Thread.sleep(20) }; @Suppress("UNREACHABLE_CODE") Ended(0, "") }
        ui.onNodeWithText("Run again").performClick()
        await("half way")
        ui.onNodeWithText("Stop").performClick()
        await("Stopped")
        play = { _, _, _ -> Ended(1, "Traceback\nNameError: x\n", 10, files = mapOf("made.txt" to "hello from it")) }
        ui.onNodeWithText("Run again").performClick()
        await("Ended with an error, code 1")
        ui.onNodeWithText("made.txt").performScrollTo().performClick()
        await("hello from it")
    }

    @Test fun aProgramThatAsksWaitsForItsInput() {
        script += says("```python\nprint(input())\n```")
        ask("Echo")
        ui.onNodeWithText("Run").performScrollTo().assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        await("Ready")
        assertTrue(ran.isEmpty())
        ui.onNodeWithText("What the program will read, one answer per line").performTextInput("salam")
        ui.onAllNodesWithText("Run").onLast().performClick()
        await("42")
        assertEquals("salam", ran.single().input)
    }

    @Test fun alfaRunsItsWorkAndShowsThePicture() {
        script += calls("write_file", """{"path":"plot.py","text":"draw()"}""")
        script += calls("run_code", """{"path":"plot.py"}""")
        script += says("It works.")
        play = { _, _, _ -> Ended(0, "drawn\n", 900, pictures = listOf(picture())) }
        ask("Draw it")
        await("It works.")
        assertEquals("plot.py", ran.single().path)
        assertEquals("draw()", ran.single().files["plot.py"])
        wait { ui.onAllNodesWithContentDescription("Alfa's picture").fetchSemanticsNodes().isNotEmpty() }
        val kept = desk.shown.turns.last().shots.single()
        assertTrue(desk.chats.picture(kept).isFile)
        desk.chats.delete(desk.shown.id)
        assertFalse(desk.chats.picture(kept).exists())
    }
}
