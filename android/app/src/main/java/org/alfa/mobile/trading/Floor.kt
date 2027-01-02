package org.alfa.mobile.trading

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.alfa.mobile.replace
import java.io.File
import java.util.UUID

/**
 * An account with pretend money that follows one strategy on live prices. Everything is decided when it
 * begins: the rules, the numbers and the costs. What it did since is worked out again from the
 * candles, so nothing is missed while the app is closed and nothing can be made prettier afterwards.
 */
internal data class Account(
    val id: String, val recipe: Recipe, val values: Map<String, Double>, val market: String, val interval: String, val config: TradeConfig,
    /** The moment it began, and the first candle that it may decide on: one that closed after that moment. */
    val began: Long, val first: Long, val ended: Long? = null,
    /** None of its numbers earned anything on the newest candles before it began. */
    val weak: Boolean = false
)
/** price: the newest one. at: when it was asked for. open: the newest candle is still changing. */
internal class Stand(val paper: Account, val bars: List<Bar>, val equity: Double, val trades: List<Fill>, val position: FoxPosition?, val drawdownPct: Double, val price: Double, val curve: List<Double>, val at: Long, val full: Boolean)

/** What was tried and what came of it, and the accounts with pretend money. All of it stays in the app's private storage. */
internal class Floor(private val dir: File, val exchange: Exchange = Exchange(File(dir, "candles")), private val clock: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private val book = File(dir, "book.json")
    /** Grows when something is saved or removed, so that a screen knows to read again. */
    var version by mutableIntStateOf(0); private set

    private fun file() = runCatching { JsonParser.parseString(book.readText()).asJsonObject }.getOrElse {
        // A book that cannot be read is put aside, not written over.
        if (book.isFile) book.renameTo(File(dir, "book-${clock()}.broken"))
        JsonObject()
    }
    private fun save(tries: Int, all: List<Trial>) {
        dir.mkdirs()
        replace(book, JsonObject().apply { addProperty("v", 1); addProperty("tries", tries); add("trials", JsonArray().apply { all.forEach { add(it.json()) } }) }.toString())
        version++
    }
    private fun read(o: JsonObject) = (o["trials"] as? JsonArray)?.mapNotNull { runCatching { trial(it.asJsonObject) }.getOrNull() }.orEmpty()

    /** The newest first. */
    fun trials(): List<Trial> = synchronized(lock) { read(file()) }
    fun find(name: String) = trials().let { all -> all.find { it.recipe.name == name } ?: all.find { it.recipe.name.equals(name.trim(), true) } }

    /** Tries it and writes down what came of it, also when it failed. */
    fun test(recipe: Recipe, tapes: List<Tape>, config: TradeConfig, halt: () -> Unit = {}): Trial {
        val strategist = Strategist(recipe)
        val key = recipe.key + "@" + tapes.first().interval
        val tries = synchronized(lock) { file().let { o -> (o["tries"]?.asInt ?: 0) + if (read(o).any { it.key == key }) 0 else 1 } }
        // The well known ones are well known because they did well: taking one of them is a choice among all of them.
        val done = Proving.run(strategist, tapes, config, maxOf(1, tries, if (READY.any { it.key == recipe.key }) READY.size else 1), halt)
        synchronized(lock) {
            val o = file(); val all = read(o)
            val same = all.any { it.key == key }
            save((o["tries"]?.asInt ?: 0) + if (same) 0 else 1, (listOf(done) + all.filter { it.key != key && (it.recipe.name != recipe.name || it.interval != done.interval) }).take(MOST))
        }
        return done
    }

    /** Taking it out of the book does not make it untried. */
    fun forget(t: Trial) = synchronized(lock) { val o = file(); save(o["tries"]?.asInt ?: 0, read(o).filter { it.key != t.key }) }
    val tries get() = synchronized(lock) { file()["tries"]?.asInt ?: 0 }

    private val desk = File(dir, "paper")
    fun papers(): List<Account> = synchronized(lock) { desk.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f -> runCatching { paper(JsonParser.parseString(f.readText()).asJsonObject) }.getOrNull() }.sortedByDescending { it.began } }
    private fun keep(p: Account) { desk.mkdirs(); replace(File(desk, "${p.id}.json"), p.json().toString()); version++ }

    /** Begins now. The first decision is at the close of the candle that is running, and the first entry at the open after it. */
    fun begin(recipe: Recipe, market: String, interval: String, config: TradeConfig, halt: () -> Unit = {}): Account {
        val strategist = Strategist(recipe)
        val name = Exchange.name(market); val step = Exchange.step(interval)
        if (papers().count { it.ended == null } >= ACCOUNTS) throw BadRule("There are $ACCOUNTS accounts with pretend money already. End one first.")
        if (papers().any { it.ended == null && it.recipe.key == recipe.key && it.market == name && it.interval == interval }) throw BadRule("This strategy already trades $name $interval with pretend money.")
        val past = exchange.history(name, interval, LEARNED, halt).bars
        if (past.size < Proving.LEAST) throw BadRule("$name has ${past.size} candles of $interval. At least ${Proving.LEAST} are needed.")
        val (values, earned) = Proving.today(strategist, Tape(name, past), config)
        val p = Account(UUID.randomUUID().toString(), recipe, values, name, interval, config, clock(), past.last().time + step, weak = !earned)
        synchronized(lock) { desk.mkdirs(); replace(tape(p), Exchange.csv(past.takeLast(WARM))); keep(p) }
        return p
    }
    private fun tape(p: Account) = File(desk, "${p.id}.csv")
    private fun bars(p: Account) = tape(p).readLines().drop(1).map { l -> l.split(',').let { Bar(it[0].toLong(), it[1].toDouble(), it[2].toDouble(), it[3].toDouble(), it[4].toDouble(), it[5].toDouble()) } }

    /** Fetches what happened since, and works out where the account stands. */
    fun stand(p: Account, halt: () -> Unit = {}): Stand {
        var now: Bar? = null
        var bars = synchronized(lock) { bars(p) }
        if (p.ended == null && bars.size < WARM + LIVE) {
            val more = exchange.after(bars.last(), p.market, p.interval, halt)
            now = more.now
            if (more.bars.isNotEmpty()) synchronized(lock) {
                // Another look may have saved some of them already.
                val saved = bars(p)
                bars = saved + more.bars.filter { it.time > saved.last().time }
                if (tape(p).isFile) replace(tape(p), Exchange.csv(bars))
            }
        }
        return stand(p, if (now != null && now.time > bars.last().time) bars + now else bars, clock(), bars.size >= WARM + LIVE)
    }

    /** An account that was ended closes what it holds at the last price it saw. */
    fun end(p: Account): Account {
        val last = runCatching { stand(p) }.getOrNull()
        return synchronized(lock) { p.copy(ended = clock()).also { if (tape(p).isFile) { last?.let { s -> replace(tape(p), Exchange.csv(s.bars)) }; keep(it) } } }
    }
    fun remove(p: Account) = synchronized(lock) { File(desk, "${p.id}.json").delete(); tape(p).delete(); version++ }

    companion object {
        private const val MOST = 60
        private const val ACCOUNTS = 12
        private const val WARM = 1_200
        private const val LEARNED = 5_000
        private const val LIVE = 9_000

        fun stand(p: Account, bars: List<Bar>, at: Long = 0, full: Boolean = false): Stand {
            val from = bars.indexOfFirst { it.time >= p.first }
            if (from < 0) return Stand(p, bars, p.config.capital, emptyList(), null, 0.0, bars.last().close, emptyList(), at, full)
            val slot = FoxSlot(bars, p.config, from, Strategist(p.recipe).plan(Series(bars), p.values))
            val curve = ArrayList<Double>()
            for (i in from until bars.size) { slot.step(i, liquidate = p.ended != null && i == bars.lastIndex); curve += slot.equity }
            var peak = p.config.capital; var fall = 0.0
            for (e in curve) { peak = maxOf(peak, e); fall = maxOf(fall, (peak - e) / peak * 100) }
            return Stand(p, bars, slot.equity, slot.closed.toList(), slot.position, fall, bars.last().close, curve, at, full)
        }

        /** Well known beginnings, to try and to change. None of them is advice. */
        val READY = listOf(
            Recipe("Trend: two averages", "ema(fast) crosses above ema(slow)", exit = "ema(fast) crosses below ema(slow)", stop = "3 atr", params = mapOf("fast" to listOf(10.0, 20.0, 30.0), "slow" to listOf(50.0, 100.0, 150.0)), why = "Prices that have begun to move often go on for a while, because people act on news one after another."),
            Recipe("Breakout", "close > highest(n)", exit = "close < lowest(20)", stop = "2 atr", params = mapOf("n" to listOf(20.0, 50.0, 100.0)), why = "A new high means that everybody who bought is in profit and nobody waits to get out."),
            Recipe("Dip in an upward trend", "close > sma(200) and rsi(n) crosses above low_rsi", exit = "rsi(n) > 65", stop = "2.5 atr", params = mapOf("n" to listOf(7.0, 14.0), "low_rsi" to listOf(25.0, 30.0, 35.0, 40.0)), why = "In a market that rises, short panics are often bought back."),
            Recipe("Back to the middle", "close < lower(20, k)", exit = "close > sma(20)", stop = "3 atr", params = mapOf("k" to listOf(1.5, 2.0, 2.5)), why = "Without news, prices that ran far from their average tend to return to it."),
            Recipe("Strength of a month", "change(n) > 0 and change(n)[1] <= 0", exit = "change(n) < 0", stop = "4 atr", params = mapOf("n" to listOf(60.0, 120.0, 180.0)), why = "What rose over the past weeks rose a little more often in the next ones, in many markets and decades."),
        )
    }
}

