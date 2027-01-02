package org.alfa.mobile

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

/** A server on this machine in GitHub's place: the requests, redirects and archives are real. */
class GitHubTest {
    @get:Rule val folder = TemporaryFolder()
    private class Got(val method: String, val path: String, val key: String?, val body: String) { val json: JsonObject get() = JsonParser.parseString(body).asJsonObject }
    private class Reply(val code: Int, val body: ByteArray, val more: String = "")
    private fun ok(text: String, code: Int = 200, more: String = "") = Reply(code, text.toByteArray(), more)
    private val got = CopyOnWriteArrayList<Got>()
    @Volatile private var answer: (Got) -> Reply = { ok("{}", 404) }
    private val server = serve(); private val other = serve()
    private fun serve() = ServerSocket(0, 20, InetAddress.getLoopbackAddress()).also { server ->
        thread(isDaemon = true) {
            while (true) {
                val s = try { server.accept() } catch (e: Exception) { break }
                thread(isDaemon = true) { s.use {
                    val input = s.getInputStream()
                    fun line(): String { val b = StringBuilder(); while (true) { val c = input.read(); if (c == '\n'.code || c < 0) return b.toString().trimEnd('\r'); b.append(c.toChar()) } }
                    val first = line().split(' ')
                    val headers = HashMap<String, String>()
                    while (true) { val h = line(); if (h.isEmpty()) break; headers[h.substringBefore(':').lowercase()] = h.substringAfter(':').trim() }
                    val g = Got(first[0], first[1], headers["authorization"], input.readNBytes(headers["content-length"]?.toInt() ?: 0).decodeToString())
                    got += g
                    val r = answer(g)
                    s.getOutputStream().apply { write("HTTP/1.1 ${r.code} X\r\ncontent-length: ${r.body.size}\r\n${r.more}connection: close\r\n\r\n".toByteArray()); write(r.body); flush() }
                } }
            }
        }
    }
    @After fun close() { server.close(); other.close() }

