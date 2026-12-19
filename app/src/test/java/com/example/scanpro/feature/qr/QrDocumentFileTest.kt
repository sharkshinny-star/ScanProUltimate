package com.example.scanpro.feature.qr

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Review m4: the PNG saved as a document has a name of its own and is deleted once its import ends. */
class QrDocumentFileTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `a document's picture is never the shared fixed-name file, and two are distinct`() {
        val folder = temp.newFolder("exports")
        assertEquals("qr-code.png", qrExportFile(folder, forDocument = false).name)
        val a = qrExportFile(folder, forDocument = true)
        val b = qrExportFile(folder, forDocument = true)
        assertNotEquals("qr-code.png", a.name)
        assertNotEquals(a, b)
    }

    @Test
    fun `the picture goes once the import ends, even when it fails`() {
        val file = temp.newFile("qr-doc-1.png")
        val read = runBlocking { useThenDelete(file) { file.exists() } }
        assertTrue("the import still reads it", read)
        assertFalse(file.exists())
        val failed = temp.newFile("qr-doc-2.png")
        assertTrue(runCatching { runBlocking { useThenDelete(failed) { error("import failed") } } }.isFailure)
        assertFalse(failed.exists())
    }
}
