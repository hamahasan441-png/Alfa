package org.alfa.mobile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** What the phone itself does with pages: it draws them, and shows those of a PDF. */
internal interface Press {
    val printer: Printer
    /** Width and height of each page in points, as it is seen. */
    fun sizes(pdf: File): List<Pair<Float, Float>>
    /** Pages by number from 0, as JPEG with a long side of long. */
    fun shots(pdf: File, pages: List<Int>, long: Int = 2000): List<ByteArray>
    fun pdf(p: Printed): ByteArray
    fun shot(picture: ByteArray): Shot
    /** Upright and in a form that Word knows. */
    fun plain(picture: ByteArray): ByteArray
}

internal class AndroidPress(context: Context) : Press {
    override val printer by lazy { Printer(context) }

    private fun <T> open(pdf: File, use: (PdfRenderer) -> T): T = synchronized(ONE) {
        try { ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { f -> PdfRenderer(f).use(use) } }
        catch (_: SecurityException) { throw Refuse("The PDF is locked with a password. Nothing was done.") }
        catch (_: java.io.IOException) { throw Refuse("The phone cannot open this PDF. It may be damaged. Nothing was done.") }
    }
    override fun sizes(pdf: File) = open(pdf) { r -> (0 until r.pageCount).map { i -> r.openPage(i).use { it.width.toFloat() to it.height.toFloat() } } }
    override fun shots(pdf: File, pages: List<Int>, long: Int) = open(pdf) { r -> pages.map { i -> r.openPage(i).use { draw(it, long) }.let { b -> ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() } } }

