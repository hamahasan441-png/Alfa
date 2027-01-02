package org.alfa.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role as Kind

@Composable
internal fun rememberCopy(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { text -> context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Alfa", text)) } }
}

internal fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

private fun Block.Did.icon(): ImageVector = when (name) {
    "list_files" -> Icons.folder
    "read_file" -> Icons.file
    "search_chats" -> Icons.chat
    "wait" -> Icons.clock
    "search_files", "web_search" -> Icons.search
    "write_file", "edit_file" -> Icons.edit
    "delete_file" -> Icons.trash
    "see_pages" -> Icons.eye
    "make_document" -> Icons.file
    "open_zip", "make_zip" -> Icons.folder
    "edit_document" -> Icons.edit
    "remember" -> Icons.save
    "calculate" -> Icons.sum
    "now" -> Icons.clock
    "see_phone", "use_phone" -> Icons.hand
    "open_page" -> Icons.globe
    "backtest_csv", "test_strategy", "market_data", "paper_trade" -> Icons.chart
    "strategy_book", "project_map" -> Icons.list
    "run_code" -> Icons.code
    "use_skill", "find_ability" -> Icons.spark
    "add_ability" -> Icons.plus
    "look_closer" -> Icons.search
    "edit_picture", "join_pictures", "make_picture" -> Icons.image
    "open_repo", "github_checks" -> Icons.branch
    "github_issues", "github_reviews" -> Icons.chat
    else -> if (Toolbox.ALL.any { it.name == name }) Icons.run else Icons.link
}

/** What came of it stands before what it was about, which may be long and cut off. */
internal fun Block.Did.line(l: Lang) = title(l) + when (state) { State.FAILED -> l.of("، سەرنەکەوت", ", failed"); State.REFUSED -> l.of("، ڕێگەت نەدا", ", not allowed"); else -> "" } + if (about.isEmpty()) "" else " \u2068$about\u2069"
internal fun Block.Did.title(l: Lang): String {
    val run = state == State.RUNNING
    return when (name) {
        "list_files" -> if (run) l.of("فایلەکان دەبینێت", "Looking at the files") else l.of("فایلەکانی بینی", "Looked at the files")
        "project_map" -> if (run) l.of("نەخشەی پڕۆژەکە دەکێشێت", "Mapping the project") else l.of("نەخشەی پڕۆژەکەی بینی", "Looked at the map of the project")
        "search_chats" -> if (run) l.of("لە چاتەکانی پێشوودا دەگەڕێت", "Looking in earlier chats") else l.of("لە چاتەکانی پێشوودا گەڕا", "Looked in earlier chats")
        "wait" -> l.of("چاوەڕێی پەیوەندییە", "Waiting for the connection")
        "read_file" -> if (run) l.of("دەخوێنێتەوە", "Reading") else l.of("خوێندییەوە", "Read")
        "search_files" -> if (run) l.of("لە فایلەکاندا دەگەڕێت", "Searching files") else l.of("لە فایلەکاندا گەڕا", "Searched files")
        "see_pages" -> if (run) l.of("لاپەڕەکان دەبینێت", "Looking at pages") else l.of("لاپەڕەکانی بینی", "Looked at pages")
        "open_zip" -> if (run) l.of("ZIPەکە دەکاتەوە", "Unpacking the ZIP") else l.of("ZIPەکەی کردەوە", "Unpacked the ZIP")
        "make_zip" -> if (run) l.of("ZIP دروست دەکات", "Making a ZIP") else l.of("ZIPی دروست کرد", "Made a ZIP")
        "make_document" -> if (run) l.of("بەڵگەنامە دروست دەکات", "Making a document") else l.of("بەڵگەنامەی دروست کرد", "Made a document")
        "edit_document" -> if (run) l.of("بەڵگەنامەکە دەگۆڕێت", "Changing the document") else l.of("بەڵگەنامەکەی گۆڕی", "Changed the document")
        "write_file" -> if (run) l.of("دەنووسێت", "Writing") else l.of("نووسی", "Wrote")
        "edit_file" -> if (run) l.of("دەیگۆڕێت", "Editing") else l.of("گۆڕی", "Edited")
        "delete_file" -> if (run) l.of("دەیسڕێتەوە", "Deleting") else l.of("سڕییەوە", "Deleted")
        "backtest_csv" -> if (run) l.of("ستراتیژی تاقی دەکاتەوە", "Testing strategy") else l.of("تاقیکردنەوەی ستراتیژی", "Strategy simulation")
        "test_strategy" -> if (run) l.of("ستراتیژییەکە تاقی دەکاتەوە", "Testing a strategy") else l.of("ستراتیژییەکی تاقی کردەوە", "Tested a strategy")
        "market_data" -> if (run) l.of("نرخەکان دەبینێت", "Looking at prices") else l.of("نرخەکانی بینی", "Looked at prices")
        "paper_trade" -> l.of("ترەیدی بە پارەی خەیاڵی", "Trading with pretend money")
        "strategy_book" -> l.of("دەفتەری ستراتیژییەکانی بینی", "Looked in the strategy book")
        "run_code" -> if (run) l.of("بەرنامەکە کار پێ دەکات", "Running") else l.of("کاری پێ کرد", "Ran")
        "remember" -> l.of("لە بیری دەمێنێت", "Remembered")
        "calculate" -> l.of("ژمێرکاری", "Calculated")
        "now" -> l.of("کاتی بینی", "Checked the time")
        "see_phone" -> if (run) l.of("لە مۆبایلەکەدا سەیر دەکات", "Looking in the phone") else l.of("لە مۆبایلەکەدا سەیری کرد", "Looked in the phone")
        "use_phone" -> if (run) l.of("مۆبایلەکە بەکاردەهێنێت", "Using the phone") else l.of("مۆبایلەکەی بەکارهێنا", "Used the phone")
        "find_ability" -> if (run) l.of("بەدوای سکێڵ و ئامرازدا دەگەڕێت", "Looking for skills and tools") else l.of("بەدوای سکێڵ و ئامرازدا گەڕا", "Looked for skills and tools")
        "add_ability" -> if (run) l.of("زیادی دەکات", "Adding") else l.of("زیادی کرد", "Added")
        "look_closer" -> if (run) l.of("لە نزیکەوە سەیری وێنەکە دەکات", "Looking closer at the picture") else l.of("لە نزیکەوە سەیری وێنەکەی کرد", "Looked closer at the picture")
        "edit_picture" -> if (run) l.of("وێنەکە دەستکاری دەکات", "Editing the picture") else l.of("وێنەکەی دەستکاری کرد", "Edited the picture")
        "join_pictures" -> if (run) l.of("وێنەکان لێک دەدات", "Joining the pictures") else l.of("وێنەکانی لێک دا", "Joined the pictures")
        "make_picture" -> if (run) l.of("وێنە دروست دەکات", "Making a picture") else l.of("وێنەی دروست کرد", "Made a picture")
        "use_skill" -> l.of("سکێڵی کردەوە", "Opened a skill")
        "web_search" -> if (run) l.of("لە وێبدا دەگەڕێت", "Searching the web") else l.of("لە وێبدا گەڕا", "Searched the web")
        "open_page" -> if (run) l.of("پەڕەیەک دەخوێنێتەوە", "Reading a page") else l.of("پەڕەیەکی خوێندەوە", "Read a page")
        "open_repo" -> if (run) l.of("ڕیپۆکە دادەبەزێنێت", "Downloading the repository") else l.of("ڕیپۆکەی دابەزاند", "Downloaded the repository")
        "github_issues" -> if (run) l.of("ئیشووەکان دەخوێنێتەوە", "Reading the issues") else l.of("ئیشووەکانی خوێندەوە", "Read the issues")
        "github_checks" -> if (run) l.of("پشکنینەکان و لۆگەکان دەخوێنێتەوە", "Reading the checks and logs") else l.of("پشکنینەکانی خوێندەوە", "Read the checks")
        "github_reviews" -> if (run) l.of("تێبینییەکان دەخوێنێتەوە", "Reading the comments") else l.of("تێبینییەکانی خوێندەوە", "Read the comments")
        // A tool of a server the person added: the server first, then its own name for it.
        else -> "\u2068" + name.replaceFirst("_", " · ").replace('_', ' ') + "\u2069"
    }
}

/** Words as they are; everything Alfa did between them as one quiet line that opens. */
internal sealed interface Group {
    data class One(val block: Block) : Group
    data class Work(val blocks: List<Block>) : Group
}
internal fun groups(blocks: List<Block>): List<Group> {
    val out = mutableListOf<Group>()
    for (b in blocks) {
        if (b is Block.Thought && b.text.isBlank() || b is Block.Said && b.text.isBlank()) continue
        val last = out.lastOrNull()
        if (b !is Block.Thought && b !is Block.Did && (b as? Block.Shots)?.quiet != true) out += Group.One(b)
        else if (last is Group.Work) out[out.lastIndex] = Group.Work(last.blocks + b)
        else out += Group.Work(listOf(b))
    }
    return out
}

internal class Acts(
    val again: () -> Unit, val edit: (Turn) -> Unit, val run: () -> Unit, val answer: (String) -> Unit,
    val undo: suspend (Turn, Change) -> Boolean, val picture: (String) -> java.io.File, val settings: () -> Unit, val keep: (Turn, String) -> Unit,
    /** Goes on with a goal that was not reached. */
    val further: (Turn) -> Unit = {},
    /** The title of a skill by its name. */
    val skill: (String) -> String = { it },
    /** Takes a picture of the chat into the next message. */
    val use: (java.io.File) -> Unit = {},
    /** Goes on with a turn that broke off, from where it was. */
    val on: () -> Unit = {}
)

@Composable
internal fun Reply(turn: Turn, last: Boolean, free: Boolean, acts: Acts) {
    val l = lang
    Column(Modifier.widthIn(max = WIDE).fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        Asked(turn, free, acts)
        if (turn.flow.isNotEmpty() || turn.ultra) Tag(turn.flow.ifEmpty { t("ئەڵترا", "Ultra") })
        if (turn.skill.isNotEmpty()) Tag(acts.skill(turn.skill))
        if (turn.sample) Tag(t("نموونە، نەک وەڵامی مۆدێل", "Sample, not a model's answer"))
        if (turn.goal != null) GoalCard(turn)
        if (turn.plan.isNotEmpty()) Plan(turn)
        val groups = remember(turn.blocks) { groups(turn.blocks) }
        groups.forEachIndexed { i, g ->
            val now = turn.busy && i == groups.lastIndex
            when (g) {
                is Group.Work -> Work(g.blocks, now, acts)
                is Group.One -> when (val b = g.block) {
                    is Block.Said -> Markdown(b.text)
                    is Block.Now -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(when (b.role) { Role.PLANNER -> Icons.list; Role.WORKER -> Icons.run; Role.CHECKER -> Icons.eye }, null, Modifier.size(18.dp), tint = palette.accent)
                        Text(b.role.title(l), color = palette.accent, style = MaterialTheme.typography.titleSmall)
                        HorizontalDivider(Modifier.weight(1f), color = palette.line)
                    }
                    is Block.Round -> RoundLine(b, turn.busy)
                    is Block.Team -> Team(b, turn.busy)
                    is Block.Shots -> Shots(b.files.map(acts.picture), acts)
                    is Block.Question -> Question(b, last && free && turn.end == End.ASKED, acts.answer)
                    else -> Unit
                }
            }
        }
        val pause = turn.pause
        if (pause != null) Waiting(pause.title(l))
        else if (turn.busy && groups.lastOrNull() !is Group.Work && (groups.lastOrNull() as? Group.One)?.block?.let { it is Block.Team && it.members.any { m -> m.state == null || m.state == State.RUNNING } } != true) Waiting(if (groups.isEmpty()) t("بیر دەکاتەوە", "Thinking") else "")
        if (turn.changes.isNotEmpty() && !turn.busy) Changes(turn, acts)
        Ending(turn, last && free, acts)
    }
}

