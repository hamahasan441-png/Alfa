package org.alfa.mobile

import com.google.gson.JsonObject
import java.time.Instant
import org.alfa.mobile.trading.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StudioIntegrationTest {
    @get:Rule val folder = TemporaryFolder()

    private val sample = CandleData.sample()
    private fun csv(n: Int = 200, timestamp: (Long) -> String = Long::toString) =
        CandleData.HEADER + "\n" + sample.take(n).joinToString("\n") {
            "${timestamp(it.time)},${it.open},${it.high},${it.low},${it.close},${it.volume}"
        }

    @Test fun csvRoundTripAndClockUnits() {
        val expected = sample.take(200)
        assertEquals(expected, CandleData.parse("\uFEFF" + csv().replace("\n", "\r\n")))
        assertEquals(expected, CandleData.parse(csv { (it / 1000).toString() }))
        assertEquals(expected, CandleData.parse(csv { Instant.ofEpochMilli(it).toString() }))
        assertEquals(expected, CandleData.parse(CandleData.read(csv().byteInputStream())))
    }

    @Test fun invalidInputNeverBecomesMarketData() {
        val first = sample.first()
        for (invalid in listOf("", csv(31), csv().replaceFirst("open", "symbol"),
            csv().replaceFirst(first.high.toString(), "NaN"),
            csv().replaceFirst(first.low.toString(), "0"),
            csv().replaceFirst(first.open.toString(), "=1+2"),
            csv().replaceFirst(first.time.toString(), sample[1].time.toString()),
            csv().replaceFirst(first.time.toString(), (first.time - 5000).toString()))) {
            assertThrows(CandleData.Invalid::class.java) { CandleData.parse(invalid) }
        }
        assertThrows(CandleData.Invalid::class.java) { CandleData.read(byteArrayOf(-1).inputStream()) }
        assertThrows(CandleData.Invalid::class.java) { CandleData.read(ByteArray(CandleData.MAX_BYTES + 1).inputStream()) }
    }

    @Test fun configUnderstandsSoraniAndBounds() {
        val fields = listOf("RSI", "١٠٠٠٠", "١٫٥", "2", "4", "10", "0")
        assertEquals(TradeConfig(Strategy.RSI, riskPct = 1.5, slippageBps = 0.0), studioConfig(fields))
        for (v in listOf("Infinity","NaN","-1","501","")) assertNull(studioConfig(fields.dropLast(1) + v))
    }

    @Test fun agentAndStudioUseSameSimulationWithoutWritingOrdersOrFiles() {
        val project = ProjectStore(folder.newFolder())
        val shelf = project.library(project.state().active)
        val body = csv()
        shelf.put("candles.csv", body)
        val box = Toolbox(shelf, Memories(folder.newFolder()), "test", null)
        val before = shelf.entries()
        val args = JsonObject().apply { addProperty("path", "candles.csv"); addProperty("strategy", "EMA") }
        val call = Part.Call("id", "backtest_csv", args)
        val actual = box.run(call)
        val bars = CandleData.parse(body)
        val result = FoxEngine.run(bars, TradeConfig())
        assertFalse(actual.text, actual.error)
        assertTrue("Net ${amount(result.net)}" in actual.text)
        assertTrue(FotEngine.research(bars, TradeConfig()).studyText() in actual.text)
        assertEquals(before, shelf.entries())
        assertTrue(result.trades.isNotEmpty())
        val export = result.tradeCsv(bars, TradeConfig(), "Synthetic")
        assertEquals(result.trades.size + 1, export.trimEnd().lines().size)
        validateCsv(export, true)
        args.addProperty("strategy", "unknown")
        assertTrue(box.run(call).error)
    }
}
