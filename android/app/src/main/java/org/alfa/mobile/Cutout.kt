package org.alfa.mobile

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Takes what stands in front out of its background, by calculation alone: no model and no service.
 * It learns the colours inside and outside the frame and cuts where they change most (GrabCut,
 * Rother, Kolmogorov and Blake 2004; the cut itself after Boykov and Kolmogorov 2004), then
 * softens the edge along the picture's own detail (guided filter, He, Sun and Tang 2010).
 */
internal object Cutout {
    private const val SMALL = 420
    private const val MIDDLE = 700
    private const val GAMMA = 50f

    /** How solid each pixel of what is in front is, 0 to 1. frame: left, top, right, bottom around all of it. stays, goes: x, y of places that surely belong to it, or surely do not. null: nothing could be told apart. */
    fun mask(px: IntArray, w: Int, h: Int, frame: IntArray, stays: IntArray = IntArray(0), goes: IntArray = IntArray(0), check: () -> Unit = {}): FloatArray? {
        val by = max(1f, max(w, h) / SMALL.toFloat())
        val sw = max(8, (w / by).toInt()); val sh = max(8, (h / by).toInt())
        val small = shrink(px, w, h, sw, sh)
        // All that lies outside is known to be behind. When nothing is outside, the very edge is taken for it,
        // unless it was shown what is behind: then what stands in front may reach the edge.
        val rim = if (goes.size >= 2) 0 else 1
        val l = (frame[0] * sw / w).coerceIn(rim, sw - 2); val t = (frame[1] * sh / h).coerceIn(rim, sh - 2)
        val r = ceil(frame[2] * sw / w.toFloat()).toInt().coerceIn(l + 1, sw - rim); val b = ceil(frame[3] * sh / h.toFloat()).toInt().coerceIn(t + 1, sh - rim)
        val known = ByteArray(sw * sh) { i -> if (i % sw in l until r && i / sw in t until b) 0 else -1 }
        val wide = max(2, max(sw, sh) / 60)
        for ((spots, sign) in listOf(stays to 1, goes to -1)) for (k in 0 until spots.size / 2) {
            val x = spots[2 * k] * sw / w; val y = spots[2 * k + 1] * sh / h
            for (v in max(0, y - wide)..min(sh - 1, y + wide)) for (u in max(0, x - wide)..min(sw - 1, x + wide)) if ((u - x) * (u - x) + (v - y) * (v - y) <= wide * wide) known[v * sw + u] = sign.toByte()
        }
        val front = cut(small, sw, sh, known, stays.size >= 2 && goes.size >= 2, check)
        tidy(front, sw, sh)
        val n = front.count { it }
        if (n < front.size * 0.002f || n > front.size * 0.985f) return null
        check()
        return soften(px, w, h, front, sw, sh, check)
    }

    private fun shrink(px: IntArray, w: Int, h: Int, sw: Int, sh: Int): FloatArray {
        val out = FloatArray(sw * sh * 3)
        for (y in 0 until sh) {
            val y0 = (y.toLong() * h / sh).toInt(); val y1 = max(y0 + 1, ((y + 1L) * h / sh).toInt())
            for (x in 0 until sw) {
                val x0 = (x.toLong() * w / sw).toInt(); val x1 = max(x0 + 1, ((x + 1L) * w / sw).toInt())
                var r = 0L; var g = 0L; var b = 0L
                for (j in y0 until y1) for (i in x0 until x1) { val c = px[j * w + i]; r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255 }
                val n = ((y1 - y0) * (x1 - x0)).toFloat(); val at = (y * sw + x) * 3
                out[at] = r / n; out[at + 1] = g / n; out[at + 2] = b / n
            }
        }
        return out
    }

    // ---- the colours of one side -----------------------------------------------------

