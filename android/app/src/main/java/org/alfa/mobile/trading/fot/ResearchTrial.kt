package org.alfa.mobile.trading

/** A single local experiment inspired by FOT's trial register and holdout policy
 * (docs/AUTOPILOT.md). All attempts count, including losses and dormant rules.
 * No adaptive tuning, overnight service, promotion or order execution.
 */
internal data class TrialScore(val net: Double, val trades: Int)
internal data class TrialCandidate(val strategy: Strategy, val multiple: Double, val training: TrialScore)
internal data class Holdout(val candidate: TrialCandidate, val normal: TrialScore, val stressed: TrialScore) {
    val insufficient: Boolean get() = minOf(normal.trades, stressed.trades) < 3
}

internal data class ResearchTrial(val attempts: List<TrialCandidate>, val trainingBars: Int, val holdout: Holdout?)

internal fun researchTrial(bars: List<Bar>, config: TradeConfig): ResearchTrial {
    require(bars.size >= FotEngine.MIN_RESEARCH_BARS)
    require(config.stopPct > 0 && config.stopPct < 50)
    require(config.feeBps in 0.0..500.0 && config.slippageBps in 0.0..500.0)
    val split = bars.size * 7 / 10
    val training = bars.subList(0, split)
    fun TradeReport.score() = TrialScore(net, trades.size)
    fun variant(strategy: Strategy, multiple: Double) = config.copy(strategy = strategy, targetPct = config.stopPct * multiple)

    // Strict declaration order also breaks exact ties. Only the prefix reaches selection.
    val attempts = listOf(Strategy.EMA, Strategy.RSI, Strategy.BREAKOUT).flatMap { strategy ->
        listOf(1.0, 1.5, 2.0).map { multiple ->
            TrialCandidate(strategy, multiple, FoxEngine.run(training, variant(strategy, multiple)).score())
        }
    }
    val selected = attempts.filter { it.training.trades >= 5 && it.training.net > 0.0 }.maxByOrNull { it.training.net }
        ?: return ResearchTrial(attempts, split, null)
    // Start flat on the last training close, with indicator history but no inherited positions.
    // The first possible fill is on the first holdout open, including in the stress run.
    val fixed = variant(selected.strategy, selected.multiple)
    val stress = fixed.copy(feeBps = fixed.feeBps * 2, slippageBps = fixed.slippageBps * 2)
    val normal = FoxEngine.run(bars, fixed, startIndex = split - 1).score()
    val stressed = FoxEngine.run(bars, stress, startIndex = split - 1).score()
    return ResearchTrial(attempts, split, Holdout(selected, normal, stressed))
}
