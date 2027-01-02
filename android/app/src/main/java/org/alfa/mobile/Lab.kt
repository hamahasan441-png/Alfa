package org.alfa.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

internal enum class Language(val id: String, val title: String, private vararg val names: String) {
    PYTHON("python", "Python", "py", "python", "python3"),
    JAVASCRIPT("javascript", "JavaScript", "js", "javascript", "node", "mjs", "cjs"),
    TYPESCRIPT("typescript", "TypeScript", "ts", "typescript", "mts", "cts"),
    /** A page is opened as a phone would show it. Its code is steps to take on it. */
    PAGE("page", "HTML", "html", "htm", "page");
    companion object {
        /** From the name on a code block, or the ending of a file. */
        fun of(name: String) = entries.find { name.trim().lowercase() in it.names }
        fun file(path: String) = of(path.substringAfterLast('.', ""))
    }
}

/** What to run: a file among files, or code of its own. */
internal class Program(
    val language: Language, val code: String? = null, val path: String = "", val files: Map<String, String> = emptyMap(),
    val input: String = "", val args: List<String> = emptyList(), val seconds: Int = 60
)

/** How a program ended. code is null when it did not come to an end of its own. */
internal class Ended(
    val code: Int?, val out: String, val millis: Long = 0, val late: Boolean = false, val trouble: String = "",
    val files: Map<String, String> = emptyMap(), val gone: List<String> = emptyList(), val skipped: List<String> = emptyList(),
    /** What it drew, or how the page looked, as JPEG. */
    val pictures: List<ByteArray> = emptyList()
)

/** Runs a program on copies of files. Blocks until it ends, its time is up, or halt. */
internal interface Lab { fun run(program: Program, halt: Halt, hear: (String) -> Unit = {}): Ended }

/** As many of the files as a run takes, those beside the program first, and how many were left out. */
internal fun copies(shelf: Shelf, near: String): Pair<Map<String, String>, Int> {
    val folder = near.substringBeforeLast('/', "")
    val out = LinkedHashMap<String, String>()
    var room = 8_000_000
    // Pictures, PDF and Word files come along as far as a phone carries them.
    var more = 24_000_000L
    var papers = 0
    var left = 0
    for (e in shelf.entries().sortedByDescending { it.path == near || folder.isNotEmpty() && it.path.startsWith("$folder/") }) {
        val paper = Paper.of(e.path) != null
        // What is neither text nor one of these stays behind.
        val text = if (if (paper) papers < 300 && more > 0 else out.size - papers < 3000 && room > 0) try { shelf.open(e) } catch (_: java.io.IOException) { null } else null
        when {
            text == null || text.length > room || text.weight > more -> left++
            text.isMark -> { more -= text.weight; papers++; out[e.path] = text }
            else -> { room -= text.length; out[e.path] = text }
        }
    }
    return out to left
}

/**
 * Python, JavaScript, TypeScript and whole pages, inside a WebView that nobody sees and that is made for one run.
 * The program works in the closed process Android gives to web pages: it has no network, none of
 * the app's storage, and only the copies of files that it is handed.
 */
internal class Engine(private val app: Context, private val papers: Papers = Papers(java.io.File(app.noBackupFilesDir, "papers"))) : Lab {
    private val main = Handler(Looper.getMainLooper())
    private val seats = Semaphore(2, true)

    override fun run(program: Program, halt: Halt, hear: (String) -> Unit): Ended {
        while (!seats.tryAcquire(100, TimeUnit.MILLISECONDS)) halt.check()
        try { return Room(program, hear).use(halt) } finally { seats.release() }
    }