@Composable
private fun Tag(text: String) = Text(
    text, Modifier.border(1.dp, palette.line, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 4.dp), palette.muted, style = MaterialTheme.typography.labelSmall
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Asked(turn: Turn, free: Boolean, acts: Acts) {
    var menu by remember { mutableStateOf(false) }
    var all by rememberSaveable { mutableStateOf(false) }
    val copy = rememberCopy()
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.End) {
        if (turn.pictures.isNotEmpty()) Sent(turn.pictures.map(acts.picture), acts)
        var look by remember { mutableStateOf<String?>(null) }
        turn.files.forEach { n -> FileChip(n, if (n in turn.papers) ({ look = n }) else null) }
        look?.let { n -> PaperView(n, turn.papers.getValue(n), null) { look = null } }
        if (turn.ask.isNotEmpty()) Box {
            Surface(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(0.86f).wrapContentWidth(Alignment.End).clip(RoundedCornerShape(20.dp))
                    .combinedClickable(onClickLabel = null, onLongClickLabel = t("هەڵبژاردەکان", "Options"), onLongClick = { menu = true }) { if (turn.ask.length > LONG) all = !all },
                RoundedCornerShape(20.dp), palette.soft, palette.ink
            ) {
                Text(turn.ask, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge.said, maxLines = if (all) Int.MAX_VALUE else 12, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text(t("لەبەرگرتنەوە", "Copy")) }, { menu = false; copy(turn.ask) }, leadingIcon = { Icon(Icons.copy, null) })
                DropdownMenuItem({ Text(t("دەستکاری لە چاتێکی نوێدا", "Edit in a new chat")) }, { menu = false; acts.edit(turn) }, enabled = free, leadingIcon = { Icon(Icons.edit, null) })
            }
        }
    }
}
private const val LONG = 500

