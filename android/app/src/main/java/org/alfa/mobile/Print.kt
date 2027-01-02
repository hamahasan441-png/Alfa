package org.alfa.mobile

import android.content.Context
import android.graphics.*
import android.graphics.Color
import android.text.*
import android.text.style.*
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlin.math.*

// ---- a document as Markdown, before it is a PDF or a Word file --------------------------

/** A run of letters that look the same. */
internal data class Bit(val text: String, val bold: Boolean = false, val slant: Boolean = false, val struck: Boolean = false, val code: Boolean = false, val url: String = "")

internal fun bits(text: String): List<Bit> {
    val out = mutableListOf<Bit>()
    fun put(s: String, as_: Bit, depth: Int) {
        var at = 0
        fun plain(t: String) { if (t.isNotEmpty()) out += as_.copy(text = t) }
        for (m in INLINE.findAll(s)) {
            plain(s.substring(at, m.range.first))
            at = m.range.last + 1
            val g = m.groupValues
            fun inner(t: String, b: Bit) { if (depth < 4) put(t, b, depth + 1) else out += b.copy(text = t) }
            when {
                g[1].isNotEmpty() -> out += as_.copy(text = g[1], code = true)
                g[2].isNotEmpty() -> inner(g[2], as_.copy(bold = true))
                g[3].isNotEmpty() -> inner(g[3], as_.copy(bold = true))
                g[4].isNotEmpty() -> inner(g[4], as_.copy(struck = true))
                g[5].isNotEmpty() -> inner(g[5], as_.copy(slant = true))
                g[6].isNotEmpty() -> inner(g[6], as_.copy(slant = true))
                g[7].isNotEmpty() -> inner(g[7], as_.copy(url = g[8]))
                else -> out += as_.copy(text = g[9], url = g[9])
            }
        }
        plain(s.substring(at))
    }
    put(text, Bit(""), 0)
    return out
}

internal sealed interface Leaf {
    data class Part(val md: Md) : Leaf
    /** What follows begins on a new page. */
    data object Turn : Leaf
    /** wide: percent of the line, 0 for its own size. */
    data class Shot(val name: String, val say: String, val wide: Int) : Leaf
}

private val SHOT = Regex("^!\\[([^\\]]*)]\\(([^)\\s]+)(?:\\s+(\\d{1,3})%)?\\)$")

/** Markdown with two things more: [page] on a line of its own, and pictures. */
internal fun leaves(text: String): List<Leaf> {
    val out = mutableListOf<Leaf>()
    val held = mutableListOf<String>()
    fun flush() { markdown(held.joinToString("\n")).forEach { out += Leaf.Part(it) }; held.clear() }
    var fence = ""
    for (line in text.replace("\r\n", "\n").split('\n')) {
        val t = line.trim()
        val shot = if (fence.isEmpty()) SHOT.matchEntire(t) else null
        when {
            fence.isNotEmpty() -> { held += line; if (t.startsWith(fence) && t.all { it == fence[0] }) fence = "" }
            t.startsWith("```") || t.startsWith("~~~") -> { fence = t.takeWhile { it == t[0] }; held += line }
            t.equals("[page]", true) -> { flush(); out += Leaf.Turn }
            shot != null -> { flush(); out += Leaf.Shot(shot.groupValues[2], shot.groupValues[1].trim(), (shot.groupValues[3].toIntOrNull() ?: 0).coerceAtMost(100)) }
            else -> held += line
        }
    }
    flush()
    return out
}