// Written by hand, so that a name that changes in the code does not change what was saved.
private fun JsonObject.text(k: String) = get(k)?.asString.orEmpty()
private fun JsonObject.num(k: String) = get(k).asDouble
private fun numbers(a: Iterable<Double>) = JsonArray().apply { a.forEach { add(it) } }
private fun JsonObject.numbers(k: String) = getAsJsonArray(k).map { it.asDouble }
private fun pairs(m: Map<String, Double>) = JsonObject().apply { m.forEach { (k, v) -> addProperty(k, v) } }
private fun JsonObject.pairs(k: String) = (get(k) as? JsonObject)?.entrySet()?.associate { it.key to it.value.asDouble }

internal fun Recipe.json() = JsonObject().also { o ->
    for ((k, v) in listOf("name" to name, "long" to long, "short" to short, "exit" to exit, "cover" to cover, "stop" to stop, "target" to target, "why" to why)) o.addProperty(k, v)
    o.add("params", JsonObject().apply { params.forEach { (k, v) -> add(k, numbers(v)) } })
}
internal fun recipe(o: JsonObject) = Recipe(o.text("name"), o.text("long"), o.text("short"), o.text("exit"), o.text("cover"), o.text("stop"), o.text("target"),
    o.getAsJsonObject("params").let { p -> p.keySet().associateWith { p.numbers(it) } }, o.text("why"))

