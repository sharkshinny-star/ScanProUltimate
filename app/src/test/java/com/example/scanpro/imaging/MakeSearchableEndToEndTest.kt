package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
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

/**
 * Make searchable end to end (TOOLS-E2E-2): the system renderer is the shared [FakePdfRenderer] stand-in with
 * plain pages, and the OCR is faked to read "Hello" on every page.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class MakeSearchableEndToEndTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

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
        FakePdfRenderer.reset(1)

        val outcome = run(input)

        assertNotNull(outcome.outputFile)
        assertEquals(1, outcome.madeSearchable)
        assertTrue(textOf(outcome.outputFile!!).contains("Hello"))
    }

    @Test
    fun aPdfThatAlreadyHasTextIsLeftAloneAndNothingIsSaved() {
        val input = pdf("typed.pdf", listOf("Typed words already here on this page"))
        FakePdfRenderer.reset(1)

        val outcome = run(input)

        assertNull(outcome.outputFile)
        assertEquals(1, outcome.alreadyHadText)
    }

    @Test
    fun aPageTheRendererDoesNotHaveIsCountedAsNoTextInsteadOfFailing() {
        // PDFBox counts two pages; the renderer only has one.
        val input = pdf("short.pdf", listOf(null, null))
        FakePdfRenderer.reset(1)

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
