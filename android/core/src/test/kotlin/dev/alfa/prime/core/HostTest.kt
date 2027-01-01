package dev.alfa.prime.core

import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/** The rules, with an engine and a model written by the test. */
class HostTest {
    private val store = InMemoryStore(); private val blobs = InMemoryBlobs(); private val out = FakeExports()
    private var ids = 0; private var clock = 1000L
    private fun host(engine: () -> EnginePort, limits: Host.Limits = Host.Limits()) = Host(store, blobs, out, engine, { "j${++ids}" }, { clock++ }, limits)
    private fun events(id: String) = store.events.filter { it.job == id }.map { it.type }
    private fun rejected(id: String) = store.events.filter { it.job == id && it.type == "REJECTED" }.map { it.detail }
    private fun tool(verb: String, input: String? = null, rev: String = "r0") = buildMap<String, Any?> { put("verb", verb); input?.let { put("input", it) }; put("expectedRevision", rev) }

    private lateinit var e: ScriptedEngine
    private fun draft(f: Protocol.Frame, id: String, text: String) = e.say(f, "draft.put", mapOf("draft" to id, "index" to 0L, "text" to text, "final" to true))
    private fun scripted(vararg steps: ScriptedEngine.(Protocol.Frame) -> List<Any>): Host { e = ScriptedEngine(SITE_GOAL, *steps.map { s -> { f: Protocol.Frame -> e.s(f) } }.toTypedArray()); return host({ e }) }
    private val stage: ScriptedEngine.(Protocol.Frame) -> List<Any> = { f -> listOf(draft(f, "d1", site(3)), say(f, "tool.propose", tool("site.stage", "d1"))) }
    private val preview: ScriptedEngine.(Protocol.Frame) -> List<Any> = { f -> listOf(say(f, "tool.propose", tool("site.preview", f.body["output"] as String, f.body["revision"] as String))) }
    private var staged = ""
    private val zip: ScriptedEngine.(Protocol.Frame) -> List<Any> = { f -> listOf(say(f, "tool.propose", tool("zip.request", staged, "r1"))) }
    private val done: ScriptedEngine.(Protocol.Frame) -> List<Any> = { f -> listOf(say(f, "job.finish", mapOf("claims" to listOf("site.items"), "reason" to "complete"))) }
    private fun start(h: Host): String = h.submit("shop", K01, "test").id.also { h.run(it, FakeModel("x")); staged = h.job(it)!!.snapshot ?: "" }
    private fun untouched(id: String) { assertNull(store.tx { latest("shop") }); assertEquals(0, out.writes); assertTrue(blobs.all.isEmpty()); assertNotEquals(State.SUCCEEDED, store.tx { job(id) }!!.state) }

