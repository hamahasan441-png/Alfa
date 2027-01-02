package org.alfa.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The Markdown that answers use. Anything else stays readable as plain text. */
internal sealed interface Md {
    data class Words(val text: String) : Md
    data class Head(val level: Int, val text: String) : Md
    data class Item(val depth: Int, val mark: String, val text: String) : Md
    data class Code(val lang: String, val text: String) : Md
    data class Quote(val text: String) : Md
    data class Table(val rows: List<List<String>>) : Md
    data object Rule : Md
}

private val HEAD = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
private val ITEM = Regex("^(\\s*)([-*+]|\\d{1,3}[.)]|[٠-٩]{1,3}[.)])\\s+(.*)$")
private val FENCE = Regex("^\\s*(```+|~~~+)\\s*([^`]*)$")
private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
private val TABLE = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")

internal fun markdown(text: String): List<Md> {
    val out = mutableListOf<Md>()
    val lines = text.replace("\r\n", "\n").split('\n')
    val words = StringBuilder()
    fun flush() { if (words.isNotBlank()) out += Md.Words(words.toString().trim('\n')); words.clear() }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val fence = FENCE.find(line)
        if (fence != null) {
            flush()
            val end = fence.groupValues[1]
            val code = mutableListOf<String>()
            i++
            while (i < lines.size && !(lines[i].trim().startsWith(end) && lines[i].trim().all { it == end[0] })) code += lines[i++]
            i++
            out += Md.Code(fence.groupValues[2].trim().substringBefore(' '), code.joinToString("\n"))
            continue
        }
        val head = HEAD.find(line)
        val item = ITEM.find(line)
        when {
            line.isBlank() -> flush()
            head != null -> { flush(); out += Md.Head(head.groupValues[1].length, head.groupValues[2]) }
            RULE.matches(line) -> { flush(); out += Md.Rule }
            line.trimStart().startsWith(">") -> {
                flush()
                val said = mutableListOf<String>()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) said += lines[i++].trimStart().removePrefix(">").removePrefix(" ")
                out += Md.Quote(said.joinToString("\n"))
                continue
            }
            '|' in line && i + 1 < lines.size && '|' in lines[i + 1] && TABLE.matches(lines[i + 1]) -> {
                flush()
                fun cells(row: String) = row.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }
                val top = cells(line)
                val rows = mutableListOf(top)
                i += 2
                while (i < lines.size && '|' in lines[i]) { val c = cells(lines[i++]); rows += List(top.size) { c.getOrElse(it) { "" } } }
                out += Md.Table(rows)
                continue
            }
            item != null -> {
                flush()
                val (space, mark, body) = item.destructured
                out += Md.Item((space.replace("\t", "    ").length / 2).coerceAtMost(5), if (mark[0] in "-*+") "•" else mark, body)
            }
            // An indented line right after an item continues it.
            line.startsWith("  ") && words.isEmpty() && out.lastOrNull() is Md.Item && lines[i - 1].isNotBlank() ->
                out[out.lastIndex] = (out.last() as Md.Item).let { it.copy(text = it.text + "\n" + line.trim()) }
            else -> { if (words.isNotEmpty()) words.append('\n'); words.append(line) }
        }
        i++
    }
    flush()
    return out
}

internal val INLINE = Regex("`([^`\\n]+)`|\\*\\*(.+?)\\*\\*|__(.+?)__|~~(.+?)~~|(?<![\\w*])\\*([^*\\s][^*\\n]*?)\\*(?![\\w*])|(?<![\\w_])_([^_\\s][^_\\n]*?)_(?![\\w_])|\\[([^\\]\\n]+)]\\((https?://[^\\s)]+)[^)]*\\)|(https?://[^\\s<>()\\[\\]\"']+[^\\s<>()\\[\\]\"'.,;:!?،؛])")

internal fun inline(text: String, code: Color, accent: Color): AnnotatedString = buildAnnotatedString {
    fun put(s: String, depth: Int) {
        var at = 0
        for (m in INLINE.findAll(s)) {
            append(s.substring(at, m.range.first))
            at = m.range.last + 1
            val g = m.groupValues
            fun styled(style: SpanStyle, inner: String) = withStyle(style) { if (depth < 4) put(inner, depth + 1) else append(inner) }
            val link = TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
            when {
                // Isolated, so a path or a name keeps its order inside Kurdish.
                g[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append("\u2068" + g[1] + "\u2069") }
                g[2].isNotEmpty() -> styled(SpanStyle(fontWeight = FontWeight.Bold), g[2])
                g[3].isNotEmpty() -> styled(SpanStyle(fontWeight = FontWeight.Bold), g[3])
                g[4].isNotEmpty() -> styled(SpanStyle(textDecoration = TextDecoration.LineThrough), g[4])
                g[5].isNotEmpty() -> styled(SpanStyle(fontStyle = FontStyle.Italic), g[5])
                g[6].isNotEmpty() -> styled(SpanStyle(fontStyle = FontStyle.Italic), g[6])
                g[7].isNotEmpty() -> withLink(LinkAnnotation.Url(g[8], link)) { append(g[7]) }
                else -> withLink(LinkAnnotation.Url(g[9], link)) { append(g[9]) }
            }
        }
        append(s.substring(at))
    }
    put(text, 0)
}

