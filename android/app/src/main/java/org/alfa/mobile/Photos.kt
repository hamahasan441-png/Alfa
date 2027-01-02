package org.alfa.mobile

import android.app.Activity
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.semantics.Role as Kind

/** Pictures with one message. */
internal const val PHOTOS = 10

// ---- to and from other apps ------------------------------------------------------

/** A picture under a name that means something outside the app. */
private fun named(file: File) = "Alfa-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT)) + "." + file.extension
private fun type(file: File) = if (file.extension == "png") "image/png" else "image/jpeg"
/** Lets one other app read one file, for as long as it is open there. */
private fun lent(context: Context, file: File): Uri = FileProvider.getUriForFile(context, context.packageName + ".pictures", file)
private fun desk(context: Context, name: String) = File(context.cacheDir, "pictures").apply { mkdirs() }.let { dir ->
    dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.delete() }
    File(dir, name)
}

internal fun sharePicture(context: Context, file: File) {
    val copy = file.copyTo(desk(context, named(file)), true)
    val uri = lent(context, copy)
    val send = Intent(Intent.ACTION_SEND).setType(type(file)).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }
    context.startActivity(Intent.createChooser(send, null))
}

/** Into the phone's own gallery. Android asks for no permission to add one's own picture. */
internal fun savePicture(context: Context, file: File) {
    val into = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, named(file)); put(MediaStore.MediaColumns.MIME_TYPE, type(file))
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Alfa"); put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = into.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: throw java.io.IOException("no gallery")
    try {
        (into.openOutputStream(uri) ?: throw java.io.IOException("no gallery")).use { out -> file.inputStream().use { it.copyTo(out) } }
        into.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) { runCatching { into.delete(uri, null, null) }; throw e }
}

/** Where the camera app puts the next photo. */
internal fun shotAt(context: Context, name: String): Pair<File, Uri> = desk(context, name).let { it to lent(context, it) }

/** What another app shared with Alfa. Files of Alfa's own are never taken from such a request. */
internal fun receive(context: Context, desk: Desk, intent: Intent) {
    if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return
    val text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n")
    val uris = intent.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
        .filter { it.scheme == "content" && it.authority.orEmpty().substringAfterLast('@').let { a -> !a.startsWith("org.alfa.mobile") } }.distinct().take(PHOTOS)
    if (text.isEmpty() && uris.isEmpty()) return
    desk.receive(context.applicationContext, text, uris)
}

// ---- on the screen ----------------------------------------------------------------

private val ROOM = Darkroom()

/** A stored picture, no larger than it is shown. */
@Composable
private fun rememberPicture(file: File, long: Int): ImageBitmap? = produceState<ImageBitmap?>(null, file, long) { value = withContext(Dispatchers.IO) { runCatching { ROOM.small(file.readBytes(), long)?.asImageBitmap() }.getOrNull() } }.value

/** Squares behind a picture that can be seen through. */
private fun Modifier.behind(image: ImageBitmap, dark: Boolean = false) = if (!image.hasAlpha) this else drawBehind {
    val s = 9.dp.toPx()
    drawRect(if (dark) Color(0xFFBDBDBD) else Color.White)
    var y = 0
    while (y * s < size.height) { var x = y % 2; while (x * s < size.width) { drawRect(if (dark) Color(0xFFA8A8A8) else Color(0xFFE9E9E9), Offset(x * s, y * s), Size(s, s)); x += 2 }; y++ }
}

/** The person's own, small and square. */
@Composable
internal fun Sent(files: List<File>, acts: Acts) {
    val over = LocalOver.current
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEachIndexed { i, f ->
            val image = rememberPicture(f, 480)
            Box(Modifier.size(if (files.size > 2) 104.dp else 150.dp).clip(RoundedCornerShape(16.dp)).background(palette.soft).clickable(onClickLabel = t("بینین", "View"), role = Kind.Button) { over.show(files, i, acts.use) }, Alignment.Center) {
                image?.let { Image(it, t("وێنەی هاوپێچ", "Attached picture"), Modifier.fillMaxSize().behind(it), contentScale = ContentScale.Crop) } ?: Icon(Icons.image, null, tint = palette.muted)
            }
        }
    }
}

