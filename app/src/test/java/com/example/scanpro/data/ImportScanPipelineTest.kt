package com.example.scanpro.data

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T51: pages from the compatibility scanner (ML Kit) go through the same pipeline as camera pages. */
class ImportScanPipelineTest : RepositoryTestBase() {
    @org.junit.Before fun fakePdf() { repository.importPdfWriter = { _, destination, _ -> destination.writeText("%PDF fake") } }

    private fun delivered(vararg names: String): List<Uri> = names.map { name ->
        Uri.fromFile(File(context.cacheDir, name).apply { writeText("raw $name") })
    }

    @Test fun pagesGetTheLookTheyAreGivenNotOriginal() = runBlocking {
        val doc = repository.importScan(null, delivered("a.jpg", "b.jpg"), PdfQuality.BALANCED, autoTitle = false, filters = listOf(PageFilter.AUTO, PageFilter.AUTO))
        assertEquals(listOf(PageFilter.AUTO, PageFilter.AUTO), doc.pages.sortedBy { it.position }.map { it.filter })
        assertTrue("every page was drawn with that look", renders.filter { it.file.name.startsWith("page_") }.all { it.filter == PageFilter.AUTO })
    }

    /** The Enhance pass was removed from pages (owner, 2026-12-18): a page that is given no adjustments starts with it off. */
    @Test fun pagesStartWithEnhanceOff() = runBlocking {
        val doc = repository.importScan(null, delivered("g.jpg"), PdfQuality.BALANCED, autoTitle = false, filters = listOf(PageFilter.AUTO))
        assertFalse(doc.pages.single().adjustments.enhance)
        assertTrue(renders.filter { it.file.name.startsWith("page_") }.all { !it.adjustments.enhance })
    }

    /** T51b: Settings' "Enhance photos automatically" reaches pages from the Google ML Kit AI Scanner. */
    @Test fun theEnhanceSettingIsTheStartingSwitchOfEveryPage() = runBlocking {
        val off = repository.importScan(null, delivered("h.jpg", "i.jpg"), PdfQuality.BALANCED, autoTitle = false,
            filters = listOf(PageFilter.AUTO, PageFilter.AUTO), adjustments = List(2) { PageAdjustments(enhance = false) })
        assertTrue(off.pages.all { !it.adjustments.enhance })
        assertTrue(renders.filter { it.file.name.startsWith("page_") }.takeLast(2).all { !it.adjustments.enhance })
        val on = repository.importScan(null, delivered("j.jpg"), PdfQuality.BALANCED, autoTitle = false,
            filters = listOf(PageFilter.AUTO), adjustments = listOf(PageAdjustments(enhance = true)))
        assertTrue(on.pages.single().adjustments.enhance)
    }

    @Test fun withNoLookGivenPagesStayAsDelivered() = runBlocking {
        val doc = repository.importScan(null, delivered("c.jpg"), PdfQuality.BALANCED, autoTitle = false)
        assertEquals(PageFilter.ORIGINAL, doc.pages.single().filter)
    }

    @Test fun theDeliveredPictureIsKeptAsTheRawSourceSoOriginalAndUndoWork() = runBlocking {
        val doc = repository.importScan(null, delivered("d.jpg"), PdfQuality.BALANCED, autoTitle = false, filters = listOf(PageFilter.BW))
        val page = doc.pages.single()
        assertEquals("raw d.jpg", File(page.sourcePath).readText())
        assertTrue("the drawn page is a separate file", page.sourcePath != page.imagePath)
        assertEquals(PageFilter.BW, page.filter)
    }

    @Test fun theScannersOwnPdfIsNotUsedWhenPagesCame() = runBlocking {
        // A PDF that does not even exist: importing it would fail. Pages came, so it is never opened.
        val missingPdf = Uri.fromFile(File(context.cacheDir, "scanner-made.pdf"))
        val doc = repository.importScan(missingPdf, delivered("e.jpg", "f.jpg"), PdfQuality.BALANCED, autoTitle = false)
        assertEquals(2, doc.pages.size)
    }
}
