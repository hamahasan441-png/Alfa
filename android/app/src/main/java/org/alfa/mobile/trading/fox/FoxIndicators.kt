package org.alfa.mobile.trading

import kotlin.math.abs

/**
 * Adapted from Foxtrader@64a81eab, domain/usecase/indicators/
 * TechnicalIndicators.kt and ChannelIndicators.kt. Each recurrence consumes
 * closed bars in order. The chart and the strategy share the same calculations.
 */
internal class FoxIndicators(private val bars: List<Bar>) {
    private var fast = bars[0].close
    private var slow = fast
    private var gain = 0.0
    private var loss = 0.0
    private var strength = 50.0

    fun ema(i: Int): Int {
        val before = fast - slow
        val close = bars[i].close
        fast += (close - fast) * (2.0 / 10)
        slow += (close - slow) * (2.0 / 22)
        return when {
            i < 21 -> 0
            before <= 0 && fast > slow -> 1
            before >= 0 && fast < slow -> -1
            else -> 0
        }
    }

    /** Wilder averages. Act on recovery through a threshold, never just proximity. */
    fun rsi(i: Int): Int {
        val change = bars[i].close - bars[i - 1].close
        val n = minOf(i, 14)
        gain = (gain * (n - 1) + maxOf(change, 0.0)) / n
        loss = (loss * (n - 1) + maxOf(-change, 0.0)) / n
        if (i < 14) return 0
        val previous = strength
        strength = when {
            gain == 0.0 && loss == 0.0 -> 50.0
            loss == 0.0 -> 100.0
            else -> 100 - 100 / (1 + gain / loss)
        }
        return when {
            previous <= 30 && strength > 30 -> 1
            previous >= 70 && strength < 70 -> -1
            else -> 0
        }
    }

    /** Previous 20 bars, excluding the bar being assessed. */
    fun channel(i: Int): Pair<Double, Double> {
        var high = bars[i - 20].high
        var low = bars[i - 20].low
        for (j in i - 19 until i) {
            high = maxOf(high, bars[j].high)
            low = minOf(low, bars[j].low)
        }
        return low to high
    }

    companion object {
        fun snapshot(bars: List<Bar>): FoxReading? {
            if (bars.size < 21) return null
            val state = FoxIndicators(bars)
            var atr = bars.first().high - bars.first().low
            for (i in 1 until bars.size) {
                state.ema(i)
                state.rsi(i)
                val prev = bars[i - 1].close
                val bar = bars[i]
                val range = maxOf(bar.high - bar.low, abs(bar.high - prev), abs(bar.low - prev))
                atr += (range - atr) / minOf(14, i + 1)
            }
            // One-bar case of FoxTrader's LiquiditySweepDetector. The last bar
            // must penetrate by >0.002% and close back through the same level.
            val (support, resistance) = state.channel(bars.lastIndex)
            val last = bars.last()
            return FoxReading(
                state.fast, state.slow, state.strength, atr, support, resistance,
                sweptLow = last.low < support * (1 - 0.00002) && last.close > support,
                sweptHigh = last.high > resistance * (1 + 0.00002) && last.close < resistance,
            )
        }
    }
}

internal data class FoxReading(
    val ema9: Double, val ema21: Double, val rsi: Double, val atr: Double,
    val support: Double, val resistance: Double, val sweptLow: Boolean, val sweptHigh: Boolean,
)
