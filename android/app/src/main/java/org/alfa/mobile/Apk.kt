package org.alfa.mobile

import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Date
import java.util.zip.ZipFile

/**
 * What an app file says about itself, as text: its manifest, its parts, its files and the names in its code. It is only
 * read. Nothing of it is run, unlocked, changed or put back together, and the code is listed by name, not turned into source.
 */
internal object Apk {
    const val MIME = "application/vnd.android.package-archive"
    const val MOST = 300_000_000L
    /** Leaves room below what one file of a project may hold. */
    private const val ROOM = 36_000
    private const val PART = 64_000_000

    fun named(name: String) = name.endsWith(".apk", true)

    fun report(name: String, file: File, halt: Halt = Halt()): String {
        val zip = try { ZipFile(file) } catch (_: Exception) { throw DocumentError(Problem.TYPE) }
        zip.use { z ->
            val all = z.entries().asSequence().filter { !it.isDirectory }.take(100_000).toList()
            fun bytes(path: String, most: Int = PART) = z.getEntry(path)?.takeIf { it.size <= most }?.let { e -> runCatching { z.getInputStream(e).use { it.upTo(most) } }.getOrNull() }
            val manifest = bytes("AndroidManifest.xml", 8_000_000) ?: throw DocumentError(Problem.TYPE)
            val tags = runCatching { Axml(manifest).tags }.getOrElse { throw DocumentError(Problem.TYPE) }
            val head = tags.find { it.name == "manifest" } ?: throw DocumentError(Problem.TYPE)
            val home = head["package"].orEmpty()
            val app = tags.find { it.name == "application" }
            val sdk = tags.find { it.name == "uses-sdk" }
            val out = StringBuilder()
            fun line(s: String) { out.append(s.replace(Regex("\\p{Cntrl}+"), " ").take(700)).append('\n') }
            fun title(s: String) { out.append("\n## ").append(s).append('\n') }
            fun some(list: List<String>, most: Int) { list.take(most).forEach { line("- $it") }; if (list.size > most) line("- … ${list.size - most} more") }

            line("# ${name.substringAfterLast('/')}")
            line("Read on the phone from the app file, without running or changing it. This is a list of what it holds, not its source code.")
            out.append('\n')
            line("- Package: $home")
            line("- Version: ${head["versionName"] ?: "not stated"} (code ${head["versionCode"] ?: "not stated"})")
            line("- Android: from API ${sdk?.get("minSdkVersion") ?: "1"}, made for API ${sdk?.get("targetSdkVersion") ?: "not stated"}")
            line("- Size: ${size(file.length())}, ${all.size} files")
            line("- SHA-256 of the file: ${file.inputStream().use { i -> MessageDigest.getInstance("SHA-256").also { d -> val b = ByteArray(1 shl 16); while (true) { halt.check(); val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } } }.digest().hex()}")
            val signer = runCatching { certificate(file) ?: all.find { Regex("META-INF/[^/]+\\.(RSA|DSA|EC)").matches(it.name) }?.let { e -> bytes(e.name) }?.let { b -> CertificateFactory.getInstance("X.509").generateCertificates(ByteArrayInputStream(b)).firstOrNull() as? X509Certificate } }.getOrNull()
            if (signer == null) line("- Certificate: none was found")
            else line("- Certificate (read, its signature was not checked): ${signer.subjectX500Principal.name}, until ${java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(signer.notAfter ?: Date(0))}, SHA-256 ${MessageDigest.getInstance("SHA-256").digest(signer.encoded).hex()}")
            listOf("debuggable" to "can be debugged", "allowBackup" to "its data goes into backups", "usesCleartextTraffic" to "may use connections without encryption")
                .mapNotNull { (k, say) -> app?.get(k)?.let { "$say: ${if (it == "true") "yes" else if (it == "false") "no" else it}" } }.forEach { line("- ${it.replaceFirstChar(Char::uppercase)}") }

            val may = tags.filter { it.name.startsWith("uses-permission") }.mapNotNull { it["name"] }.distinct()
            title("Permissions it asks for (${may.size})")
            some(may.map { it.removePrefix("android.permission.") }, 80)

            val parts = tags.filter { it.name in PARTS }
            title("Parts (${parts.size})")
            val open = parts.sortedByDescending { it["exported"] == "true" }
            some(open.map { p ->
                val inside = tags.filter { it.up?.up === p }
                val does = inside.filter { it.name == "action" }.mapNotNull { it["name"]?.removePrefix("android.intent.action.") }.distinct()
                val links = inside.filter { it.name == "data" && it["scheme"] != null }.map { it["scheme"] + "://" + it["host"].orEmpty() }.distinct()
                "${p.name} ${short(p["name"].orEmpty(), home)}" + (if (p["exported"] == "true") ", open to other apps" else "") + (p["permission"]?.let { ", needs $it" } ?: "") +
                    (if (does.isEmpty()) "" else ": " + does.take(6).joinToString()) + if (links.isEmpty()) "" else " (${links.take(6).joinToString()})"
            }, 70)

            title("Files")
            some(all.groupBy { if ('/' in it.name) it.name.substringBefore('/') + "/" else it.name }.map { (k, v) -> Triple(k, v.size, v.sumOf { e -> e.compressedSize.coerceAtLeast(0) }) }
                .sortedByDescending { it.third }.map { (k, n, s) -> "$k ${if (n > 1) "$n files, " else ""}${size(s)}" }, 25)
            val native = all.filter { it.name.startsWith("lib/") && it.name.endsWith(".so") }
            if (native.isNotEmpty()) some(native.groupBy { it.name.split('/')[1] }.map { (abi, v) -> "Native code for $abi: " + v.sortedByDescending { it.size }.take(30).joinToString { it.name.substringAfterLast('/') } + if (v.size > 30) " and ${v.size - 30} more" else "" }, 5)

            val code = mutableListOf<Dex>()
            var unread = 0
            for (e in all.filter { Regex("classes\\d*\\.dex").matches(it.name) }.sortedBy { it.name.filter(Char::isDigit).toIntOrNull() ?: 1 }) {
                halt.check()
                bytes(e.name)?.let { b -> runCatching { Dex(b, halt) }.onFailure { if (it is Stopped) throw it }.getOrNull() }?.let { code += it } ?: unread++
            }
            val classes = code.flatMap { it.classes }
            val from = madeWith(all.map { it.name }, classes)
            if (from.isNotEmpty()) { title("Made with"); line("- " + from.joinToString()) }
            title("Code (${classes.size} classes in ${code.size} part(s))")
            if (unread > 0) line("- $unread part(s) could not be read. They may be packed or encrypted.")
            if (classes.isNotEmpty() && classes.count { it.name.substringAfterLast('.').length <= 2 } > classes.size / 3) line("- Most names were shortened when it was built, so they say little.")
            val hosts = code.flatMap { it.hosts }.groupingBy { it }.eachCount().keys.sorted()
            some(classes.groupBy { it.name.split('.').dropLast(1).take(3).joinToString(".").ifEmpty { "(no package)" } }.map { it.key to it.value.size }.sortedByDescending { it.second }.map { "${it.first}: ${it.second}" }, 40)
            if (hosts.isNotEmpty()) { title("Addresses in the code (${hosts.size})"); some(hosts, 60) }

            // Its own code last and as far as there is room: the class names of a large app fill a book.
            val own = own(home, parts.mapNotNull { it["name"] } + listOfNotNull(app?.get("name")), classes)
            if (own.isNotEmpty()) {
                title("Its own classes (${own.size})")
                var left = own.size
                for (c in own) {
                    val say = "- ${short(c.name, home)}" + (if (c.above.isEmpty() || c.above == "java.lang.Object") "" else " : ${c.above.substringAfterLast('.')}") + c.methods.filter { '<' !in it && '$' !in it && it !in PLAIN && !Regex("component\\d+").matches(it) }.distinct().let { m -> if (m.isEmpty()) "" else " { " + m.take(14).joinToString() + (if (m.size > 14) ", … ${m.size - 14} more" else "") + " }" }
                    if (out.length + say.length > ROOM) break
                    line(say); left--
                }
                if (left > 0) line("- … $left more")
            }
            return out.toString().take(LIMIT - 1)
        }
    }

