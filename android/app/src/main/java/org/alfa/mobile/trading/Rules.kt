package org.alfa.mobile.trading

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Why a rule cannot be used, in words that whoever wrote it can act on. */
internal class BadRule(say: String) : IllegalArgumentException(say)

/** The candles of one market, and every series that was already worked out on them. */
internal class Series(val bars: List<Bar>) {
    val open = DoubleArray(bars.size) { bars[it].open }
    val high = DoubleArray(bars.size) { bars[it].high }
    val low = DoubleArray(bars.size) { bars[it].low }
    val close = DoubleArray(bars.size) { bars[it].close }
    val volume = DoubleArray(bars.size) { bars[it].volume }
    private val known = object : LinkedHashMap<String, DoubleArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, DoubleArray>) = size > 160
    }
    fun once(key: String, work: () -> DoubleArray): DoubleArray = known[key] ?: work().also { known[key] = it }
}

/** values: what the named numbers stand for. stretch: makes every period longer or shorter, to see whether a rule hangs on one exact number. */
internal class Setting(val series: Series, val values: Map<String, Double>, val stretch: Double = 1.0)

/**
 * A condition or a number about candles, such as "rsi(14) crosses above 30 and close > ema(200)".
 * It is read, never run as a program. No part of it can look ahead: each value at a candle comes
 * from that candle and earlier ones. Until there are enough candles it is NaN, which is neither
 * true nor false, so "not" cannot turn a missing value into a signal.
 */
internal class Rule private constructor(val text: String, private val root: Node) {
    val names: Set<String> = HashSet<String>().also { root.names(it) }
    fun on(s: Setting): DoubleArray = root.at(s)

    private abstract class Node(val truth: Boolean, val parts: List<Node>) {
        abstract fun at(s: Setting): DoubleArray
        /** The same words with the numbers filled in, to recognise what was worked out before. */
        abstract fun key(s: Setting): String
        open fun names(into: MutableSet<String>) { parts.forEach { it.names(into) } }
        /** A number that is the same for every candle. */
        open fun fixed(s: Setting): Double? = null
    }

