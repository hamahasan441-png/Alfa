package org.alfa.mobile.trading

import kotlin.math.abs
import kotlin.random.Random

/**
 * Port of hamahasan441-png/Foxtrader@64a81eab, domain/usecase/backtest/
 * BacktestEngine.kt and BacktestAnalyticsEngine.kt. One independent slot per run,
 * next-open execution only. Alfa uses fractional units and proportional costs
 * on BOTH fills, including the estimated exit when marking an open position.
 */
internal object FoxEngine {
    /** Earlier bars warm the indicators. The first decision is at startIndex's close. */
    fun run(bars: List<Bar>, config: TradeConfig, startIndex: Int = 0): TradeReport {
        val slot = FoxSlot(bars, config, startIndex)
        for (i in startIndex until bars.size) slot.step(i, liquidate = i == bars.lastIndex)
        return slot.report()
    }

    /** Evaluate just the prefix seen by a strategy at the indicated close. */
    fun signal(bars: List<Bar>, index: Int, strategy: Strategy): Int =
        signals(bars.subList(0, index + 1), strategy)[index]

    fun signals(bars: List<Bar>, strategy: Strategy): IntArray {
        val result = IntArray(bars.size)
        if (bars.isEmpty()) return result
        val indicators = FoxIndicators(bars)
        for (i in 1 until bars.size) {
            result[i] = when (strategy) {
                Strategy.EMA -> indicators.ema(i)
                Strategy.RSI -> indicators.rsi(i)
                Strategy.BREAKOUT -> if (i < 20) 0 else {
                    val (support, resistance) = indicators.channel(i)
                    when {
                        bars[i].close > resistance -> 1
                        bars[i].close < support -> -1
                        else -> 0
                    }
                }
            }
        }
        return result
    }
}

internal data class FoxPosition(
    val side: Int, val entryIndex: Int, val entry: Double, val size: Double,
    val stop: Double, val target: Double,
)

