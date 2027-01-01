package com.example.scanpro.feature.tools.edit.doc

import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocEditTool
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F887: the page being typed on is taken out of the PDF once and kept, so a pause in typing costs that page and not the
 * whole PDF. Every way to the other pages (bookmarks, links) must be cut, or the copy is as big as the PDF.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PageAloneTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val kept = File(context.cacheDir, "pdfedit_doc")

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        kept.deleteRecursively()
    }

    /** [pages] pages with a picture each that does not get smaller, a bookmark to every one and links from each to the next and the first. */
    private fun pdf(pages: Int = 5): File = File.createTempFile("alone", ".pdf", context.cacheDir).also { file ->
        PDDocument().use { doc ->
            val all = List(pages) { PDPage(PDRectangle.A4).also(doc::addPage) }
            val outline = PDDocumentOutline().also { doc.documentCatalog.documentOutline = it }
            val random = java.util.Random(7)
            all.forEachIndexed { i, page ->
                val noise = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
                for (y in 0 until 120) for (x in 0 until 120) noise.setPixel(x, y, random.nextInt() or (0xFF shl 24))
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(LosslessFactory.createFromImage(doc, noise), 72f, 200f)
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Words of page ${i + 1}"); cs.endText()
                }
                outline.addLast(PDOutlineItem().apply { title = "Page ${i + 1}"; destination = PDPageFitDestination().also { it.page = page } })
                page.annotations = listOf(0, (i + 1) % pages).map { to ->
                    PDAnnotationLink().apply {
                        rectangle = PDRectangle(72f, 100f, 50f, 20f)
                        action = PDActionGoTo().apply { destination = PDPageFitDestination().also { it.page = all[to] } }
                    }
                }
            }
            doc.save(file)
        }
    }

    private fun words(file: File) = PDDocument.load(file).use { doc -> List(doc.numberOfPages) { page -> PdfTextEditor.lines(doc, page).joinToString(" ") { it.text } } }

    private fun pixels(bitmap: Bitmap) = IntArray(bitmap.width * bitmap.height).also { bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }

    @Test fun onePageOfAPdfWithBookmarksAndLinksIsSmallAndLooksTheSame() {
        val file = pdf()
        val alone = File(context.cacheDir, "alone_out.pdf")
        for (page in listOf(0, 2, 4)) {
            DocEditTool.pageAlone(file, page, alone)
            assertEquals(listOf("Words of page ${page + 1}"), words(alone))
            assertTrue("${alone.length()} bytes of ${file.length()}", alone.length() < file.length() / 3)
            assertTrue(
                "drawn as in the PDF",
                pixels(DocRenderedPages.render(file, page, 300)).contentEquals(pixels(DocRenderedPages.render(alone, 0, 300)))
            )
        }
        assertEquals("the PDF itself is untouched", 5, words(file).size)
    }

    @Test fun aPageIsTakenOutOnceAndTheLastThreeAreKept() = runBlocking {
        val file = pdf()
        val source = PdfDocPageSource(context, Uri.fromFile(file))
        val model = PdfDocPageSource.extract(context, Uri.fromFile(file))
        fun names() = kept.listFiles().orEmpty().map { it.name }.filter { it.startsWith("page_") }
        suspend fun ask(page: Int) { source.editedPage(page, model, model, 200) }

        ask(1)
        val first = names()
        assertEquals(1, first.size)
        ask(1)
        assertEquals("the same copy again", first, names())
        ask(2); ask(3); ask(1)
        assertEquals(3, names().size)
        assertTrue(names().containsAll(first))
        ask(4)
        assertEquals("page 2 was used longest ago", setOf("page_1", "page_3", "page_4"), names().map { it.substring(0, 6) }.toSet())
        assertEquals("nothing else is left behind", emptyList<String>(), kept.listFiles().orEmpty().map { it.name }.filter { it.startsWith("out_") })

        source.close()
        val until = System.currentTimeMillis() + 10_000
        while (names().isNotEmpty()) { check(System.currentTimeMillis() < until) { "copies left: ${names()}" }; Thread.sleep(20) }
    }

    /** F962: the page is written by a step that does not notice the stop; left at any moment, no copy of it may stay. */
    @Test fun leavingWhileAPageIsTakenOutLeavesNoCopyOfIt() = runBlocking {
        val file = pdf()
        val model = PdfDocPageSource.extract(context, Uri.fromFile(file))
        for (wait in listOf(0L, 5L, 20L, 60L, 150L)) {
            val source = PdfDocPageSource(context, Uri.fromFile(file))
            val asked = launch(Dispatchers.Default) { source.editedPage(1, model, model, 200) }
            delay(wait)
            asked.cancel()
            source.close()
            asked.join()
            fun left() = listOf(kept, context.cacheDir).flatMap { dir -> dir.listFiles().orEmpty().toList() }.map { it.name }.filter { it.startsWith("page_") || it.startsWith("pdfedit_docsrc") }
            val until = System.currentTimeMillis() + 10_000
            while (left().isNotEmpty()) { check(System.currentTimeMillis() < until) { "left after $wait ms: ${left()}" }; Thread.sleep(20) }
        }
    }

    /** F1050: left while the PDF itself is being copied, the whole copy stayed: the stopped step forgot the file it had just made. */
    @Test fun leavingWhileThePdfIsCopiedLeavesNoCopyOfIt() = runBlocking {
        val file = pdf()
        val model = PdfDocPageSource.extract(context, Uri.fromFile(file))
        val uri = Uri.parse("content://slow/document.pdf")
        val started = CountDownLatch(1); val release = CountDownLatch(1)
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { started.countDown(); release.await(20, TimeUnit.SECONDS); file.inputStream() }
        fun left() = context.cacheDir.listFiles().orEmpty().map { it.name }.filter { it.startsWith("pdfedit_docsrc") }
        val before = left()
        val source = PdfDocPageSource(context, uri)
        val asked = launch(Dispatchers.Default) { source.editedPage(1, model, model, 200) }
        assertTrue("the copy has begun", started.await(20, TimeUnit.SECONDS))
        asked.cancel()
        source.close()
        release.countDown()
        asked.join()
        assertEquals(before, left())
    }
}