private fun TradeConfig.json() = pairs(mapOf("capital" to capital, "risk" to riskPct, "fee" to feeBps, "slip" to slippageBps))
private fun config(o: JsonObject) = TradeConfig(capital = o.num("capital"), riskPct = o.num("risk"), feeBps = o.num("fee"), slippageBps = o.num("slip"))

private fun Score.json() = pairs(mapOf("return" to returnPct, "fall" to drawdownPct, "trades" to trades.toDouble(), "won" to winPct, "sharpe" to sharpe) + (factor?.let { mapOf("factor" to it) } ?: emptyMap()))
private fun score(o: JsonObject) = Score(o.num("return"), o.num("fall"), o.num("trades").toInt(), o.num("won"), o["factor"]?.asDouble, o.num("sharpe"))

private fun Walk.json() = JsonObject().also { o ->
    o.addProperty("market", market); o.addProperty("interval", interval); o.addProperty("real", real); o.addProperty("from", from); o.addProperty("until", until); o.addProperty("candles", candles)
    for ((k, v) in listOf("learned" to learned, "walked" to walked, "costly" to costly, "hold" to hold, "last" to last, "lastHold" to lastHold)) if (v != null) o.add(k, v.json())
    o.add("wobbled", numbers(wobbled)); o.add("curve", numbers(curve))
    o.add("folds", JsonArray().apply { folds.forEach { f -> add(JsonObject().also { j -> j.addProperty("from", f.from); j.addProperty("until", f.until); f.values?.let { j.add("values", pairs(it)) }; j.addProperty("learned", f.learnedPct); j.addProperty("earned", f.earnedPct); j.addProperty("trades", f.trades) }) } })
}
private fun walk(o: JsonObject): Walk {
    fun s(k: String) = (o[k] as? JsonObject)?.let(::score)
    return Walk(o.text("market"), o.text("interval"), o["real"].asBoolean, o["from"].asLong, o["until"].asLong, o["candles"].asInt, s("learned")!!, s("walked")!!, s("costly")!!, s("hold")!!, o.numbers("wobbled"),
        o.getAsJsonArray("folds").map { it.asJsonObject }.map { Fold(it["from"].asLong, it["until"].asLong, it.pairs("values"), it.num("learned"), it.num("earned"), it["trades"].asInt) }, o.numbers("curve"), emptyList(), s("last"), s("lastHold"))
}
internal fun Trial.json() = JsonObject().also { o ->
    o.add("recipe", recipe.json()); o.add("config", config.json()); o.addProperty("verdict", verdict.name); o.addProperty("tries", tries)
    o.add("checks", JsonObject().apply { checks.forEach { (k, v) -> addProperty(k.name, v) } })
    o.add("walks", JsonArray().apply { walks.forEach { add(it.json()) } })
}
internal fun trial(o: JsonObject) = Trial(recipe(o.getAsJsonObject("recipe")), o.getAsJsonArray("walks").map { walk(it.asJsonObject) },
    o.getAsJsonObject("checks").entrySet().associate { Gauge.valueOf(it.key) to if (it.value.isJsonNull) null else it.value.asBoolean }, Verdict.valueOf(o.text("verdict")), o["tries"].asInt, config(o.getAsJsonObject("config")))

