package org.alfa.mobile.trading

import java.time.Instant
import java.util.Locale

internal fun amount(n: Double) = String.format(Locale.US, "%,.2f", n)

/** The same deterministic engine supplies the UI, explicit shares and the read-only agent tool. */
internal fun TradeReport.summary(bars: List<Bar>, cfg: TradeConfig, source: String): String = buildString {
    appendLine("Alfa • simulation only • $source")
    appendLine("${bars.size} closed candles, UTC opens ${Instant.ofEpochMilli(bars.first().time)} to ${Instant.ofEpochMilli(bars.last().time)}.")
    appendLine("${cfg.strategy.label} • start ${amount(cfg.capital)} • risk budget ${cfg.riskPct}% • SL ${cfg.stopPct}% • TP ${cfg.targetPct}%.")
    appendLine("Next open, both directions, 1× cap. Per side: fee ${cfg.feeBps} bps, slippage ${cfg.slippageBps} bps. Stop first if ambiguous. Liquidate at end.")
    appendLine("Net ${amount(net)} • closed trades ${trades.size} • max close drawdown ${amount(maxDrawdownPct)}%")
    if (trades.isNotEmpty()) appendLine("Wins ${amount(winRatePct)}% • profit factor ${profitFactor?.let(::amount) ?: "n/a"}")
    monteCarlo95Pct?.let { appendLine("Resampled drawdown p95 ${amount(it)}% (250 runs).") }
    append("Historical simulation only. No orders placed. No guarantee of future performance.")
}

internal fun List<Study>.studyText(): String = joinToString("\n") { s ->
    "${s.strategy.label} • ${s.positive}/${s.windows} profitable windows • net ${amount(s.net)} (${s.trades} trades) • double costs ${amount(s.stressedNet)} (${s.stressedTrades} trades)"
}

internal fun TradeReport.tradeCsv(bars: List<Bar>, cfg: TradeConfig, source: String): String = buildString {
    appendLine("simulation,strategy,fee_bps_per_side,slippage_bps_per_side,entry_bar_utc,exit_bar_utc,side,entry,exit,net,reason")
    for (fill in trades) {
        append("$source,${cfg.strategy.label},${cfg.feeBps},${cfg.slippageBps},")
        append("${Instant.ofEpochMilli(bars[fill.entryIndex].time)},${Instant.ofEpochMilli(bars[fill.exitIndex].time)},")
        appendLine("${if (fill.side > 0) "long" else "short"},${fill.entry},${fill.exit},${fill.pnl},${fill.reason}")
    }
}
