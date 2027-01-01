package org.alfa.mobile.trading

import org.junit.Assert.*
import org.junit.Test

class FotEngineTest {
    private val day = 86_400_000L
    private val monday = 4 * day
    private val rule = TradeConfig(Strategy.BREAKOUT, riskPct = 10.0, stopPct = 6.0, feeBps = 0.0, slippageBps = 0.0)
    private fun bar(i: Int, price: Double) = Bar(monday + i * 60_000L, price, price, price, price, 100.0)
    private val breakout = List(20) { bar(it, 100.0) } + bar(20, 105.0) + bar(21, 105.0)

    @Test fun dailyAndWeeklyBreachesSurviveRecoveryUntilTheirUtcBoundaries() {
        val account = DeskAccount(100.0)
        account.close(monday, 98.0)
        account.close(monday + day - 1, 100.0)
        assertEquals(PaperHalt.DAILY, account.haltAt(monday + day - 1))
        assertNull(account.haltAt(monday + day))

        account.close(monday + day, 95.0)
        account.close(monday + 2 * day, 103.0)
        assertEquals(PaperHalt.WEEKLY, account.haltAt(monday + 7 * day - 1))
        assertNull(account.haltAt(monday + 7 * day))
    }

    @Test fun peakLimitPersistsAcrossWeeksEvenAfterANewHigh() {
        val account = DeskAccount(100.0)
        account.close(monday, 120.0)
        account.close(monday + day, 108.0)
        account.close(monday + 2 * day, 130.0)
        assertEquals(PaperHalt.DRAWDOWN, account.haltAt(monday + 7 * day))
        assertEquals(10.0, account.maxDrawdownPct, 1e-8)
    }

    @Test fun tenSlotsShareOneStakeAndReplayPreservesOpenTrades() {
        val slots = List(10) { rule.copy(stopPct = 2.0 + it) }
        val replay = FotEngine.paper(breakout, slots)
        assertEquals(rule.capital, replay.equity, 1e-8)
        assertEquals(10, replay.openPositions)
        assertEquals(0, replay.trades)
        assertFalse(replay.halted)
        assertEquals(replay, FotEngine.paper(breakout, slots))
        assertThrows(IllegalArgumentException::class.java) { FotEngine.paper(breakout, slots + rule) }
        assertThrows(IllegalArgumentException::class.java) { FotEngine.paper(breakout, emptyList()) }
        assertThrows(IllegalArgumentException::class.java) {
            FotEngine.paper(breakout, listOf(rule, rule.copy(capital = 5000.0)))
        }
    }

    @Test fun breachStopsNewEntriesButProtectiveExitsRemainActive() {
        // First slot stops at -6%, second stays open flat. The next bar reaches the second target.
        val bars = breakout + bar(22, 105.0).copy(low = 97.0) + bar(23, 105.0).copy(high = 111.0)
        val configs = listOf(rule, rule.copy(stopPct = 10.0))
        val paper = FotEngine.paper(bars, configs)
        assertEquals(1, paper.blockedBars)
        assertEquals(PaperHalt.DAILY, paper.halt)
        assertEquals(0, paper.openPositions)
        assertEquals(2, paper.trades)
        assertEquals(-300.0, paper.slots[0].net, 1e-8)
        assertEquals(200.0, paper.slots[1].net, 1e-8)
        assertEquals(9900.0, paper.equity, 1e-8)
        assertEquals(3.0, paper.maxDrawdownPct, 1e-8)
    }

    @Test fun signalsDuringADailyStopAreSkippedAndNewOnesWorkAfterMidnight() {
        val bars = (breakout + bar(22, 106.0).copy(open = 105.0, low = 100.0) +
            bar(23, 107.0) + bar(24, 108.0)).map { it.copy(time = it.time + day - 24 * 60_000L) }
        val configs = listOf(rule.copy(stopPct = 3.0))
        val stopped = FotEngine.paper(bars.take(24), configs)
        assertEquals(1, FoxEngine.signal(bars, 22, Strategy.BREAKOUT))
        assertEquals(0, stopped.openPositions)
        assertEquals(PaperHalt.DAILY, stopped.halt)
        val next = FotEngine.paper(bars, configs)
        assertEquals(1, next.blockedBars)
        assertEquals(1, next.openPositions)
        assertFalse(next.halted)
        assertEquals(stopped.slots.single().trades, next.slots.single().trades)
    }

    @Test fun walkForwardCountsNoWarmupProfitsAndRunsTheFirstTestOpenOnce() {
        val bars = List(180) { i ->
            when (i) {
                20 -> bar(i, 101.0) // Warm-up trade excluded.
                21 -> bar(i, 100.0).copy(high = 110.0)
                91 -> bar(i, 105.0).copy(high = 111.0)
                else -> bar(i, if (i < 89) 100.0 else 105.0) // Signal at 89, fill at 90.
            }
        }
        val config = TradeConfig(Strategy.BREAKOUT)
        assertTrue(FotEngine.research(bars.dropLast(1), config).isEmpty())
        val study = FotEngine.research(bars, config)
        assertEquals(Strategy.entries.toList(), study.map { it.strategy })
        val breakoutStudy = study.single { it.strategy == Strategy.BREAKOUT }
        assertEquals(3, breakoutStudy.windows)
        assertEquals(90, breakoutStudy.testedBars)
        assertEquals(1, breakoutStudy.trades)
        assertEquals(1, breakoutStudy.positive)
        assertEquals(1, breakoutStudy.stressedTrades)
        assertEquals(FoxEngine.run(bars.take(120), config, startIndex = 89).net, breakoutStudy.net, 1e-8)
        assertTrue(breakoutStudy.stressedNet < breakoutStudy.net)
    }
}
