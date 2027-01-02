package org.alfa.mobile

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Diagrams and formulas in a chat, with a pen that is played. The real one is in PenTest. */
class DrawTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private val asked = CopyOnWriteArrayList<Sketch>()
    private val pen = object : Pen {
        override suspend fun draw(s: Sketch): Drawn {
            asked += s
            if ("broken" in s.text) return Drawn(null, trouble = "Parse error on line 2")
            val file = File(root, "drawn${asked.size}.png")
            file.outputStream().use { Bitmap.createBitmap(300, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.GREEN) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return if (s.kind == Sketch.Kind.INLINE) Drawn(file, 30f, 14f) else Drawn(file, 300f, 120f)
        }
    }

    @Before fun make() {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}")
        check(root.mkdirs())
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("openai" to "k")), connected = true, brainOf = { Fake(script) }, pen = pen)
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "test/model")))
            a.setContent { AlfaTheme(false, desk.lang) { CompositionLocalProvider(LocalPen provides desk.pen) { Alfa(desk) } } }
        }
        wait { desk.loaded && desk.ready }
    }
    @After fun clean() { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun wait(what: () -> Boolean) = ui.waitUntil(10_000) { ui.waitForIdle(); what() }
    private fun tagged(tag: String) = ui.onAllNodesWithTag(tag, true).fetchSemanticsNodes().size
    private fun ask(text: String) {
        ui.onNodeWithContentDescription("Message Alfa…").performTextInput(text)
        wait { desk.shown.draft == text }
        ui.onNodeWithContentDescription("Send").performSemanticsAction(SemanticsActions.OnClick)
        wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() }
    }

    @Test fun aDiagramIsDrawnOpenedAndShownAsText() {
        script += says("So:\n\n```mermaid\nflowchart TD\nA --> B\n```\n\nDone.")
        ask("Draw it")
        wait { tagged("diagram") == 1 }
        assertEquals(Sketch(Sketch.Kind.DIAGRAM, "flowchart TD\nA --> B", false), asked.distinct().single())
        ui.onNodeWithContentDescription("Text of the diagram").performScrollTo().performClick()
        wait { ui.onAllNodesWithText("flowchart TD", true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, tagged("diagram"))
        ui.onNodeWithText("Show the drawing").performScrollTo().performClick()
        wait { tagged("diagram") == 1 }
        ui.onNodeWithTag("diagram", true).performScrollTo().performClick()
        wait { ui.onAllNodesWithText("Share").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun whatCannotBeDrawnIsShownAsItWasWritten() {
        script += says("```mermaid\nflowchart broken\n```")
        ask("Draw it")
        wait { ui.onAllNodesWithText("This could not be drawn, so its text is shown.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("flowchart broken", true).assertExists()
        assertEquals(0, tagged("diagram"))
    }

    @Test fun formulasStandInTheirLineAndOnTheirOwn() {
        script += says("The area is \\(\\pi r^2\\), for $5 and $6.\n\n$$\\frac{a}{b}$$")
        ask("Area?")
        wait { tagged("formula") == 1 && asked.any { it.kind == Sketch.Kind.INLINE } }
        assertEquals(setOf("\\pi r^2", "\\frac{a}{b}"), asked.map { it.text }.toSet())
        ui.onNode(hasText("for $5 and $6.", true)).assertExists()
    }
}
