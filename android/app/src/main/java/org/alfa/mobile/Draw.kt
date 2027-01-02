package org.alfa.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role as Kind
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.alfa.mobile.trading.Bar
import org.alfa.mobile.trading.Fill
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10

/** What an answer writes as text and the app shows as a drawing. size: of the letters, in dp. */
internal data class Sketch(val kind: Kind, val text: String, val dark: Boolean, val size: Float = 16f) {
    enum class Kind { DIAGRAM, BLOCK, INLINE }
}
/** width and height in dp. trouble: why it could not be drawn, in the words of the library. */
internal class Drawn(val file: File?, val width: Float = 0f, val height: Float = 0f, val trouble: String = "")
internal interface Pen { suspend fun draw(s: Sketch): Drawn }
internal val LocalPen = staticCompositionLocalOf<Pen?> { null }

internal const val DRAW = "https://draw.alfa.invalid"
/** Its own scripts, styles and fonts, and nothing from anywhere else. */
internal const val DRAW_RULES = "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; font-src 'self'; img-src data:; base-uri 'none'; form-action 'none'"
private val PARTS = Regex("index\\.html|draw\\.js|mermaid\\.min\\.js|charts\\.js|katex/katex\\.min\\.(js|css)|katex/fonts/[A-Za-z0-9_-]+\\.woff2")

@SuppressLint("ResourceType") // A font is a file like any other, and is read as one here.
private fun part(app: Context, url: Uri): WebResourceResponse {
    fun shut(code: Int) = WebResourceResponse("text/plain", "utf-8", code, "Closed", emptyMap(), "".byteInputStream())
    val name = url.path.orEmpty().removePrefix("/")
    if (url.scheme != "https" || url.authority != Uri.parse(DRAW).authority) return shut(403)
    val body = try { if (name == "vazirmatn.ttf") app.resources.openRawResource(R.font.vazirmatn) else if (PARTS.matches(name)) app.assets.open("draw/$name") else return shut(404) } catch (_: IOException) { return shut(404) }
    val type = when (name.substringAfterLast('.')) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; "ttf" -> "font/ttf"; else -> "font/woff2" }
    return WebResourceResponse(type, if (type.startsWith("text/")) "utf-8" else null, 200, "OK", mapOf("Content-Security-Policy" to DRAW_RULES), body)
}

internal fun Palette.forPage() = JsonObject().apply {
    for ((name, c) in listOf("sheet" to sheet, "soft" to soft, "mint" to mint, "line" to line, "ink" to ink, "muted" to muted, "accent" to accent, "error" to error)) addProperty(name, "#%06X".format(c.toArgb() and 0xFFFFFF))
}

/** The page that draws, shut in like every other page here. hear: what it says, once it is ready and after each job. */
@SuppressLint("SetJavaScriptEnabled")
private fun drawingPage(context: Context, gone: () -> Unit, hear: (WebMessagePort, JsonObject) -> Unit) = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.blockNetworkLoads = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.setGeolocationEnabled(false)
    settings.textZoom = 100
    setBackgroundColor(android.graphics.Color.TRANSPARENT)
    webViewClient = object : WebViewClient() {
        private var port: WebMessagePort? = null
        // The mark on the candles leads to the site of those who made that chart; it opens outside.
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.hasGesture() && request.url.scheme == "https" && request.url.host == "www.tradingview.com") runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, request.url)) }
            return true
        }
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = if (request.url.scheme == "data") null else part(context.applicationContext, request.url)
        override fun onPageFinished(view: WebView, url: String) {
            if (port != null) return
            val (mine, its) = view.createWebMessageChannel()
            port = mine
            mine.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) { runCatching { JsonParser.parseString(message.data).asJsonObject }.getOrNull()?.let { hear(port, it) } }
            }, Handler(Looper.getMainLooper()))
            view.postWebMessage(WebMessage("begin", arrayOf(its)), Uri.parse(DRAW))
        }
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) = true.also { (view.parent as? android.view.ViewGroup)?.removeView(view); gone() }
    }
    loadUrl("$DRAW/index.html")
}

