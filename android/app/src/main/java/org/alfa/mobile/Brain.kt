package org.alfa.mobile

import java.util.concurrent.CopyOnWriteArrayList

/** Something that answers: an imported phone model, a connected provider, or the built-in sample. Alfa ships no model. */
internal interface Brain {
    val name: String
    /** Shortens long chats by itself, so no summary is asked of it. */
    val brief: Boolean get() = false
    /** Blocks until the answer is complete. Throws Trouble, or Stopped once halt is set. */
    fun answer(request: Request, halt: Halt, hear: (Heard) -> Unit): Answer
    /** For a helper that asks at the same time. */
    fun another(): Brain = this
}

internal class Request(val system: String, val notes: List<Note>, val tools: List<Tool>, val level: Level, val start: Int = notes.lastIndex, val picture: (String) -> ByteArray? = { null })

/** A piece of an answer while it arrives. */
internal sealed interface Heard {
    data class Word(val text: String) : Heard
    data class Thinking(val text: String) : Heard
    /** A tool call has begun; its arguments may take a while. */
    data class Calling(val name: String) : Heard
}

internal enum class Why { DONE, TOOLS, CUT, REFUSED }
internal class Answer(val note: Note, val why: Why, val used: Used)

internal class Stopped : Exception()

/** A failure in words a person can act on. say holds the provider's own short message, never a key. */
internal class Trouble(val kind: Kind, val say: String = "") : Exception(kind.name) {
    enum class Kind { OFFLINE, KEY, MONEY, BUSY, MODEL, LONG, REFUSED, SLOW, SERVER, LIMIT, GITHUB, GITHUB_KEY, CAP, TIME, LOCAL, LOCAL_LIMIT, LOCAL_IMAGE, OTHER }

    fun title(l: Lang) = when (kind) {
        Kind.OFFLINE -> l.of("پەیوەندی ئینتەرنێت نییە. هێڵەکەت بپشکنە و دووبارە هەوڵ بدەوە.", "No connection. Check your internet and try again.")
        Kind.KEY -> l.of("پرۆڤایدەرەکە کلیلەکەی قبوڵ نەکرد. لە سێتینگ بیگۆڕە.", "The provider did not accept the key. Change it in settings.")
        Kind.MONEY -> l.of("کرێدیتی هەژمارەکەت لای پرۆڤایدەر بەس نییە.", "Your account with the provider is out of credit.")
        Kind.BUSY -> l.of("پرۆڤایدەر ئێستا سەرقاڵە یان سنوورت پڕ بووە. کەمێک دواتر هەوڵ بدەوە.", "The provider is busy or you reached its rate limit. Try again shortly.")
        Kind.MODEL -> l.of("ئەم مۆدێلە نەدۆزرایەوە. مۆدێلێکی تر هەڵبژێرە.", "This model was not found. Choose another one.")
        Kind.LONG -> l.of("گفتوگۆکە بۆ ئەم مۆدێلە زۆر درێژە. چاتێکی نوێ بکەرەوە.", "The conversation is too long for this model. Start a new chat.")
        Kind.REFUSED -> l.of("مۆدێلەکە ئامادە نەبوو وەڵامی ئەمە بداتەوە.", "The model declined to answer this.")
        Kind.SLOW -> l.of("وەڵام نەهات و پەیوەندییەکە پچڕا. دووبارە هەوڵ بدەوە.", "No answer arrived and the connection closed. Try again.")
        Kind.SERVER -> l.of("لای پرۆڤایدەر هەڵەیەک ڕوویدا. دووبارە هەوڵ بدەوە.", "Something went wrong at the provider. Try again.")
        Kind.LIMIT -> l.of("سنووری مانگانەت پڕ بووە. لە سێتینگ دەتوانیت بیگۆڕیت.", "You reached your monthly limit. You can change it in settings.")
        Kind.GITHUB -> l.of("GitHub ئەم داواکارییەی جێبەجێ نەکرد.", "GitHub did not carry out this request.")
        Kind.GITHUB_KEY -> l.of("پەیوەندی GitHub کار ناکات. لە سێتینگ دووبارە بیبەستەوە.", "The GitHub connection does not work. Connect it again in settings.")
        Kind.CAP -> l.of("سنووری تۆکنی ئەم داواکارییە پڕ بوو، بۆیە ئەلفا وەستا.", "This request reached its token limit, so Alfa stopped.")
        Kind.TIME -> l.of("کاتی ئەم ئامانجە تەواو بوو، بۆیە ئەلفا وەستا.", "The time for this goal is up, so Alfa stopped.")
        Kind.LOCAL -> l.of("مۆدێلی ناوخۆیی نەیتوانی بەردەوام بێت. ڕێکخستنەکانی زیرەکی ناوخۆیی بپشکنە.", "The local model could not continue. Check On-device AI.")
        Kind.LOCAL_LIMIT -> l.of("سنووری کارکردنی ئەم نۆرەیەی مۆدێلی ناوخۆیی پڕ بوو.", "This turn reached its on-device inference limit.")
        Kind.LOCAL_IMAGE -> l.of("مۆدێلی ناوخۆیی تەنها دەق وەردەگرێت.", "The local model accepts text only. Remove the picture.")
        Kind.OTHER -> l.of("داواکارییەکە سەرکەوتوو نەبوو.", "The request did not succeed.")
    }
    /** A limit that the person set for one request. Going on is their choice. */
    val spent get() = kind == Kind.CAP || kind == Kind.TIME || kind == Kind.LOCAL_LIMIT
    val again get() = kind in setOf(Kind.BUSY, Kind.SLOW, Kind.SERVER, Kind.OFFLINE)
}

/** One stop button for everything a turn has open. */
internal class Halt {
    @Volatile var stopped = false
        private set
    private val closers = CopyOnWriteArrayList<() -> Unit>()

    fun stop() { stopped = true; closers.forEach { runCatching(it) } }
    fun check() { if (stopped) throw Stopped() }
    fun <T> closing(close: () -> Unit, work: () -> T): T {
        closers += close
        try { check(); return work() } finally { closers -= close }
    }
    /** Waits, but not past a stop. */
    fun sleep(millis: Long) {
        val until = System.nanoTime() + millis * 1_000_000
        while (System.nanoTime() < until) { check(); Thread.sleep(minOf(100, millis)) }
    }
}
