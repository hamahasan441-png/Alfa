package org.alfa.mobile

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.*

/** Android's own drawing, so that Kurdish is joined and ordered as it is everywhere on the phone. */
internal class Darkroom(context: Context? = null) : Studio {
    private val face by lazy { runCatching { context?.resources?.getFont(R.font.vazirmatn) }.getOrNull() ?: Typeface.DEFAULT }

    // ---- in and out -----------------------------------------------------------

    /** Upright, and no longer than long. */
    private fun open(source: ImageDecoder.Source, long: Int): Bitmap = ImageDecoder.decodeBitmap(source) { d, info, _ ->
        val most = max(info.size.width, info.size.height)
        if (most > long) d.setTargetSize(max(1, (info.size.width.toLong() * long / most).toInt()), max(1, (info.size.height.toLong() * long / most).toInt()))
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        d.isMutableRequired = true
    }
    private fun open(picture: ByteArray, long: Int = STORED): Bitmap = try { open(ImageDecoder.createSource(ByteBuffer.wrap(picture)), long) } catch (_: java.io.IOException) { throw Refuse("That picture could not be read. Nothing was done.") }

    private fun Bitmap.clear(): Boolean {
        if (!hasAlpha()) return false
        val row = IntArray(width)
        for (y in 0 until height step max(1, height / 400)) { getPixels(row, 0, width, 0, y, width, 1); if (row.any { it ushr 24 < 250 }) return true }
        return false
    }
    /** JPEG, unless a part of it can be seen through. */
    private fun Bitmap.bytes(quality: Int = 92): ByteArray = ByteArrayOutputStream().also { if (clear()) compress(Bitmap.CompressFormat.PNG, 100, it) else compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    /** A picture from the phone, without the place and time that a photo carries. */
    fun read(context: Context, uri: android.net.Uri): ByteArray = open(ImageDecoder.createSource(context.contentResolver, uri), STORED).bytes()
    fun small(picture: ByteArray, long: Int): Bitmap? = runCatching { open(picture, long) }.getOrNull()

    override fun size(picture: ByteArray) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.let { BitmapFactory.decodeByteArray(picture, 0, picture.size, it); max(0, it.outWidth) to max(0, it.outHeight) }
    override fun view(picture: ByteArray): ByteArray {
        val (w, h) = size(picture)
        return if (max(w, h) in 1..SEEN && picture.size < 1_500_000) picture else open(picture, SEEN).bytes(85)
    }
    override fun take(picture: ByteArray): ByteArray {
        val (w, h) = size(picture)
        val jpeg = picture.size > 2 && picture[0] == 0xFF.toByte() && picture[1] == 0xD8.toByte()
        // As the provider made it, with the mark it carries about how it was made.
        return if ((jpeg || isPng(picture)) && max(w, h) in 1..STORED && picture.size < 8_000_000) picture else open(picture, 4096).bytes()
    }

    // ---- looking ----------------------------------------------------------------

    override fun closer(picture: ByteArray, part: Area, turn: Int, clear: Boolean): ByteArray {
        var b = cut(open(picture), part)
        val long = max(b.width, b.height)
        val to = if (long > SEEN) SEEN else min(1400, long * 4).coerceAtLeast(long)
        if (to != long) b = scaled(b, max(1, b.width * to / long), max(1, b.height * to / long))
        if (clear) { b = levels(b); sharpen(b, 0.6f) }
        if (turn.mod(360) != 0) b = turned(b, turn.toFloat(), Color.WHITE)
        return b.bytes(90)
    }

    // ---- one step after another ------------------------------------------------------

    override fun edit(picture: ByteArray, steps: List<JsonObject>, other: (String) -> ByteArray): ByteArray {
        var b = open(picture)
        steps.forEachIndexed { i, s ->
            try { b = step(b, s, other) } catch (e: Refuse) { throw Refuse("Step ${i + 1} (${s.word("do")}): ${e.message} No picture was made.") }
            if (b.width.toLong() * b.height > MOST) b = fit(b, sqrt(MOST.toDouble() / (b.width.toLong() * b.height)))
        }
        return b.bytes()
    }

    private fun step(b: Bitmap, s: JsonObject, other: (String) -> ByteArray): Bitmap = when (val what = s.word("do")) {
        "crop" -> ratio(s)?.let { r ->
            val (w, h) = if (b.width > b.height * r) (b.height * r) to b.height.toFloat() else b.width.toFloat() to (b.width / r)
            // Around the middle of the part that matters, when one is named.
            val a = Area.of(s).box(b)
            val x = (a.centerX() - w / 2).coerceIn(0f, b.width - w); val y = (a.centerY() - h / 2).coerceIn(0f, b.height - h)
            cut(b, RectF(x, y, x + w, y + h))
        } ?: cut(b, Area.of(s))
        "turn" -> turned(b, s.number("by") ?: 90f, ink(s, "color", Color.WHITE))
        "flip" -> Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { if (s.word("way") == "down") postScale(1f, -1f) else postScale(-1f, 1f) }, true)
        "flatten" -> flatten(b, s)
        "resize" -> resize(b, s)
        "colors" -> colors(b, s)
        "auto" -> levels(b)
        "scan" -> scan(b, s.flag("grey"))
        "sharpen" -> b.also { sharpen(it, ((s.number("by") ?: 50f) / 100).coerceIn(0f, 2f)) }
        "hide" -> hide(b, s)
        "text" -> text(b, s)
        "draw" -> draw(b, s)
        "place" -> place(b, s, other)
        "margin" -> margin(b, s)
        "round" -> round(b, s.number("by") ?: 8f)
        "clear" -> cleared(b, s)
        "cutout" -> cutout(b, s)
        else -> throw Refuse("there is no step named \"$what\".")
    }

