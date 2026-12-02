package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentNameDictionary
import com.tom_roush.pdfbox.pdmodel.PDDestinationNameTreeNode
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Review of F303 (Bookmarks editor): saving rebuilt every bookmark as "the whole page", so a LaTeX-style bookmark
 * (a named destination at a height on the page) lost where it scrolled to even when nobody touched it, along with its
 * colour; a web-link bookmark keeps its link.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BookmarkReviewFixesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    @Test
    fun untouchedBookmarksKeepTheirOwnTargetAndColour() {
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage()) }
            val tree = PDDestinationNameTreeNode().apply {
                names = mapOf("chap2" to PDPageXYZDestination().apply { page = doc.getPage(1); top = 500 })
            }
            doc.documentCatalog.names = PDDocumentNameDictionary(doc.documentCatalog).apply { dests = tree }
            val outline = PDDocumentOutline()
            outline.addLast(PDOutlineItem().apply {
                title = "Chapter 2"
                destination = PDNamedDestination("chap2")
                textColor = PDColor(floatArrayOf(1f, 0f, 0f), PDDeviceRGB.INSTANCE)
            })
            outline.addLast(PDOutlineItem().apply { title = "Website"; action = PDActionURI().apply { uri = "https://example.com" } })
            doc.documentCatalog.documentOutline = outline

            val read = PdfBookmarkTools.read(doc).bookmarks
            assertEquals(1, read[0].page)
            // The user renames the first one only; its target is not touched.
            PdfBookmarkTools.writeOutline(doc, listOf(read[0].copy(title = "Chapter two"), read[1]))

            val first = doc.documentCatalog.documentOutline.firstChild
            assertEquals("Chapter two", first.title)
            assertEquals(COSString("chap2"), first.cosObject.getDictionaryObject(COSName.DEST))
            assertNotNull(first.cosObject.getDictionaryObject(COSName.C))
            val second = first.nextSibling
            assertTrue((second.action as PDActionURI).uri == "https://example.com")
        }
    }

    @Test
    fun aBookmarkSentToAnotherPageGetsANewTarget() {
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage()) }
            val outline = PDDocumentOutline()
            outline.addLast(PDOutlineItem().apply { title = "Moved"; destination = PDPageXYZDestination().apply { page = doc.getPage(0); top = 400 } })
            doc.documentCatalog.documentOutline = outline

            val read = PdfBookmarkTools.read(doc).bookmarks
            PdfBookmarkTools.writeOutline(doc, listOf(read[0].copy(page = 2, top = null)))

            val item = doc.documentCatalog.documentOutline.firstChild
            assertEquals(2, doc.pages.indexOf(item.findDestinationPage(doc)))
        }
    }
}
