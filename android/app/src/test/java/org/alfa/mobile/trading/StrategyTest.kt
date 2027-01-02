package org.alfa.mobile.trading

import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

/** Written rules, walking forward, the exchange and the accounts with pretend money. */
class StrategyTest {
    private val hour = 3_600_000L
    private val t0 = 1_735_689_600_000L

    private fun bars(n: Int, seed: Long = 1, drift: (Int) -> Double = { 0.0 }): List<Bar> {
        val rng = Random(seed); var close = 100.0
        return List(n) { i ->
            val open = close
            close = open * (1 + drift(i) + rng.nextGaussian() * 0.006)
            Bar(t0 + i * hour, open, max(open, close) * (1 + rng.nextDouble() * 0.003), min(open, close) * (1 - rng.nextDouble() * 0.003), close, 80 + rng.nextDouble() * 150)
        }
    }
    private fun flat(vararg closes: Double) = closes.mapIndexed { i, c -> Bar(t0 + i * hour, c, c, c, c, 1.0) }
    private fun on(rule: String, bars: List<Bar>, vararg p: Pair<String, Double>) = Rule.condition(rule).on(Setting(Series(bars), p.toMap()))
    private fun refused(say: String, work: () -> Unit) { val e = assertThrows(BadRule::class.java) { work() }; assertTrue(e.message, say in e.message!!) }

    @Test fun rulesMeanWhatTheySay() {
        val b = flat(1.0, 2.0, 3.0, 4.0, 3.0, 2.0)
        fun hits(r: String, vararg p: Pair<String, Double>) = on(r, b, *p).withIndex().filter { it.value == 1.0 }.map { it.index }
        assertEquals(listOf(2, 3, 4), hits("close > 2"))
        assertEquals(listOf(2, 3, 4), hits("close >= 3"))
        assertEquals(listOf(2), hits("close crosses above 2"))
        assertEquals(listOf(5), hits("close crosses below 2.5"))
        assertEquals(listOf(1, 2, 3), hits("close > close[1]"))
        assertEquals(listOf(4, 5), hits("close < close[1]"))
        assertEquals(listOf(0, 5, 1).sorted(), hits("not close > 2"))
        // and binds closer than or, and brackets change it.
        assertEquals(listOf(0, 3), hits("close < 2 or close > 3 and close > 1"))
        assertEquals(listOf(3), hits("(close < 2 or close > 3) and close > 1"))
        assertEquals(listOf(2, 3, 4), hits("close - 1 * 2 > n", "n" to 0.0))
        // (1+2+3)/3 = 2, then 3, 10/3, 3
        assertEquals(listOf(2, 3), hits("close > sma(3)"))
        // The highest of the two candles before, never the candle itself.
        assertEquals(listOf(2, 3), hits("close > highest(2)"))
        assertEquals(listOf(5), hits("close < lowest(2)"))
        assertEquals((0..5).toList(), hits("weekday >= 3 and weekday <= 3"))
        assertEquals(listOf(5), hits("hour > 4"))
    }

