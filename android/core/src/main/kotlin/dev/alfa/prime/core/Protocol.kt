package dev.alfa.prime.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * The messages between the host and the engine (spec/contracts.md, section 2).
 * Everything the engine sends is checked here before any rule looks at it, and
 * nothing in a message is an authorization.
 */
object Protocol {
    const val VERSION = 1L
    const val MAX_FRAME = 64 * 1024
    private val ID = Regex("[A-Za-z0-9_-]{1,64}")
    fun isId(s: Any?) = s is String && ID.matches(s)

    enum class Side { HOST, ENGINE }

    data class Frame(val kind: String, val id: String, val job: String, val project: String, val goalVersion: Long, val generation: Long, val seq: Long, val body: Map<String, Any?>) {
        fun json() = Json.write(mapOf("v" to VERSION, "kind" to kind, "id" to id, "job" to job, "project" to project, "goalVersion" to goalVersion, "generation" to generation, "seq" to seq, "body" to body))
    }

    private fun interface Rule { fun ok(v: Any?): Boolean }
    private class Field(val name: String, val optional: Boolean, val rule: Rule)
    private val id = Rule { isId(it) }
    private val positive = Rule { it is Long && it > 0 }
    private val index = Rule { it is Long && it >= 0 }
    private val flag = Rule { it is Boolean }
    private fun text(max: Int) = Rule { it is String && it.length <= max }
    private fun one(vararg s: String) = Rule { it in s }
    private val code = Rule { it is String && it.length <= 64 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' } }
    private val ids = Rule { it is List<*> && it.size <= 32 && it.all { x -> x is String && x.length <= 64 && Regex("[a-z][a-z0-9_.]*").matches(x) } && it.toSet().size == it.size }
    private val any = Rule { it is Map<*, *> }
    private fun f(name: String, rule: Rule) = Field(name, false, rule)
    private fun o(name: String, rule: Rule) = Field(name, true, rule)

    val VERBS = setOf("project.inspect", "site.stage", "site.preview", "zip.request")
    val SCHEMAS = setOf("text", "site.v1")

    private val BODIES: Map<Pair<Side, String>, List<Field>> = mapOf(
        (Side.HOST to "job.start") to listOf(f("goal", any), f("requirements", ids), f("restrictions", ids), f("verbs", ids), f("schemas", ids), f("profile", id), f("budget", any), f("revision", id)),
        (Side.HOST to "model.chunk") to listOf(f("replyTo", id), f("index", index), f("text", text(16_000)), f("final", flag), o("stop", one("stop", "length", "error"))),
        (Side.HOST to "tool.result") to listOf(f("replyTo", id), o("operation", id), f("outcome", one("OK", "DENIED", "FAILED", "UNCERTAIN")), o("output", id), o("error", code), o("detail", text(500)), o("revision", id)),
        (Side.HOST to "job.cancel") to listOf(f("reason", code)),
        (Side.ENGINE to "draft.put") to listOf(f("draft", id), f("index", index), f("text", text(16_000)), f("final", flag)),
        (Side.ENGINE to "model.request") to listOf(f("prompt", id), f("maxOutput", positive), f("schema", code.let { Rule { v -> v is String && v.length <= 32 && Regex("[a-z0-9.]+").matches(v) } })),
        // the verb itself is judged by the broker, which answers UNSUPPORTED
        (Side.ENGINE to "tool.propose") to listOf(f("verb", Rule { it is String && it.length <= 64 && Regex("[a-z][a-z0-9_.]*").matches(it) }), o("input", id), f("expectedRevision", id)),
        (Side.ENGINE to "job.finish") to listOf(o("draft", id), f("claims", ids), f("reason", code)),
    )
    private val ENVELOPE = setOf("v", "kind", "id", "job", "project", "goalVersion", "generation", "seq", "body")

    fun read(bytes: ByteArray, from: Side): Frame {
        val m = Json.parse(bytes).asMap()
        if (m["v"] != VERSION) throw BadMessage("UNSUPPORTED_VERSION")
        if (m.keys != ENVELOPE) throw BadMessage("BAD_ENVELOPE")
        if (!isId(m["id"]) || !isId(m["job"]) || !isId(m["project"])) throw BadMessage("BAD_ID")
        if (!listOf("goalVersion", "generation", "seq").all { positive.ok(m[it]) }) throw BadMessage("BAD_NUMBER")
        val kind = m["kind"] as? String ?: throw BadMessage("BAD_ENVELOPE")
        val fields = BODIES[from to kind] ?: throw BadMessage("UNKNOWN_KIND")
        val body = m["body"].asMap()
        if (body.keys.any { k -> fields.none { it.name == k } }) throw BadMessage("UNKNOWN_FIELD")
        for (x in fields) if (x.name !in body) { if (!x.optional) throw BadMessage("MISSING_FIELD") } else if (!x.rule.ok(body[x.name])) throw BadMessage("BAD_FIELD")
        return Frame(kind, m["id"] as String, m["job"] as String, m["project"] as String, m["goalVersion"] as Long, m["generation"] as Long, m["seq"] as Long, body)
    }

    fun write(f: Frame): ByteArray = f.json().toByteArray().also { if (it.size > MAX_FRAME) throw BadMessage("OVERSIZED") }

    fun send(out: OutputStream, bytes: ByteArray) {
        if (bytes.isEmpty()) throw BadMessage("EMPTY_FRAME")
        if (bytes.size > MAX_FRAME) throw BadMessage("OVERSIZED")
        val n = bytes.size
        synchronized(out) { out.write(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + bytes); out.flush() }
    }

    /** The next frame's bytes, or null at a clean end. A cut-off frame is an error. */
    fun receive(input: InputStream): ByteArray? {
        val head = ByteArray(4)
        var got = 0
        while (got < 4) { val r = input.read(head, got, 4 - got); if (r < 0) { if (got == 0) return null; throw BadMessage("TRUNCATED") }; got += r }
        val n = head.fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }
        if (n == 0L) throw BadMessage("EMPTY_FRAME")
        if (n > MAX_FRAME) throw BadMessage("OVERSIZED")
        return try { ByteArray(n.toInt()).also { DataInputStream(input).readFully(it) } } catch (e: EOFException) { throw BadMessage("TRUNCATED") }
    }
}
