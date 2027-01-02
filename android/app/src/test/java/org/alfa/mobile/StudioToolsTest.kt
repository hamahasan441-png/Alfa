package org.alfa.mobile

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File
import org.alfa.mobile.trading.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What a model can do with strategies, prices and pretend money. */
class StudioToolsTest {
    @get:Rule val folder = TemporaryFolder()
    private val hour = 3_600_000L
    private val t0 = 1_735_689_600_000L
    private var now = t0 + 2500 * hour + 60_000
    private val asked = ArrayList<String>()
    private val bars = List(4000) { i -> val c = 100 + 20 * kotlin.math.sin(i / 25.0); Bar(t0 + i * hour, c, c + 1, c - 1, c, 5.0) }
    private val floor by lazy { Floor(folder.newFolder(), Exchange(folder.newFolder(), { now }) { url ->
        synchronized(asked) { asked += url }
        fun q(k: String) = Regex("[?&]$k=([^&]+)").find(url)?.groupValues?.get(1)
        if ("ticker" in url) Sent(200, """{"price":"111.5"}""", now) else if ("NOPE" in url) Sent(400, "", now) else {
            val all = bars.filter { it.time in (q("startTime")?.toLong() ?: 0)..(q("endTime")?.toLong() ?: now) }
            Sent(200, (if (q("startTime") != null) all.take(1000) else all.takeLast(q("limit")!!.toInt())).joinToString(",", "[", "]") { """[${it.time},"${it.open}","${it.high}","${it.low}","${it.close}","${it.volume}",${it.time + hour - 1},"1",2,"1","1","0"]""" }, now)
        }
    }) { now } }
    private val page = java.lang.reflect.Proxy.newProxyInstance(Web::class.java.classLoader, arrayOf(Web::class.java)) { _, m, _ -> error("${m.name}: no page is needed") } as Web
    private val shelf by lazy { Library(folder.newFolder()) }
    private fun box(web: Boolean = true) = Toolbox(shelf, null, "default", if (web) page else null, floor = floor)
    private fun Toolbox.say(tool: String, vararg args: Pair<String, Any>) = run(Part.Call("i", tool, JsonObject().apply { for ((k, v) in args) if (v is List<*>) add(k, JsonArray().apply { v.forEach { add(it as String) } }) else addProperty(k, v.toString()) }))
    private val follow = arrayOf<Pair<String, Any>>("name" to "Follow", "why" to "It swings", "long" to "close crosses above sma(n)", "exit" to "close crosses below sma(n)", "stop" to "10%", "params" to "n = 10, 20", "markets" to listOf("btc/usdt", "ETHUSDT"), "interval" to "1h", "candles" to 2000)

    @Test fun aStrategyIsTestedFollowedAndEnded() {
        val b = box()
        val t = b.say("test_strategy", *follow)
        assertFalse(t.text, t.error)
        for (w in listOf("BTCUSDT 1h, 2000 candles", "ETHUSDT 1h", "double costs", "buy and hold", "no order was placed")) assertTrue(w, w in t.text)
        val begun = b.say("paper_trade", "do" to "start", "name" to "follow", "market" to "BTCUSDT")
        assertFalse(begun.text, begun.error); assertTrue("pretend money" in begun.text)
        now += 300 * hour
        val book = b.say("strategy_book")
        assertTrue(book.text, "Follow (1h, BTCUSDT, ETHUSDT)" in book.text && "closed trades" in book.text && "Holds" in book.text)
        assertTrue("sma(n)" in b.say("strategy_book", "name" to "Follow").text)
        val end = b.say("paper_trade", "do" to "end", "name" to "Follow", "market" to "BTCUSDT")
        assertTrue(end.text, end.text.startsWith("Ended.") && "Holds nothing" in end.text)
        assertTrue(b.say("paper_trade", "do" to "end", "name" to "Follow", "market" to "BTCUSDT").error)
        // Only public prices were ever asked for.
        assertTrue(asked.all { it.startsWith("https://data-api.binance.vision/api/v3/klines?") || it.startsWith("https://data-api.binance.vision/api/v3/ticker/price?") })
    }

    @Test fun mistakesComeBackWithTheReasonAndCountAsNoTry() {
        val b = box()
        fun bad(change: Pair<String, Any>, say: String) { val t = b.say("test_strategy", *(follow.toMap() + change).toList().toTypedArray()); assertTrue(t.text, t.error && say in t.text && "Nothing was tested" in t.text) }
        bad("long" to "price > 3", "price"); bad("params" to "n: 10", "n = 10, 14, 20"); bad("params" to "n = ten", "not a number")
        bad("stop" to "5", "2%"); bad("markets" to emptyList<String>(), "one to five"); bad("interval" to "3h", "intervals")
        assertTrue(asked.isEmpty())
        assertTrue(b.say("test_strategy", *(follow.toMap() + ("markets" to listOf("NOPEUSDT"))).toList().toTypedArray()).error)
        assertEquals(0, floor.tries)
        assertTrue(b.say("paper_trade", "do" to "start", "name" to "Ghost", "market" to "BTCUSDT").error)
    }

    @Test fun withoutTheWebOnlyAFileOfTheProjectIsTested() {
        val b = box(web = false)
        val names = b.tools(true).map { it.name }
        assertTrue("test_strategy" in names && "strategy_book" in names && "market_data" !in names && "paper_trade" !in names)
        assertTrue(b.say("test_strategy", *follow).error)
        shelf.put("c.csv", Exchange.csv(bars.take(800).map { b -> val c = Math.round(b.close).toDouble(); Bar(b.time, c, c + 1, c - 1, c, 5.0) }))
        val t = b.say("test_strategy", *(follow.toMap() - "markets" + ("path" to "c.csv")).toList().toTypedArray())
        assertFalse(t.text, t.error); assertTrue("c.csv 1h, 800 candles" in t.text); assertTrue(asked.isEmpty())
        // A Toolbox without a floor offers none of it.
        assertTrue(Toolbox(shelf, null, "default", page).tools(true).none { it in Toolbox.STUDIO })
    }

    @Test fun pricesAreReadAsTheyAre() {
        val t = box().say("market_data", "market" to "BTCUSDT", "interval" to "1h")
        assertFalse(t.text, t.error); assertTrue("BTCUSDT on Binance spot" in t.text && "111.5" in t.text && "RSI 14" in t.text)
        assertTrue(box().say("market_data", "market" to "NOPEUSDT", "interval" to "1h").error)
    }

    @Test fun numbersAreReadInBothScripts() {
        assertEquals(mapOf("n" to listOf(10.0, 14.0), "k" to listOf(2.5)), numbers("n = ١٠، ١٤; k = ٢٫٥"))
        assertEquals("n = 10, 14; k = 2.5", Recipe("a", "close > 1", params = numbers("n=10,14;k=2.5")).numbers())
        assertTrue(numbers("").isEmpty())
    }
}
