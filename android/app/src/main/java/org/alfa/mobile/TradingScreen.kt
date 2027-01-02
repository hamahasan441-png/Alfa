package org.alfa.mobile

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.alfa.mobile.trading.*
import java.io.File
import java.time.Instant

private enum class StudioTab { BACKTEST, RESEARCH, STRATEGY, PAPER }
private enum class Source(val title: String) {
    SAMPLE("Synthetic"), CSV("CSV"), BTCUSDT("BTC/USDT"), ETHUSDT("ETH/USDT")
}
private class Dataset(val source: Source, val bars: List<Bar>)
private fun sampleData() = Dataset(Source.SAMPLE, CandleData.sample())

private fun CandleData.Invalid.message(l: Lang): String {
    val why = when (problem) {
        CandleData.Problem.HEADER -> CandleData.HEADER
        CandleData.Problem.TIME -> l.of("کات بە UTC یان Unix بنووسە.", "Use UTC or Unix timestamps.")
        CandleData.Problem.INTERVAL -> l.of("کاتەکان دەبێت بە ڕیز و بە ماوەی یەکسان بن.", "Timestamps must increase at equal intervals.")
        CandleData.Problem.VALUES -> l.of("نرخ و قەبارە بپشکنە.", "Check OHLC prices and volume.")
        CandleData.Problem.SIZE -> l.of("زۆرترین قەبارە ٢ MiB.", "File exceeds 2 MiB.")
        CandleData.Problem.COUNT -> l.of("٣٢ تا ١٠٠٠٠ شەم پێویستە.", "Use 32–10,000 candles.")
        CandleData.Problem.ENCODING -> l.of("فایلی UTF-8 پێویستە.", "Use a UTF-8 file.")
    }
    return if (row > 0) l.of("ڕیزی ${l.num(row)} • ", "Row $row • ") + why else why
}

