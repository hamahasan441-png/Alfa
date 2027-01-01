package org.alfa.mobile

import androidx.compose.runtime.saveable.Saver

/**
 * The chat before a model is connected. Nothing here runs a model or reads a
 * file: every reply is a sample and the screen says so on each one. The rules
 * for mode, runtime and order of work are the ones the real chat will follow.
 */
internal enum class Mode(val title: String, val say: String) {
    AUTO("خۆکار", "ئەلفا خۆی مۆدی گونجاو هەڵدەبژێرێت"),
    CHAT("چات", "تەنها وەڵام دەداتەوە، هیچ فایلێک ناگۆڕێت"),
    AGENT("ئەجێنت", "خۆی کارەکە جێبەجێ دەکات و دەیپشکنێت"),
    PLAN("پلان", "سەرەتا پلانەکە پیشان دەدات، پاشان چاوەڕێت دەکات"),
    META("میتا", "پلاندانەر، جێبەجێکار و پشکنەر بە نۆرە کار دەکەن")
}

internal enum class Level(val title: String, val say: String, val millis: Int) {
    FAST("خێرا", "وەڵامی ڕاستەوخۆ", 2600),
    NORMAL("ئاسایی", "هاوسەنگی نێوان خێرایی و وردی", 3800),
    DEEP("قووڵ", "زیاتر بیر دەکاتەوە پێش وەڵام", 5200),
    DEEPER("زۆر قووڵ", "چەند چارەسەرێک بەراورد دەکات", 6600),
    DEEPEST("ئەوپەڕ", "خاوترین و وردترین ئاست", 8200)
}

/** cells: how much of the 32-cell memory strip (16 GB) it fills. */
internal enum class Runtime(val title: String, val say: String, val cells: Int) {
    TALK("زمان", "llama.cpp، بۆ گفتوگۆ و کۆد", 9),
    IMAGE("وێنە", "stable-diffusion.cpp، بۆ دروستکردنی وێنە", 10),
    VOICE("دەنگ", "whisper.cpp، بۆ گۆڕینی قسە بە دەق", 3)
}

internal enum class Kind { TALK, CODE, IMAGE, VOICE }
internal enum class End { DONE, STOPPED }

internal class Idea(val title: String, val ask: String, val kind: Kind, val reply: String)

internal val IDEAS = listOf(
    Idea("وێنەی ئێوارەی چیاکان", "وێنەیەکی ئێوارەی چیاکانم بۆ دروست بکە", Kind.IMAGE, "وێنەکە ئامادەیە. دەتەوێت ڕەنگەکانی گەرمتر بکەم؟"),
    Idea("هەڵەی کۆکردنەوە", "هەڵەی ناو کۆدی کۆکردنەوە چاک بکە", Kind.CODE, "هەڵەکە نیشانەی کەمکردنەوە بوو. گۆڕیم بۆ کۆکردنەوە و تێستەکە سەرکەوتوو بوو."),
    Idea("دەنگ بۆ دەق", "ئەم تۆمارە دەنگییە بکە بە دەق", Kind.VOICE, "«سبەی کاتژمێر نۆ کۆبوونەوەمان هەیە.» دەتەوێت بیخەمە ڕۆژژمێرەکەت؟"),
    Idea("ئەمڕۆ چی بکەم؟", "یارمەتیم بدە ڕۆژەکەم ڕێکبخەم", Kind.TALK, "با لە گرنگترین کارەوە دەست پێ بکەین. سێ کاری ئەمڕۆت بنووسە، من بەپێی کات ڕیزیان دەکەم.")
)
private const val PLAN = "١. فایلەکە بخوێنمەوە.\n٢. گۆڕانکارییەکە بکەم.\n٣. ئەنجامەکە بپشکنم.\nهێشتا هیچم نەگۆڕیوە."

internal const val ASK_LIMIT = 2000
internal const val LOAD_MS = 1100
internal const val IDLE_MS = 2600
internal const val SYSTEM_CELLS = 8
private const val KEEP = 40

