package org.alfa.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import java.time.Instant
import kotlinx.coroutines.*
import org.alfa.mobile.trading.*
import org.alfa.mobile.trading.Stand as Standing

private fun Recipe.title(l: Lang) = when (name) {
    "Trend: two averages" -> l.of("ڕەوت: دوو تێکڕا", name)
    "Breakout" -> l.of("شکاندنی لووتکە", name)
    "Dip in an upward trend" -> l.of("دابەزین لە ڕەوتی سەرکەوتندا", name)
    "Back to the middle" -> l.of("گەڕانەوە بۆ ناوەند", name)
    "Strength of a month" -> l.of("هێزی چەند هەفتە", name)
    else -> name
}
private fun Recipe.reason(l: Lang) = if (l == Lang.EN) why else when (name) {
    "Trend: two averages" -> "نرخێک کە دەستی بە جووڵە کرد، زۆر جار بەردەوام دەبێت، چونکە خەڵک یەک لە دوای یەک بە هەواڵەکە دەزانن."
    "Breakout" -> "لە لووتکەی نوێدا هەموو کڕیارەکان لە قازانجدان و کەس چاوەڕێی دەرچوون نییە."
    "Dip in an upward trend" -> "لە بازاڕێکی سەرکەوتوودا، ترسی کورت زۆر جار دەکڕدرێتەوە."
    "Back to the middle" -> "بێ هەواڵ، نرخێک کە زۆر لە تێکڕاکەی دوور کەوتووەتەوە، مەیلی گەڕانەوەی هەیە."
    "Strength of a month" -> "ئەوەی لە هەفتەکانی پێشوودا بەرز بووەتەوە، کەمێک زیاتر لە هەفتەکانی داهاتووشدا بەرز دەبێتەوە."
    else -> why
}
private fun Verdict.title(l: Lang) = when (this) {
    Verdict.PROMISING -> l.of("هیوابەخشە", "Promising")
    Verdict.THIN -> l.of("بەڵگە کەمە", "Too little evidence")
    Verdict.REJECTED -> l.of("نەیگرت", "Did not hold")
}
private fun Verdict.say(l: Lang) = when (this) {
    Verdict.PROMISING -> l.of("شایانی ئەوەیە بە پارەی خەیاڵی لەسەر نرخی ئێستا تاقی بکرێتەوە. بەڵێنی قازانج نییە.", "Worth trying with pretend money on live prices. It is no promise of profit.")
    Verdict.THIN -> l.of("نە سەلماوە و نە ڕەت کراوەتەوە. شەم یان بازاڕی زیاتر دەتوانێت ڕوونی بکاتەوە.", "Neither shown nor refuted. More candles or more markets may settle it.")
    Verdict.REJECTED -> l.of("لەسەر ئەو شەمانەی پێشتر نەیبینیبوون، خۆی نەگرت.", "On candles it had not seen before, it did not hold.")
}
@Composable private fun Verdict.ink() = when (this) { Verdict.PROMISING -> palette.accent; Verdict.THIN -> palette.muted; Verdict.REJECTED -> palette.error }
private fun Gauge.title(l: Lang) = when (this) {
    Gauge.TRADES -> l.of("لانیکەم ١٠٠ مامەڵە", "At least 100 trades")
    Gauge.COSTS -> l.of("بە دوو هێندەی کرێش قازانج دەکات", "Earns at double costs")
    Gauge.HOLD -> l.of("لە کڕین و هێشتنەوە باشترە، بەرامبەر هەمان دابەزین", "Better than buy and hold for the same fall")
    Gauge.MARKETS -> l.of("لە دوو لە سێ بازاڕدا کار دەکات", "Works in two of three markets")
    Gauge.STEADY -> l.of("بە ژمارەی کەمێک جیاوازیش دەمێنێت", "Survives slightly different numbers")
    Gauge.LUCK -> l.of("لە بەخت زیاترە، دوای ئەم هەموو هەوڵە", "More than luck, after so many tries")
    Gauge.LAST -> l.of("نوێترین پێنجیەک کە تەنها یەک جار کرایەوە", "The newest fifth, opened only once")
}

