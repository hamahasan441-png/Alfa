package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/** How Alfa works on a request. */
internal enum class Mode {
    AUTO, CHAT, AGENT, PLAN, META, GOAL;

    fun title(l: Lang) = when (this) {
        AUTO -> l.of("خۆکار", "Auto")
        CHAT -> l.of("چات", "Chat")
        AGENT -> l.of("ئەجێنت", "Agent")
        PLAN -> l.of("پلان", "Plan")
        META -> l.of("میتا", "Meta")
        GOAL -> l.of("ئامانج", "Goal")
    }
    fun say(l: Lang) = when (this) {
        AUTO -> l.of("ئەلفا خۆی بڕیار دەدات کەی وەڵام بداتەوە و کەی کار بکات", "Alfa decides when to answer and when to act")
        CHAT -> l.of("تەنها وەڵام دەداتەوە، دەستی لە فایل نادات", "Only answers, never touches your files")
        AGENT -> l.of("خۆی کارەکە هەنگاو بە هەنگاو تەواو دەکات", "Works step by step until the task is done")
        PLAN -> l.of("فایلەکان دەخوێنێتەوە و پلانێک دەنووسێت، هیچ ناگۆڕێت", "Reads and writes a plan, changes nothing")
        META -> l.of("پلاندانەر، جێبەجێکار و پشکنەر بە نۆرە کار دەکەن", "A planner, a worker and a checker take turns")
        GOAL -> l.of("خول بە خول خۆی بەردەوام دەبێت تا تاقیکردنەوەکان دەیسەلمێنن کە ئامانجەکە هاتووەتە دی", "Keeps going round after round until tests prove that the goal is reached")
    }
}

/** How hard the model is asked to think; each provider gets the nearest level it has. */
internal enum class Level(val effort: String?) {
    AUTO(null), FAST("low"), NORMAL("medium"), DEEP("high"), DEEPER("xhigh"), DEEPEST("max");

    fun title(l: Lang) = when (this) {
        AUTO -> l.of("خۆکار", "Auto")
        FAST -> l.of("خێرا", "Fast")
        NORMAL -> l.of("ئاسایی", "Normal")
        DEEP -> l.of("قووڵ", "Deep")
        DEEPER -> l.of("زۆر قووڵ", "Deeper")
        DEEPEST -> l.of("ئەوپەڕ", "Deepest")
    }
    fun say(l: Lang) = when (this) {
        AUTO -> l.of("ئاستی ئاسایی مۆدێلەکە خۆی", "The model's own default")
        FAST -> l.of("وەڵامی خێرا و هەرزان", "Quick, low-cost answers")
        NORMAL -> l.of("هاوسەنگی خێرایی و وردی", "A balance of speed and care")
        DEEP -> l.of("بۆ کۆد و کاری گران", "For code and harder work")
        DEEPER -> l.of("چەند ڕێگایەک بەراورد دەکات", "Compares more than one approach")
        DEEPEST -> l.of("خاوترین، گرانترین و وردترین", "Slowest, most costly, most careful")
    }
}

/** One thing a model said or was told. Kept in the order it happened and never edited. */
internal sealed interface Part {
    data class Text(val text: String) : Part
    data class Picture(val file: String) : Part
    data class Call(val id: String, val name: String, val args: JsonObject, val broken: Boolean = false) : Part
    data class Result(val id: String, val name: String, val text: String, val error: Boolean) : Part
}

/** raw: the provider's own form of an answer, replayed only to the model that gave it. */
internal data class Note(val mine: Boolean, val parts: List<Part>, val raw: JsonElement? = null, val by: String = "") {
    val text get() = parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
    val calls get() = parts.filterIsInstance<Part.Call>()
}

internal enum class Role {
    PLANNER, WORKER, CHECKER;

    fun title(l: Lang) = when (this) {
        PLANNER -> l.of("پلاندانەر", "Planner")
        WORKER -> l.of("جێبەجێکار", "Worker")
        CHECKER -> l.of("پشکنەر", "Checker")
    }
}

/** What the screen shows of a turn, in order. */
internal sealed interface Block {
    data class Said(val text: String) : Block
    data class Thought(val text: String) : Block
    data class Did(val id: String, val name: String, val about: String, val out: String = "", val state: State = State.RUNNING) : Block
    data class Now(val role: Role) : Block
    /** Pictures a program drew, or how a page looked. */
    data class Shots(val files: List<String>, /** A closer look that helped the model, not something made for the person. */ val quiet: Boolean = false) : Block
    data class Question(val text: String, val choices: List<String>) : Block
    /** A round of a goal. held null: still at work. back: it made things worse, so its changes were taken back. */
    data class Round(val number: Int, val held: Int? = null, val all: Int = 0, val back: Boolean = false) : Block
    data class Team(val id: String, val title: String, val members: List<Member>) : Block
}