/** As word.py takes them. names: the file in the run that holds a picture. */
internal fun List<Leaf>.json(names: Map<String, String>): JsonArray = JsonArray().also { all ->
    fun spans(text: String) = JsonArray().apply { bits(text).forEach { b -> add(JsonObject().apply {
        addProperty("t", b.text); if (b.bold) addProperty("b", true); if (b.slant) addProperty("i", true); if (b.struck) addProperty("s", true); if (b.code) addProperty("c", true); if (b.url.isNotEmpty()) addProperty("url", b.url)
    }) } }
    for (leaf in this) all.add(JsonObject().apply {
        fun kind(k: String) = addProperty("kind", k)
        when (leaf) {
            Leaf.Turn -> kind("page")
            is Leaf.Shot -> { kind("picture"); addProperty("file", names.getValue(leaf.name)); addProperty("name", leaf.name); addProperty("say", leaf.say); if (leaf.wide > 0) addProperty("wide", leaf.wide) }
            is Leaf.Part -> when (val m = leaf.md) {
                is Md.Words -> { kind("words"); add("spans", spans(m.text)) }
                is Md.Head -> { kind("head"); addProperty("level", m.level); add("spans", spans(m.text)) }
                is Md.Item -> { kind("item"); addProperty("depth", m.depth); addProperty("mark", m.mark); add("spans", spans(m.text)) }
                is Md.Quote -> { kind("quote"); add("spans", spans(m.text)) }
                is Md.Code -> { kind("code"); addProperty("text", m.text) }
                is Md.Table -> { kind("table"); add("rows", JsonArray().apply { m.rows.forEach { r -> add(JsonArray().apply { r.forEach { add(spans(it)) } }) } }) }
                Md.Rule -> kind("rule")
            }
        }
    })
}

/** The size of a page in points, and how it is set. */
internal data class Page(val wide: Float = 595f, val high: Float = 842f, val size: Float = 11f, val numbers: Boolean = true, val head: String = "") {
    companion object {
        val PAPERS = mapOf("a4" to (595f to 842f), "a5" to (420f to 595f), "letter" to (612f to 792f))
        fun of(paper: String, lying: Boolean, size: Float, numbers: Boolean, head: String): Page {
            val (w, h) = PAPERS[paper.lowercase().ifEmpty { "a4" }] ?: throw Refuse("paper is A4, A5 or Letter.")
            return Page(if (lying) h else w, if (lying) w else h, if (size <= 0) 11f else size.coerceIn(7f, 30f), numbers, head.trim().take(200))
        }
    }
}

/** A picture that is taken from storage only when it is drawn, no larger than it will be seen. */
internal class Shot(val wide: Int, val high: Int, val load: (Int) -> Bitmap) {
    fun on(c: Canvas, box: RectF, paint: Paint) { val b = load(ceil(max(box.width(), box.height()) * 200 / 72).toInt().coerceAtLeast(16)); c.drawBitmap(b, null, box, paint) }
}

// ---- pages ------------------------------------------------------------------------------

internal class Anchor(val page: Int, val box: RectF, val url: String)
/** Pages that can be drawn anywhere: into a PDF file, or onto a picture to look at. */
internal class Printed(val wide: Float, val high: Float, val pages: List<(Canvas) -> Unit>, val links: List<Anchor> = emptyList(), /** When each page has a size of its own. */ val sizes: List<Pair<Float, Float>> = emptyList()) {
    fun size(i: Int) = sizes.getOrElse(i) { wide to high }
}

/** Sets text on pages with Android's own line breaking, so that Kurdish is joined and ordered as it is everywhere on the phone. */
internal class Printer(private val plain: Typeface, private val bold: Typeface) {
    constructor(context: Context) : this(context.resources.getFont(R.font.print_regular), context.resources.getFont(R.font.print_bold))

    private class Url(val url: String)
    private class Slant : MetricAffectingSpan() {
        override fun updateDrawState(p: TextPaint) { p.textSkewX = -0.2f }
        override fun updateMeasureState(p: TextPaint) { p.textSkewX = -0.2f }
    }