@Composable
internal fun FileChip(name: String, onOpen: (() -> Unit)? = null, onRemove: (() -> Unit)? = null) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).then(if (onOpen == null) Modifier else Modifier.clickable(onClickLabel = t("کردنەوە", "Open"), role = Kind.Button, onClick = onOpen)).background(palette.sheet, RoundedCornerShape(12.dp)).border(1.dp, palette.line, RoundedCornerShape(12.dp)).padding(start = 10.dp, end = if (onRemove == null) 12.dp else 0.dp).heightIn(min = 40.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically
    ) {
        Icon(Icons.file, null, Modifier.size(18.dp), tint = palette.accent)
        Text(name, Modifier.widthIn(max = 200.dp), style = MaterialTheme.typography.labelMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onRemove != null) Plain(Icons.close, t("لابردن", "Remove"), color = palette.muted, size = 40.dp, onClick = onRemove)
    }
}

@Composable
private fun pulse(): Float = rememberInfiniteTransition(label = "").animateFloat(0.45f, 1f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "").value

@Composable
private fun Waiting(text: String) {
    val a = pulse()
    Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(palette.accent.copy(alpha = a), CircleShape))
        if (text.isNotEmpty()) Text(text, color = palette.muted.copy(alpha = a), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Work(blocks: List<Block>, now: Boolean, acts: Acts) {
    var open by rememberSaveable { mutableStateOf(false) }
    val l = lang
    val did = blocks.filterIsInstance<Block.Did>()
    val current = blocks.last { it !is Block.Shots }
    val bad = did.count { it.state == State.FAILED }
    val title = when {
        now && current is Block.Did && current.state == State.RUNNING -> current.title(l) + if (current.about.isEmpty()) "" else " \u2068${current.about}\u2069"
        now -> l.of("بیر دەکاتەوە", "Thinking")
        did.isEmpty() -> l.of("بیرکردنەوە", "Thought it through")
        did.size == 1 -> did[0].line(l)
        else -> l.of("${l.num(did.size)} هەنگاو", "${did.size} steps")
    }
    Column {
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = t("هەنگاوەکان", "Steps"), role = Kind.Button) { open = !open }.heightIn(min = 44.dp).padding(vertical = 6.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically
        ) {
            if (now) CircularProgressIndicator(Modifier.size(16.dp), palette.accent, 2.dp)
            else Icon(if (did.size == 1) did[0].icon() else if (did.isEmpty()) Icons.think else Icons.check, null, Modifier.size(18.dp), tint = palette.muted)
            Text(title, Modifier.weight(1f, fill = false).then(if (now) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier), palette.muted, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (bad > 0 && !now) Text(l.of("${l.num(bad)} سەرنەکەوت", "$bad failed"), color = palette.error, style = MaterialTheme.typography.labelSmall)
            Icon(Icons.down, null, Modifier.size(16.dp).rotate(if (open) 180f else 0f), tint = palette.muted)
        }
        AnimatedVisibility(open) {
            Row(Modifier.height(IntrinsicSize.Min).padding(start = 8.dp, top = 4.dp)) {
                Box(Modifier.width(1.5.dp).fillMaxHeight().background(palette.line))
                Column(Modifier.padding(start = 16.dp), Arrangement.spacedBy(10.dp)) { blocks.forEach { if (it is Block.Thought) Text(it.text.trim(), color = palette.muted, style = MaterialTheme.typography.bodySmall.said) else if (it is Block.Did) Did(it) else if (it is Block.Shots) Shots(it.files.map(acts.picture), acts, quiet = true) } }
            }
        }
    }
}

@Composable
private fun Did(b: Block.Did) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(b.out.isNotEmpty(), role = Kind.Button) { open = !open }.heightIn(min = 32.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(b.icon(), null, Modifier.size(16.dp), tint = if (b.state == State.FAILED || b.state == State.REFUSED) palette.error else palette.accent)
            Text(
                b.line(lang),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
        if (open) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            SelectionContainer { Text(b.out, Modifier.padding(top = 4.dp).fillMaxWidth().background(palette.code, RoundedCornerShape(10.dp)).padding(10.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState()), palette.codeInk, style = Mono.copy(fontSize = MaterialTheme.typography.labelSmall.fontSize).said) }
        }
    }
}

