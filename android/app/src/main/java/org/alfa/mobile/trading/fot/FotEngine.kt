package org.alfa.mobile.trading

// Adapted from hamahasan441-png/FOT @ 8b5295ab, core/p23/desk/{DeskAccount,PaperDesk}
// and core/autonomous/execution/WalkForwardOptimizer (TrainTestFoldPlanner).
// All slots use the same local candle series and Fox fill rules. No broker or network.
internal enum class PaperHalt { DAILY, WEEKLY, DRAWDOWN }

internal data class PaperResult(
    val equity: Double,
    val trades: Int,
    val slots: List<TradeReport>,
    val openPositions: Int,
    val halt: PaperHalt?,
    val blockedBars: Int,
    val maxDrawdownPct: Double,
) {
    val halted: Boolean get() = halt != null
}

internal data class Study(
    val strategy: Strategy,
    val net: Double,
    val stressedNet: Double,
    val trades: Int,
    val windows: Int,
    val positive: Int,
    val stressedTrades: Int,
    val testedBars: Int,
)

/**
 * FOT's shared loss limits. Bars belong to the UTC period of their open, including
 * bars that end at midnight. A recovery cannot clear a breached limit. The day and
 * Monday-based week reset independently, the peak limit lasts for this replay.
 */
internal class DeskAccount(capital: Double) {
    private var day = Long.MIN_VALUE
    private var week = Long.MIN_VALUE
    private var dayStart = capital
    private var weekStart = capital
    private var dailyLoss = false
    private var weeklyLoss = false
    private var peak = capital

    var equity = capital
        private set
    var maxDrawdownPct = 0.0
        private set

    private fun dayOf(time: Long) = Math.floorDiv(time, 86_400_000L)
    private fun weekOf(time: Long) = Math.floorDiv(dayOf(time) + 3L, 7L) // 1970-01-01 was Thursday.

    fun haltAt(time: Long): PaperHalt? = when {
        maxDrawdownPct >= 10.0 -> PaperHalt.DRAWDOWN
        weeklyLoss && weekOf(time) == week -> PaperHalt.WEEKLY
        dailyLoss && dayOf(time) == day -> PaperHalt.DAILY
        else -> null
    }

    fun close(time: Long, worth: Double) {
        require(worth.isFinite())
        if (day != dayOf(time)) {
            day = dayOf(time)
            dayStart = equity
            dailyLoss = false
        }
        if (week != weekOf(time)) {
            week = weekOf(time)
            weekStart = equity
            weeklyLoss = false
        }
        equity = worth
        dailyLoss = dailyLoss || worth <= dayStart * 0.98
        weeklyLoss = weeklyLoss || worth <= weekStart * 0.95
        peak = maxOf(peak, worth)
        maxDrawdownPct = maxOf(maxDrawdownPct, (peak - worth) / peak * 100.0)
    }
}

internal object FotEngine {
    const val MIN_RESEARCH_BARS = 180
    private const val WINDOWS = 3

    /** Replay the saved prefix. Never close an open position just because the user paused. */
    fun paper(bars: List<Bar>, configs: List<TradeConfig>): PaperResult {
        require(configs.size in 1..10)
        val capital = configs.first().capital
        require(configs.all { it.capital == capital })
        val account = DeskAccount(capital)
        val slots = configs.map { FoxSlot(bars, it.copy(capital = capital / configs.size)) }
        var blockedBars = 0
        for (i in bars.indices) {
            val time = bars[i].time
            // Decide once at the open. No slot sees another slot's profit at this bar's close.
            val allowed = account.haltAt(time) == null
            if (!allowed) blockedBars++
            for (slot in slots) slot.step(i, allowEntry = allowed)
            account.close(time, slots.sumOf { it.equity })
        }
        return PaperResult(
            equity = account.equity,
            trades = slots.sumOf { it.closed.size },
            slots = slots.map { it.report() },
            openPositions = slots.count { it.position != null },
            halt = bars.lastOrNull()?.let { account.haltAt(it.time) },
            blockedBars = blockedBars,
            maxDrawdownPct = account.maxDrawdownPct,
        )
    }

    /**
     * Fixed-rule walk-forward study. Each rolling window warms up on earlier data,
     * starts flat and closes at its last test price. No tuning on test outcomes.
     * Sum independent net profits at the same stake, without compounding.
     */
    fun research(bars: List<Bar>, config: TradeConfig): List<Study> {
        if (bars.size < MIN_RESEARCH_BARS) return emptyList()
        val test = bars.size / (2 * WINDOWS)
        val warmup = bars.size - WINDOWS * test
        return Strategy.entries.map { strategy ->
            val base = config.copy(strategy = strategy)
            val stressed = base.copy(feeBps = 2 * base.feeBps, slippageBps = 2 * base.slippageBps)
            var net = 0.0
            var stressedNet = 0.0
            var trades = 0
            var stressedTrades = 0
            var positive = 0
            for (window in 0 until WINDOWS) {
                val start = window * test
                val history = bars.subList(start, start + warmup + test)
                // Yesterday's close can generate the first order at today's open.
                val run = FoxEngine.run(history, base, startIndex = warmup - 1)
                val stress = FoxEngine.run(history, stressed, startIndex = warmup - 1)
                net += run.net
                stressedNet += stress.net
                trades += run.trades.size
                stressedTrades += stress.trades.size
                if (run.net > 0) positive++
            }
            Study(strategy, net, stressedNet, trades, WINDOWS, positive, stressedTrades, test * WINDOWS)
        }
    }
}
