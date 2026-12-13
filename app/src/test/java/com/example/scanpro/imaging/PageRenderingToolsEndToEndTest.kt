package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Greyscale, Invert colours, Remove blank pages and PDF to images end to end (TOOLS-E2E-5): Robolectric's PdfRenderer
 * reports no pages, so these engines were only tested through fake draw functions. Here the shared [FakePdfRenderer]
 * stands in for the system renderer and each test runs the engine function the tool screen calls.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class PageRenderingToolsEndToEndTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    private val sizes = listOf(612 to 792, 842 to 595, 300 to 400)

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        FakePdfRenderer.reset()
        dir = File(context.cacheDir, "page-rendering-e2e").apply { deleteRecursively(); mkdirs() }
    }

    // ---- Greyscale and Invert colours ----------------------------------------------------------------------------

    @Test
    fun greyscaleKeepsThePageCountAndEveryPageSize() {
        val input = pdf("in.pdf", sizes)
        FakePdfRenderer.pageSizes = sizes
        FakePdfRenderer.inkedPages = setOf(0)
        val out = File(dir, "grey.pdf")

        val result = runBlocking { PdfCleanupTools.greyscale(context, Uri.fromFile(input), out) }

        assertEquals(3, result.pageCount)
        assertEquals(sizes, pageSizesOf(out))
    }

    @Test
    fun invertKeepsThePageCountAndSizesAndTurnsWhitePaperDark() {
        val input = pdf("in.pdf", sizes)
        FakePdfRenderer.pageSizes = sizes
        val out = File(dir, "invert.pdf")

        val result = runBlocking { PdfCleanupTools.invertColors(context, Uri.fromFile(input), out) }

        assertEquals(3, result.pageCount)
        assertEquals(sizes, pageSizesOf(out))
        PDDocument.load(out).use { doc ->
            val resources = doc.getPage(0).resources
            val image = resources.xObjectNames.map { resources.getXObject(it) }.filterIsInstance<PDImageXObject>().single()
            val pixel = image.image.getPixel(image.width / 2, image.height / 2)
            assertTrue("paper should be dark, was ${Integer.toHexString(pixel)}", PdfCleanupTools.greyLevel(pixel) < 40)
        }
    }

    @Test
    fun cancellingGreyscaleAfterTheFirstPageLeavesNoOutput() {
        val input = pdf("in.pdf", sizes)
        FakePdfRenderer.pageSizes = sizes
        val out = File(dir, "grey.pdf")

        val failure = cancelAfterFirstPage { onProgress -> PdfCleanupTools.greyscale(context, Uri.fromFile(input), out, onProgress) }

        assertNotNull(failure)
        assertFalse(out.exists())
    }

    @Test
    fun cancellingInvertAfterTheFirstPageLeavesNoOutput() {
        val input = pdf("in.pdf", sizes)
        FakePdfRenderer.pageSizes = sizes
        val out = File(dir, "invert.pdf")

        val failure = cancelAfterFirstPage { onProgress -> PdfCleanupTools.invertColors(context, Uri.fromFile(input), out, onProgress) }

        assertNotNull(failure)
        assertFalse(out.exists())
    }

    // ---- Remove blank pages --------------------------------------------------------------------------------------

    @Test
    fun onlyThePageWithNoInkAndNoTextIsFoundBlankAndRemovingItKeepsTheOthers() {
        // Page 1 is drawn with ink, page 2 draws nothing, page 3 draws nothing but has text in its text layer.
        val input = pdf("in.pdf", List(3) { 612 to 792 }, textOnPage = 2)
        FakePdfRenderer.reset(3)
        FakePdfRenderer.inkedPages = setOf(0)

        val scan = runBlocking { PdfCleanupTools.findBlankPages(context, Uri.fromFile(input)) }

        assertEquals(3, scan.pageCount)
        assertEquals(listOf(1), scan.blankPages)
        val out = File(dir, "kept.pdf")
        runBlocking { PdfCleanupTools.removePages(context, Uri.fromFile(input), scan.blankPages.toSet(), out) }
        PDDocument.load(out).use { assertEquals(2, it.numberOfPages) }
        assertTrue(input.exists())
    }

    // ---- PDF to images -------------------------------------------------------------------------------------------

    @Test
    fun pagesOneAndThreeAsPngGiveTwoDecodableImagesOfTheRightSize() {
        val input = pdf("report.pdf", sizes)
        FakePdfRenderer.pageSizes = sizes
        val outDir = File(dir, "images")

        val files = runBlocking {
            PdfToolsEngine.pdfToImages(context, Uri.fromFile(input), ImageExportFormat.PNG, outDir, pages = listOf(1, 3), scale = 1f)
        }

        assertEquals(2, files.size)
        assertEquals(files.toSet(), outDir.listFiles()!!.toSet())
        listOf(0, 2).zip(files).forEach { (index, file) ->
            assertTrue(file.name, file.name.endsWith("page ${"%03d".format(index + 1)}.png"))
            val bitmap = BitmapFactory.decodeFile(file.path)
            assertNotNull("${file.name} should decode", bitmap)
            assertEquals(sizes[index], bitmap.width to bitmap.height)
        }
    }

    @Test
    fun cancellingPdfToImagesAfterTheFirstPageLeavesTheFolderEmpty() {
        val input = pdf("report.pdf", sizes)
        FakePdfRenderer.pageSizes = sizes
        val outDir = File(dir, "images")

        val failure = cancelAfterFirstPage { onProgress ->
            PdfToolsEngine.pdfToImages(context, Uri.fromFile(input), ImageExportFormat.PNG, outDir, onProgress, scale = 1f)
        }

        assertNotNull(failure)
        assertEquals(0, outDir.listFiles()?.size ?: 0)
    }

    // ---- Helpers ---------------------------------------------------------------------------------------------------

    /** Runs [block] and cancels it when it reports its first page, as leaving the tool does; returns what it threw. */
    private fun cancelAfterFirstPage(block: suspend (onProgress: (Int, Int, String) -> Unit) -> Unit): Throwable? = runBlocking {
        var failure: Throwable? = null
        launch {
            val job = coroutineContext.job
            try {
                block { current, _, _ -> if (current == 1) job.cancel() }
            } catch (thrown: Throwable) {
                failure = thrown
            }
        }.join()
        failure
    }

    private fun pageSizesOf(file: File): List<Pair<Int, Int>> = PDDocument.load(file).use { doc ->
        doc.pages.map { it.mediaBox.width.toInt() to it.mediaBox.height.toInt() }
    }

    /** A PDF with a page of each size; [textOnPage] (0-based) gets a line of text. */
    private fun pdf(name: String, pageSizes: List<Pair<Int, Int>>, textOnPage: Int = -1): File {
        val file = File(dir, name)
        PDDocument().use { document ->
            pageSizes.forEachIndexed { i, (w, h) ->
                val page = PDPage(PDRectangle(w.toFloat(), h.toFloat()))
                document.addPage(page)
                if (i == textOnPage) {
                    PDPageContentStream(document, page).use { stream ->
                        stream.beginText()
                        stream.setFont(PDType1Font.HELVETICA, 12f)
                        stream.newLineAtOffset(50f, 100f)
                        stream.showText("Some words on this page")
                        stream.endText()
                    }
                }
            }
            document.save(file)
        }
        return file
    }
}