    @Test fun valuesAgreeWithTheKnownFormulas() {
        val b = bars(300)
        val s = Setting(Series(b), emptyMap())
        fun value(f: String) = Rule.condition("$f > 0").let { _ -> probe(f, s) }
        val closes = b.map { it.close }
        // RSI after Wilder, worked out here on its own.
        var up = (1..14).sumOf { max(0.0, closes[it] - closes[it - 1]) } / 14; var down = (1..14).sumOf { max(0.0, closes[it - 1] - closes[it]) } / 14
        for (i in 15 until 300) { val d = closes[i] - closes[i - 1]; up = (up * 13 + max(0.0, d)) / 14; down = (down * 13 + max(0.0, -d)) / 14 }
        assertEquals(100 - 100 / (1 + up / down), value("rsi(14)"), 1e-9)
        val m = closes.takeLast(20).average(); val d = kotlin.math.sqrt(closes.takeLast(20).sumOf { (it - m) * (it - m) } / 20)
        assertEquals(m + 2 * d, value("upper(20, 2)"), 1e-9); assertEquals(m - 2 * d, value("lower(20)"), 1e-9)
        assertEquals((closes[299] / closes[289] - 1) * 100, value("change(10)"), 1e-9)
        val hi = b.takeLast(14).maxOf { it.high }; val lo = b.takeLast(14).minOf { it.low }
        assertEquals((closes[299] - lo) / (hi - lo) * 100, value("stoch(14)"), 1e-9)
        assertEquals(value("ema(12)") - value("ema(26)"), value("macd(12, 26)"), 1e-9)
        assertEquals(b.takeLast(5).map { it.volume }.average(), value("sma(volume, 5)"), 1e-9)
    }
    /** The last value of a number, found by halving between conditions. */
    private fun probe(f: String, s: Setting): Double {
        var lo = -1e5; var hi = 1e5
        repeat(80) { val mid = (lo + hi) / 2; val t = String.format(java.util.Locale.ROOT, "%.15f", abs(mid)); if (Rule.condition("$f > ${if (mid < 0) "-" else ""}$t").on(s).last() == 1.0) lo = mid else hi = mid }
        return lo
    }

    @Test fun nothingLooksAhead() {
        val all = bars(260, 7)
        for (rule in listOf("close > sma(20)", "ema(9) crosses above ema(21)", "rsi(14) > 50", "close > highest(20)", "close < lowest(15)", "atr(14) > 1", "close > upper(20, 1)", "stoch(14) > 50", "macd(12, 26) > macd_signal(12, 26, 9)", "change(5) > 0", "std(10) > std(10)[3]", "sma(rsi(14), 5) > 50", "volume > ema(volume, 10)")) {
            val whole = on(rule, all)
            assertTrue(rule, whole.any { it == 1.0 } && whole.any { it == 0.0 })
            for (n in listOf(30, 77, 200)) assertArrayEquals("$rule at $n", whole.copyOf(n), on(rule, all.take(n)), 0.0)
        }
    }

    @Test fun aMissingValueIsNeitherTrueNorFalse() {
        val b = bars(60)
        val a = on("close > sma(50)", b); val not = on("not close > sma(50)", b)
        assertTrue((0 until 49).all { a[it].isNaN() && not[it].isNaN() })
        assertTrue((49 until 60).all { a[it] + not[it] == 1.0 })
        assertTrue(on("close / (close - close) > 0", b).all { it.isNaN() })
    }

    @Test fun mistakesAreExplained() {
        refused("sma(20)") { Rule.condition("close > sma()") }
        refused("no function foo") { Rule.condition("foo(3) > 1") }
        refused("A condition is needed") { Rule.condition("close + 1") }
        refused("at the end") { Rule.condition("close >") }
        refused("crosses above") { Rule.condition("close crosses 3") }
        refused("not understood") { Rule.condition("close > 3; rm") }
        refused("cannot be used as a number") { Rule.condition("(close > 3) + 1 > 2") }
        refused("brackets") { Rule.condition("(".repeat(50) + "close > 1") }
        refused("whole number") { on("close > sma(2.5)", bars(20)) }
        refused("400") { Rule.condition("close > 1 and ".repeat(40) + "close > 1") }
        refused("fixed or named") { Rule.condition("close > sma(close, volume)") }
        refused("not known") { Strategist(Recipe("a", "close > sma(n)")) }
        refused("no rule uses it") { Strategist(Recipe("a", "close > 1", params = mapOf("n" to listOf(1.0)))) }
        refused("At most 60") { Strategist(Recipe("a", "close > sma(n) and close > sma(m)", params = mapOf("n" to List(8) { it + 2.0 }, "m" to List(8) { it + 2.0 }))) }
        refused("2%") { Strategist(Recipe("a", "close > 1", stop = "2")) }
        refused("when to enter") { Strategist(Recipe("a", "")) }
        refused("cannot be the name") { Strategist(Recipe("a", "close > 1", params = mapOf("rsi" to listOf(1.0)))) }
        Floor.READY.forEach { Strategist(it) }
    }

