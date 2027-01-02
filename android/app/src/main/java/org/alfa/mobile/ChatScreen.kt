package org.alfa.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.Role as Kind

/** The chat, with every other chat one swipe away; side by side where the screen is wide. */
@Composable
internal fun ChatScreen(desk: Desk, go: (Screen) -> Unit) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val keys = LocalSoftwareKeyboardController.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 900.dp) Row {
            Side(desk, go, {}, Modifier.width(300.dp))
            VerticalDivider(color = palette.line)
            Conversation(desk, null, go)
        } else {
            // Another screen ends this one before the menu could slide away, so it is shut first: on the way back the chat is there, not the menu.
            androidx.activity.compose.BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
            ModalNavigationDrawer(
                { ModalDrawerSheet(Modifier.widthIn(max = 330.dp).fillMaxWidth(0.86f), drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp), drawerContainerColor = palette.side, windowInsets = WindowInsets(0)) { Side(desk, { to -> scope.launch { drawer.snapTo(DrawerValue.Closed); go(to) } }, { scope.launch { drawer.close() } }) } },
                drawerState = drawer, scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)
            ) { Conversation(desk, { keys?.hide(); scope.launch { drawer.open() } }, go) }
        }
    }
}

@Composable
private fun Conversation(desk: Desk, onMenu: (() -> Unit)?, go: (Screen) -> Unit) {
    val l = lang
    val talk = desk.shown
    val keys = LocalSoftwareKeyboardController.current
    var connect by rememberSaveable { mutableStateOf(false) }
    val send = { text: String ->
        keys?.hide()
        if (desk.ready) { desk.send(text); Unit } else if (desk.connected) connect = true else { desk.send(text, sample = true); Unit }
    }
    CompositionLocalProvider(LocalBench provides remember(desk, talk.id, talk.project) { desk.bench(talk) }) { Column(Modifier.fillMaxSize().background(palette.ground)) {
        Header(desk, talk, onMenu, go)
        Box(Modifier.weight(1f).fillMaxWidth().imePadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize()) {
                if (talk.turns.isEmpty()) Welcome(desk, go, Modifier.weight(1f)) else key(talk.id) { Turns(desk, talk, go, Modifier.weight(1f)) }
                if (desk.repo(talk.project) != null) RepoBar(desk, talk, go)
                Composer(desk, go, send, Modifier.align(Alignment.CenterHorizontally))
                Text(
                    if (desk.ready || talk.turns.any { !it.sample }) t("ئەلفا هەڵە دەکات. زانیاری گرنگ بپشکنە.", "Alfa can make mistakes. Check what matters.") else t("هێشتا هیچ مۆدێلێک نەبەستراوەتەوە", "No model is connected yet"),
                    Modifier.fillMaxWidth().padding(vertical = 7.dp), palette.muted, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center
                )
            }
        }
    } }
    desk.consent?.let {
        val to = desk.goes.joinToString(l.of("، ", ", ")) { it.title(l) }
        Confirm(t("ئەم چاتە بنێردرێت؟", "Send this chat?"), t("پەیامەکانی ئەم چاتە و ئەو فایلانەی ئەلفا دەیانخوێنێتەوە بۆ $to دەنێردرێن.", "The messages of this chat, and the files Alfa reads for it, go to $to."), t("بینێرە", "Send"), onClose = { desk.agree(false) }) { desk.agree(true) }
    }
    if (connect) Sheet(t("مۆدێلێک ببەستەوە", "Connect a model"), { connect = false }) {
        Text(t("مۆدێلێکی ناوخۆیی هەڵبژێرە یان بە پرۆڤایدەرێکەوە ببەستەوە. پەیامەکەت لێرە دەمێنێتەوە.", "Import a local model or connect a provider. Your message stays here."), Modifier.padding(horizontal = 8.dp), palette.muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button({ connect = false; go(Screen.CONNECT) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) { Text(t("بەستنەوە", "Connect")) }
        TextButton({ connect = false; go(Screen.LOCAL_AI) }, Modifier.fillMaxWidth()) { Text(t("زیرەکی ناوخۆیی", "On-device AI")) }
        TextButton({ connect = false; desk.send(talk.draft, sample = true) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(t("نموونەیەک ببینە", "See a sample")) }
    }
}

internal fun Provider.title(l: Lang) = if (own) l.of("سێرڤەری خۆت", "Your own server") else name

@Composable
private fun Header(desk: Desk, talk: Talk, onMenu: (() -> Unit)?, go: (Screen) -> Unit) {
    val l = lang
    var models by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onMenu != null) Plain(Icons.menu, t("بەشەکانی ئەلفا", "Alfa's menu"), onClick = onMenu) else Spacer(Modifier.width(12.dp))
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = t("گۆڕینی مۆدێل", "Change model"), role = Kind.Button) { if (desk.ready) models = true else go(if (desk.connected) Screen.CONNECT else Screen.LOCAL_AI) }
                .heightIn(min = 48.dp).padding(horizontal = 8.dp),
            Arrangement.Center
        ) {
            Text(talk.title.ifBlank { t("ئەلفا", "Alfa") }, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Small(if (desk.ready) "\u2068${desk.modelLabel.substringAfterLast('/')}\u2069" + desk.together.size.let { if (it == 0) "" else " + ${num(it)}" } else if (desk.connected) t("مۆدێلێک ببەستەوە", "Connect a model") else t("وەشانی تاقیکاری", "Test version"), Modifier.weight(1f, fill = false), if (desk.ready) palette.muted else palette.accent)
                Icon(Icons.down, null, Modifier.padding(start = 3.dp).size(13.dp), tint = palette.muted)
            }
        }
        if (talk.turns.isNotEmpty()) {
            Box { Plain(Icons.more, t("هەڵبژاردەکان", "Options")) { menu = true }; ChatMenu(desk, talk.head, menu) { menu = false } }
            Plain(Icons.new, t("چاتی نوێ", "New chat")) { desk.new() }
        } else Plain(Icons.globe, l.of("Switch to English", "گۆڕین بۆ کوردی")) { desk.choose(desk.choices.copy(lang = if (l == Lang.KU) Lang.EN else Lang.KU)) }
    }
    if (models) ModelSheet(desk, go) { models = false }
}