@Composable internal fun Ltr(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Mono.copy(textDirection = TextDirection.Ltr))
@Composable private fun pct(v: Double) = "\u2066${signed(v)}%\u2069"
private fun moment(at: Long) = Instant.ofEpochMilli(at).toString().take(16).replace('T', ' ') + " UTC"

@Composable
private fun Pick(on: Boolean, name: String, tag: String = "", onClick: () -> Unit) = FilterChip(on, onClick, { Text(name) }, if (tag.isEmpty()) Modifier else Modifier.testTag(tag), shape = CircleShape,
    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.mint, selectedLabelColor = palette.ink), border = FilterChipDefaults.filterChipBorder(true, on, borderColor = palette.line))

/** What went wrong, for a person. The rule language is English, so what it says about a rule stays as it is. */
private fun why(e: Exception, l: Lang) = when (e) {
    is BadRule -> l.of("بەم شێوەیە نابێت: ", "") + "\u2068${e.message}\u2069"
    is Resting -> l.of("Binance داوای پشوو دەکات. دوای ${l.num((e.seconds + 59) / 60)} خولەک دووبارەی بکەوە.", "Binance asks for a pause. Try again in ${(e.seconds + 59) / 60} min.")
    is java.io.IOException -> l.of("نرخەکان وەرنەگیران. ئینتەرنێت بپشکنە و دووبارەی بکەوە. ", "The prices could not be fetched. Check the connection and try again. ") + "\u2068${e.message.orEmpty().take(160)}\u2069"
    else -> l.of("سەرنەکەوت. دووبارەی بکەوە.", "It failed. Try again.")
}

/** own: the candles that are open in the Studio, with their name. */
@Composable
internal fun StrategyPane(desk: Desk, own: Tape, cfg: TradeConfig, chat: (String) -> Unit, live: () -> Unit) {
    val l = lang
    val floor = desk.floor
    val tried by produceState<List<Trial>?>(null, floor.version) { value = withContext(Dispatchers.IO) { floor.trials() } }
    var open by remember { mutableStateOf<Recipe?>(null) }
    var writing by remember { mutableStateOf<Recipe?>(null) }
    val now = open
    BackHandler(now != null) { open = null }
    writing?.let { r -> RuleSheet(r, { writing = null }) { writing = null; open = it } }
    if (now != null) {
        StrategyView(desk, now, tried.orEmpty().filter { it.recipe.key == now.key }, own, cfg, { open = null }, { writing = now }, chat, live)
        return
    }
    BlockCard {
        Text(t("ستراتیژییەک بدۆزەوە", "Find a strategy"), style = MaterialTheme.typography.titleMedium)
        Small(t("بە قسە بڵێ چیت دەوێت. ئەلفا دەگەڕێت، ڕێساکە دەنووسێت، لەسەر نرخی ڕاستەقینە تاقی دەکاتەوە و پێت دەڵێت ئایا خۆی گرت یان نا.",
            "Say what you want. Alfa looks for it, writes the rules, tests them on real prices and tells you whether they held."))
        Button({ chat(l.of("ستراتیژییەکی ترەیدینگم بۆ بدۆزەرەوە کە لەسەر نرخی ڕاستەقینە خۆی بگرێت. سەرەتا هۆکارەکەی بڵێ، پاشان بە باکتێست و walk-forward تاقی بکەوە. مەرجەکانم: ",
            "Find me a trading strategy that holds on real prices. Say first why it should, then test it with a backtest and walk-forward. My conditions: ")) }, Modifier.fillMaxWidth().testTag("strategy-ask")) { Text(t("بە ئەلفا بڵێ", "Tell Alfa")) }
        OutlinedButton({ writing = Recipe("", "", stop = "3 atr") }, Modifier.fillMaxWidth().testTag("strategy-write")) { Text(t("خۆم ڕێسا دەنووسم", "Write rules myself")) }
    }
    val all = tried
    if (all == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    if (all.isNotEmpty()) {
        Column {
            Text(t("دەفتەری هەوڵەکان", "The book of tries"), style = MaterialTheme.typography.titleMedium)
            Small(t("هەموو هەوڵێک لێرە دەمێنێت، ئەوانەی نەیانگرتیش. هەرچی زیاتر تاقی بکرێتەوە، مەرجی «لە بەخت زیاترە» قورستر دەبێت.", "Every try stays here, also the ones that failed. The more is tried, the harder the check against luck becomes."))
        }
        Card {
            all.forEachIndexed { i, trial ->
                if (i > 0) HorizontalDivider(color = palette.line)
                Row(Modifier.fillMaxWidth().clickable { open = trial.recipe }.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(trial.recipe.title(l), style = MaterialTheme.typography.titleSmall.said)
                        Small("\u2066${trial.walks.joinToString(" · ") { it.market }} · ${trial.interval}\u2069")
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(trial.verdict.title(l), color = trial.verdict.ink(), style = MaterialTheme.typography.labelLarge)
                        Small(pct(trial.walks.map { it.walked.returnPct }.average()))
                    }
                }
            }
        }
    }
    val left = Floor.READY.filter { r -> all.none { it.recipe.key == r.key } }
    if (left.isNotEmpty()) {
        Text(t("سەرەتای ناسراو", "Well-known beginnings"), style = MaterialTheme.typography.titleMedium)
        Card {
            left.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(color = palette.line)
                Column(Modifier.fillMaxWidth().clickable { open = r }.padding(14.dp)) {
                    Text(r.title(l), style = MaterialTheme.typography.titleSmall)
                    Small(r.reason(l))
                }
            }
        }
        Small(t("ئەمانە ئامۆژگاری نین. زۆربەیان لە زۆربەی بازاڕەکاندا خۆیان ناگرن.", "These are no advice. Most of them fail in most markets."))
    }
}

