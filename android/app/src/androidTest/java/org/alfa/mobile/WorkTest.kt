package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.gson.JsonParser
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** GitHub played by a few lines of code, without any network. */
internal class FakeHub {
    val got = CopyOnWriteArrayList<String>()
    val sent = CopyOnWriteArrayList<String>()
    /** What the checks say about each commit, in the order the commits are made. */
    val verdicts = mutableListOf<String>()
    @Volatile var commits = 0
    @Volatile var head = ""
    /** Whether the GitHub App was given a repository. */
    @Volatile var installed = false
    private fun sha(n: Int) = "c$n".padEnd(40, '0')
    fun hub(vault: Vault) = GitHub(vault, "https://api.test", "https://site.test", dial = ::Line)

    private fun answer(method: String, path: String, body: String): Pair<Int, ByteArray> {
        fun ok(s: String) = 200 to s.toByteArray()
        return when {
            path.endsWith("/login/device/code") -> ok("""{"device_code":"d","user_code":"WDJB-MJHT","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}""").also { sent += body }
            path.endsWith("/login/oauth/access_token") -> ok("""{"access_token":"one","expires_in":28800,"refresh_token":"r1"}""")
            path.startsWith("/user/installations?") -> ok(if (installed) """{"installations":[{"id":5}]}""" else """{"installations":[]}""")
            path.startsWith("/user/installations/5/repositories") -> ok("""{"repositories":[{"id":7,"full_name":"me/app","private":true,"default_branch":"main","size":2100}]}""")
            path == "/repos/other/tool" -> ok("""{"id":9,"full_name":"other/tool","private":false,"default_branch":"main","size":40}""")
            path.startsWith("/user/repos") -> ok("""[{"id":7,"full_name":"me/app","private":true,"default_branch":"main","size":2100},{"id":8,"full_name":"me/notes","private":false,"default_branch":"trunk","size":80}]""")
            path.endsWith("/user") -> ok("""{"login":"me"}""")
            path.endsWith("/branches?per_page=100&page=1") -> ok("""[{"name":"main"},{"name":"dev"}]""")
            path.endsWith("/git/ref/heads/main") -> ok("""{"object":{"sha":"${"a".repeat(40)}"}}""")
            "/git/ref/heads/alfa/" in path -> ok("""{"object":{"sha":"$head"}}""")
            "/zipball/" in path -> 200 to ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, t) in listOf("README.md" to "# App", "src/login.kt" to "fun login() = false\n")) { z.putNextEntry(ZipEntry("me-app-a/$n")); z.write(t.toByteArray()) } } }.toByteArray()
            method == "GET" && "/git/commits/" in path -> ok("""{"tree":{"sha":"t"}}""")
            method == "GET" && "/git/trees/" in path -> ok("""{"tree":[{"path":"src","mode":"040000","type":"tree","sha":"s"},{"path":"login.kt","mode":"100644","type":"blob","sha":"l"}]}""")
            path.endsWith("/git/trees") -> { sent += body; ok("""{"sha":"t2"}""") }
            path.endsWith("/git/commits") -> { head = sha(++commits); ok("""{"sha":"$head"}""") }
            path.endsWith("/pulls") || path.endsWith("/pulls/3") -> ok("""{"number":3,"html_url":"https://github.com/me/app/pull/3","state":"open","draft":true,"head":{"sha":"$head"}}""")
            "/actions/runs?" in path -> ok("""{"workflow_runs":[{"id":$commits,"name":"CI","status":"completed","conclusion":"${verdicts.getOrElse(commits - 1) { "success" }}"}]}""")
            path.contains("/jobs?") -> ok("""{"jobs":[{"id":9,"name":"test","status":"completed","conclusion":"${verdicts.getOrElse(commits - 1) { "success" }}","html_url":"https://github.com/me/app/runs/9","steps":[{"name":"Unit tests","conclusion":"${verdicts.getOrElse(commits - 1) { "success" }}"}]}]}""")
            path.endsWith("/logs") -> ok("expected true but was false\n##[error]exit 1")
            "/status?" in path -> ok("""{"statuses":[]}""")
            else -> ok("""{"ref":"x"}""")
        }
    }
    private inner class Line(url: URL) : HttpURLConnection(url) {
        private val out = ByteArrayOutputStream()
        private val reply by lazy { got += "$requestMethod ${url.file}"; answer(requestMethod, url.file, out.toString()) }
        override fun getOutputStream() = out
        override fun getResponseCode() = reply.first
        override fun getInputStream() = ByteArrayInputStream(reply.second)
        override fun getHeaderField(name: String?): String? = null
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
    }
}

