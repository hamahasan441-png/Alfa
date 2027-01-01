package org.alfa.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.alfa.mobile.trading.Bar
import org.alfa.mobile.trading.FotEngine
import org.alfa.mobile.trading.ResearchTrial
import org.alfa.mobile.trading.TradeConfig
import org.alfa.mobile.trading.TrialScore
import org.alfa.mobile.trading.researchTrial
import java.util.Locale

@Composable
internal fun ResearchChallenge(bars: List<Bar>, config: TradeConfig) {
    var running by remember(bars, config) { mutableStateOf(false) }
    var result by remember(bars, config) { mutableStateOf<ResearchTrial?>(null) }
    var failed by remember(bars, config) { mutableStateOf(false) }
    LaunchedEffect(bars, config, running) {
        if (running) {
            try {
                result = withContext(Dispatchers.Default) { researchTrial(bars, config) }
            } catch (_: IllegalArgumentException) {
                failed = true
            } finally {
                running = false
            }
        }
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t("تاقیکردنەوەی خۆکاری FOT", "FOT · Research challenge"), style = MaterialTheme.typography.titleMedium)
            Small(t(
                "لە ٧٠٪ی یەکەمی داتادا سێ ستراتیژی بە ئامانجی ١، ١٫٥ و ٢ هێندەی دووری سنووری زیان تاقی دەکەینەوە. بەرزترین قازانجی پاک لە لانیکەم ٥ مامەڵە هەڵدەبژێرین. تەنها هەمان ڕێسا لە ٣٠٪ی کۆتاییدا دەپشکنین.",
                "On the first 70% of candles, compare three strategies with targets at 1, 1.5 and 2 times the stop distance. Pick the highest positive net from at least five trades. Test only that rule on the last 30%."
            ))
            val tooShort = bars.size < FotEngine.MIN_RESEARCH_BARS
            val outOfRange = config.stopPct >= 50 || config.feeBps > 500 || config.slippageBps > 500
            if (tooShort) Small(t("لانیکەم ١٨٠ شەم پێویستە.", "At least 180 candles are needed."))
            if (outOfRange) Small(t("سنووری زیان لە ٥٠٪ کەمتر بێت. کرێ و جیاوازی نرخ هەریەکەیان تا ٥٪ بن.", "Use a stop below 50% and fees and slippage up to 5% each."))
            if (result == null) {
                Button(
                    onClick = { failed = false; running = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !running && !tooShort && !outOfRange,
                ) {
                    Text(if (running) t("تاقی دەکرێتەوە…", "Comparing…") else t("٩ ڕێسا تاقی بکەرەوە", "Compare 9 rules"))
                }
            }
            if (failed) Small(t("نرخ و ڕێکخستنەکان بپشکنە.", "Check the candle prices and settings."), color = palette.error)
            result?.let { trial ->
                HorizontalDivider(color = palette.line)
                val count = num(trial.attempts.size)
                val train = num(trial.trainingBars)
                val test = num(bars.size - trial.trainingBars)
                Small(t("$count هەوڵ · $train شەم بۆ هەڵبژاردن · $test بۆ پشکنین", "$count attempts · $train selection candles · $test held out"))
                val check = trial.holdout
                if (check == null) {
                    Text(t("بەڵگە بەس نییە. هیچ ڕێسایەک مەرجەکانی هەڵبژاردنی تێنەپەڕاند.", "Not enough evidence. No rule met the selection criteria."))
                } else {
                    val label = check.candidate.strategy.label
                    val ratio = num(check.candidate.multiple)
                    Text(t("\u2066$label\u2069 · ئامانج $ratio هێندە", "$label · $ratio× target"), style = MaterialTheme.typography.titleSmall)
                    TrialLine(t("هەڵبژاردن", "Selection"), check.candidate.training)
                    TrialLine(t("پشکنینی کۆتایی", "Held out"), check.normal)
                    TrialLine(t("بە دوو هێندە کرێ و جیاوازی نرخ", "Held out at double fees and slippage"), check.stressed)
                    Text(when {
                        check.insufficient -> t("بەڵگە بەس نییە. هەر پشکنینێک لانیکەم ٣ مامەڵەی دەوێت.", "Not enough evidence. Each holdout run needs at least three trades.")
                        config.feeBps == 0.0 && config.slippageBps == 0.0 -> t("کرێ و جیاوازی نرخ سفرن. لە پشکنینی دووەمدا تێچوو نەگۆڕاوە.", "Fees and slippage are zero. The second run tests the same costs.")
                        check.normal.net <= 0 || check.stressed.net <= 0 -> t("لانیکەم یەک پشکنینی کۆتایی بێ قازانج بوو.", "At least one holdout run made no profit.")
                        else -> t("هەردوو پشکنینەکە لەم ماوەیەدا قازانجیان کرد.", "Both holdout runs were positive in this period.")
                    })
                }
            }
            Small(t(
                "تەنها یەک ماوەی مێژووییە. گۆڕینی ڕێکخستنەکان دوای بینینی ئەنجام دەتوانێت هەڵسەنگاندنەکە بە لایەکدا ببات.",
                "One historical split. Changing settings after seeing results can bias the comparison."
            ))
        }
    }
}

@Composable
private fun TrialLine(label: String, score: TrialScore) {
    val net = num(String.format(Locale.US, "%+.2f", score.net))
    val trades = num(score.trades)
    Small(t("$label · \u2066$net\u2069 پاک · $trades مامەڵە", "$label · $net net · $trades trades"), color = palette.ink)
}