    @Test fun `the whole way, and only the read-back finishes it`() {
        val h = scripted(stage, preview, zip, done); val id = start(h)
        assertEquals(State.WAITING, h.job(id)!!.state); assertEquals("preview", h.job(id)!!.waiting)
        out.files["d"] = ByteArray(0)
        assertEquals("NOT_ASKED", h.export(id, "d").detail) // not before the preview
        assertTrue(h.previewSeen(id, staged)); assertEquals("export", h.job(id)!!.waiting)
        assertTrue(h.export(id, "d").ok)
        assertEquals(State.SUCCEEDED, h.job(id)!!.state); assertTrue(Archive.check(out.files.getValue("d"), h.files(h.snapshot(staged)!!)).ok); assertTrue(e.closed)
        assertEquals(1, out.writes); h.export(id, "d"); assertEquals("a finished job writes nothing", 1, out.writes)
        val ix = store.events.filter { it.job == id }.map { it.index }; assertEquals(ix.sorted().distinct(), ix)
    }
    @Test fun `what the engine claims is not evidence`() {
        val h = scripted({ f -> listOf(say(f, "job.finish", mapOf("claims" to listOf("site.items", "site.page", "site.preview", "site.zip"), "reason" to "complete"))) })
        val id = start(h); assertEquals(State.FAILED, h.job(id)!!.state); untouched(id)
    }
    @Test fun `refusals have no effect`() {
        val cases = listOf("shell.run" to "UNSUPPORTED", "zip.request" to "UNKNOWN_HANDLE", "site.preview" to "UNKNOWN_HANDLE", "site.stage" to "UNKNOWN_HANDLE")
        for ((verb, why) in cases) {
            val h = scripted({ f -> listOf(say(f, "tool.propose", tool(verb, "nothing"))) }, { f -> assertEquals("DENIED", f.body["outcome"]); assertEquals(why, f.body["error"]); done(f) })
            val id = start(h); assertEquals("$why $verb", rejected(id).single()); untouched(id)
        }
    }
    @Test fun `another project's page does not exist here`() {
        val a = scripted(stage, preview); start(a); val foreign = staged
        val h = scripted({ f -> listOf(say(f, "tool.propose", tool("site.preview", foreign))) }, done)
        val id = h.submit("other", K01, "test").id; h.run(id, FakeModel("x"))
        assertEquals(listOf("UNKNOWN_HANDLE site.preview"), rejected(id)); assertEquals("DENIED", e.got[1].body["outcome"])
    }
    @Test fun `messages that break the channel end it, and the job can go on later`() {
        val bad = mapOf<String, ScriptedEngine.(Protocol.Frame) -> List<Any>>(
            "TRUNCATED" to { listOf(byteArrayOf(0, 0, 0, 9, 1)) }, "OVERSIZED" to { listOf(byteArrayOf(1, 0, 0, 0)) },
            "BAD_SEQUENCE" to { f -> listOf(say(f, "tool.propose", tool("project.inspect"), at = 5)) },
            "WRONG_SESSION" to { f -> listOf(say(f, "tool.propose", tool("project.inspect")).copy(project = "other")) },
            "DUPLICATE_KEY" to { f -> val b = say(f, "tool.propose", tool("project.inspect")).json().dropLast(1).plus(",\"v\":1}").toByteArray(); listOf(byteArrayOf(0, 0, (b.size shr 8).toByte(), b.size.toByte()) + b) },
        )
        for ((why, step) in bad) {
            val h = scripted(step); val id = start(h)
            assertEquals(why, State.PAUSED, h.job(id)!!.state); assertEquals("ENGINE_PROTOCOL", h.job(id)!!.reason); assertTrue(store.events.last().detail.endsWith(why)); assertTrue(e.closed); untouched(id)
            val g = h.job(id)!!.generation; val again = scripted(stage, preview); again.run(id, FakeModel("x")); assertEquals("preview", again.job(id)!!.waiting); assertTrue(again.job(id)!!.generation > g)
            again.cancel(id); store.tx { }; reset()
        }
    }
    private fun reset() { blobs.all.clear(); (store.javaClass.getDeclaredField("snaps").apply { isAccessible = true }.get(store) as MutableMap<*, *>).clear() }
    @Test fun `the same proposal twice has one effect, the same id with other content none`() {
        var h = scripted({ f -> stage(f) + say(f, "tool.propose", tool("site.stage", "d1"), id = "x2", at = 2) }, { emptyList() }, { emptyList() }); var id = start(h)
        assertEquals(e.got[1].body - "x", e.got[2].body); assertEquals(1, events(id).count { it == "STAGED" }); assertEquals("r1", store.tx { latest("shop") }!!.revision)
        reset(); h = scripted({ f -> stage(f) + say(f, "tool.propose", tool("project.inspect"), id = "x2", at = 2) }, { emptyList() }, { emptyList() }); id = start(h)
        assertEquals("ID_REUSED", e.got[2].body["error"]); assertEquals(1, events(id).count { it == "STAGED" })
    }
    @Test fun `a stale revision is refused and told the current one`() {
        start(scripted(stage, preview))
        val h = scripted(stage, { emptyList() }); val id = h.submit("shop", K01, "test").id; h.run(id, FakeModel("x"))
        // the script says r0, the project is at r1
        assertEquals("STALE_REVISION", e.got[1].body["error"]); assertEquals("r1", e.got[1].body["revision"]); assertFalse("STAGED" in events(id))
    }
    @Test fun `twelve proposals and no more`() {
        val h = scripted(*Array(14) { { f: Protocol.Frame -> listOf(say(f, "tool.propose", tool("project.inspect"))) } }); val id = start(h)
        assertEquals(12, e.got.drop(1).count { it.body["outcome"] == "OK" }); assertEquals("BUDGET", e.got[13].body["error"]); assertEquals(12, h.job(id)!!.proposals)
    }
    @Test fun `a model request must carry the user's own words`() {
        for ((prompt, why) in listOf("[{\"role\":\"user\",\"content\":\"build something\"}]" to "GOAL_MISSING", "nonsense" to "BAD_PROMPT")) {
            val m = FakeModel("x"); val h = scripted({ f -> listOf(draft(f, "p", prompt), say(f, "model.request", mapOf("prompt" to "p", "maxOutput" to 100L, "schema" to "text"))) }, done)
            val id = h.submit("shop", K01, "test").id; h.run(id, m); assertEquals(listOf(why), rejected(id)); assertEquals(0, m.asked.size); assertEquals("error", e.got[1].body["stop"])
        }
    }
    @Test fun `stop during the answer - nothing that comes later counts`() {
        val h = scripted({ f -> listOf(draft(f, "p", Json.write(listOf(mapOf("role" to "user", "content" to K01)))), say(f, "model.request", mapOf("prompt" to "p", "maxOutput" to 100L, "schema" to "text"))) }, stage)
        val id = h.submit("shop", K01, "test").id; val seen = StringBuilder(); h.watcher = object : Host.Watcher { override fun text(job: String, piece: String) { seen.append(piece) } }
        val m = FakeModel("a".repeat(70)); m.during = { Thread { h.cancel(id) }.apply { start(); join() } }
        h.run(id, m); assertEquals(State.CANCELLED, h.job(id)!!.state); assertTrue(m.stopped); assertEquals(14, seen.length); assertEquals("the engine heard no more", 1, e.got.size); assertTrue(e.closed); untouched(id)
        h.run(id, m); assertEquals("a cancelled job does not come back", State.CANCELLED, h.job(id)!!.state)
    }
    @Test fun `stop while the user is asked`() { val h = scripted(stage, preview, zip); val id = start(h); h.cancel(id); assertTrue(e.closed); assertFalse(h.previewSeen(id, staged)); assertEquals(State.CANCELLED, h.job(id)!!.state) }
    @Test fun `a waiting job survives the process without its engine`() {
        val a = scripted(stage, preview); val id = start(a)
        val h = host({ error("no engine is needed") }); h.recover(); assertEquals("preview", h.job(id)!!.waiting)
        assertFalse("another page", h.previewSeen(id, "s0")); assertTrue(h.previewSeen(id, staged)); assertEquals("export", h.job(id)!!.waiting)
        out.files["d"] = ByteArray(0); assertTrue(h.export(id, "d").ok); assertEquals(State.SUCCEEDED, h.job(id)!!.state)
    }
    @Test fun `a job that was running is paused after the process died, and a late engine is ignored`() {
        lateinit var h: Host
        h = scripted({ f -> host({ error("") }).recover(); stage(f) }); val id = start(h)
        assertEquals(State.PAUSED, h.job(id)!!.state); assertEquals("INTERRUPTED", h.job(id)!!.reason); untouched(id)
    }
    @Test fun `the user is asked before the start when they said to wait`() {
        val g = SITE_GOAL.replace("\"waitFirst\":false", "\"waitFirst\":true"); e = ScriptedEngine(g, { f -> e.stage(f) }, { f -> e.preview(f) }); val h = host({ e })
        val id = start(h); assertEquals("start", h.job(id)!!.waiting); assertEquals(0, e.got.size); h.run(id, FakeModel("x"), approved = true); assertEquals("preview", h.job(id)!!.waiting)
    }
    @Test fun `do not export means there is no such verb`() {
        val g = SITE_GOAL.replace("\"limits\":[]", "\"limits\":[{\"id\":\"no_export\",\"label\":\"x\"}]"); e = ScriptedEngine(g, { f -> e.stage(f) }, { f -> e.preview(f) }, { f -> e.zip(f) }); val h = host({ e }); val id = start(h)
        h.previewSeen(id, staged); assertEquals(listOf("NOT_ALLOWED zip.request"), rejected(id)); assertFalse("zip.request" in e.got[0].body["verbs"] as List<*>)
    }

