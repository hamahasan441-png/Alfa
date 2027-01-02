package org.alfa.mobile

import java.text.Normalizer
import java.util.UUID

/**
 * One condition of a goal. The app itself runs the program after every round, and it holds only
 * when the program ends without an error. language null: nothing can run for it, so checkers judge it by reading.
 */
internal data class Proof(
    val text: String, val language: Language? = null, val path: String = "", val code: String = "",
    /** null: not tried since the files last changed. */
    val ok: Boolean? = null, val out: String = ""
)

/** What a goal is doing at this moment. */
internal enum class Stage {
    PLAN, WORK, PROVE, CHECK, REPORT;
    fun title(l: Lang) = when (this) {
        PLAN -> l.of("پلان دادەنێت و مەرجەکان دیاری دەکات", "Planning and setting the conditions")
        WORK -> l.of("کار دەکات", "Working")
        PROVE -> l.of("مەرجەکان تاقی دەکاتەوە", "Trying out the conditions")
        CHECK -> l.of("پشکنەران سەیری دەکەن", "Checkers are looking at it")
        REPORT -> l.of("ڕاپۆرت دەنووسێت", "Writing the report")
    }
}

/** What the person wants reached, how that is proven, and what was done for it so far. */
internal data class Goal(
    val text: String, val proofs: List<Proof> = emptyList(), val rounds: Int = 0, val stage: Stage = Stage.PLAN,
    /** What each round did, in the words of the one who led it. */
    val log: List<String> = emptyList(),
    /** The conditions were put right on the way. The person is told. */
    val revised: Boolean = false,
    /** Checkers found nothing wrong after all conditions held. */
    val confirmed: Boolean = false
) {
    val held get() = proofs.count { it.ok == true }
    val programs get() = proofs.filter { it.language != null }
    /** Every condition that a program can show does hold. */
    val shown get() = programs.all { it.ok == true }
    /** The files have changed, so nothing that was seen earlier still counts. */
    fun stale() = copy(proofs = proofs.map { it.copy(ok = null) }, confirmed = false)
}

/** Which changed programs nobody has tried out since. Helpers of one turn share it. */
internal class Trials {
    private val open = HashMap<String, Int>()
    private var clock = 0
    fun now() = synchronized(this) { clock }
    fun changed(c: Change) = synchronized(this) { if (Language.file(c.path) != null) if (c.after == null) open -= c.path else open[c.path] = ++clock }
    /** A program that began at from ended well. What changed while it ran is still open. */
    fun ran(from: Int, path: String, code: String) = synchronized(this) {
        val target = path.removePrefix("./").trimStart('/')
        open.entries.removeAll { (name, version) ->
            version <= from && if (target.isNotBlank()) target == name else {
                // Be conservative for snippets. A generic test command cannot prove coverage.
                val module = Regex.escape(name.removeSuffix(".py").replace('/', '.'))
                name.endsWith(".py") && Regex("""(?m)^[ \t]*(?:from[ \t]+$module[ \t]+import\b|import[ \t]+$module(?=[ \t,;#]|$))""").containsMatchIn(code)
            }
        }
        Unit
    }
    val untried get() = synchronized(this) { open.keys.sorted() }
}

/** A chat's files as one helper changes them. Nobody else sees it, and nothing reaches the chat until it is taken over. */
internal class Aside(private val shelf: Shelf) : Shelf {
    override val lock = Any()
    override val strict get() = shelf.strict
    private val first = shelf.entries().associateBy { key(it.path) }
    /** text null: deleted here. */
    private class Mine(val entry: Entry, val text: String?)
    private val mine = LinkedHashMap<String, Mine>()
    private fun key(path: String) = Normalizer.normalize(path.removePrefix("./").trimStart('/'), Normalizer.Form.NFC)

    override fun entries(): List<Entry> = synchronized(lock) { ((first - mine.keys).values + mine.values.filter { it.text != null }.map { it.entry }).sortedBy { it.path } }
    override fun at(path: String): Entry? = synchronized(lock) { val k = key(path); mine[k]?.let { if (it.text == null) null else it.entry } ?: if (k in mine) null else first[k] }
    override fun open(entry: Entry): String = synchronized(lock) {
        check(at(entry.path) == entry)
        mine[key(entry.path)]?.text ?: shelf.open(entry)
    }
    override fun put(path: String, text: String): String? = synchronized(lock) {
        val p = path.removePrefix("./").trimStart('/')
        require(p.length <= 400 && p.split('/').all { s -> s.isNotBlank() && s != "." && s != ".." && s.none { it.isISOControl() || it == '\\' } })
        if (strict) Document(text, DocumentFormat.fromName(p) ?: throw DocumentError(Problem.TYPE)).validate(export = false)
        val old = at(p)
        val before = old?.let(::open)
        mine[key(p)] = Mine(Entry(UUID.randomUUID().toString(), old?.path ?: p), text)
        before
    }
    override fun remove(entry: Entry) = synchronized(lock) { check(at(entry.path) == entry); mine[key(entry.path)] = Mine(entry, null) }

    fun changes(): List<Change> = synchronized(lock) { mine.map { (k, m) -> Change(m.entry.path, first[k]?.let(shelf::open), m.text) }.filter { it.before != it.after } }
}

/** One of several solutions: its files, and how its proof went. ok null: no proof was asked for. */
internal class Way(val files: Aside, val ok: Boolean?, val finished: Boolean)

/** A goal's limits. 0 is none. */
internal val MINUTES = listOf(15, 30, 60, 120, 240, 0)
/** Thousands of tokens that one request may use; 0 is no limit. */
internal val CAPS = listOf(500, 1000, 2000, 5000, 10_000, 25_000, 0)
