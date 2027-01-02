package org.alfa.mobile

import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.semantics.Role as Kind

/** Where the screen finds the files that marks stand for, and the words of a Word file. */
internal class Reading(val papers: Papers, val words: (String, Halt) -> String, /** The file whose pages show everything. */ val face: (String, Halt) -> String = { m, _ -> m }, val count: (File) -> Int = AndroidPress::count, val page: (File, Int, Int) -> android.graphics.Bitmap = AndroidPress::page)
internal val LocalReading = staticCompositionLocalOf<Reading?> { null }

// ---- to and from other apps ------------------------------------------------------

/** One file from the phone: text as it is, a PDF or Word file as its mark, and an app as a text that tells what is in it. */
internal fun ContentResolver.attach(uri: Uri, papers: Papers): Attached {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val name = displayName(uri)?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() } ?: "file"
    if (Apk.named(name) || getType(uri) == Apk.MIME) {
        val tmp = File.createTempFile("alfa", ".apk")
        try {
            (openInputStream(uri) ?: throw java.io.IOException()).use { from -> tmp.outputStream().use { to -> val b = ByteArray(1 shl 16); var all = 0L; while (true) { val n = from.read(b); if (n < 0) break; all += n; if (all > Apk.MOST) throw TooLarge(Apk.MOST); to.write(b, 0, n) } } }
            return Attached((if (Apk.named(name)) name else "$name.apk") + ".md", Apk.report(if (Apk.named(name)) name else "$name.apk", tmp))
        } finally { tmp.delete() }
    }
    val kind = Paper.typed(getType(uri)) ?: Paper.of(name) ?: return readDocument(uri).let { Attached(name, it.text) }
    val bytes = (openInputStream(uri) ?: throw java.io.IOException()).use { it.upTo(Papers.MOST) } ?: throw TooLarge()
    return Attached(if (Paper.of(name) == kind) name else "$name.${kind.ending}", papers.keep(bytes, kind) ?: throw DocumentError(Problem.TYPE))
}
internal class TooLarge(val most: Long = Papers.MOST.toLong()) : java.io.IOException()
internal fun Throwable.why(l: Lang) = when (this) {
    is TooLarge -> l.of("فایلەکە لە ${l.num(most / 1_000_000)} MB گەورەترە.", "The file is larger than ${most / 1_000_000} MB.")
    is DocumentError -> problem.message(l)
    else -> Problem.TEXT.message(l)
}

/** A copy under its own name, which one other app may read while it is open there. */
private fun lend(context: Context, reading: Reading, mark: String, name: String): Uri {
    val all = File(context.cacheDir, "pictures")
    all.listFiles()?.filter { it.isDirectory && System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.deleteRecursively() }
    val file = reading.papers.file(mark)
    val dir = File(all, file.name.take(12)).apply { mkdirs(); setLastModified(System.currentTimeMillis()) }
    return FileProvider.getUriForFile(context, context.packageName + ".pictures", file.copyTo(File(dir, name.substringAfterLast('/')), true))
}
private fun pass(context: Context, reading: Reading, mark: String, name: String, open: Boolean) {
    val uri = lend(context, reading, mark, name)
    val mime = mark.paper!!.mime
    val to = if (open) Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime) else Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = ClipData.newRawUri(null, uri) }
    context.startActivity(Intent.createChooser(to.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

// ---- on the screen ----------------------------------------------------------------

/** A PDF as its pages, a Word file as its words, and a picture as it is. */
@Composable
internal fun PaperView(path: String, mark: String, before: String?, onClose: () -> Unit) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reading = LocalReading.current
    var old by rememberSaveable { mutableStateOf(false) }
    var said by remember { mutableStateOf("") }
    var near by remember { mutableStateOf<File?>(null) }
    val now = if (old && before != null) before else mark
    val kind = now.paper
    val save = rememberLauncherForActivityResult(CreateDocument(kind?.mime ?: "*/*")) { uri ->
        if (uri != null && reading != null) scope.launch {
            said = if (withContext(Dispatchers.IO) { runCatching { (context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException()).use { it.write(reading.papers.bytes(now)) } }.isSuccess }) l.of("هەڵگیرا", "Saved") else l.of("هەڵنەگیرا.", "It was not saved.")
        }
    }
    fun go(open: Boolean) { scope.launch { if (withContext(Dispatchers.IO) { runCatching { pass(context, reading!!, now, path, open) }.isFailure }) said = if (open) l.of("هیچ ئەپێک نییە کە بیکاتەوە.", "There is no app that opens it.") else l.of("هاوبەشکردن نەکرایەوە.", "Sharing did not open.") } }
    LaunchedEffect(said) { if (said.isNotEmpty()) { kotlinx.coroutines.delay(3000); said = "" } }
    Whole({ if (near != null) near = null else onClose() }) {
        Surface(Modifier.fillMaxSize(), color = palette.ground, contentColor = palette.ink) {
            Column(Modifier.systemBarsPadding()) {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Plain(Icons.close, t("داخستن", "Close"), onClick = onClose)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(path.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Small(said.ifEmpty { kind?.let { "\u2068${it.ending.uppercase()} · ${size(now.weight)}\u2069" }.orEmpty() })
                    }
                    if (reading != null && kind != null) {
                        Plain(Icons.save, t("هەڵگرتن لە مۆبایل", "Save to phone")) { runCatching { save.launch(path.substringAfterLast('/')) }.onFailure { said = l.of("هەڵبژێری فایل نەکرایەوە.", "The file picker did not open.") } }
                        Plain(Icons.share, t("هاوبەشکردن", "Share")) { go(false) }
                        Plain(Icons.link, t("کردنەوە لە ئەپێکی تر", "Open in another app")) { go(true) }
                    }
                }
                if (before?.isMark == true && before != mark) Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(!old, { old = false }, { Text(t("ئێستا", "Now")) }, shape = SOFT)
                    FilterChip(old, { old = true }, { Text(t("پێش گۆڕان", "Before")) }, shape = SOFT)
                }
                HorizontalDivider(color = palette.line)
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (reading == null || kind == null) Gone() else key(now) { when {
                        kind == Paper.PDF -> Pages(reading, now) { near = it }
                        kind == Paper.WORD -> Words(reading, now)
                        kind == Paper.ZIP -> Names(reading, now)
                        else -> runCatching { reading.papers.file(now) }.getOrNull()?.let { f ->
                            val image by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { runCatching { Darkroom().small(f.readBytes(), 2000)?.asImageBitmap() }.getOrNull() } }
                            image?.let { Image(it, path, Modifier.fillMaxSize().clickable(onClickLabel = t("گەورەکردن", "Enlarge"), role = Kind.Button) { near = f }.padding(12.dp)) }
                        } ?: Gone()
                    } }
                }
            }
        }
        near?.let { f -> Viewer(listOf(f), 0, null) { near = null } }
    }
}
private val SOFT = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)

