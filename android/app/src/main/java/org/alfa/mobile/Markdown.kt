package org.alfa.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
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
    /** closed: its end has been written, so it is whole. */
    data class Code(val lang: String, val text: String, val closed: Boolean = true) : Md
    data class Quote(val text: String) : Md
    data class Table(val rows: List<List<String>>) : Md
    data object Rule : Md
}

private val HEAD = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
private val ITEM = Regex("^(\\s*)([-*+]|\\d{1,3}[.)]|[٠-٩]{1,3}[.)])\\s+(.*)$")
private val FENCE = Regex("^\\s*(```+|~~~+)\\s*([^`]*)$")
private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
private val TABLE = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")

/** A formula on lines of its own: between $$ and $$, or \[ and \]. */
private val SUMS = listOf("$$" to "$$", "\\[" to "\\]")

/** sums: formulas are kept apart, as code whose language is math. */
internal fun markdown(text: String, sums: Boolean = false): List<Md> {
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
            out += Md.Code(fence.groupValues[2].trim().substringBefore(' '), code.joinToString("\n"), i < lines.size)
            i++
            continue
        }
        val sum = if (sums) SUMS.find { line.trimStart().startsWith(it.first) } else null
        if (sum != null) {
            val rest = line.trim().removePrefix(sum.first)
            val last = if (sum.second in rest) i else (i + 1 until minOf(lines.size, i + 60)).find { sum.second in lines[it] || lines[it].isBlank() } ?: -1
            val whole = if (last == i) rest else if (last > i) rest + "\n" + lines.subList(i + 1, last + 1).joinToString("\n") else ""
            // Only when nothing but the formula stands there.
            if (whole.trimEnd().endsWith(sum.second) && whole.indexOf(sum.second) == whole.trimEnd().length - 2 && whole.length > 2) {
                flush()
                out += Md.Code("math", whole.trimEnd().dropLast(2).trim())
                i = last + 1
                continue
            }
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

/** A formula inside a line: \( \), $$ $$, or $ $ when what stands there looks like one and not like prices. */
private val SUM = Regex("\\\\\\((.+?)\\\\\\)|\\$\\$([^$\\n]+?)\\$\\$|(?<![\\w$\\\\])\\$(?![\\s$])([^$\\n]*?[^$\\s\\\\])\\$(?![\\d$])")
internal class Piece(val from: Int, val until: Int, val tex: String)
internal fun sums(text: String): List<Piece> {
    val code = Regex("`[^`\\n]+`").findAll(text).map { it.range }.toList()
    return SUM.findAll(text).filter { m -> code.none { m.range.first in it } }.mapNotNull { m ->
        val g = m.groupValues
        val tex = (g[1].ifEmpty { g[2] }.ifEmpty { g[3] }).trim()
        if (tex.isEmpty() || g[3].isNotEmpty() && !(Regex("[\\\\^_={}<>+]").containsMatchIn(tex) || Regex("[A-Za-z]'?|[A-Za-z]\\([a-z]\\)").matches(tex))) null else Piece(m.range.first, m.range.last + 1, tex)
    }.toList()
}

/** drawn: formulas that stand in the text as pictures, by what was written. Without them every sign stays as it is. */
internal fun inline(text: String, code: Color, accent: Color, drawn: Set<String>? = null): AnnotatedString = buildAnnotatedString {
    // One sign stands for each formula meanwhile, so that no star or underscore in it is taken for Markdown.
    val held = if (drawn == null) emptyList() else sums(text).take(400)
    val bare = buildString { var at = 0; held.forEachIndexed { i, p -> append(text, at, p.from); append('\uE000' + i); at = p.until }; append(text, at, text.length) }
    fun say(s: String) = s.forEach { c ->
        val p = held.getOrNull(c - '\uE000')
        if (p == null) append(c) else if (p.tex in drawn!!) appendInlineContent(p.tex, p.tex) else append(text, p.from, p.until)
    }
    fun put(s: String, depth: Int) {
        var at = 0
        for (m in INLINE.findAll(s)) {
            say(s.substring(at, m.range.first))
            at = m.range.last + 1
            val g = m.groupValues
            fun styled(style: SpanStyle, inner: String) = withStyle(style) { if (depth < 4) put(inner, depth + 1) else say(inner) }
            val link = TextLinkStyles(SpanStyle(color = accent, textDecoration = TextDecoration.Underline))
            when {
                // Isolated, so a path or a name keeps its order inside Kurdish.
                g[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append("\u2068"); say(g[1]); append("\u2069") }
                g[2].isNotEmpty() -> styled(SpanStyle(fontWeight = FontWeight.Bold), g[2])
                g[3].isNotEmpty() -> styled(SpanStyle(fontWeight = FontWeight.Bold), g[3])
                g[4].isNotEmpty() -> styled(SpanStyle(textDecoration = TextDecoration.LineThrough), g[4])
                g[5].isNotEmpty() -> styled(SpanStyle(fontStyle = FontStyle.Italic), g[5])
                g[6].isNotEmpty() -> styled(SpanStyle(fontStyle = FontStyle.Italic), g[6])
                g[7].isNotEmpty() -> withLink(LinkAnnotation.Url(g[8], link)) { say(g[7]) }
                else -> withLink(LinkAnnotation.Url(g[9], link)) { append(g[9]) }
            }
        }
        say(s.substring(at))
    }
    put(bare, 0)
}

/** The direction of the first letter that has one. */
internal fun rtl(text: String, other: Boolean): Boolean = text.firstNotNullOfOrNull {
    when (it.directionality) {
        CharDirectionality.RIGHT_TO_LEFT, CharDirectionality.RIGHT_TO_LEFT_ARABIC -> true
        CharDirectionality.LEFT_TO_RIGHT -> false
        else -> null
    }
} ?: other

/** A formula as it stands in a line, once it is drawn. */
@Composable
private fun formula(tex: String, size: Float): InlineTextContent? {
    val space = LocalDensity.current
    val got = rememberDrawn(Sketch(Sketch.Kind.INLINE, tex, palette.dark, size * space.fontScale))
    val image = got?.second
    return if (image == null) null else with(space) { InlineTextContent(Placeholder(got.first.width.dp.toSp(), got.first.height.dp.toSp(), PlaceholderVerticalAlign.TextCenter)) { Image(image, tex, Modifier.fillMaxSize()) } }
}

@Composable
internal fun Markdown(text: String, modifier: Modifier = Modifier) {
    val pen = LocalPen.current
    val parts = remember(text, pen != null) { markdown(text, sums = pen != null) }
    val code = palette.tint
    val accent = palette.accent
    @Composable fun Words(s: String, style: TextStyle, modifier: Modifier = Modifier) {
        val formulas = remember(s, pen != null) { if (pen == null) emptyList() else sums(s).map { it.tex }.distinct().take(40) }
        if (formulas.isEmpty()) Text(remember(s, code) { inline(s, code, accent) }, modifier, style = style.said)
        else {
            val pictures = formulas.map { tex -> key(tex) { tex to formula(tex, style.fontSize.value) } }.mapNotNull { (tex, c) -> c?.let { tex to it } }.toMap()
            Text(remember(s, code, pictures.keys) { inline(s, code, accent, pictures.keys) }, modifier, style = style.said, inlineContent = pictures)
        }
    }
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
internal fun CodeBox(code: Md.Code, drawn: Boolean = false) {
    if (!drawn && code.closed && LocalPen.current != null && code.lang.lowercase() in setOf("mermaid", "math", "latex", "tex", "katex") && !code.text.contains("\\documentclass")) return DrawnBox(code)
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