@Composable
private fun RuleLine(name: String, text: String) {
    if (text.isBlank()) return
    Column { Small(name); Ltr(text, Modifier.fillMaxWidth()) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StrategyView(desk: Desk, recipe: Recipe, trials: List<Trial>, own: Tape, cfg: TradeConfig, close: () -> Unit, edit: () -> Unit, chat: (String) -> Unit, live: () -> Unit) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val floor = desk.floor
    val online = desk.connected
    var markets by rememberSaveable { mutableStateOf(listOf("BTCUSDT", "ETHUSDT", "SOLUSDT")) }
    var interval by rememberSaveable { mutableStateOf("4h") }
    var mine by rememberSaveable { mutableStateOf(!online) }
    var other by rememberSaveable { mutableStateOf("") }
    var work by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var error by remember { mutableStateOf("") }
    var starting by remember { mutableStateOf<Trial?>(null) }
    var removing by remember { mutableStateOf<Trial?>(null) }
    fun run(what: suspend CoroutineScope.() -> Unit) {
        if (work != null) return
        error = ""
        work = scope.launch {
            try { what() } catch (e: CancellationException) { throw e } catch (e: Exception) { error = why(e, l) } finally { work = null }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Plain(Icons.back, t("هەموو ستراتیژییەکان", "All strategies"), onClick = close)
        Text(recipe.title(l), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.said)
        Plain(Icons.edit, t("گۆڕینی ڕێساکان", "Change the rules"), onClick = edit)
    }
    BlockCard {
        if (recipe.why.isNotBlank()) Text(recipe.reason(l), style = MaterialTheme.typography.bodyMedium.said)
        RuleLine(t("کڕین کاتێک", "Buy when"), recipe.long)
        RuleLine(t("دەرچوون کاتێک", "Leave when"), recipe.exit)
        RuleLine(t("فرۆشتنی پێشوەختە کاتێک", "Sell short when"), recipe.short)
        RuleLine(t("داخستنی فرۆشتنەکە کاتێک", "Cover when"), recipe.cover)
        RuleLine(t("سنووری زیان", "Stop"), recipe.stop)
        RuleLine(t("ئامانج", "Target"), recipe.target)
        RuleLine(t("ژمارەکان کە لە ڕابردوودا هەڵدەبژێردرێن", "Numbers, chosen on the past"), recipe.numbers())
    }
    BlockCard {
        Text(t("تاقیکردنەوە", "Test"), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (online) for (m in (Exchange.MARKETS + markets).distinct()) Pick(!mine && m in markets, m) {
                if (mine) { mine = false; markets = listOf(m) } else if (m !in markets) { if (markets.size < 5) markets = markets + m } else if (markets.size > 1) markets = markets - m
            }
            Pick(mine, t("داتای ستۆدیۆ", "The Studio's data"), "strategy-own") { mine = true }
        }
        if (!mine) {
            OutlinedTextField(other, { if (it.length <= 20) other = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t("بازاڕێکی تر، وەک ADAUSDT", "Another market, such as ADAUSDT")) }, textStyle = Mono,
                trailingIcon = { Plain(Icons.plus, t("زیادکردن", "Add"), enabled = other.isNotBlank() && markets.size < 5) { try { markets = (markets + Exchange.name(other)).distinct(); other = ""; error = "" } catch (e: BadRule) { error = why(e, l) } } })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (s in Exchange.STEPS.keys) Pick(interval == s, s) { interval = s } }
            Small(t("تا ${num(CandleData.MAX)} شەمی داخراو، ڕاستەوخۆ لە Binance وەردەگیرێت. هیچ شتێکی تۆ نانێردرێت.", "Up to 10,000 closed candles, straight from Binance. Nothing about you is sent."))
        } else Small(t("\u2068${own.title}\u2069 · ${num(own.bars.size)} شەم. لانیکەم ${num(Proving.LEAST)} پێویستە.", "${own.title} · ${own.bars.size} candles. At least ${Proving.LEAST} are needed."))
        val busy = work
        if (busy != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton({ busy.cancel() }, Modifier.fillMaxWidth()) { Text(t("وەستاندن", "Stop")) }
        } else Button({
            val chosen = markets; val step = interval
            run {
                withContext(Dispatchers.IO) {
                    val tapes = if (mine) listOf(own) else floor.exchange.tapes(chosen, step, CandleData.MAX) { ensureActive() }.map { it.first }
                    floor.test(recipe, tapes, cfg) { ensureActive() }
                }
            }
        }, Modifier.fillMaxWidth().testTag("strategy-test")) { Text(t("باکتێست و walk-forward", "Backtest and walk-forward")) }
        if (error.isNotEmpty()) Small(error, color = palette.error)
    }
    for (trial in trials) {
        TrialCard(trial)
        BlockCard {
            if (online) Button({ starting = trial }, Modifier.fillMaxWidth().testTag("strategy-paper"), enabled = work == null) { Text(t("بە پارەی خەیاڵی ترەید بکە", "Trade with pretend money")) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ share(context, recipe.say() + "\n\n" + trial.say()) }, Modifier.weight(1f)) { Text(t("ناردن", "Share")) }
                OutlinedButton({ chat(l.of("ئەم ئەنجامەم بۆ ڕوون بکەوە و بڵێ هەنگاوی دواتر چییە، یان بۆچی وازی لێ بێنین. ستراتیژی: ", "Explain this result and say what the next step is, or why to drop it. Strategy: ") + recipe.name + " (${trial.interval})") }, Modifier.weight(1f)) { Text(t("لە ئەلفا بپرسە", "Ask Alfa")) }
            }
            TextButton({ removing = trial }, Modifier.fillMaxWidth()) { Text(t("سڕینەوە لە دەفتەر", "Take out of the book"), color = palette.error) }
        }
    }
    removing?.let { trial ->
        Confirm(t("سڕینەوەی ئەم ئەنجامە؟", "Take this result out?"), t("ئەنجامەکە دەسڕێتەوە. ژمارەی هەوڵەکان کەم نابێتەوە، بۆ ئەوەی پشکنینی بەخت ڕاستگۆ بمێنێت.", "The result goes. The number of tries stays, so that the check against luck stays honest."), t("سڕینەوە", "Take out"), danger = true, onClose = { removing = null }) {
            scope.launch(Dispatchers.IO) { floor.forget(trial) }
        }
    }
    starting?.let { trial ->
        val step = trial.interval.takeIf { it in Exchange.STEPS } ?: "4h"
        Sheet(t("ترەید بە پارەی خەیاڵی", "Trade with pretend money"), { starting = null }) {
            Small(t("ئەلفا لە نرخی ئێستای بازاڕەوە دوای ڕێساکان دەکەوێت، بە ${num(trial.config.capital.toLong())} دۆلاری خەیاڵی. هیچ فەرمانێکی ڕاستەقینە نانێردرێت. کە ئەپەکە داخراو بێت هیچ لەدەست ناچێت، دواتر لە شەمەکانەوە هەژماری دەکاتەوە.",
                "From now on Alfa follows the rules on live prices, with ${amount(trial.config.capital)} that do not exist. No real order is ever sent. Nothing is missed while the app is closed; it is worked out from the candles afterwards."), Modifier.padding(8.dp))
            for (m in (trial.walks.filter { it.real }.map { it.market } + Exchange.MARKETS).distinct().take(8)) Option("\u2066$m · $step\u2069", icon = Icons.chart) {
                starting = null
                run { withContext(Dispatchers.IO) { floor.begin(recipe, m, step, trial.config) { ensureActive() } }; live() }
            }
        }
    }
}