private class Idea(val icon: ImageVector, val ku: String, val en: String, val askKu: String, val askEn: String)
private val IDEAS = listOf(
    Idea(Icons.image, "وێنەیەک دروست بکە یان بگۆڕە", "Make or change a picture", "وێنەیەکم بۆ دروست بکە لە: ", "Make me a picture of: "),
    Idea(Icons.eye, "وێنە و نووسین بخوێنەرەوە", "Read a picture", "ئەو وێنەیەی هاوپێچم کردووە بە وردی بخوێنەرەوە: هەموو نووسینەکانی و ئەوەی تێیدایە.", "Read the picture I attached carefully: all of its writing, and what is in it."),
    Idea(Icons.run, "پەڕەیەکی وێب دروست بکە", "Build a web page", "پەڕەیەکی وێبی جوان و تەواو لە یەک فایلی index.html دروست بکە بۆ: ", "Build a complete, good-looking web page in one index.html file for: "),
    Idea(Icons.list, "پلانێک دابنێ", "Make a plan", "پلانێکی هەنگاو بە هەنگاو دابنێ بۆ: ", "Make a step-by-step plan for: "),
    Idea(Icons.edit, "دەقێک باشتر بکە", "Improve my writing", "ئەم دەقە ڕوونتر و باشتر بنووسەوە و بڵێ چیت گۆڕی:\n\n", "Rewrite this so it is clearer, and say what you changed:\n\n"),
    Idea(Icons.globe, "وەرگێڕان", "Translate", "ئەم دەقە وەربگێڕە بۆ ئینگلیزی:\n\n", "Translate this into Kurdish (Sorani):\n\n")
)

