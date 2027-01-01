package org.alfa.mobile.trading

import java.io.InputStream
import java.time.Instant
import kotlin.math.*

/** Only settled bars in a single, regular UTC time series. Input never contains an order or script. */
internal object CandleData {
    const val MIN = 32
    const val MAX = 10_000
    const val MAX_BYTES = 2 * 1024 * 1024
    const val HEADER = "timestamp,open,high,low,close,volume"
    private const val HOUR = 3_600_000L

    enum class Problem { HEADER, TIME, VALUES, INTERVAL, SIZE, COUNT, ENCODING }
    class Invalid(val problem: Problem, val row: Int = 0) : IllegalArgumentException("$problem at row $row")

    fun read(input: InputStream): String {
        val buffer = ByteArray(MAX_BYTES + 1)
        var at = 0
        while (at < buffer.size) {
            val n = input.read(buffer, at, buffer.size - at)
            if (n < 0) break
            if (n == 0) throw Invalid(Problem.ENCODING)
            at += n
        }
        if (at > MAX_BYTES) throw Invalid(Problem.SIZE)
        return try { buffer.decodeToString(0, at, throwOnInvalidSequence = true) }
        catch (_: java.nio.charset.CharacterCodingException) { throw Invalid(Problem.ENCODING) }
    }

    private fun epoch(s: String, line: Int): Long {
        val t = when {
            s.length == 10 && s.all { it in '0'..'9' } -> s.toLong() * 1000L
            s.length == 13 && s.all { it in '0'..'9' } -> s.toLong()
            else -> try { Instant.parse(s).toEpochMilli() } catch (_: Exception) { throw Invalid(Problem.TIME, line) }
        }
        if (t !in 0L..253402300799999L) throw Invalid(Problem.TIME, line)
        return t
    }

    fun parse(csv: String): List<Bar> {
        if (csv.length > MAX_BYTES) throw Invalid(Problem.SIZE)
        val rows = csv.removePrefix("\uFEFF").trimEnd().lineSequence().iterator()
        fun cells(s: String) = s.split(',', limit = 7).map { it.trim().removeSurrounding("\"") }
        val head = cells(rows.next()).map { it.lowercase() }
        if (head.first() !in listOf("timestamp", "time", "open_time") ||
            head.drop(1) != HEADER.split(',').drop(1)) throw Invalid(Problem.HEADER, 1)
        val bars = ArrayList<Bar>()
        while (rows.hasNext()) {
            val line = bars.size + 2
            if (bars.size == MAX) throw Invalid(Problem.COUNT, line)
            val cols = cells(rows.next())
            if (cols.size != 6) throw Invalid(Problem.VALUES, line)
            fun value(i: Int): Double = cols[i].takeIf { it.length <= 40 }
                ?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1e20 }
                ?: throw Invalid(Problem.VALUES, line)
            val b = Bar(epoch(cols[0], line), value(1), value(2), value(3), value(4), value(5))
            if (b.low < 1e-15 || b.open !in b.low..b.high || b.close !in b.low..b.high) throw Invalid(Problem.VALUES, line)
            if (bars.isNotEmpty()) {
                val span = b.time - bars.last().time
                if (span < 1000L || bars.size > 1 && span != bars[1].time - bars[0].time)
                    throw Invalid(Problem.INTERVAL, line)
            }
            bars.add(b)
        }
        if (bars.size < MIN) throw Invalid(Problem.COUNT)
        return bars
    }

    /** Reproducible, entirely artificial data. It is labelled as such in every export. */
    fun sample(): List<Bar> {
        val rng = java.util.Random(801L)
        var close = 100.0
        return List(480) { i ->
            val open = close
            close = open * (1 + sin(i / 9.0) * 0.003 + rng.nextGaussian() * 0.006)
            Bar(1_735_689_600_000L + i * HOUR, open, max(open, close) * (1 + rng.nextDouble() * 0.008),
                min(open, close) * (1 - rng.nextDouble() * 0.008), close, 80 + rng.nextDouble() * 150)
        }
    }
}