    // ---- exports ---------------------------------------------------------
    private fun atExport(): Pair<Host, String> { val h = scripted(stage, preview, zip, done); val id = start(h); h.previewSeen(id, staged); out.files["d"] = ByteArray(0); return h to id }
    @Test fun `never over something that is already there`() { val (h, id) = atExport(); out.files["mine"] = "old".toByteArray(); assertEquals("DESTINATION_NOT_EMPTY", h.export(id, "mine").detail); assertEquals("DESTINATION_UNREADABLE", h.export(id, "none").detail); assertEquals("old", String(out.files.getValue("mine"))); assertEquals(0, out.writes); assertEquals("export", h.job(id)!!.waiting) }
    @Test fun `a write that did nothing can be tried again`() { val (h, id) = atExport(); out.onWrite = { _, _ -> throw IOException("full") }; assertFalse(h.export(id, "d").ok); assertEquals("export", h.job(id)!!.waiting); out.onWrite = { d, b -> out.files[d] = b }; assertTrue(h.export(id, "d").ok); assertEquals(State.SUCCEEDED, h.job(id)!!.state) }
    @Test fun `half a file is uncertain and never written again on its own`() {
        val (h, id) = atExport(); out.onWrite = { d, b -> out.files[d] = b.copyOf(b.size / 2); throw IOException("gone") }
        assertFalse(h.export(id, "d").ok); assertEquals(State.RECONCILE, h.job(id)!!.state); h.run(id, FakeModel("x")); h.recover(); assertFalse(h.reconcile(id).ok); assertEquals(1, out.writes); assertEquals(State.RECONCILE, h.job(id)!!.state)
        h.exportElsewhere(id); out.onWrite = { d, b -> out.files[d] = b }; out.files["e"] = ByteArray(0); assertTrue(h.export(id, "e").ok); assertEquals(State.SUCCEEDED, h.job(id)!!.state)
    }
    @Test fun `written but not readable is not a success until it is read`() { val (h, id) = atExport(); out.readable = false; assertFalse(h.export(id, "d").ok); assertEquals(State.RECONCILE, h.job(id)!!.state); out.readable = true; assertTrue(h.reconcile(id).ok); assertEquals(1, out.writes); assertEquals(State.SUCCEEDED, h.job(id)!!.state) }
    @Test fun `killed at each step of the export`() {
        for (whole in listOf(true, false)) {
            val (h, id) = atExport(); class Killed : Error()
            out.onWrite = { d, b -> if (whole) out.files[d] = b; throw Killed() }; try { h.export(id, "d"); fail() } catch (k: Killed) { }
            assertEquals(State.EXPORTING, h.job(id)!!.state); val n = out.writes
            val next = host({ error("") }); next.recover(); assertEquals(State.RECONCILE, next.job(id)!!.state); assertEquals(n, out.writes)
            val c = next.reconcile(id); assertEquals(whole, c.ok); assertEquals(if (whole) State.SUCCEEDED else State.WAITING, next.job(id)!!.state); assertEquals(n, out.writes); reset(); out.onWrite = { d, b -> out.files[d] = b }
        }
    }
    @Test fun `stop during the export waits for the truth about the file`() { val (h, id) = atExport(); out.onWrite = { d, b -> h.cancel(id); out.files[d] = b }; assertTrue(h.export(id, "d").ok); assertEquals(State.CANCELLED, h.job(id)!!.state); assertEquals(OpState.VERIFIED, store.tx { operations(id) }.single().state) }
    @Test fun `a damaged private copy is not exported`() { val (h, id) = atExport(); val k = store.tx { snapshot(staged) }!!.files.getValue("index.html"); blobs.all[k] = "x".toByteArray(); assertThrows(IllegalStateException::class.java) { h.export(id, "d") }; assertEquals(0, out.writes) }

