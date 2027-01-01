package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * One task of the trial. The model gets the request and the files. The check is a program it never
 * sees: the app runs it on the files afterwards, so what the model says about its work counts for nothing.
 */
internal class Task(val id: String, private val ku: String, private val en: String, val ask: String, val files: Map<String, String>, val language: Language, val path: String, val code: String) {
    fun title(l: Lang) = l.of(ku, en)
}

/** They are kept as a file of the app, so that the same ones can be tried on a computer. */
internal fun tasks(json: String): List<Task> = JsonParser.parseString(json).asJsonArray.map { it.asJsonObject }.map { o ->
    val c = o.getAsJsonObject("check")
    Task(o["id"].asString, o["ku"].asString, o["en"].asString, o["ask"].asString, o.getAsJsonObject("files").entrySet().associate { it.key to it.value.asString },
        Language.of(c["language"].asString)!!, c["path"]?.asString.orEmpty(), c["code"].asString)
}

/** ok: what the app's own check found. end: what the model made of its own work. */
internal data class Mark(val id: String, val ok: Boolean, val end: End, val used: Used, val millis: Long, val say: String = "") {
    /** It said that it was done, and it was not. The worst kind of answer. */
    val wrong get() = !ok && end == End.DONE
}

/** One trial of one model. now: the task it is at; null when it has ended. */
internal data class Exam(
    val id: String, val at: Long, val model: String, val provider: String, val level: Level, val ultra: Boolean,
    val marks: List<Mark> = emptyList(), val all: Int = 0, val now: String? = null, val step: String = "", val trouble: Trouble? = null
) {
    val busy get() = now != null
    val good get() = marks.count { it.ok }
    val wrong get() = marks.count { it.wrong }
    val used get() = marks.fold(Used()) { all, m -> all + m.used }
    val millis get() = marks.sumOf { it.millis }
}

/** The trials of this phone, the newest first. */
internal class Exams(private val file: File) {
    fun all(): List<Exam> = synchronized(this) {
        if (!file.isFile) return emptyList()
        runCatching { JsonParser.parseString(file.readText()).asJsonArray.map { it.asJsonObject }.map { o ->
            fun s(x: JsonObject, key: String) = x[key]?.asString.orEmpty()
            Exam(s(o, "id"), o["at"].asLong, s(o, "model"), s(o, "provider"), Level.entries.find { it.name == s(o, "level") } ?: Level.AUTO, o["ultra"].asBoolean,
                o.getAsJsonArray("marks").map { it.asJsonObject }.map { m ->
                    Mark(s(m, "id"), m["ok"].asBoolean, End.entries.find { it.name == s(m, "end") } ?: End.STOPPED,
                        Used(m["in"].asLong, m["out"].asLong, m["guessed"]?.asBoolean == true, cost = m["cost"]?.asDouble, part = m["part"]?.asBoolean == true), m["millis"].asLong, s(m, "say"))
                }, o["all"].asInt)
        } }.getOrDefault(emptyList())
    }
    fun put(exam: Exam) = synchronized(this) { write((listOf(exam) + all().filter { it.id != exam.id }).take(KEEP)) }
    fun remove(id: String) = synchronized(this) { write(all().filter { it.id != id }) }
    private fun write(exams: List<Exam>) {
        check(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs())
        replace(file, JsonArray().apply { exams.forEach { e -> add(JsonObject().apply {
            addProperty("id", e.id); addProperty("at", e.at); addProperty("model", e.model); addProperty("provider", e.provider); addProperty("level", e.level.name); addProperty("ultra", e.ultra); addProperty("all", e.all)
            add("marks", JsonArray().apply { e.marks.forEach { m -> add(JsonObject().apply {
                addProperty("id", m.id); addProperty("ok", m.ok); addProperty("end", m.end.name); addProperty("in", m.used.input); addProperty("out", m.used.output); addProperty("guessed", m.used.guessed)
                m.used.cost?.let { addProperty("cost", it) }; addProperty("part", m.used.part); addProperty("millis", m.millis); addProperty("say", m.say)
            }) } })
        }) } }.toString())
    }
    private companion object { const val KEEP = 30 }
}