    private class Number(val value: Double) : Node(false, emptyList()) {
        override fun at(s: Setting) = DoubleArray(s.series.bars.size) { value }
        override fun key(s: Setting) = value.toString()
        override fun fixed(s: Setting) = value
    }
    private class Named(val name: String) : Node(false, emptyList()) {
        private fun value(s: Setting) = s.values[name] ?: throw BadRule("$name has no value. Put it in params.")
        override fun at(s: Setting) = value(s).let { v -> DoubleArray(s.series.bars.size) { v } }
        override fun key(s: Setting) = value(s).toString()
        override fun fixed(s: Setting) = value(s)
        override fun names(into: MutableSet<String>) { into += name }
    }
    private class Price(val name: String) : Node(false, emptyList()) {
        override fun at(s: Setting) = when (name) {
            "open" -> s.series.open; "high" -> s.series.high; "low" -> s.series.low; "volume" -> s.series.volume
            "hour" -> s.series.once(name) { DoubleArray(s.series.bars.size) { Math.floorMod(s.series.bars[it].time / 3_600_000L, 24L).toDouble() } }
            // 1 is Monday. 1970-01-01 was a Thursday.
            "weekday" -> s.series.once(name) { DoubleArray(s.series.bars.size) { (Math.floorMod(s.series.bars[it].time / 86_400_000L + 3L, 7L) + 1L).toDouble() } }
            else -> s.series.close
        }
        override fun key(s: Setting) = name
    }
    private class Before(val of: Node, val back: Int) : Node(of.truth, listOf(of)) {
        override fun at(s: Setting) = of.at(s).let { v -> DoubleArray(v.size) { if (it < back) Double.NaN else v[it - back] } }
        override fun key(s: Setting) = "${of.key(s)}[$back]"
    }
    private class Sum(val sign: Char, val a: Node, val b: Node) : Node(false, listOf(a, b)) {
        private fun of(x: Double, y: Double) = when (sign) { '+' -> x + y; '-' -> x - y; '*' -> x * y; else -> x / y }.let { if (it.isFinite()) it else Double.NaN }
        override fun at(s: Setting): DoubleArray { val x = a.at(s); val y = b.at(s); return DoubleArray(x.size) { of(x[it], y[it]) } }
        override fun key(s: Setting) = "(${a.key(s)}$sign${b.key(s)})"
        override fun fixed(s: Setting): Double? { return of(a.fixed(s) ?: return null, b.fixed(s) ?: return null) }
    }
    private class Compare(val how: String, val a: Node, val b: Node) : Node(true, listOf(a, b)) {
        override fun at(s: Setting): DoubleArray {
            val x = a.at(s); val y = b.at(s)
            return DoubleArray(x.size) { i ->
                if (x[i].isNaN() || y[i].isNaN()) Double.NaN else when (how) {
                    ">" -> x[i] > y[i]; "<" -> x[i] < y[i]; ">=" -> x[i] >= y[i]; "<=" -> x[i] <= y[i]
                    else -> {
                        if (i == 0 || x[i - 1].isNaN() || y[i - 1].isNaN()) return@DoubleArray Double.NaN
                        if (how == "above") x[i] > y[i] && x[i - 1] <= y[i - 1] else x[i] < y[i] && x[i - 1] >= y[i - 1]
                    }
                }.let { if (it) 1.0 else 0.0 }
            }
        }
        override fun key(s: Setting) = "(${a.key(s)} $how ${b.key(s)})"
    }
    private class Join(val how: String, val a: Node, val b: Node?) : Node(true, listOfNotNull(a, b)) {
        override fun at(s: Setting): DoubleArray {
            val x = a.at(s); val y = b?.at(s)
            return DoubleArray(x.size) { i ->
                if (x[i].isNaN() || y != null && y[i].isNaN()) Double.NaN
                else when (how) { "and" -> minOf(x[i], y!![i]); "or" -> maxOf(x[i], y!![i]); else -> 1.0 - x[i] }
            }
        }
        override fun key(s: Setting) = "($how ${a.key(s)} ${b?.key(s).orEmpty()})"
    }

    /** periods: which arguments count candles. They must be the same for every candle, and can be stretched. */
    private class Call(val name: String, val of: Node?, val args: List<Node>) : Node(false, listOfNotNull(of) + args) {
        private fun numbers(s: Setting): List<Double> {
            val periods = KNOWN.getValue(name).periods
            return args.mapIndexed { i, a ->
                val v = a.fixed(s) ?: throw BadRule("The numbers inside $name(…) must be fixed or named in params.")
                if (i >= periods) { if (v <= 0 || v > 20) throw BadRule("$name: $v is out of range (above 0, up to 20)."); v }
                else {
                    if (v != Math.rint(v) || v < 1 || v > LONGEST) throw BadRule("$name: a period is a whole number from 1 to $LONGEST, not $v.")
                    if (s.stretch == 1.0) v else (v * s.stretch).roundToInt().coerceIn(if (v > 1) 2 else 1, LONGEST).toDouble()
                }
            }
        }
        override fun key(s: Setting) = "$name(${of?.key(s).orEmpty()};${numbers(s).joinToString(",")})"
        override fun at(s: Setting): DoubleArray {
            val n = numbers(s)
            val c = s.series
            val p = n.first().toInt()
            return c.once(key(s)) {
                val x = of?.at(s)
                when (name) {
                    "sma" -> mean(x ?: c.close, p)
                    "ema" -> ema(x ?: c.close, p)
                    "std" -> spread(x ?: c.close, p)
                    "rsi" -> rsi(x ?: c.close, p)
                    "change" -> (x ?: c.close).let { v -> DoubleArray(v.size) { i -> if (i < p || v[i - p] == 0.0) Double.NaN else (v[i] / v[i - p] - 1) * 100 } }
                    // The candle itself is left out, so that a close can break through them.
                    "highest" -> edge(x ?: c.high, p, 1)
                    "lowest" -> edge(x ?: c.low, p, -1)
                    "atr" -> smooth(DoubleArray(c.close.size) { i -> if (i == 0) Double.NaN else maxOf(c.high[i] - c.low[i], abs(c.high[i] - c.close[i - 1]), abs(c.low[i] - c.close[i - 1])) }, p)
                    "upper", "lower" -> {
                        val v = x ?: c.close
                        val m = mean(v, p); val d = spread(v, p); val k = (n.getOrNull(1) ?: 2.0) * if (name == "upper") 1 else -1
                        DoubleArray(v.size) { m[it] + k * d[it] }
                    }
                    "stoch" -> DoubleArray(c.close.size) { i ->
                        if (i < p - 1) return@DoubleArray Double.NaN
                        var hi = c.high[i]; var lo = c.low[i]
                        for (j in i - p + 1 until i) { hi = maxOf(hi, c.high[j]); lo = minOf(lo, c.low[j]) }
                        if (hi == lo) 50.0 else (c.close[i] - lo) / (hi - lo) * 100
                    }
                    "macd", "macd_signal" -> {
                        val fast = ema(c.close, p); val slow = ema(c.close, n[1].toInt())
                        val line = DoubleArray(fast.size) { fast[it] - slow[it] }
                        if (name == "macd") line else ema(line, n[2].toInt())
                    }
                    else -> error(name)
                }
            }
        }
    }

