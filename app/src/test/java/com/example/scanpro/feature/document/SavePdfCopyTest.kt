package com.example.scanpro.feature.document

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Save PDF: when the picker has just created the destination, every way of not saving must delete it again; a file the
 * person chose to replace must never be deleted.
 */
class SavePdfCopyTest {
    private var deleted = 0
    private val delete: suspend () -> Unit = { deleted++ }

    @Test
    fun `a saved copy keeps the destination`() = runBlocking {
        var copiedFrom = ""
        val saved = savePdfCopy({ "/docs/a/document.pdf" }, { path -> copiedFrom = path; true }, { true }, delete)
        assertTrue(saved)
        assertEquals("/docs/a/document.pdf", copiedFrom)
        assertEquals(0, deleted)
    }

    @Test
    fun `a PDF that cannot be rebuilt deletes the empty destination`() = runBlocking {
        val saved = savePdfCopy({ throw IllegalStateException("render failed") }, { true }, { true }, delete)
        assertFalse(saved)
        assertEquals(1, deleted)
    }

    @Test
    fun `a copy that fails deletes the destination`() = runBlocking {
        assertFalse(savePdfCopy({ "/docs/a/document.pdf" }, { false }, { true }, delete))
        assertEquals(1, deleted)
        assertFalse(savePdfCopy({ "/docs/a/document.pdf" }, { throw java.io.IOException("disk full") }, { true }, delete))
        assertEquals(2, deleted)
    }

    @Test
    fun `stopping the job deletes the destination and still stops`() = runBlocking {
        try {
            savePdfCopy({ throw CancellationException("Stop") }, { true }, { true }, delete)
            fail("the cancellation must not be swallowed")
        } catch (expected: CancellationException) {
            assertEquals(1, deleted)
        }
    }

    @Test
    fun `a PDF that cannot be rebuilt keeps the file it was to replace`() = runBlocking {
        assertFalse(savePdfCopy({ throw IllegalStateException("render failed") }, { true }, { false }, delete))
        assertFalse(savePdfCopy({ "/docs/a/document.pdf" }, { false }, { false }, delete))
        assertEquals(0, deleted)
    }

    @Test
    fun `stopping the job keeps the file it was to replace and still stops`() = runBlocking {
        try {
            savePdfCopy({ throw CancellationException("Stop") }, { true }, { false }, delete)
            fail("the cancellation must not be swallowed")
        } catch (expected: CancellationException) {
            assertEquals(0, deleted)
        }
    }

    @Test
    fun `whether the destination is new is asked before the PDF is prepared`() = runBlocking {
        val order = mutableListOf<String>()
        savePdfCopy({ order += "prepare"; "/docs/a/document.pdf" }, { order += "copy"; true }, { order += "isNew"; true }, delete)
        assertEquals(listOf("isNew", "prepare", "copy"), order)
    }
}