@Composable
private fun Names(reading: Reading, mark: String) {
    val all by produceState<List<Pair<String, Long>>?>(null, mark) { value = withContext(Dispatchers.IO) { runCatching { zipNames(reading.papers.file(mark)) }.getOrDefault(emptyList()) } }
    val names = all ?: return
    if (names.isEmpty()) return Gone()
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(names.size) { i -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.file, null, Modifier.size(18.dp), tint = palette.accent)
            Text("\u2068${names[i].first}\u2069", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.said)
            if (names[i].second >= 0) Small("\u2068${size(names[i].second)}\u2069")
        } }
    }
}

@Composable
private fun Gone() = Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { Small(t("ئەم فایلە لێرەدا پیشان نادرێت. دەتوانیت لە ئەپێکی تردا بیکەیتەوە.", "This file cannot be shown here. You can open it in another app.")) }

@Composable
private fun Pages(reading: Reading, mark: String, onNear: (File) -> Unit) {
    val l = lang
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // First as it is, and with what is filled into it as soon as that is ready.
    var file by remember { mutableStateOf(runCatching { reading.papers.file(mark) }.getOrNull()) }
    val count by produceState<Int?>(null, mark) {
        value = withContext(Dispatchers.IO) { runCatching { reading.count(file!!) }.getOrDefault(0) }
        val halt = Halt()
        try { runInterruptible(Dispatchers.IO) { runCatching { reading.papers.file(reading.face(mark, halt)) }.getOrNull() }?.let { file = it } } finally { halt.stop() }
    }
    val n = count ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), palette.accent, 2.dp) }
    if (n == 0) return Gone()
    LazyColumn(Modifier.fillMaxSize().background(palette.soft), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        items(n) { i ->
            val image by produceState<ImageBitmap?>(null, file, i) { value = withContext(Dispatchers.IO) { runCatching { reading.page(file!!, i, 1500).asImageBitmap() }.getOrNull() } }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.widthIn(max = WIDE).fillMaxWidth().aspectRatio(image?.let { it.width.toFloat() / it.height } ?: 0.707f).background(Color.White).border(1.dp, palette.line)
                    .clickable(onClickLabel = t("گەورەکردن", "Enlarge"), role = Kind.Button) { scope.launch { withContext(Dispatchers.IO) { runCatching {
                        File(File(context.cacheDir, "pictures").apply { mkdirs() }, "${file!!.name.take(12)}-${i + 1}.jpg").also { out -> out.outputStream().use { reading.page(file!!, i, 3000).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) } }
                    }.getOrNull() }?.let(onNear) } }) {
                    image?.let { Image(it, l.of("لاپەڕەی ${l.num(i + 1)}", "Page ${i + 1}"), Modifier.fillMaxSize()) }
                }
                if (n > 1) Small(l.of("${l.num(i + 1)} لە ${l.num(n)}", "${i + 1} of $n"))
            }
        }
    }
}

@Composable
private fun Words(reading: Reading, mark: String) {
    val l = lang
    val words by produceState<Result<String>?>(null, mark) {
        val halt = Halt()
        try { value = runInterruptible(Dispatchers.IO) { runCatching { reading.words(mark, halt) } } } finally { halt.stop() }
    }
    val w = words
    if (w == null) Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) { CircularProgressIndicator(Modifier.size(28.dp), palette.accent, 2.dp); Small(t("فایلەکە دەخوێنێتەوە", "Reading the file")) }
    else w.getOrNull()?.let { text -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), Arrangement.spacedBy(14.dp)) {
        Small(l.of("تەنها نووسینەکەیە. بۆ بینینی لاپەڕەکان وەک خۆیان لە Word یان ئەپێکی هاوشێوەدا بیکەرەوە.", "These are the words only. To see the pages as they are, open it in Word or a similar app."))
        Markdown(text)
    } } ?: Gone()
}
