package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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

    /** Reads "Hello", except on the calls (from 1) where [errorAt] gives an error to throw. */
    private class FailingOcr(context: Context, private val errorAt: (call: Int) -> Exception?) : OcrEngine(context) {
        var calls = 0
        override suspend fun prepare(script: OcrScript) = Unit
        override suspend fun recognizeDetailed(file: File, script: OcrScript): OcrResult {
            errorAt(++calls)?.let { throw it }
            return OcrResult("Hello", listOf(OcrWord("Hello", 0.1f, 0.1f, 0.3f, 0.15f)))
        }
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

    @Test
    fun onePageThatCannotBeReadKeepsThePagesThatWere() {
        val input = pdf("bad-page.pdf", List(3) { null })
        FakePdfRenderer.reset(3)

        val outcome = run(input, FailingOcr(context) { if (it == 2) timedOut() else null })

        assertEquals(2, outcome.madeSearchable)
        assertEquals(1, outcome.notRead)
        assertEquals(0, outcome.noTextFound)
        val saved = outcome.outputFile!!
        assertEquals(listOf(true, false, true), (1..3).map { textOf(saved, it).contains("Hello") })
    }

    @Test
    fun aRecogniserThatNeverAnswersIsGivenUpAfterThreePagesAndTheReasonIsShown() {
        val input = pdf("stuck.pdf", List(5) { null })
        FakePdfRenderer.reset(5)
        val ocr = FailingOcr(context) { timedOut() }

        val error = assertThrows(UserFacingException::class.java) { run(input, ocr) }

        assertEquals(R.string.msg_ocr_timed_out, error.messageRes)
        assertEquals(3, ocr.calls)
        assertFalse(outputOf(input).exists())
    }

    @Test
    fun pagesAfterTheRecogniserGotStuckAreCountedAsNotRead() {
        val input = pdf("stuck-later.pdf", List(6) { null })
        FakePdfRenderer.reset(6)
        val ocr = FailingOcr(context) { if (it > 1) timedOut() else null }

        val outcome = run(input, ocr)

        assertEquals(4, ocr.calls)
        assertEquals(1, outcome.madeSearchable)
        assertEquals(5, outcome.notRead)
    }

    @Test
    fun cancellingOrAFullPhoneStillStopsTheRunAndLeavesNoFile() {
        val input = pdf("stopped.pdf", List(3) { null })
        FakePdfRenderer.reset(3)

        assertThrows(CancellationException::class.java) {
            run(input, FailingOcr(context) { if (it == 2) CancellationException("cancelled") else null })
        }
        assertFalse(outputOf(input).exists())
        assertThrows(IOException::class.java) {
            run(input, FailingOcr(context) { if (it == 2) IOException("write failed: ENOSPC (No space left on device)") else null })
        }
        assertFalse(outputOf(input).exists())
    }

    private fun timedOut() = UserFacingException(R.string.msg_ocr_timed_out)

    private fun outputOf(input: File) = File(dir, "out_${input.name}")

    private fun run(input: File, ocr: OcrEngine = HelloOcr(context)): PdfOcrOutcome = runBlocking {
        PdfOcrEngine.makeSearchable(context, Uri.fromFile(input), OcrScript.LATIN, ocr, outputOf(input))
    }

    private fun textOf(file: File, page: Int): String = PDDocument.load(file).use {
        PDFTextStripper().apply { startPage = page; endPage = page }.getText(it)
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
