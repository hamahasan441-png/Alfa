package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/**
 * The public name of the GitHub App behind one-tap sign-in. It is no secret, and the
 * device flow needs no secret beside it. Empty until the owner of Alfa registers the app;
 * the person can also enter their own on the GitHub screen.
 */
internal const val GITHUB_CLIENT = ""

internal const val GITHUB_TOKEN_PAGE = "https://github.com/settings/personal-access-tokens/new?name=Alfa&description=Alfa+on+my+phone&expires_in=90" +
    "&contents=write&pull_requests=write&issues=read&actions=read&statuses=read"

internal data class Repo(val number: Long, val name: String, val private: Boolean, val branch: String, val size: Long = 0, val push: Boolean = true) {
    /** The chats, memory and files of a repository hang on this, also after it is renamed. */
    val id: String get() = java.util.UUID.nameUUIDFromBytes("github:$number".toByteArray()).toString()
}

internal data class Pull(val number: Int, val url: String, val open: Boolean, val merged: Boolean, val draft: Boolean, val head: String, val clash: Boolean)

/** One thing that checks a commit. good null: not finished. */
internal data class Check(val name: String, val good: Boolean?, val url: String = "", val job: Long = 0, val step: String = "")

/** A code the person types on github.com. */
internal class Code(val device: String, val user: String, val page: String, val until: Long, var every: Long)

/** What signs a request: a token the person made, or a sign-in that renews itself. */
internal data class Badge(val access: String, val refresh: String = "", val until: Long = 0, val login: String = "", val client: String = "") {
    val app get() = client.isNotEmpty()
    fun encode(): String = JsonObject().apply { addProperty("access", access); addProperty("refresh", refresh); addProperty("until", until); addProperty("login", login); addProperty("client", client) }.toString()
    override fun toString() = "GitHub $login" // whatever prints it, the tokens stay out
    companion object {
        fun decode(text: String): Badge? = runCatching {
            val o = JsonParser.parseString(text).asJsonObject
            Badge(o["access"].asString, o["refresh"].asString, o["until"].asLong, o["login"].asString, o["client"].asString)
        }.getOrNull()
    }
}

internal class Refused(val code: Int, val say: String) : IOException("HTTP $code")

