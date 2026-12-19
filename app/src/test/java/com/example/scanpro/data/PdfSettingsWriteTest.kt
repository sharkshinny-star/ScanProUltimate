package com.example.scanpro.data

import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.stalePdfMarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review 2026-12-19 #6: PDF settings write only their own columns (with the stale marker), so page text committed by
 * the text reader is never written back from an older read of the document.
 */
class PdfSettingsWriteTest : RepositoryTestBase() {
    @Test fun settingsKeepPageTextAndMarkThePdfStale() = runBlocking {
        val doc = newDocument(2)
        // The text reader commits recognised text after the document was first loaded.
        withIo { db.saveDocument(doc.copy(pages = doc.pages.map { it.copy(ocrText = "read ${it.position}") })) }
        repository.setPdfQuality(doc.id, PdfQuality.SMALL)
        repository.setPdfPageSize(doc.id, PdfPageSize.LETTER)
        repository.setSearchablePdf(doc.id, false)
        repository.setPageNumbers(doc.id, true)
        val after = load(doc.id)!!
        assertEquals(PdfQuality.SMALL, after.pdfQuality)
        assertEquals(PdfPageSize.LETTER, after.pdfPageSize)
        assertEquals(false, after.searchablePdf)
        assertEquals(true, after.pageNumbers)
        assertEquals(listOf("read 0", "read 1"), after.pages.sortedBy { it.position }.map { it.ocrText })
        assertTrue("rebuilt when next needed", after.stalePdfMarker.exists())
        assertTrue(after.updatedAt > doc.updatedAt)
    }

    private fun withIo(block: () -> Unit) = runBlocking(Dispatchers.IO) { block() }
}
