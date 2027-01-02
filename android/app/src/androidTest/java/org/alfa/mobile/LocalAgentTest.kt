package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.fot.core.phonemodel.ModelAnswer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** Real Desk, composer, permission queue and project. Only model generation is scripted. */
class LocalAgentTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun agentStaysLocalHonorsApprovalAndNeverSilentlyUploadsHistory() {
        val root = File(ui.activity.cacheDir, "local-agent-${UUID.randomUUID()}").also { check(it.mkdirs()) }
        val selection = PhoneSelection("a".repeat(64), false)
        val remote = AtomicInteger()
        val generations = AtomicInteger()
        lateinit var desk: Desk
        try {
            ui.activityRule.scenario.onActivity { activity ->
                val prefs = activity.getSharedPreferences(root.name, Context.MODE_PRIVATE)
                prefs.edit().putString("local.sha", selection.sha).apply()
                desk = Desk(root, prefs, FakeVault(mutableMapOf("openai" to "test")), connected = CONNECTED,
                    brainOf = { remote.incrementAndGet(); error("Unexpected provider") },
                    phoneBrain = { chosen, lang ->
                        check(chosen == selection)
                        LocalBrain("test", lang, 6) { q, _ ->
                            check("local.md uses the private template" in q.system && "other project only" !in q.system)
                            check(listOf("web_search", "open_page", "find_ability", "github_issues").none { it in q.system })
                            val text = when (generations.incrementAndGet()) {
                                1 -> """ALFA_TOOL {"name":"write_file","args":{"path":"local.md","text":"Local only"}}"""
                                2 -> { check("Result write_file" in q.user); "File saved locally" }
                                else -> error("Unexpected generation")
                            }
                            ModelAnswer(ModelAnswer.State.DONE, text, 30, 0, 0)
                        }
                    })
                desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "test"),
                    web = true, ask = Ask.ALWAYS, background = false, outside = Outside.AUTO))
                activity.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
            }
            ui.waitUntil(10000) { ui.waitForIdle(); desk.loaded && desk.ready }
            val project = ui.runOnIdle { desk.shown.project }
            desk.memories.add(project, "local.md uses the private template")
            repeat(10) { desk.memories.add(project, "Filler note $it") }
            desk.memories.add(UUID.randomUUID().toString(), "local.md other project only")
            ui.onNodeWithContentDescription("Message Alfa…").performTextInput("Write local.md")
            // The IME can still be resizing the window. Activate the visible button by its semantics.
            ui.waitUntil(10000) { ui.waitForIdle(); desk.shown.draft == "Write local.md" }
            ui.onNodeWithContentDescription("Send").assertIsDisplayed().assertIsEnabled()
                .performSemanticsAction(SemanticsActions.OnClick)
            ui.waitUntil(10000) { ui.waitForIdle(); desk.permit != null || desk.shown.turns.lastOrNull()?.end == End.FAILED }
            ui.runOnIdle {
                assertEquals("write_file", desk.permit?.call?.name)
                desk.permit!!.answer(true)
            }
            ui.waitUntil(10000) { ui.waitForIdle(); desk.runs.isEmpty() }
            ui.runOnIdle {
                val turn = desk.shown.turns.single()
                assertFalse(turn.sample)
                assertEquals(End.DONE, turn.end)
                assertEquals("File saved locally", turn.answer)
                assertEquals("Local only", turn.changes.single().after)
                assertEquals(mapOf("local.md" to true), turn.readBack)
                assertEquals(0L, desk.month)
                assertEquals(2, generations.get())
                desk.follow(desk.shown)
                assertTrue(desk.follows.isEmpty())
                desk.selectPhone(null)
                if (CONNECTED) {
                    desk.follow(desk.shown)
                    assertTrue(desk.follows.isEmpty())
                    assertNotNull(desk.consent)
                    desk.agree(false)
                    desk.send("Next question")
                    assertNotNull(desk.consent)
                    desk.agree(false)
                }
                assertEquals(0, remote.get())
            }
        } finally {
            ui.activityRule.scenario.onActivity { it.setContent {} }
            ui.waitForIdle()
            ui.activity.deleteSharedPreferences(root.name)
            root.deleteRecursively()
        }
    }
}