internal fun Account.json() = JsonObject().also { o ->
    o.addProperty("id", id); o.add("recipe", recipe.json()); o.add("values", pairs(values)); o.addProperty("market", market); o.addProperty("interval", interval)
    o.add("config", config.json()); o.addProperty("began", began); o.addProperty("first", first); ended?.let { o.addProperty("ended", it) }; o.addProperty("weak", weak)
}
internal fun paper(o: JsonObject) = Account(o.text("id"), recipe(o.getAsJsonObject("recipe")), o.pairs("values")!!, o.text("market"), o.text("interval"), config(o.getAsJsonObject("config")),
    o["began"].asLong, o["first"].asLong, o["ended"]?.asLong, o["weak"]?.asBoolean == true)

/** A price with as many digits as say something, for bitcoin as well as for a coin of a thousandth of a cent. */
internal fun price(v: Double): String = java.math.BigDecimal(v).round(java.math.MathContext(if (v >= 10_000) 7 else 6)).stripTrailingZeros().toPlainString()

/** For the model and for sharing. */
internal fun Stand.say() = buildString {
    val p = paper
    append("${p.recipe.name} on ${p.market} ${p.interval}, pretend money since ${java.time.Instant.ofEpochMilli(p.began).toString().take(16)} UTC${if (p.ended != null) ", ended" else ""}: ")
    append("${amount(p.config.capital)} became ${amount(equity)} (${signed((equity / p.config.capital - 1) * 100)}%), worst fall ${amount(drawdownPct)}%, ${trades.size} closed trades. ")
    append(position?.let { "Holds a ${if (it.side > 0) "long" else "short"} from ${price(it.entry)}, stop ${price(it.stop)}; the price is ${price(price)}." } ?: "Holds nothing; the price is ${price(price)}.")
    if (p.values.isNotEmpty()) append(" Numbers: ${p.values.say()}.")
    if (p.weak) append(" It had lost on the newest candles before it began.")
}