/** Several chats at work, a repository from its first message to green checks, and workflows. */
class WorkTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var root: File
    private lateinit var desk: Desk
    private val fake = FakeHub()
    private val script = mutableListOf<(Request, Halt) -> Answer>()

    @Before fun make() { root = File(ui.activity.cacheDir, "test-${UUID.randomUUID()}"); check(root.mkdirs()) }
    @After fun clean() { ui.activity.deleteSharedPreferences(root.name); root.deleteRecursively() }
    private fun show(brain: ((Link) -> Brain)? = null, github: Boolean = true) {
        ui.activityRule.scenario.onActivity { a ->
            val vault = FakeVault(mutableMapOf("openai" to "k")).apply { if (github) put("github", Badge("t", login = "me").encode()) }
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), vault, connected = true, brainOf = brain ?: { Fake(script) }, hub = fake.hub(vault), pause = 20)
            desk.choose(Choices(Lang.EN, provider = "openai", models = mapOf("openai" to "test/model")))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        wait { desk.loaded && desk.ready && (desk.account != null) == github }
    }
    private fun wait(what: () -> Boolean) = ui.waitUntil(15_000) { ui.waitForIdle(); what() }
    private fun await(text: String, part: Boolean = false) = wait { ui.onAllNodesWithText(text, part).fetchSemanticsNodes().isNotEmpty() }
    private fun press(label: String) = ui.onNodeWithContentDescription(label).performClick()
    private fun type(text: String) = ui.onNodeWithContentDescription("Message Alfa…").performTextInput(text)

    /** Answers by what the chat asked for, and each chat only when it is let go. */
    private class Gated : Brain {
        override val name = "test/model"
        val go = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        override fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer {
            val ask = request.notes.last { n -> !n.mine && n.text.isNotBlank() }.text
            while (ask !in go) halt.sleep(10)
            return if ("delete" in ask && request.notes.none { it.mine }) calls("delete_file", """{"path":"keep.md"}""")(request, halt) else says("Answer to $ask")(request, halt).also { hear(Heard.Word("Answer to $ask")) }
        }
    }

    @Test fun chatsWorkAtTheSameTime() {
        val brain = Gated()
        show({ brain })
        desk.projects.library(DEFAULT_PROJECT).put("keep.md", "x")
        for (name in listOf("one", "two", "delete three", "four")) { type(name); press("Send"); wait { desk.runs.values.any { it.talk.turns.last().ask == name } }; press("New chat"); await("How can I help?") }
        assertEquals(4, desk.runs.size)
        // The fifth waits, and what was written stays.
        type("five")
        await("4 chats are working at once. You can send when one of them is done.")
        ui.onNodeWithContentDescription("Send").assertIsNotEnabled()
        // One answers, one asks. Both say so in the list, and neither question reaches this chat.
        brain.go += "two"; brain.go += "delete three"
        wait { desk.runs.size == 3 && desk.runs.values.any { it.permits.isNotEmpty() } }
        ui.onNodeWithText("Alfa wants to delete this file").assertDoesNotExist()
        press("Alfa's menu")
        wait { ui.onAllNodesWithContentDescription("New answer").fetchSemanticsNodes().size == 1 && ui.onAllNodesWithContentDescription("Needs your answer").fetchSemanticsNodes().size == 1 && ui.onAllNodesWithContentDescription("Working").fetchSemanticsNodes().size == 2 }
        ui.onNodeWithText("delete three").performClick()
        await("Alfa wants to delete this file")
        ui.onNodeWithText("Don't allow").performClick()
        wait { desk.runs.size == 2 }
        // A stop ends only the chat that is open.
        press("Alfa's menu"); await("four"); ui.onNodeWithText("four").performClick()
        wait { ui.onAllNodesWithContentDescription("Stop").fetchSemanticsNodes().isNotEmpty() }
        press("Stop")
        wait { desk.runs.size == 1 && desk.shown.turns.last().end == End.STOPPED }
        brain.go += "one"
        wait { desk.runs.isEmpty() }
        assertEquals("Answer to one", desk.chats.open(desk.heads.single { it.title == "one" }.id)!!.turns.single().answer)
        assertEquals(4, desk.heads.size)
    }

    private fun enter() {
        ui.onNodeWithText("Main files").performClick()
        await("A GitHub repository"); ui.onNodeWithText("A GitHub repository").performClick()
        await("me/app"); ui.onNodeWithText("me/app").performClick()
        wait { desk.repo(desk.open.project) != null }
        await("From branch", part = true)
    }

    @Test fun fromARepositoryToAPullRequest() {
        show()
        enter()
        script += calls("read_file", """{"path":"src/login.kt"}""")
        script += calls("edit_file", """{"path":"src/login.kt","old":"false","new":"true"}""")
        script += says("Login works now.")
        type("Fix login"); press("Send")
        await("1 changed file, not sent")
        // Nothing has been written to GitHub, and no other chat or project sees the change.
        assertTrue(fake.got.all { it.startsWith("GET ") })
        assertEquals(emptyList<Entry>(), desk.projects.library(DEFAULT_PROJECT).state().entries)
        ui.onNodeWithText("1 changed file, not sent").performClick()
        await("Open a draft pull request")
        ui.onNodeWithText("Open a draft pull request").performScrollTo().performClick()
        wait { desk.standing[desk.shown.id]?.pull != null }
        await("Pull request #3")
        assertEquals("fun login() = true\n", JsonParser.parseString(fake.sent.single()).asJsonObject.getAsJsonArray("tree").single().asJsonObject["content"].asString)
        val s = desk.standing.getValue(desk.shown.id)
        assertTrue(s.green && s.pending.isEmpty())
        assertTrue(s.work.branch.startsWith("alfa/fix-login-"))
        // Another chat in the same repository starts from main again.
        ui.activityRule.scenario.onActivity { desk.new(s.work.repo) }
        script += calls("read_file", """{"path":"src/login.kt"}"""); script += says("Seen.")
        wait { desk.shown.turns.isEmpty() }
        ui.activityRule.scenario.onActivity { desk.send("Look") }
        wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() }
        assertTrue("false" in desk.shown.turns.single().blocks.filterIsInstance<Block.Did>().last().out)
    }

    private fun follow(vararg edits: String): Follow.How {
        show()
        enter()
        script += calls("write_file", """{"path":"src/new.kt","text":"val a = 0"}"""); script += says("Made.")
        ui.activityRule.scenario.onActivity { desk.send("Make it") }
        wait { desk.runs.isEmpty() && !desk.standing[desk.shown.id]?.pending.isNullOrEmpty() }
        edits.forEach { script += it.let { path -> calls("write_file", """{"path":"$path","text":"val a = ${1 + script.size}"}""") }; script += says("Repaired.") }
        ui.activityRule.scenario.onActivity { kotlinx.coroutines.MainScope().launch { desk.deliver(desk.shown, "Make it", "") } }
        wait { desk.standing[desk.shown.id]?.pull != null }
        ui.activityRule.scenario.onActivity { desk.follow(desk.shown) }
        wait { desk.follows[desk.shown.id]?.how != null && desk.runs.isEmpty() }
        return desk.follows.getValue(desk.shown.id).how!!
    }

    @Test fun followingRepairsUntilGreen() {
        fake.verdicts += listOf("failure", "success")
        assertEquals(Follow.How.GREEN, follow("src/new.kt"))
        assertEquals(2, fake.commits)
        assertEquals(1, fake.got.count { it == "POST /repos/me/app/pulls" })
        assertTrue(fake.got.none { "merge" in it })
    }

    @Test fun followingGivesUpAfterThreeRepairs() {
        fake.verdicts += List(9) { "failure" }
        assertEquals(Follow.How.TIRED, follow("src/new.kt", "src/new.kt", "src/new.kt"))
        assertEquals(4, fake.commits)
    }

    @Test fun aRepairOfTheChecksThemselvesIsNotSent() {
        fake.verdicts += List(9) { "failure" }
        assertEquals(Follow.How.GUARDED, follow(".github/workflows/ci.yml"))
        assertEquals(1, fake.commits)
    }

    @Test fun oneButtonSignsInAndTheRepositoryIsChosen() {
        fun github() { press("Alfa's menu"); await("Settings"); ui.onAllNodesWithText("Settings").onLast().performClick(); await("GitHub"); ui.onNodeWithText("GitHub").performScrollTo().performClick() }
        fake.installed = true
        show(github = false)
        github()
        await("Sign in with GitHub"); ui.onNodeWithText("Sign in with GitHub").performClick()
        await("WDJB-MJHT", part = true)
        assertTrue(fake.sent.single(), GITHUB_CLIENT in fake.sent.single())
        await("Connected by signing in")
        ui.onNodeWithText("Choose a repository").performClick()
        await("me/app"); ui.onNodeWithText("me/app").performClick()
        await("How can I help?")
        wait { desk.repo(desk.shown.project)?.name == "me/app" }
        // Signed in, but nothing was allowed: the list says what is missing.
        fake.installed = false
        github()
        await("Choose a repository"); ui.onNodeWithText("Choose a repository").performClick()
        await("You have not allowed any repository yet", part = true)
    }

    @Test fun ultraIsForOneChatOrOneMessage() {
        show(github = false)
        script += says("Short."); script += says("Again."); script += says("Third.")
        type("ultra: what is two and two?"); press("Send")
        await("Short.")
        wait { desk.runs.isEmpty() }
        assertTrue(desk.shown.turns.last().ultra)
        type("say ultra"); press("Send")
        await("Again."); wait { desk.runs.isEmpty() }
        assertFalse(desk.shown.turns.last().ultra)
        ui.onNodeWithText("Thinking").performClick()
        ui.onNode(hasText("Ultra") and hasText("A team of helpers", substring = true)).performClick()
        wait { desk.shown.id in desk.ultra }
        press("New chat"); await("How can I help?")
        ui.onNodeWithContentDescription("Turn off Ultra").assertDoesNotExist()
    }

    @Test fun aWorkflowIsChosenAndRun() {
        show(github = false)
        press("Alfa's menu"); await("Workflows"); ui.onNodeWithText("Workflows").performClick()
        await("Review"); ui.onNodeWithText("Review").performClick()
        await("Use it"); ui.onNodeWithText("Use it").performScrollTo().performClick()
        await("How can I help?")
        ui.onNodeWithContentDescription("Remove the workflow").assertExists()
        repeat(5) { script += says("Nothing found.") }; script += says("The review is clean.")
        type("the login page"); press("Send")
        wait { desk.runs.isEmpty() && desk.shown.turns.isNotEmpty() }
        assertEquals(desk.shown.turns.single().toString(), "The review is clean.", desk.shown.turns.single().answer)
        await("The review is clean.")
        val t = desk.shown.turns.single()
        assertEquals(End.DONE, t.end)
        assertEquals("Review", t.flow)
        assertEquals(listOf(4, 1), t.blocks.filterIsInstance<Block.Team>().map { it.members.size })
        assertNull(desk.flow)
    }
}
