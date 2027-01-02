package org.alfa.mobile.trading

import java.time.Instant
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.sqrt

/** The candles of one market. real: prices that were paid, not made up. */
internal class Tape(val title: String, val bars: List<Bar>, val real: Boolean = true) {
    val step = bars[1].time - bars[0].time
    val interval = spell(step)
}
internal fun spell(step: Long) = when {
    step % 86_400_000L == 0L -> "${step / 86_400_000L}d"
    step % 3_600_000L == 0L -> "${step / 3_600_000L}h"
    step % 60_000L == 0L -> "${step / 60_000L}m"
    else -> "${step / 1000}s"
}

/** returnPct and drawdownPct of the account, after fees and slippage. sharpe: for one year. */
internal data class Score(val returnPct: Double, val drawdownPct: Double, val trades: Int = 0, val winPct: Double = 0.0, val factor: Double? = null, val sharpe: Double = 0.0) {
    /** What was earned for the worst fall on the way. */
    val calm get() = returnPct / maxOf(drawdownPct, 1.0)
}

/** One step of the walk. values: the numbers chosen on the candles before it; null when none of them was good enough, so it stayed out. */
internal data class Fold(val from: Long, val until: Long, val values: Map<String, Double>?, val learnedPct: Double, val earnedPct: Double, val trades: Int)

/**
 * What a strategy did in one market. learned: on the candles it was chosen on, which always looks best.
 * walked: on the candles after those, which it had not seen. last: on the newest fifth, looked at once at the very end.
 */
internal data class Walk(
    val market: String, val interval: String, val real: Boolean, val from: Long, val until: Long, val candles: Int,
    val learned: Score, val walked: Score, val costly: Score, val hold: Score, val wobbled: List<Double>,
    val folds: List<Fold>, val curve: List<Double>, val gains: List<Double>, val last: Score? = null, val lastHold: Score? = null
)

internal enum class Gauge { TRADES, COSTS, HOLD, MARKETS, STEADY, LUCK, LAST }
internal enum class Verdict { REJECTED, THIN, PROMISING }
/** checks: true passed, false failed, null could not be told. */
internal data class Trial(val recipe: Recipe, val walks: List<Walk>, val checks: Map<Gauge, Boolean?>, val verdict: Verdict, val tries: Int, val config: TradeConfig) {
    val interval get() = walks.first().interval
    /** The same rules on other candles are another try. */
    val key get() = recipe.key + "@" + interval
}

/**
 * Tries a written strategy the way it would have been used. The first four fifths of the candles are walked
 * through: numbers are chosen on a stretch, used on the next one, and so on. Only when everything
 * there holds is the newest fifth opened, one time.
 */
internal object Proving {
    const val FOLDS = 6
    private const val LEARN = 3
    const val LEAST = 600
    /** Fewer trades than this prove nothing, whatever they earned. */
    const val ENOUGH = 100
    private const val FEW = 5
    private const val LAST_FEW = 10

    private class Run(val equity: Double, val curve: List<Double>, val fills: List<Fill>)

    /** From the open of start to the close before until. The candle before start may already have given the signal. */
    private fun run(bars: List<Bar>, plan: Plan, config: TradeConfig, capital: Double, start: Int, until: Int): Run {
        val slot = FoxSlot(bars, config.copy(capital = capital), start - 1, plan)
        val curve = ArrayList<Double>(until - start)
        for (i in start - 1 until until) { slot.step(i, liquidate = i == until - 1); if (i >= start) curve += slot.equity }
        return Run(slot.equity, curve, slot.closed)
    }

    private fun score(capital: Double, curve: List<Double>, fills: List<Fill>, step: Long): Score {
        var peak = capital; var fall = 0.0; var was = capital
        val moves = DoubleArray(curve.size) { i -> val r = if (was > 0) curve[i] / was - 1 else 0.0; was = curve[i]; peak = maxOf(peak, was); fall = maxOf(fall, (peak - was) / peak * 100); r }
        val mean = moves.average(); val spread = sqrt(moves.sumOf { (it - mean) * (it - mean) } / moves.size)
        val won = fills.sumOf { maxOf(0.0, it.pnl) }; val lost = fills.sumOf { maxOf(0.0, -it.pnl) }
        return Score((curve.last() / capital - 1) * 100, fall, fills.size, if (fills.isEmpty()) 0.0 else 100.0 * fills.count { it.pnl > 0 } / fills.size, if (lost > 0) won / lost else null,
            if (spread < 1e-12) 0.0 else mean / spread * sqrt(365.0 * 86_400_000L / step))
    }

