package org.alfa.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role as Kind

/** The projects and what Alfa has made in them. */
@Composable
internal fun FilesScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    var space by remember { mutableStateOf<Workspace?>(null) }
    var error by remember { mutableStateOf("") }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var view by remember { mutableStateOf<Pair<Entry, String>?>(null) }
    var deleting by remember { mutableStateOf<Entry?>(null) }
    fun run(action: () -> Unit) {
        error = ""
        scope.launch {
            withContext(Dispatchers.IO) { runCatching(action) }.onFailure { error = l.of("کارەکە سەرکەوتوو نەبوو. دووبارە هەوڵ بدەوە.", "That did not work. Try again.") }
            space = withContext(Dispatchers.IO) { runCatching { desk.projects.state() }.getOrNull() }
            desk.refresh()
        }
    }
    LaunchedEffect(desk.runs.size) { space = withContext(Dispatchers.IO) { runCatching { desk.projects.state() }.getOrNull() } }
    val now = space?.active
    Column(Modifier.fillMaxSize()) {
        TopBar(t("پرۆژە و فایلەکان", "Projects and files"), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(14.dp)) {
            Card {
                Option(now?.title(l).orEmpty(), t("پرۆژەی ئێستا، بۆ گۆڕین لێی بدە", "Current project, tap to change"), Icons.folder) { choosing = true }
            }
            Button({ now?.let { desk.new(it.id) }; go(Screen.CHAT) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), now != null, MaterialTheme.shapes.large) { Icon(Icons.new, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("چاتی نوێ لەم پرۆژەیەدا", "New chat in this project")) }
            if (error.isNotEmpty()) Text(error, color = palette.error)
            val files = space?.files?.entries
            if (files?.isEmpty() == true) Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Icon(Icons.file, null, Modifier.size(32.dp), tint = palette.muted)
                Small(t("هێشتا فایلی تێدا نییە. داوا لە ئەلفا بکە شتێک دروست بکات.", "No files yet. Ask Alfa to make something."))
            } else if (files != null) Card {
                files.forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(color = palette.line)
                    Row(Modifier.fillMaxWidth().clickable(role = Kind.Button) { scope.launch { withContext(Dispatchers.IO) { runCatching { desk.projects.library(now!!).open(e) } }.onSuccess { view = e to it }.onFailure { error = l.of("فایلەکە نەخوێندرایەوە.", "The file could not be read.") } } }.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Icon(Icons.file, null, Modifier.size(20.dp), tint = palette.accent)
                        Column(Modifier.weight(1f)) {
                            Text(e.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if ('/' in e.path) Text(e.path.substringBeforeLast('/'), color = palette.muted, style = MaterialTheme.typography.labelSmall.said)
                        }
                        Plain(Icons.trash, t("سڕینەوەی ${e.path}", "Delete ${e.path}"), color = palette.muted) { deleting = e }
                    }
                }
            }
            if (desk.connected) Card {
                Option(t("ڕیپۆیەکی GitHub", "A GitHub repository"), if (desk.account == null) t("هەژمارەکەت ببەستەوە", "Connect your account") else t("لە چاتێکی نوێدا کاری تێدا بکە", "Work in it in a new chat"), Icons.branch) { if (desk.account == null) go(Screen.GITHUB) else picking = true }
                desk.repoList.take(5).forEach { r -> Option(r.name, if (r.private) t("تایبەت", "Private") else t("گشتی", "Public"), Icons.branch) { desk.enter(r); go(Screen.CHAT) } }
            }
            Card { Option(t("فایل و ڕەشنووس", "Files and draft"), t("هاوردە، هەناردە و ZIP", "Import, export and ZIP"), Icons.share) { go(Screen.NOTEBOOK) } }
        }
    }
    if (picking) RepoSheet(desk, { picking = false; go(Screen.GITHUB) }) { done -> picking = false; if (done) go(Screen.CHAT) }
    if (choosing) Sheet(t("پرۆژەکان", "Projects"), { choosing = false }) {
        space?.projects?.forEach { p -> Option(p.title(l), "", Icons.folder, p == now) { choosing = false; if (p != now) run { desk.projects.select(now!!, p) } } }
        if ((space?.projects?.size ?: 99) <= MAX_PROJECTS) Option(t("پرۆژەی نوێ", "New project"), "", Icons.plus) { choosing = false; naming = true }
    }
    if (naming) Ask(t("پرۆژەی نوێ", "New project"), "", { naming = false }, limit = 40) { name -> run { desk.projects.create(now!!, name.trim(), emptyList()) } }
    deleting?.let { e -> Confirm(t("ئەم فایلە بسڕێتەوە؟", "Delete this file?"), e.path, t("بسڕەوە", "Delete"), true, { deleting = null }) { run { desk.projects.library(now!!).remove(e) } } }
    view?.let { (e, text) -> CompositionLocalProvider(LocalBench provides remember(now) { desk.bench(Talk("", now?.id ?: DEFAULT_PROJECT.id)) }) { FileView(e.path, text) { view = null } } }
}