    private class Colors(val p: FloatArray) {
        private val k = 5
        private val share = FloatArray(k); private val mean = Array(k) { FloatArray(3) }; private val inverse = Array(k) { FloatArray(9) }; private val scale = FloatArray(k)
        private fun cost(c: Int, i: Int): Float {
            val a = p[3 * i] - mean[c][0]; val b = p[3 * i + 1] - mean[c][1]; val d = p[3 * i + 2] - mean[c][2]; val m = inverse[c]
            return scale[c] * exp(-0.5f * (a * (m[0] * a + m[1] * b + m[2] * d) + b * (m[3] * a + m[4] * b + m[5] * d) + d * (m[6] * a + m[7] * b + m[8] * d)))
        }
        fun part(i: Int): Int { var best = 0; var high = -1f; for (c in 0 until k) { val v = cost(c, i); if (share[c] > 0 && v > high) { high = v; best = c } }; return best }
        fun far(i: Int): Float { var sum = 0f; for (c in 0 until k) if (share[c] > 0) sum += share[c] * cost(c, i); return -ln(max(sum, 1e-30f)) }

        /** Groups that begin far from each other, then moved to the middle of what is nearest to them. */
        fun first(of: IntArray): IntArray {
            val at = Array(k) { FloatArray(3) }; var n = 0
            val near = FloatArray(of.size) { Float.MAX_VALUE }
            var next = of[of.size / 2]
            fun gap(i: Int, c: FloatArray): Float { val a = p[3 * i] - c[0]; val b = p[3 * i + 1] - c[1]; val d = p[3 * i + 2] - c[2]; return a * a + b * b + d * d }
            while (n < k) {
                for (j in 0..2) at[n][j] = p[3 * next + j]
                var far = -1f
                for ((j, i) in of.withIndex()) { near[j] = min(near[j], gap(i, at[n])); if (near[j] > far) { far = near[j]; next = i } }
                n++
            }
            val mine = IntArray(of.size)
            repeat(8) {
                val sum = Array(k) { DoubleArray(4) }
                for ((j, i) in of.withIndex()) { var best = 0; var low = Float.MAX_VALUE; for (c in 0 until k) { val v = gap(i, at[c]); if (v < low) { low = v; best = c } }; mine[j] = best; val s = sum[best]; s[0] += p[3 * i].toDouble(); s[1] += p[3 * i + 1].toDouble(); s[2] += p[3 * i + 2].toDouble(); s[3] += 1.0 }
                for (c in 0 until k) if (sum[c][3] > 0) for (j in 0..2) at[c][j] = (sum[c][j] / sum[c][3]).toFloat()
            }
            return mine
        }

        fun learn(of: IntArray, mine: IntArray) {
            for (c in 0 until k) {
                val s = DoubleArray(3); val q = DoubleArray(6); var n = 0
                for ((j, i) in of.withIndex()) if (mine[j] == c) { val a = p[3 * i].toDouble(); val b = p[3 * i + 1].toDouble(); val d = p[3 * i + 2].toDouble(); s[0] += a; s[1] += b; s[2] += d; q[0] += a * a; q[1] += a * b; q[2] += a * d; q[3] += b * b; q[4] += b * d; q[5] += d * d; n++ }
                share[c] = n / of.size.toFloat()
                if (n == 0) continue
                val m = DoubleArray(3) { s[it] / n }; for (j in 0..2) mean[c][j] = m[j].toFloat()
                // A group of one single colour still has a little width.
                val a = q[0] / n - m[0] * m[0] + 2; val b = q[1] / n - m[0] * m[1]; val d = q[2] / n - m[0] * m[2]; val e = q[3] / n - m[1] * m[1] + 2; val f = q[4] / n - m[1] * m[2]; val g = q[5] / n - m[2] * m[2] + 2
                val whole = max(1e-3, a * (e * g - f * f) - b * (b * g - f * d) + d * (b * f - e * d))
                val v = doubleArrayOf(e * g - f * f, d * f - b * g, b * f - d * e, d * f - b * g, a * g - d * d, b * d - a * f, b * f - d * e, b * d - a * f, a * e - b * b)
                for (j in 0..8) inverse[c][j] = (v[j] / whole).toFloat()
                scale[c] = (1 / sqrt(whole)).toFloat()
            }
        }
    }

    private val DX = intArrayOf(1, -1, 0, 0, 1, -1, 1, -1)
    private val DY = intArrayOf(0, 0, 1, -1, 1, -1, -1, 1)