/** GitHub over its REST API, for the one account the person connected. Every call blocks. */
internal class GitHub(
    private val vault: Vault, private val api: String = "https://api.github.com", private val site: String = "https://github.com",
    private val now: () -> Long = System::currentTimeMillis, private val dial: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val raw: String = "https://raw.githubusercontent.com"
) {
    private val renewing = Any()

    fun badge(): Badge? = vault.get(KEY)?.let(Badge::decode)
    fun forget() = synchronized(renewing) { vault.remove(KEY) }

    // ---- signing in -------------------------------------------------------------

    /** Tries a token the person made, and keeps it only if GitHub knows it. */
    fun token(text: String, halt: Halt = Halt()): Badge {
        val t = text.trim()
        if (t.isEmpty() || t.any { it.code !in 33..126 }) throw Trouble(Trouble.Kind.GITHUB_KEY)
        return keep(Badge(t), halt)
    }

    private fun keep(b: Badge, halt: Halt): Badge {
        val me = JsonParser.parseString(send("GET", "$api/user", null, b.access, halt).text()).asJsonObject
        return b.copy(login = me.str("login")).also { synchronized(renewing) { vault.put(KEY, it.encode()) } }
    }

    fun code(client: String, halt: Halt): Code {
        val o = form("$site/login/device/code", halt, "client_id" to client)
        o.fail()?.let { throw Trouble(Trouble.Kind.GITHUB, it) }
        return Code(o.str("device_code"), o.str("user_code"), o.str("verification_uri").takeIf { it.startsWith("https://github.com/") } ?: "https://github.com/login/device", now() + o.num("expires_in") * 1000, maxOf(5, o.num("interval")))
    }

    /** Waits for the person to type the code. null: they said no, or it ran out. */
    fun wait(client: String, code: Code, halt: Halt): Badge? {
        while (now() < code.until) {
            halt.sleep(code.every * 1000)
            val o = try { form("$site/login/oauth/access_token", halt, "client_id" to client, "device_code" to code.device, "grant_type" to "urn:ietf:params:oauth:grant-type:device_code") }
                // The phone often changes networks while the person is in the browser.
                catch (e: Trouble) { if (e.kind == Trouble.Kind.OFFLINE || e.kind == Trouble.Kind.SERVER) continue else throw e }
            when (val error = o.str("error")) {
                "" -> return keep(badge(o, client, ""), halt)
                "authorization_pending" -> Unit
                "slow_down" -> code.every = maxOf(code.every + 5, o.num("interval"))
                "access_denied", "expired_token" -> return null
                else -> throw Trouble(Trouble.Kind.GITHUB, o.fail() ?: error)
            }
        }
        return null
    }

    private fun badge(o: JsonObject, client: String, login: String): Badge {
        val access = o.str("access_token").ifEmpty { throw Trouble(Trouble.Kind.GITHUB_KEY) }
        return Badge(access, o.str("refresh_token"), if (o.has("expires_in")) now() + o.num("expires_in") * 1000 else 0, login, client)
    }

    /**
     * A token that still works. A renewed one replaces both halves of the old pair, so only
     * one renewal runs at a time, and the new pair is stored before anything uses it.
     */
    private fun access(halt: Halt): String = synchronized(renewing) {
        val b = badge() ?: throw Trouble(Trouble.Kind.GITHUB_KEY)
        if (b.until == 0L || now() < b.until - 300_000) return b.access
        if (b.refresh.isEmpty()) throw Trouble(Trouble.Kind.GITHUB_KEY)
        val o = form("$site/login/oauth/access_token", halt, "client_id" to b.client, "grant_type" to "refresh_token", "refresh_token" to b.refresh)
        if (o.str("error").isNotEmpty()) throw Trouble(Trouble.Kind.GITHUB_KEY)
        val next = badge(o, b.client, b.login)
        vault.put(KEY, next.encode())
        next.access
    }

    // ---- repositories -----------------------------------------------------------

    /** A page of what the connection may reach, the latest first. An empty page is the end. */
    fun repos(page: Int, halt: Halt = Halt()): List<Repo> {
        if (badge()?.app != true) return get("/user/repos?sort=pushed&per_page=100&page=$page", halt).asJsonArray.map { repo(it.asJsonObject) }
        // A sign-in sees the repositories that the GitHub App was installed on.
        val places = get("/user/installations?per_page=100", halt).asJsonObject.list("installations").map { it.num("id") }
        return places.flatMap { get("/user/installations/$it/repositories?per_page=100&page=$page", halt).asJsonObject.list("repositories").map(::repo) }
    }
    fun repo(name: String, halt: Halt = Halt()) = repo(get("/repos/${path(name)}", halt).asJsonObject)
    private fun repo(o: JsonObject) = Repo(o.num("id"), o.str("full_name"), o.yes("private"), o.str("default_branch"), o.num("size"), (o["permissions"] as? JsonObject)?.yes("push") ?: true)

    fun branches(name: String, halt: Halt = Halt()): List<String> = (1..5).asSequence().map { get("/repos/${path(name)}/branches?per_page=100&page=$it", halt).asJsonArray }
        .let { pages -> buildList { for (p in pages) { addAll(p.map { it.asJsonObject.str("name") }); if (p.size() < 100) break } } }

    /** The commit a branch points at now, or null when there is no such branch. */
    fun head(name: String, branch: String, halt: Halt): String? = try {
        get("/repos/${path(name)}/git/ref/heads/${path(branch)}", halt).asJsonObject.getAsJsonObject("object").str("sha")
    } catch (e: Trouble) { if (e.kind == Trouble.Kind.GITHUB && e.say.startsWith("404")) null else throw e }

    /** Every file of one commit, as GitHub packs it. */
    fun download(name: String, sha: String, to: File, halt: Halt, seen: (Long) -> Unit = {}) {
        val tmp = File.createTempFile("down", ".tmp", to.parentFile)
        try {
            open("GET", "$api/repos/${path(name)}/zipball/$sha", null, access(halt), halt) { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var all = 0L
                    while (true) {
                        halt.check()
                        val n = input.read(buffer)
                        if (n < 0) break
                        all += n
                        if (all > PACK) throw Trouble(Trouble.Kind.GITHUB, "The repository is larger than ${PACK / 1_000_000} MB.")
                        out.write(buffer, 0, n)
                        seen(all)
                    }
                    out.fd.sync()
                }
            }
            check(tmp.renameTo(to))
        } finally { tmp.delete() }
    }

    // ---- a branch and its pull request ----------------------------------------------

    /**
     * One commit on top of head with these files; null text deletes. The branch moves only
     * forward: when someone else has moved it meanwhile, this fails and nothing is lost.
     */
    fun commit(name: String, branch: String, head: String, files: Map<String, String?>, message: String, fresh: Boolean, halt: Halt, bytes: (String) -> ByteArray = { throw Trouble(Trouble.Kind.GITHUB, "A file is missing.") }): String {
        val at = "/repos/${path(name)}/git"
        val tree = get("$at/commits/$head", halt).asJsonObject.getAsJsonObject("tree").str("sha")
        val seen = HashMap<String, Map<String, JsonObject>?>()
        fun folder(path: String): Map<String, JsonObject>? = seen.getOrPut(path) {
            val sha = if (path.isEmpty()) tree else folder(path.substringBeforeLast('/', ""))?.get(path.substringAfterLast('/'))?.takeIf { it.str("type") == "tree" }?.str("sha") ?: return@getOrPut null
            get("$at/trees/$sha", halt).asJsonObject.list("tree").associateBy { it.str("path") }
        }
        val items = JsonArray()
        for ((path, text) in files) {
            val old = folder(path.substringBeforeLast('/', ""))?.get(path.substringAfterLast('/'))
            val mode = old?.str("mode") ?: "100644"
            if (!mode.startsWith("100")) throw Trouble(Trouble.Kind.GITHUB, "$path is a link or a folder in the repository, not a file.")
            if (text == null && old == null) continue
            items.add(JsonObject().apply {
                addProperty("path", path); addProperty("mode", mode); addProperty("type", "blob")
                if (text == null) add("sha", com.google.gson.JsonNull.INSTANCE)
                else if (!text.isMark) addProperty("content", text)
                // What is not text goes up first, and the tree names it.
                else addProperty("sha", post("POST", "$at/blobs", JsonObject().apply { addProperty("content", java.util.Base64.getEncoder().encodeToString(bytes(text))); addProperty("encoding", "base64") }, halt).str("sha"))
            })
        }
        if (items.isEmpty) throw Trouble(Trouble.Kind.GITHUB, "Nothing has changed.")
        val next = post("POST", "$at/trees", JsonObject().apply { addProperty("base_tree", tree); add("tree", items) }, halt).str("sha")
        val made = post("POST", "$at/commits", JsonObject().apply { addProperty("message", message); addProperty("tree", next); add("parents", JsonArray().apply { add(head) }) }, halt).str("sha")
        if (fresh) post("POST", "$at/refs", JsonObject().apply { addProperty("ref", "refs/heads/$branch"); addProperty("sha", made) }, halt)
        else post("PATCH", "$at/refs/heads/${path(branch)}", JsonObject().apply { addProperty("sha", made); addProperty("force", false) }, halt)
        return made
    }

    fun propose(name: String, branch: String, base: String, title: String, body: String, halt: Halt): Pull {
        fun ask(draft: Boolean) = pull(post("POST", "/repos/${path(name)}/pulls", JsonObject().apply { addProperty("title", title); addProperty("head", branch); addProperty("base", base); addProperty("body", body); addProperty("draft", draft) }, halt))
        // Some private repositories have no drafts.
        return try { ask(true) } catch (e: Trouble) { if (e.kind == Trouble.Kind.GITHUB && e.say.startsWith("422") && "draft" in e.say.lowercase()) ask(false) else throw e }
    }
    fun pull(name: String, number: Int, halt: Halt) = pull(get("/repos/${path(name)}/pulls/$number", halt).asJsonObject)
    private fun pull(o: JsonObject) = Pull(o.num("number").toInt(), o.str("html_url"), o.str("state") == "open", o.yes("merged"), o.yes("draft"), (o["head"] as? JsonObject)?.str("sha").orEmpty(), o.str("mergeable_state") == "dirty")

    // ---- checks -----------------------------------------------------------------------

    /** Everything that checks a commit. A part the connection may not read is left out, and said so. */
    fun checks(name: String, sha: String, halt: Halt): Pair<List<Check>, List<String>> {
        val out = mutableListOf<Check>()
        val closed = mutableListOf<String>()
        fun part(what: String, read: () -> Unit) { try { read() } catch (e: Trouble) { if (e.kind == Trouble.Kind.GITHUB && (e.say.startsWith("403") || e.say.startsWith("404"))) closed += what else throw e } }
        val at = "/repos/${path(name)}"
        part("Actions") {
            for (run in get("$at/actions/runs?head_sha=$sha&per_page=50", halt).asJsonObject.list("workflow_runs")) {
                val title = run.str("name")
                val jobs = get("$at/actions/runs/${run.num("id")}/jobs?per_page=100", halt).asJsonObject.list("jobs")
                if (jobs.isEmpty()) out += Check(title, good(run), run.str("html_url"))
                jobs.forEach { j -> out += Check("$title / ${j.str("name")}", good(j), j.str("html_url"), j.num("id"), j.list("steps").firstOrNull { it.str("conclusion") == "failure" }?.str("name").orEmpty()) }
            }
        }
        part("statuses") { get("$at/commits/$sha/status?per_page=100", halt).asJsonObject.list("statuses").forEach { out += Check(it.str("context"), when (it.str("state")) { "success" -> true; "pending" -> null; else -> false }, it.str("target_url")) } }
        // Tokens that a person makes cannot read checks of other services; a sign-in can.
        if (badge()?.app == true) part("checks") { get("$at/commits/$sha/check-runs?per_page=100", halt).asJsonObject.list("check_runs").filter { (it["app"] as? JsonObject)?.str("slug") != "github-actions" }.forEach { out += Check(it.str("name"), good(it), it.str("html_url")) } }
        return out to closed
    }
    private fun good(o: JsonObject): Boolean? = if (o.str("status") != "completed") null else o.str("conclusion") in setOf("success", "skipped", "neutral")

    /** The end of a failed job's log, and the lines before it that name an error. */
    fun log(name: String, job: Long, halt: Halt): String {
        val text = open("GET", "$api/repos/${path(name)}/actions/jobs/$job/logs", null, access(halt), halt) { it.some(LOG) }.decodeToString()
        val lines = text.split('\n').map { it.replace(Regex("^\uFEFF?\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z "), "").replace(Regex("\u001B\\[[0-9;]*m"), "").trimEnd() }
        // What follows the last error is only cleaning up.
        val end = lines.indexOfLast { it.startsWith("##[error]") }.let { if (it < 0) lines.size else it + 1 }
        val tail = lines.subList(maxOf(0, end - 120), end)
        val early = lines.take(maxOf(0, end - 120)).filter { Regex("(?i)\\b(error|failed|failure|exception|assert)").containsMatchIn(it) }.takeLast(30)
        return (if (early.isEmpty()) "" else early.joinToString("\n") + "\n…\n").plus(tail.joinToString("\n")).takeLast(9000)
    }

    // ---- what people wrote ---------------------------------------------------------------

    fun issues(name: String, halt: Halt): String = get("/repos/${path(name)}/issues?state=open&per_page=50&sort=updated", halt).asJsonArray.map { it.asJsonObject }.filter { !it.has("pull_request") }
        .joinToString("\n") { i -> "#${i.num("number")} ${i.str("title").take(160)}" + i.list("labels").joinToString("") { " [${it.str("name")}]" } }

    fun issue(name: String, number: Int, halt: Halt): String {
        val i = get("/repos/${path(name)}/issues/$number", halt).asJsonObject
        val said = if (i.num("comments") == 0L) emptyList() else get("/repos/${path(name)}/issues/$number/comments?per_page=50", halt).asJsonArray.map { it.asJsonObject }
        return ("#$number ${i.str("title")} (${i.str("state")})\n${i.str("body").take(6000)}" + said.joinToString("") { "\n\n— ${it.who()}:\n${it.str("body").take(2000)}" }).take(14_000)
    }

    fun reviews(name: String, number: Int, halt: Halt): String {
        val at = "/repos/${path(name)}"
        val whole = get("$at/pulls/$number/reviews?per_page=50", halt).asJsonArray.map { it.asJsonObject }.filter { it.str("body").isNotBlank() }.map { "${it.who()} (${it.str("state").lowercase()}):\n${it.str("body").take(2000)}" }
        val lines = get("$at/pulls/$number/comments?per_page=100", halt).asJsonArray.map { it.asJsonObject }.map { "${it.who()} on ${it.str("path")}${it["line"]?.takeIf { l -> l.isJsonPrimitive }?.let { l -> ":${l.asInt}" }.orEmpty()}:\n${it.str("body").take(1500)}" }
        val talk = get("$at/issues/$number/comments?per_page=50", halt).asJsonArray.map { it.asJsonObject }.map { "${it.who()}:\n${it.str("body").take(1500)}" }
        return (whole + lines + talk).joinToString("\n\n").take(14_000)
    }
    private fun JsonObject.who() = (this["user"] as? JsonObject)?.str("login") ?: "someone"

    // ---- skills of others -----------------------------------------------------------------------

    /** Reads what anyone may read, with the person's sign-in only where there is one and it helps. */
    private fun open(at: String, halt: Halt): JsonElement {
        val key = if (badge() == null) null else runCatching { access(halt) }.getOrNull()
        return try { parse(send("GET", api + at, null, key, halt)) }
        catch (e: Trouble) { if (key == null || e.kind != Trouble.Kind.GITHUB_KEY && !e.say.startsWith("40")) throw e; parse(send("GET", api + at, null, null, halt)) }
    }

    /** The commit a link means, the folder it names, and all files of that commit. */
    fun look(spot: Spot, halt: Halt): Triple<String, String, List<String>> {
        val at = "/repos/${path(spot.repo)}"
        val (sha, under) = if (spot.rest.isEmpty()) open("$at/commits?per_page=1", halt).asJsonArray[0].asJsonObject.str("sha") to "" else {
            // A branch may have slashes in its name, so the shortest that exists is taken.
            val w = spot.rest.split('/')
            (1..minOf(4, w.size)).firstNotNullOfOrNull { n ->
                try { open("$at/commits/${path(w.take(n).joinToString("/"))}", halt).asJsonObject.str("sha") to w.drop(n).joinToString("/") }
                catch (e: Trouble) { if (e.say.startsWith("404") || e.say.startsWith("422")) null else throw e }
            } ?: throw Trouble(Trouble.Kind.GITHUB, "404 ${spot.rest}")
        }
        val tree = open("$at/git/trees/$sha?recursive=1", halt).asJsonObject.list("tree").filter { it.str("type") == "blob" }.map { it.str("path") }
        return Triple(sha, under, tree)
    }

    /** Public repositories that say they hold skills, and what they say of themselves. */
    fun repositories(words: String, halt: Halt): List<Pair<String, String>> {
        fun with(topic: String) = open("/search/repositories?per_page=6&sort=stars&q=" + URLEncoder.encode("$words topic:$topic archived:false", "UTF-8"), halt).asJsonObject.list("items")
        return with("agent-skills").let { if (it.size < 3) it + with("claude-skills") else it }.distinctBy { it.str("full_name") }
            .map { it.str("full_name") to "${it.str("description").take(160)} (${it.num("stargazers_count")} stars, license: ${(it.get("license") as? JsonObject)?.str("spdx_id")?.ifEmpty { null } ?: "none"})" }
    }

    /** One text file of a commit. */
    fun text(repo: String, sha: String, file: String, halt: Halt, most: Int = 200_000): String {
        // Without a sign-in GitHub answers only 60 questions an hour; plain files are not counted.
        if (badge() == null) return words(file, send("GET", "$raw/${path(repo)}/$sha/${path(file)}", null, null, halt).also { if (it.size > most) throw Trouble(Trouble.Kind.GITHUB, "$file is too large.") })
        val o = open("/repos/${path(repo)}/contents/${path(file)}?ref=$sha", halt).asJsonObject
        if (o.num("size") > most || o.str("encoding") != "base64") throw Trouble(Trouble.Kind.GITHUB, "$file is too large.")
        return words(file, java.util.Base64.getMimeDecoder().decode(o.str("content")))
    }
    private fun words(file: String, bytes: ByteArray): String {
        return try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() } catch (_: java.nio.charset.CharacterCodingException) { throw Trouble(Trouble.Kind.GITHUB, "$file is not text.") }
    }

    // ---- requests ----------------------------------------------------------------------------

    private fun path(s: String): String {
        // A name from a file or a model must not reach another address.
        require(s.isNotEmpty() && s.split('/').all { it.isNotEmpty() && it != "." && it != ".." })
        return s.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    }
    private fun get(at: String, halt: Halt): JsonElement = parse(send("GET", api + at, null, access(halt), halt))
    private fun post(method: String, at: String, body: JsonObject, halt: Halt): JsonObject = parse(send(method, api + at, body.toString(), access(halt), halt)).asJsonObject
    private fun parse(bytes: ByteArray) = runCatching { JsonParser.parseString(bytes.text()) }.getOrElse { throw Trouble(Trouble.Kind.SERVER) }
    private fun form(url: String, halt: Halt, vararg fields: Pair<String, String>): JsonObject =
        parse(send("POST", url, fields.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }, null, halt)).asJsonObject

    /** Reads are tried again when the line drops; anything that writes is not, since it may have arrived. */
    private fun send(method: String, url: String, body: String?, token: String?, halt: Halt): ByteArray {
        var tries = 0
        while (true) try { return open(method, url, body, token, halt) { it.some(BODY) } }
        catch (e: Trouble) { if (method != "GET" || !e.again || ++tries > 2) throw e; halt.sleep(1000L shl tries) }
    }

    private fun <T> open(method: String, url: String, body: String?, token: String?, halt: Halt, read: (InputStream) -> T): T {
        var at = url
        var key = token
        repeat(4) {
            halt.check()
            val c = dial(URL(at))
            var next = ""
            try {
                val done = halt.closing({ c.disconnect() }) {
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15_000
                    c.readTimeout = 60_000
                    // Android knows PATCH; other Java machines do not, and GitHub takes POST in its place.
                    try { c.requestMethod = method } catch (e: java.net.ProtocolException) { c.requestMethod = "POST" }
                    c.setRequestProperty("accept", if (at.startsWith(api)) "application/vnd.github+json" else "application/json")
                    c.setRequestProperty("user-agent", "Alfa-Android")
                    if (at.startsWith(api)) c.setRequestProperty("x-github-api-version", "2022-11-28")
                    if (key != null) c.setRequestProperty("authorization", "Bearer $key")
                    if (body != null) {
                        c.doOutput = true
                        c.setRequestProperty("content-type", if (at.startsWith(api)) "application/json" else "application/x-www-form-urlencoded")
                        c.outputStream.use { it.write(body.toByteArray()) }
                    }
                    when (val code = c.responseCode) {
                        in 200..299 -> listOf(c.inputStream.use(read))
                        301, 302, 307, 308 -> { next = URI(at).resolve(c.getHeaderField("location") ?: throw IOException("HTTP $code")).toString(); null }
                        else -> throw refused(c, code)
                    }
                }
                if (done != null) return done[0]
            } catch (e: Refused) { throw trouble(e)
            } catch (e: IOException) { halt.check(); throw Trouble(if (e is java.net.SocketTimeoutException) Trouble.Kind.SLOW else Trouble.Kind.OFFLINE)
            } finally { c.disconnect() }
            if (method != "GET" || URI(next).scheme != URI(at).scheme) throw Trouble(Trouble.Kind.GITHUB, "unexpected redirect")
            // Logs and archives live elsewhere, under an address that already carries its own permission.
            if (URI(next).authority != URI(at).authority) key = null
            at = next
        }
        throw Trouble(Trouble.Kind.GITHUB, "too many redirects")
    }

    private fun refused(c: HttpURLConnection, code: Int): Refused {
        val o = runCatching { JsonParser.parseString(c.errorStream.use { it.some(20_000) }.decodeToString()).asJsonObject }.getOrNull()
        val more = o?.list("errors")?.joinToString("; ") { it.str("message") }.orEmpty()
        val slow = code == 429 || code == 403 && (c.getHeaderField("x-ratelimit-remaining") == "0" || c.getHeaderField("retry-after") != null)
        return Refused(if (slow) 429 else code, listOf(o?.str("message").orEmpty(), more).filter { it.isNotBlank() }.joinToString(": ").take(300))
    }
    private fun trouble(e: Refused) = when (e.code) {
        401 -> Trouble(Trouble.Kind.GITHUB_KEY)
        429 -> Trouble(Trouble.Kind.GITHUB, "429 GitHub's limit for requests is reached. Try again later.")
        in 500..599 -> Trouble(Trouble.Kind.SERVER, "GitHub ${e.code}")
        else -> Trouble(Trouble.Kind.GITHUB, "${e.code} ${e.say}")
    }

    private fun InputStream.some(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) { val n = read(buffer); if (n < 0) break; if (out.size() + n > max) throw Trouble(Trouble.Kind.GITHUB, "The answer is too large."); out.write(buffer, 0, n) }
        return out.toByteArray()
    }
    private fun ByteArray.text() = decodeToString()
    private fun JsonObject.fail() = str("error").takeIf { it.isNotEmpty() }?.let { str("error_description").ifEmpty { it } }

    private companion object { const val KEY = "github"; const val PACK = 150_000_000L; const val BODY = 24_000_000; const val LOG = 24_000_000 }
}

private fun JsonObject.str(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
private fun JsonObject.num(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() } ?: 0
private fun JsonObject.yes(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
private fun JsonObject.list(key: String) = (get(key) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