@Composable
private fun TrialCard(trial: Trial) {
    val l = lang
    BlockCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(trial.verdict.title(l), Modifier.weight(1f).testTag("strategy-verdict"), color = trial.verdict.ink(), style = MaterialTheme.typography.headlineSmall)
            Small("\u2066${trial.interval}\u2069")
        }
        Small(trial.verdict.say(l), color = palette.ink)
        HorizontalDivider(color = palette.line)
        for ((check, ok) in trial.checks) if (ok != null || check != Gauge.LAST) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            when (ok) {
                true -> Icon(Icons.check, t("بەڵێ", "Yes"), Modifier.size(18.dp), tint = palette.accent)
                false -> Icon(Icons.close, t("نەخێر", "No"), Modifier.size(18.dp), tint = palette.error)
                null -> Box(Modifier.size(18.dp), Alignment.Center) { Text("?", color = palette.muted) }
            }
            Small(check.title(l), Modifier.weight(1f), color = if (ok == null) palette.muted else palette.ink)
        }
        if (Gauge.LAST !in trial.checks || trial.checks[Gauge.LAST] == null) Small(t("نوێترین پێنجیەکی شەمەکان نەکرایەوە. تەنها کاتێک دەکرێتەوە کە هەموو پشکنینەکانی تر سەرکەوتوو بن.", "The newest fifth of the candles stayed closed. It is opened only when all other checks pass."))
    }
    for (w in trial.walks) WalkCard(w)
    Small(t("نرخەکان ${if (trial.walks.all { it.real }) "ڕاستەقینەن" else "هی داتای خۆتن"}، پارەکە خەیاڵییە. بۆ هەر لایەک ${plain(trial.config.feeBps)} + ${plain(trial.config.slippageBps)} bps کرێ و جیاوازی نرخ هەژمار کراوە. ڕابردوو بەڵێنی داهاتوو نییە.",
        "${if (trial.walks.all { it.real }) "The prices are real" else "The prices are from your own data"} and the money is not. ${plain(trial.config.feeBps)} + ${plain(trial.config.slippageBps)} bps of fee and slippage on each side. The past promises nothing."))
}

