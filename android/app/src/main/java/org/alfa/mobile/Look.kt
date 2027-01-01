package org.alfa.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The design reference's colours (docs/android-master-plan/design) and their dark counterparts. */
internal data class Palette(
    val teal: Color, val deep: Color, val ground: Color, val sheet: Color, val soft: Color, val tint: Color,
    val edge: Color, val line: Color, val ink: Color, val muted: Color, val mint: Color, val accent: Color,
    val onAccent: Color, val error: Color, val onError: Color, val night: Color, val nightSoft: Color
) {
    val sun = Color(0xFFFFC94A)
    val onSun = Color(0xFF10211D)
}

private val Light = Palette(
    teal = Color(0xFF006B5C), deep = Color(0xFF00493F), ground = Color(0xFFF5F8F7), sheet = Color.White,
    soft = Color(0xFFEAF2F0), tint = Color(0xFFDDEBE7), edge = Color(0xFFB9CBC6), line = Color(0xFFD5E0DD),
    ink = Color(0xFF10211D), muted = Color(0xFF47605A), mint = Color(0xFFCFE9E2), accent = Color(0xFF006B5C),
    onAccent = Color.White, error = Color(0xFFB3261E), onError = Color.White,
    night = Color(0xFF10211D), nightSoft = Color(0xFF2C413C)
)
private val Dark = Palette(
    teal = Color(0xFF00594C), deep = Color(0xFF003D34), ground = Color(0xFF0B1815), sheet = Color(0xFF12231F),
    soft = Color(0xFF1A2F29), tint = Color(0xFF21372F), edge = Color(0xFF4A675E), line = Color(0xFF294039),
    ink = Color(0xFFE6F1EE), muted = Color(0xFFB4C8C2), mint = Color(0xFF1F4B41), accent = Color(0xFF6FD3BF),
    onAccent = Color(0xFF0B1815), error = Color(0xFFFF9B90), onError = Color(0xFF0B1815),
    night = Color(0xFF172B26), nightSoft = Color(0xFF2C413C)
)
private val LocalPalette = staticCompositionLocalOf { Light }
internal val palette: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private val Vazirmatn = FontFamily(listOf(400, 500, 700, 800).map {
    Font(R.font.vazirmatn, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})
internal val Heavy = FontWeight.ExtraBold
internal val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 25.sp, textDirection = TextDirection.Ltr)

/** Screens stay readable on a tablet or a phone on its side. */
internal val WIDE = 640.dp

private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Vazirmatn, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, textDirection = TextDirection.Rtl)

/** For what people, files and answers say: a Latin sentence there reads left to right. */
internal val TextStyle.said get() = copy(textDirection = TextDirection.Content)

private val Type = Typography(
    headlineLarge = type(26, 36, Heavy), headlineMedium = type(25, 35, Heavy), headlineSmall = type(21, 32, Heavy),
    titleLarge = type(19, 30, Heavy), titleMedium = type(16, 26, FontWeight.Bold), titleSmall = type(14, 23, FontWeight.Bold),
    bodyLarge = type(16, 27), bodyMedium = type(15, 25), bodySmall = type(13, 21),
    labelLarge = type(15, 23, FontWeight.Bold), labelMedium = type(13, 20, FontWeight.Bold), labelSmall = type(12, 18)
)

@Composable
internal fun AlfaTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.mint, onPrimaryContainer = p.ink,
        secondary = p.accent, onSecondary = p.onAccent, secondaryContainer = p.mint, onSecondaryContainer = p.ink,
        background = p.ground, onBackground = p.ink, surface = p.ground, onSurface = p.ink,
        surfaceVariant = p.soft, onSurfaceVariant = p.muted, surfaceTint = p.accent,
        surfaceContainerLowest = p.sheet, surfaceContainerLow = p.sheet, surfaceContainer = p.sheet,
        surfaceContainerHigh = p.sheet, surfaceContainerHighest = p.soft,
        outline = p.edge, outlineVariant = p.line, error = p.error, onError = p.onError
    )
    MaterialTheme(colors, typography = Type) {
        CompositionLocalProvider(
            LocalPalette provides p, LocalLayoutDirection provides LayoutDirection.Rtl, LocalContentColor provides p.ink,
            content = content
        )
    }
}

/** Numbers the way Sorani writes them. */
internal fun fa(value: Any): String = value.toString().removeSuffix(".0").map { if (it in '0'..'9') '٠' + (it - '0') else if (it == '.') '٫' else it }.joinToString("")

private fun icon(name: String, path: String, width: Float = 2.2f, filled: Boolean = false) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(path).toNodes(), fill = if (filled) SolidColor(Color.Black) else null,
        stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
    ).build()

internal object Icons {
    val menu = icon("menu", "M4 7h16M4 12h16M10 17h10")
    val send = icon("send", "M12 20V5M5 12l7-7 7 7", 2.6f)
    val stop = icon("stop", "M7 7h10v10H7z", filled = true)
    val plus = icon("plus", "M12 5v14M5 12h14")
    val minus = icon("minus", "M5 12h14")
    val back = icon("back", "M5 12h14M13 6l6 6-6 6") // right to left: back points right
    val check = icon("check", "M5 12.5l4.5 4.5L19 7.5", 3f)
}

@Composable
internal fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FilledIconButton(
        onClick, modifier.size(48.dp), shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = palette.deep, contentColor = Color.White)
    ) { Icon(icon, label) }
}

@Composable
internal fun TopBar(title: String, onBack: () -> Unit, under: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(palette.teal).statusBarsPadding().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, color = Color.White, style = MaterialTheme.typography.headlineMedium)
            RoundButton(Icons.back, "گەڕانەوە بۆ چات", onClick = onBack)
        }
        under()
    }
}