/**
 * Gives a model every task, each with a folder of its own, and checks the files it leaves.
 * Only what the model did counts: when the connection, the account or a limit ends a task, the trial stops there
 * and that task is not counted.
 */
internal class Examiner(
    private val tasks: List<Task>, private val dir: File, private val lab: Lab, private val lang: Lang, private val cap: Long,
    private val brain: () -> Brain, private val team: (Sort) -> Brain?, private val count: (Used) -> Unit
) {
    fun run(start: Exam, halt: Halt, show: (Exam) -> Unit): Exam {
        var exam = start.copy(all = tasks.size)
        val spent = AtomicLong()
        val gate = object : Gate {
            override fun allow(call: Part.Call, about: String, halt: Halt) = true
            override fun spend(used: Used) {
                if (used.all == 0L && spent.get() >= cap) throw Trouble(Trouble.Kind.CAP)
                spent.addAndGet(used.all)
                count(used)
            }
        }
        try {
            for (task in tasks) {
                exam = exam.copy(now = task.id, step = "")
                show(exam)
                val (mark, trouble) = one(task, exam, gate, halt) { step -> show(exam.copy(step = step)) }
                if (trouble != null) { exam = exam.copy(trouble = trouble); break }
                exam = exam.copy(marks = exam.marks + mark!!)
            }
        } catch (_: Stopped) { } finally { dir.deleteRecursively() }
        return exam.copy(now = null, step = "")
    }

    private fun one(task: Task, exam: Exam, gate: Gate, halt: Halt, step: (String) -> Unit): Pair<Mark?, Trouble?> {
        val place = File(dir, UUID.randomUUID().toString())
        val shelf = Library(File(place, "files"))
        task.files.forEach { (path, text) -> shelf.save(path, text) }
        val box = Toolbox(shelf, Memories(File(place, "memory")), DEFAULT_PROJECT.id, null, null, lab)
        val one = brain()
        val turn = Agent(one, box, gate, Guide(lang, ""), { null }, team = { sort -> team(sort) ?: one.another() }) { t ->
            (t.blocks.lastOrNull() as? Block.Did)?.let { step(it.title(lang)) }
        }.run(Turn(task.id, task.ask, 0, Mode.AUTO, exam.level, one.name, ultra = exam.ultra), emptyList(), listOf(Part.Text(task.ask)), halt)
        if (turn.end == End.STOPPED) throw Stopped()
        // Too long for the model, refused, or out of steps: that is the model's own doing and counts.
        turn.trouble?.takeIf { it.kind !in setOf(Trouble.Kind.LONG, Trouble.Kind.REFUSED) }?.let { return null to it }
        halt.check()
        val (files, _) = copies(shelf, "")
        // Without the file there is nothing to open.
        if (task.path.isNotEmpty() && task.path !in files) return Mark(task.id, false, turn.end, turn.used, turn.millis, lang.of("${task.path} دروست نەکراوە", "There is no ${task.path}")) to null
        val end = lab.run(Program(task.language, task.code, task.path, files, seconds = 60), halt)
        if (end.code == null && !end.late) return null to Trouble(Trouble.Kind.OTHER, end.trouble.ifEmpty { "check" })
        return Mark(task.id, end.code == 0, turn.end, turn.used, turn.millis, if (end.code == 0) "" else reason(end)) to null
    }

    private fun reason(end: Ended): String = if (end.late) "60 s" else
        (end.out.lineSequence().map { it.trim() }.firstOrNull { Regex("^(Uncaught )?\\w*Error\\b|^The steps failed|^error:").containsMatchIn(it) } ?: end.out.trim().lines().last()).removePrefix("The steps failed: ").take(300)
}