@Composable
private fun WalkCard(w: Walk) {
    var more by remember { mutableStateOf(false) }
    BlockCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("\u2066${w.market}\u2069", style = MaterialTheme.typography.titleMedium)
                Small("\u2066${day(w.from)} → ${day(w.until)}\u2069")
            }
            Text(pct(w.walked.returnPct), style = MaterialTheme.typography.titleLarge, color = if (w.walked.returnPct >= 0) palette.accent else palette.error)
        }
        EquityLine(w.curve)
        Stat(t("کڕین و هێشتنەوە", "Buy and hold"), pct(w.hold.returnPct))
        Stat(t("خراپترین دابەزین", "Worst fall"), t("\u2066${amount(w.walked.drawdownPct)}%\u2069 بەرامبەر \u2066${amount(w.hold.drawdownPct)}%\u2069", "${amount(w.walked.drawdownPct)}% against ${amount(w.hold.drawdownPct)}%"))
        Stat(t("مامەڵە · بردنەوە", "Trades · won"), "${w.walked.trades} · ${amount(w.walked.winPct)}%")
        Stat(t("بە دوو هێندەی کرێ", "At double costs"), pct(w.costly.returnPct), w.costly.returnPct)
        w.last?.let { Stat(t("نوێترین پێنجیەک", "The newest fifth"), pct(it.returnPct), it.returnPct) }
        TextButton({ more = !more }, Modifier.fillMaxWidth()) { Text(if (more) t("کەمتر", "Less") else t("هەنگاوەکانی walk-forward", "The steps of the walk-forward")) }
        if (more) {
            Small(t("لە هەر هەنگاوێکدا ژمارەکان تەنها لەسەر شەمەکانی پێش خۆی هەڵبژێردراون.", "In every step the numbers were chosen only on the candles before it."))
            for (f in w.folds) Column(Modifier.fillMaxWidth()) {
                Stat("\u2066${day(f.from)} → ${day(f.until)}\u2069", pct(f.earnedPct), f.earnedPct)
                Small(f.values?.let { v -> if (v.isEmpty()) t("${num(f.trades)} مامەڵە", "${f.trades} trades") else "\u2066${v.say()}\u2069 · " + t("${num(f.trades)} مامەڵە", "${f.trades} trades") } ?: t("لە دەرەوە مایەوە، چونکە هیچ ژمارەیەک لە ڕابردوودا قازانجی نەکردبوو", "Stayed out, because no numbers had earned on the past"))
            }
            Stat(t("ئەگەر داهاتوومان بزانیبا", "With hindsight"), pct(w.learned.returnPct))
            Small(t("دوا ژمارە هەمیشە جوانترە، بۆیە پشتی پێ نابەسترێت.", "The last number always looks better, so nothing rests on it."))
        }
    }
}

