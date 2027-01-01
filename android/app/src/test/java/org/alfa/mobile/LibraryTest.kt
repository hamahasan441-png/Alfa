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
        repeat(MAX_FILES) { lib.save("file$it", "x") }
        assertThrows(IllegalStateException::class.java) { lib.save("extra", "x") }
        val text = "文".repeat(LIMIT)
        assertEquals(text, readTextFile(text.byteInputStream()))
        for (bytes in listOf(byteArrayOf(-1), byteArrayOf(0), (text + "x").toByteArray(), ByteArray(LIMIT * 3 + 50000))) {
            assertThrows(Exception::class.java) { readTextFile(bytes.inputStream()) }
        }
    }
}

class PutTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun replacesWholeFilesAndNeverReusesAnId() {
        val lib = Library(folder.root)
        assertNull(lib.put("a.md", "one"))
        val first = lib.at("./a.md")!!
        assertEquals("one", lib.put("a.md", "two"))
        assertEquals("two", lib.open(lib.at("a.md")!!))
        assertThrows(IllegalStateException::class.java) { lib.open(first) }
        assertThrows(DocumentError::class.java) { lib.put("a.json", "{bad") }
        assertThrows(DocumentError::class.java) { lib.put("a.exe", "x") }
        assertEquals(listOf("a.md"), lib.state().entries.map { it.path })
    }

    @Test fun undoTouchesOnlyAFileThatStillHoldsTheChange() {
        val lib = Library(folder.root)
        lib.put("a.md", "new")
        assertTrue(undo(lib, Change("a.md", null, "new")))
        assertNull(lib.at("a.md"))
        lib.put("a.md", "later")
        assertFalse(undo(lib, Change("a.md", "old", "new")))
        assertEquals("later", lib.open(lib.at("a.md")!!))
        assertTrue(undo(lib, Change("gone.md", "back", null)))
        assertEquals("back", lib.open(lib.at("gone.md")!!))
    }
}