/** What a helper is for: finding out, changing files, or judging what others did. */
internal enum class Sort {
    READ, WRITE, CHECK;
    fun title(l: Lang) = when (this) { READ -> l.of("خوێنەر", "Reader"); WRITE -> l.of("نووسەر", "Writer"); CHECK -> l.of("پشکنەر", "Checker") }
}
internal data class Job(val name: String, val sort: Sort, val role: String, val ask: String)
/** state null: waits its turn. good: what a checker found. now: what it is doing at this moment. */
internal data class Member(val job: Job, val state: State? = null, val out: String = "", val good: Boolean? = null, val used: Long = 0, val steps: Int = 0, val now: Block.Did? = null,
    /** Named only when it is not the model of the chat. */
    val model: String = "")

internal enum class State { RUNNING, DONE, FAILED, REFUSED }
internal data class Step(val text: String, val state: State?)

/** before null: the file is new. after null: it was deleted. */
internal data class Change(val path: String, val before: String?, val after: String?, val undone: Boolean = false)
/** input holds everything that was sent; read and written are the parts of it that came from the provider's cache and went into it. */
internal data class Used(
    val input: Long = 0, val output: Long = 0, val guessed: Boolean = false, val read: Long = 0, val written: Long = 0,
    /** Dollars. null: nobody knows the price. part: some of the tokens are not in it. */
    val cost: Double? = null, val part: Boolean = false
) {
    val all get() = input + output
    operator fun plus(o: Used) = Used(
        input + o.input, output + o.output, guessed || o.guessed, read + o.read, written + o.written, if (cost == null && o.cost == null) null else (cost ?: 0.0) + (o.cost ?: 0.0),
        part || o.part || cost == null && all > 0 && o.cost != null || o.cost == null && o.all > 0 && cost != null
    )
}

internal enum class End { RUNNING, DONE, STOPPED, FAILED, ASKED, LIMIT, UNSURE }

internal data class Turn(
    val id: String, val ask: String, val at: Long, val mode: Mode, val level: Level, val model: String,
    /** Names of attached text files, and stored picture files. */
    val files: List<String> = emptyList(), val pictures: List<String> = emptyList(),
    val blocks: List<Block> = emptyList(), val plan: List<Step> = emptyList(), val changes: List<Change> = emptyList(),
    val notes: List<Note> = emptyList(), val end: End = End.RUNNING, val trouble: Trouble? = null,
    val used: Used = Used(), val millis: Long = 0, val sample: Boolean = false,
    /** Many helpers and the deepest thinking, or the saved workflow with this name. */
    val ultra: Boolean = false, val flow: String = "", val skill: String = "", val goal: Goal? = null,
    /** Whether changed programs were run after their last change, and ended well. null: none were changed, or none can run. */
    val tried: Boolean? = null,
    /** What it waits for at this moment. */
    val pause: Pause? = null,
    /** The system closed the app in the middle of it. */
    val cut: Boolean = false,
    /** What was attached, as the model got it, until the turn is through. */
    val given: List<Part> = emptyList(),
    /** Marks of calls that leave the phone and have begun. */
    val sent: List<String> = emptyList(),
    /** PDF, Word and other such files that were attached, by name, as their marks. */
    val papers: Map<String, String> = emptyMap(),
    /** Whether each path matched the intended project state when the local turn finished. */
    val readBack: Map<String, Boolean> = emptyMap()
) {
    val busy get() = end == End.RUNNING
    val shots get() = blocks.flatMap { if (it is Block.Shots) it.files else emptyList() }
    /** Of these, what was made for the person. */
    val made get() = blocks.flatMap { if (it is Block.Shots && !it.quiet) it.files else emptyList() }
    val answer get() = (blocks.lastOrNull { it is Block.Said } as? Block.Said)?.text.orEmpty()
}

/** One conversation. The project is fixed when it begins: each project has its own chats. */
internal data class Talk(
    val id: String, val project: String, val title: String = "", val named: Boolean = false, val pinned: Boolean = false,
    val at: Long = 0, val draft: String = "", val turns: List<Turn> = emptyList(),
    /** The beginning of a long chat, in short. The turns themselves all stay. */
    val digest: Digest? = null
) {
    val head get() = Head(id, project, title, pinned, at, turns.size)
    val busy get() = turns.lastOrNull()?.busy == true
}

internal data class Head(val id: String, val project: String, val title: String, val pinned: Boolean, val at: Long, val turns: Int)

