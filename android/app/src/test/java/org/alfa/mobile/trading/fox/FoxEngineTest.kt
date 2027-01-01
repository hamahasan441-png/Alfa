package org.alfa.mobile.trading

import org.junit.Assert.*
import org.junit.Test

/** Regression scenarios from FoxTrader@64a81eab BacktestEngineTest and PaperTradingGapAndLivePriceTest. */
class FoxEngineTest {
    private val config = TradeConfig(Strategy.BREAKOUT, feeBps = 0.0, slippageBps = 0.0)
    private fun bar(i: Int, price: Double, high: Double = price, low: Double = price, close: Double = price) =
        Bar(i * 60_000L, price, high, low, close, 1.0)

    private fun breakout(side: Int) = List(20) { bar(it, 100.0) } + bar(20, 100.0 + side)

    @Test fun signalUsesOnlyTheClosedPrefix() {
        val bars = List(100) { bar(it, 100.0 + (it % 30)) }
        for (strategy in Strategy.entries) {
            val decisions = FoxEngine.signals(bars, strategy)
            assertTrue(decisions.any { it != 0 })
            for (i in bars.indices) assertEquals(FoxEngine.signal(bars, i, strategy), decisions[i])
        }
    }

    @Test fun firstEligibleSignalAndDirection() {
        for (side in listOf(1, -1)) {
            val flat = List(21) { bar(it, 100.0) }
            val ema = FoxEngine.signals(flat + bar(21, 100.0 + side), Strategy.EMA)
            assertEquals(side, ema.last())
            assertEquals(1, ema.count { it != 0 })
            val extreme = List(15) { bar(it, 100.0 - it * side) }
            val rsi = FoxEngine.signals(extreme + bar(15, 100.0), Strategy.RSI)
            assertEquals(side, rsi.last())
            assertEquals(1, rsi.count { it != 0 })
            assertEquals(side, FoxEngine.signal(breakout(side), 20, Strategy.BREAKOUT))
        }
    }

    @Test fun noFutureOrderOnFinalBarAndNoFillInTheWarmupWindow() {
        val bars = breakout(1)
        assertTrue(FoxEngine.run(bars, config).trades.isEmpty())
        val longer = bars + bar(21, 116.0)
        val fill = FoxEngine.run(longer, config).trades.single()
        assertEquals(21, fill.entryIndex)
        assertEquals(116.0, fill.entry, 0.0)
        assertEquals("END", fill.reason)
        val holdout = FoxEngine.run(longer, config, startIndex = 21)
        assertTrue(holdout.trades.isEmpty())
        assertEquals(listOf(config.capital), holdout.equity)
    }

    @Test fun evenOnEntryBarStopTakesPriorityAndIncludesBothCosts() {
        for (side in listOf(1, -1)) {
            val prices = breakout(side) + bar(21, 100.0, high = 110.0, low = 90.0)
            val result = FoxEngine.run(prices, config.copy(feeBps = 10.0, slippageBps = 5.0))
            val fill = result.trades.single()
            assertEquals("SL", fill.reason)
            assertEquals(side, fill.side)
            assertEquals(21, fill.exitIndex)
            assertEquals(-100.0, fill.pnl, 1e-8)
            assertEquals(1.0, result.maxDrawdownPct, 1e-8)
        }
    }

    @Test fun gapIsFilledAtAvailableOpeningPriceForLongAndShort() {
        for (side in listOf(1, -1)) {
            val open = 100.0 - side * 10
            val prices = breakout(side) + bar(21, 100.0) + bar(22, open)
            val result = FoxEngine.run(prices, config)
            assertEquals(open, result.trades.single().exit, 0.0)
            assertEquals(-500.0, result.net, 1e-8)
            assertEquals(5.0, result.maxDrawdownPct, 1e-8)
        }
    }

    @Test fun liquidationAndMarkChargeTheSameFeesWithoutLeverage() {
        for (side in listOf(1, -1)) {
            val prices = breakout(side) + bar(21, 100.0)
            val costs = config.copy(feeBps = 10.0, slippageBps = 5.0, riskPct = 50.0)
            val slot = FoxSlot(prices, costs)
            for (i in prices.indices) slot.step(i)
            val position = slot.position!!
            assertTrue(position.size * position.entry <= costs.capital)
            assertTrue(slot.closed.isEmpty())
            val report = FoxEngine.run(prices, costs)
            val fill = report.trades.single()
            assertEquals(100.0 + side * 0.05, fill.entry, 1e-8)
            assertEquals(100.0 - side * 0.05, fill.exit, 1e-8)
            assertEquals(-0.3 * position.size, fill.pnl, 1e-8)
            assertEquals(slot.equity, report.equity.last(), 1e-8)
            assertEquals(costs.capital + fill.pnl, report.equity.last(), 1e-8)
        }
    }

    @Test fun markToMarketCapturesUnrealizedDrawdown() {
        val bars = breakout(1) + bar(21, 100.0, low = 99.0, close = 99.0) + bar(22, 100.0, high = 105.0)
        val report = FoxEngine.run(bars, config)
        assertEquals(0.5, report.maxDrawdownPct, 1e-8)
        assertEquals("TP", report.trades.single().reason)
        assertEquals(200.0, report.net, 1e-8)
        assertNull(report.profitFactor)
        assertNull(report.monteCarlo95Pct)
    }

    @Test fun seededBootstrapIsReproducibleAndOnlyUsesClosedTrades() {
        val prices = buildList {
            repeat(8) { i ->
                repeat(20) { add(bar(size, 100.0)) }
                add(bar(size, 101.0))
                add(if (i % 2 == 0) bar(size, 100.0, high = 105.0) else bar(size, 100.0, low = 97.0))
            }
        }
        val report = FoxEngine.run(prices, config)
        assertEquals(8, report.trades.size)
        assertEquals(50.0, report.winRatePct, 0.0)
        assertEquals(report.trades.sumOf { it.pnl }, report.net, 1e-8)
        assertTrue(report.monteCarlo95Pct!! > 0.0)
        assertEquals(report, FoxEngine.run(prices, config))
    }

    @Test fun rejectsUnorderedPricesAndInvalidRisk() {
        assertThrows(IllegalArgumentException::class.java) {
            FoxEngine.run(listOf(bar(1, 100.0), bar(1, 100.0)), config)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FoxEngine.run(breakout(1), config.copy(riskPct = Double.NaN))
        }
    }
}