/** Draws in a page that nobody sees and keeps the picture. The page goes when there is nothing to draw for a while. */
internal class PagePen(private val app: Context, private val colors: (Boolean) -> Palette) : Pen {
    private val turn = Mutex()
    private val folder = File(app.cacheDir, "drawn")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val drawn = object : LinkedHashMap<String, Drawn>(32, 0.75f, true) { override fun removeEldestEntry(e: Map.Entry<String, Drawn>) = size > 200 }
    private var web: WebView? = null
    private var port: WebMessagePort? = null
    private var waiting: CompletableDeferred<JsonObject>? = null
    private var rest: kotlinx.coroutines.Job? = null

    override suspend fun draw(s: Sketch): Drawn = withContext(Dispatchers.Main.immediate) {
        if (s.text.isBlank() || s.text.length > 30_000) return@withContext Drawn(null, trouble = "It is empty or too long.")
        val key = MessageDigest.getInstance("SHA-256").digest("$s ${app.resources.displayMetrics.density}".toByteArray()).joinToString("") { "%02x".format(it) }.take(40)
        // A picture that the phone cleared away is drawn again.
        drawn[key]?.takeIf { it.file?.isFile != false }?.let { return@withContext it }
        turn.withLock {
            drawn[key]?.takeIf { it.file?.isFile != false }?.let { return@withLock it }
            rest?.cancel()
            try { make(s, key).also { drawn[key] = it } }
            // A page that hangs is not asked again.
            catch (_: TimeoutCancellationException) { close(); Drawn(null, trouble = "It took too long.") }
            catch (e: CancellationException) { close(); throw e }
            catch (_: Exception) { close(); Drawn(null, trouble = "Android System WebView is missing or ended.") }
            finally { rest = scope.launch { delay(30_000); close() } }
        }
    }

    private suspend fun make(s: Sketch, key: String): Drawn {
        val density = app.resources.displayMetrics.density
        fun px(v: Float) = ceil(v * density).toInt()
        suspend fun ask(begin: () -> Unit): JsonObject { val w = CompletableDeferred<JsonObject>(); waiting = w; begin(); return withTimeout(20_000) { w.await() } }
        if (web == null) ask {
            web = drawingPage(app, { web = null; port = null; waiting?.completeExceptionally(IOException("gone")) }) { p, o -> port = p; waiting?.complete(o) }
        }
        val view = checkNotNull(web)
        fun lay(w: Int, h: Int) { view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); view.layout(0, 0, w, h) }
        lay(px(720f), px(720f))
        val diagram = s.kind == Sketch.Kind.DIAGRAM
        val p = colors(s.dark)
        val got = ask {
            checkNotNull(port).postMessage(WebMessage(JsonObject().apply {
                addProperty("id", key); addProperty("kind", s.kind.name.lowercase()); addProperty("text", s.text); addProperty("dark", s.dark); addProperty("size", s.size)
                add("colors", p.forPage()); addProperty("most", floor(MOST / density))
            }.toString()))
        }
        if (!got.get("ok").asBoolean) return Drawn(null, trouble = got.word("error"))
        val scale = got.get("scale").asFloat
        val w = got.get("width").asFloat; val h = got.get("height").asFloat
        val margin = if (diagram) px(10f) else 0
        if (w < 1 || h < 1) return Drawn(null, trouble = "There is nothing in it.")
        lay(px(w), px(h))
        val bitmap = Bitmap.createBitmap(px(w) + 2 * margin, px(h) + 2 * margin, Bitmap.Config.ARGB_8888)
        // The page answers before the phone has painted it. An empty picture is taken again.
        for (i in 1..20) {
            val painted = CompletableDeferred<Unit>()
            view.postVisualStateCallback(i.toLong(), object : WebView.VisualStateCallback() { override fun onComplete(id: Long) { painted.complete(Unit) } })
            withTimeoutOrNull(300) { painted.await() }
            bitmap.eraseColor(0)
            Canvas(bitmap).apply { translate(margin.toFloat(), margin.toFloat()); view.draw(this) }
            if (withContext(Dispatchers.Default) { seen(bitmap) }) {
                val out = if (!diagram) bitmap else Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(p.sheet.toArgb()); drawBitmap(bitmap, 0f, 0f, null) } }
                val file = File(folder, "$key.png")
                withContext(Dispatchers.IO) {
                    folder.mkdirs()
                    folder.listFiles()?.takeIf { it.size > 300 }?.sortedBy { it.lastModified() }?.take(100)?.forEach { it.delete() }
                    file.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                return Drawn(file, out.width / density / scale, out.height / density / scale)
            }
            delay(50)
        }
        return Drawn(null, trouble = "The phone did not draw it.")
    }

    private fun seen(b: Bitmap): Boolean { val row = IntArray(b.width); return (0 until b.height).any { y -> b.getPixels(row, 0, b.width, 0, y, b.width, 1); row.any { it != 0 } } }
    private fun close() { runCatching { port?.close() }; port = null; web?.destroy(); web = null; waiting = null }

    private companion object { const val MOST = 4000f }
}