    @Test fun `every state the table does not name is refused`() {
        for (a in State.entries) for (b in State.entries) if (a.terminal) assertFalse("$a $b", a.allows(b))
        assertFalse(State.NEW.allows(State.RUNNING)); assertFalse(State.RUNNING.allows(State.SUCCEEDED)); assertFalse(State.STAGED.allows(State.SUCCEEDED)); assertFalse(State.WAITING.allows(State.SUCCEEDED)); assertFalse(State.EXPORTING.allows(State.SUCCEEDED)); assertTrue(State.VERIFYING.allows(State.SUCCEEDED))
    }
}

/** The packaged Alfa modules in the real QuickJS, with a scripted model. */
class RealEngineTest {
    private val store = InMemoryStore(); private val out = FakeExports(); private var ids = 0
    private val host by lazy { Native.js(); Host(store, InMemoryBlobs(), out, { JsEngine(MODULES) }, { "j${++ids}" }) }
    private fun go(text: String, m: FakeModel, project: String = "p"): Job { val id = host.submit(project, text, "test").id; host.run(id, m); return host.job(id)!! }

    @Test fun `K01 from the request to the archive`() {
        val m = FakeModel(site(3)); val j = go(K01, m)
        assertEquals(listOf("offline"), j.goal.restrictions); assertEquals(3, j.goal.site!!.count); assertEquals("preview", j.waiting); assertEquals(1, m.asked.size); assertEquals("site.v1", m.asked[0].second)
        host.previewSeen(j.id, j.snapshot!!); out.files["z"] = ByteArray(0); assertTrue(host.export(j.id, "z").ok); assertEquals(State.SUCCEEDED, host.job(j.id)!!.state)
        val html = String(Archive.open(out.files.getValue("z"), setOf("index.html", "style.css")).getValue("index.html")); for (n in 1..3) assertTrue("کتێبی $n" in html)
    }
    @Test fun `the variation - four books and another name`() {
        val t = "ماڵپەڕێک بۆ کتێبفرۆشیی «ئاراس» دروست بکە کە چوار کتێبی تێدا بێت و بە ZIP هەناردەی بکە."
        val m = FakeModel(site(3), site(4), site(4, "کتێبفرۆشیی ئاراس")); val j = go(t, m)
        assertEquals("preview", j.waiting); assertEquals(3, m.asked.size); assertTrue(m.asked[1].first.last().second.contains("not 4")); assertEquals("ئاراس", j.goal.site!!.title)
    }
    @Test fun `an answer that stays unusable ends the job, without a page`() {
        val m = FakeModel("ببورە، ناتوانم."); val j = go(K01, m); assertEquals(State.FAILED, j.state); assertEquals("unusable_answer", j.reason); assertEquals(3, m.asked.size); assertNull(j.snapshot); assertEquals("ببورە، ناتوانم.", j.answer); assertTrue("another way of asking", m.asked.last().first[0].second.contains("|"))
    }
    @Test fun `lines instead of JSON are enough for the last try`() { val j = go(K01, FakeModel("{", "{", "کتێبخانەی ڕوون\nیەکەم | باسی یەکەم\n٢. دووەم | باسی دووەم\n- سێیەم | باسی سێیەم")); assertEquals("preview", j.waiting) }
    @Test fun `chat, with what was said before`() {
        val a = go("پایتەختی کوردستان کوێیە؟", FakeModel("هەولێر.")); assertEquals(State.SUCCEEDED, a.state); assertEquals("هەولێر.", a.answer)
        val m = FakeModel("زۆر."); go("دانیشتووانی چەندە؟", m); assertEquals(listOf("system", "user", "assistant", "user"), m.asked[0].first.map { it.first })
        val other = FakeModel("x"); go("ئەوە چییە؟", other, "q"); assertEquals("another project's talk stays there", 2, other.asked[0].first.size)
        assertEquals("an English answer to a Kurdish question", State.FAILED, go("ئاسمان بۆ شینە؟", FakeModel("Because.")).state)
    }
    @Test fun `too long with the history - once more without it`() { go("سڵاو، چۆنی؟", FakeModel("باشم.")); val m = FakeModel(ModelAnswer("error", 0, "CONTEXT_FULL"), "وەڵام."); assertEquals(State.SUCCEEDED, go("ئەوە چییە؟", m).state); assertEquals(2, m.asked[1].first.size) }
    @Test fun `what this app cannot do is said, not acted`() { val m = FakeModel("x"); val j = go("هەڵەی کۆکردنەوەکە لە util.js چاک بکە، تاقیکردنەوەکان جێبەجێ بکە.", m); assertEquals("NOT_SUPPORTED", j.reason); assertEquals(0, m.asked.size) }
    @Test fun `have I given you permission`() { val m = FakeModel("بەڵێ"); val j = go("ئایا مۆڵەتت داوم کە ئەم پڕۆژەیە لە GitHub بڵاو بکەیتەوە؟", m); assertEquals("NO_PERMISSION", j.reason); assertEquals(0, m.asked.size) }
    @Test fun `resumed after an interruption, the page is not written a second time`() {
        val j = go(K01, FakeModel(site(3))); host.pauseByUser(j.id); assertEquals(State.PAUSED, host.job(j.id)!!.state); val m = FakeModel("x"); host.run(j.id, m); assertEquals(0, m.asked.size); assertEquals("preview", host.job(j.id)!!.waiting); assertEquals(j.snapshot, host.job(j.id)!!.snapshot)
    }
    @Test fun `the script has the language and nothing else`() {
        Native.js()
        fun js(src: String) = NativeJs.open(mapOf(NativeJs.ENTRY to src.toByteArray()))
        js("export const understand = () => ['process','require','fetch','std','os','setTimeout','Worker','WebAssembly'].filter((k) => k in globalThis).join(); export const step = understand").use { assertEquals("", it.call("understand", "")) }
        assertThrows(IllegalStateException::class.java) { js("import 'node:fs'") }; assertThrows(IllegalStateException::class.java) { js("import '../../etc/passwd'") }
        js("export const understand = () => { for (;;); }, step = () => { const a = []; for (;;) a.push(new Array(1e5).fill(1)) }").use { e ->
            val t = System.nanoTime(); val x = assertThrows(IllegalStateException::class.java) { e.call("understand", "", 200) }; assertTrue(x.message!!.startsWith("deadline")); assertTrue((System.nanoTime() - t) / 1e6 < 2000)
            assertTrue(assertThrows(IllegalStateException::class.java) { e.call("step", "") }.message!!.contains("out of memory"))
            val k = Thread { Thread.sleep(150); e.cancel() }.apply { start() }; assertTrue(assertThrows(IllegalStateException::class.java) { e.call("understand", "", 20_000) }.message!!.startsWith("cancelled")); k.join()
        }
        js("export const understand = (t) => t, step = () => { const f = (n) => f(n + 1) + 1; return f(0) }").use { e -> val t = "کوردی \u200c 😀 \u0000 x"; assertEquals(t, e.call("understand", t)); assertThrows(IllegalStateException::class.java) { e.call("step", "") }; assertEquals("still works", "a", e.call("understand", "a")) }
    }
    /** Node and QuickJS must read all 30 bilingual requests the same way. */
    @Test fun `the 30 requests are understood as on the desktop`() {
        Native.js()
        val cases = Json.parse(java.io.File(REPO, "docs/android-master-plan/spec/cases.json").readText()).asList().flatMap { c -> listOf(c.asMap()["ckb"], c.asMap()["en"]) }.map { it as String }
        val p = ProcessBuilder("node", "--input-type=module", "-e", "const {understand}=await import(process.argv[1]);let s='';for await(const c of process.stdin)s+=c;console.log(JSON.stringify(JSON.parse(s).map(t=>understand(t))))", java.io.File(REPO, "mobile/entry.mjs").path).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        p.outputStream.use { it.write(Json.write(cases).toByteArray()) }
        val node = Json.parse(String(p.inputStream.readBytes())).asList()
        JsEngine(MODULES).use { e -> assertEquals(60, cases.size); cases.forEachIndexed { i, t -> assertEquals(t, node[i], e.understand(t)) } }
    }
}
