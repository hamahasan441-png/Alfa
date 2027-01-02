package org.alfa.mobile

import java.io.IOException
import org.alfa.mobile.trading.*

/** "n = 10, 14; k = 2" as it is written by a person or a model. */
internal fun numbers(text: String): Map<String, List<Double>> = text.split(';', '\n').filter { it.isNotBlank() }.associate { part ->
    val name = part.substringBefore('=').trim().lowercase()
    if ('=' !in part || name.isEmpty()) throw BadRule("Write the numbers as n = 10, 14, 20; k = 2, 3, not: ${part.trim().take(60)}")
    name to part.substringAfter('=').split(',', '،').filter { it.isNotBlank() }.map { it.trim().map { c -> c.digitToIntOrNull()?.digitToChar() ?: if (c == '٫') '.' else c }.joinToString("").toDoubleOrNull() ?: throw BadRule("$name: ${it.trim().take(20)} is not a number.") }
}
internal fun Recipe.numbers() = params.entries.joinToString("; ") { (k, v) -> "$k = ${v.joinToString(", ", transform = ::plain)}" }

/** A rule that cannot be used goes back to the model with the reason, as every other refusal does. */
private inline fun refusing(work: () -> Outcome): Outcome = try { work() } catch (e: BadRule) { throw Refuse(e.message + " Nothing was tested or started.") }

/** read: a file of the project. web: the person lets Alfa look at public pages, and so at public prices. */
internal fun Floor.tried(text: (String) -> String, markets: List<String>, candles: Int, web: Boolean, halt: Halt, read: (String) -> String): Outcome = refusing {
    val recipe = Recipe(text("name").trim(), text("long").trim(), text("short").trim(), text("exit").trim(), text("cover").trim(), text("stop").ifBlank { "2%" }.trim(), text("target").trim(), numbers(text("params")), text("why").trim().take(600))
    // What is wrong with the rules is said before anything is fetched.
    Strategist(recipe)
    val path = text("path")
    val names = markets.map(Exchange::name).distinct()
    val tapes = if (path.isNotBlank()) {
        val bars = try { CandleData.parse(read(path)) } catch (e: CandleData.Invalid) { throw Refuse("Invalid market CSV: ${e.message}. Expected ${CandleData.HEADER}, closed candles at equal intervals.") }
        listOf(Tape(path, bars, real = false) to 0)
    } else {
        if (!web) throw Refuse("The person has not switched on the web, so prices cannot be fetched. Use a CSV of the project, or ask them to switch it on.")
        if (names.size !in 1..5) throw BadRule("Give one to five markets, such as BTCUSDT.")
        exchange.tapes(names, text("interval"), candles.coerceIn(Proving.LEAST, CandleData.MAX), halt::check)
    }
    val trial = test(recipe, tapes.map { it.first }, TradeConfig(), halt::check)
    val filled = tapes.filter { it.second > 0 }.joinToString { (t, n) -> "${t.title} $n" }
    Outcome(trial.say() + if (filled.isEmpty()) "" else "\nCandles the exchange does not have, filled in flat: $filled.", short = trial.verdict.name.lowercase())
}

internal fun Floor.prices(market: String, interval: String, halt: Halt): Outcome = refusing {
    val h = exchange.history(market, interval, 500, halt::check)
    if (h.bars.size < CandleData.MIN) throw Refuse("There are too few candles of ${Exchange.name(market)}.")
    val b = h.bars; val last = exchange.price(market); val r = FoxIndicators.snapshot(b)!!
    fun ago(n: Int) = b.getOrNull(b.size - n)?.let { "$n candles ago ${price(it.close)} (${signed((last / it.close - 1) * 100)}%)" }
    Outcome(buildString {
        appendLine("${Exchange.name(market)} on Binance spot, ${java.time.Instant.now().toString().take(16)} UTC: ${price(last)}. ${listOfNotNull(ago(1), ago(24), ago(100), ago(500)).joinToString("; ")}.")
        appendLine("On closed $interval candles: EMA 9 ${amount(r.ema9)}, EMA 21 ${amount(r.ema21)}, RSI 14 ${amount(r.rsi)}, ATR 14 ${amount(r.atr)}, lowest and highest of 20 ${price(r.support)} to ${price(r.resistance)}.")
        append("Last closed candles (open time UTC, open, high, low, close, volume):")
        for (x in b.takeLast(12)) append("\n${java.time.Instant.ofEpochMilli(x.time).toString().take(16)}, ${price(x.open)}, ${price(x.high)}, ${price(x.low)}, ${price(x.close)}, ${amount(x.volume)}")
    }, short = price(last))
}

internal fun Floor.pretend(what: String, name: String, market: String, interval: String, halt: Halt): Outcome = refusing {
    val m = Exchange.name(market)
    if (what == "end") {
        val p = papers().filter { it.ended == null && it.market == m && it.recipe.name.equals(name.trim(), true) && (interval.isBlank() || it.interval == interval) }
        if (p.size != 1) throw Refuse(if (p.isEmpty()) "No account with pretend money follows $name on $m. Look in strategy_book." else "$name trades $m on ${p.joinToString { it.interval }}. Say which interval.")
        Outcome("Ended. " + stand(end(p.single())).say())
    } else {
        val found = trials().filter { it.recipe.name.equals(name.trim(), true) }
        val t = (if (interval.isBlank()) found.firstOrNull() else found.find { it.interval == interval } ?: found.firstOrNull()) ?: throw Refuse("The strategy book has no $name. Test it with test_strategy first.")
        val p: Account = begin(t.recipe, m, interval.ifBlank { t.interval }, t.config, halt::check)
        Outcome("Started with ${amount(p.config.capital)} of pretend money. The first decision is made when the running ${p.interval} candle closes. The test said ${t.verdict}." + (if (p.weak) " On the newest candles it has lost, so tell the person." else "") + "\n" + stand(p, halt::check).say(), short = p.market)
    }
}

internal fun Floor.book(name: String, web: Boolean, halt: Halt): Outcome {
    if (name.isNotBlank()) return Outcome(trials().filter { it.recipe.name.equals(name.trim(), true) }.ifEmpty { throw Refuse("The strategy book has no $name.") }.joinToString("\n\n") { it.recipe.say() + "\n" + it.say() })
    val all = trials(); val open = papers()
    val stands = open.take(12).joinToString("\n") { p -> halt.check(); try { if (!web && p.ended == null) throw IOException("the web is switched off") else "- " + stand(p, halt::check).say() } catch (e: IOException) { "- ${p.recipe.name} on ${p.market} ${p.interval}: no prices now, ${e.message}" } }
    return Outcome((if (all.isEmpty()) "Nothing was tried yet." else "Different strategies tried: $tries. The newest first:\n" + all.joinToString("\n") { t ->
        "- ${t.recipe.name} (${t.interval}, ${t.walks.joinToString { it.market }}): ${t.verdict}, walk-forward ${t.walks.joinToString { signed(it.walked.returnPct) + "%" }}; did not hold: ${t.checks.filter { it.value == false }.keys.joinToString { it.name.lowercase() }.ifEmpty { "nothing" }}"
    }) + "\n\nPretend money:\n" + stands.ifEmpty { "No account." }, short = "${all.size}")
}

internal fun Recipe.say() = listOf("long" to long, "exit" to exit, "short" to short, "cover" to cover, "stop" to stop, "target" to target, "numbers" to numbers(), "why" to why).filter { it.second.isNotBlank() }.joinToString("\n") { "${it.first}: ${it.second}" }