    @Test fun entriesAndExitsAreAtTheNextOpen() {
        // Signal at the close of 2, in at the open of 3; the exit signal is at 4, out at the open of 5.
        val b = listOf(10.0 to 10.0, 10.0 to 10.0, 10.0 to 12.0, 13.0 to 13.0, 13.0 to 9.9, 9.5 to 9.5, 9.5 to 9.5).mapIndexed { i, (o, c) -> Bar(t0 + i * hour, o, max(o, c), min(o, c), c, 1.0) }
        val plan = Strategist(Recipe("a", "close crosses above 11", exit = "close < 10", stop = "40%")).plan(Series(b), emptyMap())
        val slot = FoxSlot(b, TradeConfig(feeBps = 0.0, slippageBps = 0.0), 0, plan)
        for (i in b.indices) slot.step(i)
        val f = slot.closed.single()
        assertEquals(listOf(3, 5), listOf(f.entryIndex, f.exitIndex)); assertEquals(13.0, f.entry, 0.0); assertEquals(9.5, f.exit, 0.0); assertEquals("EXIT", f.reason)
    }

    @Test fun aSignalForTheOtherSideTurnsThePosition() {
        val b = bars(400, 3)
        val r = Recipe("a", "close crosses above sma(20)", short = "close crosses below sma(20)", stop = "40%")
        val slot = FoxSlot(b, TradeConfig(), 0, Strategist(r).plan(Series(b), emptyMap()))
        for (i in b.indices) slot.step(i)
        assertTrue(slot.closed.size > 10)
        for ((x, y) in slot.closed.zipWithNext()) { assertEquals(x.exitIndex, y.entryIndex); assertEquals(-x.side, y.side) }
    }

    private val cross = Recipe("Averages", "ema(fast) crosses above ema(slow)", exit = "ema(fast) crosses below ema(slow)", stop = "3 atr", params = mapOf("fast" to listOf(5.0, 10.0), "slow" to listOf(20.0, 40.0)))

    @Test fun eachStepOfTheWalkKnowsOnlyThePast() {
        val b = bars(2000, 11)
        val one = Proving.run(Strategist(cross), listOf(Tape("X", b)), TradeConfig(), 1).walks.single()
        assertEquals(6, one.folds.size)
        assertEquals(b[1600].time, one.until); assertEquals(one.folds.first().from, one.from)
        one.folds.zipWithNext { x, y -> assertEquals(x.until, y.from) }
        // Everything after the fourth step becomes something else. The steps before it must not notice.
        val cut = b.indexOfFirst { it.time == one.folds[3].until }
        val other = b.take(cut) + bars(2000, 99).drop(cut).map { it.copy(open = it.open * 3, high = it.high * 3, low = it.low * 3, close = it.close * 3) }
        val two = Proving.run(Strategist(cross), listOf(Tape("X", other)), TradeConfig(), 1).walks.single()
        assertEquals(one.folds.take(4), two.folds.take(4))
        assertNotEquals(one.folds.drop(4), two.folds.drop(4))
        // The steps follow one another with the same money.
        assertEquals(one.walked.returnPct, (one.folds.fold(1.0) { m, f -> m * (1 + f.earnedPct / 100) } - 1) * 100, 1e-6)
        assertEquals(one.walked.trades, one.folds.sumOf { it.trades })
        assertTrue(one.costly.returnPct < one.walked.returnPct || one.walked.trades == 0)
    }

    @Test fun luckIsNotCalledAStrategy() {
        // Prices without any pattern: nothing may be found in them, however often it is tried.
        for (seed in 1L..12L) for (r in Floor.READY) {
            val t = Proving.run(Strategist(r), List(3) { Tape("R$it", bars(3000, seed * 100 + it)) }, TradeConfig(), 5)
            assertNotEquals("${r.name} $seed", Verdict.PROMISING, t.verdict)
        }
    }