    /** Bought at the open of start and kept. */
    private fun hold(bars: List<Bar>, config: TradeConfig, start: Int, until: Int, step: Long): Score {
        val cost = (config.feeBps + config.slippageBps) / 10_000
        val units = config.capital * (1 - cost) / bars[start].open
        return score(config.capital, (start until until).map { units * bars[it].close * if (it == until - 1) 1 - cost else 1.0 }, emptyList(), step)
    }

    /** The choice that did best on these candles. Without a choice to make, the only one there is. */
    private fun choose(bars: List<Bar>, plans: List<Pair<Map<String, Double>, Plan>>, config: TradeConfig, start: Int, until: Int, step: Long): Pair<Int, Score>? {
        val all = plans.mapIndexed { i, (_, plan) -> i to run(bars, plan, config, config.capital, start, until).let { score(config.capital, it.curve, it.fills, step) } }
        return if (plans.size == 1) all.single() else all.filter { it.second.trades >= FEW && it.second.returnPct > 0 }.maxByOrNull { it.second.calm }
    }

    private class Path(val score: Score, val folds: List<Fold>, val curve: List<Double>, val gains: List<Double>)

    private fun walk(market: Tape, plans: List<Pair<Map<String, Double>, Plan>>, picks: List<Pair<Int, Score>?>, config: TradeConfig, parts: List<Triple<Int, Int, Int>>): Path {
        var money = config.capital
        val curve = ArrayList<Double>(); val fills = ArrayList<Fill>(); val gains = ArrayList<Double>()
        val folds = parts.mapIndexed { i, (_, test, end) ->
            val pick = picks[i]; val before = money
            val done = if (pick == null || money <= 0) null else run(market.bars, plans[pick.first].second, config, money, test, end)
            if (done == null) repeat(end - test) { curve += money } else {
                var at = money
                done.fills.forEach { gains += it.pnl / at; at += it.pnl }
                curve += done.curve; fills += done.fills; money = done.equity
            }
            Fold(market.bars[test].time, market.bars[end - 1].time + market.step, pick?.let { plans[it.first].first }, pick?.second?.returnPct ?: 0.0, if (before > 0) (money / before - 1) * 100 else 0.0, done?.fills?.size ?: 0)
        }
        return Path(score(config.capital, curve, fills, market.step), folds, curve, gains)
    }

    /** start, where the test begins, where it ends. */
    private fun parts(bars: Int): List<Triple<Int, Int, Int>> {
        val known = bars * 4 / 5
        val test = known / (FOLDS + LEARN + 1)
        val first = known - FOLDS * test
        // What lies before the first stretch lets the averages settle.
        return List(FOLDS) { i -> Triple(first + (i - LEARN) * test, first + i * test, first + (i + 1) * test) }
    }