/** Helpers at work side by side; each opens to what it was asked and what it reported. */
@Composable
private fun Team(team: Block.Team, busy: Boolean) {
    val l = lang
    val done = team.members.count { it.state == State.DONE }
    Card {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Icons.team, null, Modifier.size(20.dp), tint = palette.accent)
            Text(team.title.ifBlank { l.of("یاریدەدەران", "Helpers") }, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.said)
            val used = team.members.sumOf { it.used }
            Small(l.of("${l.num(done)} لە ${l.num(team.members.size)}", "$done of ${team.members.size}") + if (used > 0) " · ${l.short(used)}" + l.of(" تۆکن", " tokens") else "")
        }
        team.members.forEach { m ->
            var open by rememberSaveable(team.id, m.job.name) { mutableStateOf(false) }
            val wrong = m.state == State.FAILED || m.good == false
            val say = when {
                m.state == null -> if (busy) l.of("چاوەڕێی نۆرەیە", "Waiting its turn") else l.of("دەستی پێ نەکرد", "Did not start")
                m.state == State.RUNNING && busy -> m.now?.let { it.title(l) + if (it.about.isEmpty()) "" else " \u2068${it.about}\u2069" } ?: l.of("بیر دەکاتەوە", "Thinking")
                m.state != State.DONE -> l.of("تەواو نەبوو", "Did not finish")
                m.good != null && m.job.sort == Sort.WRITE -> if (m.good) l.of("لە تاقیکردنەوەکە دەرچوو", "Passed the test") else l.of("لە تاقیکردنەوەکە دەرنەچوو", "Failed the test")
                m.good == false -> l.of("هەڵەی دۆزییەوە", "Found something wrong")
                m.good == true -> l.of("پشتڕاستی کردەوە", "Confirmed it")
                else -> if (m.steps == 0) l.of("تەواو", "Done") else l.of("تەواو، ${l.num(m.steps)} هەنگاو", "Done, ${m.steps} steps")
            }
            Row(Modifier.fillMaxWidth().clickable(role = Kind.Button) { open = !open }.heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 5.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(20.dp), Alignment.Center) {
                    if (m.state == State.RUNNING && busy) CircularProgressIndicator(Modifier.size(16.dp), palette.accent, 2.dp)
                    else if (m.state == null) Box(Modifier.size(9.dp).border(1.5.dp, palette.muted, CircleShape))
                    else Icon(if (wrong) Icons.warn else Icons.check, null, Modifier.size(18.dp), tint = if (wrong) palette.error else palette.accent)
                }
                Column(Modifier.weight(1f)) {
                    Text(m.job.name, style = MaterialTheme.typography.bodyMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Small(if (team.id == Agent.VOICES) say else m.job.sort.title(l) + (if (m.model.isEmpty()) "" else " · \u2068${m.model.substringAfterLast('/')}\u2069") + " · " + say, color = if (wrong) palette.error else palette.muted)
                }
                Icon(Icons.down, null, Modifier.size(16.dp).rotate(if (open) 180f else 0f), tint = palette.muted)
            }
            if (open) Column(Modifier.padding(start = 48.dp, end = 16.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                if (m.job.role.isNotBlank()) Small(m.job.role)
                if (m.out.isNotBlank()) Markdown(m.out) else if (m.state != State.DONE) SelectionContainer { Text(m.job.ask, color = palette.muted, style = MaterialTheme.typography.bodySmall.said) }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun Plan(turn: Turn) {
    val l = lang
    val done = turn.plan.count { it.state == State.DONE }
    var open by rememberSaveable { mutableStateOf(true) }
    Card {
        Row(Modifier.fillMaxWidth().clickable(role = Kind.Button) { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(Icons.list, null, Modifier.size(20.dp), tint = palette.accent)
            Text(l.of("پلان", "Plan"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(l.of("${l.num(done)} لە ${l.num(turn.plan.size)}", "$done of ${turn.plan.size}"), color = palette.muted, style = MaterialTheme.typography.labelMedium)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), Arrangement.spacedBy(9.dp)) {
                turn.plan.forEach { s ->
                    val now = s.state == State.RUNNING && turn.busy
                    Row(Modifier.semantics(mergeDescendants = true) { stateDescription = when (s.state) { State.DONE -> l.of("تەواو", "done"); State.RUNNING -> l.of("ئێستا", "now"); else -> l.of("چاوەڕێ", "waiting") } }, Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.padding(top = 3.dp).size(18.dp).then(if (s.state == State.DONE) Modifier.background(palette.accent, CircleShape) else Modifier.border(1.5.dp, if (now) palette.accent else palette.line, CircleShape)), Alignment.Center) {
                            if (s.state == State.DONE) Icon(Icons.check, null, Modifier.size(12.dp), tint = palette.onAccent) else if (now) Box(Modifier.size(8.dp).background(palette.accent, CircleShape))
                        }
                        Text(s.text, Modifier.weight(1f), if (s.state == State.DONE) palette.muted else palette.ink, style = MaterialTheme.typography.bodyMedium.said)
                    }
                }
            }
        }
    }
}

@Composable
private fun Question(q: Block.Question, active: Boolean, answer: (String) -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
            Text(q.text, style = MaterialTheme.typography.titleMedium.said)
            q.choices.forEach { c ->
                OutlinedButton({ answer(c) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), active, RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(c, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.said) }
            }
            if (active) Small(t("یان خۆت لە خوارەوە بینووسە.", "Or write your own answer below."))
        }
    }
}

/** Lines that only one of two texts has, in order: enough to see what changed. */
internal fun difference(before: String, after: String): List<Pair<Char, String>> {
    // Of a file that is not text only its kind and size can be said.
    fun lines(s: String) = if (s.isEmpty()) emptyList() else if (s.isMark) listOf("${s.paper!!.ending.uppercase()}, ${size(s.weight)}, ${s.substring(1, 9)}") else s.split('\n')
    val a = lines(before)
    val b = lines(after)
    var top = 0
    while (top < a.size && top < b.size && a[top] == b[top]) top++
    var tail = 0
    while (tail < a.size - top && tail < b.size - top && a[a.size - 1 - tail] == b[b.size - 1 - tail]) tail++
    val x = a.subList(top, a.size - tail)
    val y = b.subList(top, b.size - tail)
    val out = a.subList(0, top).mapTo(mutableListOf()) { ' ' to it }
    if (x.size.toLong() * y.size > 4_000_000) { x.forEach { out += '-' to it }; y.forEach { out += '+' to it } } else {
        val best = Array(x.size + 1) { IntArray(y.size + 1) }
        for (i in x.indices.reversed()) for (j in y.indices.reversed()) best[i][j] = if (x[i] == y[j]) best[i + 1][j + 1] + 1 else maxOf(best[i + 1][j], best[i][j + 1])
        var i = 0
        var j = 0
        while (i < x.size || j < y.size) when {
            i < x.size && j < y.size && x[i] == y[j] -> { out += ' ' to x[i]; i++; j++ }
            j == y.size || i < x.size && best[i + 1][j] >= best[i][j + 1] -> out += '-' to x[i++]
            else -> out += '+' to y[j++]
        }
    }
    b.subList(b.size - tail, b.size).forEach { out += ' ' to it }
    return out
}

@Composable
private fun Changes(turn: Turn, acts: Acts) {
    val l = lang
    val scope = rememberCoroutineScope()
    var look by remember { mutableStateOf<Change?>(null) }
    var late by remember { mutableStateOf<String?>(null) }
    Card {
        Text(l.of("گۆڕانکاری لە ${l.num(turn.changes.size)} فایلدا", if (turn.changes.size == 1) "1 file changed" else "${turn.changes.size} files changed"), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall)
        turn.changes.forEach { c ->
            val lines = remember(c.path, c.before, c.after) { difference(c.before.orEmpty(), c.after.orEmpty()) }
            Row(Modifier.fillMaxWidth().clickable(role = Kind.Button) { look = c }.heightIn(min = 52.dp).padding(start = 16.dp, end = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(if (c.after == null) Icons.trash else Icons.file, null, Modifier.size(18.dp), tint = palette.muted)
                Column(Modifier.weight(1f)) {
                    Text(c.path, style = MaterialTheme.typography.bodyMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (c.undone) Small(l.of("گەڕێنرایەوە", "Undone")) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Small(if (c.before == null) l.of("نوێ", "New") else if (c.after == null) l.of("سڕایەوە", "Deleted") else l.of("گۆڕدرا", "Changed"))
                        val paper = (c.after ?: c.before.orEmpty()).takeIf { it.isMark }
                        if (paper != null) { Small("\u2068${size(paper.weight)}\u2069"); return@Row }
                        Small("\u2066+${l.num(lines.count { it.first == '+' })}\u2069", color = palette.add)
                        val gone = lines.count { it.first == '-' }
                        if (gone > 0) Small("\u2066−${l.num(gone)}\u2069", color = palette.error)
                    }
                    if (!c.undone) turn.readBack[c.path]?.let { ok ->
                        val status = when {
                            !ok -> l.of("لە کۆتایی کاردا گۆڕانکارییەکە پشتڕاست نەکرایەوە.", "Could not confirm the change at completion.")
                            c.after == null -> l.of("سڕینەوەکە پشتڕاست کرایەوە.", "Deletion confirmed at completion.")
                            c.after.isMark -> l.of("بەستەری بەڵگەنامەکە پشکنرا.", "Document reference matched at completion.")
                            else -> l.of("دەقەکە دووبارە خوێندرایەوە و یەکسان بوو.", "Saved text read back and matched at completion.")
                        }
                        Small(status, color = if (ok) palette.accent else palette.error)
                    }
                }
                if (!c.undone) TextButton({ scope.launch { if (!acts.undo(turn, c)) late = c.path } }) { Text(l.of("گەڕاندنەوە", "Undo")) }
            }
        }
        late?.let { Small(l.of("«$it» دوای ئەم گۆڕانکارییە جارێکی تر گۆڕدراوە، بۆیە دەستی لێ نەدرا.", "\"$it\" has changed again since, so it was left as it is."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), palette.error) }
        turn.tried?.let { ok ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(if (ok) Icons.check else Icons.warn, null, Modifier.size(16.dp), tint = if (ok) palette.accent else palette.muted)
                Small(if (ok) l.of("دوای دوایین گۆڕان کۆدەکە کارپێکرا و بێ هەڵە تەواو بوو.", "After the last change the code was run and ended without an error.") else l.of("دوای دوایین گۆڕان هەموو کۆدەکە تاقی نەکراوەتەوە.", "Not all of the code was tried after its last change."), Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(6.dp))
    }
    look?.let { c -> FileView(c.path, c.after ?: c.before.orEmpty(), if (c.before != null && c.after != null) c.before else null) { look = null } }
}

internal fun took(l: Lang, s: Long) = if (s < 120) l.of("${l.num(s)} چرکە", "${s}s") else if (s < 7200) l.of("${l.num(s / 60)} خولەک", "${s / 60} min") else l.of("${l.num(s / 3600)} کاتژمێر و ${l.num(s / 60 % 60)} خولەک", "${s / 3600} h ${s / 60 % 60} min")

@Composable
private fun Ending(turn: Turn, last: Boolean, acts: Acts) {
    val l = lang
    val trouble = turn.trouble
    val note = when (turn.end) {
        End.STOPPED -> if (turn.cut) l.of("ئەپەکە لە ناوەڕاستی ئەم کارەدا داخرا.", "The app was closed in the middle of this.") else l.of("وەستێنرا", "Stopped")
        End.LIMIT -> if (trouble?.spent == true) trouble.title(l) else l.of("هەنگاوەکانی ئەم نۆرەیە تەواو بوون. بڵێ «بەردەوام بە» بۆ درێژەدان.", "This turn ran out of steps. Say \"continue\" to go on.")
        End.UNSURE -> if (turn.goal != null) l.of("ئەلفا وەستا پێش ئەوەی ئامانجەکە بسەلمێنرێت.", "Alfa stopped before the goal was proven.") else l.of("کارەکە بە تەواوی پشتڕاست نەکرایەوە. سەیری وەڵامەکە بکە.", "The work could not be fully confirmed. Look at the answer above.")
        else -> ""
    }
    if (trouble != null && turn.end == End.FAILED) Surface(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), palette.errorSoft, palette.ink) {
        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
            Icon(Icons.warn, null, Modifier.size(20.dp), tint = palette.error)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                Text(trouble.title(l), style = MaterialTheme.typography.bodyMedium)
                if (trouble.say.isNotBlank()) Text(trouble.say, color = palette.muted, style = MaterialTheme.typography.bodySmall.said, maxLines = 5, overflow = TextOverflow.Ellipsis)
                if (last) Row {
                    if (trouble.kind == Trouble.Kind.LOCAL || trouble.kind == Trouble.Kind.KEY || trouble.kind == Trouble.Kind.MODEL || trouble.kind == Trouble.Kind.LIMIT || trouble.kind == Trouble.Kind.GITHUB_KEY) TextButton(acts.settings) { Text(l.of("سێتینگ", "Settings")) }
                    if (!turn.sample && (turn.notes.any { it.mine } || turn.goal != null || turn.blocks.any { it is Block.Team })) TextButton(acts.on) { Text(l.of("لەوێوە بەردەوام بە", "Go on from there")) }
                    TextButton(acts.again) { Text(l.of("دووبارە هەوڵ بدەوە", "Try again")) }
                }
            }
        }
    }
    if (note.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (turn.end == End.STOPPED) Icons.stop else Icons.warn, null, Modifier.size(16.dp), tint = palette.muted)
        Small(note, Modifier.weight(1f))
        if (last && !turn.sample && turn.end == End.STOPPED) TextButton(acts.on) { Text(l.of("بەردەوام بە", "Go on")) }
    }
    if (last && turn.goal?.proofs?.isNotEmpty() == true && !turn.goal.confirmed && !turn.busy && turn.end != End.ASKED) Button({ acts.further(turn) }, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
        Icon(Icons.target, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(l.of("بەردەوام بە لەسەر ئامانجەکە", "Go on with the goal"))
    }
    if (last && turn.mode == Mode.PLAN && turn.end == End.DONE) Button(acts.run, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
        Icon(Icons.run, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(l.of("پلانەکە جێبەجێ بکە", "Carry out the plan"))
    }
    if (!turn.busy && turn.ultra && turn.end == End.DONE && turn.blocks.any { it is Block.Team }) {
        var naming by rememberSaveable { mutableStateOf(false) }
        var kept by rememberSaveable { mutableStateOf(false) }
        TextButton({ naming = true }, enabled = !kept) { Icon(if (kept) Icons.check else Icons.save, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (kept) l.of("هەڵگیرا لە کارە ئامادەکان", "Saved to workflows") else l.of("وەک کاری ئامادە هەڵیبگرە", "Save as a workflow")) }
        if (naming) Ask(l.of("ناوی کاری ئامادە", "Workflow name"), "", { naming = false }, limit = 60, say = l.of("تەنها جۆری کارەکان هەڵدەگیرێن، نەک وردەکاری ئەم داواکارییە.", "Only the kinds of work are kept, not the details of this request.")) { acts.keep(turn, it); kept = true }
    }
    if (!turn.busy && turn.blocks.any { it is Block.Said }) {
        val copy = rememberCopy()
        val context = LocalContext.current
        var copied by remember { mutableStateOf(false) }
        LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
        val words = { turn.blocks.filterIsInstance<Block.Said>().joinToString("\n\n") { it.text.trim() } }
        Row(Modifier.offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) {
            Plain(if (copied) Icons.check else Icons.copy, if (copied) l.of("لەبەر گیرایەوە", "Copied") else l.of("لەبەرگرتنەوەی وەڵام", "Copy answer"), color = palette.muted, size = 42.dp) { copy(words()); copied = true }
            Plain(Icons.share, l.of("هاوبەشکردن", "Share"), color = palette.muted, size = 42.dp) { share(context, words()) }
            if (last) Plain(Icons.again, l.of("وەڵامێکی تر", "Answer again"), color = palette.muted, size = 42.dp, onClick = acts.again)
            val facts = listOfNotNull(turn.model.ifEmpty { null }?.let { "\u2068${it.substringAfterLast('/')}\u2069" }, if (turn.millis >= 1000) took(l, turn.millis / 1000) else null,
                if (turn.used.all > 0) (if (turn.used.guessed) "~" else "") + l.short(turn.used.all) + l.of(" تۆکن", " tokens") else null, turn.used.price(l))
            Small(facts.joinToString(" · "), Modifier.padding(start = 6.dp).weight(1f))
        }
    }
}

/** A window of its own that fills the screen. Since Android 15 it is measured with the bars, so it must not be kept between them, or its end is cut off. */
@Composable
internal fun Whole(onClose: () -> Unit, content: @Composable () -> Unit) {
    val edge = android.os.Build.VERSION.SDK_INT >= 35
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = !edge)) {
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        LaunchedEffect(window) { if (edge) window?.let { w -> w.attributes = w.attributes.apply { fitInsetsTypes = 0 } } }
        content()
    }
}

