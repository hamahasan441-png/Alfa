package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Several models for one message, connections inside the chat, and ZIP files. */
class TogetherTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private val fake = FakeHub()
    private val asked = CopyOnWriteArrayList<Pair<String, Request>>()
    private val near = listOf(LocalModel("My GGUF.gguf", 4, "b".repeat(64), false), LocalModel("Other.litertlm", 4, "c".repeat(64), false))

    private inner class Named(override val name: String) : Brain {
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            asked += name to Request(request.system, request.notes.toList(), request.tools, request.level)
            return says("$name says so")(request, halt).also { hear(Heard.Word("$name says so")) }
        }
    }

    @Before fun make() { root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}"); check(root.mkdirs()) }
    @After fun clean() { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun show(github: Boolean = false) {
        ui.activityRule.scenario.onActivity { a ->
            val vault = FakeVault(mutableMapOf("openai" to "k", "mistral" to "k")).apply { if (github) put("github", Badge("t", login = "me").encode()) }
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), vault, connected = true, brainOf = { Named(it.model) }, hub = fake.hub(vault), pause = 20,
                phoneBrain = { s, _ -> Named(s.name) }, phoneModels = { near }, offersOf = { l -> listOf("one", "two", "three").map { Offer("${l.provider.id}-$it", "${l.provider.id}-$it") } })
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "openai-one")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready && (desk.account != null) == github }
    }
    private fun wait(what: () -> Boolean) = ui.waitUntil(15_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun press(label: String) = ui.onNodeWithContentDescription(label).performClick()
    private fun tap(text: String) { await(text); ui.onNodeWithText(text).performClick() }
    private fun send(text: String) { ui.onNodeWithContentDescription("Message Alfa…").performTextInput(text); press("Send") }
    private fun sheet() { press("Connections: GitHub and servers"); await("Servers and tools") }

    @Test fun severalModelsAreChosenAndAllAnswer() {
        show()
        ui.runOnUiThread { desk.choose(desk.choices.copy(outside = Outside.ASK)) }
        ui.onNodeWithText("\u2068openai-one\u2069").performClick()
        ui.onNodeWithText("Together").performClick()
        tap("openai-two")
        tap("Mistral"); tap("mistral-one")
        tap("On this phone"); tap("\u2068My GGUF\u2069")
        wait { desk.together.size == 3 }
        // Three are enough: the fourth cannot be chosen.
        ui.onNodeWithText("\u2068Other\u2069").assertIsNotEnabled()
        ui.onNodeWithText("Together · 3").assertExists()
        ui.onNodeWithContentDescription("Close sheet").performSemanticsAction(SemanticsActions.OnClick)
        await("+ 3", true)
        send("Which is best?")
        // Whoever will hear it is named before anything leaves.
        wait { desk.consent != null }
        await("Mistral", true)
        ui.runOnUiThread { desk.agree(true) }
        wait { desk.runs.isEmpty() && desk.shown.turns.lastOrNull()?.end == End.DONE }
        assertEquals("openai-one says so", desk.shown.turns.single().answer)
        assertEquals(listOf("My GGUF", "mistral-one", "openai-one", "openai-two"), asked.map { it.first }.sorted())
        val lead = asked.single { it.first == "openai-one" }.second.notes.last().text
        for (x in listOf("openai-two says so", "mistral-one says so", "My GGUF says so")) assertTrue(x in lead)
        await("Several models together", true)
    }

    @Test fun aModelOnThePhoneLeadsOnlyItsOwnKind() {
        show()
        ui.runOnUiThread { desk.together("mistral|mistral-one"); desk.together(near[1].selection.key); desk.selectPhone(near[0].selection) }
        wait { desk.local && desk.together == listOf(near[1].selection.key) }
        ui.runOnUiThread { desk.send("Keep this here") }
        wait { desk.runs.isEmpty() && desk.shown.turns.lastOrNull()?.end == End.DONE }
        assertEquals(setOf("My GGUF", "Other"), asked.map { it.first }.toSet())
    }

    @Test fun gitHubIsConnectedAndARepositoryChosenInsideTheChat() {
        fake.installed = true
        show()
        sheet()
        ui.onNodeWithText("Sign in with GitHub").performClick()
        // Each step by itself, so that a failure names the one that did not happen.
        wait { fake.sent.isNotEmpty() }
        wait { desk.account?.login == "me" }
        await("Choose a repository")
        // Right after the sign-in the list of repositories is there.
        await("me/app")
        ui.onNodeWithText("me/app").performClick()
        wait { desk.repo(desk.shown.project)?.name == "me/app" }
        sheet()
        await("This chat is on it")
        ui.onNodeWithText("Choose a repository").performClick()
        // One that is not in the list, by its address.
        await("me/app")
        ui.onNodeWithContentDescription("Search, or owner/name or a link").performTextInput("https://github.com/other/tool/tree/main")
        tap("\u2068other/tool\u2069")
        wait { desk.repo(desk.shown.project)?.name == "other/tool" }
    }

    @Test fun serversAreSwitchedInsideTheChat() {
        show(github = true)
        ui.runOnUiThread { desk.keep(Server("s1", "My server", "mcp.test", true, listOf(Ability("a", "A", "", "{}", true)))) }
        wait { desk.servers.size == 1 }
        sheet()
        ui.onNodeWithText("\u2068My server\u2069").performScrollTo().performClick()
        wait { !desk.servers.single().on }
        ui.onNodeWithText("Add another server, or manage them").performScrollTo().performClick()
        wait { ui.onAllNodesWithText("Servers and tools").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun aZipIsSentUnpackedAndTheProjectLeavesAsOne() {
        show()
        val zip = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, t) in listOf("site/index.html" to "<p>hi</p>", "site/app.exe" to "MZ")) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()) } } }.toByteArray()
        ui.runOnUiThread { desk.files = listOf(Attached("site.zip", desk.projects.papers.keep(zip, Paper.ZIP)!!)) }
        await("site.zip")
        send("What is in it?")
        wait { desk.runs.isEmpty() && desk.shown.turns.lastOrNull()?.end == End.DONE }
        val told = asked.single().second.notes.last().text
        assertTrue(told, "site/index.html" in told && "app.exe" in told && '\u0000' !in told)
        val shelf = desk.shelf(desk.shown)!!
        assertEquals("<p>hi</p>", shelf.open(shelf.at("site/index.html")!!))
        press("Add"); await("Project files as ZIP"); ui.onNodeWithText("Project files as ZIP").performScrollTo().performClick()
        await("1 file", true)
        ui.onNodeWithText("Save to phone").assertIsDisplayed(); ui.onNodeWithText("Share").assertIsDisplayed()
    }
}