    private fun Area.box(b: Bitmap) = RectF(left / 100 * b.width, top / 100 * b.height, right / 100 * b.width, bottom / 100 * b.height)
    private fun cut(b: Bitmap, a: Area) = if (a.whole) b else cut(b, a.box(b))
    private fun cut(b: Bitmap, r: RectF): Bitmap {
        val x = r.left.roundToInt().coerceIn(0, b.width - 1); val y = r.top.roundToInt().coerceIn(0, b.height - 1)
        return copy(Bitmap.createBitmap(b, x, y, (r.right.roundToInt() - x).coerceIn(1, b.width - x), (r.bottom.roundToInt() - y).coerceIn(1, b.height - y)))
    }
    private fun copy(b: Bitmap) = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true)
    private fun fit(b: Bitmap, by: Double) = scaled(b, max(1, (b.width * by).toInt()), max(1, (b.height * by).toInt()))

    /** Halves first: one large step down would skip over most of the pixels. */
    private fun scaled(b: Bitmap, w: Int, h: Int): Bitmap {
        var from = b
        while (from.width > w * 2 && from.height > h * 2) from = Bitmap.createScaledBitmap(from, from.width / 2, from.height / 2, true)
        return copy(Bitmap.createScaledBitmap(from, w, h, true))
    }
    private fun blank(w: Int, h: Int, color: Int): Bitmap {
        if (w !in 1..8192 || h !in 1..8192 || w.toLong() * h > MOST * 2) throw Refuse("the picture would be too large.")
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    }

    private fun turned(b: Bitmap, by: Float, back: Int): Bitmap {
        val m = Matrix().apply { postRotate(by) }
        if (by.mod(90f) == 0f) return copy(Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true))
        val box = RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()).also(m::mapRect)
        val out = blank(box.width().roundToInt(), box.height().roundToInt(), back)
        Canvas(out).apply { translate(-box.left, -box.top); drawBitmap(b, m, SMOOTH) }
        return out
    }

    /** A page that was photographed at an angle, as if seen from straight above. */
    private fun flatten(b: Bitmap, s: JsonObject): Bitmap {
        val c = (s.get("corners") as? com.google.gson.JsonArray)?.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asFloat }.getOrNull() } }.orEmpty()
        if (c.size != 8) throw Refuse("corners needs 8 numbers in percent: x and y of the upper left, upper right, lower right and lower left corner.")
        val p = FloatArray(8) { c[it].coerceIn(-5f, 105f) / 100 * if (it % 2 == 0) b.width else b.height }
        fun far(i: Int, j: Int) = hypot(p[2 * i] - p[2 * j], p[2 * i + 1] - p[2 * j + 1])
        val w = max(far(0, 1), far(3, 2)); val h = max(far(0, 3), far(1, 2))
        if (w < 20 || h < 20) throw Refuse("these corners are too close to each other.")
        val m = Matrix()
        if (!m.setPolyToPoly(p, 0, floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, 4)) throw Refuse("these corners do not form a page.")
        return blank(w.roundToInt(), h.roundToInt(), Color.WHITE).also { Canvas(it).drawBitmap(b, m, SMOOTH) }
    }

    private fun ratio(s: JsonObject): Float? {
        val t = s.word("ratio").ifEmpty { return null }
        val (x, y) = Regex("([\\d.]+)\\s*[:/x]\\s*([\\d.]+)").matchEntire(t)?.destructured ?: throw Refuse("ratio looks like 1:1, 16:9 or 35:45.")
        return ((x.toFloatOrNull() ?: 0f) / (y.toFloatOrNull() ?: 0f)).takeIf { it.isFinite() && it in 0.05f..20f } ?: throw Refuse("ratio looks like 1:1, 16:9 or 35:45.")
    }

    private fun resize(b: Bitmap, s: JsonObject): Bitmap {
        val w = s.number("width")?.roundToInt(); val h = s.number("height")?.roundToInt()
        if (w == null && h == null) throw Refuse("give width or height, in pixels.")
        if ((w ?: 1) !in 1..8192 || (h ?: 1) !in 1..8192) throw Refuse("width and height are 1 to 8192 pixels.")
        if (w == null || h == null) { val by = if (w != null) w.toFloat() / b.width else h!!.toFloat() / b.height; return room(w ?: max(1, (b.width * by).roundToInt()), h ?: max(1, (b.height * by).roundToInt())) { x, y -> scaled(b, x, y) } }
        return when (s.word("fit")) {
            "stretch" -> room(w, h) { x, y -> scaled(b, x, y) }
            "inside" -> min(w.toFloat() / b.width, h.toFloat() / b.height).let { scaled(b, max(1, (b.width * it).roundToInt()), max(1, (b.height * it).roundToInt())) }
            // Filled to its edges, and what is left over is cut off evenly.
            else -> room(w, h) { _, _ -> blank(w, h, Color.TRANSPARENT).also { Canvas(it).drawBitmap(b, filled(b.width.toFloat(), b.height.toFloat(), RectF(0f, 0f, w.toFloat(), h.toFloat())), SMOOTH) } }
        }
    }
    private fun room(w: Int, h: Int, make: (Int, Int) -> Bitmap) = if (w.toLong() * h > MOST) throw Refuse("the picture would be too large: at most ${MOST / 1_000_000} million pixels.") else make(w, h)
    private fun filled(w: Float, h: Float, into: RectF) = Matrix().apply { val by = max(into.width() / w, into.height() / h); setScale(by, by); postTranslate(into.centerX() - w * by / 2, into.centerY() - h * by / 2) }
    private fun within(w: Float, h: Float, into: RectF) = Matrix().apply { val by = min(into.width() / w, into.height() / h); setScale(by, by); postTranslate(into.centerX() - w * by / 2, into.centerY() - h * by / 2) }

    // ---- colour and light -----------------------------------------------------------

    private fun colors(b: Bitmap, s: JsonObject): Bitmap {
        fun by(key: String) = (s.number(key) ?: 0f).coerceIn(-100f, 100f) / 100
        val m = ColorMatrix()
        val look = s.word("look")
        when (look) {
            "" -> Unit
            "grey" -> m.setSaturation(0f)
            "sepia" -> { m.setSaturation(0f); m.postConcat(ColorMatrix(floatArrayOf(1.07f, 0f, 0f, 0f, 0f, 0f, 0.92f, 0f, 0f, 0f, 0f, 0f, 0.72f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))) }
            "negative" -> m.set(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
            else -> throw Refuse("look is grey, sepia or negative.")
        }
        if (by("saturation") != 0f) m.postConcat(ColorMatrix().apply { setSaturation(1 + by("saturation") * if (by("saturation") > 0) 1.5f else 1f) })
        val warm = by("warmth") * 0.25f
        val c = by("contrast").let { if (it > 0) 1 + it * 1.5f else 1 + it * 0.9f }
        val light = by("brightness") * 110 + 128 * (1 - c)
        m.postConcat(ColorMatrix(floatArrayOf(c * (1 + warm), 0f, 0f, 0f, light, 0f, c, 0f, 0f, light, 0f, 0f, c * (1 - warm), 0f, light, 0f, 0f, 0f, 1f, 0f)))
        val part = Area.of(s)
        val from = b.copy(Bitmap.Config.ARGB_8888, false)
        // Inside the part the new colours stand in the place of the old ones, also where it can be seen through.
        Canvas(b).apply { clipRect(part.box(b)); drawBitmap(from, 0f, 0f, Paint(SMOOTH).apply { colorFilter = ColorMatrixColorFilter(m); xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }) }
        return b
    }

    private inline fun rows(b: Bitmap, change: (Int, Int, Int) -> Int) {
        val row = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in row.indices) row[x] = change(x, y, row[x])
            b.setPixels(row, 0, b.width, 0, y, b.width, 1)
        }
    }

    /** The darkest tone becomes black and the lightest white, leaving out the few pixels at each end. */
    private fun levels(b: Bitmap): Bitmap {
        val small = if (max(b.width, b.height) > 400) fit(b, 400.0 / max(b.width, b.height)) else b
        val count = IntArray(256)
        val all = IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
        for (p in all) count[(Color.red(p) * 77 + Color.green(p) * 151 + Color.blue(p) * 28) shr 8]++
        fun at(share: Double): Int { var n = 0; for (i in 0..255) { n += count[i]; if (n >= all.size * share) return i }; return 255 }
        // Most of the way and not all of it: a picture that is meant to be soft stays so.
        val low = (at(0.005) * 0.7).toInt(); val high = 255 - ((255 - at(0.995)) * 0.7).toInt()
        if (high - low < 12 || low <= 3 && high >= 252) return b
        val map = IntArray(256) { ((it - low) * 255 / (high - low)).coerceIn(0, 255) }
        // By brightness, so that colours keep their hue.
        rows(b) { _, _, p ->
            val r = Color.red(p); val g = Color.green(p); val u = Color.blue(p)
            val y = (r * 77 + g * 151 + u * 28) shr 8
            val k = min(map[y] / max(1f, y.toFloat()), 255f / max(1, max(r, max(g, u))))
            Color.argb(Color.alpha(p), (r * k).toInt(), (g * k).toInt(), (u * k).toInt())
        }
        return b
    }

    /** Paper becomes white although the light on it was uneven; ink, stamps and signatures keep their colour. */
    private fun scan(b: Bitmap, grey: Boolean): Bitmap {
        val by = 96.0 / max(b.width, b.height)
        val w = max(2, (b.width * by).toInt()); val h = max(2, (b.height * by).toInt())
        val small = scaled(b, w, h)
        val p = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        // The brightest tone nearby is the paper: letters are thin and dark.
        fun paper(part: (Int) -> Int): FloatArray {
            val top = FloatArray(w * h)
            for (y in 0 until h) for (x in 0 until w) { var m = 0; for (j in max(0, y - 3)..min(h - 1, y + 3)) for (i in max(0, x - 3)..min(w - 1, x + 3)) m = max(m, part(p[j * w + i])); top[y * w + x] = m.toFloat() }
            val soft = FloatArray(w * h)
            for (y in 0 until h) for (x in 0 until w) { var n = 0f; var c = 0; for (j in max(0, y - 2)..min(h - 1, y + 2)) for (i in max(0, x - 2)..min(w - 1, x + 2)) { n += top[j * w + i]; c++ }; soft[y * w + x] = max(24f, n / c) }
            return soft
        }
        val r = paper { Color.red(it) }; val g = paper { Color.green(it) }; val u = paper { Color.blue(it) }
        val fx = (w - 1f) / max(1, b.width - 1); val fy = (h - 1f) / max(1, b.height - 1)
        rows(b) { x, y, c ->
            val sx = x * fx; val sy = y * fy; val x0 = sx.toInt(); val y0 = sy.toInt(); val x1 = min(w - 1, x0 + 1); val y1 = min(h - 1, y0 + 1); val dx = sx - x0; val dy = sy - y0
            fun near(a: FloatArray) = (a[y0 * w + x0] * (1 - dx) + a[y0 * w + x1] * dx) * (1 - dy) + (a[y1 * w + x0] * (1 - dx) + a[y1 * w + x1] * dx) * dy
            // What is nearly paper becomes paper, and what is nearly ink becomes darker.
            fun tone(v: Int, a: FloatArray) = (((v / near(a)) - 0.25f) / 0.62f * 255).toInt().coerceIn(0, 255)
            val rr = tone(Color.red(c), r); val gg = tone(Color.green(c), g); val bb = tone(Color.blue(c), u)
            if (grey) { val l = (rr * 77 + gg * 151 + bb * 28) shr 8; Color.rgb(l, l, l) } else Color.rgb(rr, gg, bb)
        }
        return b
    }

    private fun sharpen(b: Bitmap, by: Float) {
        if (by <= 0f || b.height < 3 || b.width < 3) return
        val w = b.width
        // Three rows are kept as they were, since each pixel needs its neighbours from before.
        var above = IntArray(w); var here = IntArray(w); var below = IntArray(w)
        b.getPixels(here, 0, w, 0, 0, w, 1); here.copyInto(above)
        val out = IntArray(w)
        for (y in 0 until b.height) {
            if (y + 1 < b.height) b.getPixels(below, 0, w, 0, y + 1, w, 1) else here.copyInto(below)
            for (x in 0 until w) {
                val l = here[max(0, x - 1)]; val r = here[min(w - 1, x + 1)]; val c = here[x]
                fun v(p: Int, at: Int) = (p ushr at) and 255
                fun tone(at: Int) = (v(c, at) + by * (4 * v(c, at) - v(l, at) - v(r, at) - v(above[x], at) - v(below[x], at)) / 2).toInt().coerceIn(0, 255)
                out[x] = c and 0xFF000000.toInt() or (tone(16) shl 16) or (tone(8) shl 8) or tone(0)
            }
            b.setPixels(out, 0, w, 0, y, w, 1)
            val t = above; above = here; here = below; below = t
        }
    }

    // ---- hiding and clearing --------------------------------------------------------------

    private fun hide(b: Bitmap, s: JsonObject): Bitmap {
        val r = Area.of(s).box(b)
        val box = Rect(r.left.toInt(), r.top.toInt(), ceil(r.right).toInt().coerceAtMost(b.width), ceil(r.bottom).toInt().coerceAtMost(b.height))
        when (s.word("way").ifEmpty { "fill" }) {
            "fill" -> Canvas(b).drawRect(box, Paint().apply { color = ink(s, "color", Color.BLACK); xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) })
            "blur" -> blurred(b, box, max(box.width(), box.height()) / 22 + 2)
            "pixels" -> {
                val part = Bitmap.createBitmap(b, box.left, box.top, box.width(), box.height())
                val side = max(max(box.width(), box.height()) / 10, 8)
                val few = scaled(part, max(1, box.width() / side), max(1, box.height() / side))
                Canvas(b).drawBitmap(few, null, box, Paint().apply { isFilterBitmap = false })
            }
            else -> throw Refuse("way is fill, blur or pixels.")
        }
        return b
    }

    /** Three averages in a row are as soft as a real blur. */
    private fun blurred(b: Bitmap, box: Rect, radius: Int) {
        val w = box.width(); val h = box.height()
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, box.left, box.top, w, h) }
        val q = IntArray(w * h)
        fun pass(from: IntArray, to: IntArray, n: Int, m: Int, step: Int, next: Int) {
            for (line in 0 until m) {
                val at = line * next
                var a = 0L; var r = 0L; var g = 0L; var u = 0L
                fun add(i: Int, sign: Int) { val c = from[at + i.coerceIn(0, n - 1) * step]; a += sign * (c ushr 24); r += sign * (c shr 16 and 255); g += sign * (c shr 8 and 255); u += sign * (c and 255) }
                for (i in -radius..radius) add(i, 1)
                val all = 2 * radius + 1
                for (i in 0 until n) { to[at + i * step] = ((a / all).toInt() shl 24) or ((r / all).toInt() shl 16) or ((g / all).toInt() shl 8) or (u / all).toInt(); add(i + radius + 1, 1); add(i - radius, -1) }
            }
        }
        repeat(3) { pass(p, q, w, h, 1, w); pass(q, p, h, w, w, 1) }
        b.setPixels(p, 0, w, box.left, box.top, w, h)
    }

    /** One colour becomes see-through: from the edges inwards, as the background of a logo, or everywhere, as the paper of a signature. */
    private fun cleared(from: Bitmap, s: JsonObject): Bitmap {
        val b = if (max(from.width, from.height) > 2048) fit(from, 2048.0 / max(from.width, from.height)) else from
        val w = b.width; val h = b.height
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val want = if (s.word("color").isEmpty()) p[0] else ink(s, "color", Color.WHITE)
        val near = (s.number("by") ?: 18f).coerceIn(0f, 100f) * 2.55f
        fun far(c: Int) = maxOf(abs(Color.red(c) - Color.red(want)), abs(Color.green(c) - Color.green(want)), abs(Color.blue(c) - Color.blue(want))).toFloat()
        // Beyond the limit the edge fades, so that no hard rim stays.
        fun thin(c: Int): Int { val d = far(c); val a = if (d <= near) 0f else ((d - near) / max(8f, near)).coerceAtMost(1f); return c and 0xFFFFFF or (((c ushr 24) * a).toInt() shl 24) }
        if (s.word("way") == "everywhere") for (i in p.indices) p[i] = thin(p[i])
        else {
            val seen = BooleanArray(p.size)
            val todo = IntArray(p.size); var head = 0; var tail = 0
            fun visit(i: Int) { if (!seen[i]) { seen[i] = true; if (far(p[i]) <= near) todo[tail++] = i else p[i] = thin(p[i]) } }
            for (x in 0 until w) { visit(x); visit((h - 1) * w + x) }
            for (y in 0 until h) { visit(y * w); visit(y * w + w - 1) }
            while (head < tail) { val i = todo[head++]; val x = i % w; p[i] = 0; if (x > 0) visit(i - 1); if (x < w - 1) visit(i + 1); if (i >= w) visit(i - w); if (i < w * (h - 1)) visit(i + w) }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(p, 0, w, 0, 0, w, h) }
    }

    /** What stands in front, without what is behind it. */
    private fun cutout(from: Bitmap, s: JsonObject): Bitmap {
        val b = if (max(from.width, from.height) > 2048) fit(from, 2048.0 / max(from.width, from.height)) else from
        val w = b.width; val h = b.height
        if (min(w, h) < 16) throw Refuse("the picture is too small.")
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val box = Area.of(s).box(b)
        fun spots(key: String) = (s.get(key) as? com.google.gson.JsonArray)?.mapNotNull { runCatching { it.asFloat }.getOrNull() }.orEmpty().take(80).let { all -> IntArray(all.size / 2 * 2) { i -> (all[i].coerceIn(0f, 100f) / 100 * ((if (i % 2 == 0) w else h) - 1)).toInt() } }
        val mask = Cutout.mask(p, w, h, intArrayOf(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt()), spots("stays"), spots("goes")) ?: throw Refuse("nothing could be told apart from the background. Give left, top, right and bottom closely around all of what is to stay, with some background outside of it.")
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(Cutout.lift(p, w, h, mask), 0, w, 0, 0, w, h) }
    }

    private fun round(b: Bitmap, by: Float): Bitmap {
        val r = by.coerceIn(0f, 50f) / 100 * min(b.width, b.height)
        return blank(b.width, b.height, Color.TRANSPARENT).also { Canvas(it).drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), r, r, Paint(SMOOTH).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }) }
    }

    // ---- writing and drawing on it --------------------------------------------------------------

    private fun letters(size: Float, ink: Int, bold: Boolean) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        fontVariationSettings = "'wght' ${if (bold) 700 else 450}"
        textSize = size; color = ink
    }
    private fun lay(text: String, paint: TextPaint, width: Int, align: String) = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width))
        .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).setIncludePad(true).setLineSpacing(0f, 1.05f)
        .setAlignment(when (align) { "start" -> Layout.Alignment.ALIGN_NORMAL; "end" -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_CENTER }).build()

    /** Written inside its part, and made smaller until all of it fits there. */
    private fun write(c: Canvas, text: String, box: RectF, size: Float, ink: Int, rim: Int?, back: Int?, bold: Boolean, align: String, at: String) {
        var now = size
        var layout = lay(text, letters(now, ink, bold), box.width().toInt(), align)
        fun breaks() = (0 until layout.lineCount - 1).any { i -> layout.getLineEnd(i).let { e -> e < text.length && !text[e - 1].isWhitespace() && !text[e].isWhitespace() && text[e - 1] != '-' } }
        while ((layout.height > box.height() || breaks()) && now > 6) { now *= 0.93f; layout = lay(text, letters(now, ink, bold), box.width().toInt(), align) }
        val y = when (at) { "top" -> box.top; "bottom" -> box.bottom - layout.height; else -> box.centerY() - layout.height / 2f }.coerceAtLeast(box.top)
        if (back != null) {
            val left = (0 until layout.lineCount).minOf { layout.getLineLeft(it) }; val right = (0 until layout.lineCount).maxOf { layout.getLineRight(it) }
            val pad = now * 0.35f
            c.drawRoundRect(box.left + left - pad, y - pad / 3, box.left + right + pad, y + layout.height + pad / 3, pad, pad, Paint(SMOOTH).apply { color = back })
        }
        c.save()
        c.translate(box.left, y)
        if (rim != null) { layout.paint.apply { style = Paint.Style.STROKE; strokeWidth = now * 0.14f; strokeJoin = Paint.Join.ROUND; color = rim }; layout.draw(c); layout.paint.apply { style = Paint.Style.FILL; color = ink } }
        layout.draw(c)
        c.restore()
    }

    private fun text(b: Bitmap, s: JsonObject): Bitmap {
        val words = s.word("text").ifEmpty { throw Refuse("text is empty.") }.take(4000)
        fun maybe(key: String) = if (s.word(key).isEmpty()) null else ink(s, key, 0)
        write(Canvas(b), words, Area.of(s).box(b), (s.number("size") ?: 7f).coerceIn(0.5f, 100f) / 100 * b.height, ink(s, "color", Color.WHITE), maybe("outline"), maybe("background"), s.flag("bold"), s.word("align"), s.word("at"))
        return b
    }

    private fun draw(b: Bitmap, s: JsonObject): Bitmap {
        val wide = (s.number("line") ?: 0.6f).coerceIn(0.05f, 20f) / 100 * max(b.width, b.height)
        val p = Paint(SMOOTH).apply { color = ink(s, "color", Color.RED); strokeWidth = wide; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; style = if (s.flag("fill")) Paint.Style.FILL else Paint.Style.STROKE }
        val c = Canvas(b)
        // A line runs from one point to the other, so these two are not put in order.
        fun end(key: String, other: Float, of: Int) = (s.number(key) ?: other).coerceIn(-10f, 110f) / 100 * of
        val x1 = end("left", 0f, b.width); val y1 = end("top", 0f, b.height); val x2 = end("right", 100f, b.width); val y2 = end("bottom", 100f, b.height)
        when (val shape = s.word("shape")) {
            "box", "" -> Area.of(s).box(b).let { val r = min(it.width(), it.height()) * (s.number("by") ?: 0f).coerceIn(0f, 50f) / 100; c.drawRoundRect(it, r, r, p) }
            "oval" -> c.drawOval(Area.of(s).box(b), p)
            "line" -> c.drawLine(x1, y1, x2, y2, p)
            "arrow" -> {
                val way = atan2(y2 - y1, x2 - x1); val tip = max(wide * 4.5f, 10f)
                p.style = Paint.Style.STROKE
                c.drawLine(x1, y1, x2 - cos(way) * tip * 0.7f, y2 - sin(way) * tip * 0.7f, p)
                p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = wide * 0.5f
                c.drawPath(Path().apply { moveTo(x2, y2); lineTo(x2 - cos(way - 0.5f) * tip, y2 - sin(way - 0.5f) * tip); lineTo(x2 - cos(way + 0.5f) * tip, y2 - sin(way + 0.5f) * tip); close() }, p)
            }
            else -> throw Refuse("shape is box, oval, line or arrow, not $shape.")
        }
        return b
    }

    private fun place(b: Bitmap, s: JsonObject, other: (String) -> ByteArray): Bitmap {
        val o = open(other(s.word("picture").ifEmpty { throw Refuse("picture is missing: the one to put on top.") }))
        val box = Area.of(s).box(b)
        val c = Canvas(b)
        c.clipRect(box)
        c.drawBitmap(o, if (s.word("fit") == "cover") filled(o.width.toFloat(), o.height.toFloat(), box) else within(o.width.toFloat(), o.height.toFloat(), box), Paint(SMOOTH).apply { alpha = ((s.number("opacity") ?: 100f).coerceIn(0f, 100f) * 2.55f).toInt() })
        return b
    }

    private fun margin(b: Bitmap, s: JsonObject): Bitmap {
        val add = ((s.number("by") ?: if (s.word("ratio").isEmpty()) 5f else 0f).coerceIn(0f, 100f) / 100 * max(b.width, b.height)).roundToInt()
        var w = b.width + 2 * add; var h = b.height + 2 * add
        ratio(s)?.let { if (w < h * it) w = (h * it).roundToInt() else h = (w / it).roundToInt() }
        val soft = s.word("color") == "blur"
        val out = blank(w, h, if (soft) Color.BLACK else ink(s, "color", Color.WHITE))
        val c = Canvas(out)
        if (soft) {
            val few = fit(b, min(1.0, 240.0 / max(b.width, b.height)))
            blurred(few, Rect(0, 0, few.width, few.height), 9)
            c.drawBitmap(few, filled(few.width.toFloat(), few.height.toFloat(), RectF(0f, 0f, w.toFloat(), h.toFloat())), SMOOTH)
        }
        c.drawBitmap(b, (w - b.width) / 2f, (h - b.height) / 2f, SMOOTH)
        return out
    }

    // ---- several pictures ------------------------------------------------------------------

    override fun join(pictures: List<ByteArray>, layout: String, gap: Float, color: String, words: List<String>): ByteArray {
        val all = pictures.map { open(it, if (pictures.size > 4) 1100 else 1600) }
        val back = ink(JsonObject().apply { addProperty("color", color) }, "color", Color.WHITE)
        val cells: List<RectF>
        val w: Float; val h: Float
        val space = gap.coerceIn(0f, 20f) / 100 * 1400
        val line = if (words.any { it.isNotBlank() }) 1400 * 0.06f else 0f
        when (layout) {
            "row" -> {
                h = all.minOf { it.height }.toFloat().coerceIn(300f, 1400f)
                var x = space
                cells = all.map { b -> RectF(x, space, x + b.width * h / b.height, space + h).also { x = it.right + space } }
                w = x
            }
            "column" -> {
                w = all.minOf { it.width }.toFloat().coerceIn(300f, 1400f)
                var y = space
                cells = all.map { b -> RectF(space, y, space + w, y + b.height * w / b.width).also { y = it.bottom + space + line } }
                h = y
            }
            "grid" -> {
                val across = ceil(sqrt(all.size.toDouble())).toInt()
                val shape = all.map { it.width.toFloat() / it.height }.sorted()[all.size / 2].coerceIn(0.5f, 2f)
                val side = min(900f, 2400f / across); val tall = side / shape
                cells = all.indices.map { i -> val x = space + i % across * (side + space); val y = space + i / across * (tall + space + line); RectF(x, y, x + side, y + tall) }
                w = cells.maxOf { it.right }; h = cells.maxOf { it.bottom }
            }
            else -> throw Refuse("layout is row, column or grid. Nothing was done.")
        }
        val right = if (layout == "row") w else if (layout == "column") w + 2 * space else w + space
        val bottom = when (layout) { "row" -> h + 2 * space + line; "column" -> h; else -> h + space + line }
        val by = min(1.0, sqrt(MOST.toDouble() / (right.toDouble() * bottom))).toFloat()
        val out = blank(ceil(right * by).toInt(), ceil(bottom * by).toInt(), back)
        val c = Canvas(out).apply { scale(by, by) }
        all.forEachIndexed { i, b ->
            c.save(); c.clipRect(cells[i]); c.drawBitmap(b, filled(b.width.toFloat(), b.height.toFloat(), cells[i]), SMOOTH); c.restore()
            words.getOrNull(i)?.takeIf { it.isNotBlank() }?.let { t ->
                val dark = (Color.red(back) * 77 + Color.green(back) * 151 + Color.blue(back) * 28) shr 8 < 128 && Color.alpha(back) > 0
                write(c, t.take(80), RectF(cells[i].left, cells[i].bottom, cells[i].right, cells[i].bottom + line), line * 0.62f, if (dark) Color.WHITE else Color.BLACK, null, null, false, "", "")
            }
        }
        return out.bytes()
    }

    override fun only(old: ByteArray, new: ByteArray, part: Area): ByteArray? {
        val a = open(old); val b = open(new, 4096)
        val one = a.width.toFloat() / a.height; val two = b.width.toFloat() / b.height
        if (abs(one / two - 1) > 0.03f) return null
        val box = part.box(a)
        // The seam is soft, inside the part, so that outside it every pixel stays.
        val edge = min(box.width(), box.height()) * 0.06f
        val layer = Bitmap.createBitmap(a.width, a.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(layer)
        c.drawBitmap(b, null, RectF(0f, 0f, a.width.toFloat(), a.height.toFloat()), SMOOTH)
        val keep = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        fun fade(x1: Float, y1: Float, x2: Float, y2: Float, on: Boolean) { if (on) c.drawPaint(Paint(keep).apply { shader = LinearGradient(x1, y1, x2, y2, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP) }) }
        fade(box.left, 0f, box.left + edge, 0f, part.left > 0f); fade(box.right, 0f, box.right - edge, 0f, part.right < 100f)
        fade(0f, box.top, 0f, box.top + edge, part.top > 0f); fade(0f, box.bottom, 0f, box.bottom - edge, part.bottom < 100f)
        Canvas(a).drawBitmap(layer, 0f, 0f, null)
        return a.bytes(95)
    }

    private companion object {
        const val MOST = 12_500_000L
        val SMOOTH = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    }
}

internal fun ink(s: JsonObject, key: String, other: Int): Int {
    val t = s.word(key).ifEmpty { return other }
    if (t == "clear") return Color.TRANSPARENT
    // As in CSS: the see-through part comes last, where Android wants it first.
    return runCatching { Color.parseColor(if (Regex("#[0-9a-fA-F]{8}").matches(t)) "#" + t.takeLast(2) + t.substring(1, 7) else if (Regex("#[0-9a-fA-F]{3}").matches(t)) "#" + t.drop(1).map { "$it$it" }.joinToString("") else t) }
        .getOrElse { throw Refuse("$key is a colour such as #ffcc00, #00000080 or white.") }
}