    private val PARTS = setOf("activity", "activity-alias", "service", "receiver", "provider")
    private fun short(name: String, home: String) = if (home.isNotEmpty() && name.startsWith("$home.")) name.drop(home.length) else name

    /** Classes below the package of the app. Its name in the store and in the code may differ, so its parts are asked too. */
    private fun own(home: String, parts: List<String>, classes: List<Dex.Kind>): List<Dex.Kind> {
        fun root(n: String) = n.split('.').let { p -> if (p.size < 3) n else p.take(3).joinToString(".") }
        val roots = (listOf(home) + parts.map { it.substringBeforeLast('.', "") }.filter { p -> p.count { it == '.' } >= 1 && LIBRARIES.none { p.startsWith(it) } }.groupingBy(::root).eachCount().maxByOrNull { it.value }?.key.let(::listOfNotNull)).filter { it.isNotEmpty() }.toSet()
        return classes.filter { c -> roots.any { c.name.startsWith("$it.") } && !Regex("(^|[.$])R(\\$|$)|\\$\\d|ExternalSynthetic|WhenMappings|ComposableSingletons").containsMatchIn(c.name) }.sortedBy { it.name }
    }
    /** Written by the compiler, and the same in every class. */
    private val PLAIN = setOf("equals", "hashCode", "toString", "copy", "values", "valueOf", "getEntries")
    private val LIBRARIES = listOf("androidx.", "android.", "com.google.", "com.android.", "com.facebook.", "kotlin", "io.flutter", "com.unity3d")