    private class Form(val least: Int, val most: Int, val periods: Int, val source: Boolean)

    private class Reader(val text: String) {
        private val words = Regex("\\s*(?:([0-9]+(?:\\.[0-9]+)?)|([a-z_][a-z0-9_]*)|(>=|<=|[-+*/()<>,\\[\\]]))", RegexOption.IGNORE_CASE).let { r ->
            val out = ArrayList<String>()
            var at = 0
            val t = text.trimEnd()
            while (at < t.length) {
                val m = r.matchAt(t, at) ?: throw BadRule("\"${t.substring(at).trim().take(12)}\" is not understood in: $text")
                out += m.value.trim().lowercase(); at = m.range.last + 1
            }
            out
        }
        private var i = 0
        private var depth = 0
        private val now get() = words.getOrNull(i).orEmpty()
        private fun take(w: String) = (now == w).also { if (it) i++ }
        private fun must(w: String) { if (!take(w)) throw BadRule("Expected \"$w\" ${if (now.isEmpty()) "at the end" else "before \"$now\""} in: $text") }
        private fun truth(n: Node) = if (n.truth) n else throw BadRule("A condition is needed, such as close > sma(50), in: $text")
        private fun number(n: Node) = if (!n.truth) n else throw BadRule("A condition cannot be used as a number in: $text")

        fun whole(): Node { val n = either(); if (i < words.size) throw BadRule("\"$now\" is not expected there in: $text"); return n }
        private fun either(): Node {
            if (++depth > 30) throw BadRule("Too many brackets in: $text")
            var a = both()
            while (take("or")) a = Join("or", truth(a), truth(both()))
            depth--
            return a
        }
        private fun both(): Node { var a = turned(); while (take("and")) a = Join("and", truth(a), truth(turned())); return a }
        private fun turned(): Node = if (!take("not")) compared() else { if (++depth > 30) throw BadRule("Too long: $text"); Join("not", truth(turned()), null).also { depth-- } }
        private fun compared(): Node {
            val a = added()
            val how = when {
                now in setOf(">", "<", ">=", "<=") -> words[i++]
                now == "crosses" || now == "cross" -> { i++; if (now != "above" && now != "below") throw BadRule("Write crosses above or crosses below in: $text"); words[i++] }
                else -> return a
            }
            return Compare(how, number(a), number(added()))
        }
        private fun added(): Node { var a = scaled(); while (now == "+" || now == "-") { val s = words[i++][0]; a = Sum(s, number(a), number(scaled())) }; return a }
        private fun scaled(): Node { var a = signed(); while (now == "*" || now == "/") { val s = words[i++][0]; a = Sum(s, number(a), number(signed())) }; return a }
        private fun signed(): Node = if (!take("-")) atom() else { if (++depth > 30) throw BadRule("Too long: $text"); Sum('-', Number(0.0), number(signed())).also { depth-- } }
        private fun atom(): Node {
            val w = now
            if (w.isEmpty()) throw BadRule("Something is missing at the end of: $text")
            i++
            var n: Node = when {
                w == "(" -> either().also { must(")") }
                w[0].isDigit() -> Number(w.toDouble())
                !w[0].isLetter() -> throw BadRule("\"$w\" is not expected there in: $text")
                w in PRICES -> Price(w)
                w in KNOWN -> called(w)
                now == "(" -> throw BadRule("There is no function $w. Known: ${KNOWN.keys.joinToString()}.")
                w in WORDS -> throw BadRule("\"$w\" is not expected there in: $text")
                else -> Named(w)
            }
            if (take("[")) {
                val back = now.toIntOrNull() ?: throw BadRule("Inside [ ] stands how many candles ago, such as close[1], in: $text")
                if (back > LONGEST) throw BadRule("At most $LONGEST candles ago.")
                i++; must("]")
                n = Before(n, back)
            }
            return n
        }
        private fun called(name: String): Node {
            val form = KNOWN.getValue(name)
            must("(")
            val args = ArrayList<Node>()
            if (now != ")") do args += number(either()) while (take(","))
            must(")")
            // sma(20) is about the close, sma(volume, 20) about the volume.
            val of = if (form.source && args.size > form.least && !fixed(args.first())) args.removeAt(0) else null
            if (args.size !in form.least..form.most) throw BadRule("$name takes ${HOW.getValue(name)}.")
            args.find { !fixed(it) }?.let { throw BadRule("The numbers inside $name(…) must be fixed or named in params, as in ${HOW.getValue(name)}.") }
            return Call(name, of, args)
        }
        private fun fixed(n: Node): Boolean = n is Number || n is Named || n is Sum && fixed(n.a) && fixed(n.b)
    }

