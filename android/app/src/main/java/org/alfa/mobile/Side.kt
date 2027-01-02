package org.alfa.mobile

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import androidx.compose.ui.semantics.Role as Kind

/** The name of the stretch of days a chat belongs to. */
internal fun age(at: Long, today: LocalDate, zone: ZoneId, l: Lang): String {
    val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), today)
    return when {
        days <= 0 -> l.of("ئەمڕۆ", "Today")
        days == 1L -> l.of("دوێنێ", "Yesterday")
        days <= 7 -> l.of("٧ ڕۆژی ڕابردوو", "Previous 7 days")
        days <= 30 -> l.of("٣٠ ڕۆژی ڕابردوو", "Previous 30 days")
        else -> l.of("کۆنتر", "Older")
    }
}

@Composable
internal fun SearchField(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.soft).heightIn(min = 48.dp).padding(start = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Icons.search, null, Modifier.size(18.dp), tint = palette.muted)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = palette.muted, style = MaterialTheme.typography.bodyMedium)
            BasicTextField(value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true, textStyle = MaterialTheme.typography.bodyMedium.said.copy(color = palette.ink), cursorBrush = SolidColor(palette.accent))
        }
        if (value.isNotEmpty()) Plain(Icons.close, t("پاککردنەوە", "Clear"), color = palette.muted, size = 44.dp) { onChange("") }
    }
}

@Composable
private fun Go(icon: ImageVector, name: String, strong: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(if (strong) Modifier.background(palette.mint) else Modifier).clickable(role = Kind.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (strong) palette.accent else palette.ink)
        Text(name, style = MaterialTheme.typography.titleMedium)
    }
}

