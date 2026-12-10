package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/**
 * Make searchable end to end (TOOLS-E2E-2): the system renderer is a stand-in that reports [FakeRenderer.pageCount]
 * pages and draws nothing, and the OCR is faked to read "Hello" on every page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [MakeSearchableEndToEndTest.FakeRenderer::class, MakeSearchableEndToEndTest.FakePage::class])
class MakeSearchableEndToEndTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    /** Stands in for the system renderer, which does not run on the JVM. */
    @Implements(PdfRenderer::class)
    class FakeRenderer {
        @Implementation
        protected fun __constructor__(input: ParcelFileDescriptor) = Unit

        @Implementation
        protected fun getPageCount(): Int = pageCount

        @Implementation
        protected fun openPage(index: Int): PdfRenderer.Page {
            require(index in 0 until pageCount) { "Invalid page index" }
            return Shadow.newInstanceOf(PdfRenderer.Page::class.java)
        }

        @Implementation
        protected fun close() = Unit

        companion object {
            var pageCount = 0
        }
    }

    @Implements(PdfRenderer.Page::class)
    class FakePage {
        @Implementation
        protected fun getWidth(): Int = 612

        @Implementation
        protected fun getHeight(): Int = 792

        @Implementation
        protected fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) = Unit

        @Implementation
        protected fun close() = Unit
    }

    private class HelloOcr(context: Context) : OcrEngine(context) {
        override suspend fun prepare(script: OcrScript) = Unit
        override suspend fun recognizeDetailed(file: File, script: OcrScript): OcrResult =
            OcrResult("Hello", listOf(OcrWord("Hello", 0.1f, 0.1f, 0.3f, 0.15f)))
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "make-searchable-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun aScannedPageGetsTheOcrTextInItsTextLayer() {
        val input = pdf("scan.pdf", listOf(null))
        FakeRenderer.pageCount = 1

        val outcome = run(input)

        assertNotNull(outcome.outputFile)
        assertEquals(1, outcome.madeSearchable)
        assertTrue(textOf(outcome.outputFile!!).contains("Hello"))
    }

    @Test
    fun aPdfThatAlreadyHasTextIsLeftAloneAndNothingIsSaved() {
        val input = pdf("typed.pdf", listOf("Typed words already here on this page"))
        FakeRenderer.pageCount = 1

        val outcome = run(input)

        assertNull(outcome.outputFile)
        assertEquals(1, outcome.alreadyHadText)
    }

    @Test
    fun aPageTheRendererDoesNotHaveIsCountedAsNoTextInsteadOfFailing() {
        // PDFBox counts two pages; the renderer only has one.
        val input = pdf("short.pdf", listOf(null, null))
        FakeRenderer.pageCount = 1

        val outcome = run(input)

        assertNotNull(outcome.outputFile)
        assertEquals(2, outcome.pageCount)
        assertEquals(1, outcome.madeSearchable)
        assertEquals(1, outcome.noTextFound)
        assertTrue(textOf(outcome.outputFile!!).contains("Hello"))
    }

    private fun run(input: File): PdfOcrOutcome = runBlocking {
        PdfOcrEngine.makeSearchable(context, Uri.fromFile(input), OcrScript.LATIN, HelloOcr(context), File(dir, "out_${input.name}"))
    }

    private fun textOf(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    /** A PDF with one page per entry; a null entry is a blank page, like a scan with no text layer. */
    private fun pdf(name: String, pageTexts: List<String?>): File {
        val file = File(dir, name)
        PDDocument().use { document ->
            pageTexts.forEach { text ->
                val page = PDPage()
                document.addPage(page)
                if (text != null) {
                    PDPageContentStream(document, page).use { stream ->
                        stream.beginText()
                        stream.setFont(PDType1Font.HELVETICA, 12f)
                        stream.newLineAtOffset(50f, 700f)
                        stream.showText(text)
                        stream.endText()
                    }
                }
            }
            document.save(file)
        }
        return file
    }
}
