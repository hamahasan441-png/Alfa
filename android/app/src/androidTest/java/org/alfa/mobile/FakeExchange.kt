package org.alfa.mobile

import java.io.File
import java.io.IOException
import java.util.Random
import kotlin.math.sin
import org.alfa.mobile.trading.Exchange
import org.alfa.mobile.trading.Sent

/** An exchange whose prices rise and fall in turns, so that following them pays. now can be moved on. */
internal class FakeExchange(var now: Long = 1_798_902_000_000L + 1_200_000L) {
    var off = false
    val asked = java.util.Collections.synchronizedList(ArrayList<String>())
    private val steps = mapOf("15m" to 900_000L, "1h" to 3_600_000L, "4h" to 14_400_000L, "1d" to 86_400_000L)
    private val rows = HashMap<String, List<Pair<Long, String>>>()

    /** 12,000 candles of which the last ones lie ahead of now. */
    private fun rows(market: String, step: Long) = synchronized(rows) { rows.getOrPut("$market$step") {
        val rng = Random(market.hashCode().toLong()); var close = 100.0
        val begin = 1_798_902_000_000L / step * step - 11_000 * step
        List(12_000) { i ->
            val open = close
            close *= 1 + (if (sin(i * Math.PI / 60) > 0) 0.0035 else -0.0033) + rng.nextGaussian() * 0.006
            val t = begin + i * step
            t to """[$t,"$open","${maxOf(open, close) * 1.001}","${minOf(open, close) * 0.999}","$close","${80 + rng.nextInt(90)}",${t + step - 1},"1",2,"1","1","0"]"""
        }
    } }

    fun exchange(dir: File) = Exchange(dir, { now }) { url ->
        asked += url
        if (off) throw IOException("no network")
        fun q(k: String) = Regex("[?&]$k=([^&]+)").find(url)?.groupValues?.get(1)
        val market = q("symbol")!!
        if (market.startsWith("NOPE")) Sent(400, "", now)
        else if ("ticker" in url) Sent(200, """{"symbol":"$market","price":"101.5"}""", now)
        else {
            val all = rows(market, steps.getValue(q("interval")!!)).filter { (t, _) -> t <= now && t <= (q("endTime")?.toLong() ?: Long.MAX_VALUE) && t >= (q("startTime")?.toLong() ?: 0) }
            val limit = q("limit")!!.toInt()
            Sent(200, (if (q("startTime") != null) all.take(limit) else all.takeLast(limit)).joinToString(",", "[", "]") { it.second }, now)
        }
    }
}