/** null while it is being drawn. */
@Composable
internal fun rememberDrawn(s: Sketch?): Pair<Drawn, ImageBitmap?>? {
    val pen = LocalPen.current
    return produceState<Pair<Drawn, ImageBitmap?>?>(null, s, pen) {
        value = null
        if (s != null && pen != null) value = pen.draw(s).let { d -> d to withContext(Dispatchers.IO) { d.file?.let { runCatching { android.graphics.BitmapFactory.decodeFile(it.path).asImageBitmap() }.getOrNull() } } }
    }.value
}

/** A diagram, or a formula on a line of its own. What cannot be drawn is shown as it was written. */
@Composable
internal fun DrawnBox(code: Md.Code) {
    val diagram = code.lang.lowercase() == "mermaid"
    var raw by remember { mutableStateOf(false) }
    val got = rememberDrawn(Sketch(if (diagram) Sketch.Kind.DIAGRAM else Sketch.Kind.BLOCK, code.text, palette.dark, if (diagram) 16f else 18f * LocalDensity.current.fontScale))
    val image = got?.second
    val copy = rememberCopy()
    if (got != null && image == null || raw) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CodeBox(code, drawn = true)
            if (raw) TextButton({ raw = false }) { Text(t("پیشاندانی وێنە", "Show the drawing")) }
            else Small(t("ئەمە نەکێشرا، بۆیە دەقەکەی پیشان دەدرێت.", "This could not be drawn, so its text is shown."))
        }
        return
    }
    val d = got?.first
    if (!diagram) {
        if (image == null || d == null) Box(Modifier.fillMaxWidth().height(40.dp))
        else CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).clickable(onClickLabel = t("لەبەرگرتنەوەی هاوکێشە", "Copy the formula"), role = Kind.Button) { copy(code.text) }.padding(vertical = 4.dp)) { Image(image, code.text, Modifier.size(d.width.dp, d.height.dp).testTag("formula")) }
        }
        return
    }
    val over = LocalOver.current
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(palette.sheet).border(1.dp, palette.line, shape)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(t("دیاگرام", "Diagram"), Modifier.weight(1f), palette.muted, style = MaterialTheme.typography.labelSmall)
            Plain(Icons.code, t("دەقی دیاگرامەکە", "Text of the diagram"), color = palette.muted, size = 40.dp) { raw = true }
            Plain(Icons.copy, t("لەبەرگرتنەوەی کۆد", "Copy code"), color = palette.muted, size = 40.dp) { copy(code.text) }
        }
        if (image == null || d == null) Box(Modifier.fillMaxWidth().height(120.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), palette.accent, 2.dp) }
        else Box(Modifier.fillMaxWidth().clickable(onClickLabel = t("بینین", "View"), role = Kind.Button) { d.file?.let { over.show(listOf(it), 0, null) } }.padding(bottom = 8.dp), Alignment.Center) {
            Image(image, t("دیاگرام", "Diagram"), Modifier.widthIn(max = d.width.dp).heightIn(max = 520.dp).aspectRatio(d.width / d.height, d.height > 520).testTag("diagram"), contentScale = ContentScale.Fit)
        }
    }
}