    companion object {
        const val LONGEST = 400
        private val PRICES = setOf("open", "high", "low", "close", "volume", "hour", "weekday")
        private val KNOWN = linkedMapOf(
            "sma" to Form(1, 1, 1, true), "ema" to Form(1, 1, 1, true), "rsi" to Form(1, 1, 1, true), "atr" to Form(1, 1, 1, false),
            "highest" to Form(1, 1, 1, true), "lowest" to Form(1, 1, 1, true), "change" to Form(1, 1, 1, true), "std" to Form(1, 1, 1, true),
            "upper" to Form(1, 2, 1, true), "lower" to Form(1, 2, 1, true), "stoch" to Form(1, 1, 1, false),
            "macd" to Form(2, 2, 2, false), "macd_signal" to Form(3, 3, 3, false)
        )
        private val HOW = mapOf("sma" to "sma(20) or sma(volume, 20)", "ema" to "ema(20)", "rsi" to "rsi(14)", "atr" to "atr(14)", "highest" to "highest(20)", "lowest" to "lowest(20)",
            "change" to "change(10), in percent", "std" to "std(20)", "upper" to "upper(20, 2)", "lower" to "lower(20, 2)", "stoch" to "stoch(14)", "macd" to "macd(12, 26)", "macd_signal" to "macd_signal(12, 26, 9)")
        private val WORDS = setOf("and", "or", "not", "crosses", "cross", "above", "below")
        /** Words that a named number cannot have. */
        val TAKEN = PRICES + KNOWN.keys + WORDS

        /** A condition, which is true or false at each candle. */
        fun condition(text: String): Rule {
            if (text.length > 400) throw BadRule("A rule may have up to 400 characters.")
            val root = Reader(text).whole()
            if (!root.truth) throw BadRule("A condition is needed, such as close > sma(50), not only a number: $text")
            return Rule(text.trim(), root)
        }

        private inline fun rolled(v: DoubleArray, n: Int, of: (Int) -> Double): DoubleArray {
            var good = 0
            return DoubleArray(v.size) { i -> good = if (v[i].isNaN()) 0 else good + 1; if (good < n) Double.NaN else of(i) }
        }
        // Summed anew for every candle: a running sum would carry rounding from candles that are long gone.
        fun mean(v: DoubleArray, n: Int) = rolled(v, n) { i -> var s = 0.0; for (j in i - n + 1..i) s += v[j]; s / n }
        fun spread(v: DoubleArray, n: Int) = rolled(v, n) { i -> var s = 0.0; for (j in i - n + 1..i) s += v[j]; val m = s / n; var q = 0.0; for (j in i - n + 1..i) q += (v[j] - m) * (v[j] - m); sqrt(q / n) }
        fun edge(v: DoubleArray, n: Int, side: Int) = DoubleArray(v.size) { i ->
            if (i < n) Double.NaN else { var e = v[i - n]; for (j in i - n + 1 until i) e = if (v[j].isNaN()) Double.NaN else if (side > 0) maxOf(e, v[j]) else minOf(e, v[j]); e }
        }
        /** Begins with the plain mean of its first n values. */
        private fun eased(v: DoubleArray, n: Int, part: Double): DoubleArray {
            var good = 0; var x = 0.0
            return DoubleArray(v.size) { i ->
                if (v[i].isNaN()) { good = 0; x = 0.0; return@DoubleArray Double.NaN }
                good++
                if (good <= n) x += v[i] / n else x += (v[i] - x) * part
                if (good < n) Double.NaN else x
            }
        }
        fun ema(v: DoubleArray, n: Int) = eased(v, n, 2.0 / (n + 1))
        fun smooth(v: DoubleArray, n: Int) = eased(v, n, 1.0 / n)
        fun rsi(v: DoubleArray, n: Int): DoubleArray {
            fun moves(side: Int) = smooth(DoubleArray(v.size) { i -> if (i == 0) Double.NaN else (v[i] - v[i - 1]).let { if (it.isNaN()) it else maxOf(0.0, it * side) } }, n)
            val up = moves(1); val down = moves(-1)
            return DoubleArray(v.size) { i -> if (up[i].isNaN()) Double.NaN else if (up[i] + down[i] == 0.0) 50.0 else 100 * up[i] / (up[i] + down[i]) }
        }
    }
}

/** How far a stop or a target lies from the entry: in percent, or in times the usual range of a candle. */
internal class Reach private constructor(private val number: Double?, private val name: String?, private val ranges: Boolean) {
    val names get() = setOfNotNull(name)
    /** In percent of the close. NaN where it is not known yet. */
    fun on(s: Setting): DoubleArray {
        val k = number ?: s.values[name] ?: throw BadRule("$name has no value. Put it in params.")
        if (k <= 0) throw BadRule("A stop or target must be above 0.")
        if (!ranges) return DoubleArray(s.series.bars.size) { k }
        val period = (14 * s.stretch).roundToInt()
        val atr = s.series.once("atr(;$period.0)") { ATR.on(Setting(s.series, mapOf("n" to period.toDouble()))) }
        return DoubleArray(atr.size) { atr[it] * k / s.series.close[it] * 100 }
    }
    companion object {
        /** atr as a number that differs from candle to candle. */
        private object ATR { fun on(s: Setting): DoubleArray { val c = s.series; val n = s.values.getValue("n").toInt()
            return Rule.smooth(DoubleArray(c.close.size) { i -> if (i == 0) Double.NaN else maxOf(c.high[i] - c.low[i], abs(c.high[i] - c.close[i - 1]), abs(c.low[i] - c.close[i - 1])) }, n) } }
        fun of(text: String): Reach {
            val m = Regex("(?:([0-9]+(?:\\.[0-9]+)?)|([a-z][a-z0-9_]*))\\s*(%|atr)", RegexOption.IGNORE_CASE).matchEntire(text.trim()) ?: throw BadRule("Write a stop or target as 2% or as 1.5 atr, not: $text")
            return Reach(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].lowercase().ifEmpty { null }, m.groupValues[3].equals("atr", true))
        }
    }
}

