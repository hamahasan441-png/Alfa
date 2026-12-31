package org.alfa.mobile

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()
    private fun library() = Library(folder.root)
    private fun prompt(): Question {
        val lib = library()
        lib.save("notes.txt", "root")
        lib.save("کار/notes.txt", "کوردی")
        lib.save("other", "other")
        assertNull(lib.find("notes.txt"))
        return lib.state().pending!!
    }

    @Test fun restoredChoiceIsScopedAndSingleUse() {
        val q = prompt()
        val lib = library()
        assertEquals(q, lib.state().pending)
        assertEquals(listOf("notes.txt", "کار/notes.txt"), q.choices.map { it.path })
        val entry = q.choices.last()
        val other = lib.state().entries.single { it.path == "other" }
        assertThrows(IllegalStateException::class.java) { lib.open(entry) }
        assertThrows(IllegalStateException::class.java) { lib.open(other, q.id) }
        assertThrows(IllegalStateException::class.java) { lib.remove(entry) }
        assertThrows(IllegalStateException::class.java) { lib.save("new", "text") }
        assertEquals("کوردی", lib.open(entry, q.id))
        assertNull(library().state().pending)
        assertThrows(IllegalStateException::class.java) { lib.open(entry, q.id) }
    }

    @Test fun cancelledAnswerCannotResolveLaterPromptOrReplacement() {
        val q = prompt()
        val lib = library()
        lib.cancel(q.id)
        val old = lib.find("./notes.txt")!!
        lib.remove(old)
        lib.save("notes.txt", "new")
        assertThrows(IllegalStateException::class.java) { lib.open(old) }
        assertNull(lib.find("notes.txt"))
        val next = lib.state().pending!!
        assertThrows(IllegalStateException::class.java) { lib.open(next.choices.first(), q.id) }
        assertThrows(IllegalStateException::class.java) { lib.cancel(q.id) }
        assertEquals(next, lib.state().pending)
        lib.cancel(next.id)
        assertEquals("new", lib.open(lib.find("./notes.txt")!!))
    }

    @Test fun lookupDoesNotDecodeUnselectedDocuments() {
        val lib = library()
        lib.save("bad/a", "data")
        folder.root.listFiles()!!.single().writeBytes(byteArrayOf(-1))
        lib.save("good/a", "\uFEFFok")
        assertNull(lib.find("a"))
        val q = lib.state().pending!!
        assertEquals("\uFEFFok", lib.open(q.choices.last(), q.id))
    }

    @Test fun limitsAndInvalidNames() {
        val lib = library()
        for (path in listOf("", "..", "./a", "/a", "a//b", "a/../b", "a\u202eb", "a ".repeat(80))) {
            assertThrows(IllegalArgumentException::class.java) { lib.save(path, "x") }
        }
        repeat(32) { lib.save("file$it", "x") }
        assertThrows(IllegalStateException::class.java) { lib.save("extra", "x") }
        val text = "文".repeat(LIMIT)
        assertEquals(text, readTextFile(text.byteInputStream()))
        for (bytes in listOf(byteArrayOf(-1), byteArrayOf(0), (text + "x").toByteArray(), ByteArray(50000))) {
            assertThrows(Exception::class.java) { readTextFile(bytes.inputStream()) }
        }
    }
}
