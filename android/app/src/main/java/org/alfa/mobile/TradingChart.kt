package org.alfa.mobile

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.alfa.mobile.trading.Bar
import org.alfa.mobile.trading.Fill
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private fun utc(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(ZoneOffset.UTC)
private val clock = utc("HH:mm")
private val day = utc("MM-dd")
private val stamp = utc("yyyy-MM-dd HH:mm:ss 'UTC'")

// Adapted from Foxtrader's ChartViewport. A null start follows the newest replay candle.
// Keep fractional offsets between gestures so a slow drag still moves by a whole candle.
private class CandleWindow {
    var count by mutableFloatStateOf(44f)
    var start by mutableStateOf<Float?>(null)
    var selected by mutableIntStateOf(-1)

    fun move(total: Int, pan: Float, zoom: Float, anchor: Float) {
        val span = min(count, total.toFloat())
        val left = start?.coerceIn(0f, total - span) ?: (total - span)
        if (zoom != 1f && zoom.isFinite() && zoom > 0) {
            count = (span / zoom).coerceIn(8f, min(160f, max(8f, total.toFloat())))
        }
        // Keep the bar under the pinch centre at the same screen position.
        val next = min(count, total.toFloat())
        val offset = left + (span - next) * anchor.coerceIn(0f, 1f) - pan * next
        start = offset.coerceAtLeast(0f).takeIf { it < total - next }
        selected = -1
    }
}

@Composable
internal fun TradingChart(bars: List<Bar>, trades: List<Fill>, modifier: Modifier = Modifier) {
    if (bars.isEmpty()) {
        Box(modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
            Small(t("هێشتا هیچ شەمێک نییە", "No candles yet"))
        }
        return
    }
    val p = palette
    val total = bars.size
    val view = remember(bars.first()) { CandleWindow() }
    val count = min(total, view.count.roundToInt())
    val first = view.start?.roundToInt()?.coerceIn(0, total - count) ?: (total - count)
    val last = first + count - 1
    val window = first..last
    val focus = view.selected.takeIf { it in window } ?: last
    val bar = bars[focus]
    val high = window.maxOf { bars[it].high }
    val low = window.minOf { bars[it].low }
    val maxVol = window.maxOf { bars[it].volume }
    val range = (high - low).takeIf { it > 0 } ?: max(abs(high) * 0.02, 1e-8)
    val top = high + (range - (high - low)) / 2
    val decimals = (2 - floor(log10(range)).toInt()).coerceIn(2, 9)
    val price = remember(decimals) { DecimalFormat("0." + "0".repeat(decimals), DecimalFormatSymbols(Locale.US)) }
    val volume = remember { DecimalFormat("#,##0.####", DecimalFormatSymbols(Locale.US)) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val axis = if (bars[last].time - bars[first].time >= 86_400_000L) day else clock
    val description = t("نرخی شەمەکان و قەبارەی مامەڵەکان", "Candlesticks and volume")
    val quote = if (bar.close >= bar.open) p.accent else p.error
    val values = remember(bar, price) {
        "O ${price.format(bar.open)}   H ${price.format(bar.high)}   L ${price.format(bar.low)}   C ${price.format(bar.close)}"
    }
    val axisWidth = 72.dp
    var big by remember { mutableStateOf(false) }
    if (big) BigChart(bars, trades) { big = false }
    Column(modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val label = Mono.copy(fontSize = 12.sp, lineHeight = 18.sp)
            Text("${stamp.format(Instant.ofEpochMilli(bar.time))}   V ${volume.format(bar.volume)}", style = label, color = p.muted)
            Text(values, style = label, color = quote)
            Canvas(
                Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = description }
                    .pointerInput(view, total) {
                        detectTapGestures { point ->
                            val width = (size.width - axisWidth.toPx()).coerceAtLeast(1f)
                            if (point.x in 0f..<width) {
                                val n = min(total, view.count.roundToInt())
                                val from = view.start?.roundToInt()?.coerceIn(0, total - n) ?: (total - n)
                                val index = from + (point.x / width * n).toInt().coerceIn(0, n - 1)
                                view.selected = if (view.selected == index) -1 else index
                            }
                        }
                    }
                    .pointerInput(view, total) {
                        // Only take horizontal drags and pinches. Vertical drags scroll the page.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val width = (size.width - axisWidth.toPx()).coerceAtLeast(1f)
                            var dragging = false
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.none { it.pressed } || event.changes.any { it.isConsumed }) break
                                if (!dragging && event.changes.size == 1) {
                                    val delta = event.changes.first().position - down.position
                                    if (delta.getDistance() < viewConfiguration.touchSlop) continue
                                    if (abs(delta.y) > abs(delta.x)) break
                                }
                                dragging = true
                                val centre = event.calculateCentroid(useCurrent = false)
                                if (centre != Offset.Unspecified) {
                                    view.move(total, event.calculatePan().x / width, event.calculateZoom(), centre.x / width)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            ) {
                val width = size.width - axisWidth.toPx()
                if (width <= 0f) return@Canvas
                val pad = 18.dp.toPx()
                val height = size.height - 2 * pad - 62.dp.toPx()
                val bottom = size.height - 22.dp.toPx()
                val pitch = width / count
                val body = (pitch * 0.68f).roundToInt().coerceAtLeast(1).toFloat().coerceAtMost(18.dp.toPx())
                fun x(i: Int) = (i - first + 0.5f) * pitch
                fun y(value: Double) = pad + ((top - value) / range * height).toFloat()
                fun point(i: Int) = Instant.ofEpochMilli(bars[i].time)
                fun direction(b: Bar) = if (b.close >= b.open) p.accent else p.error
                val textSize = 11.dp.toPx()
                val mid = width + axisWidth.toPx() / 2
                fun drawLabel(text: String, cx: Float, cy: Float, strong: Boolean = false) {
                    paint.textAlign = Paint.Align.CENTER
                    paint.color = (if (strong) p.onAccent else p.muted).toArgb()
                    paint.textSize = textSize
                    paint.textSize *= min(1f, (axisWidth.toPx() - 8.dp.toPx()) / paint.measureText(text))
                    drawContext.canvas.nativeCanvas.drawText(text, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
                }
                val currentY = y(bars[last].close)
                repeat(5) { tick ->
                    val level = top - range * tick / 4
                    val at = y(level)
                    drawLine(p.line, Offset(0f, at), Offset(width, at))
                    if (abs(at - currentY) > 18.dp.toPx()) drawLabel(price.format(level), mid, at)
                }
                val ticks = (width / 68.dp.toPx()).toInt().coerceIn(1, count)
                repeat(ticks) { tick ->
                    val i = first + ((tick + 0.5f) * count / ticks).toInt()
                    drawLine(p.line, Offset(x(i), pad), Offset(x(i), bottom))
                    drawLabel(axis.format(point(i)), x(i), bottom + 12.dp.toPx())
                }
                if (view.selected in window) {
                    drawRect(p.tint.copy(alpha = 0.6f), Offset(x(focus) - pitch / 2, 0f), Size(pitch, bottom))
                    drawLine(p.muted, Offset(x(focus), 0f), Offset(x(focus), bottom))
                }
                // Visible bars and pixel-snapped bodies follow Foxtrader's ChartCandleLayer.
                for (i in window) {
                    val b = bars[i]
                    val ink = direction(b)
                    val left = (x(i) - body / 2).roundToInt().toFloat()
                    val centre = left + body / 2
                    drawLine(ink, Offset(centre, y(b.high)), Offset(centre, y(b.low)), min(body, 1.dp.toPx()))
                    val open = y(b.open)
                    val close = y(b.close)
                    drawRect(ink, Offset(left, min(open, close)), Size(body, abs(open - close).coerceAtLeast(1f)))
                    if (maxVol > 0) {
                        val h = (b.volume / maxVol).toFloat() * 32.dp.toPx()
                        drawRect(ink.copy(alpha = 0.38f), Offset(left, bottom - h), Size(body, h))
                    }
                }
                val radius = 4.dp.toPx()
                for (trade in trades) {
                    if (trade.entryIndex in window) {
                        val i = trade.entryIndex
                        val long = trade.side > 0
                        val sign = if (long) 1 else -1
                        val apex = if (long) y(bars[i].low) + radius else y(bars[i].high) - radius
                        val base = apex + sign * 2 * radius
                        val arrow = Path().apply {
                            moveTo(x(i), apex)
                            lineTo(x(i) - radius, base)
                            lineTo(x(i) + radius, base)
                            close()
                        }
                        drawPath(arrow, if (long) p.accent else p.error)
                    }
                    if (trade.exitIndex in window) {
                        val at = Offset(x(trade.exitIndex), y(trade.exit.coerceIn(low, high)))
                        drawCircle(p.sheet, radius, at)
                        drawCircle(p.ink, radius, at, style = Stroke(1.5.dp.toPx()))
                    }
                }
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                drawLine(p.accent, Offset(0f, currentY), Offset(width, currentY), 1.dp.toPx(), pathEffect = dash)
                drawRoundRect(p.accent, Offset(width, currentY - 10.dp.toPx()), Size(axisWidth.toPx(), 20.dp.toPx()), CornerRadius(radius))
                drawLabel(price.format(bars[last].close), mid, currentY, true)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Small(
                if (trades.isEmpty()) t("شەمێک هەڵبژێرە", "Tap a candle")
                else t("▲▼ چوونەژوورەوە  ○ دەرچوون", "▲▼ Entry  ○ Exit"),
                Modifier.weight(1f)
            )
            Plain(Icons.expand, t("چارتی پڕ بە شاشە", "Full screen chart")) { big = true }
            val out = t("بچووککردنەوە", "Zoom out")
            IconButton(
                { view.move(total, 0f, 0.75f, if (view.start == null) 1f else 0.5f) },
                Modifier.semantics { contentDescription = out }, enabled = count < min(160, total)
            ) { Text("−", fontSize = 24.sp) }
            Plain(Icons.plus, t("گەورەکردنەوە", "Zoom in"), enabled = count > 8) {
                view.move(total, 0f, 1.4f, if (view.start == null) 1f else 0.5f)
            }
            Plain(Icons.again, t("گەڕانەوە بۆ دوا شەم", "Reset to latest candle")) {
                view.start = null
                view.count = 44f
                view.selected = -1
            }
        }
    }
}