/**
 * A strategy as it is written down. long and short: when to enter. exit and cover: when to leave them
 * earlier than at the stop or target. params: numbers that may be chosen from a few values, on past candles only.
 */
internal data class Recipe(
    val name: String, val long: String, val short: String = "", val exit: String = "", val cover: String = "",
    val stop: String = "2%", val target: String = "", val params: Map<String, List<Double>> = emptyMap(), val why: String = ""
) {
    /** What makes it the same strategy, whatever it is called. */
    val key get() = listOf(long, short, exit, cover, stop, target, params.toSortedMap().toString()).joinToString("|") { it.lowercase().replace(Regex("\\s+"), " ").trim() }
}

/** What to do after each closed candle. Worked out once for all candles, which is safe because nothing in it looks ahead. */
internal class Plan(
    /** 1 to enter long, -1 to enter short. */ val entries: IntArray,
    /** 1 to leave a long, 2 to leave a short, 3 for either. */ val exits: IntArray,
    /** In percent. No target is NaN. */ val stops: DoubleArray, val targets: DoubleArray
)

/** A recipe whose every word was understood. */
internal class Strategist(val recipe: Recipe) {
    private val long = recipe.long.ifBlank { null }?.let(Rule::condition)
    private val short = recipe.short.ifBlank { null }?.let(Rule::condition)
    private val exit = recipe.exit.ifBlank { null }?.let(Rule::condition)
    private val cover = recipe.cover.ifBlank { null }?.let(Rule::condition)
    private val stop = Reach.of(recipe.stop)
    private val target = recipe.target.ifBlank { null }?.let(Reach::of)
    /** Every choice of numbers, the first value of each name first. */
    val choices: List<Map<String, Double>>

