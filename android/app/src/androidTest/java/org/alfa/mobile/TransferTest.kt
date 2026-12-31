package org.alfa.mobile

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TransferTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun pickerContractsRequestLocalFilesAndMatchPreview() {
        val open = openDocumentIntent()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, open.action)
        assertTrue(open.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
        val types = open.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)!!
        for (format in DocumentFormat.entries) {
            assertTrue(format.mime in types || ("text/*" in types && format.mime.startsWith("text/")))
            val create = createDocumentIntent(format)
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, create.action)
            assertTrue(create.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(create.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            assertEquals(format.mime, create.type)
            assertEquals("Alfa.${format.extension}", create.getStringExtra(Intent.EXTRA_TITLE))
        }
    }

    @Test fun projectPickerIsLocalOnly() {
        val open = projectIntent(false)
        val create = projectIntent(true)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, open.action)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, create.action)
        assertTrue(open.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
        assertTrue(create.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
        assertEquals("application/zip", create.type)
        assertEquals("Alfa.zip", create.getStringExtra(Intent.EXTRA_TITLE))
    }

    @Test fun localProviderReadWriteAndRenamedDestination() {
        val file = folder.newFile()
        val provider = object : ContentProvider() {
            var name = "کوردی.json"
            override fun onCreate() = true
            override fun getType(uri: Uri) = "text/plain"
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                               selectionArgs: Array<out String>?, sortOrder: String?) =
                MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(name)) }
            override fun openFile(uri: Uri, mode: String) =
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
            override fun insert(uri: Uri, values: ContentValues?): Uri? = error("unexpected insert")
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
                error("unexpected delete")
            override fun update(uri: Uri, values: ContentValues?, selection: String?,
                                selectionArgs: Array<out String>?): Int = error("unexpected update")
        }
        val resolver = ContentResolver.wrap(provider)
        val uri = Uri.parse("content://alfa.test/1")
        val doc = Document("{\"دەق\":\"سڵاو\"}\r\n", DocumentFormat.JSON)
        resolver.writeDocument(uri, doc)
        assertEquals(doc, resolver.readDocument(uri))
        provider.name = "wrong.csv"
        try {
            resolver.writeDocument(uri, doc.copy(text = "{}"))
            fail("unexpected write")
        } catch (e: DocumentError) {
            assertEquals(Problem.TYPE, e.problem)
        }
        assertArrayEquals(doc.text.toByteArray(), file.readBytes())
        provider.name = "کتێب.zip"
        val files = listOf(ProjectFile("داتا/ناو.json", doc.text))
        val zip = encodeProject(files)
        resolver.writeProject(uri, zip)
        assertArrayEquals(zip, file.readBytes())
        assertEquals(files, resolver.importProject(uri))
        provider.name = "wrong.txt"
        assertThrows(IllegalArgumentException::class.java) { resolver.writeProject(uri, byteArrayOf()) }
        assertArrayEquals(zip, file.readBytes())
    }
}
