package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.concurrent.CopyOnWriteArraySet

/** A part of a picture in hundredths of its width and height, from its upper left corner. */
internal data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val whole get() = left <= 0f && top <= 0f && right >= 100f && bottom >= 100f
    override fun toString() = listOf(left, top, right, bottom).joinToString(", ") { "${it.toInt()}" }

    companion object {
        /** The part that o names, in order and inside the picture. A side that is missing is the edge. */
        fun of(o: JsonObject): Area {
            fun side(key: String, other: Float) = (o.number(key) ?: other).coerceIn(0f, 100f)
            val x = listOf(side("left", 0f), side("right", 100f)).sorted()
            val y = listOf(side("top", 0f), side("bottom", 100f)).sorted()
            if (x[1] - x[0] < 0.5f || y[1] - y[0] < 0.5f) throw Refuse("That part is empty. left, top, right and bottom are percent of the picture, from its upper left corner. Nothing was done.")
            return Area(x[0], y[0], x[1], y[1])
        }
    }
}

internal fun JsonObject.number(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asFloat }.getOrNull() }?.takeIf { it.isFinite() }
internal fun JsonObject.word(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().trim()
internal fun JsonObject.flag(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() } ?: false

/** How a model and the person's pictures meet: the name that stands before each picture in the conversation. */
internal val String.label get() = take(8)
internal const val STORED = 3072
internal const val SEEN = 1568

internal fun isPng(b: ByteArray) = b.size > 8 && b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte()

/** What the phone itself can do with a picture. Nothing leaves it, and the picture that was given stays as it was. */
internal interface Studio {
    fun size(picture: ByteArray): Pair<Int, Int>
    /** As a provider gets it: no larger than it can use. */
    fun view(picture: ByteArray): ByteArray
    /** A part, enlarged from the full size that is kept. clear: even light and sharper, for faint writing. */
    fun closer(picture: ByteArray, part: Area, turn: Int, clear: Boolean): ByteArray
    fun edit(picture: ByteArray, steps: List<JsonObject>, other: (String) -> ByteArray): ByteArray
    fun join(pictures: List<ByteArray>, layout: String, gap: Float, color: String, words: List<String>): ByteArray
    /** old with only this part taken from new. null: the two do not have the same shape, so the parts would not meet. */
    fun only(old: ByteArray, new: ByteArray, part: Area): ByteArray?
    /** Anything a provider may send, as a picture that the app keeps. */
    fun take(picture: ByteArray): ByteArray
}

/** The pictures of one chat. Helpers share it with the one who leads them. */
internal class Gallery(names: Collection<String>, val studio: Studio, private val read: (String) -> ByteArray?, private val save: (ByteArray) -> String, val painter: Painter? = null) {
    private val names = CopyOnWriteArraySet(names)
    val any get() = names.isNotEmpty()
    /** Waiting for the person, by the call that asked. */
    val quotes = java.util.concurrent.ConcurrentHashMap<String, Quote>()
    fun bytes(label: String): ByteArray? = runCatching { find(label) }.getOrNull()
    fun keep(picture: ByteArray) = save(picture).also { names += it }
    fun find(label: String): ByteArray {
        val want = label.trim().trim('[', ']', '"').lowercase().removePrefix("picture ").removeSuffix(".jpg").removeSuffix(".png").take(36)
        val name = if (want.length < 4) null else names.filter { it.startsWith(want) }.singleOrNull()
        return name?.let(read) ?: throw Refuse("There is no picture named $label in this chat. " + if (any) "There are: ${names.toList().takeLast(30).joinToString { it.label }}." else "The person has not sent any.")
    }

    fun look(o: JsonObject): Outcome {
        val picture = find(o.word("picture"))
        val (w, h) = studio.size(picture)
        val part = Area.of(o)
        val turn = (o.number("turn") ?: 0f).toInt()
        val shown = studio.closer(picture, part, turn, o.flag("clear"))
        val (sw, sh) = studio.size(shown)
        val wide = maxOf(1f, (part.right - part.left) / 100 * w)
        val by = (if (turn.mod(180) == 90) sh else sw) / wide
        return Outcome("Picture ${o.word("picture")} is $w x $h. " + (if (part.whole) "All of it follows" else "Its part $part follows") + (if (by > 1.05f) ", enlarged ${"%.1f".format(java.util.Locale.ROOT, by)} times beyond its own size, so no more detail is in it" else if (by < 0.95f) ", reduced to ${(by * 100).toInt()}%; a smaller part shows more" else ", at its full size") + ".", short = "$part", pictures = listOf(shown), quiet = true)
    }

    fun edit(o: JsonObject): Outcome {
        val steps = (o.get("steps") as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        if (steps.isEmpty()) throw Refuse("steps is empty. Nothing was done.")
        if (steps.size > 40) throw Refuse("At most 40 steps at once. Nothing was done.")
        val made = studio.edit(find(o.word("picture")), steps, ::find)
        val (w, h) = studio.size(made)
        return Outcome("Made a new picture, $w x $h. It follows, and the person sees it too. The one before it is unchanged. Look whether it is what was asked for.", pictures = listOf(made))
    }

    fun join(o: JsonObject): Outcome {
        fun list(key: String) = (o.get(key) as? JsonArray)?.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asString }.orEmpty()
        val all = list("pictures")
        if (all.size !in 2..12) throw Refuse("Give 2 to 12 pictures. Nothing was done.")
        val made = studio.join(all.map(::find), o.word("layout").ifEmpty { "row" }, o.number("gap") ?: 2f, o.word("color"), list("words"))
        val (w, h) = studio.size(made)
        return Outcome("Joined ${all.size} pictures into one, $w x $h. It follows, and the person sees it too.", pictures = listOf(made))
    }

    /** What the person is asked before a provider makes a picture, with what it will cost. */
    fun quote(o: JsonObject, halt: Halt): Quote {
        val p = painter ?: throw Refuse("No provider that makes pictures is connected.")
        val prompt = o.word("prompt")
        if (prompt.isEmpty()) throw Refuse("prompt is empty. Nothing was done.")
        val from = (o.get("pictures") as? JsonArray)?.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asString }.orEmpty().distinct()
        if (from.size > 8) throw Refuse("At most 8 pictures can be given. Nothing was done.")
        val part = (o.get("only") as? JsonObject)?.let(Area::of)?.takeIf { !it.whole }
        if (part != null && from.size != 1) throw Refuse("only needs exactly one picture, the one to change. Nothing was done.")
        val given = from.map { studio.view(find(it)) }
        val wish = Wish(prompt.take(8000), o.word("shape"), o.flag("clear"), given, part, given.firstOrNull()?.let(studio::size))
        return Quote(p.title, p.host, p.model, wish, p.bids(wish, halt), from)
    }

    fun paint(q: Quote, halt: Halt): Outcome {
        val made = painter!!.paint(q.wish, q.fine, halt)
        var say = ""
        val pictures = made.pictures.map { bytes ->
            val new = studio.take(bytes)
            val part = q.wish.only ?: return@map new
            // The picture at its full size, with nothing outside the part touched, whatever the provider did there.
            studio.only(find(q.from.single()), new, part) ?: new.also { say = " The provider gave another shape back, so the rest could not be kept exactly as it was: compare the whole picture." }
        }
        val (w, h) = studio.size(pictures.first())
        return Outcome("Made by ${q.model}: a new picture, $w x $h. It follows, and the person sees it too.$say" + (if (made.say.isBlank()) "" else "\nThe model added: ${made.say.take(500)}") + "\nLook closely whether it is what was asked for, above all any writing in it. Another try costs again and needs their yes again.", pictures = pictures, used = made.used)
    }
}