    /** Rises and falls in turns of 60 candles, so that following them pays. */
    private fun waves(n: Int, seed: Long) = bars(n, seed) { i -> if (sin(i * Math.PI / 60) > 0) 0.0035 else -0.0033 }

    @Test fun aRealPatternIsFoundAndTheLastFifthIsOpenedOnlyThen() {
        val r = Recipe("Follow", "close crosses above sma(n)", short = "close crosses below sma(n)", stop = "6%", params = mapOf("n" to listOf(10.0, 20.0, 30.0)))
        val t = Proving.run(Strategist(r), List(3) { Tape("W$it", waves(9000, 5L + it)) }, TradeConfig(riskPct = 2.0), 3)
        assertEquals(t.say(), Verdict.PROMISING, t.verdict)
        assertTrue(t.walks.all { it.last != null }); assertEquals(true, t.checks[Gauge.LAST])
        // After very many tries the same result could be luck, which is a lack of proof and not a failure.
        val late = Proving.run(Strategist(r), List(3) { Tape("W$it", waves(9000, 5L + it)) }, TradeConfig(riskPct = 2.0), 100_000_000)
        if (late.checks[Gauge.LUCK] == false) assertEquals(Verdict.THIN, late.verdict)
        // One market alone is not enough, and then the newest candles stay closed.
        val alone = Proving.run(Strategist(r), listOf(Tape("W", waves(9000, 5))), TradeConfig(riskPct = 2.0), 3)
        assertEquals(Verdict.THIN, alone.verdict); assertNull(alone.walks.single().last); assertNull(alone.checks[Gauge.MARKETS])
        val lost = Proving.run(Strategist(cross), List(3) { Tape("R$it", bars(4000, 40L + it)) }, TradeConfig(), 3)
        assertEquals(Verdict.REJECTED, lost.verdict); assertTrue(lost.walks.all { it.last == null })
    }

    @Test fun moreTriesAskForMore() {
        assertEquals(1.645, Proving.bar(1), 0.001); assertEquals(2.576, Proving.bar(10), 0.001); assertEquals(3.291, Proving.bar(100), 0.001)
        assertEquals(0.0, Proving.strength(listOf(0.1)), 0.0)
    }

    // The exchange, played by a list.
    private inner class Fake(val bars: List<Bar>, var now: Long, val step: Long = hour) {
        val asked = ArrayList<String>()
        var answer = 200
        val exchange = Exchange(File.createTempFile("exchange", "").let { it.delete(); it.mkdirs(); it }, { now }) { url ->
            asked += url
            fun q(k: String) = Regex("[?&]$k=([^&]+)").find(url)?.groupValues?.get(1)
            if (answer != 200) return@Exchange Sent(answer, "", now, 90)
            if ("ticker" in url) return@Exchange Sent(200, """{"symbol":"BTCUSDT","price":"101.5"}""", now)
            val limit = q("limit")!!.toInt()
            val all = bars.filter { it.time <= now && it.time <= (q("endTime")?.toLong() ?: Long.MAX_VALUE) && it.time >= (q("startTime")?.toLong() ?: 0) }
            Sent(200, (if (q("startTime") != null) all.take(limit) else all.takeLast(limit)).joinToString(",", "[", "]") { """[${it.time},"${it.open}","${it.high}","${it.low}","${it.close}","${it.volume}",${it.time + step - 1},"1",2,"1","1","0"]""" }, now)
        }
    }

    @Test fun aLongPastIsFetchedInPagesOnce() {
        val b = bars(3500)
        val f = Fake(b, b.last().time + hour / 2)
        val h = f.exchange.history("btc/usdt", "1h", 2500)
        assertEquals(b.dropLast(1).takeLast(2500), h.bars); assertEquals(b.last(), h.now); assertEquals(0, h.filled)
        assertEquals(3, f.asked.size); assertTrue(f.asked.all { it.startsWith("https://data-api.binance.vision/api/v3/klines?symbol=BTCUSDT&interval=1h&limit=") })
        assertEquals(h.bars.takeLast(1000), f.exchange.history("BTCUSDT", "1h", 1000).bars); assertEquals(3, f.asked.size)
        // A new candle has closed since.
        f.now += hour
        assertEquals(b.takeLast(1000), f.exchange.history("BTCUSDT", "1h", 1000).bars); assertTrue(f.asked.size > 3)
        // The market is younger than what was asked for.
        val young = Fake(b.take(1500), b[1499].time + hour / 2)
        assertEquals(1499, young.exchange.history("BTCUSDT", "1h", 5000).bars.size); assertEquals(2, young.asked.size)
    }

