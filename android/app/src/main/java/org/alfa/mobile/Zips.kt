package org.alfa.mobile

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Why a file did not get into a project, or into a ZIP. */
internal enum class Left(val say: String) {
    KIND("a kind of file that a project cannot hold"), LARGE("too large"), TEXT("not valid text, JSON or CSV"), NAME("its name or path cannot be used"),
    MANY("there is no room for more files"), LOCKED("damaged, or locked with a password"), FORMULA("a table with formulas, which a ZIP does not pass on");
    fun title(l: Lang) = when (this) {
        KIND -> l.of("جۆرەکەی پشتگیری ناکرێت", "kind not supported")
        LARGE -> l.of("زۆر گەورەیە", "too large")
        TEXT -> l.of("دەقەکەی دروست نییە", "text not valid")
        NAME -> l.of("ناوەکەی بەکارنایەت", "name cannot be used")
        MANY -> l.of("شوێن نەماوە", "no room left")
        LOCKED -> l.of("تێکچووە یان پاسوۆردی هەیە", "damaged or locked")
        FORMULA -> l.of("فۆرمولای تێدایە", "holds formulas")
    }
}

/** What was done with a ZIP. folder: where its files are now. */
internal class Zipped(val folder: String, val files: List<String>, val left: List<Pair<String, Left>>) {
    /** For the person: how many, where, and what is missing. */
    fun title(l: Lang) = (if (folder.isEmpty()) l.of("${l.num(files.size)} فایل لە ZIPەکەدایە.", "${files.size} file(s) are in the ZIP.") else l.of("${l.num(files.size)} فایل لە فۆڵدەری «\u2068$folder\u2069» دانران.", "${files.size} file(s) are now in the folder \u2068$folder\u2069.")) +
        if (left.isEmpty()) "" else l.of(" ${l.num(left.size)} نەچوونە ناوی: ", " ${left.size} left out: ") + left.take(5).joinToString(l.of("، ", ", ")) { "\u2068${it.first.substringAfterLast('/')}\u2069 (${it.second.title(l)})" } + if (left.size > 5) "…" else ""
    /** For the model. */
    fun say(room: Int = 200) = files.take(room).joinToString("\n") + (if (files.size > room) "\n… ${files.size - room} more; list_files shows all" else "") +
        if (left.isEmpty()) "" else "\nLeft out: " + left.take(30).joinToString("; ") { "${it.first}: ${it.second.say}" } + if (left.size > 30) "; and ${left.size - 30} more" else ""
}

/** What tools and systems leave behind, and nobody means to send. */
private val JUNK = setOf("__macosx", ".git", "node_modules", "__pycache__", ".ds_store", "thumbs.db", "desktop.ini", ".gradle", ".idea", ".venv")
private const val RECORDS = 20_000
private const val WHOLE = 200_000_000L

private class TooLong : Exception()

private fun openZip(file: File): ZipFile =
    // Old tools write names in an alphabet of their own. Then they look odd, but the files are there.
    try { ZipFile(file) } catch (_: Exception) { try { ZipFile(file, Charsets.ISO_8859_1) } catch (_: Exception) { throw DocumentError(Problem.ZIP) } }

/** The names in a ZIP and how large each file is. */
internal fun zipNames(file: File): List<Pair<String, Long>> = openZip(file).use { z -> z.entries().asSequence().filter { !it.isDirectory }.take(RECORDS).map { it.name to it.size }.toList() }

/**
 * Puts the files of a ZIP into a folder of their own, so that nothing that is there is written over. The names in a ZIP
 * are only labels here: no path of it is ever opened, and what the project cannot hold is left out and told.
 */