@Composable
internal fun TradingScreen(desk: Desk, onBack: () -> Unit, chat: (String) -> Unit, ask: (String) -> Unit) {
    val context = LocalContext.current
    val l = lang
    val scope = rememberCoroutineScope()
    val file = remember { File(context.noBackupFilesDir, "studio-data-v1") }
    val prefs = remember { context.getSharedPreferences("trading-studio", 0) }
    var tab by rememberSaveable { mutableStateOf(StudioTab.BACKTEST) }
    var data by remember { mutableStateOf<Dataset?>(null) }
    var cfg by remember { mutableStateOf(studioConfig(prefs.getString("config", "")!!.split('|')) ?: TradeConfig()) }
    var cursor by remember { mutableIntStateOf(prefs.getInt("cursor", CandleData.MIN)) }
    var editing by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf<Source?>(null) }
    fun move(next: Int) {
        cursor = next.coerceIn(CandleData.MIN, data?.bars?.size ?: CandleData.MIN)
        prefs.edit().putInt("cursor", cursor).apply()
    }
    LaunchedEffect(Unit) {
        data = withContext(Dispatchers.IO) {
            if (!file.isFile) sampleData() else runCatching {
                val saved = file.readText()
                Dataset(Source.valueOf(saved.substringBefore('\n')), CandleData.parse(saved.substringAfter('\n')))
            }.getOrNull()
        }
        if (data == null) {
            data = sampleData()
            error = l.of("داتاکە نەخوێندرایەوە. نموونە پیشان دەدرێت.", "Saved data unreadable. Showing the sample.")
            move(CandleData.MIN)
        } else move(cursor)
    }
    fun load(source: Source, read: () -> String) {
        if (busy) return
        busy = true
        choosing = false
        error = ""
        scope.launch {
            try {
                data = withContext(Dispatchers.IO) {
                    if (source == Source.SAMPLE) {
                        check(!file.exists() || file.delete())
                        sampleData()
                    } else {
                        val csv = read()
                        val checked = Dataset(source, CandleData.parse(csv))
                        ensureActive()
                        replace(file, source.name + "\n" + csv)
                        checked
                    }
                }
                move(CandleData.MIN)
            } catch (e: CancellationException) { throw e }
            catch (e: CandleData.Invalid) { error = e.message(l) }
            catch (_: Exception) { error = l.of("داتای نوێ وەرنەگیرا. داتای پێشوو پارێزرا.", "Import failed. Your previous data is unchanged.") }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.data?.let { uri ->
            load(Source.CSV) {
                require(uri.scheme == "content")
                requireNotNull(context.contentResolver.openInputStream(uri)).use { CandleData.read(it) }
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(t("ستۆدیۆی ترەیدینگ", "Trading Studio"), onBack) {
            Plain(Icons.folder, t("سەرچاوەی داتا", "Market data"), enabled = !busy && data != null) { choosing = true }
            Plain(Icons.gear, t("ڕێکخستنی تێست", "Test settings"), enabled = !busy && data != null) { editing = true }
        }
        Column(Modifier.widthIn(max = WIDE).fillMaxWidth().weight(1f).align(Alignment.CenterHorizontally)
            .navigationBarsPadding().padding(horizontal = 14.dp)) {
            Small(t("تەنها تاقیکردنەوە • هیچ داواکارییەکی کڕین یان فرۆشتن نانێردرێت", "Simulated only • No orders are sent"), color = palette.accent)
            Row(Modifier.padding(vertical = 10.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.soft).padding(4.dp)) {
                StudioTab.entries.forEach { choice ->
                    val active = tab == choice
                    val title = when (choice) {
                        StudioTab.BACKTEST -> t("باکتێست", "Backtest")
                        StudioTab.RESEARCH -> t("توێژینەوە", "Research")
                        StudioTab.STRATEGY -> t("ستراتیژی", "Strategies")
                        StudioTab.PAPER -> t("مەجازی", "Paper")
                    }
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).then(if (active) Modifier.background(palette.sheet) else Modifier)
                        .testTag("studio-$choice").selectable(active, role = Role.Tab) { tab = choice }.heightIn(min = 48.dp), Alignment.Center) {
                        Text(title, color = if (active) palette.accent else palette.muted, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            if (error.isNotEmpty()) Small(error, color = palette.error)
            val d = data
            if (d == null || busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else key(d, tab) {
                val scroll = rememberScrollState()
                Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val source = if (d.source == Source.SAMPLE) t("نموونەی دەستکرد", "Synthetic sample") else d.source.title
                    val span = (d.bars[1].time - d.bars[0].time) / 1000
                    val interval = when {
                        span % 3600 == 0L -> "${span / 3600}h"
                        span % 60 == 0L -> "${span / 60}m"
                        else -> "${span}s"
                    }
                    if (tab == StudioTab.PAPER) LiveAccounts(desk) { tab = StudioTab.STRATEGY }
                    // A strategy is tested on markets of its own.
                    if (tab != StudioTab.STRATEGY) Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("$source  ·  $interval", style = MaterialTheme.typography.titleMedium.said)
                            Small(t("${num(d.bars.size)} شەم", "${d.bars.size} candles"))
                        }
                        TextButton({ choosing = true }) { Text(t("گۆڕینی داتا", "Change data")) }
                    }
                    when (tab) {
                        StudioTab.BACKTEST -> BacktestPane(d, cfg, { editing = true }, ask)
                        StudioTab.RESEARCH -> StudyPane(d, cfg, ask)
                        StudioTab.STRATEGY -> StrategyPane(desk, remember(d) { Tape(d.source.title, d.bars, real = d.source != Source.SAMPLE && d.source != Source.CSV) }, cfg, chat) { tab = StudioTab.PAPER }
                        StudioTab.PAPER -> PaperPane(d, cfg, cursor.coerceIn(CandleData.MIN, d.bars.size), ::move)
                    }
                }
            }
        }
    }
    if (editing) TradeSettings(cfg, { editing = false }) {
        if (it != cfg) {
            cfg = it
            prefs.edit().putString("config", it.parts().joinToString("|")).apply()
            move(CandleData.MIN)
        }
        editing = false
    }
    if (choosing) Sheet(t("سەرچاوەی داتا", "Market data"), { choosing = false }) {
        Small(t("داتای نوێ جێی داتای هەڵگیراو دەگرێتەوە و تاقیکردنەوەکە لە سەرەتا دەست پێ دەکات.", "Replacing a series resets the replay. Only one series is kept on this phone."), Modifier.padding(12.dp))
        Option(t("نموونەی دەستکرد", "Synthetic sample"), t("سڕینەوەی داتای هاوردەکراو", "Remove imported data"), Icons.undo) { load(Source.SAMPLE) { "" } }
        Option(t("هاوردەکردنی CSV", "Import CSV"), CandleData.HEADER, Icons.file) {
            choosing = false
            picker.launch(openDocumentIntent())
        }
        Small(t("٣٢ تا ١٠٠٠٠ شەمی داخراو، کاتی UTC یان Unix، بە ماوەی یەکسان.", "32–10,000 closed candles, regular UTC intervals. ISO or Unix seconds or milliseconds."), Modifier.padding(12.dp))
        if (desk.connected) for (s in listOf(Source.BTCUSDT, Source.ETHUSDT)) {
            Option(s.title, "Binance Spot · 1h", Icons.globe) { choosing = false; loading = s }
        }
    }
    loading?.let { s ->
        Confirm(s.title, t("بۆ وەرگرتنی داتای گشتیی کاتژمێری، مۆبایلەکەت پەیوەندی بە Binance دەکات. داتای هەڵگیراو دەگۆڕدرێت.", "Fetch a snapshot of closed hourly candles directly from Binance public data? This replaces the saved series. No account or key is used."),
            t("وەرگرتن", "Fetch"), onClose = { loading = null }) { load(s) { SpotHistory.csv(s.name) } }
    }
}

private fun TradeConfig.parts() = listOf(strategy.name, capital, riskPct, stopPct, targetPct, feeBps, slippageBps).map { it.toString() }

internal fun studioConfig(input: List<String>): TradeConfig? {
    if (input.size != 7) return null
    val rule = Strategy.entries.find { it.name == input.first() } ?: return null
    val n = input.drop(1).map { s ->
        s.trim().map { ch -> ch.digitToIntOrNull()?.digitToChar() ?: if (ch == '٫') '.' else ch }
            .joinToString("").toDoubleOrNull() ?: return null
    }
    if (n[0] !in 1.0..1e9 || n[1] !in 0.01..10.0 || n[2] !in 0.01..49.99 ||
        n[3] !in 0.01..99.99 || n[4] !in 0.0..500.0 || n[5] !in 0.0..500.0) return null
    return TradeConfig(rule, n[0], n[1], n[2], n[3], n[4], n[5])
}

@Composable
private fun TradeSettings(cfg: TradeConfig, close: () -> Unit, save: (TradeConfig) -> Unit) {
    var fields by remember { mutableStateOf(cfg.parts()) }
    val valid = studioConfig(fields)
    Sheet(t("ڕێکخستنی تێست", "Test settings"), close) {
        Column(Modifier.fillMaxWidth().padding(8.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in Strategy.entries) Option(s.label, chosen = fields[0] == s.name) { fields = listOf(s.name) + fields.drop(1) }
            val names = listOf(
                t("سەرمایەی مەجازی", "Simulated capital") + " (1–10⁹)",
                t("مەترسی", "Risk") + " % (0.01–10)",
                t("سنووری زیان", "Stop") + " % (0.01–49.99)",
                t("ئامانج", "Target") + " % (0.01–99.99)",
                t("کرێ", "Fee") + " bps (0–500)",
                t("جیاوازی نرخ", "Slippage") + " bps (0–500)"
            )
            names.forEachIndexed { index, name ->
                OutlinedTextField(fields[index + 1], { v ->
                    if (v.length <= 16) fields = fields.toMutableList().apply { set(index + 1, v) }
                }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(name) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Small(t("کرێ و جیاوازی نرخ بۆ هەر لایەک. ١٠٠ خاڵ یەک لە سەدە. گۆڕانکاری تێستی مەجازی لە سەرەتا دەست پێ دەکاتەوە.", "Costs apply on entry and exit. 100 bps = 1%. Changes reset the paper replay."))
            Button({ valid?.let(save) }, Modifier.fillMaxWidth(), enabled = valid != null) { Text(t("جێبەجێکردن", "Apply settings")) }
        }
    }
}

@Composable
internal fun Stat(name: String, value: String, tone: Double = 0.0) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Small(name, Modifier.weight(1f))
        Text(value, style = Mono, color = when { tone < 0 -> palette.error; tone > 0 -> palette.accent; else -> palette.ink })
    }
}

@Composable
internal fun BlockCard(body: @Composable ColumnScope.() -> Unit) {
    Card { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body) }
}

@Composable
internal fun EquityLine(values: List<Double>) {
    if (values.size < 2) return
    val color = if (values.last() < values.first()) palette.error else palette.accent
    val line = palette.line
    Canvas(Modifier.fillMaxWidth().height(64.dp)) {
        val lo = values.min()
        val range = (values.max() - lo).takeIf { it > 0 } ?: 1.0
        fun xy(i: Int) = Offset(size.width * i / values.lastIndex, 4f + (size.height - 8f) * (1f - ((values[i] - lo) / range).toFloat()))
        drawLine(line, xy(0), Offset(size.width, xy(0).y), strokeWidth = 1.dp.toPx())
        val path = androidx.compose.ui.graphics.Path()
        for (i in values.indices) {
            val p = xy(i)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
    }
}

@Composable
private fun <T : Any> Calculate(key: Any, run: () -> T, show: @Composable (T) -> Unit) {
    var result by remember(key) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(key) { result = withContext(Dispatchers.Default) { runCatching { run() } } }
    val done = result
    when {
        done == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
        done.isFailure -> Small(t("هەژمارکردن سەرنەکەوت. داتا و ڕێکخستنەکان بپشکنە.", "Calculation failed. Check data and settings."), color = palette.error)
        else -> show(done.getOrThrow())
    }
}

@Composable
private fun ReportActions(text: String, ask: (String) -> Unit) {
    val context = LocalContext.current
    val prefix = t("ئەنجامەکان و سنووری ئەم تاقیکردنەوەیە بە کوردی ڕوون بکەوە.", "Explain these results and limitations. Do not recommend trades.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ share(context, text) }, Modifier.weight(1f)) { Text(t("هاوبەشکردن", "Share report")) }
        Button({ ask(prefix + "\n" + text) }, Modifier.weight(1f)) { Text(t("شیکردنەوەی ناوخۆیی", "Ask local AI")) }
    }
}

@Composable
private fun BacktestPane(d: Dataset, cfg: TradeConfig, edit: () -> Unit, ask: (String) -> Unit) {
    val context = LocalContext.current
    val l = lang
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var export by remember { mutableStateOf<String?>(null) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val csv = export
        export = null
        if (result.resultCode == Activity.RESULT_OK && uri?.scheme == "content" && csv != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching {
                    val resolver = context.contentResolver
                    check(resolver.displayName(uri)?.endsWith(".csv", true) == true)
                    requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(csv) }
                    check(requireNotNull(resolver.openInputStream(uri)).use { CandleData.read(it) } == csv)
                }.isSuccess }
                notice = if (ok) l.of("CSV هەڵگیرا.", "CSV saved.") else l.of("هەڵگرتن پشتڕاست نەکرایەوە.", "Could not verify the CSV.")
            }
        }
    }
    Calculate(cfg, { FoxEngine.run(d.bars, cfg) }) { report ->
        BlockCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Small(t("قازانج و زیانی پاک", "Net P&L"))
                    Text(amount(report.net), style = MaterialTheme.typography.headlineMedium.said, color = if (report.net >= 0) palette.accent else palette.error)
                }
                OutlinedButton(edit) { Text(cfg.strategy.label) }
            }
            EquityLine(report.equity)
            Stat(t("زۆرترین دابەزین", "Max drawdown"), "${amount(report.maxDrawdownPct)}%")
            Stat(t("مامەڵەی داخراو", "Closed trades"), report.trades.size.toString())
            if (report.trades.isNotEmpty()) Stat(t("ڕێژەی بردنەوە", "Win rate"), "${amount(report.winRatePct)}%")
            Stat(t("فاکتەری قازانج", "Profit factor"), report.profitFactor?.let(::amount) ?: "—")
            report.monteCarlo95Pct?.let { Stat(t("دابەزینی خەمڵێنراو • ٩٥٪", "Bootstrap drawdown · p95"), "${amount(it)}%") }
        }
        BlockCard { TradingChart(d.bars, report.trades) }
        FoxSnapshot(d.bars)
        Small(t("بڕیار لە داخستنی شەم، چوونەژوورەوە لە سەرەتای شەمی دواتر. لە کۆتاییدا هەموو مامەڵەکان دادەخرێن. کرێ و جیاوازی نرخ لە هەردوو لا هەژمار دەکرێن.", "Signals at close, entry at next open. Exit at the stop first on ambiguous candles. Close remaining positions at the end. Costs apply on both sides."))
        Small("SL ${cfg.stopPct}%  ·  TP ${cfg.targetPct}%  ·  ${cfg.feeBps} + ${cfg.slippageBps} bps")
        ReportActions(report.summary(d.bars, cfg, d.source.title), ask)
        if (report.trades.isNotEmpty()) {
            BlockCard {
                Text(t("دوا مامەڵەکان", "Recent exits"), style = MaterialTheme.typography.titleMedium)
                for (f in report.trades.takeLast(8).asReversed()) {
                    Stat("${Instant.ofEpochMilli(d.bars[f.exitIndex].time).toString().take(16).replace('T', ' ')} UTC · ${if (f.side > 0) "↑" else "↓"} ${f.reason}", amount(f.pnl), f.pnl)
                }
                TextButton({
                    export = report.tradeCsv(d.bars, cfg, d.source.title)
                    saver.launch(createDocumentIntent(DocumentFormat.CSV))
                }) { Text(t("هەناردەکردنی هەموو مامەڵەکان • CSV", "Export all trades · CSV")) }
                if (notice.isNotEmpty()) Small(notice)
            }
        }
    }
}