@Composable
private fun Welcome(desk: Desk, go: (Screen) -> Unit, modifier: Modifier) {
    val l = lang
    var projects by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Spacer(Modifier.height(16.dp))
        Mark(52.dp)
        Text(t("چۆن یارمەتیت بدەم؟", "How can I help?"), Modifier.padding(top = 18.dp).semantics { heading() }, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        val repo = desk.repo(desk.open.project)
        val project = if (desk.open.project == DEFAULT_PROJECT.id) DEFAULT_PROJECT.title(l) else desk.names[desk.open.project].orEmpty()
        Row(Modifier.padding(top = 4.dp).clip(CircleShape).clickable(onClickLabel = t("گۆڕینی پرۆژە", "Change project"), role = Kind.Button) { projects = true }.heightIn(min = 44.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(if (repo != null) Icons.branch else Icons.folder, null, Modifier.size(16.dp), tint = palette.muted)
            Text(project, color = palette.muted, style = MaterialTheme.typography.labelMedium.said)
            Icon(Icons.down, null, Modifier.size(13.dp), tint = palette.muted)
        }
        Spacer(Modifier.height(16.dp))
        Column(Modifier.widthIn(max = 520.dp), Arrangement.spacedBy(10.dp)) {
            IDEAS.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) {
                    pair.forEach { i ->
                        Surface({ desk.draft(l.of(i.askKu, i.askEn)) }, Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(18.dp), color = palette.sheet, contentColor = palette.ink, border = BorderStroke(1.dp, palette.line)) {
                            Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) { Icon(i.icon, null, Modifier.size(20.dp), tint = palette.accent); Text(l.of(i.ku, i.en), style = MaterialTheme.typography.titleSmall) }
                        }
                    }
                }
            }
            if (!desk.ready && desk.loaded && desk.connected) Surface({ go(Screen.CONNECT) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = palette.mint, contentColor = palette.ink) {
                Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Icons.key, null, Modifier.size(22.dp), tint = palette.accent)
                    Column(Modifier.weight(1f)) { Text(t("مۆدێلێک ببەستەوە", "Connect a model"), style = MaterialTheme.typography.titleSmall); Small(t("Claude، GPT، Gemini یان سێرڤەری خۆت", "Claude, GPT, Gemini or your own server")) }
                    Icon(Icons.next, null, Modifier.size(18.dp), tint = palette.accent)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
    if (picking) RepoSheet(desk, { picking = false; go(Screen.GITHUB) }) { picking = false }
    if (projects) Sheet(t("پرۆژەی ئەم چاتە", "Project of this chat"), { projects = false }) {
        desk.names.forEach { (id, name) -> Option(if (id == DEFAULT_PROJECT.id) DEFAULT_PROJECT.title(l) else name, if (desk.repo(id) != null) "GitHub" else "", if (desk.repo(id) != null) Icons.branch else Icons.folder, id == desk.open.project) { projects = false; desk.place(id) } }
        if (desk.connected) Option(t("ڕیپۆیەکی GitHub", "A GitHub repository"), if (desk.account == null) t("هەژمارەکەت ببەستەوە", "Connect your account") else t("هەڵیبژێرە و کاری تێدا بکە", "Choose one and work in it"), Icons.plus) { projects = false; if (desk.account == null) go(Screen.GITHUB) else picking = true }
        Option(t("بەڕێوەبردنی پرۆژەکان", "Manage projects"), "", Icons.gear) { projects = false; go(Screen.FILES) }
    }
}

@Composable
private fun Turns(desk: Desk, talk: Talk, go: (Screen) -> Unit, modifier: Modifier) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    // Follows the answer until the person scrolls away, and again once they are back at the end.
    var follow by remember { mutableStateOf(true) }
    val end by remember { derivedStateOf { !list.canScrollForward } }
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false } }
    LaunchedEffect(end, list.isScrollInProgress) { if (end && !list.isScrollInProgress) follow = true }
    LaunchedEffect(talk.turns.size) { follow = true }
    val last = talk.turns.last()
    LaunchedEffect(last, desk.permit, follow) { if (follow) list.scrollToItem(talk.turns.size) }
    val free = !desk.busy(talk.id)
    val acts = Acts(
        again = { desk.again() }, edit = { desk.branch(it) },
        run = { desk.send(desk.lang.of("پلانەکە جێبەجێ بکە.", "Carry out the plan."), emptyList(), emptyList(), Mode.AGENT, last.sample, flow = null, skill = null) },
        answer = { desk.send(it, emptyList(), emptyList(), last.mode, last.sample, flow = null, skill = null) },
        undo = { t, c -> desk.undo(talk, t, c) }, picture = desk.chats::picture,
        settings = { go(when (last.trouble?.kind) { Trouble.Kind.LOCAL -> Screen.LOCAL_AI; Trouble.Kind.LIMIT -> Screen.SETTINGS; Trouble.Kind.GITHUB_KEY -> Screen.GITHUB; else -> Screen.CONNECT }) },
        keep = { t, name -> t.asFlow(name)?.let(desk::keep) }, further = { desk.further(it) }, on = { desk.goOn() },
        skill = { name -> desk.skills.find { it.name == name }?.title(desk.lang) ?: name },
        use = { f -> scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { f.readBytes() }.getOrNull() }?.let { if (desk.photos.size < PHOTOS) desk.photos = desk.photos + listOf(it) } } }
    )
    Box(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            items(talk.turns, { it.id }) { t -> Reply(t, t.id == last.id, free, acts) }
            item("end") { Spacer(Modifier.height(1.dp)) }
        }
        androidx.compose.animation.AnimatedVisibility(!follow && !end, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), fadeIn(), fadeOut()) {
            Surface({ scope.launch { list.animateScrollToItem(talk.turns.size); follow = true } }, Modifier.size(44.dp), shape = CircleShape, color = palette.sheet, contentColor = palette.ink, border = BorderStroke(1.dp, palette.line), shadowElevation = 4.dp) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.down, t("بڕۆ بۆ کۆتایی", "Go to the end"), Modifier.size(20.dp)) }
            }
        }
    }
}
