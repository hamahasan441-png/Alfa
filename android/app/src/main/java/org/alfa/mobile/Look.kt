package org.alfa.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role as Kind
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Quiet surfaces for long reading, with the brand's teal and sun kept for what acts. */
internal data class Palette(
    val dark: Boolean, val ground: Color, val sheet: Color, val side: Color, val soft: Color, val tint: Color, val line: Color,
    val ink: Color, val muted: Color, val mint: Color, val accent: Color, val onAccent: Color,
    val error: Color, val onError: Color, val errorSoft: Color, val add: Color, val code: Color, val codeInk: Color
) {
    val teal = Color(0xFF006B5C)
    val sun = Color(0xFFFFC94A)
}

private val Light = Palette(
    dark = false, ground = Color(0xFFFCFCFA), sheet = Color.White, side = Color(0xFFF4F6F4), soft = Color(0xFFF0F3F1), tint = Color(0xFFE5EBE8), line = Color(0xFFDFE5E2),
    ink = Color(0xFF15211D), muted = Color(0xFF586962), mint = Color(0xFFDDF0EA), accent = Color(0xFF006B5C), onAccent = Color.White,
    error = Color(0xFFB3261E), onError = Color.White, errorSoft = Color(0xFFFBE9E7), add = Color(0xFF12714B), code = Color(0xFFF4F6F5), codeInk = Color(0xFF1D2B27)
)
private val Dark = Palette(
    dark = true, ground = Color(0xFF101513), sheet = Color(0xFF1A211E), side = Color(0xFF0C110F), soft = Color(0xFF1F2724), tint = Color(0xFF2A3430), line = Color(0xFF2B3531),
    ink = Color(0xFFEBF0EE), muted = Color(0xFFA2B0AA), mint = Color(0xFF1D3D36), accent = Color(0xFF6FD3BF), onAccent = Color(0xFF0B1815),
    error = Color(0xFFFF9B90), onError = Color(0xFF2A0B08), errorSoft = Color(0xFF36201E), add = Color(0xFF7FD9A8), code = Color(0xFF161C1A), codeInk = Color(0xFFDDE6E2)
)
private val LocalPalette = staticCompositionLocalOf { Light }
/** For what is drawn outside of the screen. */
internal fun paletteOf(dark: Boolean) = if (dark) Dark else Light
internal val palette: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private val Vazirmatn = FontFamily(listOf(400, 500, 600, 700, 800).map {
    Font(R.font.vazirmatn, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})
internal val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 21.sp, textDirection = TextDirection.Ltr)

/** Screens stay readable on a tablet or a phone on its side. */
internal val WIDE = 720.dp

/** For what people, files and answers say: each paragraph reads in its own direction. */
internal val TextStyle.said get() = copy(textDirection = TextDirection.Content)

private fun typography(l: Lang): Typography {
    fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Vazirmatn, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, textDirection = if (l.rtl) TextDirection.Rtl else TextDirection.Ltr)
    return Typography(
        headlineLarge = type(27, 38, FontWeight.Bold), headlineMedium = type(22, 32, FontWeight.Bold), headlineSmall = type(19, 29, FontWeight.Bold),
        titleLarge = type(18, 28, FontWeight.Bold), titleMedium = type(16, 25, FontWeight.SemiBold), titleSmall = type(14, 22, FontWeight.SemiBold),
        bodyLarge = type(16, 27), bodyMedium = type(15, 24), bodySmall = type(13, 20),
        labelLarge = type(15, 22, FontWeight.SemiBold), labelMedium = type(13, 19, FontWeight.Medium), labelSmall = type(12, 17)
    )
}

@Composable
internal fun AlfaTheme(dark: Boolean = false, language: Lang = Lang.KU, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val colors = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.mint, onPrimaryContainer = p.ink,
        secondary = p.accent, onSecondary = p.onAccent, secondaryContainer = p.tint, onSecondaryContainer = p.ink,
        background = p.ground, onBackground = p.ink, surface = p.ground, onSurface = p.ink,
        surfaceVariant = p.soft, onSurfaceVariant = p.muted, surfaceTint = p.accent,
        surfaceContainerLowest = p.sheet, surfaceContainerLow = p.sheet, surfaceContainer = p.sheet,
        surfaceContainerHigh = p.sheet, surfaceContainerHighest = p.soft,
        outline = p.line, outlineVariant = p.line, error = p.error, onError = p.onError
    )
    MaterialTheme(colors, typography = remember(language) { typography(language) }) {
        CompositionLocalProvider(
            LocalPalette provides p, LocalLang provides language, LocalContentColor provides p.ink,
            LocalLayoutDirection provides if (language.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr, content = content
        )
    }
}

private fun icon(name: String, path: String, width: Float = 1.8f, filled: Boolean = false, mirror: Boolean = false) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirror).addPath(
        PathParser().parsePathString(path).toNodes(), fill = if (filled) SolidColor(Color.Black) else null,
        stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
    ).build()

