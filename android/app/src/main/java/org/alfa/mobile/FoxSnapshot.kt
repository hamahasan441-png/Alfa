package org.alfa.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.alfa.mobile.trading.Bar
import org.alfa.mobile.trading.FoxIndicators
import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

@Composable
internal fun FoxSnapshot(bars: List<Bar>) {
    val reading = remember(bars) { FoxIndicators.snapshot(bars) }
    if (reading == null) {
        Small(t("بۆ شیکردنەوە پێویستمان بە ٢١ شەمی داخراوە.", "Analysis needs 21 closed candles."))
        return
    }
    val trend = when {
        reading.ema9 > reading.ema21 -> t("ئاراستەی سەرەوە", "Uptrend")
        reading.ema9 < reading.ema21 -> t("ئاراستەی خوارەوە", "Downtrend")
        else -> t("بێ گۆڕان", "Flat")
    }
    val sweep = when {
        reading.sweptLow && reading.sweptHigh -> t("نرخ هەردوو سنوورەکەی تێپەڕاند و گەڕایەوە.", "Both levels swept and reclaimed.")
        reading.sweptLow -> t("نرخ لە پاڵپشتی دابەزی و گەڕایەوە سەرووی.", "Price swept support and closed back above it.")
        reading.sweptHigh -> t("نرخ لە بەرگری بەرزتر بوو و گەڕایەوە خوارەوەی.", "Price swept resistance and closed back below it.")
        else -> t("هیچ تێپەڕین و گەڕانەوەیەک لە دوایین شەمدا نییە.", "No liquidity sweep on the last closed candle.")
    }
    Card {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("دوایین شەمی داخراو", "Last closed candle"), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingCell("EMA 9/21", trend)
                ReadingCell("RSI 14", String.format(Locale.US, "%.1f", reading.rsi))
                ReadingCell("ATR 14", priceText(reading.atr))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingCell(t("پاڵپشتی · ٢٠ شەم", "Support · 20 bars"), priceText(reading.support))
                ReadingCell(t("بەرگری · ٢٠ شەم", "Resistance · 20 bars"), priceText(reading.resistance))
            }
            Small(sweep)
        }
    }
}

private fun priceText(value: Double): String {
    if (!value.isFinite()) return "—"
    val n = BigDecimal.valueOf(value).round(MathContext(7)).stripTrailingZeros()
    return if (value == 0.0 || value in 1e-6..1e9) n.toPlainString() else n.toString()
}

@Composable
private fun RowScope.ReadingCell(label: String, value: String) {
    Column(Modifier.weight(1f)) {
        Small(label)
        Text(value, style = MaterialTheme.typography.titleSmall.said)
    }
}