    /** tries: how many different strategies were tried so far, this one included. */
    fun run(strategist: Strategist, markets: List<Tape>, config: TradeConfig, tries: Int, halt: () -> Unit = {}): Trial {
        require(markets.isNotEmpty() && config.feeBps <= 500 && config.slippageBps <= 500)
        for (m in markets) if (m.bars.size < LEAST) throw BadRule("${m.title} has ${m.bars.size} candles. At least $LEAST are needed.")
        val costly = config.copy(feeBps = config.feeBps * 2, slippageBps = config.slippageBps * 2)
        class Ready(val market: Tape, val plans: List<Pair<Map<String, Double>, Plan>>, val walk: Walk)
        val ready = markets.map { m ->
            val series = Series(m.bars)
            val parts = parts(m.bars.size)
            fun plans(stretch: Double) = strategist.choices.map { halt(); it to strategist.plan(series, it, stretch) }
            fun picks(plans: List<Pair<Map<String, Double>, Plan>>) = parts.map { (start, test, _) -> halt(); choose(m.bars, plans, config, start, test, m.step) }
            val plans = plans(1.0); val picks = picks(plans)
            val path = walk(m, plans, picks, config, parts)
            val wobbled = listOf(0.85, 1.15).map { k -> plans(k).let { p -> walk(m, p, picks(p), config, parts).score.returnPct } }
            val from = parts.first().second; val until = parts.last().third
            val learned = choose(m.bars, plans, config, from, until, m.step)?.second ?: Score(0.0, 0.0)
            Ready(m, plans, Walk(m.title, m.interval, m.real, m.bars[from].time, m.bars[until - 1].time + m.step, m.bars.size, learned, path.score,
                walk(m, plans, picks, costly, parts).score, hold(m.bars, config, from, until, m.step), wobbled, path.folds, thin(path.curve), path.gains))
        }
        val walks = ready.map { it.walk }
        val gains = walks.flatMap { it.gains }
        fun mean(of: (Walk) -> Double) = walks.map(of).average()
        val checks = linkedMapOf<Gauge, Boolean?>(
            Gauge.TRADES to (gains.size >= ENOUGH).let { if (it) true else null },
            Gauge.COSTS to (mean { it.costly.returnPct } > 0),
            Gauge.HOLD to (mean { it.walked.returnPct } > 0 && mean { it.walked.calm } > mean { it.hold.calm }),
            Gauge.MARKETS to if (walks.size < 2) null else walks.count { it.walked.returnPct > 0 } >= ceil(walks.size * 2 / 3.0),
            Gauge.STEADY to listOf(0, 1).all { k -> mean { it.wobbled[k] } > 0 },
            Gauge.LUCK to (strength(gains) > bar(tries)),
        )
        var done = walks
        // A strategy that loses is settled. Anything else that is missing is a lack of evidence.
        if (checks.values.all { it == true }) {
            done = ready.map { r ->
                halt()
                val n = r.market.bars.size; val known = n * 4 / 5; val learn = parts(n).let { (it.first().second - it.first().first) }
                val pick = choose(r.market.bars, r.plans, config, known - learn, known, r.market.step)
                val last = if (pick == null) Score(0.0, 0.0) else run(r.market.bars, r.plans[pick.first].second, costly, costly.capital, known, n).let { score(costly.capital, it.curve, it.fills, r.market.step) }
                r.walk.copy(last = last, lastHold = hold(r.market.bars, config, known, n, r.market.step))
            }
            checks[Gauge.LAST] = if (done.sumOf { it.last!!.trades } < LAST_FEW) null else done.map { it.last!!.returnPct }.average() > 0
        }
        val verdict = when {
            // Not better than luck is no proof against it, only too little for it.
            checks.any { (c, ok) -> ok == false && c != Gauge.LUCK } && (checks[Gauge.TRADES] == true || checks[Gauge.COSTS] == false) -> Verdict.REJECTED
            checks[Gauge.LAST] == true -> Verdict.PROMISING
            else -> Verdict.THIN
        }
        return Trial(strategist.recipe, done, checks, verdict, tries, config)
    }

    /** The numbers to go on with from now, those that did best on the newest stretch, and whether they earned anything there. */
    fun today(strategist: Strategist, market: Tape, config: TradeConfig): Pair<Map<String, Double>, Boolean> {
        val n = market.bars.size
        val learn = parts(n).let { it.first().second - it.first().first }
        val series = Series(market.bars)
        val plans = strategist.choices.map { it to strategist.plan(series, it) }
        choose(market.bars, plans, config, n - learn, n, market.step)?.let { return plans[it.first].first to (it.second.returnPct > 0) }
        // It is pretend money, so the least bad is followed and called that.
        return plans.maxBy { (_, plan) -> run(market.bars, plan, config, config.capital, n - learn, n).let { score(config.capital, it.curve, it.fills, market.step) }.calm }.first to false
    }