/** One open position at most. Both interactive replay and backtests use this ledger. */
internal class FoxSlot(
    private val bars: List<Bar>,
    private val config: TradeConfig,
    private val startIndex: Int = 0,
    /** A written strategy in place of config.strategy. It brings its own stops, targets and exits. */
    private val plan: Plan? = null,
) {
    init {
        require(startIndex in 0..bars.size)
        require(config.capital.isFinite() && config.capital > 0)
        require(config.riskPct > 0 && config.riskPct <= 100)
        require(config.stopPct > 0 && config.stopPct < 100)
        require(config.targetPct > 0 && config.targetPct < 100)
        require(config.feeBps in 0.0..1000.0 && config.slippageBps in 0.0..1000.0)
        for ((i, bar) in bars.withIndex()) {
            require(i == 0 || bars[i - 1].time < bar.time)
            require(bar.low > 0 && bar.high.isFinite() && bar.open in bar.low..bar.high && bar.close in bar.low..bar.high)
            require(bar.volume.isFinite() && bar.volume >= 0)
        }
    }

    private val decisions = plan?.entries ?: FoxEngine.signals(bars, config.strategy)
    private val fee = config.feeBps / 10_000
    private val slip = config.slippageBps / 10_000
    private val fills = mutableListOf<Fill>()
    private val curve = mutableListOf<Double>()
    private var peak = config.capital
    private var drawdown = 0.0
    val closed: List<Fill> get() = fills
    var balance = config.capital
        private set
    var equity = balance
        private set
    var position: FoxPosition? = null
        private set

    /** allowEntry gates only new positions. Protective exits always run. */
    fun step(index: Int, allowEntry: Boolean = true, liquidate: Boolean = false) {
        require(index == startIndex + curve.size && index in bars.indices)
        val bar = bars[index]
        val leave = if (plan == null || index == startIndex) 0 else plan.exits[index - 1]
        fun leaves(side: Int) = leave and (if (side > 0) 1 else 2) != 0
        position?.let { if (leaves(it.side)) close(it, index, bar.open, "EXIT") }
        if (position == null && index > startIndex && balance > 0 && allowEntry) {
            val side = decisions[index - 1]
            if (side != 0 && !leaves(side)) position = open(index, side, bar.open)
        }

        val p = position
        if (p != null) {
            val long = p.side > 0
            // A gap fills at the available open. If both levels were reached
            // later in the same candle, the intrabar order is unknown. Use SL.
            when {
                (bar.open - p.stop) * p.side <= 0 -> close(p, index, bar.open, "SL")
                (bar.open - p.target) * p.side >= 0 -> close(p, index, bar.open, "TP")
                if (long) bar.low <= p.stop else bar.high >= p.stop -> close(p, index, p.stop, "SL")
                if (long) bar.high >= p.target else bar.low <= p.target -> close(p, index, p.target, "TP")
                liquidate -> close(p, index, bar.close, "END")
            }
        }
        equity = balance + (position?.let { it.netAt(exitPrice(bar.close, it.side)) } ?: 0.0)
        require(equity.isFinite())
        peak = maxOf(peak, equity)
        drawdown = maxOf(drawdown, (peak - equity) / peak * 100)
        curve += equity
    }

    private fun open(index: Int, side: Int, price: Double): FoxPosition {
        // Fix a cash allocation from the risk budget. The next open determines
        // units and protection prices. A gap through the stop can exceed risk.
        val stopPct = plan?.stops?.get(index - 1)?.coerceIn(0.01, 50.0) ?: config.stopPct
        val targetPct = plan?.targets?.get(index - 1) ?: config.targetPct
        val stopRatio = 1 - side * stopPct / 100
        val stopFill = exitPrice(stopRatio, side)
        val costAtStop = abs(1 - stopFill) + fee * (1 + stopFill)
        require(costAtStop > 0)
        val allocation = minOf(balance / (1 + fee), balance * (config.riskPct / 100) / costAtStop)
        val entry = price * (1 + side * slip)
        val units = allocation / entry
        require(units.isFinite() && units > 0)
        // Without a target the price that would end the position is never reached.
        val target = if (targetPct.isNaN()) if (side > 0) Double.POSITIVE_INFINITY else 0.0 else maxOf(0.0, entry * (1 + side * targetPct / 100))
        return FoxPosition(side, index, entry, units, entry * stopRatio, target)
    }

    private fun exitPrice(raw: Double, side: Int) = raw * (1 - side * slip)
    private fun FoxPosition.netAt(exit: Double) = size * (side * (exit - entry) - fee * (entry + exit))

    private fun close(p: FoxPosition, index: Int, price: Double, reason: String) {
        val exit = exitPrice(price, p.side)
        val pnl = p.netAt(exit)
        balance += pnl
        fills += Fill(p.entryIndex, index, p.side, p.entry, exit, pnl, reason)
        position = null
    }

    fun report(): TradeReport {
        val wins = fills.count { it.pnl > 0 }
        val gain = fills.sumOf { maxOf(0.0, it.pnl) }
        val loss = fills.sumOf { maxOf(0.0, -it.pnl) }
        return TradeReport(
            trades = fills.toList(),
            equity = curve.toList(),
            net = equity - config.capital,
            maxDrawdownPct = drawdown,
            winRatePct = if (fills.isEmpty()) 0.0 else 100.0 * wins / fills.size,
            profitFactor = if (loss > 0) gain / loss else null,
            monteCarlo95Pct = bootstrapDrawdown(),
        )
    }

    /** Bootstrap realized net P&Ls with replacement. This describes historical
     * trades only. A fixed seed makes repeated runs on the same input comparable. */
    private fun bootstrapDrawdown(): Double? {
        if (fills.size < 6) return null
        val samples = DoubleArray(250) { run ->
            val random = Random(441 + run)
            var value = config.capital
            var high = value
            var worst = 0.0
            for (i in fills.indices) {
                value += fills[random.nextInt(fills.size)].pnl
                high = maxOf(high, value)
                worst = maxOf(worst, (high - value) / high * 100)
                if (value <= 0) break
            }
            worst
        }
        samples.sort()
        return samples[(95 * samples.size + 99) / 100 - 1]
    }
}