internal object Icons {
    val menu = icon("menu", "M4 8h16M4 16h10", 2f, mirror = true)
    val send = icon("send", "M12 19V5M6 11l6-6 6 6", 2.4f)
    val stop = icon("stop", "M8 8h8v8H8z", filled = true)
    val plus = icon("plus", "M12 5v14M5 12h14", 2f)
    val back = icon("back", "M19 12H5M11 6l-6 6 6 6", 2f, mirror = true)
    val next = icon("next", "M9 6l6 6-6 6", 2f, mirror = true)
    val down = icon("down", "M6 9l6 6 6-6", 2f)
    val check = icon("check", "M5 12.5l4.5 4.5L19 7.5", 2.4f)
    val close = icon("close", "M6 6l12 12M18 6L6 18", 2f)
    val new = icon("new", "M12 4H6.5A2.5 2.5 0 0 0 4 6.500v11A2.5 2.5 0 0 0 6.500 20h11a2.500 2.500 0 0 0 2.500-2.500V12M10 14l.8-3.200L18 3.600a1.700 1.700 0 0 1 2.400 2.400l-7.200 7.200z")
    val search = icon("search", "M10.500 17a6.500 6.500 0 1 0 0-13 6.500 6.500 0 0 0 0 13M15.500 15.500L20 20")
    val more = icon("more", "M5 12h.01M12 12h.01M19 12h.01", 2.8f)
    val pin = icon("pin", "M9 4h6M10 4v6l-3 4h10l-3-4V4M12 14v6")
    val trash = icon("trash", "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13M10.500 11v5M13.500 11v5")
    val edit = icon("edit", "M5 19l1-4L16.500 4.500a2 2 0 0 1 3 3L9 18z")
    val copy = icon("copy", "M9 9h10v11H9zM15 9V4H5v11h4")
    val share = icon("share", "M12 15V4M8 7.500L12 4l4 3.500M5 12v8h14v-8")
    val again = icon("again", "M19 12a7 7 0 1 1-2.200-5.100M19 4v4h-4")
    val undo = icon("undo", "M8 5L4 9l4 4M4 9h10a5.500 5.500 0 0 1 0 11H8")
    val file = icon("file", "M6 3h8l4 4v14H6zM14 3v4h4")
    val folder = icon("folder", "M3 6h6l2 2.500h10V19H3z")
    val gear = icon("gear", "M4 7h9M17 7h3M4 17h3M11 17h9M15 4.800v4.400M9 14.800v4.400", 2f)
    val globe = icon("globe", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M3 12h18M12 3c3 3 3.500 6 3.500 9s-.5 6-3.500 9c-3-3-3.500-6-3.500-9S9 6 12 3")
    val key = icon("key", "M8 19a4 4 0 1 0 0-8 4 4 0 0 0 0 8M11 12l8-8M16 7l3 3")
    val spark = icon("spark", "M12 3l1.900 6.100L20 11l-6.100 1.900L12 19l-1.900-6.100L4 11l6.100-1.900z")
    val think = icon("think", "M9 18h6M10 21h4M12 3a6 6 0 0 0-3.500 10.900V15h7v-1.100A6 6 0 0 0 12 3")
    val list = icon("list", "M10 6h10M10 12h10M10 18h10M4 6l1 1 2-2M4 12l1 1 2-2M4 18l1 1 2-2", mirror = true)
    val team = icon("team", "M9 11a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7M3 20c0-3.500 2.500-5.500 6-5.500s6 2 6 5.500M15.500 4.500a3.500 3.500 0 0 1 0 6M17.500 15c2.200.7 3.500 2.400 3.500 5")
    val chat = icon("chat", "M5 5h14v11h-8l-4 4v-4H5z")
    val code = icon("code", "M8 7l-5 5 5 5M16 7l5 5-5 5M13.500 5l-3 14", 2f)
    val run = icon("run", "M13 3L5 14h6l-1 7 8-11h-6z")
    val image = icon("image", "M4 5h16v14H4zM4 16l5-5 4 4 2-2 5 4M15 9h.01")
    val camera = icon("camera", "M4 8h3.500L9.500 5h5L16.500 8H20v11H4zM12 16.500a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7")
    val clip = icon("clip", "M8 12.500l5.500-5.500a3 3 0 0 1 4.200 4.200L10 19a5 5 0 0 1-7-7l7-7")
    val warn = icon("warn", "M12 4l9 16H3zM12 10v4M12 17h.01")
    val save = icon("save", "M7 4h10v16l-5-4-5 4z")
    val hand = icon("hand", "M5 3h9v18H5zM8.500 18h2M17 8.500c1.300 2 1.300 5 0 7M19.700 6c2.400 3.500 2.400 8.500 0 12")
    val phone = icon("phone", "M7 3h10v18H7zM11 18h2")
    val bell = icon("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 21h4")
    val look = icon("look", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M12 3v18")
    val eye = icon("eye", "M2.500 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6")
    val sum = icon("sum", "M5 7h6M8 4v6M14 7h5M5 16.500h6M14 15h5M14 18.500h5")
    val coin = icon("coin", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M15 9a3 2 0 0 0-3-1.500c-1.800 0-3 .900-3 2.200 0 3.200 6 1.600 6 4.600 0 1.300-1.200 2.200-3 2.200a3 2 0 0 1-3-1.500M12 6v1.500M12 16.500V18")
    val link = icon("link", "M9 15l6-6M11 6.500l1.500-1.500a4.500 4.500 0 0 1 6.500 6.500L17.500 13M13 17.500L11.500 19A4.500 4.500 0 0 1 5 12.500L6.500 11")
    val branch = icon("branch", "M7 8.500v7M7 8.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5M7 20.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5M17 9.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5M17 9.500c0 4-4 4-10 6")
    val merge = icon("merge", "M7 8.500v7M7 8.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5M7 20.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5M17 20.500a2.500 2.500 0 1 0 0-5 2.500 2.500 0 0 0 0 5M17 15.500V9a3 3 0 0 0-3-3h-2.500M13.500 3.500L11 6l2.500 2.500")
    val chart = icon("chart", "M3 4v16h18M6 15l4-5 4 3 6-8M15 5h5v5")
    val expand = icon("expand", "M9 4H4v5M15 4h5v5M9 20H4v-5M15 20h5v-5")
    val target = icon("target", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M12 16.500a4.500 4.500 0 1 0 0-9 4.500 4.500 0 0 0 0 9M12 12h.01")
    val clock = icon("clock", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18M12 7v5l3.500 2")
}

internal val Mode.icon get() = when (this) { Mode.AUTO -> Icons.spark; Mode.CHAT -> Icons.chat; Mode.AGENT -> Icons.run; Mode.PLAN -> Icons.list; Mode.META -> Icons.team; Mode.GOAL -> Icons.target }

/** The launcher's mark, small, beside what Alfa says. */
@Composable
internal fun Mark(size: Dp = 28.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 3.2f)).background(palette.teal), Alignment.Center) {
        Image(painterResource(R.drawable.alfa), null, Modifier.size(size).scale(1.45f))
    }
}

@Composable
internal fun Plain(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = palette.ink, size: Dp = 48.dp, onClick: () -> Unit) {
    IconButton(onClick, modifier.size(size), enabled) { Icon(icon, label, Modifier.size(22.dp), tint = if (enabled) color else palette.muted.copy(alpha = 0.5f)) }
}

/** The bar of a screen that opens over the chat. */
@Composable
internal fun TopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(palette.ground).statusBarsPadding()) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Plain(Icons.back, t("گەڕانەوە", "Back"), onClick = onBack)
            Text(title, Modifier.weight(1f).padding(horizontal = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetMaxWidth = WIDE,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink, tonalElevation = 0.dp
    ) {
        Text(title, Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 20.dp), content = content)
    }
}

