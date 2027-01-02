package org.alfa.mobile.trading

import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** What the exchange answered, and its own clock. */
internal class Sent(val code: Int, val body: String, val date: Long, /** Seconds it asks to be left alone. */ val rest: Long = 0)

/** The exchange wants fewer questions. Asking on would only make it longer. */
internal class Resting(val seconds: Long) : IOException("the exchange asks for a pause of $seconds seconds")

/** filled: candles the exchange does not have, because it stood still. They are flat and without volume, so nothing is traded in them. */
internal class History(val bars: List<Bar>, /** The candle that is still changing. */ val now: Bar?, val filled: Int)

/**
 * Public candles of the Binance spot market, and nothing else: no account, no key, no order.
 * Follows SpotHistory, with more markets, more intervals and a longer past.
 */
internal class Exchange(private val dir: File, private val clock: () -> Long = System::currentTimeMillis, private val get: (String) -> Sent = ::fetch) {
    @Volatile private var quiet = 0L

    /** The newest count closed candles. Kept until the next one closes, so that trying ten rules asks once. */
    fun history(symbol: String, interval: String, count: Int, halt: () -> Unit = {}): History {
        val step = step(interval)
        val name = name(symbol)
        require(count in 2..CandleData.MAX)
        val file = File(dir, "$name-$interval.csv")
        synchronized(locks.getOrPut(file.path) { Any() }) {
            kept(file)?.let { old -> if (clock() < old.last().time + 2 * step + SETTLE && old.size >= count) return History(old.takeLast(count), null, old.takeLast(count).count { it.volume == 0.0 && it.high == it.low }) }
            val all = ArrayDeque<Bar>(); var now: Bar? = null
            var until: Long? = null
            // One more, because the newest is usually still changing.
            while (all.size < count) {
                halt()
                val asked = minOf(PAGE, count - all.size + 1)
                val (closed, open) = page(name, interval, step, asked, if (until == null) "" else "&endTime=$until")
                if (until == null) now = open
                if (closed.isEmpty()) break
                if (all.isNotEmpty() && closed.last().time >= all.first().time) throw IOException("the exchange sent the same candles twice")
                closed.asReversed().forEach { all.addFirst(it) }
                until = all.first().time - 1
                // Fewer than were asked for: this is where the market began.
                if (closed.size + (if (open == null) 0 else 1) < asked) break
            }
            val (bars, _) = bridged(all.toList(), step)
            val kept = bars.takeLast(count)
            if (kept.size >= CandleData.MIN) { dir.mkdirs(); org.alfa.mobile.replace(file, csv(kept)) }
            return History(kept, now, kept.count { it.volume == 0.0 && it.high == it.low })
        }
    }

