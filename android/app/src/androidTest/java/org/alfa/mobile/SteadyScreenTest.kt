package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** A chat through a lost connection and a closed app, as a person sees it. */
class SteadyScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val script = mutableListOf<(Request, Halt) -> Answer>()
    private val moments = CopyOnWriteArrayList<Moment>()
    private lateinit var root: File
    private lateinit var desk: Desk
    @Volatile private var online = true

    /** The app as the system starts it: the same files and choices, and nothing else from before. */
    private fun launch(): Desk {
        lateinit var d: Desk
        ui.activityRule.scenario.onActivity { a ->
            d = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(mutableMapOf("anthropic" to "k")), connected = true, brainOf = { Fake(script) },
                working = { m, _, _ -> moments += m }, rest = { k, n -> PATIENT(k, n)?.let { 50L } })
            if (d.choices.provider.isEmpty()) d.choose(Choices(Lang.EN, provider = "anthropic", models = mapOf("anthropic" to "m"), ask = Ask.ALWAYS))
            a.setContent { AlfaTheme(false, d.lang) { Alfa(d) } }
        }
        return d.also { x -> wait { x.loaded && x.ready } }
    }
    @Before fun show() { root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}").also { check(it.mkdirs()) }; desk = launch() }
    @After fun clean() { desk.runs.values.forEach { it.halt.stop() }; ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun wait(what: () -> Boolean) = ui.waitUntil(15_000) { ui.waitForIdle(); what() }
    private fun shown(text: String, part: Boolean = true) = ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty()

    @Test fun waitsForTheConnection() {
        online = false
        val ask: (Request, Halt) -> Answer = { r, h -> if (online) says("Back again.")(r, h) else throw Trouble(Trouble.Kind.OFFLINE) }
        repeat(200) { script += ask }
        ui.runOnUiThread { desk.send("Hello") }
        wait { shown("Waiting for the connection") }
        assertTrue(desk.busy(desk.shown.id))
        online = true
        wait { desk.runs.isEmpty() }
        assertEquals("Back again.", desk.shown.turns.single().answer); assertEquals(End.DONE, desk.shown.turns.single().end)
        ui.onNodeWithText("Waiting for the connection", true).assertDoesNotExist()
    }

    @Test fun goesOnAfterTheSystemClosedTheApp() {
        script += calls("write_file", """{"path":"plan.md","text":"one"}""")
        // The app is closed while this answer is awaited.
        val gone = java.util.concurrent.CountDownLatch(1)
        script += { _, h -> gone.countDown(); while (true) h.sleep(50); @Suppress("UNREACHABLE_CODE") error("") }
        ui.runOnUiThread { desk.send("Make a plan") }
        wait { desk.permit != null }
        ui.runOnUiThread { desk.permit!!.answer(true) }
        wait { gone.count == 0L }
        val id = desk.shown.id
        // What the disk holds at this moment is all that the next start gets.
        val disk = File(root, "chats/$id.json").readText()
        val kept = ui.activity.getSharedPreferences(root.name, Context.MODE_PRIVATE).getString("going", "")!!
        assertTrue(id in kept && "plan.md" in disk)
        val first = desk
        ui.runOnUiThread { first.stop() }
        wait { first.runs.isEmpty() }
        File(root, "chats/$id.json").writeText(disk)
        ui.activity.getSharedPreferences(root.name, Context.MODE_PRIVATE).edit().putString("going", kept).commit()
        script.clear()
        var notes = emptyList<Note>()
        script += { r, h -> notes = r.notes; says("The plan is written.")(r, h) }
        desk = launch()
        wait { desk.runs.isEmpty() && desk.shown.turns.single().end == End.DONE }
        assertEquals(id, desk.shown.id)
        assertEquals("The plan is written.", desk.shown.turns.single().answer)
        assertEquals(1, notes.flatMap { it.parts }.filterIsInstance<Part.Result>().count { !it.error && it.name == "write_file" })
        assertEquals(listOf("plan.md"), desk.shown.turns.single().changes.map { it.path })
        assertEquals("", ui.activity.getSharedPreferences(root.name, Context.MODE_PRIVATE).getString("going", ""))
        // What closes the app again and again is left to the person.
        ui.runOnUiThread { }
        File(root, "chats/$id.json").writeText(disk)
        ui.activity.getSharedPreferences(root.name, Context.MODE_PRIVATE).edit().putString("going", "$id 3 ${System.currentTimeMillis()}").commit()
        desk = launch()
        assertTrue(desk.runs.isEmpty())
        ui.onNodeWithText("The app was closed in the middle of this.").assertExists()
        script += says("Finished.")
        ui.onNodeWithText("Go on").performScrollTo().performClick()
        wait { desk.runs.isEmpty() && desk.shown.turns.single().end == End.DONE }
        assertEquals("Finished.", desk.shown.turns.single().answer)
        // What the model of the phone had begun does not go on with a provider until the person says so.
        File(root, "chats/$id.json").writeText(disk)
        Chats(File(root, "chats")).let { c -> val t = c.open(id)!!; assertTrue(t.turns.single().cut); c.save(t.copy(turns = t.turns.map { it.copy(model = LOCAL_PREFIX + "CPU") })) }
        ui.activity.getSharedPreferences(root.name, Context.MODE_PRIVATE).edit().putString("going", "$id 0 ${System.currentTimeMillis()}").commit()
        script.clear()
        desk = launch()
        assertTrue(desk.runs.isEmpty())
        ui.runOnUiThread { desk.goOn(); assertTrue(desk.runs.isEmpty()); assertNotNull(desk.consent); desk.agree(false) }
    }

    @Test fun aQuestionIsAnsweredFromOutside() {
        script += calls("write_file", """{"path":"a.md","text":"one"}"""); script += says("Written.")
        ui.runOnUiThread { desk.send("Write it") }
        wait { desk.permit != null }
        assertEquals(listOf(Moment.START, Moment.WAITS), moments.toList())
        assertFalse(desk.active)
        val p = desk.permit!!
        ui.runOnUiThread { assertFalse(desk.answer(desk.shown.id, "other", true)); assertFalse(desk.answer("other", p.id, true)); assertTrue(desk.answer(desk.shown.id, p.id, true)) }
        wait { desk.runs.isEmpty() }
        assertEquals(listOf(Moment.START, Moment.WAITS, Moment.ANSWERED, Moment.DONE), moments.toList())
        assertEquals("Written.", desk.shown.turns.single().answer)
        ui.runOnUiThread { assertFalse(desk.answer(desk.shown.id, p.id, true)) }
    }
}
