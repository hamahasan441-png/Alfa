package org.alfa.mobile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    var shown by rememberSaveable { mutableIntStateOf(100) }
    var told by remember { mutableStateOf("") }
    var zipping by rememberSaveable { mutableStateOf(false) }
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
    val context = LocalContext.current
    val adding = rememberLauncherForActivityResult(StartActivityForResult()) { r ->
        val uri = r.data?.data
        val project = space?.active
        if (r.resultCode == android.app.Activity.RESULT_OK && uri != null && project != null) scope.launch {
            told = ""
            error = withContext(Dispatchers.IO) { runCatching {
                val f = context.contentResolver.attach(uri, desk.projects.papers)
                val library = desk.projects.library(project)
                if (f.text.paper == Paper.ZIP) { told = library.unpack(f.name, desk.projects.papers.file(f.text), desk.projects.papers).title(l); return@runCatching }
                val name = f.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim()
                val dot = name.lastIndexOf('.').let { if (it < 1) name.length else it }
                // Nothing that is there already is written over.
                library.save(generateSequence(1) { it + 1 }.map { if (it == 1) name else name.take(dot) + " ($it)" + name.drop(dot) }.first { library.at(it) == null }, f.text)
            } }.exceptionOrNull()?.let { if (it is DocumentError || it is TooLarge) it.why(l) else l.of("فایلەکە زیاد نەکرا. ناوەکەی بپشکنە، و پرۆژەیەک تا ${l.num(MAX_FILES)} فایل هەڵدەگرێت.", "The file was not added. Check its name; a project holds up to $MAX_FILES files.") }.orEmpty()
            space = withContext(Dispatchers.IO) { runCatching { desk.projects.state() }.getOrNull() }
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
            OutlinedButton({ runCatching { adding.launch(openDocumentIntent(papers = true, pictures = true)) }.onFailure { error = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.") } }, Modifier.fillMaxWidth().heightIn(min = 52.dp), now != null, MaterialTheme.shapes.large) { Icon(Icons.plus, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("زیادکردنی فایل یان ZIP", "Add a file or ZIP")) }
            if (error.isNotEmpty()) Text(error, color = palette.error)
            if (told.isNotEmpty()) Small(told)
            val files = space?.files?.entries
            if (files?.isEmpty() == true) Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Icon(Icons.file, null, Modifier.size(32.dp), tint = palette.muted)
                Small(t("هێشتا فایلی تێدا نییە. داوا لە ئەلفا بکە شتێک دروست بکات.", "No files yet. Ask Alfa to make something."))
            } else if (files != null) Card {
                files.take(shown).forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(color = palette.line)
                    Row(Modifier.fillMaxWidth().clickable(role = Kind.Button) { scope.launch { withContext(Dispatchers.IO) { runCatching { desk.projects.library(now!!).open(e) } }.onSuccess { view = e to it }.onFailure { error = l.of("فایلەکە نەخوێندرایەوە.", "The file could not be read.") } } }.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        Icon(if (Paper.of(e.path)?.picture == true) Icons.image else Icons.file, null, Modifier.size(20.dp), tint = palette.accent)
                        Column(Modifier.weight(1f)) {
                            Text(e.path.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if ('/' in e.path) Text(e.path.substringBeforeLast('/'), color = palette.muted, style = MaterialTheme.typography.labelSmall.said)
                        }
                        Plain(Icons.trash, t("سڕینەوەی ${e.path}", "Delete ${e.path}"), color = palette.muted) { deleting = e }
                    }
                }
            }
            if (files != null && files.size > shown) TextButton({ shown += 100 }, Modifier.fillMaxWidth()) { Text(t("${num(files.size - shown)} فایلی تر", "${files.size - shown} more files")) }
            if (now != null && !files.isNullOrEmpty()) OutlinedButton({ zipping = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.large) { Icon(Icons.share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("هەموو فایلەکان وەک ZIP", "All files as ZIP")) }
            if (desk.connected) Card {
                Option(t("ڕیپۆیەکی GitHub", "A GitHub repository"), if (desk.account == null) t("هەژمارەکەت ببەستەوە", "Connect your account") else t("لە چاتێکی نوێدا کاری تێدا بکە", "Work in it in a new chat"), Icons.branch) { if (desk.account == null) go(Screen.GITHUB) else picking = true }
                desk.repoList.take(5).forEach { r -> Option(r.name, if (r.private) t("تایبەت", "Private") else t("گشتی", "Public"), Icons.branch) { desk.enter(r); go(Screen.CHAT) } }
            }
            Card { Option(t("فایل و ڕەشنووس", "Files and draft"), t("هاوردە، هەناردە و ZIP", "Import, export and ZIP"), Icons.share) { go(Screen.NOTEBOOK) } }
        }
    }
    if (zipping) ZipSheet(desk, Talk("", now?.id ?: DEFAULT_PROJECT.id)) { zipping = false }
    if (picking) RepoSheet(desk, { picking = false; go(Screen.GITHUB) }) { done -> picking = false; if (done) go(Screen.CHAT) }
    if (choosing) Sheet(t("پرۆژەکان", "Projects"), { choosing = false }) {
        space?.projects?.forEach { p -> Option(p.title(l), "", Icons.folder, p == now) { choosing = false; if (p != now) run { desk.projects.select(now!!, p) } } }
        if ((space?.projects?.size ?: 99) <= MAX_PROJECTS) Option(t("پرۆژەی نوێ", "New project"), "", Icons.plus) { choosing = false; naming = true }
    }
    if (naming) Ask(t("پرۆژەی نوێ", "New project"), "", { naming = false }, limit = 40) { name -> run { desk.projects.create(now!!, name.trim(), emptyList()) } }
    deleting?.let { e -> Confirm(t("ئەم فایلە بسڕێتەوە؟", "Delete this file?"), e.path, t("بسڕەوە", "Delete"), true, { deleting = null }) { run { desk.projects.library(now!!).remove(e) } } }
    view?.let { (e, text) -> CompositionLocalProvider(LocalBench provides remember(now) { desk.bench(Talk("", now?.id ?: DEFAULT_PROJECT.id)) }) { FileView(e.path, text) { view = null } } }
}
