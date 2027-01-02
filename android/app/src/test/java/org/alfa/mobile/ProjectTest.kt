package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ProjectTest {
    @get:Rule val folder = TemporaryFolder()
    private val files = listOf(
        ProjectFile("README.md", "# سڵاو 😀\r\n"),
        ProjectFile("داتا/notes.txt", "دەق"),
        ProjectFile("داتا/ناو.json", """{"کوردی":true}""")
    )
    private fun store() = ProjectStore(folder.root)
    private fun archive(vararg items: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            items.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
    private fun reject(bytes: ByteArray) {
        assertThrows(Exception::class.java) { readProject(bytes.inputStream()) }
    }

    @Test fun roundTripPreservesAllFileBytesAndPaths() {
        val encoded = encodeProject(files)
        assertEquals(files, readProject(encoded.inputStream()))
        assertArrayEquals(encoded, encodeProject(files.reversed()))
        val nested = archive("a/" to "", "a/name.txt" to "\uFEFFx\r\n")
        assertEquals(listOf(ProjectFile("a/name.txt", "\uFEFFx\r\n")), readProject(nested.inputStream()))
    }

    @Test fun importIsIsolatedAndSelectionSurvivesReopening() {
        val store = store()
        val home = store.library(DEFAULT_PROJECT)
        home.save("README.md", "old")
        store.create(DEFAULT_PROJECT, "کوردی", readProject(encodeProject(files).inputStream()))
        val imported = store().state()
        assertEquals("کوردی", imported.active.name)
        assertEquals(files, store.snapshot(imported.active).files)
        assertThrows(IllegalArgumentException::class.java) { store.create(imported.active, "کوردی", files) }
        store.select(imported.active, DEFAULT_PROJECT)
        assertEquals("old", home.open(home.find("README.md")!!))
        store.select(DEFAULT_PROJECT, imported.active)
        store.remove(imported)
        assertEquals(listOf(DEFAULT_PROJECT), store().state().projects)
        assertEquals("old", home.open(home.find("README.md")!!))
        assertThrows(IllegalArgumentException::class.java) { store.remove(store.state()) }
    }

    @Test fun interruptedBatchAndOrphanStagingDoNotPublish() {
        val store = store()
        val before = store.state()
        var steps = 0
        assertThrows(CancellationException::class.java) {
            store.create(DEFAULT_PROJECT, "test", files) {
                if (++steps == 2) throw CancellationException()
            }
        }
        val orphan = folder.newFolder("projects", "stage-unfinished")
        orphan.resolve("title").writeText("never committed")
        assertEquals(before, store().state())
        assertFalse(orphan.exists())
        assertThrows(DocumentError::class.java) {
            store.create(DEFAULT_PROJECT, "test", files + ProjectFile("bad.json", "bad"))
        }
        assertEquals(before, store().state())
    }

    @Test fun staleExportAndDeletionCannotAffectNewFiles() {
        val store = store()
        store.create(DEFAULT_PROJECT, "demo", files)
        val before = store.state()
        val snapshot = store.snapshot(before.active)
        assertArrayEquals(snapshot.bytes, store().snapshot(before.active, snapshot.approval).bytes)
        val library = store.library(before.active)
        library.remove(before.files.entries.first())
        library.save(files.first().path, files.first().text)
        assertThrows(IllegalStateException::class.java) { store.snapshot(before.active, snapshot.approval) }
        assertThrows(IllegalStateException::class.java) { store.remove(before) }
        store.select(before.active, DEFAULT_PROJECT)
        assertThrows(IllegalStateException::class.java) { store.snapshot(before.active, snapshot.approval) }
    }

    @Test fun questionsBlockProjectSwitchingAndExports() {
        val store = store()
        store.create(DEFAULT_PROJECT, "demo", files + ProjectFile("notes.txt", "x"))
        val project = store.state().active
        assertNull(store.library(project).find("notes.txt"))
        assertThrows(IllegalStateException::class.java) { store.select(project, DEFAULT_PROJECT) }
        assertThrows(IllegalStateException::class.java) { store.snapshot(project) }
        val q = store().state().files.pending!!
        assertEquals(2, q.choices.size)
        store.library(project).cancel(q.id)
        store.select(project, DEFAULT_PROJECT)
    }

    @Test fun rejectPathsAndAliases() {
        listOf("../a.txt", "a/../b.txt", "a\\b.txt", "/x.txt", "C:/x.txt", "foo//a.txt",
            "CON.txt", "a./b.txt", "b\u202etxt.md", "a/".repeat(16) + "a.txt", "a".repeat(149) + ".txt",
            "inside.zip", "unknown.bin").forEach { reject(archive(it to "x")) }
        listOf("a.txt" to "A.TXT", "é.md" to "e\u0301.md", "a.txt" to "a.txt/b.txt",
            "a.txt/b.txt" to "a.txt", "a/x.md" to "A/y.md").forEach { (a,b) ->
            reject(archive(a to "x", b to "y"))
        }
    }

    @Test fun rejectSymlinksAndTamperedDirectoryOrData() {
        val bytes = archive("a.txt" to "first")
        fun change(edit: (ByteBuffer, Int) -> Unit): ByteArray {
            val b = ByteBuffer.wrap(bytes.clone()).order(ByteOrder.LITTLE_ENDIAN)
            edit(b, b.getInt(bytes.size - 6))
            return b.array()
        }
        reject(change { b, p -> b.putShort(p + 40, 0xa1ff.toShort()) })
        reject(change { b, p -> b.put(p + 46, 'b'.code.toByte()) })
        reject(change { b, p -> b.putInt(p + 42, 1) })
        reject(change { b, p -> b.putInt(p + 16, 0) })
        reject(change { b, _ -> b.put(35, (b.get(35).toInt() xor 1).toByte()) })
        reject(bytes.copyOf(bytes.size - 1))
        reject(bytes + 0.toByte())
    }

    @Test fun limitsApplyToDeclaredAndActualBytes() {
        reject(archive("large.txt" to "X".repeat(500000)))
        reject(archive("large.txt" to "X".repeat(LIMIT + 1)))
        reject(archive(*(1..MAX_FILES + 1).map { "$it.txt" to "x" }.toTypedArray()))
        val big = ByteArray(MAX_ARCHIVE + 500_000).inputStream()
        assertThrows(IllegalArgumentException::class.java) { readProject(big) }
        assertEquals(500_000 - 1, big.available())
        val max = (1..MAX_FILES).map { ProjectFile("$it.txt", "漢".repeat(5000)) }
        assertEquals(MAX_FILES, readProject(encodeProject(max).inputStream()).size)
    }

    @Test fun exportCannotBypassStructuredFileValidation() {
        val csv = readProject(archive("x.csv" to "a,b\n1,=2").inputStream())
        assertEquals(Problem.FORMULA, assertThrows(DocumentError::class.java) { encodeProject(csv) }.problem)
        reject(archive("x.json" to "{bad json}"))
        reject(archive("x.csv" to "1,2\n3"))
        reject(archive("x.txt" to "abc\u0000"))
    }
}