    /** known: 1 surely in front, -1 surely behind, 0 to be found out. */
    private fun cut(p: FloatArray, w: Int, h: Int, known: ByteArray, shown: Boolean, check: () -> Unit): BooleanArray {
        val n = w * h
        fun gap(i: Int, j: Int): Float { val a = p[3 * i] - p[3 * j]; val b = p[3 * i + 1] - p[3 * j + 1]; val c = p[3 * i + 2] - p[3 * j + 2]; return a * a + b * b + c * c }
        var sum = 0.0; var count = 0L
        for (y in 0 until h) for (x in 0 until w) for (d in 0..6 step 2) { val u = x + DX[d]; val v = y + DY[d]; if (u in 0 until w && v in 0 until h) { sum += gap(y * w + x, v * w + u); count++ } }
        val beta = if (sum == 0.0) 0f else (count / (2 * sum)).toFloat()
        val front = if (shown) spread(known, w, h) { i, j -> 1 + sqrt(gap(i, j)) } else BooleanArray(n) { known[it] >= 0 }
        val inside = Colors(p); val outside = Colors(p)
        val all = IntArray(n) { it }
        fun side(on: Boolean) = all.filter { front[it] == on }.toIntArray()
        side(true).let { inside.learn(it, inside.first(it)) }; side(false).let { outside.learn(it, outside.first(it)) }
        for (round in 1..6) {
            check()
            if (round > 1) for ((c, on) in listOf(inside to true, outside to false)) { val s = side(on); if (s.size > 50) c.learn(s, IntArray(s.size) { j -> c.part(s[j]) }) }
            val net = Net(w, h)
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                when (known[i].toInt()) { 0 -> net.ends(x, y, outside.far(i), inside.far(i)); 1 -> net.ends(x, y, 9 * GAMMA, 0f); else -> net.ends(x, y, 0f, 9 * GAMMA) }
                for (d in 0..6 step 2) { val u = x + DX[d]; val v = y + DY[d]; if (u in 0 until w && v in 0 until h) net.link(x, y, d, GAMMA * (if (d < 4) 1f else 0.7071f) * exp(-beta * gap(i, v * w + u))) }
            }
            net.flow(check)
            var moved = 0
            for (y in 0 until h) for (x in 0 until w) { val i = y * w + x; val now = known[i] > 0 || known[i].toInt() == 0 && net.front(x, y); if (now != front[i]) { front[i] = now; moved++ } }
            if (moved < n / 2000 || front.none { it }) break
        }
        return front
    }

    /** Each pixel goes with the known place from which it is reached with the least change of colour on the way. */
    private fun spread(known: ByteArray, w: Int, h: Int, toll: (Int, Int) -> Float): BooleanArray {
        val cost = FloatArray(known.size) { if (known[it].toInt() == 0) Float.MAX_VALUE else 0f }
        val front = BooleanArray(known.size) { known[it] > 0 }
        val open = java.util.PriorityQueue<Pair<Float, Int>>(compareBy { it.first })
        for (i in known.indices) if (known[i].toInt() != 0) open += 0f to i
        while (open.isNotEmpty()) {
            val (c, i) = open.remove()
            if (c > cost[i]) continue
            val x = i % w; val y = i / w
            for (d in 0..3) { val u = x + DX[d]; val v = y + DY[d]; if (u in 0 until w && v in 0 until h) { val j = v * w + u; val t = c + toll(i, j); if (t < cost[j]) { cost[j] = t; front[j] = front[i]; open += t to j } } }
        }
        return front
    }

    /** The cheapest cut between front and back: two trees grow until they meet, and what they meet over is used up. A rim of one pixel keeps every step inside. */
    private class Net(private val w: Int, h: Int) {
        private val row = w + 2
        private val n = row * (h + 2)
        private val step = IntArray(8) { DY[it] * row + DX[it] }
        private val room = FloatArray(n * 8)
        private val end = FloatArray(n)
        private val tree = ByteArray(n)
        private val up = ByteArray(n) { NONE }
        private val seen = IntArray(n); private val far = IntArray(n)
        private val queue = IntArray(n + 1); private var head = 0; private var tail = 0; private val waits = BooleanArray(n)
        private val lost = ArrayDeque<Int>()
        private var time = 0

        fun ends(x: Int, y: Int, front: Float, back: Float) { end[(y + 1) * row + x + 1] = front - back }
        fun link(x: Int, y: Int, d: Int, by: Float) { val i = (y + 1) * row + x + 1; room[i * 8 + d] += by; room[(i + step[d]) * 8 + (d xor 1)] += by }
        fun front(x: Int, y: Int) = tree[(y + 1) * row + x + 1] == FRONT

        private fun wake(i: Int) { if (!waits[i]) { waits[i] = true; queue[tail] = i; tail = (tail + 1) % queue.size } }

        fun flow(check: () -> Unit) {
            for (i in 0 until n) if (end[i] != 0f) { tree[i] = if (end[i] > 0) FRONT else BACK; up[i] = ROOT; far[i] = 1; wake(i) }
            var turns = 0
            while (head != tail) {
                val i = queue[head]
                var met = -1
                if (up[i] != NONE) for (d in 0..7) {
                    val j = i + step[d]
                    if ((if (tree[i] == FRONT) room[i * 8 + d] else room[j * 8 + (d xor 1)]) <= 0) continue
                    if (up[j] == NONE) { tree[j] = tree[i]; up[j] = (d xor 1).toByte(); seen[j] = seen[i]; far[j] = far[i] + 1; wake(j) }
                    else if (tree[j] != tree[i]) { met = d; break }
                    else if (seen[j] <= seen[i] && far[j] > far[i]) { up[j] = (d xor 1).toByte(); seen[j] = seen[i]; far[j] = far[i] + 1 }
                }
                if (met < 0) { head = (head + 1) % queue.size; waits[i] = false; continue }
                if (++turns and 4095 == 0) check()
                time++
                push(i, met)
                while (lost.isNotEmpty()) adopt(lost.removeFirst())
            }
        }

        private fun push(i: Int, d: Int) {
            val j = i + step[d]
            val s = if (tree[i] == FRONT) i else j; val t = if (tree[i] == FRONT) j else i
            val middle = if (tree[i] == FRONT) i * 8 + d else j * 8 + (d xor 1)
            val against = if (tree[i] == FRONT) j * 8 + (d xor 1) else i * 8 + d
            var least = room[middle]
            var a = s; while (up[a] != ROOT) { val u = up[a].toInt(); val b = a + step[u]; least = min(least, room[b * 8 + (u xor 1)]); a = b }
            least = min(least, end[a])
            a = t; while (up[a] != ROOT) { val u = up[a].toInt(); least = min(least, room[a * 8 + u]); a += step[u] }
            least = min(least, -end[a])
            room[middle] -= least; room[against] += least
            a = s; while (up[a] != ROOT) { val u = up[a].toInt(); val b = a + step[u]; room[a * 8 + u] += least; room[b * 8 + (u xor 1)] -= least; if (room[b * 8 + (u xor 1)] <= 0) { up[a] = LOST; lost.addFirst(a) }; a = b }
            end[a] -= least; if (end[a] <= 0) { end[a] = 0f; up[a] = LOST; lost.addFirst(a) }
            a = t; while (up[a] != ROOT) { val u = up[a].toInt(); val b = a + step[u]; room[b * 8 + (u xor 1)] += least; room[a * 8 + u] -= least; if (room[a * 8 + u] <= 0) { up[a] = LOST; lost.addFirst(a) }; a = b }
            end[a] += least; if (end[a] >= 0) { end[a] = 0f; up[a] = LOST; lost.addFirst(a) }
        }

        private fun adopt(i: Int) {
            var best = Int.MAX_VALUE; var way = -1
            for (d in 0..7) {
                val j = i + step[d]
                if (up[j] == NONE || tree[j] != tree[i] || (if (tree[i] == FRONT) room[j * 8 + (d xor 1)] else room[i * 8 + d]) <= 0) continue
                // Only one that still hangs on its root can take it in.
                var a = j; var deep = 0
                while (true) {
                    if (seen[a] == time) { deep += far[a]; break }
                    deep++
                    if (up[a] == ROOT) { seen[a] = time; far[a] = 1; break }
                    if (up[a] == LOST || up[a] == NONE) { deep = Int.MAX_VALUE; break }
                    a += step[up[a].toInt()]
                }
                if (deep == Int.MAX_VALUE) continue
                if (deep < best) { best = deep; way = d }
                a = j; while (seen[a] != time) { seen[a] = time; far[a] = deep--; a += step[up[a].toInt()] }
            }
            if (way >= 0) { up[i] = way.toByte(); seen[i] = time; far[i] = best + 1; return }
            for (d in 0..7) {
                val j = i + step[d]
                if (up[j] == NONE || tree[j] != tree[i]) continue
                if ((if (tree[i] == FRONT) room[j * 8 + (d xor 1)] else room[i * 8 + d]) > 0) wake(j)
                if (up[j] in 0..7 && j + step[up[j].toInt()] == i) { up[j] = LOST; lost.addLast(j) }
            }
            up[i] = NONE; tree[i] = 0
        }
        private companion object { const val NONE: Byte = -1; const val ROOT: Byte = 8; const val LOST: Byte = 9; const val FRONT: Byte = 1; const val BACK: Byte = 2 }
    }

    /** Crumbs go, and pinholes are closed. */
    private fun tidy(front: BooleanArray, w: Int, h: Int) {
        for (on in listOf(true, false)) {
            val name = IntArray(front.size); val sizes = mutableListOf(0); val todo = IntArray(front.size)
            for (from in front.indices) if (front[from] == on && name[from] == 0) {
                var a = 0; var b = 0; todo[b++] = from; name[from] = sizes.size
                while (a < b) { val i = todo[a++]; val x = i % w; for (d in 0..3) { val u = x + DX[d]; val j = i + DX[d] + DY[d] * w; if (u in 0 until w && j in front.indices && front[j] == on && name[j] == 0) { name[j] = sizes.size; todo[b++] = j } } }
                sizes += b
            }
            val least = if (on) (sizes.maxOrNull() ?: 0) / 25 else front.size / 2500
            for (i in front.indices) if (name[i] > 0 && sizes[name[i]] < least) front[i] = !on
        }
    }

    private fun soften(px: IntArray, w: Int, h: Int, front: BooleanArray, sw: Int, sh: Int, check: () -> Unit): FloatArray {
        val by = max(1f, max(w, h) / MIDDLE.toFloat())
        val mw = max(8, (w / by).toInt()); val mh = max(8, (h / by).toInt()); val n = mw * mh
        val p = shrink(px, w, h, mw, mh); for (i in p.indices) p[i] /= 255f
        val m = FloatArray(n) { i -> val x = ((i % mw + 0.5f) * sw / mw - 0.5f).coerceIn(0f, sw - 1f); val y = ((i / mw + 0.5f) * sh / mh - 0.5f).coerceIn(0f, sh - 1f); mix(sw, sh, x, y) { if (front[it]) 1f else 0f } }
        val r = max(2, max(mw, mh) / 130)
        fun box(a: FloatArray) = blur(a, mw, mh, r)
        fun of(f: (Int) -> Float) = box(FloatArray(n, f))
        val mean = Array(3) { c -> of { p[3 * it + c] } }; val mm = box(m)
        check()
        val cross = Array(3) { c -> of { p[3 * it + c] * m[it] } }
        val pairs = arrayOf(0 to 0, 0 to 1, 0 to 2, 1 to 1, 1 to 2, 2 to 2).map { (c, d) -> of { p[3 * it + c] * p[3 * it + d] } }
        check()
        val a = Array(3) { FloatArray(n) }; val b = FloatArray(n); val eps = 4e-5f
        for (i in 0 until n) {
            val x = mean[0][i]; val y = mean[1][i]; val z = mean[2][i]
            val s0 = pairs[0][i] - x * x + eps; val s1 = pairs[1][i] - x * y; val s2 = pairs[2][i] - x * z; val s3 = pairs[3][i] - y * y + eps; val s4 = pairs[4][i] - y * z; val s5 = pairs[5][i] - z * z + eps
            val c0 = cross[0][i] - x * mm[i]; val c1 = cross[1][i] - y * mm[i]; val c2 = cross[2][i] - z * mm[i]
            val i0 = s3 * s5 - s4 * s4; val i1 = s2 * s4 - s1 * s5; val i2 = s1 * s4 - s2 * s3; val i3 = s0 * s5 - s2 * s2; val i4 = s1 * s2 - s0 * s4; val i5 = s0 * s3 - s1 * s1
            val whole = s0 * i0 + s1 * i1 + s2 * i2
            a[0][i] = (i0 * c0 + i1 * c1 + i2 * c2) / whole; a[1][i] = (i1 * c0 + i3 * c1 + i4 * c2) / whole; a[2][i] = (i2 * c0 + i4 * c1 + i5 * c2) / whole
            b[i] = mm[i] - a[0][i] * x - a[1][i] * y - a[2][i] * z
        }
        val fa = Array(3) { box(a[it]) }; val fb = box(b)
        check()
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val my = ((y + 0.5f) * mh / h - 0.5f).coerceIn(0f, mh - 1f)
            for (x in 0 until w) {
                val mx = ((x + 0.5f) * mw / w - 0.5f).coerceIn(0f, mw - 1f)
                // Far from the edge nothing is in question.
                val sure = mix(mw, mh, mx, my) { mm[it] }
                val c = px[y * w + x]
                out[y * w + x] = if (sure > 0.995f) 1f else if (sure < 0.005f) 0f else {
                    val v = mix(mw, mh, mx, my) { fa[0][it] } * (c shr 16 and 255) / 255f + mix(mw, mh, mx, my) { fa[1][it] } * (c shr 8 and 255) / 255f + mix(mw, mh, mx, my) { fa[2][it] } * (c and 255) / 255f + mix(mw, mh, mx, my) { fb[it] }
                    ((v - 0.12f) / 0.76f).coerceIn(0f, 1f)
                }
            }
        }
        return out
    }

    private inline fun mix(w: Int, h: Int, x: Float, y: Float, v: (Int) -> Float): Float {
        val x0 = x.toInt(); val y0 = y.toInt(); val x1 = min(w - 1, x0 + 1); val y1 = min(h - 1, y0 + 1); val dx = x - x0; val dy = y - y0
        return (v(y0 * w + x0) * (1 - dx) + v(y0 * w + x1) * dx) * (1 - dy) + (v(y1 * w + x0) * (1 - dx) + v(y1 * w + x1) * dx) * dy
    }

    /** The mean of the square around each place. */
    private fun blur(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val mid = FloatArray(a.size); val out = FloatArray(a.size)
        for (y in 0 until h) { var s = 0.0; var n = 0; for (x in 0 until min(w, r)) { s += a[y * w + x]; n++ }; for (x in 0 until w) { if (x + r < w) { s += a[y * w + x + r]; n++ }; if (x - r - 1 >= 0) { s -= a[y * w + x - r - 1]; n-- }; mid[y * w + x] = (s / n).toFloat() } }
        for (x in 0 until w) { var s = 0.0; var n = 0; for (y in 0 until min(h, r)) { s += mid[y * w + x]; n++ }; for (y in 0 until h) { if (y + r < h) { s += mid[(y + r) * w + x]; n++ }; if (y - r - 1 >= 0) { s -= mid[(y - r - 1) * w + x]; n-- }; out[y * w + x] = (s / n).toFloat() } }
        return out
    }

    /** The picture with what is behind made see-through. Half-clear pixels take the colour of the solid ones beside them, so no rim of the old background shines through. */
    fun lift(px: IntArray, w: Int, h: Int, mask: FloatArray): IntArray {
        val r = max(3, max(w, h) / 220)
        val solid = FloatArray(px.size) { if (mask[it] > 0.97f) 1f else 0f }
        val near = blur(solid, w, h, r)
        val parts = intArrayOf(16, 8, 0).map { at -> blur(FloatArray(px.size) { solid[it] * (px[it] shr at and 255) }, w, h, r) }
        return IntArray(px.size) { i ->
            val old = px[i]; val m = mask[i]
            val alpha = ((old ushr 24) * m + 0.5f).toInt()
            if (m >= 0.97f || alpha == 0 || near[i] < 0.01f) (old and 0xFFFFFF) or (alpha shl 24) else {
                val own = m * m
                fun tone(j: Int, at: Int) = ((old shr at and 255) * own + parts[j][i] / near[i] * (1 - own)).toInt().coerceIn(0, 255)
                alpha shl 24 or (tone(0, 16) shl 16) or (tone(1, 8) shl 8) or tone(2, 0)
            }
        }
    }
}