/** A short name from the first request, until the person gives one. */
internal fun titleOf(ask: String): String {
    val line = ask.lineSequence().map { it.trim().trimStart('#', '*', '-', '>', ' ') }.firstOrNull { it.isNotEmpty() }.orEmpty()
    if (line.length <= TITLE) return line
    val cut = line.take(TITLE)
    val end = cut.lastIndexOf(' ').takeIf { it > TITLE / 2 } ?: cut.length
    return cut.take(end).trimEnd(',', '.', '،', ':', ';') + "…"
}
internal const val TITLE = 48

// ---- on disk ----------------------------------------------------------------

private fun JsonObject.text(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
private fun JsonObject.long(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asLong ?: 0
private fun JsonObject.yes(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
private fun JsonObject.list(key: String) = (get(key) as? JsonArray)?.map { it.asJsonObject }.orEmpty()
private fun JsonObject.texts(key: String) = (get(key) as? JsonArray)?.map { it.asString }.orEmpty()
private inline fun <reified T : Enum<T>> JsonObject.one(key: String, other: T): T = enumValues<T>().find { it.name == text(key) } ?: other

private fun json(vararg items: Pair<String, Any?>) = JsonObject().apply {
    for ((key, value) in items) when (value) {
        null, false, "" -> Unit // what is missing reads back as empty
        is String -> addProperty(key, value)
        is Number -> addProperty(key, value)
        is Boolean -> addProperty(key, value)
        is Enum<*> -> addProperty(key, value.name)
        is JsonElement -> add(key, value)
        is List<*> -> if (value.isNotEmpty()) add(key, JsonArray().apply { value.forEach { if (it is String) add(it) else add(it as JsonElement) } })
        else -> error("cannot store $key")
    }
}

private fun Part.encode() = when (this) {
    is Part.Text -> json("text" to text)
    is Part.Picture -> json("picture" to file)
    is Part.Call -> json("call" to name, "id" to id, "args" to args, "broken" to broken)
    is Part.Result -> json("result" to name, "id" to id, "out" to text, "error" to error)
}
private fun part(o: JsonObject): Part = when {
    o.has("call") -> Part.Call(o.text("id"), o.text("call"), o.getAsJsonObject("args") ?: JsonObject(), o.yes("broken"))
    o.has("result") -> Part.Result(o.text("id"), o.text("result"), o.text("out"), o.yes("error"))
    o.has("picture") -> Part.Picture(o.text("picture"))
    else -> Part.Text(o.text("text"))
}
private fun Block.encode() = when (this) {
    is Block.Said -> json("said" to text)
    is Block.Thought -> json("thought" to text)
    is Block.Did -> json("did" to name, "id" to id, "about" to about, "out" to out, "state" to state)
    is Block.Now -> json("now" to role)
    is Block.Shots -> json("shots" to files, "quiet" to quiet)
    is Block.Question -> json("question" to text, "choices" to choices)
    is Block.Round -> json("round" to number, "all" to all, "back" to back).also { o -> held?.let { o.addProperty("held", it) } }
    is Block.Team -> json("team" to title.ifEmpty { " " }, "id" to id, "members" to members.map { m -> m.job.encode().apply { m.state?.let { addProperty("state", it.name) }; addProperty("out", m.out); m.good?.let { addProperty("good", it) }; addProperty("used", m.used); addProperty("steps", m.steps); if (m.model.isNotEmpty()) addProperty("model", m.model) } })
}
internal fun Job.encode() = json("name" to name, "sort" to sort, "role" to role, "ask" to ask)
internal fun job(o: JsonObject) = Job(o.text("name"), o.one("sort", Sort.READ), o.text("role"), o.text("ask"))
private fun block(o: JsonObject): Block = when {
    o.has("did") -> Block.Did(o.text("id"), o.text("did"), o.text("about"), o.text("out"), o.one("state", State.FAILED))
    o.has("shots") -> Block.Shots(o.texts("shots"), o.yes("quiet"))
    o.has("thought") -> Block.Thought(o.text("thought"))
    o.has("now") -> Block.Now(o.one("now", Role.WORKER))
    o.has("team") -> Block.Team(o.text("id"), o.text("team").trim(), o.list("members").map { m ->
        // What was running or waiting when the app closed did not finish.
        Member(job(m), State.entries.find { it.name == m.text("state") }.let { if (it == State.RUNNING || it == null) State.FAILED else it }, m.text("out"), m.get("good")?.asBoolean, m.long("used"), m.long("steps").toInt(), model = m.text("model"))
    })
    o.has("round") -> Block.Round(o.long("round").toInt(), o.get("held")?.asInt, o.long("all").toInt(), o.yes("back"))
    o.has("question") -> Block.Question(o.text("question"), o.texts("choices"))
    else -> Block.Said(o.text("said"))
}

private fun Goal.encode() = json(
    "text" to text, "rounds" to rounds, "stage" to stage, "log" to log, "revised" to revised, "confirmed" to confirmed,
    "proofs" to proofs.map { p -> json("text" to p.text, "language" to p.language, "path" to p.path, "code" to p.code, "out" to p.out).also { o -> p.ok?.let { o.addProperty("ok", it) } } }
)
private fun goal(o: JsonObject) = Goal(
    o.text("text"), o.list("proofs").map { p -> Proof(p.text("text"), Language.entries.find { it.name == p.text("language") }, p.text("path"), p.text("code"), p.get("ok")?.asBoolean, p.text("out")) },
    o.long("rounds").toInt(), o.one("stage", Stage.PLAN), o.texts("log"), o.yes("revised"), o.yes("confirmed")
)

private fun Turn.encode() = json(
    "id" to id, "ask" to ask, "at" to at, "mode" to mode, "level" to level, "model" to model, "files" to files, "pictures" to pictures,
    "blocks" to blocks.map { it.encode() }, "plan" to plan.map { json("text" to it.text, "state" to it.state) },
    // A file may be empty before or after, which is not the same as absent.
    "changes" to changes.map { c -> json("path" to c.path, "undone" to c.undone).also { o -> c.before?.let { o.addProperty("before", it) }; c.after?.let { o.addProperty("after", it) } } },
    "notes" to notes.map { n -> json("mine" to n.mine, "parts" to n.parts.map { it.encode() }, "raw" to n.raw, "by" to n.by) },
    "end" to end, "trouble" to trouble?.let { json("kind" to it.kind, "say" to it.say) },
    "in" to used.input, "out" to used.output, "guessed" to used.guessed, "read" to used.read, "written" to used.written, "cost" to used.cost, "part" to used.part, "millis" to millis, "sample" to sample,
    "ultra" to ultra, "flow" to flow, "skill" to skill, "goal" to goal?.encode(), "tried" to tried?.let { if (it) "yes" else "no" },
    "readBack" to readBack.map { (path, ok) -> json("path" to path, "ok" to ok) },
    "cut" to cut, "given" to given.map { it.encode() }, "sent" to sent, "papers" to json(*papers.toList().toTypedArray())
)
private fun turn(o: JsonObject): Turn {
    val end = o.one("end", End.STOPPED)
    // A turn that was running when the system closed the app did not finish.
    val stopped = end == End.RUNNING
    return Turn(
        o.text("id"), o.text("ask"), o.long("at"), o.one("mode", Mode.AUTO), o.one("level", Level.AUTO), o.text("model"),
        o.texts("files"), o.texts("pictures"),
        o.list("blocks").map(::block).map { if (it is Block.Did && it.state == State.RUNNING) it.copy(state = State.FAILED) else it },
        o.list("plan").map { s -> Step(s.text("text"), State.entries.find { it.name == s.text("state") }) },
        o.list("changes").map { c -> Change(c.text("path"), c.get("before")?.asString, c.get("after")?.asString, c.yes("undone")) },
        o.list("notes").map { n -> Note(n.yes("mine"), n.list("parts").map(::part), n.get("raw"), n.text("by")) },
        if (stopped) End.STOPPED else end,
        (o.get("trouble") as? JsonObject)?.let { Trouble(it.one("kind", Trouble.Kind.OTHER), it.text("say")) },
        Used(o.long("in"), o.long("out"), o.yes("guessed"), o.long("read"), o.long("written"), (o.get("cost") as? JsonPrimitive)?.asDouble, o.yes("part")), o.long("millis"), o.yes("sample"), o.yes("ultra"), o.text("flow"), o.text("skill"),
        // When the app was closed in the middle of a round, nobody has tried the files as they are now.
        (o.get("goal") as? JsonObject)?.let(::goal)?.let { if (stopped) it.stale() else it }, o.text("tried").let { if (it.isEmpty()) null else it == "yes" },
        readBack = if (stopped) emptyMap() else o.list("readBack").associate { it.text("path") to it.yes("ok") },
        cut = stopped || o.yes("cut"), given = o.list("given").map(::part), sent = o.texts("sent"), papers = (o.get("papers") as? JsonObject)?.entrySet()?.associate { it.key to it.value.asString }.orEmpty()
    )
}

internal fun Talk.encode(): String = json(
    "title" to title, "named" to named, "pinned" to pinned, "at" to at, "project" to project, "count" to turns.size,
    "draft" to draft, "digest" to digest?.let { json("text" to it.text, "upto" to it.upto) }, "turns" to turns.map { it.encode() }
).toString()

internal fun decodeTalk(id: String, text: String): Talk {
    val o = JsonParser.parseString(text).asJsonObject
    return Talk(id, o.text("project"), o.text("title"), o.yes("named"), o.yes("pinned"), o.long("at"), o.text("draft"), o.list("turns").map(::turn), (o.get("digest") as? JsonObject)?.let { Digest(it.text("text"), it.text("upto")) })
}