/** Every chat, and the way to the rest of the app. */
@Composable
internal fun Side(desk: Desk, go: (Screen) -> Unit, close: () -> Unit, modifier: Modifier = Modifier) {
    val l = lang
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Head>?>(null) }
    LaunchedEffect(query, desk.heads) {
        if (query.isBlank()) found = null else { delay(200); found = withContext(Dispatchers.IO) { runCatching { desk.chats.search(query) }.getOrDefault(emptyList()) } }
    }
    val heads = found ?: desk.heads
    Column(modifier.fillMaxHeight().background(palette.side).systemBarsPadding().imePadding().padding(horizontal = 12.dp)) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Mark(30.dp)
            Text(t("ئەلفا", "Alfa"), style = MaterialTheme.typography.headlineSmall)
        }
        Go(Icons.new, t("چاتی نوێ", "New chat"), strong = true) { desk.new(); close() }
        Spacer(Modifier.height(4.dp))
        LazyColumn(Modifier.weight(1f)) {
            item("navigation") {
                Go(Icons.folder, t("پرۆژە و فایلەکان", "Projects and files")) { go(Screen.FILES) }
                Go(Icons.chart, t("ستۆدیۆی ترەیدینگ", "Trading Studio")) { go(Screen.TRADING) }
                Go(Icons.phone, t("زیرەکی ناوخۆیی", "On-device AI")) { go(Screen.LOCAL_AI) }
                if (desk.connected && !desk.local) Go(Icons.hand, t("مۆبایل", "Phone")) { go(Screen.PHONE) }
                Go(Icons.spark, t("سکێڵەکان", "Skills")) { go(Screen.SKILLS) }
                Go(Icons.team, t("کارە ئامادەکان", "Workflows")) { go(Screen.FLOWS) }
                Spacer(Modifier.height(8.dp))
                SearchField(query, t("گەڕان لە چاتەکان", "Search chats")) { query = it }
                Spacer(Modifier.height(6.dp))
            }
            if (heads.isEmpty() && desk.loaded) item { Small(if (query.isBlank()) t("چاتەکانت لێرە دەردەکەون.", "Your chats will appear here.") else t("هیچ چاتێک نەدۆزرایەوە.", "No chat was found."), Modifier.padding(14.dp)) }
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val groups = if (found != null) listOf("" to heads) else heads.groupBy { if (it.pinned) l.of("هەڵواسراو", "Pinned") else age(it.at, today, zone, l) }.toList()
            groups.forEach { (name, list) ->
                if (name.isNotEmpty()) item("g$name") { Text(name, Modifier.padding(start = 14.dp, top = 14.dp, bottom = 4.dp).semantics { heading() }, palette.muted, style = MaterialTheme.typography.labelMedium) }
                items(list, { it.id }) { ChatRow(desk, it, close) }
            }
        }
        HorizontalDivider(color = palette.line)
        Box(Modifier.padding(vertical = 6.dp)) { Go(Icons.gear, t("سێتینگ", "Settings")) { go(Screen.SETTINGS) } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRow(desk: Desk, head: Head, close: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val now = desk.shown.id == head.id
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).then(if (now) Modifier.background(palette.tint) else Modifier)
            .combinedClickable(onLongClickLabel = t("هەڵبژاردەکانی چات", "Chat options"), onLongClick = { menu = true }) { desk.go(head.id); close() }
            .semantics { selected = now }.heightIn(min = 46.dp).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(head.title.ifBlank { t("چاتی نوێ", "New chat") }, style = MaterialTheme.typography.bodyMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (head.project != DEFAULT_PROJECT.id) desk.names[head.project]?.let { Text(it, color = palette.muted, style = MaterialTheme.typography.labelSmall.said, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        val run = desk.runs[head.id]
        val told = when {
            run?.permits?.isNotEmpty() == true -> t("چاوەڕێی وەڵامتە", "Needs your answer")
            run != null || desk.follows[head.id]?.let { it.how == null } == true -> t("کار دەکات", "Working")
            head.id in desk.fresh -> t("وەڵامێکی نوێ", "New answer")
            else -> ""
        }
        if (told.isNotEmpty()) Box(Modifier.padding(horizontal = 4.dp).size(16.dp).semantics { contentDescription = told }, Alignment.Center) {
            if (run?.permits?.isNotEmpty() == true) Icon(Icons.warn, null, Modifier.size(16.dp), tint = palette.error)
            else if (head.id in desk.fresh && run == null) Box(Modifier.size(9.dp).background(palette.accent, CircleShape))
            else CircularProgressIndicator(Modifier.size(14.dp), palette.accent, 2.dp)
        }
        Box {
            Plain(Icons.more, t("هەڵبژاردەکانی چات", "Chat options"), color = palette.muted, size = 44.dp) { menu = true }
            ChatMenu(desk, head, menu) { menu = false }
        }
    }
}

/** What can be done with a whole chat, from the list and from the chat itself. */
@Composable
internal fun ChatMenu(desk: Desk, head: Head, open: Boolean, onClose: () -> Unit) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var naming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var zipping by rememberSaveable { mutableStateOf(false) }
    DropdownMenu(open, onClose, shape = RoundedCornerShape(16.dp)) {
        @Composable fun Item(icon: ImageVector, name: String, danger: Boolean = false, act: () -> Unit) = DropdownMenuItem(
            { Text(name, color = if (danger) palette.error else palette.ink) }, { onClose(); act() }, leadingIcon = { Icon(icon, null, Modifier.size(20.dp), tint = if (danger) palette.error else palette.ink) }
        )
        Item(Icons.edit, t("گۆڕینی ناو", "Rename")) { naming = true }
        Item(Icons.pin, if (head.pinned) t("لابردنی هەڵواسین", "Unpin") else t("هەڵواسین", "Pin")) { desk.pin(head.id, !head.pinned) }
        Item(Icons.share, t("هاوبەشکردن", "Share")) { scope.launch { withContext(Dispatchers.IO) { desk.chats.open(head.id) }?.let { share(context, it.markdown(l)) } } }
        if (head.id == desk.shown.id) Item(Icons.folder, t("فایلەکان وەک ZIP", "Files as ZIP")) { zipping = true }
        Item(Icons.trash, t("سڕینەوە", "Delete"), danger = true) { deleting = true }
    }
    if (zipping) ZipSheet(desk, desk.shown) { zipping = false }
    if (naming) Ask(t("ناوی چات", "Chat name"), head.title, { naming = false }) { desk.rename(head.id, it) }
    if (deleting) Confirm(t("ئەم چاتە بسڕێتەوە؟", "Delete this chat?"), t("گفتوگۆکە و وێنەکانی بۆ هەمیشە دەسڕێنەوە. فایلەکانی پرۆژە دەمێننەوە.", "The conversation and its pictures are deleted for good. Project files stay."), t("بسڕەوە", "Delete"), true, { deleting = false }) { desk.delete(head.id) }
}

/** One line of text, asked for in a dialog. */
@Composable
internal fun Ask(title: String, value: String, onClose: () -> Unit, lines: Int = 1, limit: Int = 80, say: String = "", empty: Boolean = false, onDone: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value) }
    AlertDialog(
        onClose, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (say.isNotEmpty()) Small(say)
                OutlinedTextField(text, { if (it.length <= limit) text = it }, Modifier.fillMaxWidth().semantics { contentDescription = title }, singleLine = lines == 1, minLines = lines, maxLines = maxOf(1, lines + 4), textStyle = MaterialTheme.typography.bodyMedium.said, shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = { TextButton({ onClose(); onDone(text) }, enabled = empty || text.isNotBlank()) { Text(t("هەڵگرتن", "Save")) } },
        dismissButton = { TextButton(onClose) { Text(t("پاشگەزبوونەوە", "Cancel")) } }
    )
}