@Composable
private fun RuleSheet(old: Recipe, close: () -> Unit, save: (Recipe) -> Unit) {
    val l = lang
    var name by rememberSaveable { mutableStateOf(old.title(l).take(60)) }
    var f by rememberSaveable { mutableStateOf(listOf(old.long, old.exit, old.short, old.cover, old.stop, old.target, old.numbers())) }
    var reason by rememberSaveable { mutableStateOf(if (old.why.isBlank()) "" else old.reason(l)) }
    val written = try {
        // An unchanged beginning keeps its own name, so that it is known in both languages.
        val r = Recipe(if (name == old.title(l)) old.name else name.trim(), f[0].trim(), f[2].trim(), f[1].trim(), f[3].trim(), f[4].trim(), f[5].trim(), numbers(f[6]), if (reason == old.reason(l)) old.why else reason.trim())
        Strategist(r); Result.success(r)
    } catch (e: Exception) { Result.failure(e) }
    Sheet(t("ڕێساکان", "Rules"), close) {
        Column(Modifier.fillMaxWidth().padding(8.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { if (it.length <= 60) name = it }, Modifier.fillMaxWidth().testTag("rule-name"), singleLine = true, label = { Text(t("ناو", "Name")) })
            listOf(
                t("کڕین کاتێک", "Buy when") to "close > sma(200) and rsi(n) crosses above 30",
                t("دەرچوون کاتێک (ئارەزوومەندانە)", "Leave when (optional)") to "rsi(n) > 65",
                t("فرۆشتنی پێشوەختە کاتێک (ئارەزوومەندانە)", "Sell short when (optional)") to "close < lowest(50)",
                t("داخستنی فرۆشتنەکە کاتێک (ئارەزوومەندانە)", "Cover when (optional)") to "close > highest(20)",
                t("سنووری زیان", "Stop") to "3 atr", t("ئامانج (ئارەزوومەندانە)", "Target (optional)") to "6%",
                t("ژمارەکان بۆ هەڵبژاردن (ئارەزوومەندانە)", "Numbers to choose from (optional)") to "n = 7, 14, 21"
            ).forEachIndexed { i, (label, example) ->
                OutlinedTextField(f[i], { v -> if (v.length <= 400) f = f.toMutableList().apply { set(i, v) } }, Modifier.fillMaxWidth().testTag("rule-$i"), label = { Text(label) }, placeholder = { Ltr(example) }, textStyle = Mono)
            }
            OutlinedTextField(reason, { if (it.length <= 600) reason = it }, Modifier.fillMaxWidth(), label = { Text(t("بۆچی دەبێت قازانج بکات؟", "Why should it earn?")) })
            Small(t("ئەمانە بەکار بێنە:", "You can use:"))
            Ltr("open high low close volume hour weekday\nsma(n) ema(n) rsi(n) atr(n) change(n) std(n)\nhighest(n) lowest(n) stoch(n)\nupper(n, k) lower(n, k) macd(12, 26)\nmacd_signal(12, 26, 9) close[1]\n+ - * /  > < >= <=\ncrosses above  crosses below\nand  or  not  ( )", Modifier.fillMaxWidth())
            written.exceptionOrNull()?.let { if (f[0].isNotBlank() || f[2].isNotBlank()) Small(why(it as Exception, l), color = palette.error) }
            Button({ written.getOrNull()?.let(save) }, Modifier.fillMaxWidth().testTag("rule-save"), enabled = written.isSuccess) { Text(t("دواتر، تاقیکردنەوە", "Next, test it")) }
        }
    }
}