internal fun Shelf.unpack(name: String, file: File, papers: Papers, halt: Halt = Halt()): Zipped = openZip(file).use { zip ->
    val all = zip.entries().asSequence().filter { !it.isDirectory }.take(RECORDS + 1).toList()
    if (all.size > RECORDS) throw DocumentError(Problem.ZIP)
    fun label(e: ZipEntry) = e.name.replace('\\', '/').removePrefix("./")
    val real = all.filter { e -> label(e).split('/').none { it.lowercase() in JUNK } }
    if (real.isEmpty()) throw DocumentError(Problem.ZIP)
    // Most hold one folder with everything in it. Its name is used once, not twice.
    val top = label(real[0]).substringBefore('/', "").takeIf { t -> t.isNotEmpty() && real.all { label(it).startsWith("$t/") } }
    val wish = name.substringAfterLast('/').replace(Regex("\\.zip$", RegexOption.IGNORE_CASE), "").replace(Regex("[^\\p{L}\\p{N}\\p{M}._ -]+"), " ").trim().trim('.').take(40).trim().ifEmpty { "zip" }
    val base = if (runCatching { checkSegment(wish) }.isSuccess) wish else "zip"
    val taken = entries().map { pathKey(it.path.substringBefore('/')) }.toSet()
    val folder = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base ($it)" }.first { pathKey(it) !in taken }
    val paths = Paths()
    val done = mutableListOf<String>()
    val left = mutableListOf<Pair<String, Left>>()
    var whole = 0L
    for (e in real) {
        halt.check()
        val path = label(e).let { if (top != null) it.drop(top.length + 1) else it }
        val why = if (left.any { it.second == Left.MANY }) Left.MANY else try {
            val to = "$folder/$path"
            paths.add(to)
            val kind = Paper.of(path)
            if (kind == null && DocumentFormat.fromName(path) == null && !isCode(path)) Left.KIND
            else {
                val most = if (kind == null) LIMIT * 3 else Papers.MOST
                // What a ZIP says about a size is not believed.
                val bytes = if (e.size > most) null else zip.getInputStream(e).use { it.upTo(most) }
                whole += bytes?.size ?: 0
                if (bytes == null) Left.LARGE else if (whole > WHOLE) Left.MANY else {
                    val text = if (kind == null) readTextFile(bytes.inputStream()).also { if (it.length > LIMIT) throw TooLong() } else papers.keep(bytes, kind) ?: throw DocumentError(Problem.TYPE)
                    validate(to, text, export = false)
                    put(to, text); done += to; null
                }
            }
        } catch (_: TooLong) { Left.LARGE } catch (e: DocumentError) { if (e.problem == Problem.TYPE) Left.KIND else Left.TEXT }
        catch (_: IllegalArgumentException) { Left.NAME } catch (_: IllegalStateException) { Left.MANY } catch (_: IOException) { Left.LOCKED }
        if (why != null) left += path to why
    }
    Zipped(folder, done, left)
}

/** Writes files of a project into a ZIP. want: files and folders; all of them when it is empty. */
internal fun Shelf.pack(to: File, papers: Papers, want: List<String> = emptyList(), except: String = "", most: Long = WHOLE, halt: Halt = Halt()): Zipped {
    val asked = want.map { it.trim().removePrefix("./").trim('/') }.filter { it.isNotEmpty() && it != "." }
    val all = entries().filter { e -> e.path != except && (asked.isEmpty() || asked.any { e.path == it || e.path.startsWith("$it/") }) }
    asked.find { a -> all.none { it.path == a || it.path.startsWith("$a/") } }?.let { throw Refuse("There is nothing at $it. Nothing was done.") }
    val done = mutableListOf<String>()
    val left = mutableListOf<Pair<String, Left>>()
    var whole = 0L
    ZipOutputStream(to.outputStream().buffered()).use { zip ->
        for (e in all) {
            halt.check()
            val why = try {
                val text = open(e)
                // As with every other way out: a table that could run something in a spreadsheet does not leave like this.
                if (DocumentFormat.fromName(e.path) == DocumentFormat.CSV) validate(e.path, text, export = true)
                val bytes = if (text.isMark) papers.bytes(text) else text.toByteArray()
                if (whole + bytes.size > most) Left.MANY else {
                    whole += bytes.size
                    zip.putNextEntry(ZipEntry(e.path)); zip.write(bytes); zip.closeEntry()
                    done += e.path; null
                }
            } catch (x: DocumentError) { if (x.problem == Problem.FORMULA) Left.FORMULA else Left.TEXT } catch (_: IllegalStateException) { Left.NAME } catch (_: IOException) { Left.KIND }
            if (why != null) left += e.path to why
        }
    }
    if (done.isEmpty()) throw Refuse("There is nothing to put into a ZIP. Nothing was done.")
    // Read once more from the beginning, before anyone relies on it.
    openZip(to).use { z -> check(z.entries().asSequence().map { it.name }.toList() == done); done.forEach { n -> z.getInputStream(z.getEntry(n)).use { s -> val b = ByteArray(1 shl 16); while (s.read(b) >= 0) halt.check() } } }
    return Zipped("", done, left)
}