/** A file in full, or what changed in it. */
@Composable
internal fun FileView(path: String, text: String, before: String? = null, onClose: () -> Unit) {
    if (text.isMark) return PaperView(path, text, before, onClose)
    val copy = rememberCopy()
    val page = path.endsWith(".html") || path.endsWith(".htm")
    val drawn = before == null && (page || path.endsWith(".md"))
    var rendered by rememberSaveable { mutableStateOf(drawn) }
    val bench = LocalBench.current
    val language = if (before == null && !page) Language.file(path) else null
    var running by remember { mutableStateOf(false) }
    Whole(onClose) {
        Surface(Modifier.fillMaxSize(), color = palette.ground, contentColor = palette.ink) {
            Column(Modifier.systemBarsPadding()) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Plain(Icons.close, t("داخستن", "Close"), onClick = onClose)
                    Text(path, Modifier.weight(1f).padding(horizontal = 6.dp), style = MaterialTheme.typography.titleMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (drawn) Plain(if (rendered) Icons.edit else Icons.eye, if (rendered) t("دەقی خاو", "Plain text") else t("بینین", "Preview")) { rendered = !rendered }
                    if (bench != null && language != null) Plain(Icons.run, t("کارپێکردن", "Run"), color = palette.accent) { running = true }
                    Plain(Icons.copy, t("لەبەرگرتنەوە", "Copy")) { copy(text) }
                }
                HorizontalDivider(color = palette.line)
                if (bench != null && path.isNotEmpty() && language != null) {
                    val on = bench.after() == path
                    Row(Modifier.fillMaxWidth().toggleable(on, role = Kind.Switch) { bench.watch(if (on) null else path) }.padding(horizontal = 18.dp, vertical = 8.dp).testTag("after"), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("دوای کاری ئەلفا خۆی کار بکات", "Run by itself after Alfa's work"), style = MaterialTheme.typography.bodyMedium)
                            Small(t("بۆ تێست و پشکنین. ئەگەر سەرنەکەوێت، ئەلفا هەڵەکە چاک دەکاتەوە.", "For tests and checks. If it fails, Alfa repairs the cause."))
                        }
                        Switch(on, null)
                    }
                    HorizontalDivider(color = palette.line)
                }
                if (rendered && page) Preview(text, Modifier.weight(1f).fillMaxWidth())
                else if (rendered) Box(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp)) { Markdown(text) }
                else CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val lines = remember(text, before) { if (before == null) text.split('\n').map { ' ' to it } else difference(before, text) }
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 10.dp)) {
                        items(lines.size) { i ->
                            val (kind, line) = lines[i]
                            val ink = when (kind) { '+' -> palette.add; '-' -> palette.error; else -> palette.codeInk }
                            Row(Modifier.fillMaxWidth().background(if (kind == ' ') Color.Transparent else ink.copy(alpha = 0.1f)).padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp)) {
                                if (before != null) Text(kind.toString(), color = ink, style = Mono)
                                Text(line.ifEmpty { " " }, Modifier.weight(1f), ink, style = Mono.said)
                            }
                        }
                    }
                }
            }
        }
        if (running && bench != null && language != null) RunSheet(bench, language, text, path) { running = false }
    }
}