/** The accounts with pretend money. Prices are asked for when it opens and once a minute while it can be seen. */
@Composable
internal fun LiveAccounts(desk: Desk, strategies: () -> Unit) {
    if (!desk.connected) return
    val l = lang
    val floor = desk.floor
    val scope = rememberCoroutineScope()
    val window = androidx.compose.ui.platform.LocalView.current
    var stands by remember { mutableStateOf<Map<String, Standing>>(emptyMap()) }
    var error by remember { mutableStateOf("") }
    var turn by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf("") }
    var ending by remember { mutableStateOf<Account?>(null) }
    val all by produceState<List<Account>?>(null, floor.version) { value = withContext(Dispatchers.IO) { floor.papers() } }
    val papers = all ?: return
    LaunchedEffect(papers, turn) {
        while (papers.isNotEmpty()) {
            if (window.isShown && window.hasWindowFocus() || stands.isEmpty()) {
                busy = true
                error = ""
                try {
                    for (p in papers) if (p.ended == null || p.id !in stands) try {
                        val s = withContext(Dispatchers.IO) { floor.stand(p) { ensureActive() } }
                        stands = stands + (p.id to s)
                    } catch (e: CancellationException) { throw e } catch (e: Exception) { error = why(e, l) }
                } finally { busy = false }
            }
            if (papers.all { it.ended != null }) break
            delay(60_000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("لەسەر نرخی ئێستا", "On live prices"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (papers.isNotEmpty()) Plain(Icons.again, t("نوێکردنەوە", "Refresh"), enabled = !busy) { turn++ }
    }
    if (error.isNotEmpty()) Small(error, color = palette.error)
    if (papers.isEmpty()) BlockCard {
        Small(t("هێشتا هیچ ستراتیژییەک بە پارەی خەیاڵی ترەید ناکات. یەکێک تاقی بکەوە، پاشان لێرە سەیری بکە.", "No strategy trades with pretend money yet. Test one, then watch it here."))
        OutlinedButton(strategies, Modifier.fillMaxWidth()) { Text(t("ستراتیژییەکان", "Strategies")) }
    }
    for (p in papers) Card(Modifier.testTag("paper-account")) {
        val s = stands[p.id]
        Column(Modifier.fillMaxWidth().clickable { open = if (open == p.id) "" else p.id }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.recipe.title(l), style = MaterialTheme.typography.titleMedium.said)
                    Small("\u2066${p.market} · ${p.interval}\u2069" + if (p.ended != null) t(" · کۆتایی هات", " · ended") else "")
                }
                if (s != null) Column(horizontalAlignment = Alignment.End) {
                    val gain = (s.equity / p.config.capital - 1) * 100
                    Text("\u2066${amount(s.equity)}\u2069", style = MaterialTheme.typography.titleMedium)
                    Text(pct(gain), color = if (gain < 0) palette.error else palette.accent, style = Mono)
                } else if (error.isEmpty()) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            if (s != null) Small(s.position?.let { h -> if (h.side > 0) t("کڕیویەتی بە \u2066${price(h.entry)}\u2069 · سنووری زیان \u2066${price(h.stop)}\u2069 · ئێستا \u2066${price(s.price)}\u2069", "Bought at ${price(h.entry)} · stop ${price(h.stop)} · now ${price(s.price)}") else t("فرۆشتوویەتی بە \u2066${price(h.entry)}\u2069 · سنووری زیان \u2066${price(h.stop)}\u2069 · ئێستا \u2066${price(s.price)}\u2069", "Sold short at ${price(h.entry)} · stop ${price(h.stop)} · now ${price(s.price)}") }
                ?: t("هیچی بەدەستەوە نییە · نرخ \u2066${price(s.price)}\u2069", "Holds nothing · price ${price(s.price)}"))
            if (open == p.id && s != null) {
                EquityLine(s.curve)
                Stat(t("دەستپێک", "Began"), moment(p.began))
                Stat(t("مامەڵەی داخراو", "Closed trades"), s.trades.size.toString())
                Stat(t("خراپترین دابەزین", "Worst fall"), "${amount(s.drawdownPct)}%")
                if (p.values.isNotEmpty()) Ltr(p.values.say())
                if (p.weak) Small(t("پێش دەستپێکردن، لەسەر نوێترین شەمەکان زیانی کردبوو.", "It had lost on the newest candles before it began."), color = palette.error)
                if (p.ended == null && s.trades.isEmpty() && s.position == null) Small(t("بڕیار تەنها لە داخستنی شەمدا دەدرێت. لە شەمی \u2066${p.interval}\u2069ـدا ڕەنگە ڕۆژان یان هەفتەیان بخایەنێت.", "It decides only when a candle closes. With ${p.interval} candles that can take days or weeks."))
                if (s.full) Small(t("هەژمارەکە پڕ بوو و چیتر شەمی نوێ وەرناگرێت. کۆتایی پێ بێنە و یەکێکی نوێ دەست پێ بکە.", "The account is full and takes no new candles. End it and begin a new one."), color = palette.error)
                TradingChart(s.bars, s.trades)
                for (x in s.trades.takeLast(8).asReversed()) Stat("\u2066${moment(s.bars[x.exitIndex].time)} ${if (x.side > 0) "↑" else "↓"} ${x.reason}\u2069", amount(x.pnl), x.pnl)
                TextButton({ ending = p }, Modifier.fillMaxWidth().testTag("paper-end")) { Text(if (p.ended == null) t("کۆتاییهێنان", "End") else t("سڕینەوە", "Delete"), color = palette.error) }
            }
        }
    }
    if (papers.isNotEmpty()) Small(t("پارەکە خەیاڵییە و هیچ فەرمانێک نانێردرێت. نرخ کاتێک ئەم شاشەیە کراوەیە هەموو خولەکێک نوێ دەبێتەوە. لە پاشبنەوە ئاگادارکردنەوە نییە.", "The money does not exist and no order is sent. Prices refresh every minute while this screen is open. There are no notifications in the background."))
    ending?.let { p ->
        if (p.ended == null) Confirm(t("کۆتایی پێ بهێنرێت؟", "End this account?"), t("ئەوەی بەدەستیەوەیە بە دوا نرخ دادەخرێت. ئەنجامەکە دەمێنێتەوە.", "What it holds is closed at the last price. The result stays."), t("کۆتاییهێنان", "End"), danger = true, onClose = { ending = null }) { scope.launch { withContext(Dispatchers.IO) { floor.end(p) }; stands = stands - p.id } }
        else Confirm(t("بسڕێتەوە؟", "Delete it?"), t("ئەم هەژمارە و ئەنجامەکەی دەسڕێنەوە.", "This account and its result go."), t("سڕینەوە", "Delete"), danger = true, onClose = { ending = null }) { scope.launch(Dispatchers.IO) { floor.remove(p) } }
    }
}
