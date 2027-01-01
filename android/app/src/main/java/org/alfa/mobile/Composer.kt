package org.alfa.mobile

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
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
import java.io.ByteArrayOutputStream
import androidx.compose.ui.semantics.Role as Kind

/** Small enough for every provider, upright, and without the place and time a photo carries. */
internal fun readPicture(context: Context, uri: Uri): ByteArray {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
        val long = maxOf(info.size.width, info.size.height)
        if (long > 1568) d.setTargetSize(maxOf(1, info.size.width * 1568 / long), maxOf(1, info.size.height * 1568 / long))
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

private const val FILES = 5

@Composable
private fun Chip(icon: ImageVector, text: String, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(CircleShape).clickable(onClickLabel = label, role = Kind.Button, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 10.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = palette.accent)
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
internal fun Composer(desk: Desk, onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val talk = desk.shown
    val c = desk.choices
    var modes by remember { mutableStateOf(false) }
    var levels by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun full(): Boolean = (desk.files.size + desk.photos.size >= FILES).also { if (it) error = l.of("زۆرترین ${l.num(FILES)} هاوپێچ.", "At most $FILES attachments.") }

    val file = rememberLauncherForActivityResult(StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null && !full()) scope.launch {
            val name = withContext(Dispatchers.IO) { runCatching { context.contentResolver.displayName(uri) }.getOrNull() } ?: "file"
            withContext(Dispatchers.IO) { runCatching { context.contentResolver.readDocument(uri) } }
                .onSuccess { desk.files = desk.files + Attached(name, it.text); error = "" }
                .onFailure { error = ((it as? DocumentError)?.problem ?: Problem.TEXT).message(l) }
        }
    }
    val photo = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null && !full()) scope.launch {
            withContext(Dispatchers.IO) { runCatching { readPicture(context, uri) } }
                .onSuccess { desk.photos = desk.photos + listOf(it); error = "" }
                .onFailure { error = l.of("وێنەکە نەخوێندرایەوە.", "The picture could not be read.") }
        }
    }
    val notify = rememberLauncherForActivityResult(RequestPermission()) { }
    val busy = desk.live != null
    val mine = desk.live?.id == talk.id
    val can = !busy && (talk.draft.isNotBlank() || desk.files.isNotEmpty() || desk.photos.isNotEmpty())
    fun send() {
        if (!can) return
        // Asked for once, when a long answer could first be worth a notice.
        if (CONNECTED && desk.ready && c.background && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val seen = context.getSharedPreferences("seen", Context.MODE_PRIVATE)
            if (!seen.getBoolean("notify", false)) { seen.edit().putBoolean("notify", true).apply(); notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
        onSend(talk.draft)
    }

    Column(modifier.widthIn(max = WIDE).fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        desk.permit?.takeIf { mine }?.let { PermitCard(it) }
        if (error.isNotEmpty()) Small(error, Modifier.padding(horizontal = 12.dp), palette.error)
        val shape = RoundedCornerShape(26.dp)
        Column(Modifier.fillMaxWidth().shadow(if (palette.dark) 0.dp else 10.dp, shape, ambientColor = palette.ink.copy(alpha = 0.10f), spotColor = palette.ink.copy(alpha = 0.14f)).clip(shape).background(palette.sheet).border(1.dp, palette.line, shape)) {
            if (desk.files.isNotEmpty() || desk.photos.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                desk.photos.forEach { p -> Photo(p) { desk.photos = desk.photos.filter { it !== p } } }
                desk.files.forEach { f -> FileChip(f.name) { desk.files = desk.files - f } }
            }
            val hint = when {
                mine -> t("دوای ئەم وەڵامە بنووسە…", "Write your next message…")
                talk.turns.lastOrNull()?.end == End.ASKED -> t("وەڵامەکەت بنووسە…", "Write your answer…")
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
                    if (c.web && desk.ready) Chip(Icons.globe, t("وێب", "Web"), t("ناچالاککردنی وێب", "Turn off the web")) { desk.choose(c.copy(web = false)) }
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
    if (levels) Sheet(t("ئاستی بیرکردنەوە", "Thinking level"), { levels = false }) {
        Level.entries.forEach { v -> Option(v.title(l), v.say(l), null, c.level == v) { desk.choose(c.copy(level = v)); levels = false } }
        Small(t("هەر مۆدێلێک نزیکترین ئاستی خۆی بەکاردێنێت. هەندێک مۆدێل ئاستیان نییە.", "Each model uses the nearest level it has. Some models have none."), Modifier.padding(14.dp))
    }
    if (adding) Sheet(t("زیادکردن بۆ پەیام", "Add to your message"), { adding = false }) {
        Option(t("وێنە", "Picture"), t("لە گەلەرییەوە", "From your gallery"), Icons.image) { adding = false; runCatching { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }.onFailure { error = l.of("هەڵبژێری وێنە نەکرایەوە.", "The picture picker did not open.") } }
        Option(t("فایلی دەق یان کۆد", "Text or code file"), t("لە مۆبایلەکەتەوە", "From your phone"), Icons.clip) { adding = false; runCatching { file.launch(openDocumentIntent()) }.onFailure { error = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.") } }
        Option(t("فایلی پرۆژە", "Project file"), desk.names[talk.project]?.let { if (talk.project == DEFAULT_PROJECT.id) DEFAULT_PROJECT.title(l) else it }.orEmpty(), Icons.folder) { adding = false; choosing = true }
        if (desk.connected) Option(t("گەڕان لە وێب", "Web search"), t("ئەلفا دەتوانێت پەڕە گشتییەکان بخوێنێتەوە", "Alfa may look up public pages"), Icons.globe, c.web) { desk.choose(c.copy(web = !c.web)); adding = false }
    }
    if (choosing) Sheet(t("فایلێک هەڵبژێرە", "Choose a file"), { choosing = false }) {
        val library = remember { desk.projects.library(Project(talk.project, "")) }
        val entries by produceState<List<Entry>?>(null) { value = withContext(Dispatchers.IO) { runCatching { desk.projects.library(desk.projects.find(talk.project)).state().entries }.getOrDefault(emptyList()) } }
        if (entries?.isEmpty() == true) Small(t("ئەم پرۆژەیە هێشتا فایلی تێدا نییە.", "This project has no files yet."), Modifier.padding(14.dp))
        entries?.forEach { e -> Option(e.path, "", Icons.file) {
            choosing = false
            if (!full()) scope.launch { withContext(Dispatchers.IO) { runCatching { library.open(e) } }.onSuccess { desk.files = desk.files + Attached(e.path, it) }.onFailure { error = l.of("فایلەکە نەخوێندرایەوە.", "The file could not be read.") } }
        } }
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
@Composable
private fun PermitCard(p: Permit) {
    val l = lang
    var look by remember(p) { mutableStateOf(false) }
    fun arg(key: String) = p.call.args.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    val deleting = p.call.name == Toolbox.DELETE.name
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), palette.sheet, palette.ink, border = BorderStroke(1.5.dp, if (deleting) palette.error else palette.accent)) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (deleting) Icons.trash else Icons.edit, null, Modifier.size(20.dp), tint = if (deleting) palette.error else palette.accent)
                Text(when (p.call.name) {
                    Toolbox.DELETE.name -> l.of("ئەلفا دەیەوێت ئەم فایلە بسڕێتەوە", "Alfa wants to delete this file")
                    Toolbox.EDIT.name -> l.of("ئەلفا دەیەوێت ئەم فایلە بگۆڕێت", "Alfa wants to edit this file")
                    else -> if (p.before == null) l.of("ئەلفا دەیەوێت ئەم فایلە دروست بکات", "Alfa wants to create this file") else l.of("ئەلفا دەیەوێت ئەم فایلە بنووسێتەوە", "Alfa wants to rewrite this file")
                }, style = MaterialTheme.typography.titleSmall)
            }
            Text(p.about, style = MaterialTheme.typography.bodyMedium.said, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button({ p.answer(true) }, shape = RoundedCornerShape(14.dp), colors = if (deleting) ButtonDefaults.buttonColors(palette.error, palette.onError) else ButtonDefaults.buttonColors()) { Text(t("ڕێگە بدە", "Allow")) }
                OutlinedButton({ p.answer(false) }, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(t("نەخێر", "Don't allow")) }
                TextButton({ look = true }) { Text(t("بینین", "View")) }
            }
        }
    }
    if (look) {
        val before = p.before.orEmpty()
        val after = when (p.call.name) {
            Toolbox.EDIT.name -> if (runCatching { p.call.args.get("all").asBoolean }.getOrDefault(false)) before.replace(arg("old"), arg("new")) else before.replaceFirst(arg("old"), arg("new"))
            Toolbox.DELETE.name -> before
            else -> arg("text")
        }
        FileView(p.about, after, if (deleting || p.before == null) null else before) { look = false }
    }
}
