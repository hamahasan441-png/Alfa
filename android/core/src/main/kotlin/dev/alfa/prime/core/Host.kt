package dev.alfa.prime.core

import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Owns the work. The engine proposes and the model writes text; whether
 * something happens, was allowed and is finished is decided here, from the
 * record and from the files themselves (spec/contracts.md).
 *
 * Calls that work ([run], [previewSeen], [export]…) belong on one worker
 * thread. [cancel] may come from any thread and takes effect at once: it
 * raises the job's generation, so whatever still arrives is late.
 */
class Host(
    private val store: Store, private val blobs: Blobs, private val exports: ExportPort,
    private val newEngine: () -> EnginePort, private val newId: () -> String,
    private val now: () -> Long = System::currentTimeMillis,
    private val limits: Limits = Limits(),
) {
    data class Limits(val proposals: Int = 12, val repairs: Int = 2, val outputTokens: Int = 6000, val activeMs: Long = 20 * 60_000, val grantMs: Long = 10 * 60_000, val drafts: Int = 64, val draftChars: Int = 200_000)

    interface Watcher { fun changed(job: String) {}; fun text(job: String, piece: String) {}; fun restart(job: String) {} }
    @Volatile var watcher: Watcher = object : Watcher {}
    @Volatile private var current: Session? = null

    /** The live half of a job: gone with the process, never needed to recover. */
    private inner class Session(val job: String, val project: String, val goalVersion: Long, val generation: Long, val engine: EnginePort, val model: ModelPort) {
        var toEngine = 0L; var fromEngine = 0L; var lost = false
        val drafts = HashMap<String, StringBuilder>(); val finished = HashSet<String>()
        fun late(): Boolean = lost || store.tx { job(job)?.let { it.generation != generation || it.state.terminal } ?: true }
        fun frame(kind: String, body: Map<String, Any?>): ByteArray { toEngine++; return Protocol.write(Protocol.Frame(kind, "h$generation-$toEngine", job, project, goalVersion, generation, toEngine, body)) }
    }
    private class Done(val body: Map<String, Any?>) : Exception()
    private class Refused(val code: String) : Exception(code)

    // ---- the record -------------------------------------------------------

    private fun Store.Tx.move(id: String, to: State, event: String, detail: String = "", generation: Long? = null, change: (Job) -> Job = { it }): Job? {
        val j = job(id) ?: return null
        if (generation != null && j.generation != generation) return null
        if (j.state != to && !j.state.allows(to)) throw IllegalStateException("${j.state} -> $to")
        val n = change(j).copy(state = to, events = j.events + 1, updatedAt = now())
        put(n)
        add(Event(id, n.events, event, detail.take(300), n.updatedAt))
        return n
    }
    private fun note(id: String, event: String, detail: String = "") { store.tx { job(id)?.let { val n = it.copy(events = it.events + 1, updatedAt = now()); put(n); add(Event(id, n.events, event, detail.take(300), n.updatedAt)) } } }
    fun job(id: String): Job? = store.tx { job(id) }

    /** Reads the request and freezes it. Nothing has started when this returns. */
    fun submit(project: String, text: String, profile: String, parent: String? = null): Job {
        val u = newEngine().use { Json.parse(it.understand(text), 8).asMap() }
        val g = u["goal"].asMap()
        val type = g["type"] as String
        val site = if (type == "site") SiteSpec((g["count"] as Long).toInt(), g["title"] as String, g["noun"] as String) else null
        val limits = u["limits"].asList().map { it.asMap()["id"] as String }
        val goal = Goal(1, text, u["language"] as String, type, site, g["zip"] == true, limits, u["requirements"].asList().map { it as String }, g["waitFirst"] == true, (g["need"] as? String).orEmpty())
        val j = Job(newId(), project, goal, profile, createdAt = now(), updatedAt = now(), parent = parent)
        store.tx { put(j); add(Event(j.id, 0, "CREATED", "", now())) }
        watcher.changed(j.id)
        return j
    }

    // ---- running ----------------------------------------------------------

    /** Starts or continues a job until it ends, waits for the user or stops. */
    fun run(id: String, model: ModelPort, approved: Boolean = false) {
        val j = store.tx {
            val j = job(id) ?: return@tx null
            if (j.state.terminal || j.state == State.RECONCILE || j.state == State.EXPORTING) return@tx null
            if (j.goal.type == "permission") {
                // answered from the record, never by a model
                val given = history(j.project, 200).flatMap { grants(it.id) }.filter { it.expiresAt > now() && it.uses > 0 }
                move(id, State.PLANNING, "PLANNING"); move(id, State.RUNNING, "RUNNING"); move(id, State.VERIFYING, "VERIFYING")
                put(Evidence(id, j.goal.version, "answer.text", "r0", "g0", true, "from the approval record", now()))
                return@tx move(id, State.SUCCEEDED, "SUCCEEDED") { it.copy(reason = if (given.isEmpty()) "NO_PERMISSION" else "PERMISSION_EXPORT_ONLY") }.let { null }
            }
            if (j.goal.type !in listOf("site", "chat")) {
                move(id, State.PLANNING, "PLANNING"); return@tx move(id, State.FAILED, "NOT_SUPPORTED", j.goal.need) { it.copy(reason = "NOT_SUPPORTED") }.let { null }
            }
            if (j.goal.waitFirst && !approved && j.generation == 0L) { if (j.state == State.NEW) move(id, State.PLANNING, "PLANNING"); move(id, State.WAITING, "ASKED", "start") { it.copy(waiting = "start") }; return@tx null }
            // the previous owner, if any, is fenced off by the new generation
            move(id, State.PLANNING, "PLANNING", "generation ${j.generation + 1}") { it.copy(generation = it.generation + 1, waiting = null, reason = "") }
        }
        watcher.changed(id)
        if (j == null) return
        model.ready()
        val engine = try { newEngine() } catch (e: RuntimeException) { return pause(id, j.generation, "ENGINE_LOST", e) }
        val s = Session(id, j.project, j.goal.version, j.generation, engine, model)
        current = s
        try {
            val (staged, history, revision) = store.tx { Triple(j.snapshot?.let { snapshot(it) }, history(j.project, 9).filter { it.id != id && it.goal.type == "chat" && it.state == State.SUCCEEDED }.takeLast(4), latest(j.project)?.revision ?: "r0") }
            val goal = buildMap {
                put("type", j.goal.type); put("text", j.goal.text); put("language", j.goal.language); put("limits", j.goal.restrictions)
                j.goal.site?.let { put("count", it.count); put("title", it.title); put("noun", it.noun); put("zip", j.goal.zip) }
                if (staged != null && staged.revision == revision) put("staged", staged.id)
                if (j.goal.type == "chat") put("history", history.flatMap { listOf(mapOf("role" to "user", "content" to it.goal.text.take(2000)), mapOf("role" to "assistant", "content" to it.answer.take(2000))) })
            }
            store.tx { move(id, State.RUNNING, "RUNNING", "", s.generation) } ?: return
            watcher.changed(id)
            pump(s, s.frame("job.start", mapOf("goal" to goal, "requirements" to j.goal.requirements, "restrictions" to j.goal.restrictions, "verbs" to verbs(j.goal), "schemas" to model.schemas.toList(), "profile" to j.profile,
                "budget" to mapOf("proposals" to limits.proposals - j.proposals, "repairs" to limits.repairs, "outputTokens" to 4000), "revision" to revision)))
        } catch (e: BadMessage) { pause(id, s.generation, "ENGINE_PROTOCOL", e) } catch (e: IllegalStateException) { pause(id, s.generation, "ENGINE_LOST", e) } catch (e: IOException) { pause(id, s.generation, "ENGINE_LOST", e) }
        finally {
            // an engine waiting for the user stays; every other one is done
            if (current === s && (s.late() || job(id)?.state != State.WAITING)) { current = null; s.lost = true; engine.close() }
            watcher.changed(id)
        }
    }

    private fun verbs(g: Goal): List<String> = if (g.type != "site" || "no_write" in g.restrictions) listOf("project.inspect") else listOf("project.inspect", "site.stage", "site.preview") + if (g.zip && "no_export" !in g.restrictions) listOf("zip.request") else emptyList()

    private fun pause(id: String, generation: Long, code: String, e: Exception) {
        store.tx { move(id, State.PAUSED, "PAUSED", "$code ${if (e is BadMessage) e.code else e.javaClass.simpleName}", generation) { it.copy(generation = it.generation + 1, reason = code) } }
        watcher.changed(id)
    }

    /** One message to the engine, then everything it answers, in order. */
    private fun pump(s: Session, first: ByteArray) {
        val inbox = ArrayDeque(listOf(first))
        while (true) {
            val out = s.engine.step(inbox.removeFirstOrNull() ?: return)
            val stream = ByteArrayInputStream(out)
            while (true) {
                val raw = Protocol.receive(stream) ?: break
                val f = Protocol.read(raw, Protocol.Side.ENGINE)
                if (s.late()) return
                if (f.job != s.job || f.project != s.project || f.goalVersion != s.goalVersion || f.generation != s.generation) { note(s.job, "REJECTED", "WRONG_SESSION"); throw BadMessage("WRONG_SESSION") }
                val again = f.kind == "tool.propose" && store.tx { receipt(s.job, s.generation, f.id) } != null
                if (!again) { if (f.seq != s.fromEngine + 1) { note(s.job, "REJECTED", "BAD_SEQUENCE"); throw BadMessage("BAD_SEQUENCE") }; s.fromEngine = f.seq }
                when (f.kind) {
                    "draft.put" -> draft(s, f)
                    "model.request" -> inbox += model(s, f)
                    "tool.propose" -> propose(s, f)?.let { inbox += it }
                    "job.finish" -> { finish(s, f); return }
                }
            }
        }
    }

    private fun draft(s: Session, f: Protocol.Frame) {
        val id = f.body["draft"] as String
        if (id in s.finished || (id !in s.drafts && s.drafts.size >= limits.drafts)) throw BadMessage("BAD_DRAFT")
        val b = s.drafts.getOrPut(id) { StringBuilder() }
        b.append(f.body["text"] as String)
        if (s.drafts.values.sumOf { it.length } > limits.draftChars) throw BadMessage("DRAFTS_TOO_LARGE")
        if (f.body["final"] == true) s.finished += id
    }

    private fun model(s: Session, f: Protocol.Frame): List<ByteArray> {
        val j = job(s.job) ?: throw BadMessage("WRONG_SESSION")
        var n = 0L
        fun chunk(text: String, final: Boolean, stop: String? = null) = s.frame("model.chunk", buildMap { put("replyTo", f.id); put("index", n++); put("text", text); put("final", final); stop?.let { put("stop", it) } })
        fun no(code: String): List<ByteArray> { note(s.job, "REJECTED", code); return listOf(chunk("", true, "error")) }
        val prompt = f.body["prompt"] as String
        if (prompt !in s.finished) return no("UNKNOWN_HANDLE")
        val schema = f.body["schema"] as String
        if (schema !in s.model.schemas || schema !in Protocol.SCHEMAS) return no("SCHEMA_NOT_ALLOWED")
        val left = limits.outputTokens - j.outputTokens
        if (left < 64 || j.activeMs >= limits.activeMs) return no("BUDGET")
        val messages = try { Json.parse(s.drafts.getValue(prompt).toString(), 4).asList().map { it.asMap().let { m -> (m["role"] as String) to (m["content"] as String) } } } catch (e: Exception) { return no("BAD_PROMPT") }
        // the user's own words are in every request, whole: a summary of them is not them
        if (messages.none { it.first == "user" && it.second == j.goal.text }) return no("GOAL_MISSING")
        watcher.restart(s.job)
        val text = StringBuilder(); val t0 = now()
        val r = try { s.model.answer(messages, schema, j.goal.site?.count ?: 0, minOf(left.toLong(), f.body["maxOutput"] as Long).toInt()) { p -> if (!s.lost && current === s) { text.append(p); watcher.text(s.job, p) } } }
        catch (e: RuntimeException) { ModelAnswer("error", 0, e.message.orEmpty()) }
        store.tx { job(s.job)?.takeIf { it.generation == s.generation }?.let { put(it.copy(outputTokens = it.outputTokens + r.outputTokens, activeMs = it.activeMs + (now() - t0))) } }
        if (s.late()) return emptyList()
        note(s.job, if (r.stop == "error") "MODEL_ERROR" else "MODEL_ANSWERED", if (r.stop == "error") r.error else "${r.outputTokens} tokens, ${r.stop}")
        if (r.stop == "error") store.tx { job(s.job)?.let { put(it.copy(reason = r.error.take(200))) } }
        val parts = text.toString().replace("\u0000", "").chunkedWhole(8000)
        return parts.mapIndexed { i, p -> chunk(p, i == parts.lastIndex, if (i == parts.lastIndex) r.stop else null) }
    }
    private fun String.chunkedWhole(size: Int): List<String> { val out = ArrayList<String>(); var at = 0; while (at < length) { var e = minOf(length, at + size); if (e < length && this[e - 1].isHighSurrogate()) e--; out += substring(at, e); at = e }; return out.ifEmpty { listOf("") } }

    /** The broker. Returns the answer, or null when the user must act first. */
    private fun propose(s: Session, f: Protocol.Frame): ByteArray? {
        val verb = f.body["verb"] as String; val input = f.body["input"] as String?
        val digest = Digest.of(Json.write(f.body.toSortedMap()).toByteArray())
        fun reply(outcome: String, vararg more: Pair<String, Any?>): Map<String, Any?> = mapOf("replyTo" to f.id, "outcome" to outcome) + more.filter { it.second != null }
        store.tx { receipt(s.job, s.generation, f.id) }?.let { r ->
            if (r.bodyDigest != digest) { note(s.job, "REJECTED", "ID_REUSED"); return s.frame("tool.result", reply("DENIED", "error" to "ID_REUSED")) }
            return r.result?.let { s.frame("tool.result", Json.parse(it).asMap()) } // still waiting for the user: say nothing twice
        }
        val body: Map<String, Any?>? = try {
            val j = job(s.job)!!
            if (verb !in Protocol.VERBS) throw Refused("UNSUPPORTED")
            if (verb !in verbs(j.goal)) throw Refused("NOT_ALLOWED")
            if (j.proposals >= limits.proposals) throw Refused("BUDGET")
            store.tx { job(s.job)?.let { put(it.copy(proposals = it.proposals + 1)) } }
            val revision = store.tx { latest(s.project)?.revision ?: "r0" }
            if (verb == "project.inspect") reply("OK", "revision" to revision)
            else if (f.body["expectedRevision"] != revision) reply("FAILED", "error" to "STALE_REVISION", "revision" to revision)
            else when (verb) {
                "site.stage" -> stage(s, j, input, ::reply)
                else -> {
                    // another project's snapshot gets the same answer as none at all
                    val snap = store.tx { input?.let { snapshot(it) } }?.takeIf { it.project == s.project && it.job == s.job && it.id == j.snapshot } ?: throw Refused("UNKNOWN_HANDLE")
                    if (verb == "zip.request" && store.tx { evidence(s.job) }.none { it.requirement == "site.preview" && it.revision == snap.revision && it.ok }) throw Refused("NOT_PREVIEWED")
                    if (verb == "site.preview" && store.tx { evidence(s.job) }.any { it.requirement == "site.preview" && it.revision == snap.revision && it.ok }) throw Done(reply("OK"))
                    val what = if (verb == "site.preview") "preview" else "export"
                    store.tx { put(Receipt(s.job, s.generation, f.id, digest, null)); move(s.job, State.WAITING, "ASKED", what, s.generation) { it.copy(waiting = what) } } ?: return null
                    pending = Pending(s, f.id, digest)
                    watcher.changed(s.job)
                    null
                }
            }
        } catch (e: Done) { e.body } catch (e: Refused) { note(s.job, "REJECTED", "${e.code} $verb"); reply("DENIED", "error" to e.code) }
        if (body == null) return null
        store.tx { put(Receipt(s.job, s.generation, f.id, digest, Json.write(body))) }
        return s.frame("tool.result", body)
    }

    private fun stage(s: Session, j: Job, input: String?, reply: (String, Array<out Pair<String, Any?>>) -> Map<String, Any?>): Map<String, Any?> {
        if (input == null || input !in s.finished) throw Refused("UNKNOWN_HANDLE")
        val spec = j.goal.site!!
        val doc = try { Site.read(s.drafts.getValue(input).toString()) } catch (e: BadMessage) { return reply("FAILED", arrayOf("error" to e.code)) }
        Site.problems(doc, spec).takeIf { it.isNotEmpty() }?.let { return reply("FAILED", arrayOf("error" to "NOT_AS_ASKED", "detail" to it.joinToString("; ").take(500))) }
        val files = Site.render(doc)
        val stored = files.mapValues { blobs.put(it.value) }
        val snap = store.tx {
            val r = "r" + ((latest(s.project)?.revision?.drop(1)?.toLong() ?: 0) + 1)
            val x = Snapshot("s" + Digest.of("${s.project} $r ${Digest.of(files)}".toByteArray()).take(20), s.project, r, s.job, Digest.of(files), stored, now())
            move(s.job, State.STAGED, "STAGED", r, s.generation) { it.copy(snapshot = x.id) } ?: return@tx null
            put(x)
            move(s.job, State.VERIFYING, "VERIFYING", r, s.generation)
            x
        } ?: throw Refused("LATE")
        val checks = Site.verify(files(snap), spec)
        store.tx {
            for (c in checks) put(Evidence(s.job, s.goalVersion, c.id, snap.revision, "g${s.generation}", c.ok, c.detail, now()))
            if (checks.any { !it.ok }) move(s.job, State.RUNNING, "CHECK_FAILED", checks.first { !it.ok }.detail, s.generation)
        }
        watcher.changed(s.job)
        val bad = checks.filter { !it.ok }
        return if (bad.isEmpty()) reply("OK", arrayOf("output" to snap.id, "revision" to snap.revision)) else reply("FAILED", arrayOf("error" to "CHECK_FAILED", "detail" to bad.joinToString("; ") { it.detail }.take(500), "revision" to snap.revision))
    }

    /** The files of a snapshot, read back and compared with their digests. */
    fun files(s: Snapshot): Map<String, ByteArray> = s.files.mapValues { (name, d) -> blobs.get(d).also { check(Digest.of(it) == d) { "$name is damaged" } } }
    fun snapshot(id: String): Snapshot? = store.tx { snapshot(id) }

    private class Pending(val session: Session, val proposal: String, val digest: String)
    @Volatile private var pending: Pending? = null

    /** Tells the engine what became of the thing it was waiting for. */
    private fun answerPending(id: String, body: Map<String, Any?>) {
        val p = pending?.takeIf { it.session.job == id }; pending = null
        val s = p?.session
        if (s == null || s.lost || s.late()) return conclude(id) // the engine is gone; the record has all that is needed
        try {
            val full = body + mapOf("replyTo" to p.proposal)
            store.tx { put(Receipt(id, s.generation, p.proposal, p.digest, Json.write(full))) }
            pump(s, s.frame("tool.result", full))
        } catch (e: BadMessage) { pause(id, s.generation, "ENGINE_PROTOCOL", e) } catch (e: IllegalStateException) { conclude(id) } catch (e: IOException) { conclude(id) }
        finally { if (job(id)?.state != State.WAITING && current === s) { current = null; s.lost = true; s.engine.close() }; watcher.changed(id) }
    }

    // ---- what only the user can do ----------------------------------------

    /** The page was on the screen, whole, and the user accepted it. */
    fun previewSeen(id: String, snapshotId: String): Boolean {
        val ok = store.tx {
            val j = job(id); val snap = snapshot(snapshotId)
            if (j == null || j.state != State.WAITING || j.waiting != "preview" || snap == null || j.snapshot != snap.id || snap.revision != latest(j.project)?.revision) return@tx false
            put(Evidence(id, j.goal.version, "site.preview", snap.revision, "g${j.generation}", true, "seen", now()))
            move(id, State.VERIFYING, "PREVIEW_SEEN", snap.revision) { it.copy(waiting = null) }
            true
        }
        if (ok) answerPending(id, mapOf("outcome" to "OK"))
        return ok
    }

    /**
     * Writes the ZIP of what was previewed to the place the user picked, reads
     * it back and compares. Only that comparison makes the export finished.
     */
    fun export(id: String, destination: String): Check {
        val zip: ByteArray; val snap: Snapshot; val op: Operation; val files: Map<String, ByteArray>
        val j = job(id)
        if (j == null || j.state != State.WAITING || j.waiting != "export") return Check("site.zip", false, "NOT_ASKED")
        snap = j.snapshot?.let { snapshot(it) } ?: return Check("site.zip", false, "NO_SNAPSHOT")
        files = files(snap); zip = Archive.pack(files)
        val digest = Digest.of(zip)
        val there = try { exports.size(destination) } catch (e: Exception) { null }
        val opId = "op" + Digest.of("$id|${j.goal.version}|site.zip|zip|$digest|$destination".toByteArray()).take(32)
        val known = store.tx { operation(opId) }
        if (known?.state == OpState.VERIFIED) return Check("site.zip", true, "already exported")
        if (there == null) return Check("site.zip", false, "DESTINATION_UNREADABLE")
        // never write over something the user already has there
        if (there > 0) return Check("site.zip", false, "DESTINATION_NOT_EMPTY")
        op = Operation(opId, id, j.goal.version, "site.zip", "zip.export", digest, destination, OpState.PREPARED, "", now())
        val grant = Grant(newId(), j.project, id, "zip.export", digest, destination, now() + limits.grantMs, 1)
        store.tx {
            put(grant); put(op)
            move(id, State.EXPORTING, "EXPORT_PREPARED", opId) { it.copy(waiting = null) }
        }
        watcher.changed(id)
        val allowed = store.tx {
            val g = grant(grant.id)!!; val k = job(id)!!
            val fine = g.uses > 0 && g.expiresAt > now() && g.digest == digest && g.destination == destination && k.state == State.EXPORTING && !k.stopRequested
            if (fine) { put(g.copy(uses = g.uses - 1)); put(op.copy(state = OpState.IN_FLIGHT, updatedAt = now())) }
            fine
        }
        if (!allowed) { store.tx { put(op.copy(state = OpState.FAILED, detail = "GRANT")) }; back(id, "GRANT"); return Check("site.zip", false, "GRANT") }
        var error = ""
        try { exports.write(destination, zip) } catch (e: Exception) { error = e.javaClass.simpleName }
        return settle(id, op, files, error)
    }

    /** Looks at the destination and says what is there now. Never writes. */
    private fun settle(id: String, op: Operation, files: Map<String, ByteArray>, error: String): Check {
        val back = try { exports.read(op.destination) } catch (e: Exception) { null }
        val size = if (back == null) try { exports.size(op.destination) } catch (e: Exception) { null } else back.size.toLong()
        val check = if (back == null) Check("site.zip", false, "NOT_READABLE $error".trim()) else Archive.check(back, files).let { if (it.ok && Digest.of(back) != op.digest) Check("site.zip", false, "ZIP_DIFFERENT") else it }
        val state = when { check.ok -> OpState.VERIFIED; size == 0L -> OpState.FAILED; else -> OpState.UNCERTAIN }
        val j = store.tx {
            put(op.copy(state = state, detail = check.detail, updatedAt = now()))
            val j = job(id)!!
            val snap = snapshot(j.snapshot!!)!!
            put(Evidence(id, j.goal.version, "site.zip", snap.revision, op.id, check.ok, if (check.ok) op.digest else check.detail, now()))
            if (j.state.terminal) return@tx j
            when (state) {
                OpState.VERIFIED -> move(id, State.VERIFYING, "EXPORT_VERIFIED", op.digest) { it.copy(waiting = null) }
                // nothing was written: the same question again, for another place
                OpState.FAILED -> move(id, State.WAITING, "EXPORT_FAILED", check.detail) { it.copy(waiting = "export", reason = "EXPORT_FAILED") }
                else -> move(id, State.RECONCILE, "EXPORT_UNCERTAIN", check.detail) { it.copy(waiting = "reconcile", reason = check.detail) }
            }
        }
        watcher.changed(id)
        if (j?.stopRequested == true && !j.state.terminal && state != OpState.UNCERTAIN) { store.tx { move(id, State.CANCELLED, "CANCELLED", "after the export settled") { it.copy(waiting = null) } }; watcher.changed(id) }
        else if (check.ok) answerPending(id, mapOf("outcome" to "OK", "operation" to op.id))
        return check
    }
    private fun back(id: String, why: String) { store.tx { move(id, State.WAITING, "EXPORT_FAILED", why) { it.copy(waiting = "export", reason = why) } }; watcher.changed(id) }

    /** After an uncertain export: read the place again. Writes nothing. */
    fun reconcile(id: String): Check {
        val j = job(id) ?: return Check("site.zip", false, "UNKNOWN")
        val op = store.tx { operations(id) }.lastOrNull { it.state == OpState.UNCERTAIN || it.state == OpState.IN_FLIGHT }
        if (j.state != State.RECONCILE || op == null) return Check("site.zip", false, "NOTHING_TO_CHECK")
        return settle(id, op, files(snapshot(j.snapshot!!)!!), "")
    }

    /** The user looked at the uncertain file and wants to choose another place. */
    fun exportElsewhere(id: String) { store.tx { if (job(id)?.state == State.RECONCILE) { operations(id).filter { it.state == OpState.UNCERTAIN || it.state == OpState.IN_FLIGHT }.forEach { put(it.copy(state = OpState.FAILED, detail = "given up by the user")) }; move(id, State.WAITING, "ASKED", "export") { it.copy(waiting = "export") } } }; watcher.changed(id) }

    /** Stop. The record changes first; the model is asked second and not waited for. */
    fun cancel(id: String) {
        val s = current?.takeIf { it.job == id }
        store.tx {
            val j = job(id) ?: return@tx
            if (j.state.terminal) return@tx
            // a write that has begun is settled first, then the stop is honoured
            if (j.state == State.EXPORTING || j.state == State.RECONCILE) { put(j.copy(stopRequested = true)); return@tx }
            move(id, State.CANCELLED, "CANCELLED") { it.copy(generation = it.generation + 1, waiting = null) }
        }
        s?.let(::drop)
        watcher.changed(id)
    }

    private fun drop(s: Session) {
        s.lost = true
        s.model.stop()
        // an engine that only waits for the user has no other thread to close it
        if (pending?.session === s) { pending = null; current = null; s.engine.close() }
    }

    fun pauseByUser(id: String, why: String = "USER") {
        val s = current?.takeIf { it.job == id }
        store.tx { val j = job(id) ?: return@tx; if (!j.state.terminal && j.state != State.EXPORTING && j.state != State.RECONCILE && j.state != State.PAUSED) move(id, State.PAUSED, "PAUSED", why) { it.copy(generation = it.generation + 1, reason = why) } }
        s?.let(::drop)
        watcher.changed(id)
    }

    /** At start: whatever was in progress has no owner any more. Starts nothing. */
    fun recover() {
        for (j in store.tx { open() }) {
            store.tx {
                val ops = operations(j.id)
                when {
                    ops.any { it.state == OpState.IN_FLIGHT || it.state == OpState.UNCERTAIN } -> move(j.id, State.RECONCILE, "RECOVERED", "an export was in progress") { it.copy(generation = it.generation + 1, waiting = "reconcile", reason = "INTERRUPTED") }
                    j.state == State.EXPORTING -> { ops.filter { it.state == OpState.PREPARED }.forEach { put(it.copy(state = OpState.FAILED, detail = "not begun")) }; move(j.id, State.WAITING, "RECOVERED", "the export had not begun") { it.copy(generation = it.generation + 1, waiting = "export") } }
                    j.state == State.WAITING -> move(j.id, State.WAITING, "RECOVERED", j.waiting.orEmpty()) { it.copy(generation = it.generation + 1) }
                    j.state == State.PAUSED || j.state == State.RECONCILE || j.state == State.NEW -> Unit
                    else -> move(j.id, State.PAUSED, "RECOVERED", j.state.name) { it.copy(generation = it.generation + 1, reason = "INTERRUPTED") }
                }
            }
            watcher.changed(j.id)
        }
    }

    // ---- the end ----------------------------------------------------------

    private fun finish(s: Session, f: Protocol.Frame) {
        val id = s.job; val claims = f.body["claims"].asList().map { it as String }; val reason = f.body["reason"] as String
        val draft = (f.body["draft"] as String?)?.takeIf { it in s.finished }?.let { s.drafts.getValue(it).toString() }
        store.tx {
            val j = job(id) ?: return@tx
            if (draft != null) put(j.copy(answer = draft.take(limits.draftChars)))
            if (j.goal.type == "chat") {
                move(id, State.VERIFYING, "VERIFYING", "", s.generation)
                val text = draft.orEmpty()
                val problem = when { text.isBlank() -> "there is no answer"; reason == "length" -> "the answer was cut off"; "answer.text" !in claims -> reason; j.goal.language == "ckb" && text.none { it in '\u0600'..'\u06ff' } -> "the answer is not in Kurdish"; else -> "" }
                put(Evidence(id, j.goal.version, "answer.text", "r0", "g${s.generation}", problem.isEmpty(), problem, now()))
            } else if (j.reason.isEmpty() || reason != "model_error") put(job(id)!!.copy(reason = if (reason == "complete") "" else reason))
        }
        conclude(id)
    }

    /** The only way to SUCCEEDED: every requirement has a passing check on the
     *  current goal and revision. What the engine claims is not looked at. */
    private fun conclude(id: String) {
        val j = job(id) ?: return
        if (j.state.terminal || j.state == State.WAITING || j.state == State.RECONCILE || j.state == State.EXPORTING) return
        store.tx {
            val revision = j.snapshot?.let { snapshot(it)?.revision } ?: "r0"
            val latest = if (j.goal.type == "site") latest(j.project)?.revision else revision
            val proof = evidence(id).filter { it.goalVersion == j.goal.version && it.revision == revision }.groupBy { it.requirement }.mapValues { it.value.last() }
            val open = j.goal.requirements.filter { proof[it]?.ok != true }
            val unsettled = operations(id).any { it.state == OpState.PREPARED || it.state == OpState.IN_FLIGHT || it.state == OpState.UNCERTAIN }
            when {
                open.isEmpty() && j.goal.requirements.isNotEmpty() && revision == latest && !unsettled && !j.stopRequested -> { if (j.state != State.VERIFYING) move(id, State.VERIFYING, "VERIFYING"); move(id, State.SUCCEEDED, "SUCCEEDED") { it.copy(waiting = null, reason = "") } }
                // the page is there and checked; only the user's part is missing
                j.goal.type == "site" && listOf("site.items", "site.page").all { proof[it]?.ok == true } && open.first() in listOf("site.preview", "site.zip") && revision == latest -> { val w = if (open.first() == "site.preview") "preview" else "export"; if (j.state == State.PAUSED) return@tx; move(id, State.WAITING, "ASKED", w) { it.copy(waiting = w) } }
                else -> { if (j.state == State.STAGED) move(id, State.VERIFYING, "VERIFYING"); move(id, State.FAILED, "FAILED", "open: ${open.joinToString()}") { it.copy(waiting = null, reason = it.reason.ifEmpty { proof[open.firstOrNull()]?.detail ?: "INCOMPLETE" }) } }
            }
        }
        watcher.changed(id)
    }
}
