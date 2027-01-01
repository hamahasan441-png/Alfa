package org.alfa.mobile.trading

/** Open time in UTC milliseconds. Inputs are ordered, closed candles, in one market and interval. */
internal data class Bar(val time: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)

internal enum class Strategy(val label: String) {
    EMA("EMA 9/21"), RSI("RSI 14"), BREAKOUT("Donchian 20")
}

internal data class TradeConfig(
    val strategy: Strategy = Strategy.EMA,
    val capital: Double = 10_000.0,
    val riskPct: Double = 1.0,
    val stopPct: Double = 2.0,
    val targetPct: Double = 4.0,
    val feeBps: Double = 10.0,
    val slippageBps: Double = 5.0,
)

internal data class Fill(
    val entryIndex: Int, val exitIndex: Int, val side: Int,
    val entry: Double, val exit: Double, val pnl: Double, val reason: String,
)

internal data class TradeReport(
    val trades: List<Fill>, val equity: List<Double>, val net: Double,
    val maxDrawdownPct: Double, val winRatePct: Double,
    val profitFactor: Double?, val monteCarlo95Pct: Double? = null,
)