/** What was made or drawn: one picture as large as the chat, several in a row. Whole when touched. */
@Composable
internal fun Shots(files: List<File>, acts: Acts, quiet: Boolean = false) {
    val over = LocalOver.current
    val one = files.size == 1 && !quiet
    Row(if (one) Modifier else Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        files.forEachIndexed { i, f ->
            val image = rememberPicture(f, if (quiet) 320 else 1400)
            val shape = RoundedCornerShape(if (quiet) 10.dp else 18.dp)
            Box(Modifier.clip(shape).border(1.dp, palette.line, shape).clickable(onClickLabel = t("بینین", "View"), role = Kind.Button) { over.show(files, i, if (quiet) null else acts.use) }) {
                if (image == null) Box(Modifier.size(if (quiet) 84.dp else 220.dp).background(palette.soft))
                else {
                    val shape1 = image.width.toFloat() / image.height
                    Image(image, if (quiet) t("بەشێکی گەورەکراوی وێنەکە", "An enlarged part of the picture") else t("وێنەی ئەلفا", "Alfa's picture"),
                        (if (quiet) Modifier.height(84.dp).aspectRatio(shape1, true) else if (!one) Modifier.height(220.dp).aspectRatio(shape1, true) else if (shape1 >= 0.9f) Modifier.fillMaxWidth().aspectRatio(shape1) else Modifier.heightIn(max = 440.dp).aspectRatio(shape1, true)).behind(image), contentScale = ContentScale.Fit)
                }
            }
        }
    }
}

/** What lies over every screen. In the app's own window: one of its own would be cut off at the bars of Android 15 and later. */
internal class Over {
    class Look(val files: List<File>, val start: Int, val onUse: ((File) -> Unit)?)
    var look by mutableStateOf<Look?>(null)
    fun show(files: List<File>, start: Int, onUse: ((File) -> Unit)?) { look = Look(files, start, onUse) }
}
internal val LocalOver = staticCompositionLocalOf { Over() }