    /** Several markets at the same time. */
    fun tapes(symbols: List<String>, interval: String, count: Int, halt: () -> Unit = {}): List<Pair<Tape, Int>> {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(symbols.size)
        try {
            return symbols.map { s -> name(s) to pool.submit(java.util.concurrent.Callable { history(s, interval, count, halt) }) }.map { (name, f) ->
                val h = try { f.get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
                if (h.bars.size < Proving.LEAST) throw BadRule("$name has ${h.bars.size} candles of $interval. At least ${Proving.LEAST} are needed.")
                Tape(name, h.bars) to h.filled
            }
        } finally { pool.shutdownNow() }
    }

    /** What came after last, up to the candle that is still changing. */
    fun after(last: Bar, symbol: String, interval: String, halt: () -> Unit = {}): History {
        val step = step(interval)
        val all = arrayListOf(last)
        while (true) {
            halt()
            val (closed, open) = page(name(symbol), interval, step, PAGE, "&startTime=${all.last().time + 1}")
            if (closed.isNotEmpty() && closed.first().time <= all.last().time) throw IOException("the exchange sent candles that were not asked for")
            all += closed
            if (closed.size < PAGE - 1 || all.size > CandleData.MAX) {
                val (bars, filled) = bridged(if (open == null) all else all + open, step)
                return History((if (open == null) bars else bars.dropLast(1)).drop(1), open, filled)
            }
        }
    }

    fun price(symbol: String): Double {
        val o = JsonParser.parseString(answer("ticker/price?symbol=${name(symbol)}", symbol).body).asJsonObject
        return o["price"].asString.toDouble().also { require(it.isFinite() && it > 0) }
    }

    private fun page(symbol: String, interval: String, step: Long, limit: Int, rest: String): Pair<List<Bar>, Bar?> {
        val start = clock()
        val page = answer("klines?symbol=$symbol&interval=$interval&limit=$limit$rest", symbol)
        // A fast clock of the phone must not take the candle that is still changing for a closed one.
        val asOf = minOf(start, page.date)
        if (asOf <= 0) throw IOException("the exchange did not say what time it is")
        return try { candles(page.body, asOf, step) } catch (e: IOException) { throw e } catch (e: RuntimeException) { throw IOException("the exchange sent something that is not a list of candles") }
    }

    private fun answer(path: String, symbol: String): Sent {
        val left = (quiet - clock() + 999) / 1000
        if (left > 0) throw Resting(left)
        val page = get("https://data-api.binance.vision/api/v3/$path")
        if (page.code == 429 || page.code == 418) { val s = page.rest.coerceIn(60, 86_400); quiet = clock() + s * 1000; throw Resting(s) }
        if (page.code == 400 || page.code == 404) throw IOException("there is no market $symbol on Binance spot; write it like BTCUSDT")
        if (page.code != 200) throw IOException("the exchange answered with HTTP ${page.code}")
        return page
    }

    private fun kept(file: File) = runCatching { CandleData.parse(file.readText()) }.getOrNull()

    companion object {
        private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()
        private const val PAGE = 1_000
        private const val SETTLE = 1_000L
        /** More than this is not a pause but another past. */
        private const val PAUSE = 1_000L
        val STEPS = linkedMapOf("15m" to 900_000L, "1h" to 3_600_000L, "4h" to 14_400_000L, "1d" to 86_400_000L)
        /** Markets that are offered by name. Any other spot market can be written. */
        val MARKETS = listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "PAXGUSDT", "EURUSDT")
        fun step(interval: String) = STEPS[interval] ?: throw BadRule("Choose one of these intervals: ${STEPS.keys.joinToString()}.")
        fun name(symbol: String): String {
            val s = symbol.trim().uppercase().replace("/", "").replace("-", "")
            if (!Regex("[A-Z0-9]{5,20}").matches(s)) throw BadRule("Write a market like BTCUSDT, not: ${symbol.take(30)}")
            return s
        }

        fun csv(bars: List<Bar>) = buildString { append(CandleData.HEADER); for (b in bars) append("\n${b.time},${b.open},${b.high},${b.low},${b.close},${b.volume}") }

        /** Puts flat candles where the exchange has none. Cut off where too many are missing. */
        fun bridged(bars: List<Bar>, step: Long): Pair<List<Bar>, Int> {
            val out = ArrayList<Bar>(bars.size); var filled = 0
            for (b in bars) {
                out.lastOrNull()?.let { l ->
                    val missing = (b.time - l.time) / step - 1
                    require(missing >= 0)
                    if (missing > PAUSE) { out.clear(); filled = 0 } else for (k in 1..missing) { out += Bar(l.time + k * step, l.close, l.close, l.close, l.close, 0.0); filled++ }
                }
                out += b
            }
            return out to filled
        }

        /** Closed candles in order, and the one that is still changing. */
        fun candles(body: String, asOf: Long, step: Long): Pair<List<Bar>, Bar?> {
            require(body.length <= CandleData.MAX_BYTES)
            val out = ArrayList<Bar>(); var changing: Bar? = null
            JsonReader(body.reader()).use { r ->
                r.setStrictness(Strictness.STRICT)
                fun time(): Long { require(r.peek() == JsonToken.NUMBER); return r.nextLong() }
                fun number() = r.nextString().also { require(it.length <= 40) }.toDouble().also { require(it.isFinite() && it in 0.0..1e20) }
                r.beginArray()
                while (r.hasNext()) {
                    require(out.size < PAGE)
                    r.beginArray()
                    val open = time()
                    require(open % step == 0L && open <= asOf && (out.isEmpty() || open > out.last().time))
                    val b = Bar(open, number(), number(), number(), number(), number())
                    require(b.low > 0 && b.open in b.low..b.high && b.close in b.low..b.high)
                    require(time() == open + step - 1)
                    repeat(5) { number() }
                    r.endArray()
                    if (open + step + SETTLE <= asOf) out += b else if (changing == null) changing = b
                }
                r.endArray()
                require(r.peek() == JsonToken.END_DOCUMENT)
            }
            return out to changing
        }

        private fun fetch(url: String): Sent {
            check(org.alfa.mobile.CONNECTED)
            val c = URL(url).openConnection() as HttpsURLConnection
            try {
                c.instanceFollowRedirects = false; c.useCaches = false
                c.connectTimeout = 8_000; c.readTimeout = 15_000
                c.setRequestProperty("Accept", "application/json")
                val code = c.responseCode
                return Sent(code, if (code == 200) c.inputStream.use { CandleData.read(it) } else "", c.date, c.getHeaderField("Retry-After")?.trim()?.toLongOrNull() ?: 0)
            } finally { c.disconnect() }
        }
    }
}