    private fun letters(size: Float, ink: Int = INK, heavy: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { typeface = if (heavy) bold else plain; textSize = size; color = ink }

    private fun styled(text: String): CharSequence = SpannableStringBuilder().apply {
        for (b in bits(text)) {
            val from = length
            append(if (b.code) "\u2068${b.text}\u2069" else b.text)
            fun span(x: Any) = setSpan(x, from, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val arabic = b.text.any { rtl("$it", false) }
            if (b.bold) span(TypefaceSpan(bold))
            // Kurdish letters are not slanted; they are set apart by their weight of colour instead.
            if (b.slant) if (arabic) span(ForegroundColorSpan(SOFT)) else span(Slant())
            if (b.struck) span(StrikethroughSpan())
            if (b.code) { span(BackgroundColorSpan(SHADE)); if (!arabic) { span(TypefaceSpan(Typeface.MONOSPACE)); span(RelativeSizeSpan(0.92f)) } }
            if (b.url.isNotEmpty()) { span(ForegroundColorSpan(LINK)); span(Url(b.url)) }
        }
    }

    /** Text of one width. It can be cut between two of its lines. */
    private inner class Piece(val text: CharSequence, val paint: TextPaint, val width: Float, val right: Boolean, val align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) {
        val set: StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width.toInt()))
            .setTextDirection(if (right) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(false).setLineSpacing(0f, 1.08f).setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).setAlignment(align).build()
        val high get() = set.height.toFloat()
        /** The lines that fit into high, and the rest. */
        fun cut(high: Float, free: Boolean): Pair<Piece?, Piece?> {
            if (set.height <= high) return this to null
            var n = (0 until set.lineCount).count { set.getLineBottom(it) <= high }
            // No line stands alone at the foot or the head of a page.
            if (!free && n == 1) n = 0
            if (n > 2 && set.lineCount - n == 1) n--
            if (n == 0) { if (!free) return null to this; n = 1 }
            if (n >= set.lineCount) return this to null
            val at = set.getLineStart(n)
            val turn = set.getParagraphDirection(n) == Layout.DIR_RIGHT_TO_LEFT
            val whole = text[at - 1] == '\n'
            return Piece(text.subSequence(0, if (whole) at - 1 else at), paint, width, right, align) to Piece(if (whole) text.subSequence(at, text.length) else TextUtils.concat(if (turn) "\u200f" else "\u200e", text.subSequence(at, text.length)), paint, width, right, align)
        }
        fun draw(c: Canvas, x: Float, y: Float) { c.save(); c.translate(x, y); set.draw(c); c.restore() }
        fun links(x: Float, y: Float): List<Pair<RectF, String>> {
            val s = text as? Spanned ?: return emptyList()
            return s.getSpans(0, s.length, Url::class.java).flatMap { u ->
                val a = s.getSpanStart(u); val b = s.getSpanEnd(u)
                (set.getLineForOffset(a)..set.getLineForOffset(b)).mapNotNull { n ->
                    val path = Path()
                    val end = min(b, set.getLineVisibleEnd(n))
                    if (end <= max(a, set.getLineStart(n))) return@mapNotNull null
                    set.getSelectionPath(max(a, set.getLineStart(n)), end, path)
                    RectF().also { path.computeBounds(it, true); it.offset(x, y) }.takeIf { !it.isEmpty } ?.let { it to u.url }
                }
            }
        }
    }

    /** Whether most of it is written from right to left. */
    private fun right(leaves: List<Leaf>): Boolean {
        var n = 0
        fun count(s: String) = s.forEach { c -> if (c.isLetter()) n += if (rtl("$c", false)) 1 else -1 }
        leaves.forEach { l -> ((l as? Leaf.Part)?.md)?.let { m -> when (m) { is Md.Words -> count(m.text); is Md.Head -> count(m.text); is Md.Item -> count(m.text); is Md.Quote -> count(m.text); is Md.Table -> m.rows.forEach { r -> r.forEach(::count) }; else -> Unit } } }
        return n > 0
    }

