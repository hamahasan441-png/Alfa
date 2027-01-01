package org.alfa.mobile

import android.content.res.Configuration
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val STEP = 80
private enum class Sheet(val title: String) { MODE("مۆدی کارکردن"), LEVEL("ئاستی بیرکردنەوە"), ROUTE("ڕەنتایم"), MENU("بەشەکانی ئەلفا") }

@Composable
internal fun ChatScreen(
    chat: Chat, change: ((Chat) -> Chat) -> Unit, choices: Choices, onChoices: (Choices) -> Unit, go: (Screen) -> Unit
) {
    var text by rememberSaveable { mutableStateOf("") }
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    val resolver = LocalContext.current.contentResolver
    // "Remove animations" in the phone's settings: the answer appears at once.
    val still = remember { android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val update by rememberUpdatedState(change)
    LaunchedEffect(chat.active) {
        while (chat.active) {
            delay(STEP.toLong())
            update { it.tick(if (still && it.busy) 60_000 else STEP) }
        }
    }
    // A phone on its side: leave the height to the conversation.
    val low = LocalConfiguration.current.screenHeightDp < 480
    fun ask(what: String, mode: Mode = choices.mode) = change { it.send(what, mode, choices.level, choices.route) }

    Column(Modifier.fillMaxSize()) {
        Header(chat.memory(), low) { sheet = Sheet.MENU }
        if (chat.turns.isEmpty()) Welcome(Modifier.weight(1f)) { ask(it.ask) }
        else Turns(chat, Modifier.weight(1f)) { turn -> ask(turn.ask, Mode.AGENT) }
        Composer(
            text, { text = it.take(ASK_LIMIT) }, chat.busy, low, chat.turns.isNotEmpty() && !low, choices,
            onSend = { if (chat.busy) change { it.stop() } else if (text.isNotBlank()) { ask(text); text = "" } },
            onIdea = { ask(it.ask) }, open = { sheet = it }
        )
    }
    sheet?.let { open ->
        val close = { sheet = null }
        Options(open.title, close) {
            when (open) {
                Sheet.MODE -> Mode.entries.forEach { Option(it.title, it.say, it == choices.mode) { onChoices(choices.copy(mode = it)); close() } }
                Sheet.LEVEL -> Level.entries.forEach { Option(it.title, it.say, it == choices.level) { onChoices(choices.copy(level = it)); close() } }
                Sheet.ROUTE -> (listOf(null) + Runtime.entries).forEach {
                    Option(it?.title ?: "خۆکار", it?.say ?: "تەنها ئەوەی پێویستە باردەکرێت، دوای کارەکە دەردەچێت", it == choices.route) { onChoices(choices.copy(route = it)); close() }
                }
                Sheet.MENU -> {
                    Option("چاتی نوێ", "ئەم گفتوگۆیە پاک دەکاتەوە") { change { Chat() }; close() }
                    Option("فایل و ڕەشنووس", "پڕۆژە، هاوردە، هەناردە و ZIP") { close(); go(Screen.FILES) }
                    Option("سێتینگ", "مۆدێل، پرۆڤایدەر، مۆبایل و ئەجێنت") { close(); go(Screen.SETTINGS) }
                }
            }
        }
    }
}

@Composable
private fun Header(memory: Memory, low: Boolean, onMenu: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(palette.teal).statusBarsPadding().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ئەلفا", Modifier.weight(1f).semantics { heading() }, color = Color.White, style = MaterialTheme.typography.headlineLarge)
            RoundButton(Icons.menu, "بەشەکانی ئەلفا", onClick = onMenu)
        }
        if (!low) Row(Modifier.padding(top = 6.dp, end = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(memory.text, Modifier.weight(0.9f), color = Color.White, style = MaterialTheme.typography.labelMedium)
            val empty = palette.deep
            val sun = palette.sun
            // Memory as the real app will show it: the system's share first, then the runtime.
            Canvas(Modifier.weight(1f).height(10.dp)) {
                val gap = 2.dp.toPx()
                val w = (size.width - 31 * gap) / 32
                repeat(32) { i ->
                    val color = if (i < SYSTEM_CELLS) Color(0xFF5FA598) else if (i < SYSTEM_CELLS + memory.cells) sun else empty
                    drawRoundRect(color, Offset(size.width - (i + 1) * w - i * gap, 0f), Size(w, size.height), CornerRadius(2.dp.toPx()))
                }
            }
        }
    }
}