    private fun madeWith(files: List<String>, classes: List<Dex.Kind>): List<String> {
        val names = files.toSet()
        fun lib(n: String) = files.any { it.startsWith("lib/") && it.endsWith("/$n") }
        fun code(p: String) = classes.any { it.name.startsWith(p) }
        return listOfNotNull(
            "Flutter".takeIf { lib("libflutter.so") }, "React Native".takeIf { lib("libreactnativejni.so") || "assets/index.android.bundle" in names }, "Unity".takeIf { lib("libunity.so") },
            "Godot".takeIf { lib("libgodot_android.so") }, "Cordova or Capacitor".takeIf { code("org.apache.cordova.") || code("com.getcapacitor.") },
            "Jetpack Compose".takeIf { code("androidx.compose.") }, "Kotlin".takeIf { code("kotlin.") }, "OkHttp".takeIf { code("okhttp3.") }, "Firebase".takeIf { code("com.google.firebase.") },
        )
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    /** The first certificate of the signing block that stands before the list of files (schemes 2 and 3). */
    private fun certificate(file: File): X509Certificate? = RandomAccessFile(file, "r").use { f ->
        fun read(at: Long, n: Int) = ByteArray(n).also { f.seek(at); f.readFully(it) }.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) }
        val tail = minOf(f.length(), 65_557L).toInt()
        val end = read(f.length() - tail, tail)
        val at = (tail - 22 downTo 0).firstOrNull { end.getInt(it) == 0x06054b50 } ?: return null
        val list = end.getInt(at + 16).toLong() and 0xffffffffL
        if (list < 32) return null
        val foot = read(list - 24, 24)
        if (foot.getLong(8) != 0x20676953204b5041L || foot.getLong(16) != 0x3234206b636f6c42L) return null
        val long = foot.getLong(0)
        if (long !in 24..20_000_000 || long + 8 > list) return null
        val pairs = read(list - long, (long - 24).toInt())
        fun ByteBuffer.piece(): ByteBuffer { val n = getInt(); require(n in 0..remaining()); return slice().order(ByteOrder.LITTLE_ENDIAN).also { it.limit(n); position(position() + n) } }
        while (pairs.remaining() >= 12) {
            val n = pairs.getLong()
            if (n !in 4..pairs.remaining()) return null
            val next = pairs.position() + n.toInt()
            if (pairs.getInt() in setOf(0x7109871a, 0xf05368c0.toInt(), 0x1b93ad61)) {
                val signed = pairs.piece().piece().piece()
                signed.piece()
                val cert = signed.piece().piece()
                return CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(ByteArray(cert.remaining()).also { cert.get(it) })) as X509Certificate
            }
            pairs.position(next)
        }
        null
    }
}

/** The manifest of an app, which is kept in a binary form of XML. */
internal class Axml(bytes: ByteArray) {
    class Tag(val name: String, val up: Tag?, private val marks: Map<String, String>) { operator fun get(key: String) = marks[key] }
    val tags = mutableListOf<Tag>()
    private val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private var words: (Int) -> String? = { null }
    private var ids = IntArray(0)