internal data class Turn(
    val ask: String, val kind: Kind, val mode: Mode, val runtime: Runtime, val level: Level,
    /** What was in memory when it began: a different runtime has to leave first. */
    val before: Runtime?, val end: End? = null, val reached: Float = 0f
) {
    val plan get() = mode == Mode.PLAN
    /** A chosen runtime may not be able to do what was asked. */
    val fits get() = plan || runtime == runtimeFor(kind)
    val sample get() = if (plan || !fits) null else IDEAS.find { it.ask == ask }
    val wait get() = if (before == runtime) 0 else if (before == null) LOAD_MS else 2 * LOAD_MS
    val length get() = if (mode == Mode.META) level.millis * 3 / 2 else level.millis
    val reply: String get() = when {
        plan -> PLAN
        !fits -> "ڕەنتایمی «${runtime.title}» بۆ ئەم داواکارییە ناگونجێت. ڕەنتایم بکە بە «خۆکار» یان «${runtimeFor(kind).title}»."
        // Never pretend to have understood a request no model has read.
        else -> sample?.reply ?: "هێشتا هیچ مۆدێلێک نەبەستراوە، بۆیە ناتوانم وەڵامی ڕاستەقینەی ئەمە بدەمەوە. کاتێک مۆدێل هەبێت، ئەلفا ئەم داواکارییە بە مۆدی «${mode.title}» و ڕەنتایمی «${runtime.title}» جێبەجێ دەکات."
    }
}

internal fun kindOf(text: String): Kind = when {
    Regex("وێنە|ڕەسم|لۆگۆ").containsMatchIn(text) -> Kind.IMAGE
    Regex("دەنگ|تۆمار").containsMatchIn(text) -> Kind.VOICE
    Regex("کۆد|هەڵە|وێبسایت|تێست|فایل").containsMatchIn(text) -> Kind.CODE
    else -> Kind.TALK
}

internal fun runtimeFor(kind: Kind) = when (kind) {
    Kind.IMAGE -> Runtime.IMAGE
    Kind.VOICE -> Runtime.VOICE
    Kind.TALK, Kind.CODE -> Runtime.TALK
}

internal data class Chat(
    val turns: List<Turn> = emptyList(), val elapsed: Int = 0, val loaded: Runtime? = null, val idle: Int = 0
) {
    private val last get() = turns.lastOrNull()
    val busy get() = last != null && last?.end == null
    /** Something on the screen still moves. */
    val active get() = busy || loaded != null

    fun send(text: String, mode: Mode, level: Level, route: Runtime? = null): Chat {
        val ask = text.trim().take(ASK_LIMIT)
        if (ask.isEmpty() || busy) return this
        val kind = kindOf(ask)
        val chosen = if (mode != Mode.AUTO) mode else if (kind == Kind.TALK) Mode.CHAT else Mode.AGENT
        val runtime = route ?: if (chosen == Mode.PLAN) Runtime.TALK else runtimeFor(kind)
        return copy(turns = (turns + Turn(ask, kind, chosen, runtime, level, loaded)).takeLast(KEEP), elapsed = 0, idle = 0)
    }

    fun tick(millis: Int): Chat {
        val turn = last ?: return this
        if (!busy) {
            if (loaded == null) return this
            return if (idle + millis > IDLE_MS) copy(loaded = null, idle = 0) else copy(idle = idle + millis)
        }
        val t = elapsed + millis
        val now = if (t >= turn.wait) turn.runtime else if (turn.before != null && t < LOAD_MS) turn.before else null
        return if (t < turn.wait + turn.length) copy(elapsed = t, loaded = now)
        else copy(turns = turns.dropLast(1) + turn.copy(end = End.DONE, reached = 1f), elapsed = t, loaded = now, idle = 0)
    }

    fun stop(): Chat = if (!busy) this else
        copy(turns = turns.dropLast(1) + last!!.copy(end = End.STOPPED, reached = progress(turns.lastIndex)), idle = 0)

    /** 0..1 through a reply; 0 while its runtime is being made ready. */
    fun progress(index: Int): Float {
        val turn = turns[index]
        return if (turn.end != null) turn.reached else ((elapsed - turn.wait).toFloat() / turn.length).coerceIn(0f, 1f)
    }

    fun status(index: Int): String {
        val turn = turns[index]
        val p = progress(index)
        return when {
            turn.end == End.STOPPED -> "وەستێنرا"
            turn.end == End.DONE -> "تەواو"
            p == 0f -> "ڕەنتایمی ${turn.runtime.title} ئامادە دەکرێت"
            p < 0.25f -> "بیر دەکاتەوە"
            else -> "کار دەکات"
        }
    }

    /** The text that has been written so far. */
    fun written(index: Int): String {
        val turn = turns[index]
        val drawing = turn.sample != null && turn.kind != Kind.TALK
        val from = if (drawing) 0.72f else 0.25f
        val part = ((progress(index) - from) / (if (drawing) 0.26f else 0.7f)).coerceIn(0f, 1f)
        return turn.reply.take(kotlin.math.ceil(turn.reply.length * part).toInt())
    }

    fun memory(): Memory {
        val turn = last
        if (turn != null && busy && elapsed < turn.wait) {
            val before = turn.before
            if (before != null && elapsed < LOAD_MS)
                return Memory("${before.title} لە بیرگە دەردەچێت", (before.cells * (1 - elapsed.toFloat() / LOAD_MS)).toInt())
            val part = (elapsed - (turn.wait - LOAD_MS)).toFloat() / LOAD_MS
            return Memory("${turn.runtime.title} باردەکرێت", (turn.runtime.cells * part).toInt())
        }
        val on = (if (busy) turn?.runtime else loaded) ?: return Memory("هیچ ڕەنتایمێک کار ناکات", 0)
        return Memory(if (busy) "${on.title} کار دەکات" else "${on.title} ئامادەیە", on.cells)
    }
}