@Composable
private fun Welcome(modifier: Modifier, onIdea: (Idea) -> Unit) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).wrapContentWidth().widthIn(max = WIDE).padding(16.dp),
        Arrangement.spacedBy(10.dp)
    ) {
        Text("ئەمڕۆ چی دروست بکەین؟", Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        Text("یەکێک لەم نموونانە تاقی بکەرەوە، یان خۆت بنووسە.", Modifier.padding(bottom = 8.dp), color = palette.muted)
        IDEAS.forEachIndexed { i, idea ->
            val first = i == 0
            Surface(
                onClick = { onIdea(idea) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                color = if (first) palette.teal else palette.tint, contentColor = if (first) Color.White else palette.ink
            ) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text(idea.title, style = MaterialTheme.typography.titleMedium, fontWeight = Heavy)
                    Text(idea.ask, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun Turns(chat: Chat, modifier: Modifier, onRun: (Turn) -> Unit) {
    val list = rememberLazyListState()
    val last = chat.turns.lastIndex
    LaunchedEffect(last) { list.animateScrollToItem(last) }
    // While a reply grows, keep its end in view, unless you are scrolling back.
    LaunchedEffect(chat.busy) {
        while (chat.busy) {
            delay(160)
            if (!list.isScrollInProgress && list.layoutInfo.visibleItemsInfo.any { it.index >= last }) list.scrollToItem(last, Int.MAX_VALUE)
        }
        if (list.layoutInfo.visibleItemsInfo.any { it.index >= last }) list.animateScrollToItem(last, Int.MAX_VALUE)
    }
    LazyColumn(modifier.fillMaxWidth(), list, PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        itemsIndexed(chat.turns) { i, turn ->
            Reply(chat, i, turn, if (i == last && turn.plan && turn.end == End.DONE) ({ onRun(turn) }) else null)
        }
    }
}

@Composable
private fun Reply(chat: Chat, index: Int, turn: Turn, onRun: (() -> Unit)?) {
    val p = chat.progress(index)
    Column(Modifier.widthIn(max = WIDE).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Surface(
            Modifier.fillMaxWidth(0.86f).wrapContentWidth(Alignment.Start), color = palette.mint,
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        ) { SelectionContainer { Text(turn.ask, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = LocalTextStyle.current.said) } }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(turn.mode.title, palette.ink, palette.ground)
            val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            when (turn.end) {
                End.STOPPED -> Chip(chat.status(index), palette.error, palette.onError, live)
                End.DONE -> Chip(chat.status(index), palette.mint, palette.ink, live)
                null -> Chip(chat.status(index), palette.sun, palette.onSun, live)
            }
            Chip("نموونە", Color.Transparent, palette.muted, Modifier.border(1.5.dp, palette.edge, RoundedCornerShape(10.dp)))
        }
        if (turn.mode == Mode.META) Roles(p)
        if (turn.sample != null && p > 0f) when (turn.kind) {
            Kind.IMAGE -> Evening(p)
            Kind.CODE -> if (p > 0.2f) Code(((p - 0.2f) / 0.5f).coerceIn(0f, 1f))
            Kind.VOICE -> Waves(p, if (turn.end == null) chat.elapsed else 0)
            Kind.TALK -> Unit
        }
        val written = chat.written(index)
        if (written.isNotEmpty()) SelectionContainer { Text(written, style = LocalTextStyle.current.said) }
        if (onRun != null) Button(onRun, Modifier.heightIn(min = 50.dp), shape = RoundedCornerShape(16.dp)) { Text("پلانەکە جێبەجێ بکە") }
    }
}

@Composable
private fun Chip(text: String, color: Color, ink: Color, modifier: Modifier = Modifier) {
    Text(text, modifier.background(color, RoundedCornerShape(10.dp)).padding(horizontal = 11.dp, vertical = 3.dp), ink, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Roles(p: Float) {
    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
        listOf("پلاندانەر", "جێبەجێکار", "پشکنەر").forEachIndexed { i, name ->
            val part = (p * 3 - i).coerceIn(0f, 1f)
            Column(Modifier.weight(1f).fillMaxHeight().background(palette.sheet, RoundedCornerShape(14.dp)).padding(10.dp), Arrangement.spacedBy(6.dp, Alignment.Bottom), Alignment.CenterHorizontally) {
                Text(name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                Bar(part, if (part == 1f) palette.accent else Color(0xFFE0A100), palette.tint)
            }
        }
    }
}

@Composable
internal fun Bar(part: Float, color: Color, track: Color, height: Dp = 6.dp) {
    Box(Modifier.fillMaxWidth().height(height).background(track, RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(color, RoundedCornerShape(50)))
    }
}

private val CODE = listOf(
    "function add(a, b) {" to 0xFFFFC94A, "-  return a - b" to 0xFFFF9B90, "+  return a + b" to 0xFF8FE0CF, "}" to 0xFFFFC94A, "// 1 test passed" to 0xFFA9BDB7
)

@Composable
private fun Code(part: Float) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier.fillMaxWidth().background(palette.night, RoundedCornerShape(18.dp)).horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp).heightIn(min = 125.dp)
        ) { CODE.take((part * CODE.size + 0.99f).toInt()).forEach { (line, color) -> Text(line, style = Mono, color = Color(color), softWrap = false) } }
    }
}

@Composable
private fun Waves(p: Float, millis: Int) {
    val sun = palette.sun
    Canvas(Modifier.fillMaxWidth().height(84.dp).background(Color(0xFF7A2136), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp)) {
        val gap = 3.dp.toPx()
        val w = (size.width - 39 * gap) / 40
        repeat(40) { i ->
            val h = (10 + 50 * abs(sin(i * 0.7f + millis / 240f) * cos(i * 0.23f))).dp.toPx()
            drawRoundRect(if (i / 40f < p) sun else Color(0xFFC9788A), Offset(size.width - (i + 1) * w - i * gap, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

private fun path(d: String) = PathParser().parsePathString(d).toPath()
private val FAR = path("M0 138L46 96L84 124L136 74L190 128L232 104L286 138L330 108L358 128V210H0z")
private val SNOW = path("M136 74l-20 20 15-5 9 8 12-7z")
private val NEAR = path("M0 164L60 128L120 160L176 134L240 166L300 138L358 162V210H0z")
private val FIELD = path("M0 184q90-14 180 0t178-4v30H0z")
private val LIGHT = path("M20 190h70M130 196h110M262 190h60")
private val TREES = path("M0 210v-26l10-22 10 24 9-30 11 32 8-16 9 22v16zM300 210v-20l10-30 11 28 10-38 11 36 8-18 8 22v20z")

/** The sample picture is drawn here, not made by a model. It sharpens the way a diffusion image does. */
@Composable
private fun Evening(p: Float) {
    val soft = 26 * (1 - (p / 0.8f).coerceIn(0f, 1f)).pow(1.4f)
    Box(Modifier.fillMaxWidth().aspectRatio(358f / 210).clip(RoundedCornerShape(20.dp)).background(Color(0xFF3A1F3D))) {
        Canvas(Modifier.fillMaxSize().blur(soft.dp).semantics { contentDescription = "ئێوارەی چیاکان"; role = Role.Image }) {
            scale(size.width / 358f, size.height / 210f, Offset.Zero) {
                drawRect(Brush.verticalGradient(0f to Color(0xFF1B2A66), 0.55f to Color(0xFF8C4A86), 1f to Color(0xFFFF9A62), endY = 210f), size = Size(358f, 210f))
                drawCircle(Color(0xFFFFF0C4), 27f, Offset(244f, 82f))
                drawPath(FAR, Color(0xFF8B4467))
                drawPath(SNOW, Color(0xFFFFE3D2))
                drawPath(NEAR, Color(0xFF4C2450))
                drawPath(FIELD, Color(0xFFF2A65A))
                drawPath(LIGHT, Color(0xFFFFE0A1), style = Stroke(3f, cap = StrokeCap.Round))
                drawPath(TREES, Color(0xFF1F1226))
            }
        }
    }
}

@Composable
private fun Composer(
    text: String, onText: (String) -> Unit, busy: Boolean, low: Boolean, ideas: Boolean, choices: Choices,
    onSend: () -> Unit, onIdea: (Idea) -> Unit, open: (Sheet) -> Unit
) {
    val top = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    Column(
        Modifier.fillMaxWidth().shadow(16.dp, top).background(palette.sheet, top).navigationBarsPadding().imePadding()
            .padding(top = 12.dp, bottom = 8.dp).wrapContentWidth().widthIn(max = WIDE)
    ) {
        if (ideas && !busy && text.isEmpty()) LazyRow(Modifier.padding(bottom = 10.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(IDEAS) { idea ->
                Surface({ onIdea(idea) }, shape = RoundedCornerShape(22.dp), color = palette.soft, contentColor = palette.ink) {
                    Text(idea.title, Modifier.heightIn(min = 44.dp).wrapContentHeight().padding(horizontal = 15.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Normal)
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            BasicTextField(
                text, onText, Modifier.weight(1f).semantics { contentDescription = "نامە بۆ ئەلفا" },
                textStyle = MaterialTheme.typography.bodyLarge.said.copy(color = palette.ink), maxLines = 6, cursorBrush = SolidColor(palette.accent)
            ) { field ->
                Box(Modifier.heightIn(min = 54.dp).border(2.dp, palette.edge, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 12.dp), Alignment.CenterStart) {
                    if (text.isEmpty()) Text("چیت دەوێت؟", Modifier.clearAndSetSemantics { }, color = palette.muted)
                    field()
                }
            }
            FilledIconButton(
                onSend, Modifier.size(54.dp), enabled = busy || text.isNotBlank(), shape = RoundedCornerShape(18.dp),
                colors = IconButtonDefaults.filledIconButtonColors(palette.sun, palette.onSun, palette.tint, palette.muted)
            ) { Icon(if (busy) Icons.stop else Icons.send, if (busy) "وەستاندن" else "ناردن") }
        }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(6.dp)) {
            Pick("مۆد", choices.mode.title, choices.mode == Mode.META) { open(Sheet.MODE) }
            Pick("بیرکردنەوە", choices.level.title) { open(Sheet.LEVEL) }
            Pick("ڕەنتایم", choices.route?.title ?: "خۆکار") { open(Sheet.ROUTE) }
        }
        Text("نموونەیە، هێشتا هیچ مۆدێلێک کار ناکات", Modifier.fillMaxWidth().padding(top = 6.dp, start = 16.dp, end = 16.dp), palette.muted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RowScope.Pick(label: String, value: String, strong: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick, Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(14.dp),
        color = if (strong) palette.teal else palette.tint, contentColor = if (strong) Color.White else palette.ink
    ) {
        Column(Modifier.heightIn(min = 52.dp).padding(4.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            Text(value, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Options(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetMaxWidth = WIDE,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), containerColor = palette.night, contentColor = Color.White,
        scrimColor = Color(0x8C061411), dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFF8FA8A1)) }
    ) {
        Text(title, Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp), Arrangement.spacedBy(6.dp), content = content)
    }
}

/** chosen is null for an action, true or false for one of several choices. */
@Composable
private fun Option(name: String, say: String, chosen: Boolean? = null, onClick: () -> Unit) {
    val on = chosen == true
    val click = if (chosen == null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.selectable(on, role = Role.RadioButton, onClick = onClick)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) palette.sun else palette.nightSoft).then(click)
            .heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = if (on) palette.onSun else Color.White
        Column(Modifier.weight(1f)) {
            Text(name, color = ink, fontWeight = Heavy)
            Text(say, color = ink, style = MaterialTheme.typography.bodySmall)
        }
        if (on) Icon(Icons.check, null, tint = ink)
    }
}

/** A conversation part of the way through, for the previews. */
internal fun sampleChat(idea: Int, mode: Mode, millis: Int): Chat {
    var chat = Chat().send(IDEAS[idea].ask, mode, Level.NORMAL)
    repeat(millis / STEP) { chat = chat.tick(STEP) }
    return chat
}

@Preview(name = "Start", locale = "ckb", widthDp = 390, heightDp = 844)
@Composable
private fun StartPreview() = AlfaTheme { ChatScreen(Chat(), {}, Choices(), {}) {} }

@Preview(name = "Agent, half way", locale = "ckb", widthDp = 390, heightDp = 844)
@Composable
private fun AgentPreview() = AlfaTheme { ChatScreen(sampleChat(1, Mode.META, 4000), {}, Choices(Mode.META), {}) {} }

@Preview(name = "Dark", locale = "ckb", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DarkPreview() = AlfaTheme(true) { ChatScreen(sampleChat(0, Mode.AUTO, 9000), {}, Choices(), {}) {} }

@Preview(name = "Large text", locale = "ckb", widthDp = 360, heightDp = 720, fontScale = 1.8f)
@Composable
private fun LargePreview() = AlfaTheme { ChatScreen(sampleChat(3, Mode.PLAN, 9000), {}, Choices(Mode.PLAN, Level.DEEPER), {}) {} }