    init {
        require(u16(0) == 3)
        var at = u16(2)
        var up: Tag? = null
        while (at + 8 <= bytes.size) {
            val long = b.getInt(at + 4)
            require(long >= 8 && long <= bytes.size - at)
            val body = at + u16(at + 2)
            when (u16(at)) {
                0x0001 -> words = pool(at)
                0x0180 -> ids = IntArray((long - 8) / 4) { b.getInt(at + 8 + 4 * it) }
                0x0102 -> {
                    require(tags.size < 50_000)
                    val first = body + u16(body + 8); val each = u16(body + 10)
                    val marks = (0 until u16(body + 12)).also { require(it.count() <= 1000 && each >= 20) }.associate { i -> val a = first + i * each; key(b.getInt(a + 4)) to value(b.getInt(a + 8), b.get(a + 15).toInt(), b.getInt(a + 16)) }
                    up = Tag(words(b.getInt(body + 4)).orEmpty(), up, marks).also { tags += it }
                }
                0x0103 -> up = up?.up
            }
            at += long
        }
    }
    private fun u16(at: Int) = b.getShort(at).toInt() and 0xffff
    /** Tools that make apps smaller take the names away, but never the numbers, by which Android knows them. */
    private fun key(i: Int) = ids.getOrNull(i)?.let { KEYS[it] } ?: words(i).orEmpty()
    private fun value(raw: Int, kind: Int, v: Int) = when (kind) {
        0x03 -> words(v).orEmpty()
        0x12 -> (v != 0).toString()
        0x10 -> v.toString()
        0x01 -> "@0x%08x".format(v)
        else -> words(raw) ?: "0x%x".format(v)
    }
    /** Read only as far as it is asked for, so that a file made to be endless costs nothing. */
    private fun pool(at: Int): (Int) -> String? {
        val n = b.getInt(at + 8); val short = b.getInt(at + 16) and 0x100 != 0; val base = at + b.getInt(at + 20)
        require(n in 0..(b.limit() - at) / 4)
        return { i -> if (i !in 0 until n) null else {
            var p = base + b.getInt(at + u16(at + 2) + 4 * i)
            if (short) {
                fun size(): Int { val x = b.get(p++).toInt() and 255; return if (x and 128 != 0) (x and 127 shl 8) or (b.get(p++).toInt() and 255) else x }
                size(); val long = size()
                String(b.array(), p, minOf(long, 4000), Charsets.UTF_8)
            } else {
                var long = u16(p); p += 2
                if (long and 0x8000 != 0) { long = (long and 0x7fff shl 16) or u16(p); p += 2 }
                String(b.array(), p, 2 * minOf(long, 4000), Charsets.UTF_16LE)
            }
        } }
    }
    private companion object {
        val KEYS = mapOf(0x01010003 to "name", 0x01010006 to "permission", 0x0101000f to "debuggable", 0x01010010 to "exported", 0x01010027 to "scheme", 0x01010028 to "host", 0x0101020c to "minSdkVersion", 0x0101021b to "versionCode", 0x0101021c to "versionName",
            0x01010270 to "targetSdkVersion", 0x01010280 to "allowBackup", 0x010104ec to "usesCleartextTraffic")
    }
}

/** The names in one part of an app's code: its classes, what they come from, their methods, and the hosts it names. */
internal class Dex(private val bytes: ByteArray, halt: Halt = Halt()) {
    class Kind(val name: String, val above: String, val methods: List<String>)
    private val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    private var at = 0
    val classes: List<Kind>
    val hosts: Set<String>

    init {
        require(bytes.size >= 112 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "dex\n")
        fun table(at: Int, each: Int): Pair<Int, Int> { val n = b.getInt(at); val from = b.getInt(at + 4); require(n >= 0 && from >= 0 && from + n.toLong() * each <= bytes.size); return n to from }
        val (words, word) = table(0x38, 4); val (types, type) = table(0x40, 4); val (methods, method) = table(0x58, 8); val (kinds, kind) = table(0x60, 32)
        fun text(i: Int): String { require(i in 0 until words); at = b.getInt(word + 4 * i); leb(); val from = at; while (at - from < 400 && bytes[at].toInt() != 0) at++; return String(bytes, from, at - from, Charsets.UTF_8) }
        fun type(i: Int): String { if (i == -1) return ""; require(i in 0 until types); return text(b.getInt(type + 4 * i)).removePrefix("L").removeSuffix(";").replace('/', '.') }
        // A real part has at most 65,536 methods by number, and its classes share them out. More is a file made to be endless.
        var all = 0
        classes = List(kinds) { i ->
            if (i % 1000 == 0) halt.check()
            val c = kind + 32 * i
            val inside = b.getInt(c + 24)
            val names = mutableListOf<String>()
            if (inside != 0) {
                at = inside
                val fields = leb() + leb(); val direct = leb(); val virtual = leb()
                require(fields in 0..131_072 && direct in 0..65_536 && virtual in 0..65_536)
                all += fields + direct + virtual; require(all <= 2_000_000)
                repeat(fields) { leb(); leb() }
                for (n in intArrayOf(direct, virtual)) { var m = 0; repeat(n) { m += leb(); leb(); leb(); require(m in 0 until methods); val back = at; names += text(b.getInt(method + 8 * m + 4)); at = back } }
            }
            Kind(type(b.getInt(c)), type(b.getInt(c + 8)), names)
        }
        hosts = (0 until words).asSequence().map(::text).filter { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("wss://") }.mapNotNull { HOST.find(it)?.value }.toSet()
    }
    private fun leb(): Int { var v = 0; var by = 0; while (true) { val x = bytes[at++].toInt(); v = v or (x and 127 shl by); by += 7; if (x and 128 == 0) return v; require(by < 35) } }
    private companion object { val HOST = Regex("^(https?|wss)://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(:\\d+)?") }
}