    private class Keys : Vault {
        val all = java.util.concurrent.ConcurrentHashMap<String, String>()
        override fun get(id: String) = all[id]
        override fun put(id: String, key: String) { all[id] = key }
        override fun remove(id: String) { all.remove(id) }
    }
    private val vault = Keys()
    private var time = 1_000_000L
    private val base = "http://127.0.0.1:${server.localPort}"
    private val hub = GitHub(vault, base, base, { time }, raw = "$base/raw")
    private fun link(b: Badge = Badge("tok", login = "me")) = vault.put("github", b.encode())
    private fun trouble(work: () -> Unit): Trouble { try { work() } catch (e: Trouble) { return e }; throw AssertionError("no trouble") }
    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("me-app-abc/")); files.forEach { (n, b) -> z.putNextEntry(ZipEntry("me-app-abc/$n")); z.write(b) } } }.toByteArray()
    private val repo = Repo(7, "me/app", true, "main")
    private val a = "a".repeat(40)
    private val b = "b".repeat(40)

    @Test fun aTokenIsKeptOnlyWhenGitHubKnowsIt() {
        answer = { if (it.key == "Bearer good") ok("""{"login":"me"}""") else ok("""{"message":"Bad credentials"}""", 401) }
        assertEquals(Trouble.Kind.GITHUB_KEY, trouble { hub.token("bad") }.kind)
        assertEquals(Trouble.Kind.GITHUB_KEY, trouble { hub.token("two words") }.kind)
        assertNull(hub.badge())
        assertEquals("me", hub.token(" good\n").login)
        assertFalse("good" in hub.badge().toString())
    }

    @Test fun theCodeIsWaitedForAtGitHubsPace() {
        val said = mutableListOf("""{"error":"authorization_pending"}""", """{"error":"slow_down","interval":0}""", """{"access_token":"one","expires_in":28800,"refresh_token":"r1"}""")
        answer = { when (it.path) { "/login/device/code" -> ok("""{"device_code":"d","user_code":"WDJB-MJHT","verification_uri":"https://evil.example/","expires_in":900,"interval":5}"""); "/user" -> ok("""{"login":"me"}"""); else -> ok(said.removeAt(0)) } }
        val code = hub.code("Iv1", Halt())
        assertEquals("WDJB-MJHT", code.user)
        assertEquals("https://github.com/login/device", code.page)
        code.every = 0 // the test does not wait; slow_down still has to add to it
        val b = hub.wait("Iv1", code, Halt())!!
        assertEquals(5, code.every)
        assertEquals(listOf("one", "r1", "Iv1", "me"), listOf(b.access, b.refresh, b.client, b.login))
        assertTrue(got.none { "client_secret" in it.body })

        for (no in listOf("access_denied", "expired_token")) { answer = { ok("""{"error":"$no"}""") }; assertNull(hub.wait("Iv1", code.also { it.every = 0 }, Halt())) }
        val halt = Halt().also { it.stop() }
        try { hub.wait("Iv1", code, halt); fail() } catch (_: Stopped) { }
    }

    @Test fun aSignInSeesTheRepositoriesItsAppWasGiven() {
        link(Badge("one", "r1", time + 9_000_000, "me", GITHUB_CLIENT))
        answer = { when (it.path) {
            "/user/installations?per_page=100" -> ok("""{"installations":[{"id":5},{"id":6}]}""")
            "/user/installations/5/repositories?per_page=100&page=1" -> ok("""{"repositories":[{"id":7,"full_name":"me/app","default_branch":"main"}]}""")
            "/user/installations/6/repositories?per_page=100&page=1" -> ok("""{"repositories":[{"id":8,"full_name":"team/web","default_branch":"dev"}]}""")
            else -> ok("""{"message":"Not Found"}""", 404)
        } }
        assertEquals(listOf("me/app", "team/web"), hub.repos(1).map { it.name })
        // What is built in would also be accepted if the person typed it.
        assertEquals(GITHUB_CLIENT, Choices.read(mutableMapOf<String, String>().also { Choices(client = GITHUB_CLIENT).write(it::put) }::get).client)
    }

    @Test fun oneRenewalServesEveryoneAndTheNewPairIsKept() {
        link(Badge("old", "r1", time + 1000, "me", "Iv1"))
        answer = { g -> if (g.path == "/login/oauth/access_token") { Thread.sleep(50); ok("""{"access_token":"new","expires_in":28800,"refresh_token":"r2"}""") } else ok("""{"id":7,"full_name":"me/app","default_branch":"main","private":true}""") }
        List(4) { thread { hub.repo("me/app") } }.forEach { it.join() }
        assertEquals(1, got.count { it.path == "/login/oauth/access_token" })
        assertEquals(setOf<String?>("Bearer new"), got.filter { it.path.startsWith("/repos") }.map { it.key }.toSet())
        assertEquals("r2", hub.badge()!!.refresh)
        time += 29_000_000
        answer = { ok("""{"error":"bad_refresh_token"}""") }
        assertEquals(Trouble.Kind.GITHUB_KEY, trouble { hub.repo("me/app") }.kind)
    }

    @Test fun aSkillIsFoundWithAndWithoutASignIn() {
        answer = { g -> when (g.path) {
            "/repos/o/r/commits?per_page=1" -> ok("""[{"sha":"$a"}]""")
            "/repos/o/r/commits/feat/one" -> ok("""{"sha":"$b"}""")
            "/repos/o/r/git/trees/$a?recursive=1", "/repos/o/r/git/trees/$b?recursive=1" -> ok("""{"tree":[{"path":"s","type":"tree"},{"path":"s/SKILL.md","type":"blob"}]}""")
            "/raw/o/r/$a/s/SKILL.md" -> ok("selam")
            "/raw/o/r/$a/big" -> ok("x".repeat(200_001))
            "/raw/o/r/$a/pic" -> Reply(200, byteArrayOf(-1, -40, -1))
            "/repos/o/r/contents/s/SKILL.md?ref=$a" -> ok("""{"size":5,"encoding":"base64","content":"c2Vs\nYW0=\n"}""")
            "/repos/o/r/contents/big?ref=$a" -> ok("""{"size":900000,"encoding":"none","content":""}""")
            "/repos/o/r/contents/pic?ref=$a" -> ok("""{"size":2,"encoding":"base64","content":"/9j/"}""")
            else -> ok("""{"message":"Not Found"}""", 404)
        } }
        assertEquals(Triple(a, "", listOf("s/SKILL.md")), hub.look(spot("o/r")!!, Halt()))
        // The branch is called feat/one, which a link does not say.
        assertEquals(Triple(b, "s", listOf("s/SKILL.md")), hub.look(spot("github.com/o/r/tree/feat/one/s")!!, Halt()))
        assertEquals("selam", hub.text("o/r", a, "s/SKILL.md", Halt()))
        for (bad in listOf("big", "pic", "none")) assertEquals(Trouble.Kind.GITHUB, trouble { hub.text("o/r", a, bad, Halt()) }.kind)
        assertTrue(trouble { hub.look(spot("o/none")!!, Halt()) }.say.startsWith("404"))
        assertTrue(got.all { it.key == null })

        // A sign-in that may not see a public repository does not stand in the way.
        link(); got.clear()
        val open = answer
        answer = { g -> if (g.key != null) ok("""{"message":"Resource not accessible"}""", 403) else open(g) }
        assertEquals("selam", hub.text("o/r", a, "s/SKILL.md", Halt()))
        assertEquals(listOf("Bearer tok", null), got.map { it.key })
    }

    @Test fun theKeyStaysAtGitHubWhenAnArchiveLivesElsewhere() {
        link()
        answer = { g -> if (g.path.startsWith("/repos")) ok("", 302, "location: http://127.0.0.1:${other.localPort}/pack?token=t\r\n") else Reply(200, zip("a.txt" to "hi".toByteArray(), "p.png" to byteArrayOf(1, 0, 2))) }
        val repos = Repos(folder.root)
        repos.fetch(hub, repo, a, Halt())
        repos.fetch(hub, repo, a, Halt())
        assertEquals(listOf("/repos/me/app/zipball/$a" to "Bearer tok", "/pack?token=t" to null), got.map { it.path to it.key })
        val s = repos.begin("11111111-1111-1111-1111-111111111111", repo, "main", a)
        assertEquals(listOf("a.txt", "p.png"), s.entries().map { it.path })
        try { s.open(s.at("p.png")!!); fail() } catch (_: java.io.IOException) { }
        // A damaged download is not kept.
        answer = { ok("<html>") }
        assertEquals(Trouble.Kind.GITHUB, trouble { repos.fetch(hub, repo, b, Halt()) }.kind)
        assertFalse(repos.has(b))
    }

    private fun tree(vararg e: Triple<String, String, String>) = """{"tree":[${e.joinToString { (p, m, t) -> """{"path":"$p","mode":"$m","type":"$t","sha":"s-$p"}""" }}]}"""
    private val writes = { g: Got -> when {
        g.path.endsWith("/git/commits/$a") -> ok("""{"tree":{"sha":"root"}}""")
        g.path.endsWith("/trees/root") -> ok(tree(Triple("run.sh", "100755", "blob"), Triple("src", "040000", "tree"), Triple("link", "120000", "blob")))
        g.path.endsWith("/trees/s-src") -> ok(tree(Triple("a.kt", "100644", "blob")))
        g.path.endsWith("/git/trees") -> ok("""{"sha":"t2"}""", 201)
        g.path.endsWith("/git/commits") -> ok("""{"sha":"$b"}""", 201)
        else -> ok("""{"ref":"x"}""")
    } }

    @Test fun aCommitKeepsModesAndNeverForces() {
        link()
        answer = writes
        assertEquals(b, hub.commit("me/app", "alfa/x", a, mapOf("run.sh" to "echo", "src/a.kt" to null, "src/new/b.kt" to "val b = 1", "gone.txt" to null), "Fix", fresh = true, Halt()))
        val t = got.single { it.method == "POST" && it.path.endsWith("/git/trees") }.json
        assertEquals("root", t["base_tree"].asString)
        assertEquals(listOf("run.sh 100755 echo", "src/a.kt 100644 null", "src/new/b.kt 100644 val b = 1"), t.getAsJsonArray("tree").map { it.asJsonObject }.map { "${it["path"].asString} ${it["mode"].asString} ${it["content"]?.asString}" })
        assertEquals("refs/heads/alfa/x", got.last().json["ref"].asString)
        hub.commit("me/app", "alfa/x", a, mapOf("run.sh" to "echo 2"), "More", fresh = false, Halt())
        assertEquals("/repos/me/app/git/refs/heads/alfa/x", got.last().path)
        assertFalse(got.last().json["force"].asBoolean)
        assertTrue("link" in trouble { hub.commit("me/app", "alfa/x", a, mapOf("link" to "x"), "No", false, Halt()) }.say)
    }

    @Test fun aPaperGoesUpAsItself() {
        link()
        answer = { g -> if (g.path.endsWith("/git/blobs")) ok("""{"sha":"blob"}""", 201) else writes(g) }
        val mark = "\u0000${"c".repeat(64)}.pdf 4"
        hub.commit("me/app", "alfa/x", a, mapOf("doc/a.pdf" to mark), "Paper", fresh = false, Halt()) { assertEquals(mark, it); "%PDF".toByteArray() }
        val up = got.single { it.path.endsWith("/git/blobs") }.json
        assertEquals("JVBERg== base64", "${up["content"].asString} ${up["encoding"].asString}")
        val item = got.single { it.method == "POST" && it.path.endsWith("/git/trees") }.json.getAsJsonArray("tree").single().asJsonObject
        assertEquals("doc/a.pdf blob", "${item["path"].asString} ${item["sha"].asString}")
        assertNull(item["content"])
    }

    @Test fun aDraftThatIsNotOfferedBecomesAnOrdinaryRequest() {
        link()
        answer = { g -> if (g.json["draft"].asBoolean) ok("""{"message":"Validation Failed","errors":[{"message":"Draft pull requests are not supported in this repository."}]}""", 422) else ok("""{"number":3,"html_url":"https://github.com/me/app/pull/3","state":"open","head":{"sha":"$b"}}""", 201) }
        val p = hub.propose("me/app", "alfa/x", "main", "T", "B", Halt())
        assertEquals(3, p.number)
        assertEquals(2, got.size)
    }

    @Test fun checksNameTheFailedStepAndTheLogKeepsTheError() {
        link()
        answer = { g -> when {
            "/actions/runs?" in g.path -> ok("""{"workflow_runs":[{"id":5,"name":"CI","status":"completed","conclusion":"failure"}]}""")
            "/runs/5/jobs" in g.path -> ok("""{"jobs":[{"id":9,"name":"test","status":"completed","conclusion":"failure","html_url":"https://x","steps":[{"name":"Build","conclusion":"success"},{"name":"Test","conclusion":"failure"}]},{"id":10,"name":"lint","status":"in_progress"}]}""")
            "/status?" in g.path -> ok("""{"message":"Resource not accessible by personal access token"}""", 403)
            else -> ok((1..400).joinToString("\n") { "2026-01-01T00:00:00.0000000Z line $it" + if (it == 20) " error: early" else if (it == 300) "\n2026-01-01T00:00:00.0000000Z ##[error]Process completed with exit code 1." else "" })
        } }
        val (all, closed) = hub.checks("me/app", a, Halt())
        assertEquals(listOf(Check("CI / test", false, "https://x", 9, "Test"), Check("CI / lint", null, "", 10)), all)
        assertEquals(listOf("statuses"), closed)
        val log = hub.log("me/app", 9, Halt())
        assertTrue(log.startsWith("line 20 error: early\n…\n"))
        assertTrue(log.endsWith("line 300\n##[error]Process completed with exit code 1."))
        assertFalse("2026-01" in log)
    }

    @Test fun refusalsAreToldApart() {
        link()
        answer = { ok("""{"message":"Not Found"}""", 404) }
        assertNull(hub.head("me/app", "no", Halt()))
        assertEquals("404 Not Found", trouble { hub.repo("me/app") }.say)
        answer = { ok("""{"message":"secondary limit"}""", 403, "retry-after: 60\r\n") }
        assertTrue(trouble { hub.repo("me/app") }.say.startsWith("429"))
        for (bad in listOf("../user", "me/app/../../x", "me//x")) try { hub.repo(bad); fail() } catch (_: IllegalArgumentException) { }
        // A write is never repeated on its own.
        got.clear()
        answer = { ok("", 502) }
        trouble { hub.propose("me/app", "x", "main", "t", "", Halt()) }
        assertEquals(1, got.size)
    }

    // ---- a chat's own branch --------------------------------------------------------

    private fun pack(sha: String, vararg files: Pair<String, String>) = File(File(folder.root, "packs").apply { mkdirs() }, "$sha.zip").writeBytes(zip(*files.map { it.first to it.second.toByteArray() }.toTypedArray()))
    private val one = "11111111-1111-1111-1111-111111111111"
    private val two = "22222222-2222-2222-2222-222222222222"

    @Test fun eachChatHasItsOwnBranch() {
        pack(a, "a.txt" to "one", "src/b.txt" to "two")
        val repos = Repos(folder.root)
        val x = repos.begin(one, repo, "main", a)
        val y = repos.begin(two, repo, "main", a)
        assertEquals("one", x.put("a.txt", "ONE"))
        assertNull(x.put("new/c.txt", ""))
        x.remove(x.at("src/b.txt")!!)
        assertEquals("one", y.open(y.at("a.txt")!!))
        assertEquals(listOf("a.txt", "new/c.txt"), x.entries().map { it.path })
        assertEquals(listOf(Change("a.txt", "one", "ONE"), Change("new/c.txt", null, ""), Change("src/b.txt", "two", null)), x.pending())
        // The same after the app was closed.
        assertEquals(x.pending(), Repos(folder.root).branch(one)!!.pending())
        // What is put back is no change.
        x.put("a.txt", "one"); x.put("src/b.txt", "two"); x.remove(x.at("new/c.txt")!!)
        assertEquals(emptyList<Change>(), x.pending())
        for (bad in listOf("../x", "a/../b", ".git/config", "a.txt/inside", "src", "", "a\\b", "a//b")) try { x.put(bad, "x"); fail(bad) } catch (_: IllegalArgumentException) { }
    }

    @Test fun onlyWhatGitHubDoesNotHaveIsPending() {
        pack(a, "a.txt" to "one", "b.txt" to "two")
        val x = Repos(folder.root).begin(one, repo, "main", a)
        x.put("a.txt", "ONE")
        val at = x.work
        x.put("b.txt", "TWO") // while the commit was on its way
        x.sent(at, b)
        assertEquals(listOf(Change("b.txt", "two", "TWO")), x.pending())
        x.put("a.txt", "one")
        assertEquals(listOf(Change("a.txt", "ONE", "one"), Change("b.txt", "two", "TWO")), x.pending())
    }

    @Test fun commitsOfOthersAreTakenInWithoutLosingWork() {
        pack(a, "a.txt" to "one", "b.txt" to "two", "c.txt" to "three")
        pack(b, "a.txt" to "theirs", "b.txt" to "two", "c.txt" to "theirs")
        val x = Repos(folder.root).begin(one, repo, "main", a)
        x.put("b.txt", "mine")
        assertEquals(emptyList<String>(), x.follow(b, null))
        assertEquals(listOf("theirs", "mine"), listOf("a.txt", "b.txt").map { x.open(x.at(it)!!) })
        assertEquals(listOf("b.txt"), x.pending().map { it.path })
        pack("c".repeat(40), "a.txt" to "theirs", "b.txt" to "other", "c.txt" to "theirs")
        assertEquals(listOf("b.txt"), x.follow("c".repeat(40), null))
        assertEquals("mine", x.open(x.at("b.txt")!!))
        val repos = Repos(folder.root)
        repos.copy(one, two)
        x.follow("c".repeat(40), true)
        assertEquals(listOf(Change("b.txt", "other", "mine")), x.pending())
        val y = repos.branch(two)!!
        y.follow("c".repeat(40), false)
        assertEquals(emptyList<Change>(), y.pending())
        assertEquals("other", y.open(y.at("b.txt")!!))
    }

    @Test fun aCopyGoesItsOwnWayAndOldCommitsAreLetGo() {
        pack(a, "a.txt" to "one"); pack(b, "a.txt" to "two")
        val repos = Repos(folder.root)
        val x = repos.begin(one, repo, "main", a)
        x.put("a.txt", "ONE"); x.change { it.copy(branch = "alfa/x", pull = 4) }; x.sent(x.work, b)
        repos.copy(one, two)
        val y = repos.branch(two)!!
        assertEquals(listOf("", "", 0), listOf(y.work.branch, y.work.head, y.work.pull))
        assertEquals(listOf(Change("a.txt", "one", "ONE")), y.pending())
        y.put("a.txt", "other")
        assertEquals("ONE", x.open(x.at("a.txt")!!))
        repos.tidy(setOf(two))
        assertNull(repos.branch(one))
        assertEquals(listOf("$a.zip"), File(folder.root, "packs").list()!!.toList())
        assertEquals("other", y.open(y.at("a.txt")!!))
        repos.add(repo); repos.add(Repo(8, "me/b", false, "dev")); repos.add(repo.copy(name = "me/renamed"))
        assertEquals(listOf("me/renamed", "me/b"), Repos(folder.root).all().map { it.name })
        assertEquals(repo.id, repos.all()[0].id)
        assertEquals("alfa/fix-the-login-111111", branchName("Fix: the «login»!", one))
        assertEquals("alfa/work-111111", branchName("چاککردن", one))
    }

    @Test fun aLargeRepositoryIsListedOneLevelAtATime() {
        pack(a, *(1..400).map { "src/d${it % 3}/f$it.kt" to "fun f$it() = 1" }.toTypedArray(), "README.md" to "hi")
        val x = Repos(folder.root).begin(one, repo, "main", a)
        val box = Toolbox(x, Memories(File(folder.root, "m")), repo.id, null)
        fun run(name: String, args: String) = box.run(Part.Call("1", name, JsonParser.parseString(args).asJsonObject)).text
        assertTrue("src/  (400 files)" in run("list_files", "{}"))
        assertTrue("src/d1/  (134 files)" in run("list_files", """{"path":"src"}"""))
        assertTrue("src/d1/f1.kt  (12 bytes)" in run("list_files", """{"path":"src/d1/"}"""))
        assertEquals("src/d1/f400.kt:1: fun f400() = 1", run("search_files", """{"query":"F400(","path":"src/d1"}"""))
        assertTrue("no tool named github_checks" in run("github_checks", "{}"))
    }
}
