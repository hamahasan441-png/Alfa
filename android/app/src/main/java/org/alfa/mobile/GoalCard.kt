package org.alfa.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role as Kind

/** What must hold for the goal to be reached, and how each condition stood when it was last tried. */
@Composable
internal fun GoalCard(turn: Turn) {
    val g = turn.goal ?: return
    val l = lang
    var open by rememberSaveable { mutableStateOf(true) }
    val reached = g.confirmed && turn.end == End.DONE
    Card {
        Column(Modifier.fillMaxWidth().clickable(role = Kind.Button) { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (reached) Icons.check else Icons.target, null, Modifier.size(20.dp), tint = palette.accent)
                Text(if (reached) l.of("ئامانجەکە هاتە دی", "Goal reached") else l.of("ئامانج", "Goal"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (g.proofs.isNotEmpty()) Text(l.of("${l.num(g.held)} لە ${l.num(g.proofs.size)}", "${g.held} of ${g.proofs.size}"), color = palette.muted, style = MaterialTheme.typography.labelMedium)
            }
            if (g.proofs.isNotEmpty()) Row(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), Arrangement.spacedBy(3.dp)) {
                g.proofs.sortedBy { when (it.ok) { true -> 0; null -> 1; false -> 2 } }.forEach { p -> Box(Modifier.weight(1f).fillMaxHeight().background(when (p.ok) { true -> palette.accent; else -> palette.tint })) }
            }
            if (turn.busy) Small((if (g.rounds > 0) l.of("خولی ${l.num(g.rounds)}", "Round ${g.rounds}") + " · " else "") + g.stage.title(l), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        AnimatedVisibility(open && g.proofs.isNotEmpty()) {
            Column(Modifier.padding(bottom = 8.dp)) {
                g.proofs.forEachIndexed { i, p -> ProofLine(i, p) }
                if (g.revised) Small(l.of("لە ناوەڕاستدا مەرجێک هەڵە بوو و ڕاست کرایەوە.", "A condition was mistaken and was put right on the way."), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun ProofLine(at: Int, p: Proof) {
    val l = lang
    var open by rememberSaveable(at) { mutableStateOf(false) }
    val say = when {
        p.ok == true && p.language == null -> l.of("پشکنەرەکان پشتڕاستیان کردەوە", "Checkers confirmed it")
        p.ok == true -> l.of("بە تاقیکردنەوە سەلمێنرا", "Proven by running it")
        p.ok == false -> l.of("هێشتا نەهاتووەتە دی", "Does not hold yet")
        p.language == null -> l.of("پشکنەرەکان بڕیاری لێ دەدەن", "Checkers will judge it")
        else -> l.of("هێشتا تاقی نەکراوەتەوە", "Not tried yet")
    }
    Row(Modifier.fillMaxWidth().clickable(p.language != null, role = Kind.Button) { open = !open }.heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 5.dp).semantics(mergeDescendants = true) { stateDescription = say }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).then(if (p.ok == true) Modifier.background(palette.accent, CircleShape) else Modifier.border(1.5.dp, palette.line, CircleShape)), Alignment.Center) {
            if (p.ok == true) Icon(Icons.check, null, Modifier.size(13.dp), tint = palette.onAccent)
        }
        Column(Modifier.weight(1f)) { Text(p.text, style = MaterialTheme.typography.bodyMedium.said); Small(say) }
        if (p.language != null) Icon(Icons.down, null, Modifier.size(16.dp).rotate(if (open) 180f else 0f), tint = palette.muted)
    }
    if (open) Column(Modifier.padding(start = 48.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
        if (p.code.isNotBlank()) { Small(l.of("ئەم بەرنامەیە دەیسەلمێنێت", "The program that proves it") + (if (p.path.isEmpty()) "" else " · \u2068${p.path}\u2069")); Code(p.code) }
        if (p.out.isNotBlank()) { Small(l.of("دوایین ئەنجام", "Last result")); Code(p.out) }
    }
}

@Composable
private fun Code(text: String) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    SelectionContainer { Text(text, Modifier.fillMaxWidth().background(palette.code, RoundedCornerShape(10.dp)).padding(10.dp), palette.codeInk, style = Mono.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize).said, maxLines = 40, overflow = TextOverflow.Ellipsis) }
}

/** Where a round begins, and how it went. */
@Composable
internal fun RoundLine(b: Block.Round, busy: Boolean) {
    val l = lang
    Row(Modifier.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(Icons.target, null, Modifier.size(18.dp), tint = palette.accent)
        Text(l.of("خولی ${l.num(b.number)}", "Round ${b.number}"), color = palette.accent, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider(Modifier.weight(1f), color = palette.line)
        val say = when {
            b.held == null -> if (busy) "" else l.of("تەواو نەبوو", "Not finished")
            b.back -> l.of("گەڕێنرایەوە، خراپتری کرد", "Taken back, it made things worse")
            else -> l.of("${l.num(b.held)} لە ${l.num(b.all)} مەرج", "${b.held} of ${b.all} conditions")
        }
        if (say.isNotEmpty()) Small(say, color = if (b.back) palette.error else palette.muted)
    }
}

internal fun Lang.span(minutes: Int) = when {
    minutes == 0 -> of("بێ سنووری کات", "No time limit")
    minutes < 60 -> of("${num(minutes)} خولەک", "$minutes min")
    else -> of("${num(minutes / 60)} کاتژمێر", "${minutes / 60} h")
}
internal fun Lang.cap(thousands: Int) = if (thousands == 0) of("بێ سنوور", "No limit") else short(thousands * 1000L) + of(" تۆکن", " tokens")

/** How long a goal may take, and how many tokens one request may use. */
@Composable
internal fun Limits(desk: Desk, onClose: () -> Unit) = Sheet(t("سنوورەکان", "Limits"), onClose) {
    val c = desk.choices
    val l = lang
    Small(t("هەرکات یەکێکیان پڕ بوو، ئەلفا دەوەستێت، ئەوەی کراوە دەمێنێتەوە و دەتوانیت بەردەوام بیت.", "When either is reached Alfa stops, keeps what was done, and you can go on."), Modifier.padding(14.dp))
    Text(t("کاتی هەر ئامانجێک", "Time for a goal"), Modifier.padding(start = 14.dp, top = 6.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
    Picks(MINUTES, c.minutes, { l.span(it) }) { desk.choose(c.copy(minutes = it)) }
    Text(t("تۆکنی هەر داواکارییەک", "Tokens for one request"), Modifier.padding(start = 14.dp, top = 12.dp), palette.muted, style = MaterialTheme.typography.labelMedium)
    Picks(CAPS, c.cap, { l.cap(it) }) { desk.choose(c.copy(cap = it)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Picks(all: List<Int>, now: Int, name: (Int) -> String, onPick: (Int) -> Unit) = FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(2.dp)) {
    all.forEach { n -> FilterChip(n == now, { onPick(n) }, { Text(name(n)) }, shape = CircleShape, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.mint, selectedLabelColor = palette.ink), border = FilterChipDefaults.filterChipBorder(true, n == now, borderColor = palette.line)) }
}

/** Another model for one kind of helper: a checker that is not the writer's twin sees more. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HelperSheet(desk: Desk, sort: Sort, onClose: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    val now = desk.choices.helpers[sort]
    val all by produceState<List<Provider>>(emptyList()) { value = desk.keyed() }
    var p by remember { mutableStateOf<Provider?>(null) }
    var offers by remember { mutableStateOf<List<Offer>?>(null) }
    var error by remember { mutableStateOf<Trouble?>(null) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), sheetMaxWidth = WIDE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 20.dp), Arrangement.spacedBy(8.dp)) {
            Text(l.of("مۆدێلی ${sort.title(l)}", "Model for the ${sort.title(l).lowercase()}"), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
            val one = p
            if (one == null) {
                Option(t("هەمان مۆدێلی چات", "The model of the chat"), "", Icons.chat, now == null) { desk.helper(sort, null); onClose() }
                all.forEach { x -> Option(x.title(l), now?.takeIf { it.substringBefore('|') == x.id }?.let { "\u2068${it.substringAfter('|')}\u2069" }.orEmpty(), Icons.key, now?.substringBefore('|') == x.id) {
                    p = x; error = null
                    scope.launch { try { offers = desk.connect(x, null, desk.choices.server) } catch (e: Trouble) { error = e } }
                } }
                Small(t("تەنها ئەو پرۆڤایدەرانە دەردەکەون کە کلیلت بۆیان داناوە. ئەو بەشەی یاریدەدەرەکە کاری لەسەر دەکات بۆ ئەو پرۆڤایدەرە دەچێت.", "Only providers that you have given a key are shown. What such a helper works on goes to that provider."), Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            } else {
                Small(one.title(l), Modifier.padding(horizontal = 8.dp))
                val list = offers
                if (list != null) Models(list, now?.takeIf { it.substringBefore('|') == one.id }?.substringAfter('|'), Modifier.heightIn(max = 520.dp)) { desk.helper(sort, "${one.id}|$it"); onClose() }
                else if (error != null) Text(error!!.title(l), Modifier.padding(8.dp), palette.error)
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(8.dp))
            }
        }
    }
}