    /** picture: what a name in the text stands for, or a Refuse. */
    fun lay(leaves: List<Leaf>, sheet: Page, picture: (String) -> Shot): Printed {
        val right = right(leaves)
        val edge = min(sheet.wide, sheet.high) * 0.1f
        val left = edge; val wide = sheet.wide - 2 * edge; val top = edge; val foot = sheet.high - edge
        val body = letters(sheet.size)
        val em = sheet.size
        val pages = mutableListOf(mutableListOf<(Canvas) -> Unit>())
        val links = mutableListOf<Anchor>()
        var y = top
        var wait = 0f // the space that is left free before whatever comes next
        fun draw(what: (Canvas) -> Unit) { pages.last() += what }
        fun turn() { if (pages.size >= MOST) throw Refuse("That is more than $MOST pages. Make several files of it."); pages += mutableListOf<(Canvas) -> Unit>(); y = top; wait = 0f }
        fun gap(before: Float) { if (y > top) y += max(wait, before); wait = 0f }
        fun put(p: Piece, x: Float, at: Float) { draw { p.draw(it, x, at) }; p.links(x, at).forEach { (box, url) -> links += Anchor(pages.lastIndex, box, url) } }
        /** Text over as many pages as it needs. about: what is drawn behind each part of it. */
        fun flow(piece: Piece, x: Float, pad: Float = 0f, about: (Canvas, Float, Float) -> Unit = { _, _, _ -> }) {
            var rest: Piece? = piece
            while (rest != null) {
                val (now, next) = rest.cut(foot - y - 2 * pad, y <= top)
                if (now == null) { turn(); continue }
                val at = y; val end = y + now.high + 2 * pad
                draw { about(it, at, end) }
                put(now, x, at + pad)
                y = end
                rest = next
                if (next != null) turn()
            }
        }
        fun table(t: Md.Table) {
            val side = t.rows.first().joinToString(" ").let { rtl(it, right) }
            val pad = em * 0.5f
            val n = t.rows.first().size
            val small = letters(em * 0.95f); val heavy = letters(em * 0.95f, heavy = true)
            val cells = t.rows.map { r -> r.map(::styled) }
            fun paint(r: Int) = if (r == 0) heavy else small
            val want = (0 until n).map { c -> cells.indices.maxOf { r -> ceil(cells[r][c].toString().split('\n').maxOf { _ -> Layout.getDesiredWidth(cells[r][c], paint(r)) }) } + 2 * pad + 1 }
            val least = (0 until n).map { c -> cells.indices.maxOf { r -> cells[r][c].toString().split(Regex("\\s+")).maxOf { w -> ceil(paint(r).measureText(w)) } } + 2 * pad + 1 }
            val cols = when {
                want.sum() <= wide -> want.map { it * (wide / want.sum()).coerceAtMost(if (n == 1) 1f else 99f) }
                least.sum() < wide -> { val more = (wide - least.sum()) / (want.sum() - least.sum()); want.indices.map { least[it] + (want[it] - least[it]) * more } }
                else -> want.map { wide * it / want.sum() }
            }
            val all = cols.sum()
            val x0 = if (side) left + wide - all else left
            fun x(c: Int) = if (side) x0 + all - cols.take(c + 1).sum() else x0 + cols.take(c).sum()
            val line = Paint().apply { color = LINE; strokeWidth = 0.6f }
            fun row(r: Int) = cells[r].mapIndexed { c, s -> Piece(s, paint(r), cols[c] - 2 * pad, side) }
            fun band(row: List<Piece?>, head: Boolean) {
                val at = y; val high = row.maxOf { it?.high ?: 0f } + 1.4f * pad
                draw { c ->
                    if (head) c.drawRect(x0, at, x0 + all, at + high, Paint().apply { color = SHADE })
                    (0..n).forEach { i -> val lx = x0 + if (side) all - cols.take(i).sum() else cols.take(i).sum(); c.drawLine(lx, at, lx, at + high, line) }
                    c.drawLine(x0, at, x0 + all, at, line); c.drawLine(x0, at + high, x0 + all, at + high, line)
                }
                row.forEachIndexed { i, p -> p?.let { put(it, x(i) + pad, at + 0.7f * pad) } }
                y += high
            }
            val head = row(0)
            val crown = head.maxOf { it.high } + 1.4f * pad
            for (r in cells.indices) {
                var rest: List<Piece?> = if (r == 0) head else row(r)
                val high = rest.maxOf { it?.high ?: 0f } + 1.4f * pad
                fun fresh() { turn(); if (r > 0 && crown < (foot - top) / 3) band(head, true) }
                if (y + high + (if (r == 0 && cells.size > 1) 2 * em else 0f) > foot && y > top + crown + 1) fresh()
                while (rest.any { it != null }) {
                    // Only a row that is taller than a page is cut.
                    val halves = rest.map { it?.cut(foot - y - 1.4f * pad, true) ?: (null to null) }
                    band(halves.map { it.first }, r == 0)
                    rest = halves.map { it.second }
                    if (rest.any { it != null }) fresh()
                }
            }
        }
        for ((i, leaf) in leaves.withIndex()) when (leaf) {
            Leaf.Turn -> if (i > 0) turn()
            is Leaf.Shot -> {
                val b = picture(leaf.name)
                val own = b.wide * 72f / 150
                val w0 = if (leaf.wide > 0) wide * leaf.wide / 100 else min(wide, own)
                val say = leaf.say.takeIf { it.isNotEmpty() }?.let { Piece(styled(it), letters(em * 0.85f, SOFT), wide, right, Layout.Alignment.ALIGN_CENTER) }
                val room = foot - top - (say?.let { it.high + em / 2 } ?: 0f)
                val by = min(w0 / b.wide, room / b.high)
                val w = b.wide * by; val h = b.high * by
                gap(em * 0.8f)
                if (y + h + (say?.let { it.high + em / 2 } ?: 0f) > foot + 0.5f) turn()
                val at = y; val x = left + (wide - w) / 2
                draw { b.on(it, RectF(x, at, x + w, at + h), Paint(Paint.FILTER_BITMAP_FLAG)) }
                y += h
                say?.let { y += em / 2; flow(it, left) }
                wait = em
            }
            is Leaf.Part -> when (val m = leaf.md) {
                is Md.Words -> { gap(0f); flow(Piece(styled(m.text), body, wide, right), left); wait = em * 0.65f }
                is Md.Head -> {
                    val (size, before, after) = HEADS[m.level - 1]
                    val by = em / 11
                    val p = Piece(styled(m.text), letters(size * by, if (m.level < 3) DEEP else if (m.level < 5) INK else SOFT, m.level < 6), wide, right)
                    gap(before * by)
                    // A heading stays with what it is about.
                    if (y + p.high + (if (i < leaves.lastIndex) 4 * em else 0f) > foot) turn()
                    flow(p, left); wait = after * by
                }
                is Md.Item -> {
                    val side = rtl(m.text, right)
                    val hang = em * 1.7f; val deep = m.depth * em * 1.6f
                    gap(if (leaves.getOrNull(i - 1).let { it is Leaf.Part && it.md is Md.Item }) 0f else em * 0.2f)
                    val p = Piece(styled(m.text), body, wide - hang - deep, side)
                    if (p.cut(foot - y, y <= top).first == null) turn()
                    val mark = Piece(if (m.mark == "•" && m.depth % 2 == 1) "◦" else m.mark, letters(em, if (m.mark == "•") DEEP else INK), hang, side)
                    put(mark, if (side) left + wide - deep - hang else left + deep, y)
                    flow(p, if (side) left else left + deep + hang)
                    wait = em * 0.3f
                }
                is Md.Quote -> {
                    val side = rtl(m.text, right)
                    gap(em * 0.3f)
                    flow(Piece(styled(m.text), letters(em, SOFT), wide - em * 1.3f, side), if (side) left else left + em * 1.3f) { c, a, b -> val x = if (side) left + wide - 2f else left; c.drawRect(x, a, x + 2f, b, Paint().apply { color = DEEP }) }
                    wait = em * 0.8f
                }
                is Md.Code -> {
                    gap(em * 0.3f)
                    val paint = letters(em * 0.85f).apply { typeface = Typeface.MONOSPACE }
                    flow(Piece(m.text.ifEmpty { " " }, paint, wide - 2 * em, false), left + em, em * 0.6f) { c, a, b -> c.drawRect(left, a, left + wide, b, Paint().apply { color = SHADE }) }
                    wait = em * 0.9f
                }
                is Md.Table -> { gap(em * 0.3f); table(m); wait = em }
                Md.Rule -> { gap(em * 0.4f); if (y + em > foot) turn(); val at = y; draw { it.drawRect(left, at, left + wide, at + 0.7f, Paint().apply { color = LINE }) }; y += 0.7f; wait = em }
            }
        }
        while (pages.size > 1 && pages.last().isEmpty()) pages.removeAt(pages.lastIndex)
        val small = letters(em * 0.8f, SOFT)
        if (sheet.head.isNotEmpty()) { val p = Piece(styled(sheet.head), small, wide, right).cut(small.textSize * 2, true).first!!; pages.forEach { all -> all += { p.draw(it, left, (edge - p.high) / 2 + 2) } } }
        if (sheet.numbers && pages.size > 1) pages.forEachIndexed { n, all -> val p = Piece((n + 1).toString().let { if (right) (if (it.isEmpty()) it else it.map { c -> '٠' + (c - '0') }.joinToString("")) else it }, small, wide, right, Layout.Alignment.ALIGN_CENTER); all += { c -> p.draw(c, left, foot + (edge - p.high) / 2) } }
        return Printed(sheet.wide, sheet.high, pages.map { all -> { c: Canvas -> all.forEach { it(c) } } }, links)
    }

