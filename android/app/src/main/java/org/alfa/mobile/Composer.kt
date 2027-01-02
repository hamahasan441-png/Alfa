package org.alfa.mobile

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role as Kind

internal const val FILES_SENT = 5

@Composable
private fun Chip(icon: ImageVector, text: String, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(CircleShape).clickable(onClickLabel = label, role = Kind.Button, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = palette.accent)
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
internal fun Composer(desk: Desk, go: (Screen) -> Unit, onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val talk = desk.shown
    val c = desk.choices
    var modes by remember { mutableStateOf(false) }
    var levels by remember { mutableStateOf(false) }
    var limits by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var links by rememberSaveable { mutableStateOf(false) }
    var zipping by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun full(): Boolean = (desk.files.size >= FILES_SENT).also { if (it) error = l.of("زۆرترین ${l.num(FILES_SENT)} فایل.", "At most $FILES_SENT files.") }
    /** Read one after another, since a photo is large until it is reduced. */
    fun take(uris: List<Uri>, then: () -> Unit = {}) = scope.launch {
        error = ""
        for (uri in uris) {
            if (desk.photos.size >= PHOTOS) { error = l.of("زۆرترین ${l.num(PHOTOS)} وێنە.", "At most $PHOTOS pictures."); break }
            withContext(Dispatchers.IO) { runCatching { desk.studio.read(context, uri) } }
                .onSuccess { desk.photos = desk.photos + listOf(it) }
                .onFailure { error = l.of("وێنەکە نەخوێندرایەوە.", "The picture could not be read.") }
        }
        then()
    }

    val file = rememberLauncherForActivityResult(StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null && !full()) scope.launch {
            withContext(Dispatchers.IO) { runCatching { context.contentResolver.attach(uri, desk.projects.papers) } }
                .onSuccess { desk.files = desk.files + it; error = "" }
                .onFailure { error = it.why(l) }
        }
    }
    val photo = rememberLauncherForActivityResult(PickMultipleVisualMedia(PHOTOS)) { take(it) }
    // The system may close the app while the camera is open, so the name outlives it.
    var shot by rememberSaveable { mutableStateOf("") }
    val camera = rememberLauncherForActivityResult(TakePicture()) { ok ->
        if (shot.isNotEmpty()) { val (at, uri) = shotAt(context, shot); shot = ""; if (ok) take(listOf(uri)) { at.delete() } else at.delete() }
    }
    val notify = rememberLauncherForActivityResult(RequestPermission()) { }
    val mine = desk.busy(talk.id)
    // A few chats may work at once; one more waits until one of them is done.
    val full = !mine && desk.full
    val ultra = talk.id in desk.ultra
    val can = !mine && !full && (talk.draft.isNotBlank() || desk.files.isNotEmpty() || desk.photos.isNotEmpty() || desk.skill?.kind == COMMAND)
    fun send() {
        if (!can) return
        // Asked for once, when a long answer could first be worth a notice.
        if (CONNECTED && desk.ready && c.background && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val seen = context.getSharedPreferences("seen", Context.MODE_PRIVATE)
            if (!seen.getBoolean("notify", false)) { seen.edit().putBoolean("notify", true).apply(); notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        // A command that was written out is the same as one that was chosen.
        val said = if (desk.skill == null) stroke(talk.draft, desk.skills) else null
        said?.let { (s, rest) -> desk.skill = s; desk.draft(rest) }
        onSend(said?.second ?: talk.draft)
    }

    Column(modifier.widthIn(max = WIDE).fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        desk.permit?.takeIf { mine }?.let { PermitCard(it) }
        if (full) Small(t("${l.num(Desk.RUNS)} چات پێکەوە کار دەکەن. کاتێک یەکێکیان تەواو بوو دەتوانیت بینێریت.", "${Desk.RUNS} chats are working at once. You can send when one of them is done."), Modifier.padding(horizontal = 12.dp))
        if (error.isNotEmpty()) Small(error, Modifier.padding(horizontal = 12.dp), palette.error)
        if (!mine && desk.skill == null) Strokes(desk, talk.draft)
        val shape = RoundedCornerShape(26.dp)
        Column(Modifier.fillMaxWidth().shadow(if (palette.dark) 0.dp else 10.dp, shape, ambientColor = palette.ink.copy(alpha = 0.10f), spotColor = palette.ink.copy(alpha = 0.14f)).clip(shape).background(palette.sheet).border(1.dp, palette.line, shape)) {
            desk.flow?.let { f ->
                Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(Icons.team, null, Modifier.size(18.dp), tint = palette.accent)
                    Text(f.name, Modifier.weight(1f), palette.accent, style = MaterialTheme.typography.labelMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Plain(Icons.close, t("لابردنی کاری ئامادە", "Remove the workflow"), color = palette.muted, size = 40.dp) { desk.flow = null }
                }
            }
            desk.skill?.let { s ->
                Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(s.icon(), null, Modifier.size(18.dp), tint = palette.accent)
                    Text(s.title(lang), Modifier.weight(1f), palette.accent, style = MaterialTheme.typography.labelMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Plain(Icons.close, t("لابردنی سکێڵەکە", "Remove the skill"), color = palette.muted, size = 40.dp) { desk.skill = null }
                }
            }
            if (desk.files.isNotEmpty() || desk.photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                desk.photos.forEach { p -> Photo(p) { desk.photos = desk.photos.filter { it !== p } } }
                desk.files.forEach { f -> FileChip(f.name) { desk.files = desk.files - f } }
            }
            val hint = when {
                mine -> t("دوای ئەم وەڵامە بنووسە…", "Write your next message…")
                c.mode == Mode.GOAL && talk.turns.lastOrNull()?.end != End.ASKED -> t("ئامانجەکەت بنووسە…", "Write your goal…")
                talk.turns.lastOrNull()?.end == End.ASKED -> t("وەڵامەکەت بنووسە…", "Write your answer…")
                desk.skill?.more?.get("hint") != null -> desk.skill!!.more.getValue("hint")
                else -> t("داوا لە ئەلفا بکە…", "Message Alfa…")
            }
            Box(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp)) {
                if (talk.draft.isEmpty()) Text(hint, color = palette.muted, style = MaterialTheme.typography.bodyLarge)
                BasicTextField(
                    talk.draft, { if (it.length <= ASK_LIMIT) desk.draft(it) }, Modifier.fillMaxWidth().heightIn(min = 28.dp, max = 180.dp).semantics { contentDescription = hint },
                    textStyle = MaterialTheme.typography.bodyLarge.said.copy(color = palette.ink), cursorBrush = SolidColor(palette.accent)
                )
            }
            Row(Modifier.padding(start = 6.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Plain(Icons.plus, t("زیادکردن", "Add"), color = palette.muted) { adding = true }
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    Chip(c.mode.icon, c.mode.title(l), t("گۆڕینی شێوازی کار", "Change mode")) { modes = true }
                    Chip(Icons.think, if (c.level == Level.AUTO) t("بیرکردنەوە", "Thinking") else c.level.title(l), t("گۆڕینی ئاستی بیرکردنەوە", "Change thinking level")) { levels = true }
                    if (desk.connected && !desk.local) Plain(Icons.link, t("بەستنەوەکان: GitHub و سێرڤەرەکان", "Connections: GitHub and servers"), color = palette.accent, size = 44.dp) { links = true }
                    if (c.mode == Mode.GOAL) Chip(Icons.clock, l.span(c.minutes), t("گۆڕینی سنووری کات و تۆکن", "Change the time and token limits")) { limits = true }
                    if (ultra) Chip(Icons.team, t("ئەڵترا", "Ultra"), t("ناچالاککردنی ئەڵترا", "Turn off Ultra")) { desk.ultra(false) }
                    if (!desk.local && c.web && desk.ready) Chip(Icons.globe, t("وێب", "Web"), t("ناچالاککردنی وێب", "Turn off the web")) { desk.choose(c.copy(web = false)) }
                }
                val stop = mine && !can || mine
                FilledIconButton(
                    { if (stop) desk.stop() else send() }, Modifier.size(44.dp), enabled = stop || can, shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(palette.accent, palette.onAccent, palette.tint, palette.muted)
                ) { Icon(if (stop) Icons.stop else Icons.send, if (stop) t("وەستاندن", "Stop") else t("ناردن", "Send"), Modifier.size(20.dp)) }
            }
        }
    }

    if (modes) Sheet(t("شێوازی کار", "Mode"), { modes = false }) { Mode.entries.forEach { m -> Option(m.title(l), m.say(l), m.icon, c.mode == m) { desk.choose(c.copy(mode = m)); modes = false } } }
    if (limits) Limits(desk) { limits = false }
    if (levels) Sheet(t("ئاستی بیرکردنەوە", "Thinking level"), { levels = false }) {
        val used = remember { desk.month }
        Option(t("ئەڵترا", "Ultra"), t("تیمێک لە یاریدەدەران پێکەوە تێدەگەن، دەگۆڕن و دەپشکنن، بە بیرکردنەوەی زۆر قووڵ. کۆدەکە خۆی تاقی دەکاتەوە. چەند قات تۆکن بەکاردێنێت. ئەم مانگە: ${l.short(used)}", "A team of helpers understands, changes and checks at once, with very deep thinking. What can run is run before it counts as done. It uses several times the tokens. This month: ${l.short(used)}") +
            (if (c.limit == 0) "" else t(" لە ${l.short(c.limit * 1_000_000L)}", " of ${l.short(c.limit * 1_000_000L)}")), Icons.team, ultra) { desk.ultra(!ultra); levels = false }
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = palette.line)
        Level.entries.forEach { v -> Option(v.title(l), v.say(l), null, c.level == v) { desk.choose(c.copy(level = v)); levels = false } }
        Small(t("هەر مۆدێلێک نزیکترین ئاستی خۆی بەکاردێنێت. هەندێک مۆدێل ئاستیان نییە.", "Each model uses the nearest level it has. Some models have none."), Modifier.padding(14.dp))
    }
    if (adding) Sheet(t("زیادکردن بۆ پەیام", "Add to your message"), { adding = false }) {
        if (!desk.local) Option(t("کامێرا", "Camera"), t("وێنەیەک بگرە", "Take a photo"), Icons.camera) { adding = false; shot = "shot-${System.currentTimeMillis()}.jpg"; runCatching { camera.launch(shotAt(context, shot).second) }.onFailure { shot = ""; error = l.of("کامێرا نەکرایەوە.", "The camera did not open.") } }
        if (!desk.local) Option(t("وێنە", "Pictures"), t("یەک یان چەند دانە لە گەلەرییەوە", "One or several from your gallery"), Icons.image) { adding = false; runCatching { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }.onFailure { error = l.of("هەڵبژێری وێنە نەکرایەوە.", "The picture picker did not open.") } }
        Option(t("فایل", "File"), t("ZIP، PDF، Word، APK، دەق یان کۆد لە مۆبایلەکەتەوە", "ZIP, PDF, Word, APK, text or code from your phone"), Icons.clip) { adding = false; runCatching { file.launch(openDocumentIntent(papers = true)) }.onFailure { error = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.") } }
        Option(t("فایلی پرۆژە", "Project file"), desk.names[talk.project]?.let { if (talk.project == DEFAULT_PROJECT.id) DEFAULT_PROJECT.title(l) else it }.orEmpty(), Icons.folder) { adding = false; choosing = true }
        if (desk.connected && !desk.local) Option(t("بەستنەوەکان", "Connections"), t("GitHub، ڕیپۆکان و سێرڤەرەکان", "GitHub, repositories and servers"), Icons.link) { adding = false; links = true }
        Option(t("فایلەکانی پرۆژە وەک ZIP", "Project files as ZIP"), t("هەڵگرتن یان ناردنی هەموویان", "Save or send all of them"), Icons.share) { adding = false; zipping = true }
        if (desk.connected && !desk.local) Option(t("گەڕان لە وێب", "Web search"), t("ئەلفا دەتوانێت پەڕە گشتییەکان بخوێنێتەوە", "Alfa may look up public pages"), Icons.globe, c.web) { desk.choose(c.copy(web = !c.web)); adding = false }
    }
    if (links) Connections(desk, go) { links = false }
    if (zipping) ZipSheet(desk, talk) { zipping = false }
    if (choosing) FileSheet({ desk.shelf(talk) }, { choosing = false }) { shelf, e ->
        choosing = false
        if (!full()) scope.launch { withContext(Dispatchers.IO) { runCatching { shelf.open(e).also { require(it.length <= ATTACH && it.paper?.picture != true) } } }.onSuccess { desk.files = desk.files + Attached(e.path, it) }.onFailure { error = l.of("ئەم فایلە دەق نییە یان زۆر گەورەیە.", "This file is not text, or is too large.") } }
    }
}
private const val ATTACH = 200_000

/** Any file of the chat's project. A repository may hold thousands, so there is a search field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileSheet(shelf: () -> Shelf?, onClose: () -> Unit, onPick: (Shelf, Entry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val all by produceState<Pair<Shelf, List<Entry>>?>(null) { value = withContext(Dispatchers.IO) { runCatching { shelf()?.let { it to it.entries() } }.getOrNull() } }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(all) { if (all == null) kotlinx.coroutines.delay(600); loaded = true }
    val seen = remember(all, query) { val words = query.lowercase().split(' ').filter { it.isNotBlank() }; all?.second.orEmpty().filter { e -> words.all { it in e.path.lowercase() } } }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), sheetMaxWidth = WIDE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 20.dp), Arrangement.spacedBy(8.dp)) {
            Text(t("فایلێک هەڵبژێرە", "Choose a file"), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
            if (all?.second.orEmpty().size > 8) SearchField(query, t("گەڕان لە فایلەکان", "Search files")) { query = it }
            if (loaded && seen.isEmpty()) Small(if (query.isNotBlank()) t("هیچ فایلێک نەدۆزرایەوە.", "No file was found.") else if (all == null) t("فایلەکان دوای یەکەم پەیام دێنە سەر مۆبایلەکە.", "The files come to the phone with your first message.") else t("ئەم پرۆژەیە هێشتا فایلی تێدا نییە.", "This project has no files yet."), Modifier.padding(14.dp))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false)) { items(seen.size, { seen[it].path }) { i -> Option(seen[i].path, "", Icons.file) { onPick(all!!.first, seen[i]) } } }
        }
    }
}

/** What begins with a stroke chooses a command or a skill. */
@Composable
private fun Strokes(desk: Desk, draft: String) {
    val l = lang
    val fit = remember(draft, desk.skills, l) { strokes(draft, desk.skills, l) }
    if (fit.isNullOrEmpty()) return
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), palette.sheet, palette.ink, border = BorderStroke(1.dp, palette.line)) {
        androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 260.dp).padding(6.dp)) {
            items(fit.size, { fit[it].name }) { i ->
                val s = fit[i]
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Kind.Button) { desk.skill = s; desk.draft("") }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(s.icon(), null, Modifier.size(20.dp), tint = palette.accent)
                    Column(Modifier.weight(1f)) {
                        Text("\u2068${s.title(l)}\u2069", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Small("\u2066/${s.name}\u2069 · ${s.about(l)}".take(160), Modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun Photo(bytes: ByteArray, onRemove: () -> Unit) {
    val image = remember(bytes) { android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap() }
    Box(Modifier.size(68.dp).clip(RoundedCornerShape(14.dp)).background(palette.soft)) {
        image?.let { Image(it, t("وێنەی هاوپێچ", "Attached picture"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Box(Modifier.align(Alignment.TopEnd).size(40.dp).clickable(onClickLabel = t("لابردن", "Remove"), role = Kind.Button, onClick = onRemove), Alignment.TopEnd) {
            Icon(Icons.close, t("لابردنی وێنە", "Remove picture"), Modifier.padding(5.dp).size(22.dp).background(palette.ink.copy(alpha = 0.75f), CircleShape).padding(4.dp), tint = palette.ground)
        }
    }
}

/** Nothing happens to the file until one of the two buttons is pressed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermitCard(p: Permit) {
    if (p.offer != null) return OfferCard(p, p.offer)
    if (p.quote != null) return PaintCard(p, p.quote)
    if (p.deed != null) return DeedCard(p, p.deed)
    val l = lang
    var look by remember(p) { mutableStateOf(false) }
    fun arg(key: String) = p.call.args.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    val deleting = p.call.name == Toolbox.DELETE.name
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), palette.sheet, palette.ink, border = BorderStroke(1.5.dp, if (deleting) palette.error else palette.accent)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (deleting) Icons.trash else if (p.far != null) Icons.link else Icons.edit, null, Modifier.size(20.dp), tint = if (deleting) palette.error else palette.accent)
                Text(if (p.far != null) l.of("ئەلفا دەیەوێت «\u2068${p.far.ability.title.ifEmpty { p.far.ability.name }}\u2069» لە \u2068${p.far.server}\u2069 بەکاربهێنێت", "Alfa wants to use \"${p.far.ability.title.ifEmpty { p.far.ability.name }}\" on ${p.far.server}") else when (p.call.name) {
                    Toolbox.DELETE.name -> l.of("ئەلفا دەیەوێت ئەم فایلە بسڕێتەوە", "Alfa wants to delete this file")
                    Toolbox.RUN.name -> l.of("ئەلفا دەیەوێت ئەم بەرنامەیە کار پێ بکات و فایلەکانی لە پرۆژەکەدا هەڵبگرێت", "Alfa wants to run this program and save the files it writes")
                    Toolbox.EDIT.name, Toolbox.CHANGE.name -> l.of("ئەلفا دەیەوێت ئەم فایلە بگۆڕێت", "Alfa wants to edit this file")
                    else -> if (p.before == null) l.of("ئەلفا دەیەوێت ئەم فایلە دروست بکات", "Alfa wants to create this file") else l.of("ئەلفا دەیەوێت ئەم فایلە بنووسێتەوە", "Alfa wants to rewrite this file")
                }, style = MaterialTheme.typography.titleSmall)
            }
            Text(p.about, style = MaterialTheme.typography.bodyMedium.said, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p.twice) Small(t("ئەپەکە داخرا کاتێک هەمان کار دەکرا. ڕەنگە پێشتر کرابێت.", "The app was closed while this same call ran. It may have been done already."))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ p.answer(true) }, shape = RoundedCornerShape(14.dp), colors = if (deleting) ButtonDefaults.buttonColors(palette.error, palette.onError) else ButtonDefaults.buttonColors()) { Text(t("ڕێگە بدە", "Allow")) }
                OutlinedButton({ p.answer(false) }, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(t("نەخێر", "Don't allow")) }
                TextButton({ look = true }) { Text(t("بینین", "View")) }
            }
            if (p.far != null) TextButton({ p.always(); p.answer(true) }) { Text(t("هەمیشە ڕێگە بەم ئامرازە بدە", "Always allow this tool")) }
        }
    }
    if (look && p.far != null) FileView(p.far.ability.name + ".json", com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(p.call.args), null) { look = false }
    else if (look) {
        val before = p.before.orEmpty()
        if (p.call.name == Toolbox.MAKE.name || p.call.name == Toolbox.CHANGE.name) return FileView(p.about + if (p.call.name == Toolbox.MAKE.name) ".md" else ".json", if (p.call.name == Toolbox.MAKE.name) arg("text").ifEmpty { arg("from") } else com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(p.call.args.get("steps"))) { look = false }
        val after = when (p.call.name) {
            Toolbox.EDIT.name -> if (runCatching { p.call.args.get("all").asBoolean }.getOrDefault(false)) before.replace(arg("old"), arg("new")) else before.replaceFirst(arg("old"), arg("new"))
            Toolbox.DELETE.name -> before
            Toolbox.RUN.name -> arg("code").ifEmpty { before }
            else -> arg("text")
        }
        FileView(p.about, after, if (deleting || p.before == null || p.call.name == Toolbox.RUN.name) null else before) { look = false }
    }
}

/** Something to be done with the phone, in full. Android's own question comes right after a yes, when it has one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeedCard(p: Permit, d: Deed) {
    val l = lang
    // Whatever is answered to Android, the phone says by itself what came of it.
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { p.answer(true) }
    fun yes() { if (p.lacks.isEmpty()) p.answer(true) else runCatching { ask.launch(p.lacks.toTypedArray()) }.onFailure { p.answer(true) } }
    val see = p.call.name == Toolbox.SEE.name
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), palette.sheet, palette.ink, border = BorderStroke(1.5.dp, palette.accent)) {
        Column(Modifier.heightIn(max = 420.dp).padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (see) Icons.eye else d.icon, null, Modifier.size(20.dp), tint = palette.accent)
                    Text(l.of("ئەلفا دەیەوێت ", "Alfa wants to ") + d.title(l), style = MaterialTheme.typography.titleSmall)
                }
                d.lines(l).forEachIndexed { i, s -> Text(s, style = (if (i == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium).said) }
                if (see) Small(t("ئەوەی دەیبینێت بۆ پرۆڤایدەری مۆدێلەکە دەچێت.", "What it sees goes to the provider of the model."))
                if (p.lacks.isNotEmpty()) Small(t("دوای «بەڵێ» ئەندرۆید خۆیشی مۆڵەت دەخوازێت.", "After your yes, Android asks for its own permission."))
                if (p.twice) Small(t("ئەپەکە داخرا کاتێک هەمان کار دەکرا. ڕەنگە پێشتر کرابێت.", "The app was closed while this same call ran. It may have been done already."))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ yes() }, shape = RoundedCornerShape(14.dp)) { Text(t("بەڵێ", "Yes")) }
                OutlinedButton({ p.answer(false) }, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(t("نەخێر", "No")) }
                d.ease?.let { e -> TextButton({ p.always(); yes() }) { Text(t("ئیتر مەپرسە: ", "Stop asking: ") + e.title(l)) } }
            }
        }
    }
}

/** A skill or server that Alfa found and wants to add: what it is, where it is from, and what the app saw in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfferCard(p: Permit, o: Gain) {
    val l = lang
    var look by remember(p) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), palette.sheet, palette.ink, border = BorderStroke(1.5.dp, palette.accent)) {
        // The buttons stay in sight, however long the text or large the letters are.
        Column(Modifier.heightIn(max = 420.dp).padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (o.server) Icons.link else Icons.spark, null, Modifier.size(20.dp), tint = palette.accent)
                Text(if (o.server) l.of("ئەلفا دەیەوێت سێرڤەری «\u2068${o.name}\u2069» ببەستێتەوە", "Alfa wants to connect the server \"${o.name}\"") else l.of("ئەلفا دەیەوێت سکێڵی «\u2068${o.name}\u2069» زیاد بکات", "Alfa wants to add the skill \"${o.name}\""), style = MaterialTheme.typography.titleSmall)
            }
            if (o.say.isNotEmpty()) Text(o.say, style = MaterialTheme.typography.bodyMedium.said, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Small("\u2068${o.from}\u2069")
            o.checks.sortedBy { it.ok != false }.forEach { c -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(when (c.ok) { true -> Icons.check; false -> Icons.warn; null -> Icons.eye }, when (c.ok) { true -> t("باشە", "Fine"); false -> t("ئاگاداربە", "Take care"); null -> t("تاقی نەکراوەتەوە", "Not tried") }, Modifier.size(16.dp), tint = if (c.ok == true) palette.accent else if (c.ok == false) palette.error else palette.muted)
                Small(l.of(c.ku, c.en), color = if (c.ok == false) palette.error else palette.muted)
            } }
            if (o.how.isNotEmpty()) Small(t("ئەلفا وا بەکاری دەهێنێت: ", "How Alfa will use it: ") + "\u2068${o.how}\u2069", color = palette.ink)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ p.answer(true) }, shape = RoundedCornerShape(14.dp)) { Text(if (o.server) t("بیبەستەوە", "Connect") else t("زیادی بکە", "Add")) }
                OutlinedButton({ p.answer(false) }, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(t("نەخێر", "No")) }
                if (!o.server) TextButton({ look = true }) { Text(t("بیخوێنەرەوە", "Read it")) }
            }
        }
    }
    if (look) FileView("\u2068${o.name}\u2069", o.text) { look = false }
}