    override fun pdf(p: Printed): ByteArray = PdfDocument().run {
        try {
            p.pages.forEachIndexed { i, draw ->
                val (w, h) = p.size(i)
                val page = startPage(PdfDocument.PageInfo.Builder(ceil(w).toInt().coerceAtLeast(1), ceil(h).toInt().coerceAtLeast(1), i + 1).create())
                page.canvas.scale(ceil(w) / w, ceil(h) / h)
                draw(page.canvas)
                finishPage(page)
            }
            ByteArrayOutputStream().also { writeTo(it) }.toByteArray()
        } finally { close() }
    }
    override fun shot(picture: ByteArray): Shot {
        var size = 0 to 0
        // The first look also shows that it can be read at all.
        decode(picture, 64) { size = it }
        return Shot(size.first, size.second) { decode(picture, it) {} }
    }
    override fun plain(picture: ByteArray): ByteArray {
        val b = decode(picture, STORED) {}
        return ByteArrayOutputStream().also { if (b.hasAlpha()) b.compress(Bitmap.CompressFormat.PNG, 100, it) else b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
    private fun decode(picture: ByteArray, long: Int, size: (Pair<Int, Int>) -> Unit): Bitmap = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(picture))) { d, info, _ ->
            size(info.size.width to info.size.height)
            val most = max(info.size.width, info.size.height)
            if (most > long) d.setTargetSize(max(1, (info.size.width.toLong() * long / most).toInt()), max(1, (info.size.height.toLong() * long / most).toInt()))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (_: java.io.IOException) { throw Refuse("A picture could not be read. Nothing was done.") }

    companion object {
        /** Android shows the pages of one PDF at a time. */
        private val ONE = Any()
        fun draw(page: PdfRenderer.Page, long: Int): Bitmap {
            val by = long.toFloat() / max(page.width, page.height).coerceAtLeast(1)
            val b = Bitmap.createBitmap((page.width * by).roundToInt().coerceAtLeast(1), (page.height * by).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            b.eraseColor(Color.WHITE)
            page.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return b
        }
        /** For the screen: how many pages there are and how each looks, one after another. */
        fun count(pdf: File) = synchronized(ONE) { ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { f -> PdfRenderer(f).use { it.pageCount } } }
        fun page(pdf: File, i: Int, long: Int) = synchronized(ONE) { ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { f -> PdfRenderer(f).use { r -> r.openPage(i).use { draw(it, long) } } } }
    }
}

/** What is known of a PDF or Word file, and its text. */
internal class Said(val o: JsonObject) {
    fun int(key: String) = o.get(key)?.asInt ?: 0
    fun text(key: String) = o.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    fun list(key: String) = (o.get(key) as? JsonArray)?.toList().orEmpty()
}

/** Reads, makes and changes PDF and Word files, with programs of the app's own in the same closed place where programs of a chat run. */
internal class Office(val papers: Papers, private val lab: Lab, val press: Press, private val asset: (String) -> String) {
    private fun ask(kind: Paper, job: JsonObject, files: Map<String, String>, halt: Halt): Pair<Said, String?> {
        val word = kind == Paper.WORD
        val more = if (word) mapOf("job.json" to "$job") else mapOf("job.json" to "$job", "letters.txt" to asset("run/letters.txt"))
        val end = lab.run(Program(Language.PYTHON, asset("run/paper.py") + "\n\n" + asset(if (word) "run/word.py" else "run/pdf.py"), files = files + more, seconds = 240), halt)
        val said = end.files["said.json"]?.let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() }
        if (said == null) throw Refuse(when {
            end.late -> "The file is too large to be handled on this phone in time. Nothing was done."
            end.trouble.isNotEmpty() -> "The file could not be handled: ${end.trouble} Nothing was done."
            else -> "The file could not be handled: ${end.out.trim().lines().lastOrNull().orEmpty().take(300)} It may be damaged or hold something unusual. Nothing was done."
        })
        said.get("refuse")?.asString?.let { throw Refuse("$it Nothing was done.") }
        return Said(said) to end.files["out.${kind.ending}"]
    }
    private fun job(what: String, vararg all: Pair<String, Any?>) = JsonObject().apply {
        addProperty("do", what)
        all.forEach { (k, v) -> when (v) { null -> Unit; is Number -> addProperty(k, v); is Boolean -> addProperty(k, v); is com.google.gson.JsonElement -> add(k, v); else -> addProperty(k, "$v") } }
    }
    private fun made(r: Pair<Said, String?>) = r.second ?: throw Refuse("The new file is larger than ${size(Papers.MOST.toLong())}. Nothing was done.")

    fun pdf(mark: String, from: Int, room: Int, halt: Halt) = ask(Paper.PDF, job("read_pdf", "file" to "in.pdf", "from" to from, "room" to room), mapOf("in.pdf" to mark), halt).first
    private val faces = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** The same PDF with what stands in its form and on its notes drawn into the pages, which Android leaves out. Only for looking at. */
    fun face(mark: String, halt: Halt): String = faces[mark] ?: run {
        val raw = String(papers.bytes(mark), Charsets.ISO_8859_1)
        // Packed parts hide whether it has any.
        val may = listOf("/Widget", "/AP", "/ObjStm").any { it in raw }
        (if (!may) mark else try { ask(Paper.PDF, job("flat", "file" to "in.pdf"), mapOf("in.pdf" to mark), halt).second ?: mark } catch (_: Refuse) { mark }).also { faces[mark] = it }
    }
    /** pictures: numbers of the pictures in it that are wanted as well, by the names in left. */
    fun word(mark: String, from: Int, room: Int, halt: Halt, pictures: String? = null, most: Int = 4): Pair<Said, List<ByteArray>> {
        val end = lab.run(Program(Language.PYTHON, asset("run/paper.py") + "\n\n" + asset("run/word.py"), files = mapOf("in.docx" to mark, "job.json" to "${job("read_word", "file" to "in.docx", "from" to from, "room" to room, "pictures" to pictures, "most" to most)}"), seconds = 240), halt)
        val said = end.files["said.json"]?.let { runCatching { JsonParser.parseString(it).asJsonObject }.getOrNull() } ?: throw Refuse("The Word file could not be read: ${end.trouble.ifEmpty { end.out.trim().lines().lastOrNull().orEmpty().take(300) }}")
        said.get("refuse")?.asString?.let { throw Refuse(it) }
        return Said(said).let { s -> s to s.list("left").mapNotNull { n -> end.files[n.asString]?.takeIf { it.isMark }?.let(papers::bytes) } }
    }

    // ---- making -----------------------------------------------------------------------

    fun make(kind: Paper, text: String, page: Page, paper: String, lying: Boolean, picture: (String) -> ByteArray, halt: Halt): String {
        val leaves = leaves(text)
        if (leaves.isEmpty()) throw Refuse("There is nothing to write. Give text, or from with a file that has some. Nothing was done.")
        if (kind == Paper.PDF) {
            val shots = HashMap<String, Shot>()
            val printed = press.printer.lay(leaves, page) { n -> shots.getOrPut(n) { press.shot(picture(n)) } }
            halt.check()
            val title = leaves.firstNotNullOfOrNull { ((it as? Leaf.Part)?.md as? Md.Head)?.text }?.let { t -> bits(t).joinToString("") { it.text } }
            return made(ask(kind, job("finish", "file" to "in.pdf", "title" to title, "links" to JsonArray().apply { printed.links.forEach { a -> add(JsonObject().apply {
                addProperty("page", a.page); addProperty("left", a.box.left); addProperty("top", a.box.top); addProperty("right", a.box.right); addProperty("bottom", a.box.bottom); addProperty("url", a.url) }) } }), mapOf("in.pdf" to kept(press.pdf(printed))), halt))
        }
        val (blocks, files) = blocks(leaves, picture)
        return made(ask(kind, job("make_word", "blocks" to blocks, "paper" to paper.lowercase().ifEmpty { "a4" }, "wide" to lying, "size" to page.size, "head" to page.head, "numbers" to page.numbers), files, halt))
    }
    private fun kept(pdf: ByteArray) = papers.keep(pdf, Paper.PDF) ?: throw Refuse("The file would be larger than ${size(Papers.MOST.toLong())}. Use fewer or smaller pictures. Nothing was done.")
    private fun blocks(leaves: List<Leaf>, picture: (String) -> ByteArray): Pair<JsonArray, Map<String, String>> {
        val names = LinkedHashMap<String, String>(); val files = LinkedHashMap<String, String>()
        leaves.filterIsInstance<Leaf.Shot>().forEach { s -> if (s.name !in names) {
            val b = press.plain(picture(s.name))
            val kind = if (isPng(b)) Paper.PNG else Paper.JPG
            val name = "p${names.size + 1}.${kind.ending}"
            names[s.name] = name; files[name] = papers.keep(b, kind) ?: throw Refuse("The picture ${s.name} is too large. Nothing was done.")
        } }
        return leaves.json(names) to files
    }

    // ---- changing ---------------------------------------------------------------------

    /** The new file, what was done, and for a PDF the numbers of the pages to look at. */
    fun edit(mark: String, steps: List<JsonObject>, picture: (String) -> ByteArray, paper: (String) -> String, halt: Halt): Triple<String, String, List<Int>> =
        if (mark.paper == Paper.WORD) editWord(mark, steps, picture, halt) else editPdf(mark, steps, picture, paper, halt)

    private fun editWord(mark: String, steps: List<JsonObject>, picture: (String) -> ByteArray, halt: Halt): Triple<String, String, List<Int>> {
        val files = LinkedHashMap<String, String>()
        fun spans(text: String) = JsonArray().also { all -> Leaf.Part(Md.Words(text)).let { listOf<Leaf>(it).json(emptyMap()) }[0].asJsonObject.getAsJsonArray("spans").forEach(all::add) }
        val todo = JsonArray().apply { steps.forEachIndexed { i, s ->
            val out = JsonObject().apply { listOf("do", "at", "old", "new", "all", "row", "column").forEach { k -> s.get(k)?.takeIf { it.isJsonPrimitive }?.let { add(k, it) } } }
            when (val what = s.word("do")) {
                "replace" -> { if (s.word("old").isEmpty()) throw Refuse("Step ${i + 1}: old is empty. Nothing was done."); out.addProperty("old", s.get("old").asString); out.addProperty("new", s.get("new")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()) }
                "set", "insert" -> {
                    val (b, more) = blocks(leaves(s.word("text")), picture)
                    if (b.isEmpty) throw Refuse("Step ${i + 1}: $what needs text. To take a part out use remove. Nothing was done.")
                    // Each step has pictures of its own.
                    b.forEach { x -> x.asJsonObject.let { o -> if (o.has("file")) o.addProperty("file", "s$i${o.get("file").asString}") } }
                    more.forEach { (n, m) -> files["s$i$n"] = m }
                    out.add("blocks", b)
                }
                "cell" -> out.add("spans", spans(s.word("text")))
                "row" -> out.add("cells", JsonArray().apply { (s.get("cells") as? JsonArray)?.forEach { add(spans(if (it.isJsonPrimitive) it.asString else "")) } })
                "remove" -> Unit
                else -> throw Refuse("Step ${i + 1}: for a Word file do is replace, set, insert, remove, cell or row, not \"$what\". Nothing was done.")
            }
            add(out)
        } }
        val r = ask(Paper.WORD, job("edit_word", "file" to "in.docx", "steps" to todo), files + ("in.docx" to mark), halt)
        return Triple(made(r), r.first.list("told").joinToString("; ") { it.asString } + ". It has ${r.first.int("blocks")} parts now.", emptyList())
    }

    private fun editPdf(mark: String, steps: List<JsonObject>, picture: (String) -> ByteArray, paper: (String) -> String, halt: Halt): Triple<String, String, List<Int>> {
        fun sort(s: JsonObject) = when (s.word("do")) { "pages", "remove", "turn", "add" -> 1; "fill" -> 2; "write", "cover", "picture", "number", "watermark" -> 3
            else -> throw Refuse("For a PDF do is pages, remove, turn, add, fill, write, cover, picture, number or watermark, not \"${s.word("do")}\". Nothing was done.") }
        // Steps of one sort that follow each other are done together.
        val groups = mutableListOf<MutableList<JsonObject>>()
        steps.forEach { s -> if (groups.isEmpty() || sort(groups.last()[0]) != sort(s)) groups += mutableListOf(s) else groups.last() += s }
        val shots = HashMap<String, Shot>()
        val seen = sortedSetOf<Int>()
        var now = mark
        for (g in groups) {
            halt.check()
            when (sort(g[0])) {
                1 -> {
                    val files = linkedMapOf("in.pdf" to now)
                    val all = JsonArray().apply { g.forEachIndexed { i, s -> add(s.deepCopy().apply { if (s.word("do") == "add") {
                        val other = paper(s.word("from"))
                        if (other.paper != Paper.PDF) throw Refuse("add takes its pages from a PDF, and ${s.word("from")} is none. Nothing was done.")
                        files["add$i.pdf"] = other; addProperty("file", "add$i.pdf")
                    } }) } }
                    seen.clear()
                    now = made(ask(Paper.PDF, job("arrange", "file" to "in.pdf", "steps" to all), files, halt))
                    g.forEach { s -> if (s.word("do") == "turn" && s.word("pages").matches(Regex("\\d+"))) seen += s.word("pages").toInt() }
                }
                2 -> {
                    g.forEach { if (it.get("fields")?.isJsonObject != true) throw Refuse("fill needs fields: the name of each place and what goes into it. Nothing was done.") }
                    val r = ask(Paper.PDF, job("fill", "file" to "in.pdf", "steps" to JsonArray().apply { g.forEach { add(it) } }), mapOf("in.pdf" to now), halt)
                    now = made(r)
                    val draw = r.first.list("draw").map { it.asJsonObject }
                    if (draw.isNotEmpty()) {
                        val sizes = draw.map { maxOf(1f, it.get("wide").asFloat) to maxOf(1f, it.get("high").asFloat) }
                        val over = kept(press.pdf(Printed(1f, 1f, draw.mapIndexed { i, d -> press.printer.value(d.get("text").asString, sizes[i].first, sizes[i].second, d.get("lines").asBoolean) }, sizes = sizes)))
                        now = made(ask(Paper.PDF, job("dress", "file" to "in.pdf", "draw" to JsonArray().apply { draw.forEach { add(it) } }), mapOf("in.pdf" to now, "over.pdf" to over), halt))
                    }
                    seen += draw.map { it.get("page").asInt }.ifEmpty { listOf(1) }
                }
                else -> {
                    val sizes = press.sizes(papers.file(now))
                    val onto = sortedMapOf<Int, MutableList<Pair<JsonObject, String>>>()
                    g.forEach { s -> pages(s.word("pages"), sizes.size).let { all ->
                        if (s.word("do") in setOf("write", "picture", "cover") && s.word("pages").isEmpty() && sizes.size > 1) throw Refuse("${s.word("do")} needs pages: the file has ${sizes.size}. Nothing was done.")
                        val first = (s.number("from") ?: 1f).toInt()
                        all.forEachIndexed { i, p ->
                            val n = s.word("text").ifEmpty { "{n}" }.replace("{n}", "${first + i}").replace("{all}", "${first + all.size - 1}")
                            onto.getOrPut(p) { mutableListOf() } += s to if (s.flag("kurdish")) n.map { c -> if (c in '0'..'9') '٠' + (c - '0') else c }.joinToString("") else n
                        }
                    } }
                    val list = onto.entries.toList()
                    val over = kept(press.pdf(Printed(1f, 1f, list.map { (p, all) -> press.printer.over(sizes[p].first, sizes[p].second, all) { n -> shots.getOrPut(n) { press.shot(picture(n)) } } }, sizes = list.map { sizes[it.key] })))
                    now = made(ask(Paper.PDF, job("stamp", "file" to "in.pdf", "pages" to JsonArray().apply { list.forEach { add(it.key + 1) } }), mapOf("in.pdf" to now, "over.pdf" to over), halt))
                    seen += list.map { it.key + 1 }
                }
            }
        }
        return Triple(now, "${steps.size} step(s) done.", seen.toList())
    }

    companion object {
        /** '1,3,5-7' as numbers from 0. Nothing, or all, is every page. */
        fun pages(say: String, last: Int): List<Int> {
            val s = say.trim().lowercase().replace('–', '-')
            if (s.isEmpty() || s == "all") return (0 until last).toList()
            return s.split(',').flatMap { part ->
                val m = Regex("\\s*(\\d{1,6}|last)\\s*(-\\s*(\\d{1,6}|last)?)?\\s*").matchEntire(part) ?: throw Refuse("\"$say\" does not name pages. Write them like 1,3,5-7. Nothing was done.")
                fun n(t: String) = if (t == "last") last else t.toInt()
                val a = n(m.groupValues[1]); val b = if (m.groupValues[2].isEmpty()) a else if (m.groupValues[3].isEmpty()) last else n(m.groupValues[3])
                listOf(a, b).find { it !in 1..last }?.let { throw Refuse("There is no page $it: there are $last. Nothing was done.") }
                (if (a <= b) a..b else a downTo b).map { it - 1 }
            }
        }
    }
}