/** A row of a sheet or a menu. chosen is null for an action, true or false for one of several choices. */
@Composable
internal fun Option(name: String, say: String = "", icon: ImageVector? = null, chosen: Boolean? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (danger) palette.error else palette.ink
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if (chosen == true) Modifier.background(palette.mint) else Modifier)
            .clickable(enabled, role = if (chosen == null) Kind.Button else Kind.RadioButton, onClick = onClick)
            .semantics { if (chosen != null) selected(chosen) }.heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = ink.copy(alpha = if (enabled) 1f else 0.4f))
        Column(Modifier.weight(1f)) {
            Text(name, color = ink.copy(alpha = if (enabled) 1f else 0.4f), style = MaterialTheme.typography.titleMedium.said)
            if (say.isNotEmpty()) Text(say, color = palette.muted, style = MaterialTheme.typography.bodySmall)
        }
        if (chosen == true) Icon(Icons.check, null, Modifier.size(20.dp), tint = palette.accent)
    }
}
private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.selected(on: Boolean) { set(androidx.compose.ui.semantics.SemanticsProperties.Selected, on) }

@Composable
internal fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(18.dp), palette.sheet, palette.ink, border = BorderStroke(1.dp, palette.line)) { Column(content = content) }

@Composable
internal fun Small(text: String, modifier: Modifier = Modifier, color: Color = palette.muted) = Text(text, modifier, color, style = MaterialTheme.typography.bodySmall)

@Composable
internal fun Confirm(title: String, say: String, yes: String, danger: Boolean = false, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onClose, title = { Text(title) }, text = { Text(say) },
    confirmButton = { TextButton({ onYes(); onClose() }, colors = if (danger) ButtonDefaults.textButtonColors(contentColor = palette.error) else ButtonDefaults.textButtonColors()) { Text(yes) } },
    dismissButton = { TextButton(onClose) { Text(t("پاشگەزبوونەوە", "Cancel")) } }
)