    private inner class Room(private val program: Program, private val hear: (String) -> Unit) {
        private val heard = LinkedBlockingQueue<JsonObject>()
        private var web: WebView? = null
        private var port: WebMessagePort? = null
        private val page = program.language == Language.PAGE
        private var look: ByteArray? = null
        private fun trouble(say: String) { heard += JsonObject().apply { add("done", JsonObject().apply { addProperty("error", say) }) } }

        fun use(halt: Halt): Ended {
            main.post { try { open() } catch (e: Exception) { trouble("Android System WebView is missing or switched off on this phone.") } }
            val out = StringBuilder()
            val made = LinkedHashMap<String, java.io.ByteArrayOutputStream>()
            var from = System.nanoTime()
            var until = from + START * 1_000_000_000L
            var running = false
            try {
                while (true) {
                    halt.check()
                    val now = System.nanoTime()
                    if (now > until && page) main.post { web?.webViewRenderProcess?.terminate() }
                    if (now > until) return if (running) Ended(null, out.toString(), (now - from) / 1_000_000, late = true)
                        else Ended(null, out.toString(), trouble = "${program.language.title} did not start. Updating Android System WebView may help.")
                    val m = heard.poll(100, TimeUnit.MILLISECONDS) ?: continue
                    m.get("out")?.asString?.let { if (out.length < MOST) { out.append(it); hear(out.toString()) } }
                    if (m.has("started")) { running = true; from = System.nanoTime(); until = from + program.seconds * 1_000_000_000L }
                    m.getAsJsonObject("paper")?.let { p -> made.getOrPut(p.get("name").asString) { java.io.ByteArrayOutputStream(p.get("size").asInt.coerceIn(0, Papers.MOST + 1)) }.write(Base64.getDecoder().decode(p.get("data").asString)) }
                    val end = m.getAsJsonObject("done") ?: continue
                    val say = end.get("error")?.asString.orEmpty()
                    fun names(key: String) = end.getAsJsonArray(key)?.map { it.asString }.orEmpty()
                    val lost = mutableListOf<String>()
                    // A figure that was only shown is a picture of this run, not a file it wrote.
                    val files = made.filterKeys { it !in names("shown") }.mapNotNull { (name, b) -> Paper.of(name)?.let { papers.keep(b.toByteArray(), it) }?.let { name to it } ?: run { lost += name; null } }.toMap()
                    return Ended(
                        if (say.isEmpty()) end.get("code").asInt else null, out.toString(), (System.nanoTime() - from) / 1_000_000, trouble = say,
                        files = end.getAsJsonObject("files")?.entrySet()?.associate { it.key to it.value.asString }.orEmpty() + files, gone = names("gone"), skipped = names("skipped") + lost,
                        pictures = listOfNotNull(look) + names("pictures").mapNotNull { n -> made[n]?.let { jpeg(it.toByteArray()) } }
                    )
                }
            } finally { main.post(::close) }
        }

        private fun order() = JsonObject().apply {
            addProperty("language", program.language.id)
            program.code?.let { addProperty("code", it) }
            addProperty("path", program.path)
            addProperty("input", program.input)
            add("args", Gson().toJsonTree(program.args))
            if (page) addProperty("wait", 1200) else {
                add("files", Gson().toJsonTree(program.files.filterValues { !it.isMark }))
                add("papers", Gson().toJsonTree(program.files.filterValues { it.isMark }.mapValues { papers.file(it.value).name }))
            }
        }.toString()

        @SuppressLint("SetJavaScriptEnabled")
        private fun open() {
            val view = WebView(app)
            web = view
            view.settings.apply {
                javaScriptEnabled = true
                blockNetworkLoads = true
                allowFileAccess = false
                allowContentAccess = false
                safeBrowsingEnabled = false
                setGeolocationEnabled(false)
            }
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) = if (page) show(app, request.url, program.files, papers) else serve(app, request.url) { name -> program.files.values.find { it.isMark && it.startsWith("\u0000$name ") }?.let(papers::file) }
                override fun onPageFinished(view: WebView, url: String) { if (port == null && web != null) talk(view) }
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    // Too much memory ends the web process, not the app.
                    trouble("The phone ended the program. It may have used too much memory.")
                    close()
                    return true
                }
            }
            val metrics = app.resources.displayMetrics
            val wide = (412 * metrics.density).toInt()
            val high = (860 * metrics.density).toInt()
            view.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(high, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, wide, high)
            view.loadUrl(if (page) Uri.parse(SITE).buildUpon().path(program.path).build().toString() else "$PLACE/index.html")
        }

        private fun talk(view: WebView) {
            val (mine, its) = view.createWebMessageChannel()
            port = mine
            mine.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                override fun onMessage(port: WebMessagePort, message: WebMessage) {
                    val o = runCatching { JsonParser.parseString(message.data).asJsonObject }.getOrNull() ?: return
                    if (o.has("ready")) { port.postMessage(WebMessage(order())); return }
                    if (o.getAsJsonObject("done")?.has("look") == true) look = runCatching { jpeg(view) }.getOrNull()
                    heard += o
                }
            }, main)
            view.postWebMessage(WebMessage("begin", arrayOf(its)), Uri.parse(if (page) SITE else PLACE))
        }

        private fun close() {
            runCatching { port?.postMessage(WebMessage("{\"stop\":true}")) }
            runCatching { port?.close() }
            port = null
            web?.destroy()
            web = null
        }
    }

    companion object {
        private const val START = 60
        /** In every reason why nothing at all can run on this phone. */
        const val BROKEN = "Android System WebView"
        private const val MOST = 300_000
        /** A reserved name that no server can have. Everything under it comes out of the app. */
        const val PLACE = "https://run.alfa.invalid"
        private val TYPES = mapOf("html" to "text/html", "js" to "text/javascript", "mjs" to "text/javascript", "wasm" to "application/wasm", "zip" to "application/zip", "json" to "application/json", "py" to "text/x-python", "whl" to "application/zip", "css" to "text/css", "svg" to "image/svg+xml", "txt" to "text/plain", "csv" to "text/csv", "xml" to "text/xml")
        private val PARTS = setOf("index.html", "host.js", "work.js", "node.js", "wrap.py", "ts/internal.js")
        private val LIBRARY = Regex("py/[A-Za-z0-9_.-]+")
        private const val SITE = "https://page.alfa.invalid"
        private const val FIRST = "/_alfa_/page.js"
        private const val OPEN = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:; form-action 'none'; base-uri 'none'"
        const val RULES = "default-src 'none'; script-src 'self' blob: 'unsafe-eval' 'wasm-unsafe-eval'; worker-src 'self' blob:; connect-src 'self'; base-uri 'none'; form-action 'none'"

        /** given: a file of this run that is not text, by its own name. */
        fun serve(app: Context, url: Uri, given: (String) -> java.io.File? = { null }): WebResourceResponse {
            val name = url.path.orEmpty().removePrefix("/")
            if (url.scheme == "https" && url.authority == Uri.parse(PLACE).authority && name.startsWith("papers/")) return given(name.removePrefix("papers/"))?.let { give("a.zip", it.inputStream(), RULES) } ?: shut(404)
            if (url.scheme != "https" || url.authority != Uri.parse(PLACE).authority || name !in PARTS && !LIBRARY.matches(name)) return shut(403)
            return try { give(name, app.assets.open("run/$name"), RULES) } catch (_: java.io.IOException) { shut(404) }
        }
        /** A page sees the project's files as if a server gave them, and nothing else. */
        private fun show(app: Context, url: Uri, files: Map<String, String>, papers: Papers): WebResourceResponse {
            val name = url.path.orEmpty().removePrefix("/")
            if (url.scheme != "https" || url.authority != Uri.parse(SITE).authority) return shut(403)
            if (url.path == FIRST) return give(name, app.assets.open("run/page.js"), OPEN)
            val text = files[name] ?: files[name.trimEnd('/') + "/index.html"] ?: return shut(404)
            text.paper?.let { return give(name, papers.file(text).inputStream(), OPEN, it.mime) }
            val html = Language.file(name) == Language.PAGE || name !in files
            return give(if (html) "a.html" else name, (if (html) first(text, "<script src=\"$FIRST\"></script>") else text).byteInputStream(), OPEN)
        }
        private fun give(name: String, body: java.io.InputStream, rules: String, type: String = TYPES[name.substringAfterLast('.')] ?: "text/plain"): WebResourceResponse {
            return WebResourceResponse(type, if (type.startsWith("text/")) "utf-8" else null, 200, "OK", mapOf("Content-Security-Policy" to rules, "Cache-Control" to "no-store"), body)
        }
        private fun shut(code: Int) = WebResourceResponse("text/plain", "utf-8", code, "Closed", emptyMap(), "".byteInputStream())

        private fun jpeg(view: View): ByteArray {
            val bitmap = Bitmap.createBitmap(824, 824 * view.height / view.width, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).apply { drawColor(Color.WHITE); scale(824f / view.width, 824f / view.width); view.draw(this) }
            return bytes(bitmap)
        }
    }
}

/** Providers take JPEG, so what was see-through becomes white. */
internal fun jpeg(data: ByteArray): ByteArray? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, size)
    val long = maxOf(size.outWidth, size.outHeight)
    if (long <= 0) return null
    val b = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(maxOf(1, long / 1280)) }) ?: return null
    val by = minOf(1f, 1280f / maxOf(b.width, b.height))
    val out = Bitmap.createBitmap(maxOf(1, (b.width * by).toInt()), maxOf(1, (b.height * by).toInt()), Bitmap.Config.ARGB_8888)
    Canvas(out).apply { drawColor(Color.WHITE); scale(by, by); drawBitmap(b, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) }
    return bytes(out)
}
private fun bytes(b: Bitmap) = java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
