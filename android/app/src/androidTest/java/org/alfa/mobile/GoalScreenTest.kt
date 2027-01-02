package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Everyone who works on a goal, told apart by their instructions. The last answer of each repeats. */
internal class Cast(vararg parts: Pair<String, List<(Request, Halt) -> Answer>>, override val name: String = "test/model") : Brain {
    private val left = ConcurrentHashMap(parts.associate { (who, steps) -> who to steps.toMutableList() })
    val seen = CopyOnWriteArrayList<Pair<String, String>>()
    override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
        halt.check()
        val s = request.system
        val who = when { "Right now you plan" in s -> "plan"; "one round of it" in s -> "work"; "You are a checker and" in s -> "check"; "has ended and they" in s -> "end"; else -> "other" }
        seen += who to request.notes.last().parts.joinToString { if (it is Part.Result) it.text else (it as? Part.Text)?.text.orEmpty() }
        val step = synchronized(left) { left.getValue(who).let { if (it.size > 1) it.removeAt(0) else it[0] } }
        return step(request, halt).also { a -> a.note.parts.forEach { if (it is Part.Text) hear(Heard.Word(it.text)) } }
    }
    fun count(who: String) = seen.count { it.first == who }
}

/** Goals as a person meets them: chosen, limited, followed and gone on with. */
class GoalScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private lateinit var desk: Desk
    @Volatile private var brain: Brain = Cast()
    private val links = CopyOnWriteArrayList<String>()
    /** A program "need WORD" ends well when app.py holds that word. */
    private val lab = object : Lab {
        override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended {
            val want = program.code.orEmpty().substringAfter("need ", "")
            return if (want in program.files["app.py"].orEmpty()) Ended(0, "ok") else Ended(1, "$want is missing")
        }
    }

    @Before fun make() {
        root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}")
        check(root.mkdirs())
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("openai" to "k", "mistral" to "k")), connected = true, brainOf = { links += it.toString(); brain }, lab = lab)
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "test/model")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready }
    }
    @After fun clean() { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun wait(what: () -> Boolean) = ui.waitUntil(15_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun done() = wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() && !desk.shown.turns.last().busy }

    private val proofs = calls("set_proofs", """{"proofs":[{"text":"It adds","language":"python","code":"need add"},{"text":"It takes away","language":"python","code":"need sub"}]}""")
    private fun write(text: String) = calls("write_file", """{"path":"app.py","text":"$text"}""")
    private val right = listOf(calls("run_code", """{"language":"python","code":"import app"}"""), calls("verdict", """{"ok":true,"say":"right"}"""))

    private fun goal() {
        ui.onNodeWithText("Auto").performClick()
        await("Goal"); ui.onNodeWithText("Goal").performClick()
        wait { desk.choices.mode == Mode.GOAL }
    }
    private fun send(text: String, hint: String = "Write your goal…") {
        ui.onNodeWithContentDescription(hint).performTextInput(text)
        // The IME can still be resizing the window. Activate the visible button by its semantics.
        wait { desk.shown.draft == text }
        ui.onNodeWithContentDescription("Send").assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test fun aGoalIsChosenLimitedAndReached() {
        brain = Cast("plan" to listOf(proofs, says("Two parts.")), "work" to listOf(write("add"), says("Adds now."), write("add sub"), says("Takes away now.")), "check" to right + right, "end" to listOf(says("The calculator is ready.")))
        goal()
        ui.onNodeWithText("1 h").performClick()
        await("Time for a goal")
        ui.onNodeWithText("30 min").performClick(); ui.onNodeWithText("5M tokens").performScrollTo().performClick()
        wait { desk.choices.minutes == 30 && desk.choices.cap == 5000 }
        ui.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.Dismiss)).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.Dismiss)
        wait { ui.onAllNodesWithText("Time for a goal").fetchSemanticsNodes().isEmpty() }
        send("A calculator"); done()
        assertEquals(End.DONE, desk.shown.turns.last().end)
        ui.onNodeWithText("The calculator is ready.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("After the last change the code was run and ended without an error.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Go on with the goal").assertDoesNotExist()
        ui.onNodeWithText("Goal reached").performScrollTo().assertIsDisplayed()
        assertEquals(2, ui.onAllNodesWithText("Proven by running it", true).fetchSemanticsNodes().size)
        ui.onNodeWithText("It adds").performScrollTo().performClick()
        await("need add")
        // It is there when the chat is opened again.
        val kept = desk.chats.open(desk.shown.id)!!.turns.single().goal!!
        assertTrue(kept.confirmed && kept.rounds == 2)
    }

    @Test fun aLimitStopsItAndItGoesOnFromThere() {
        fun dear(step: (Request, Halt) -> Answer) = { r: Request, h: Halt -> step(r, h).let { Answer(it.note, it.why, Used(600_000, 0)) } }
        val b = Cast("plan" to listOf(proofs, says("Two parts.")), "work" to listOf(dear(write("add")), write("add sub"), says("Done.")), "check" to right + right, "end" to listOf(says("Ready.")))
        brain = b
        ui.runOnUiThread { desk.choose(desk.choices.copy(mode = Mode.GOAL, cap = 500)) }
        send("A calculator"); done()
        assertEquals(End.LIMIT, desk.shown.turns.last().end)
        await("This request reached its token limit, so Alfa stopped.")
        assertEquals("the conditions are tried once more, which costs nothing", listOf(true, false), desk.shown.turns.last().goal!!.proofs.map { it.ok })
        val planned = b.count("plan")
        ui.onNodeWithText("Go on with the goal").performScrollTo().performClick()
        wait { desk.shown.turns.size == 2 }; done()
        assertEquals(End.DONE, desk.shown.turns.last().end)
        assertEquals(planned, b.count("plan"))
        assertEquals("A calculator", desk.shown.turns.last().goal!!.text)
    }

    @Test fun anAnswerBelongsToItsGoal() {
        brain = Cast("plan" to listOf(calls("ask_person", """{"question":"Which colour?","choices":["Red","Blue"]}"""), calls("set_proofs", """{"proofs":[{"text":"It adds","language":"python","code":"need add"}]}"""), says("ok")), "work" to listOf(write("add"), says("ok")), "check" to right + right, "end" to listOf(says("Ready.")))
        ui.runOnUiThread { desk.choose(desk.choices.copy(mode = Mode.GOAL)) }
        send("A calculator")
        await("Blue"); ui.onNodeWithText("Blue").performClick()
        wait { desk.shown.turns.size == 2 }; done()
        assertEquals("A calculator\n\nWhich colour?\nBlue", desk.shown.turns.last().goal!!.text)
        assertEquals(End.DONE, desk.shown.turns.last().end)
    }

    @Test fun aCheckerMayBeAnotherModel() {
        brain = Cast("other" to listOf(calls("run_helpers", """{"title":"Look","jobs":[{"name":"c","kind":"check","role":"r","ask":"look"}]}"""), says("Done.")), "check" to right)
        ui.runOnUiThread { desk.helper(Sort.CHECK, "mistral|judge-1") }
        // The way people really write it, with either of the two letters.
        ui.onNodeWithContentDescription("Message Alfa…").performTextInput("ئەلترا، بیپشکنە")
        // The IME can still be resizing the window. Activate the visible button by its semantics.
        wait { desk.shown.draft == text }
        ui.onNodeWithContentDescription("Send").assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick); done()
        assertTrue(desk.shown.turns.last().ultra)
        assertEquals(listOf("openai api.openai.com test/model", "mistral api.mistral.ai judge-1"), links.toList())
        ui.onNodeWithContentDescription("Alfa's menu").performClick()
        ui.onNodeWithText("Settings").performClick()
        await("Mistral", part = true)
        ui.onNodeWithText("Model for the checker").performScrollTo().performClick()
        await("The model of the chat"); ui.onAllNodesWithText("The model of the chat").onLast().performClick()
        wait { desk.choices.helpers.isEmpty() }
    }
}
