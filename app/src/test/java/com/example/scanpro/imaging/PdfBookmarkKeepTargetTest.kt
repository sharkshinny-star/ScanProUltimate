package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitWidthDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bookmarks editor (N5): a bookmark whose target was not changed keeps the destination the file gave it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfBookmarkKeepTargetTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test
    fun aRenamedBookmarkKeepsItsPlaceOnThePageAndAMovedOneGetsANewTarget() {
        val file = folder.newFile("fit.pdf")
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }
            val outline = PDDocumentOutline()
            outline.addLast(PDOutlineItem().apply {
                title = "Half way down"
                destination = PDPageFitWidthDestination().apply { page = doc.getPage(1); top = 420 }
            })
            outline.addLast(PDOutlineItem().apply {
                title = "Moved"
                destination = PDPageFitWidthDestination().apply { page = doc.getPage(1); top = 300 }
            })
            doc.documentCatalog.documentOutline = outline
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val read = PdfBookmarkTools.read(doc).bookmarks
            assertEquals(listOf(1, 1), read.map { it.page })
            PdfBookmarkTools.writeOutline(doc, listOf(read[0].copy(title = "Renamed"), read[1].copy(page = 2)))
            val items = doc.documentCatalog.documentOutline.children().toList()
            assertEquals(listOf("Renamed", "Moved"), items.map { it.title })
            val kept = items[0].destination
            assertTrue("kept as $kept", kept is PDPageFitWidthDestination)
            assertEquals(420, (kept as PDPageFitWidthDestination).top)
            assertTrue(items[1].destination is PDPageFitDestination)
            assertEquals(2, doc.pages.indexOf(items[1].findDestinationPage(doc)))
        }
    }
}
