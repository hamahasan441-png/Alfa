package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule val folder = TemporaryFolder()
    private val sha = "a".repeat(40)
    private val choices = mapOf("lang" to "EN", "draft" to "ڕەشنووس")

    /** A phone with something of everything. */
    private fun full(name: String): Pair<File, Talk> {
        val root = folder.newFolder(name)
        val store = ProjectStore(root)
        store.library(DEFAULT_PROJECT).save("notes/یەک.md", "سڵاو")
        store.create(DEFAULT_PROJECT, "پرۆژە", listOf(ProjectFile("main.py", "print(1)"), ProjectFile("form.pdf", store.papers.keep("%PDF-1".toByteArray(), Paper.PDF)!!)))
        val chats = Chats(File(root, "chats"))
        val picture = chats.keep(byteArrayOf(1, 2, 3))
        val talk = Talk(UUID.randomUUID().toString(), "default", "چات", at = 9, turns = listOf(Turn("t", "hi", 1, Mode.AUTO, Level.AUTO, "m", pictures = listOf(picture), end = End.DONE)))
        chats.save(talk)
        Memories(File(root, "memory")).add("default", "likes tea")
        Flows(File(root, "flows/own.json")).put(Flow("f", "mine", "", listOf(Phase("p", listOf(Job("j", Sort.READ, "r", "r")))), own = true))
        Exams(File(root, "exams/list.json")).put(Exam("e", 1, "m", "own", Level.AUTO, false, listOf(Mark("x", true, End.DONE, Used(1, 2, cost = 0.5), 3)), 10))
        Skills(File(root, "skills")) { emptyMap() }.apply { put(Skill("tidy", "Tidy up", "Sweep.", mapOf("how.md" to "broom"), from = "github.com/a/b/tidy")); switch("tidy", true) }
        File(root, "skills/state.json").writeText("[\"charts\"]")
        Servers(File(root, "servers/list.json")).put(Server("i", "Demo", "example.com", abilities = listOf(Ability("a", "A", "s", "{}", true, free = true))))
        val repos = Repos(File(root, "repos"))
        repos.add(Repo(7, "me/app", true, "main", 10, true))
        File(root, "repos/packs").mkdirs()
        ZipOutputStream(File(root, "repos/packs/$sha.zip").outputStream()).use { it.putNextEntry(ZipEntry("x/README.md")); it.write("# App".toByteArray()) }
        repos.begin(talk.id, repos.all()[0], "main", sha).put("src/a.kt", "fun a() = 1")
        return root to talk
    }
    private fun write(root: File) = ByteArrayOutputStream().also { Backup(root).write(it, 5, choices) }.toByteArray()
    private fun refused(root: File, bytes: ByteArray) = assertThrows(Unfitting::class.java) { Backup(root).open(ByteArrayInputStream(bytes)) }.why
    private fun names(bytes: ByteArray) = ZipInputStream(ByteArrayInputStream(bytes)).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }

    @Test fun everythingComesBackOnAnotherPhone() {
        val (old, talk) = full("old")
        File(old, "chats/stray.tmp").writeText("x")
        File(old, "vault").writeText("secret")
        File(old, "candles").mkdirs(); File(old, "candles/BTCUSDT-1h.csv").writeText("prices")
        val floor = org.alfa.mobile.trading.Floor(File(old, "bench"))
        floor.test(org.alfa.mobile.trading.Floor.READY[1], listOf(org.alfa.mobile.trading.Tape("X", List(900) { i -> (100 + i % 7).toDouble().let { org.alfa.mobile.trading.Bar(i * 3_600_000L, it, it + 1, it - 1, it, 1.0) } })), org.alfa.mobile.trading.TradeConfig())
        File(old, "bench/paper").mkdirs(); val one = java.util.UUID.randomUUID()
        for (e in listOf("json", "csv", "exe")) File(old, "bench/paper/$one.$e").writeText("x")
        val bytes = write(old)
        assertTrue(names(bytes).joinToString(), names(bytes).none { "stray" in it || "vault" in it || "pending" in it || "candles" in it || ".exe" in it })
        val (new, gone) = full("new")
        val b = Backup(new)
        val kept = b.open(ByteArrayInputStream(bytes))
        assertEquals(listOf<Any>(5L, 1, 1, 3), listOf<Any>(kept.at, kept.chats, kept.projects, kept.files))
        // Nothing has changed before the yes.
        assertNotNull(Chats(File(new, "chats")).open(gone.id))
        var said = emptyMap<String, String>()
        b.swap { said = it }
        b.drop()
        assertEquals(choices, said)
        val chats = Chats(File(new, "chats"))
        assertEquals(talk, chats.open(talk.id))
        assertNull(chats.open(gone.id))
        assertArrayEquals(byteArrayOf(1, 2, 3), chats.picture(talk.turns[0].pictures[0]).readBytes())
        val store = ProjectStore(new)
        assertEquals(listOf("پرۆژە"), store.state().projects.drop(1).map { it.name })
        assertEquals("پرۆژە", store.state().active.name)
        assertEquals("%PDF-1", store.papers.bytes(store.library(store.state().active).let { it.open(it.at("form.pdf")!!) }).decodeToString())
        assertEquals("سڵاو", store.library(DEFAULT_PROJECT).let { it.open(it.at("notes/یەک.md")!!) })
        assertEquals(listOf("likes tea"), Memories(File(new, "memory")).all("default"))
        assertEquals("mine", Flows(File(new, "flows/own.json")).all().single().name)
        assertEquals(0.5, Exams(File(new, "exams/list.json")).all().single().used.cost!!, 0.0)
        assertEquals(Skill("tidy", "Tidy up", "Sweep.", mapOf("how.md" to "broom"), from = "github.com/a/b/tidy"), Skills(File(new, "skills")) { emptyMap() }.all().single())
        assertEquals("[\"charts\"]", File(new, "skills/state.json").readText())
        assertEquals("Demo", Servers(File(new, "servers/list.json")).all().single().name)
        val branch = Repos(File(new, "repos")).branch(talk.id)!!
        assertEquals(listOf("README.md", "src/a.kt"), branch.entries().map { it.path })
        assertEquals("fun a() = 1", branch.open(branch.at("src/a.kt")!!))
        assertEquals(floor.trials(), org.alfa.mobile.trading.Floor(File(new, "bench")).trials()); assertEquals(1, floor.trials().size)
        assertEquals(setOf("$one.json", "$one.csv"), File(new, "bench/paper").list()!!.toSet())
        assertFalse(File(new, "restore").exists())
    }

    @Test fun aSwapThatWasCutOffIsFinished() {
        val (old, talk) = full("old")
        val (new, _) = full("new")
        val b = Backup(new)
        b.open(ByteArrayInputStream(write(old)))
        // The phone goes off after the yes, with one folder half-way.
        assertThrows(IllegalStateException::class.java) { b.swap { error("off") } }
        File(new, "chats").renameTo(File(new, "restore/new/chats"))
        val next = Backup(new)
        next.drop()
        var said = 0
        next.mend { said++ }
        next.mend { said++ }
        assertEquals(1, said)
        assertEquals(talk, Chats(File(new, "chats")).open(talk.id))
        next.drop()
        assertFalse(File(new, "restore").exists())
    }

    @Test fun whatIsNotWholeIsRefusedAndChangesNothing() {
        val (old, _) = full("old")
        val (new, mine) = full("new")
        val bytes = write(old)
        assertEquals(Unfit.STRANGE, refused(new, "hello".toByteArray()))
        assertEquals(Unfit.STRANGE, refused(new, File(old, "repos/packs/$sha.zip").readBytes()))
        // Cut off anywhere before the list at its end, which repeats the names and holds nothing of its own.
        val list = (bytes.size - 4 downTo 0).first { i -> bytes[i] == 'P'.code.toByte() && bytes[i + 1] == 'K'.code.toByte() && bytes[i + 2] == 5.toByte() && bytes[i + 3] == 6.toByte() }
            .let { end -> (16..19).sumOf { (bytes[end + it].toInt() and 255) shl 8 * (it - 16) } }
        for (part in listOf(0.3, 0.6, 0.9, 0.99)) assertEquals(Unfit.DAMAGED, refused(new, bytes.copyOf((list * part).toInt())))
        fun change(edit: (String, ByteArray) -> Pair<String, ByteArray>?): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { to -> ZipInputStream(ByteArrayInputStream(bytes)).use { z -> while (true) { val e = z.nextEntry ?: break; edit(e.name, z.readBytes())?.let { (n, b) -> to.putNextEntry(ZipEntry(n)); to.write(b) } } } }
            return out.toByteArray()
        }
        assertEquals(Unfit.DAMAGED, refused(new, change { n, b -> if (n.endsWith(".jpg")) null else n to b }))
        assertEquals(Unfit.DAMAGED, refused(new, change { n, b -> (if (n.endsWith(".jpg")) "data/chats/../../vault.xml" else n) to b }))
        assertEquals(Unfit.DAMAGED, refused(new, change { n, b -> n to if (n.startsWith("data/chats/") && n.endsWith(".json")) ByteArray(b.size) { ' '.code.toByte() } else b }))
        assertEquals(Unfit.NEWER, refused(new, change { n, b -> n to if (n == "alfa-backup.json") b.decodeToString().replace("\"alfa\":3", "\"alfa\":4").toByteArray() else b }))
        // A paper that is not what it was.
        assertEquals(Unfit.DAMAGED, refused(new, change { n, b -> n to if (n.startsWith("data/papers/")) "%PDF-2".toByteArray() else b }))
        assertFalse(File(new, "restore").exists())
        assertNotNull(Chats(File(new, "chats")).open(mine.id))
        // One that an earlier version wrote still fits.
        assertEquals(1, Backup(new).open(ByteArrayInputStream(change { n, b -> n to if (n == "alfa-backup.json") b.decodeToString().replace("\"alfa\":2", "\"alfa\":1").toByteArray() else b }), keep = false).chats)
        // Reading it to the end is how a backup is checked after it was written.
        assertEquals(1, Backup(new).open(ByteArrayInputStream(bytes), keep = false).chats)
        assertFalse(File(new, "restore/new").exists())
    }
}
