package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.pages.defaultSplitSize
import com.example.scanpro.feature.tools.pages.splitSizeLimit
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** E9: Split by chapter (the bookmarks) and by file size (each part under a limit). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SplitPlansTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "split-plans-test").apply { deleteRecursively(); mkdirs() }
    }

    private fun mark(title: String, page: Int, level: Int = 0) = PdfBookmarkTools.Bookmark(title, page, level)

    @Test
    fun eachTopLevelBookmarkStartsAChapter() {
        val parts = PdfSplitPlans.bookmarkParts(listOf(mark("One", 0), mark("Two", 3), mark("Three", 7)), 10)
        assertEquals(listOf("One" to 1..3, "Two" to 4..7, "Three" to 8..10), parts.map { it.title to it.pages })
    }

    @Test
    fun pagesBeforeTheFirstChapterMakeAPartOfTheirOwn() {
        val parts = PdfSplitPlans.bookmarkParts(listOf(mark("A", 2), mark("B", 5)), 8)
        assertNull(parts[0].title)
        assertEquals(listOf(1..2, 3..5, 6..8), parts.map { it.pages })
    }

    @Test
    fun aSingleRootBookmarkGivesWayToTheChaptersUnderIt() {
        val bookmarks = listOf(mark("Book", 0), mark("Part 1", 0, 1), mark("Part 2", 4, 1), mark("Detail", 5, 2))
        val parts = PdfSplitPlans.bookmarkParts(bookmarks, 9)
        assertEquals(listOf("Part 1" to 1..4, "Part 2" to 5..9), parts.map { it.title to it.pages })
    }

    @Test
    fun brokenOrRepeatedBookmarksCountOnce() {
        val bookmarks = listOf(mark("Nowhere", -1), mark("A", 0), mark("A again", 0), mark("B", 2), mark("Past the end", 50))
        val parts = PdfSplitPlans.bookmarkParts(bookmarks, 4)
        assertEquals(listOf("A" to 1..2, "B" to 3..4), parts.map { it.title to it.pages })
        assertTrue(PdfSplitPlans.bookmarkParts(emptyList(), 4).isEmpty())
        assertTrue(PdfSplitPlans.bookmarkParts(listOf(mark("Only", 0)), 4).isEmpty())
    }

    @Test
    fun splitByChapterNamesEachFileAfterItsBookmark() = runBlocking {
        val source = File(dir, "book.pdf")
        PDDocument().use { doc ->
            repeat(6) { doc.addPage(PDPage()) }
            val outline = PDDocumentOutline()
            listOf("Intro" to 0, "Chapter: one" to 2, "z".repeat(59) + "\uD83D\uDE00tail" to 4).forEach { (title, page) ->
                outline.addLast(PDOutlineItem().apply {
                    this.title = title
                    destination = PDPageFitDestination().apply { this.page = doc.getPage(page) }
                })
            }
            doc.documentCatalog.documentOutline = outline
            doc.save(source)
        }
        val out = File(dir, "out").apply { mkdirs() }

        val files = PdfToolsEngine.splitPdf(context, Uri.fromFile(source), SplitMode.BY_BOOKMARKS, outputDir = out)

        assertEquals(listOf("book 01 Intro.pdf", "book 02 Chapter_ one.pdf", "book 03 ${"z".repeat(59)}.pdf"), files.map { it.name })
        files.forEach { file -> PDDocument.load(file).use { assertEquals(2, it.numberOfPages) } }
        // Each part keeps its own chapter's bookmark.
        PDDocument.load(files[1]).use { assertEquals("Chapter: one", it.documentCatalog.documentOutline.firstChild.title) }
    }

    @Test
    fun sizePlanPacksPagesUnderTheLimit() {
        PDDocument().use { doc ->
            repeat(6) { addPageWithContent(doc, 40_000) }
            val parts = PdfSplitPlans.planBySize(doc, 100_000)
            assertEquals(listOf(1..2, 3..4, 5..6), parts)
        }
    }

    @Test
    fun aPictureSharedByEveryPageCountsOncePerPart() {
        PDDocument().use { doc ->
            val shared = sharedResources(doc, 60_000)
            repeat(6) { addPageWithContent(doc, 10_000, shared) }
            // Counted once: 1.5 + 60 + 3 x 10 KB fit in 100 KB; counted per page, no two pages would.
            assertEquals(listOf(1..3, 4..6), PdfSplitPlans.planBySize(doc, 100_000))
        }
    }

    @Test
    fun aPageLargerThanTheLimitGetsAPartToItself() {
        PDDocument().use { doc ->
            addPageWithContent(doc, 10_000)
            addPageWithContent(doc, 150_000)
            addPageWithContent(doc, 10_000)
            assertEquals(listOf(1..1, 2..2, 3..3), PdfSplitPlans.planBySize(doc, 100_000))
        }
    }

    @Test
    fun splitBySizeKeepsEveryFileUnderTheLimitAndEveryPage() = runBlocking {
        val source = File(dir, "big.pdf")
        PDDocument().use { doc ->
            val shared = sharedResources(doc, 30_000)
            repeat(9) { addPageWithContent(doc, 25_000, shared) }
            doc.save(source)
        }
        val out = File(dir, "out-size").apply { mkdirs() }
        val limit = 90_000L

        val files = PdfToolsEngine.splitPdf(context, Uri.fromFile(source), SplitMode.BY_SIZE, outputDir = out, maxPartBytes = limit)

        assertTrue("more than one part: ${files.size}", files.size > 1)
        files.forEach { assertTrue("${it.name} is ${it.length()} bytes", it.length() <= limit) }
        assertEquals(9, files.sumOf { file -> PDDocument.load(file).use { it.numberOfPages } })
    }

    @Test
    fun sizeFieldReadsMegabytes() {
        assertEquals(1_500_000L, splitSizeLimit("1.5"))
        assertEquals(2_500_000L, splitSizeLimit(" 2,5 "))
        assertNull(splitSizeLimit(""))
        assertNull(splitSizeLimit("0"))
        assertNull(splitSizeLimit("."))
        assertEquals("20", defaultSplitSize(24_000_000L))
        assertEquals("1", defaultSplitSize(800_000L))
        // C09: Android 7 writes sizes with 1,048,576 bytes to the megabyte, so the field counts the same way there.
        assertEquals(1_000_000L, com.example.scanpro.feature.tools.pages.phoneMegabyte(26))
        assertEquals(1_048_576L, com.example.scanpro.feature.tools.pages.phoneMegabyte(25))
        assertEquals(10_485_760L, splitSizeLimit("10", megabyte = 1_048_576L))
        assertEquals("20", defaultSplitSize(24_000_000L, megabyte = 1_048_576L))
        assertEquals("10", defaultSplitSize(20_500_000L, megabyte = 1_048_576L))
    }

    /** A page whose contents are [bytes] long (letters and digits only: nothing a parser could take for a keyword). */
    private fun addPageWithContent(doc: PDDocument, bytes: Int, resources: PDResources? = null) {
        val page = PDPage()
        val stream = PDStream(doc)
        stream.createOutputStream().use { out -> out.write(filler(bytes)) }
        page.setContents(stream)
        if (resources != null) page.resources = resources
        doc.addPage(page)
    }

    private fun sharedResources(doc: PDDocument, bytes: Int): PDResources {
        val form = PDFormXObject(PDStream(doc).apply { createOutputStream().use { it.write(filler(bytes)) } })
        return PDResources().apply { put(COSName.getPDFName("Shared"), form) }
    }

    private fun filler(bytes: Int): ByteArray {
        val alphabet = "0123456789ABCDF ".toByteArray()
        return ByteArray(bytes) { alphabet[(it * 7 + it / 13) % alphabet.size] }
    }
}