/** One picture over the whole screen: pinch or tap twice to come closer, swipe to the next. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Viewer(files: List<File>, start: Int, onUse: ((File) -> Unit)?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val l = lang
    var said by remember { mutableStateOf("") }
    LaunchedEffect(said) { if (said.isNotEmpty()) { kotlinx.coroutines.delay(2500); said = "" } }
    BackHandler(onBack = onClose)
    val view = LocalView.current
    val focus = LocalFocusManager.current
    DisposableEffect(Unit) {
        focus.clearFocus()
        // The clock and the battery are drawn light on the dark, and afterwards as they were.
        val bars = (context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val was = bars?.run { isAppearanceLightStatusBars to isAppearanceLightNavigationBars }
        bars?.run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        onDispose { bars?.run { isAppearanceLightStatusBars = was!!.first; isAppearanceLightNavigationBars = was.second } }
    }
    run {
        val pages = rememberPagerState(start) { files.size }
        var near by remember { mutableStateOf(false) }
        LaunchedEffect(pages.currentPage) { near = false }
        Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C)).pointerInput(Unit) { detectTapGestures { } }) {
            HorizontalPager(pages, Modifier.fillMaxSize(), userScrollEnabled = !near) { i -> Near(files[i], i == pages.settledPage) { if (i == pages.currentPage) near = it } }
            Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).statusBarsPadding().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Plain(Icons.close, t("داخستن", "Close"), color = Color.White, onClick = onClose)
                if (files.size > 1) Text(l.of("${l.num(pages.currentPage + 1)} لە ${l.num(files.size)}", "${pages.currentPage + 1} of ${files.size}"), Modifier.padding(horizontal = 6.dp), Color.White, style = MaterialTheme.typography.bodyMedium)
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.45f)).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (said.isNotEmpty()) Text(said, Modifier.padding(top = 10.dp), Color.White, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(vertical = 8.dp, horizontal = 8.dp), Arrangement.spacedBy(4.dp)) {
                    fun file() = files[pages.currentPage]
                    Under(Icons.save, t("پاشەکەوت", "Save")) { scope.launch { said = if (withContext(Dispatchers.IO) { runCatching { savePicture(context, file()) }.isSuccess }) l.of("لە گەلەریدا هەڵگیرا", "Saved to your gallery") else l.of("هەڵنەگیرا. لەوانەیە جێگا نەمابێت.", "It was not saved. The phone may be full.") } }
                    Under(Icons.share, t("هاوبەشکردن", "Share")) { scope.launch { if (runCatching { sharePicture(context, file()) }.isFailure) said = l.of("هاوبەشکردن نەکرایەوە.", "Sharing did not open.") } }
                    if (onUse != null) Under(Icons.edit, t("لە پەیامدا بەکاری بهێنە", "Use in a message")) { onUse(file()); onClose() }
                }
            }
        }
    }
}
@Composable
private fun RowScope.Under(icon: ImageVector, text: String, onClick: () -> Unit) = Column(
    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(role = Kind.Button, onClick = onClick).heightIn(min = 56.dp).padding(6.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally
) { Icon(icon, null, Modifier.size(22.dp), tint = Color.White); Text(text, color = Color.White, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Near(file: File, here: Boolean, onNear: (Boolean) -> Unit) {
    val image = rememberPicture(file, STORED)
    var by by remember { mutableFloatStateOf(1f) }
    var at by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    fun go(scale: Float, to: Offset) {
        by = scale.coerceIn(1f, 8f)
        val x = size.width * (by - 1) / 2; val y = size.height * (by - 1) / 2
        at = Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y, y))
        onNear(by > 1.01f)
    }
    LaunchedEffect(here) { if (!here) go(1f, Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ -> go(by * zoom, at * zoom + pan) }
    Box(Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }.transformable(state, { by > 1.01f })
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { p -> if (by > 1.01f) go(1f, Offset.Zero) else go(3f, (Offset(size.width / 2f, size.height / 2f) - p) * 2f) }) }, Alignment.Center) {
        if (image == null) CircularProgressIndicator(color = Color.White)
        else Image(image, t("وێنە", "Picture"), Modifier.graphicsLayer { scaleX = by; scaleY = by; translationX = at.x; translationY = at.y }.fillMaxSize().wrapContentSize().aspectRatio(image.width.toFloat() / image.height).behind(image, true), contentScale = ContentScale.Fit)
    }
}

// ---- asking before one is made ------------------------------------------------------

/** What is asked of whom, with which pictures, and what it costs. Nothing is sent before the yes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaintCard(p: Permit, q: Quote) {
    val l = lang
    var fine by remember(p) { mutableStateOf(q.fine) }
    var all by remember(p) { mutableStateOf(false) }
    val price = q.bids.find { it.fine == fine }?.price
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), palette.sheet, palette.ink, border = BorderStroke(1.5.dp, palette.accent)) {
        // The buttons stay in sight, however long the text or large the letters are.
        Column(Modifier.heightIn(max = 460.dp).padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.image, null, Modifier.size(20.dp), tint = palette.accent)
                    Text(if (q.wish.from.isEmpty()) t("ئەلفا دەیەوێت وێنەیەک دروست بکات", "Alfa wants to have a picture made") else t("ئەلفا دەیەوێت وێنەکەت بگۆڕێت", "Alfa wants to have your picture changed"), style = MaterialTheme.typography.titleSmall)
                }
                if (q.wish.from.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { q.wish.from.forEach { bytes ->
                        val image by produceState<ImageBitmap?>(null, bytes) { value = withContext(Dispatchers.IO) { ROOM.small(bytes, 240)?.asImageBitmap() } }
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(palette.soft)) { image?.let { Image(it, t("وێنەیەک کە دەنێردرێت", "A picture that is sent"), Modifier.fillMaxSize().behind(it), contentScale = ContentScale.Crop) } }
                    } }
                    Small(if (q.wish.from.size == 1) l.of("ئەم وێنەیە بۆ \u2068${q.title}\u2069 دەنێردرێت.", "This picture is sent to ${q.title}.") else l.of("ئەم وێنانە بۆ \u2068${q.title}\u2069 دەنێردرێن.", "These pictures are sent to ${q.title}."))
                }
                Text(q.wish.prompt, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.soft).clickable(onClickLabel = t("هەموو دەقەکە", "All of the text"), role = Kind.Button) { all = !all }.padding(12.dp), style = MaterialTheme.typography.bodyMedium.said, maxLines = if (all) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                if (q.bids.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { q.bids.forEach { b ->
                    FilterChip(b.fine == fine, { fine = b.fine; q.fine = b.fine }, { Text(b.fine.title(l) + (b.price?.let { " · " + l.money(it) }.orEmpty())) }, shape = RoundedCornerShape(12.dp))
                } }
                Small("\u2068${q.title} · ${q.model.substringAfterLast('/')}\u2069" + t("، لەسەر هەژماری خۆت. ", ", on your own account. ") + if (price == null) t("نرخەکەی نازانرێت.", "The price is not known.") else t("نرخی خەمڵێنراو بۆ یەک وێنە.", "The price is an estimate for one picture."))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ p.answer(true) }, shape = RoundedCornerShape(14.dp)) { Text(t("دروستی بکە", "Make it") + (price?.let { " · " + l.money(it) }.orEmpty())) }
                OutlinedButton({ p.answer(false) }, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(t("نەخێر", "No")) }
            }
        }
    }
}

// ---- who makes them -----------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PainterSheet(desk: Desk, onClose: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    val now = desk.choices.painter
    val all by produceState<List<Provider>>(emptyList()) { value = desk.keyed().filter { it.id in PAINTERS } }
    var p by remember { mutableStateOf<Provider?>(null) }
    var offers by remember { mutableStateOf<List<Offer>?>(null) }
    var error by remember { mutableStateOf<Trouble?>(null) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(true), sheetMaxWidth = WIDE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 20.dp), Arrangement.spacedBy(8.dp)) {
            Text(t("دروستکردنی وێنە", "Making pictures"), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
            val one = p
            if (one == null) {
                Option(t("خۆکار", "Automatic"), desk.painting(desk.choices.copy(painter = ""))?.let { (x, m) -> "${x.title(l)} · \u2068${m.substringAfterLast('/')}\u2069" } ?: t("هێشتا کلیلی هیچ کامیان دانەنراوە", "None of them has a key yet"), Icons.spark, now.isEmpty()) { desk.paintWith(""); onClose() }
                all.forEach { x -> Option(x.title(l), now.takeIf { it.substringBefore('|') == x.id }?.let { "\u2068${it.substringAfter('|')}\u2069" }.orEmpty(), Icons.key, now.substringBefore('|') == x.id) {
                    p = x; error = null
                    scope.launch { try { offers = desk.painters(x) } catch (e: Trouble) { error = e } }
                } }
                Option(t("دروستی مەکە", "Do not make any"), "", Icons.close, now == NOBODY) { desk.paintWith(NOBODY); onClose() }
                Small(t("OpenRouter، OpenAI، Gemini و xAI وێنە دروست دەکەن. پێش هەر وێنەیەک نرخ و دەقەکەت پیشان دەدرێت و بەبێ «بەڵێ»ی تۆ هیچ نانێردرێت. بڕین، ڕەنگ، نووسین و لێکدان لەسەر مۆبایلەکە خۆی دەکرێن و بێ بەرامبەرن.", "OpenRouter, OpenAI, Gemini and xAI make pictures. Before each one you see the price and the text, and nothing is sent without your yes. Cropping, colours, writing and joining are done on the phone itself and cost nothing."), Modifier.padding(14.dp))
            } else {
                Small(one.title(l), Modifier.padding(horizontal = 8.dp))
                val list = offers
                if (list != null) Models(list, now.takeIf { it.substringBefore('|') == one.id }?.substringAfter('|'), Modifier.heightIn(max = 520.dp)) { desk.paintWith("${one.id}|$it"); onClose() }
                else if (error != null) Text(error!!.title(l), Modifier.padding(8.dp), palette.error)
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(8.dp))
            }
        }
    }
}