// ---- candles over the whole screen ------------------------------------------------

private val LINES = listOf(20 to "#E0A100", 50 to "#3B7DD8", 200 to "#9B59B6")

/** What the page needs for the candles. Marks stand where a trade began and ended, in the order of time. */
internal fun candles(bars: List<Bar>, trades: List<Fill>, lines: Set<Int>, colors: JsonObject): JsonObject {
    val window = bars.takeLast(200)
    val range = (window.maxOf { it.high } - window.minOf { it.low }).takeIf { it > 0 } ?: bars.last().close.coerceAtLeast(1e-8)
    fun at(i: Int) = bars[i].time / 1000
    val marks = trades.flatMap { f ->
        val pct = f.side * (f.exit / f.entry - 1) * 100
        listOf(Triple(at(f.entryIndex), if (f.side > 0) "long" else "short", ""), Triple(at(f.exitIndex), "out", (if (pct < 0) "-" else "+") + "%.1f%%".format(java.util.Locale.ROOT, abs(pct))))
    }.sortedBy { it.first }
    return JsonObject().apply {
        addProperty("id", "candles"); addProperty("kind", "candles"); add("colors", colors)
        addProperty("step", if (bars.size > 1) (bars[1].time - bars[0].time) / 1000 else 3600)
        addProperty("digits", (3 - floor(log10(range)).toInt()).coerceIn(2, 9))
        add("bars", Gson().toJsonTree(bars.map { listOf<Number>(it.time / 1000, it.open, it.high, it.low, it.close, it.volume) }))
        add("lines", Gson().toJsonTree(LINES.filter { it.first in lines }.map { listOf<Any>(it.first, it.second) }))
        add("marks", Gson().toJsonTree(marks.map { listOf<Any>(it.first, it.second, it.third) }))
    }
}

/** TradingView's open chart: drag, pinch, and press long for the exact prices. */
@Composable
internal fun BigChart(bars: List<Bar>, trades: List<Fill>, onClose: () -> Unit) {
    var lines by remember { mutableStateOf(setOf(20, 50)) }
    var gone by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf<WebMessagePort?>(null) }
    val colors = palette.forPage()
    LaunchedEffect(port, lines, bars, trades, palette.dark) { port?.let { p -> val job = withContext(Dispatchers.Default) { candles(bars, trades, lines, colors).toString() }; runCatching { p.postMessage(WebMessage(job)) } } }
    Whole(onClose) {
        BackHandler(onBack = onClose)
        Surface(Modifier.fillMaxSize(), color = palette.sheet, contentColor = palette.ink) {
            Column(Modifier.systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Plain(Icons.close, t("داخستن", "Close"), onClick = onClose)
                    Text(t("چارت", "Chart"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    for ((n, c) in LINES) if (bars.size > n) FilterChip(n in lines, { lines = if (n in lines) lines - n else lines + n }, { Text("SMA $n", style = MaterialTheme.typography.labelSmall) }, Modifier.testTag("line-$n"),
                        leadingIcon = { Box(Modifier.size(8.dp).background(androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(c)), RoundedCornerShape(4.dp))) })
                }
                if (gone) Small(t("چارتەکە نەکرایەوە. نوێکردنەوەی Android System WebView لەوانەیە چاکی بکات.", "The chart did not open. Updating Android System WebView may help."), Modifier.padding(16.dp), palette.error)
                else CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    AndroidView({ c -> try { drawingPage(c, { gone = true; port = null }) { p, o -> if (o.has("ready")) port = p else if (o.get("ok")?.asBoolean == false) gone = true } } catch (_: Exception) { gone = true; View(c) } },
                        Modifier.weight(1f).fillMaxWidth().testTag("big-chart"), onRelease = { port = null; (it as? WebView)?.destroy() })
                }
            }
        }
    }
}