    // ---- on a page that is there already ----------------------------------------------------

    /** What the steps put on one page, which has the given size in points as it is seen. number: what this page is called in a step that numbers pages. */
    fun over(wide: Float, high: Float, steps: List<Pair<JsonObject, String>>, picture: (String) -> Shot): (Canvas) -> Unit {
        val all = steps.map { (s, number) -> step(wide, high, s, number, picture) }
        return { c -> all.forEach { it(c) } }
    }

    private fun step(wide: Float, high: Float, s: JsonObject, number: String, picture: (String) -> Shot): (Canvas) -> Unit {
        val a = Area.of(s)
        val box = RectF(a.left / 100 * wide, a.top / 100 * high, a.right / 100 * wide, a.bottom / 100 * high)
        fun align(other: String) = when (s.word("align").ifEmpty { other }) { "center" -> Layout.Alignment.ALIGN_CENTER; "end" -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_NORMAL }
        return when (s.word("do")) {
            "cover" -> { val p = Paint().apply { color = ink(s, "color", Color.WHITE) }; { c -> c.drawRect(box, p) } }
            "write" -> {
                val text = s.word("text").ifEmpty { throw Refuse("write needs text.") }
                val back = s.word("background").takeIf { it.isNotEmpty() }?.let { ink(s, "background", Color.WHITE) }
                fit(text, box, s.number("size") ?: 11f, ink(s, "color", Color.BLACK), s.flag("bold"), align("start"), s.word("at").ifEmpty { "top" }, back)
            }
            "picture" -> {
                val b = picture(s.word("picture"))
                val by = min(box.width() / b.wide, box.height() / b.high)
                val w = b.wide * by; val h = b.high * by
                val to = RectF(box.centerX() - w / 2, box.centerY() - h / 2, box.centerX() + w / 2, box.centerY() + h / 2)
                val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (((s.number("opacity") ?: 100f).coerceIn(0f, 100f)) * 2.55f).toInt() };
                { c -> b.on(c, to, p) }
            }
            "number" -> {
                val edge = min(wide, high) * 0.045f
                val up = s.word("at") == "top"
                fit(number, RectF(edge, if (up) edge * 0.6f else high - edge * 2.1f, wide - edge, if (up) edge * 2.1f else high - edge * 0.6f), s.number("size") ?: 10f, ink(s, "color", SOFT), false, align("center"), "middle", null)
            }
            "watermark" -> {
                val text = s.word("text").ifEmpty { throw Refuse("watermark needs text.") }
                val paint = letters(100f, ink(s, "color", 0xFF808080.toInt()), true)
                val long = hypot(wide, high) * 0.62f
                paint.textSize = (100f * long / paint.measureText(text)).coerceAtMost(high / 6)
                paint.alpha = ((s.number("opacity") ?: 18f).coerceIn(1f, 100f) * 2.55f).toInt()
                val p = Piece(text, paint, paint.measureText(text) + 4, rtl(text, false), Layout.Alignment.ALIGN_CENTER)
                val turn = -Math.toDegrees(atan2(high, wide).toDouble()).toFloat();
                { c -> c.save(); c.translate(wide / 2, high / 2); c.rotate(turn); p.draw(c, -p.width / 2, -p.high / 2); c.restore() }
            }
            else -> throw Refuse("there is no step named \"${s.word("do")}\" for a PDF.")
        }
    }

    /** Written inside a box, and made smaller until all of it fits there. */
    private fun fit(text: String, box: RectF, size: Float, color: Int, heavy: Boolean, align: Layout.Alignment, at: String, back: Int?): (Canvas) -> Unit {
        val side = rtl(text, false)
        var now = size.coerceIn(3f, 300f)
        fun make() = Piece(text, letters(now, color, heavy), box.width(), side, align)
        var p = make()
        fun broken() = (0 until p.set.lineCount - 1).any { i -> p.set.getLineEnd(i).let { e -> e < text.length && !text[e - 1].isWhitespace() && !text[e].isWhitespace() && text[e - 1] != '-' } }
        while ((p.high > box.height() + 0.5f || broken()) && now > 3f) { now *= 0.95f; p = make() }
        val y = when (at) { "bottom" -> box.bottom - p.high; "middle" -> box.centerY() - p.high / 2; else -> box.top }.coerceAtLeast(min(box.top, box.bottom - p.high))
        return { c -> back?.let { c.drawRect(box, Paint().apply { this.color = it }) }; p.draw(c, box.left, y) }
    }

    /** The value of a place in a form, drawn for its size. */
    fun value(text: String, wide: Float, high: Float, lines: Boolean): (Canvas) -> Unit =
        fit(text, RectF(3f, if (lines) 3f else 0f, wide - 3, if (lines) high - 3 else high), if (lines) 11f else min(12f, high * 0.58f), Color.BLACK, false, Layout.Alignment.ALIGN_NORMAL, if (lines) "top" else "middle", null)

    companion object {
        const val MOST = 300
        private const val INK = 0xFF1F2933.toInt()
        private const val SOFT = 0xFF52606D.toInt()
        private const val LINE = 0xFFCBD2D9.toInt()
        private const val SHADE = 0xFFEEF2F6.toInt()
        private const val DEEP = 0xFF0B4F6C.toInt()
        private const val LINK = 0xFF0B6FA4.toInt()
        /** Size, space before and after, for letters of 11 points. The same as in word.py. */
        private val HEADS = listOf(Triple(22f, 0f, 10f), Triple(16f, 16f, 6f), Triple(13f, 12f, 4f), Triple(11.5f, 10f, 3f), Triple(11f, 8f, 2f), Triple(11f, 8f, 2f))
    }
}