internal class Memory(val text: String, val cells: Int)

internal enum class Look(val title: String) { SYSTEM("وەک مۆبایل"), LIGHT("ڕووناک"), DARK("تاریک") }

/** The choices that really work already; kept on the phone between launches. */
internal data class Choices(
    val mode: Mode = Mode.AUTO, val level: Level = Level.NORMAL, val route: Runtime? = null, val look: Look = Look.SYSTEM
) {
    fun write(put: (String, String) -> Unit) {
        put("mode", mode.name); put("level", level.name); put("route", route?.name.orEmpty()); put("look", look.name)
    }
    companion object {
        /** An unknown value, from an older or newer version, falls back to the default. */
        fun read(get: (String) -> String?): Choices {
            val d = Choices()
            return Choices(
                Mode.entries.find { it.name == get("mode") } ?: d.mode, Level.entries.find { it.name == get("level") } ?: d.level,
                Runtime.entries.find { it.name == get("route") }, Look.entries.find { it.name == get("look") } ?: d.look
            )
        }
    }
}

private const val FIELDS = 8
internal fun Chat.encode(): ArrayList<String> = arrayListOf("$elapsed", loaded?.name.orEmpty(), "$idle").apply {
    for (t in turns) addAll(listOf(t.ask, t.kind.name, t.mode.name, t.runtime.name, t.level.name, t.before?.name.orEmpty(), t.end?.name.orEmpty(), "${t.reached}"))
}
internal fun decodeChat(s: List<String>): Chat? = runCatching {
    fun runtime(v: String) = if (v.isEmpty()) null else Runtime.valueOf(v)
    Chat(s.drop(3).chunked(FIELDS).map {
        Turn(it[0], Kind.valueOf(it[1]), Mode.valueOf(it[2]), Runtime.valueOf(it[3]), Level.valueOf(it[4]), runtime(it[5]), if (it[6].isEmpty()) null else End.valueOf(it[6]), it[7].toFloat())
    }, s[0].toInt(), runtime(s[1]), s[2].toInt())
}.getOrNull()
internal val ChatSaver = Saver<Chat, ArrayList<String>>(save = { it.encode() }, restore = { decodeChat(it) })