@Composable
private fun StudyPane(d: Dataset, cfg: TradeConfig, ask: (String) -> Unit) {
    ResearchChallenge(d.bars, cfg)
    if (d.bars.size < FotEngine.MIN_RESEARCH_BARS) return
    Calculate(cfg, { FotEngine.research(d.bars, cfg) }) { studies ->
        Text(t("تاقیکردنەوەی پەنجەرەیی", "Walk-forward comparison"), style = MaterialTheme.typography.titleMedium)
        Small(t("سێ ماوەی جیاواز لە بەشی کۆتایی داتا. هەر تێستێک بە هەمان سەرمایەوە دەست پێ دەکات.", "Three separate test windows on the last ${studies.first().testedBars} bars. Each starts flat with the same capital. Results are summed."))
        for (s in studies) BlockCard {
            Text(s.strategy.label, style = MaterialTheme.typography.titleMedium)
            Stat(t("ماوەی قازانجدار", "Profitable windows"), "${s.positive} / ${s.windows}")
            Stat(t("قازانج و زیانی پاک", "Net P&L"), amount(s.net), s.net)
            Stat(t("بە دوو هێندەی تێچوو", "At twice the costs"), amount(s.stressedNet), s.stressedNet)
            Stat(t("ژمارەی مامەڵە", "Trades"), s.trades.toString())
        }
        ReportActions("Simulation • ${d.source.title} • three independent windows • ${cfg.capital} per window, ${cfg.feeBps} bps fee + ${cfg.slippageBps} bps slippage per side.\n" + studies.studyText(), ask)
    }
}