    @Test fun pausesOfTheExchangeAreFilledAndSaid() {
        val b = bars(900).filterIndexed { i, _ -> i !in 400..402 }
        val h = Fake(b, b.last().time + 2 * hour).exchange.history("BTCUSDT", "1h", 890)
        assertEquals(890, h.bars.size); assertEquals(3, h.filled)
        assertTrue(h.bars.zipWithNext().all { (x, y) -> y.time - x.time == hour })
        CandleData.parse(Exchange.csv(h.bars))
    }

    @Test fun wrongAnswersOfTheExchangeAreRefused() {
        val b = bars(100)
        val f = Fake(b, b.last().time + 2 * hour)
        refused("BTCUSDT") { f.exchange.history("BTC&limit=5", "1h", 50) }
        refused("intervals") { f.exchange.history("BTCUSDT", "7h", 50) }
        f.answer = 400; assertTrue(assertThrows(java.io.IOException::class.java) { f.exchange.history("NOPEUSDT", "1h", 50) }.message!!.contains("no market"))
        f.answer = 451; assertTrue(assertThrows(java.io.IOException::class.java) { f.exchange.history("BTCUSDT", "1h", 50) }.message!!.contains("451"))
        for (bad in listOf("{}", "[[1]]", "[", """[[$t0,"1","2","3","1","1",${t0 + hour - 1},"1",2,"1","1","0"]]""")) assertThrows(bad, Exception::class.java) { Exchange.candles(bad, t0 + 9 * hour, hour) }
        assertEquals(101.5, Fake(b, 1).exchange.price("BTCUSDT"), 0.0)
    }

    @Test fun whenTheExchangeWantsAPauseItIsLeftAlone() {
        val b = bars(100); val f = Fake(b, b.last().time + 2 * hour)
        for (code in listOf(429, 418)) {
            f.answer = code; f.asked.clear()
            repeat(3) { assertThrows(Resting::class.java) { f.exchange.history("BTCUSDT", "1h", 50) } }
            assertThrows(Resting::class.java) { f.exchange.price("ETHUSDT") }
            assertEquals(1, f.asked.size)
            f.answer = 200; f.now += 89_000; assertEquals(1L, assertThrows(Resting::class.java) { f.exchange.price("ETHUSDT") }.seconds)
            f.now += 1_000; assertEquals(101.5, f.exchange.price("ETHUSDT"), 0.0)
        }
    }

    private fun bench(f: Fake) = Floor(File.createTempFile("bench", "").let { it.delete(); it.mkdirs(); it }, f.exchange) { f.now }

    @Test fun theBookKeepsWhatFailedAndCountsIt() {
        val dir = File.createTempFile("book", "").let { it.delete(); it.mkdirs(); it }
        val b = Floor(dir); val tape = listOf(Tape("X", bars(1500)))
        val one = b.test(cross, tape, TradeConfig()); assertEquals(1, one.tries)
        assertEquals(1, b.test(cross.copy(name = "Same under another name"), tape, TradeConfig()).tries)
        assertEquals(2, b.test(cross.copy(name = "Other", stop = "2 atr"), tape, TradeConfig()).tries)
        val again = Floor(dir).trials()
        assertEquals(listOf("Other", "Same under another name"), again.map { it.recipe.name })
        // All of it comes back, apart from the single trades.
        assertEquals(one.copy(recipe = again[1].recipe, walks = one.walks.map { it.copy(gains = emptyList()) }), again[1])
        assertEquals(5, Floor(dir).let { it.test(Floor.READY[0], tape, TradeConfig()).tries.also { _ -> it.forget(it.find(Floor.READY[0].name)!!) } })
        b.forget(b.find("Other")!!); assertEquals(1, b.trials().size); assertEquals(4, b.test(cross.copy(stop = "1 atr"), tape, TradeConfig()).tries)
        File(dir, "book.json").writeText("{"); assertEquals(0, Floor(dir).trials().size); assertTrue(dir.listFiles()!!.any { it.name.endsWith(".broken") })
    }

