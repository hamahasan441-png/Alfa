package org.alfa.mobile.trading

import org.junit.Assert.*
import org.junit.Test

class FoxIndicatorsTest {
    private val range = List(20) { Bar(it.toLong(), 100.0, 101.0, 99.0, 100.0, 1.0) }

    @Test fun requiresTwentyPreviousBarsAndOneObservation() {
        assertNull(FoxIndicators.snapshot(range))
        val reading = FoxIndicators.snapshot(range + range.last().copy(time = 20))!!
        assertEquals(100.0, reading.ema9, 0.0)
        assertEquals(100.0, reading.ema21, 0.0)
        assertEquals(50.0, reading.rsi, 0.0)
        assertEquals(2.0, reading.atr, 0.0)
        assertFalse(reading.sweptHigh || reading.sweptLow)
    }

    @Test fun trendAndTrueRangeIncludeGapFromPreviousClose() {
        val observation = Bar(20, 109.0, 110.0, 109.0, 110.0, 1.0)
        val reading = FoxIndicators.snapshot(range + observation)!!
        assertEquals(102.0, reading.ema9, 1e-8)
        assertEquals(100.0 + 10.0 / 11, reading.ema21, 1e-8)
        assertEquals(100.0, reading.rsi, 0.0)
        assertEquals((13 * 2 + 10) / 14.0, reading.atr, 1e-8)
        assertFalse(reading.sweptHigh)
    }

    @Test fun sweepRequiresPenetrationAndReclaimOfAnEarlierLevel() {
        val wick = Bar(20, 100.0, 102.0, 98.0, 100.0, 1.0)
        val reading = FoxIndicators.snapshot(range + wick)!!
        assertEquals(99.0, reading.support, 0.0)
        assertEquals(101.0, reading.resistance, 0.0)
        assertTrue(reading.sweptLow && reading.sweptHigh)
        assertFalse(FoxIndicators.snapshot(range + wick.copy(close = 99.0))!!.sweptLow)
        assertFalse(FoxIndicators.snapshot(range + wick.copy(high = 101.00001))!!.sweptHigh)
    }
}
