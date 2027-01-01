package org.alfa.mobile.trading

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class ResearchTrialTest {
    private val config = TradeConfig()
    private fun candle(index: Int, price: Double) = Bar(index * 60_000L, price, price, price, price, 1.0)
    private val rising = List(200) { candle(it, 100.0 * 1.01.pow(it)) }

    @Test fun noQualifyingCandidateStillRecordsAllAttempts() {
        val trial = researchTrial(List(200) { candle(it, 100.0) }, config)
        assertEquals(9, trial.attempts.distinct().size)
        assertEquals(140, trial.trainingBars)
        assertTrue(trial.attempts.all { it.training.trades == 0 })
        assertNull(trial.holdout)
    }

    @Test fun aLosingHoldoutNeverChangesTheSelectedRuleOrTheSelectionScores() {
        val normal = researchTrial(rising, config)
        val stops = researchTrial(rising.mapIndexed { i, b -> if (i < 140) b else b.copy(low = b.open * 0.9) }, config)
        assertEquals(normal.attempts, stops.attempts)
        assertEquals(normal.holdout!!.candidate, stops.holdout!!.candidate)
        assertTrue(normal.holdout.normal.net > 0.0)
        assertTrue(stops.holdout.normal.net < 0.0)
        assertFalse(stops.holdout.insufficient)
    }

    @Test fun stressUsesTheSameRuleAndDoublesBothCostsOnTheSameBars() {
        val trial = researchTrial(rising, config)
        val winner = trial.attempts.filter { it.training.trades >= 5 && it.training.net > 0 }.maxBy { it.training.net }
        val check = trial.holdout!!
        assertEquals(winner, check.candidate)
        val stress = config.copy(strategy = winner.strategy, targetPct = winner.multiple * config.stopPct,
            feeBps = config.feeBps * 2, slippageBps = config.slippageBps * 2)
        val report = FoxEngine.run(rising, stress, startIndex = trial.trainingBars - 1)
        assertEquals(140, report.trades.first().entryIndex)
        assertEquals(report.trades.size, check.stressed.trades)
        assertEquals(report.net, check.stressed.net, 1e-8)
    }

    @Test fun aQuietHoldoutLeavesTheResultInconclusive() {
        val bars = rising.take(140) + List(60) { candle(140 + it, rising[139].close) }
        val test = researchTrial(bars, config).holdout!!
        assertTrue(test.insufficient)
        assertEquals(1, test.normal.trades)
    }
}
