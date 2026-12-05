package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageXYZDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bookmarks editor (N5): the outline read as a list, edited, written back; headings suggested from text sizes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfBookmarkToolsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun item(title: String, page: PDPage, top: Int? = null) = PDOutlineItem().apply {
        this.title = title
        destination = if (top != null) PDPageXYZDestination().apply { this.page = page; this.top = top } else PDPageFitDestination().apply { this.page = page }
    }

    private fun text(cs: PDPageContentStream, font: PDFont, size: Float, x: Float, y: Float, line: String) {
        cs.beginText(); cs.setFont(font, size); cs.newLineAtOffset(x, y); cs.showText(line); cs.endText()
    }

    /** Four pages of text; bookmarks Intro (p1) > Background (p2) > Detail (p2, at 500), Results (p4), Web (a link). */
    private fun fixture(): File {
        val file = folder.newFile("book.pdf")
        PDDocument().use { doc ->
            repeat(4) { i ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs -> text(cs, PDType1Font.HELVETICA, 11f, 72f, 700f, "Body text on page ${i + 1}") }
            }
            doc.documentInformation.title = "Report"
            val outline = PDDocumentOutline()
            val intro = item("Intro", doc.getPage(0))
            val background = item("Background", doc.getPage(1))
            background.addLast(item("Detail", doc.getPage(1), top = 500))
            intro.addLast(background)
            outline.addLast(intro)
            outline.addLast(item("Results", doc.getPage(3)))
            outline.addLast(PDOutlineItem().apply { title = "Web"; action = PDActionURI().apply { uri = "https://example.org" } })
            doc.documentCatalog.documentOutline = outline
            doc.save(file)
        }
        return file
    }

    @Test
    fun readsTheOutlineAsALevelledList() {
        PDDocument.load(fixture()).use { doc ->
            val outline = PdfBookmarkTools.read(doc)
            assertEquals(4, outline.pageCount)
            assertEquals(listOf("Intro", "Background", "Detail", "Results", "Web"), outline.bookmarks.map { it.title })
            assertEquals(listOf(0, 1, 2, 0, 0), outline.bookmarks.map { it.level })
            assertEquals(listOf(0, 1, 1, 3, -1), outline.bookmarks.map { it.page })
            assertEquals(500f, outline.bookmarks[2].top)
            assertNull(outline.bookmarks[0].top)
        }
    }

    @Test
    fun editsRoundTripWithNestingAndKeepEverythingElse() {
        val source = fixture()
        val before = PDDocument.load(source).use { PDFTextStripper().getText(it) }
        var list = PDDocument.load(source).use { PdfBookmarkTools.read(it).bookmarks }
        // Rename Intro, move Results above Intro, delete Detail, add a nested bookmark under Results.
        list = list.toMutableList().also { it[0] = it[0].copy(title = "Introduction") }
        list = PdfBookmarkTools.moveUp(list, 3).first
        assertEquals(listOf("Results", "Intro", "Background", "Detail", "Web").map { if (it == "Intro") "Introduction" else it }, list.map { it.title })
        list = PdfBookmarkTools.delete(list, 3)
        val (added, at) = PdfBookmarkTools.insertAfter(list, 0, Bookmark("Table 1", page = 2))
        list = PdfBookmarkTools.indent(added, at)
        assertEquals(listOf(0, 1, 0, 1, 0), list.map { it.level })

        val out = folder.newFile("out.pdf")
        runBlocking { PdfBookmarkTools.save(context, Uri.fromFile(source), list, out) }
        PDDocument.load(out).use { doc ->
            val read = PdfBookmarkTools.read(doc).bookmarks
            assertEquals(listOf("Results", "Table 1", "Introduction", "Background", "Web"), read.map { it.title })
            assertEquals(listOf(0, 1, 0, 1, 0), read.map { it.level })
            assertEquals(listOf(3, 2, 0, 1, -1), read.map { it.page })
            // The web link keeps its own action.
            val web = doc.documentCatalog.documentOutline.children().last()
            assertEquals("https://example.org", (web.action as PDActionURI).uri)
            // Everything else as it was.
            assertEquals(4, doc.numberOfPages)
            assertEquals("Report", doc.documentInformation.title)
            assertEquals(before, PDFTextStripper().getText(doc))
        }
    }

    @Test
    fun anEmptyListRemovesTheOutline() {
        PDDocument.load(fixture()).use { doc ->
            PdfBookmarkTools.writeOutline(doc, emptyList())
            assertNull(doc.documentCatalog.cosObject.getDictionaryObject(COSName.OUTLINES))
        }
    }

    @Test
    fun listOperationsMoveWholeSubtrees() {
        val list = listOf(
            Bookmark("A", 0, 0), Bookmark("A1", 0, 1), Bookmark("A2", 0, 1), Bookmark("B", 1, 0), Bookmark("B1", 1, 1)
        )
        // Moving A down takes its children with it.
        val (down, newIndex) = PdfBookmarkTools.moveDown(list, 0)
        assertEquals(listOf("B", "B1", "A", "A1", "A2"), down.map { it.title })
        assertEquals(2, newIndex)
        // A2 cannot move down past its parent's last child.
        assertEquals(list, PdfBookmarkTools.moveDown(list, 2).first)
        // Indent B under A (with B1), then outdent it again.
        assertTrue(PdfBookmarkTools.canIndent(list, 3))
        val nested = PdfBookmarkTools.indent(list, 3)
        assertEquals(listOf(0, 1, 1, 1, 2), nested.map { it.level })
        assertEquals(list.map { it.level }, PdfBookmarkTools.outdent(nested, 3).map { it.level })
        // The first bookmark cannot be indented; a top-level one cannot be outdented.
        assertFalse(PdfBookmarkTools.canIndent(list, 0))
        assertFalse(PdfBookmarkTools.canOutdent(list, 0))
        // Deleting A lifts its children.
        assertEquals(listOf("A1" to 0, "A2" to 0, "B" to 0, "B1" to 1), PdfBookmarkTools.delete(list, 0).map { it.title to it.level })
    }

    @Test
    fun headingsComeFromSizeBandsAndNumbers() {
        val file = folder.newFile("headings.pdf")
        val bold = PDType1Font.HELVETICA_BOLD
        val body = PDType1Font.HELVETICA
        val lorem = "The quick brown fox jumps over the lazy dog again and again"
        PDDocument().use { doc ->
            for ((p, heads) in listOf(listOf("Introduction", "1.1 Background"), listOf("Methods", "2.1 Data"), listOf("Results", "Further work")).withIndex()) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    text(cs, bold, 20f, 72f, 760f, heads[0])
                    for (k in 0 until 8) text(cs, body, 11f, 72f, 720f - k * 16f, lorem)
                    text(cs, bold, 14f, 72f, 560f, heads[1])
                    for (k in 0 until 8) text(cs, body, 11f, 72f, 530f - k * 16f, lorem)
                    // A running footer on every page: not a heading.
                    text(cs, body, 9f, 72f, 40f, "Annual report page ${p + 1}")
                }
            }
            doc.save(file)
        }
        val found = runBlocking { PdfBookmarkTools.suggestHeadings(context, Uri.fromFile(file)) }
        assertEquals(listOf("Introduction", "1.1 Background", "Methods", "2.1 Data", "Results", "Further work"), found.map { it.title })
        assertEquals(listOf(0, 1, 0, 1, 0, 1), found.map { it.level })
        assertEquals(listOf(0, 0, 1, 1, 2, 2), found.map { it.page })
        // Each lands at its heading: the top is just above the line.
        val top = found[0].top
        assertNotNull(top)
        assertTrue("top $top", top!! in 770f..800f)
    }
}
