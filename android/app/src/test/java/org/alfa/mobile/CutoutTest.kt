package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.hypot

class CutoutTest {
    private val w = 600; private val h = 400
    private fun rgb(r: Int, g: Int, b: Int) = 255 shl 24 or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    /** A cup before a wall that is uneven in light and noisy: its handle has an opening through which one sees the wall. */
    private fun inCup(x: Int, y: Int) = x in 200..340 && y in 120..300 || hypot(x - 350.0, y - 210.0) in 38.0..62.0
    private fun scene(seed: Long = 1): IntArray { val r = Random(seed); return IntArray(w * h) { i -> val x = i % w; val y = i / w; val n = (r.nextGaussian() * 9).toInt()
        if (inCup(x, y)) (if (y < 200) rgb(190 + n, 50 + n + (x - 200) / 6, 40 + n) else rgb(235 + n, 205 + n, 60 + n)) else rgb(70 + x / 8 + n, 110 + y / 7 + n, 130 + x / 10 + n) } }
    private fun wrong(mask: FloatArray) = mask.indices.sumOf { i -> abs(mask[i] - if (inCup(i % w, i / w)) 1f else 0f).toDouble() } / (w * h)

    @Test fun findsWhatStandsInFront() {
        for (seed in 1L..3L) {
            val mask = Cutout.mask(scene(seed), w, h, intArrayOf(170, 90, 440, 330), goes = intArrayOf(358, 210))!!
            assertTrue("${wrong(mask)}", wrong(mask) < 0.015)
            assertEquals("the wall through the handle", 0f, mask[210 * w + 358], 0.05f)
            assertEquals(1f, mask[150 * w + 270], 0.01f)
            assertEquals(0f, mask[20 * w + 20], 0f)
        }
        // Without a frame the picture's own edge is taken for background.
        assertTrue(wrong(Cutout.mask(scene(), w, h, intArrayOf(0, 0, w, h))!!) < 0.02)
    }

    @Test fun isToldWhatStaysAndWhatGoes() {
        // A ball in the colour of the cup lies beside it, and the frame holds both.
        fun ball(x: Int, y: Int) = hypot(x - 480.0, y - 200.0) < 40
        val px = scene().also { for (i in it.indices) if (ball(i % w, i / w)) it[i] = rgb(190 + i % 7, 60, 45) }
        fun share(m: FloatArray) = m.indices.filter { ball(it % w, it / w) }.map { m[it] }.average()
        val frame = intArrayOf(170, 90, 540, 330)
        assertTrue(share(Cutout.mask(px, w, h, frame)!!) > 0.9)
        assertTrue(share(Cutout.mask(px, w, h, frame, goes = intArrayOf(465, 190, 480, 200, 495, 210, 480, 175, 480, 225))!!) < 0.1)
        // What stands in front may reach the edge of the picture once it is shown what is behind.
        val half = IntArray(w * h) { i -> if (i % w < 300) rgb(200 + i % 5, 80, 40) else rgb(60, 90 + i % 5, 160) }
        val m = Cutout.mask(half, w, h, intArrayOf(0, 0, w, h), stays = intArrayOf(100, 200), goes = intArrayOf(500, 200))!!
        assertEquals(1f, m[200 * w], 0.01f); assertEquals(0f, m[200 * w + 599], 0.01f); assertEquals(0.5, m.average(), 0.01)
    }

    @Test fun leavesNoRimOfTheOldBackground() {
        // Blue wall, orange disc, and an edge in which both are mixed, as a camera makes it.
        val px = IntArray(w * h) { i -> val a = ((120 - hypot(i % w - 300.0, i / w - 200.0)) / 4 + 0.5).coerceIn(0.0, 1.0); rgb((240 * a + 20 * (1 - a)).toInt(), (140 * a + 60 * (1 - a)).toInt(), (30 * a + 220 * (1 - a)).toInt()) }
        val out = Cutout.lift(px, w, h, Cutout.mask(px, w, h, intArrayOf(150, 60, 450, 340))!!)
        val seen = out.filter { it ushr 24 > 60 }
        assertTrue(seen.size in 40_000..50_000)
        assertTrue("blue rim", seen.count { (it and 255) > 130 } < seen.size / 200)
        assertEquals(0, out[0] ushr 24)
    }

    @Test fun saysWhenThereIsNothing() {
        assertNull(Cutout.mask(IntArray(100 * 100) { rgb(90, 90, 90) }, 100, 100, intArrayOf(0, 0, 100, 100))?.takeIf { m -> m.any { it > 0.5f } && m.any { it < 0.5f } })
        for ((a, b) in listOf(16 to 900, 900 to 16, 20 to 20)) { val r = Random(3); Cutout.mask(IntArray(a * b) { r.nextInt() or (255 shl 24) }, a, b, intArrayOf(2, 2, a - 2, b - 2)) }
        // Someone who stops the work does not wait for its end.
        var asked = 0
        assertThrows(Stopped::class.java) { Cutout.mask(scene(), w, h, intArrayOf(170, 90, 440, 330), check = { if (++asked == 2) throw Stopped() }) }
    }
}