/** The direction of the first letter that has one. */
internal fun rtl(text: String, other: Boolean): Boolean = text.firstNotNullOfOrNull {
    when (it.directionality) {
        CharDirectionality.RIGHT_TO_LEFT, CharDirectionality.RIGHT_TO_LEFT_ARABIC -> true
        CharDirectionality.LEFT_TO_RIGHT -> false
        else -> null
    }
} ?: other

@Composable
internal fun Markdown(text: String, modifier: Modifier = Modifier) {
    val parts = remember(text) { markdown(text) }
    val code = palette.tint
    val accent = palette.accent
    @Composable fun Words(s: String, style: TextStyle, modifier: Modifier = Modifier) = Text(remember(s, code) { inline(s, code, accent) }, modifier, style = style.said)
    val body = MaterialTheme.typography.bodyLarge
    Column(modifier, Arrangement.spacedBy(10.dp)) {
        for (p in parts) {
            val words = when (p) { is Md.Words -> p.text; is Md.Head -> p.text; is Md.Item -> p.text; is Md.Quote -> p.text; is Md.Table -> p.rows.first().joinToString(" "); else -> "" }
            val side = if (rtl(words, lang.rtl)) LayoutDirection.Rtl else LayoutDirection.Ltr
            if (p is Md.Code) CodeBox(p) else CompositionLocalProvider(LocalLayoutDirection provides side) {
                when (p) {
                    is Md.Words -> SelectionContainer { Words(p.text, body, Modifier.fillMaxWidth()) }
                    is Md.Head -> Words(p.text, if (p.level == 1) MaterialTheme.typography.headlineMedium else if (p.level == 2) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium, Modifier.fillMaxWidth().padding(top = 6.dp).semantics { heading() })
                    is Md.Item -> Row(Modifier.padding(start = (p.depth * 18).dp), Arrangement.spacedBy(8.dp)) {
                        Text(p.mark, Modifier.widthIn(min = 16.dp), color = if (p.mark == "•") palette.accent else palette.muted, style = body)
                        SelectionContainer(Modifier.weight(1f)) { Words(p.text, body, Modifier.fillMaxWidth()) }
                    }
                    is Md.Quote -> Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.width(3.dp).fillMaxHeight().background(palette.accent, RoundedCornerShape(2.dp)))
                        Words(p.text, body.copy(color = palette.muted), Modifier.weight(1f))
                    }
                    is Md.Table -> Table(p.rows) { s, style -> Words(s, style) }
                    Md.Rule -> HorizontalDivider(Modifier.padding(vertical = 4.dp), color = palette.line)
                    is Md.Code -> Unit
                }
            }
        }
    }
}

@Composable
private fun Table(rows: List<List<String>>, cell: @Composable (String, TextStyle) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.clip(shape).border(1.dp, palette.line, shape).horizontalScroll(rememberScrollState())) {
        Row {
            for (c in rows.first().indices) Column(Modifier.width(IntrinsicSize.Max)) {
                rows.forEachIndexed { r, row ->
                    Box(Modifier.fillMaxWidth().background(if (r == 0) palette.soft else Color.Transparent).widthIn(min = 64.dp, max = 260.dp).height(if (rows.any { it[c].length > 34 }) 68.dp else 42.dp).padding(horizontal = 12.dp), Alignment.CenterStart) {
                        cell(row[c], if (r == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                    }
                    if (r < rows.lastIndex) HorizontalDivider(color = palette.line)
                }
            }
        }
    }
}

@Composable
internal fun CodeBox(code: Md.Code) {
    val copy = rememberCopy()
    val bench = LocalBench.current
    val language = remember(code.lang) { Language.of(code.lang) }
    var running by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val shape = RoundedCornerShape(14.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(palette.code).border(1.dp, palette.line, shape)) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(code.lang.ifBlank { "text" }, Modifier.weight(1f), palette.muted, style = MaterialTheme.typography.labelSmall)
                if (bench != null && language != null) TextButton({ running = true }, contentPadding = PaddingValues(horizontal = 10.dp)) { Icon(Icons.run, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(t("کارپێکردن", "Run"), style = MaterialTheme.typography.labelMedium) }
                Plain(Icons.copy, t("لەبەرگرتنەوەی کۆد", "Copy code"), color = palette.muted, size = 40.dp) { copy(code.text) }
            }
            SelectionContainer(Modifier.horizontalScroll(rememberScrollState())) {
                Text(code.text, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), palette.codeInk, style = Mono, softWrap = false)
            }
        }
    }
    if (running && bench != null && language != null) if (language == Language.PAGE) FileView("index.html", code.text) { running = false } else RunSheet(bench, language, code.text) { running = false }
}