    /** How many standard errors the average trade lies above nothing. */
    fun strength(gains: List<Double>): Double {
        if (gains.size < 2) return 0.0
        val m = gains.average(); val d = sqrt(gains.sumOf { (it - m) * (it - m) } / (gains.size - 1))
        return if (d < 1e-12) 0.0 else m / (d / sqrt(gains.size.toDouble()))
    }
    /** The more was tried, the better the best of it looks by luck alone, so the higher this lies: one chance in twenty, shared by all tries. */
    fun bar(tries: Int) = quantile(1 - 0.05 / maxOf(1, tries))

    /** Inverse of the normal distribution above one half, after Abramowitz and Stegun 26.2.23; off by less than 0.00045. */
    private fun quantile(p: Double): Double {
        val t = sqrt(-2 * ln(1 - p))
        return t - (2.515517 + 0.802853 * t + 0.010328 * t * t) / (1 + 1.432788 * t + 0.189269 * t * t + 0.001308 * t * t * t)
    }
    private fun thin(curve: List<Double>) = if (curve.size <= 120) curve else List(120) { curve[(it.toLong() * (curve.size - 1) / 119).toInt()] }
}

internal fun signed(n: Double) = (if (n > 0) "+" else "") + amount(n)
internal fun Map<String, Double>.say() = entries.joinToString(", ") { "${it.key} = ${plain(it.value)}" }
internal fun plain(n: Double) = if (n == Math.rint(n) && abs(n) < 1e9) n.toLong().toString() else n.toString()
internal fun day(time: Long) = Instant.ofEpochMilli(time).toString().take(10)

/** For the model and for sharing. */
internal fun Trial.say(): String = buildString {
    appendLine("${recipe.name}: $verdict. Simulation with pretend money${if (walks.all { it.real }) " on real past prices" else ""}; no order was placed.")
    appendLine("Costs for each side: ${plain(config.feeBps)} bps fee, ${plain(config.slippageBps)} bps slippage. Risk per trade ${plain(config.riskPct)}%. Different strategies tried so far: $tries.")
    for (w in walks) {
        appendLine("${w.market} ${w.interval}, ${w.candles} candles. Walk-forward ${day(w.from)} to ${day(w.until)}, on candles it was not chosen on:")
        appendLine("  return ${signed(w.walked.returnPct)}%, worst fall ${amount(w.walked.drawdownPct)}%, ${w.walked.trades} trades, ${amount(w.walked.winPct)}% won, profit factor ${w.walked.factor?.let(::amount) ?: "n/a"}, Sharpe ${amount(w.walked.sharpe)}")
        appendLine("  double costs ${signed(w.costly.returnPct)}% | buy and hold ${signed(w.hold.returnPct)}%, worst fall ${amount(w.hold.drawdownPct)}% | periods 15% shorter and longer ${w.wobbled.joinToString { signed(it) + "%" }} | the same time with hindsight ${signed(w.learned.returnPct)}%")
        if (recipe.params.isNotEmpty()) appendLine("  steps: " + w.folds.joinToString("; ") { f -> f.values?.let { "${it.say()} → ${signed(f.earnedPct)}%" } ?: "stayed out" })
        w.last?.let { appendLine("  newest fifth, opened once, at double costs: ${signed(it.returnPct)}%, ${it.trades} trades; buy and hold ${signed(w.lastHold!!.returnPct)}%") }
    }
    appendLine("Checks: " + checks.entries.joinToString("; ") { (c, ok) -> c.say() + " " + when (ok) { true -> "yes"; false -> "NO"; null -> "cannot be told" } })
    append("PROMISING means worth trying with pretend money on live prices, never that it will earn. THIN means too little evidence. REJECTED means it did not hold.")
}
private fun Gauge.say() = when (this) {
    Gauge.TRADES -> "at least ${Proving.ENOUGH} trades"; Gauge.COSTS -> "earns at double costs"; Gauge.HOLD -> "earns more than buy and hold for the same fall"; Gauge.MARKETS -> "works in two of three markets"
    Gauge.STEADY -> "survives other periods"; Gauge.LUCK -> "better than luck after so many tries"; Gauge.LAST -> "holds on the newest fifth"
}