    @Test fun pretendMoneyFollowsThePricesAfterItBegan() {
        val b = waves(3000, 21)
        val f = Fake(b, b[1500].time + hour / 3)
        val bench = bench(f)
        val r = Recipe("Follow", "close crosses above sma(20)", short = "close crosses below sma(20)", stop = "5%")
        val p = bench.begin(r, "BTCUSDT", "1h", TradeConfig())
        // The candle that is running now is the first that may decide, and the one after it the first that may be traded.
        assertEquals(b[1500].time, p.first)
        val s0 = bench.stand(p); assertEquals(10_000.0, s0.equity, 0.0); assertEquals(0, s0.trades.size); assertNull(s0.position)
        refused("already") { bench.begin(r, "BTCUSDT", "1h", TradeConfig()) }
        // The app is closed for a long time. Nothing is missed, and looking often or once gives the same.
        f.now = b[2800].time + hour / 2
        val s = bench.stand(bench.papers().single())
        assertTrue(s.trades.size > 5); assertTrue(s.trades.all { s.bars[it.entryIndex].time > p.first })
        val often = bench(Fake(b, b[1500].time + hour / 3).also { g -> g.now = b[1500].time + hour / 3 }).let { _ ->
            val g = Fake(b, b[1500].time + hour / 3); val o = bench(g); val q = o.begin(r, "BTCUSDT", "1h", TradeConfig())
            for (i in 1510..2800 step 37) { g.now = b[i].time + hour / 2; o.stand(q) }
            g.now = f.now; o.stand(q)
        }
        assertEquals(often.equity, s.equity, 1e-9); assertEquals(often.trades, s.trades)
        // The same as the test bench says for the same candles.
        val whole = FoxSlot(s.bars, p.config, s.bars.indexOfFirst { it.time == p.first }, Strategist(r).plan(Series(s.bars), emptyMap())).also { x -> for (i in s.bars.indexOfFirst { it.time == p.first } until s.bars.size) x.step(i) }
        assertEquals(whole.equity, s.equity, 0.0)
        val ended = bench.end(p); assertNotNull(ended.ended)
        f.now = b[2990].time
        val after = bench.stand(bench.papers().single()); assertNull(after.position); assertEquals(after.trades.sumOf { it.pnl } + 10_000, after.equity, 1e-6); assertEquals(s.bars.last().time, after.bars.last().time)
        bench.remove(ended); assertTrue(bench.papers().isEmpty())
    }

    @Test fun numbersAreChosenOnceWhenItBegins() {
        val b = waves(4000, 8); val f = Fake(b, b[3000].time + 1)
        val follow = Recipe("Follow", "close crosses above sma(n)", short = "close crosses below sma(n)", stop = "6%", params = mapOf("n" to listOf(10.0, 20.0, 30.0)))
        val p = bench(f).let { it.begin(follow, "ETHUSDT", "1h", TradeConfig()); it.papers().single() }
        assertEquals(setOf("n"), p.values.keys); assertEquals("ETHUSDT", p.market)
        // Where none of them earned anything lately, that is kept and said.
        assertFalse(p.weak)
        val down = bars(3000, 4) { -0.004 }; val weak = bench(Fake(down, down.last().time + 1)).let { it.begin(cross, "ETHUSDT", "1h", TradeConfig()); it.papers().single() }
        assertTrue(weak.weak)
        refused("At least 600") { val few = bars(300); bench(Fake(few, few.last().time + 1)).begin(cross, "ETHUSDT", "1h", TradeConfig()) }
    }
}
