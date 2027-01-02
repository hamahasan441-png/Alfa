package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkTest {
    @get:Rule val dir = TemporaryFolder()

    private class Out { val b = ByteArrayOutputStream()
        fun u8(v: Int) = apply { b.write(v) }; fun u16(v: Int) = apply { u8(v); u8(v shr 8) }; fun i32(v: Int) = apply { u16(v); u16(v ushr 16) }
        fun raw(a: ByteArray) = apply { b.write(a) }; fun pad() = apply { while (b.size() % 4 != 0) u8(0) }; val bytes get() = b.toByteArray() }
    /** A tag of the small manifest: how deep, its name, and its marks. A mark named by number has no name of its own. */
    private class T(val deep: Int, val name: String, vararg val marks: Pair<String, Any>)

    private fun manifest(tags: List<T>, short: Boolean): ByteArray {
        // Names with a number come first, as in real files. Here the names were taken away, as some tools do.
        val numbers = linkedMapOf("name" to 0x01010003, "exported" to 0x01010010, "versionName" to 0x0101021c, "versionCode" to 0x0101021b, "minSdkVersion" to 0x0101020c, "targetSdkVersion" to 0x01010270, "scheme" to 0x01010027, "host" to 0x01010028, "debuggable" to 0x0101000f)
        val words = MutableList(numbers.size) { "" }
        fun word(s: String): Int { if (words.indexOf(s) < numbers.size) words += s; return words.lastIndexOf(s) }
        val body = Out()
        fun close(t: T) { body.u16(0x103).u16(16).i32(24).i32(1).i32(-1).i32(-1).i32(word(t.name)) }
        val open = ArrayDeque<T>()
        for (t in tags) {
            while (open.isNotEmpty() && open.last().deep >= t.deep) close(open.removeLast())
            body.u16(0x102).u16(16).i32(36 + 20 * t.marks.size).i32(1).i32(-1).i32(-1).i32(word(t.name)).u16(20).u16(20).u16(t.marks.size).u16(0).u16(0).u16(0)
            for ((k, v) in t.marks) {
                body.i32(-1).i32(numbers.keys.indexOf(k).takeIf { it >= 0 } ?: word(k)).i32(if (v is String) word(v) else -1).u16(8).u8(0)
                when (v) { is String -> body.u8(3).i32(word(v)); is Boolean -> body.u8(0x12).i32(if (v) -1 else 0); else -> body.u8(0x10).i32(v as Int) }
            }
            open += t
        }
        while (open.isNotEmpty()) close(open.removeLast())
        val data = Out(); val at = words.map { s -> data.b.size().also { if (short) data.u8(s.length).u8(s.toByteArray().size).raw(s.toByteArray()).u8(0) else data.u16(s.length).raw(s.toByteArray(Charsets.UTF_16LE)).u16(0) } }; data.pad()
        val pool = Out().u16(1).u16(28).i32(28 + 4 * words.size + data.b.size()).i32(words.size).i32(0).i32(if (short) 0x100 else 0).i32(28 + 4 * words.size).i32(0); at.forEach(pool::i32); pool.raw(data.bytes)
        val ids = Out().u16(0x180).u16(8).i32(8 + 4 * numbers.size); numbers.values.forEach(ids::i32)
        val all = pool.bytes + ids.bytes + body.bytes
        return Out().u16(3).u16(8).i32(8 + all.size).raw(all).bytes
    }

    private fun dex(classes: List<Triple<String, String, List<String>>>, extra: List<String>): ByteArray {
        val types = classes.flatMap { listOf(it.first, it.second) }.distinct(); val methods = classes.flatMap { it.third }
        val words = (types.map { "L${it.replace('.', '/')};" } + methods + extra).distinct()
        val from = 112; val typeAt = from + 4 * words.size; val methodAt = typeAt + 4 * types.size; val classAt = methodAt + 8 * methods.size; val dataAt = classAt + 32 * classes.size
        val data = Out()
        val wordAt = words.map { w -> (dataAt + data.b.size()).also { data.u8(w.length).raw(w.toByteArray()).u8(0) } }
        var m = 0
        val inside = classes.map { c -> if (c.third.isEmpty()) 0 else (dataAt + data.b.size()).also { data.u8(0).u8(1).u8(1).u8(c.third.size - 1).u8(0).u8(1); c.third.forEachIndexed { i, _ -> data.u8(if (i < 2) m + i else 1).u8(1).u8(0) }; m += c.third.size } }
        val out = Out().raw("dex\n035\u0000".toByteArray()); repeat(0x38 - 8) { out.u8(0) }
        out.i32(words.size).i32(from).i32(types.size).i32(typeAt).i32(0).i32(0).i32(0).i32(0).i32(methods.size).i32(methodAt).i32(classes.size).i32(classAt).i32(0).i32(0)
        wordAt.forEach(out::i32); types.forEach { out.i32(words.indexOf("L${it.replace('.', '/')};")) }; methods.forEach { out.u16(0).u16(0).i32(words.indexOf(it)) }
        classes.forEachIndexed { i, c -> out.i32(types.indexOf(c.first)).i32(1).i32(types.indexOf(c.second)).i32(0).i32(-1).i32(0).i32(inside[i]).i32(0) }
        return out.raw(data.bytes).bytes
    }
    private val tags = listOf(T(0, "manifest", "package" to "com.shop.app", "versionName" to "2.1", "versionCode" to 21), T(1, "uses-sdk", "minSdkVersion" to 24, "targetSdkVersion" to 35),
        T(1, "uses-permission", "name" to "android.permission.CAMERA"), T(1, "application", "debuggable" to true),
        T(2, "activity", "name" to "com.shop.app.Main", "exported" to true), T(3, "intent-filter"), T(4, "action", "name" to "android.intent.action.VIEW"), T(4, "data", "scheme" to "shop", "host" to "open"),
        T(2, "service", "name" to "com.shop.app.Sync", "exported" to false))
    private val code = dex(listOf(Triple("com.shop.app.Main", "android.app.Activity", listOf("<init>", "onCreate", "pay")), Triple("com.shop.app.Main\$1", "java.lang.Object", emptyList()), Triple("okhttp3.Call", "java.lang.Object", listOf("run"))),
        listOf("https://api.shop.example/v1/pay?key=abc", "https://", "hello"))
    private fun apk(vararg files: Pair<String, ByteArray>) = File(dir.root, "a${System.nanoTime()}.apk").apply { ZipOutputStream(outputStream()).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b) } } }

    @Test fun tellsWhatAnAppHolds() {
        for (short in listOf(true, false)) {
            val r = Apk.report("shop.apk", apk("AndroidManifest.xml" to manifest(tags, short), "classes.dex" to code, "classes2.dex" to ByteArray(300) { 7 }, "lib/arm64-v8a/libflutter.so" to ByteArray(5000)))
            for (s in listOf("Package: com.shop.app", "Version: 2.1 (code 21)", "from API 24, made for API 35", "Certificate: none was found", "Can be debugged: yes", "asks for (1)\n- CAMERA",
                "- activity .Main, open to other apps: VIEW (shop://open)", "- service .Sync\n", "Native code for arm64-v8a: libflutter.so", "Flutter, OkHttp", "3 classes in 1 part(s)", "1 part(s) could not be read",
                "- https://api.shop.example\n", "- .Main : Activity { onCreate, pay }")) assertTrue("$s\n$r", s in r)
            // The list names hosts only: what follows in an address may be somebody's key.
            assertFalse("key=abc" in r); assertFalse("Main\$1" in r)
        }
    }

    @Test fun whatIsNoAppIsRefused() {
        assertThrows(DocumentError::class.java) { Apk.report("a.apk", File(dir.root, "x").apply { writeText("hello") }) }
        assertThrows(DocumentError::class.java) { Apk.report("a.apk", apk("readme.txt" to ByteArray(3))) }
        assertThrows(DocumentError::class.java) { Apk.report("a.apk", apk("AndroidManifest.xml" to "<manifest/>".toByteArray())) }
    }

    @Test fun aDamagedFileNeitherHangsNorBreaksAnything() {
        val r = Random(2); val m = manifest(tags, true)
        val from = System.nanoTime()
        repeat(6000) { i ->
            val b = (if (i % 2 == 0) m else code).copyOf(); repeat(1 + r.nextInt(4)) { b[r.nextInt(b.size)] = r.nextInt().toByte() }
            try { if (i % 2 == 0) Axml(b).tags.size else Dex(b).classes.size } catch (_: Exception) { }
        }
        assertTrue((System.nanoTime() - from) / 1e9 < 30)
    }

    @Test fun aHugeAppStillFitsInOneFile() {
        val many = dex(List(60) { Triple("com.shop.app.Screen$it", "java.lang.Object", emptyList<String>()) }, emptyList())
        val perms = List(900) { T(1, "uses-permission", "name" to "com.shop.permission.${"LONG".repeat(20)}$it") }
        val r = Apk.report("x.apk", apk("AndroidManifest.xml" to manifest(tags.take(1) + perms + tags.drop(3), false), "classes.dex" to many, *Array(400) { "dir$it/file" to ByteArray(9) }))
        assertTrue("${r.length}", r.length < LIMIT); assertTrue("820 more" in r); validate("x.apk.md", r, export = false)
    }
}