@Composable
private fun PaperPane(d: Dataset, cfg: TradeConfig, cursor: Int, move: (Int) -> Unit) {
    val visible = remember(cursor) { d.bars.take(cursor) }
    val configs = remember(cfg) { Strategy.entries.map { cfg.copy(strategy = it) } }
    BlockCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("دووبارەکردنەوەی مێژوو", "Paper replay"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("$cursor / ${d.bars.size}", Modifier.testTag("studio-cursor"), style = Mono)
        }
        LinearProgressIndicator(progress = { cursor.toFloat() / d.bars.size }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Plain(Icons.undo, t("لە سەرەتاوە", "Reset"), Modifier.testTag("studio-reset")) { move(CandleData.MIN) }
            Button({ move(cursor + 1) }, Modifier.testTag("studio-advance"), enabled = cursor < d.bars.size) { Text("+1") }
            OutlinedButton({ move(cursor + 20) }, enabled = cursor < d.bars.size) { Text("+20") }
            Plain(Icons.next, t("تا کۆتایی", "To end"), enabled = cursor < d.bars.size) { move(d.bars.size) }
        }
    }
    Calculate(cfg to cursor, { FotEngine.paper(visible, configs) }) { paper ->
        BlockCard {
            Small(t("بەهای هەژماری مەجازی", "Simulated account equity"))
            Text(amount(paper.equity), style = MaterialTheme.typography.headlineMedium.said)
            Stat(t("کراوە / داخراو", "Open / closed"), "${paper.openPositions} / ${paper.trades}")
            Stat(t("زۆرترین دابەزین", "Max drawdown"), "${amount(paper.maxDrawdownPct)}%")
            if (paper.halted) Small(t("سنووری زیان. مامەڵەی نوێ وەستێنرا.", "Loss limit hit. New entries paused.") + " · ${paper.halt}", color = palette.error)
            HorizontalDivider(color = palette.line)
            paper.slots.forEachIndexed { i, slot -> Stat(configs[i].strategy.label, amount(slot.net), slot.net) }
            Small(t("بەشەکان یەکسانن. سنووری زیان ٢٪ ڕۆژانە، ٥٪ هەفتانە و ١٠٪ لە لووتکەوە.", "Equal allocation. Loss limits are 2% daily, 5% weekly and 10% from peak. Open positions are marked at the latest close."))
        }
        BlockCard { TradingChart(visible, paper.slots.flatMap { it.trades }) }
        FoxSnapshot(visible)
    }
}