    init {
        if (recipe.name.isBlank() || recipe.name.length > 60 || recipe.name.any { it.isISOControl() }) throw BadRule("A strategy needs a name of up to 60 characters.")
        if (long == null && short == null) throw BadRule("Say when to enter: long, short or both.")
        if (exit != null && long == null || cover != null && short == null) throw BadRule("exit belongs to long and cover belongs to short.")
        val used = listOfNotNull(long, short, exit, cover).flatMap { it.names } .toSet() + stop.names + target?.names.orEmpty()
        recipe.params.forEach { (k, v) ->
            if (!Regex("[a-z][a-z0-9_]{0,15}").matches(k) || k in Rule.TAKEN) throw BadRule("$k cannot be the name of a number.")
            if (v.isEmpty() || v.size > 12 || v.any { !it.isFinite() } || v.distinct().size != v.size) throw BadRule("$k needs 1 to 12 different numbers.")
        }
        (used - recipe.params.keys).firstOrNull()?.let { throw BadRule("$it is not known. It is neither a price nor a function, and params does not name it.") }
        (recipe.params.keys - used).firstOrNull()?.let { throw BadRule("$it is in params but no rule uses it.") }
        if (recipe.params.values.fold(1L) { a, b -> a * b.size } > MOST) throw BadRule("At most $MOST choices of numbers together. More of them find luck, not a rule.")
        choices = recipe.params.entries.fold(listOf(emptyMap())) { all, (k, v) -> all.flatMap { m -> v.map { m + (k to it) } } }
    }

    fun plan(series: Series, values: Map<String, Double>, stretch: Double = 1.0): Plan {
        val s = Setting(series, values, stretch)
        val n = series.bars.size
        val up = long?.on(s); val down = short?.on(s); val out = exit?.on(s); val back = cover?.on(s)
        val stops = stop.on(s)
        return Plan(
            IntArray(n) { i -> if (stops[i].isNaN()) 0 else (if (up != null && up[i] == 1.0) 1 else 0) - (if (down != null && down[i] == 1.0) 1 else 0) },
            // A signal for the other side ends the position as well.
            IntArray(n) { i -> (if (out != null && out[i] == 1.0 || down != null && down[i] == 1.0) 1 else 0) + (if (back != null && back[i] == 1.0 || up != null && up[i] == 1.0) 2 else 0) },
            stops, target?.on(s) ?: DoubleArray(n) { Double.NaN }
        )
    }

    companion object { const val MOST = 60 }
}
