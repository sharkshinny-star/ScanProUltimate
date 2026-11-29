package com.example.scanpro.imaging

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F295: finding and removing a watermark, and finding, replacing or removing page numbers a PDF already has. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfStampToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule val folder = TemporaryFolder()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    /** [pages] A4 pages, each with a body line, plus whatever [extra] draws on page index i. */
    private fun pdf(name: String, pages: Int = 3, extra: (PDDocument, PDPage, PDPageContentStream, Int) -> Unit = { _, _, _, _ -> }): File {
        val file = folder.newFile(name)
        PDDocument().use { doc ->
            repeat(pages) { i ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 600f)
                    cs.showText("Body text of the contract 2026"); cs.endText()
                    extra(doc, page, cs, i)
                }
            }
            doc.save(file)
        }
        return file
    }

    /** The words of [file] with all spacing removed: text at an angle comes out of the stripper in pieces. */
    private fun text(file: File) = PDDocument.load(file).use { PDFTextStripper().getText(it) }.filterNot { it.isWhitespace() }

    private fun load(file: File) = PDDocument.load(file)

    // ---------------------------------------------------------------- watermarks

    @Test fun scanProsOwnWatermarkIsFoundAndRemovedExactly() = runBlocking {
        val src = pdf("plain.pdf")
        val marked = File(folder.root, "marked.pdf")
        PdfToolsEngine.watermarkPdf(context, Uri.fromFile(src), WatermarkConfig("CONFIDENTIAL"), marked)
        assertTrue(text(marked).contains("CONFIDENTIAL"))
        load(marked).use { doc ->
            val found = PdfStampTools.scanWatermarks(doc)
            assertNotNull(found)
            assertEquals(3, found!!.pages)
            assertEquals("CONFIDENTIAL", found.sample)
        }
        val clean = File(folder.root, "clean.pdf")
        PdfStampTools.removeWatermarkFile(context, Uri.fromFile(marked), clean)
        val after = text(clean)
        assertFalse(after, after.contains("CONFIDENTIAL"))
        assertTrue(after.contains("Bodytextofthecontract"))
    }

    @Test fun anotherAppsTurnedSeeThroughTextOnEveryPageIsRemoved() = runBlocking {
        val src = pdf("foreign.pdf") { doc, _, cs, _ ->
            cs.saveGraphicsState()
            cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.3f })
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA_BOLD, 60f)
            cs.setTextMatrix(Matrix.getRotateInstance(Math.toRadians(45.0), 150f, 300f))
            cs.showText("SAMPLECOPY"); cs.endText()
            cs.restoreGraphicsState()
            assertNotNull(doc)
        }
        load(src).use { doc -> assertEquals(3, PdfStampTools.scanWatermarks(doc)?.pages) }
        val clean = File(folder.root, "foreign-clean.pdf")
        PdfStampTools.removeWatermarkFile(context, Uri.fromFile(src), clean)
        val after = text(clean)
        assertFalse(after, after.contains("SAMPLECOPY"))
        assertTrue(after.contains("Bodytextofthecontract"))
    }

    @Test fun anUprightHeaderOnEveryPageIsNotAWatermark() = runBlocking {
        val src = pdf("header.pdf") { _, _, cs, _ ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(72f, 800f); cs.showText("ACME Ltd"); cs.endText()
        }
        load(src).use { doc -> assertNull(PdfStampTools.scanWatermarks(doc)) }
        try {
            PdfStampTools.removeWatermarkFile(context, Uri.fromFile(src), File(folder.root, "nothing.pdf"))
            fail("no watermark: should say so")
        } catch (expected: UserFacingException) {
        }
        assertFalse(File(folder.root, "nothing.pdf").exists())
    }

    // ---------------------------------------------------------------- page numbers

    @Test fun scanProsOwnNumbersAreFoundAndReplaced() = runBlocking {
        val src = pdf("plain2.pdf")
        val numbered = File(folder.root, "numbered.pdf")
        PdfToolsEngine.addPageNumbers(context, Uri.fromFile(src), PageNumbersConfig(format = PageNumberFormat.PAGE_N_OF_M), numbered)
        load(numbered).use { doc ->
            val found = PdfStampTools.scanPageNumbers(doc)
            assertNotNull(found)
            assertEquals(3, found!!.pages)
            assertEquals(PageNumberPosition.BOTTOM_CENTER, found.position)
            assertEquals(PageNumberFormat.PAGE_N_OF_M, found.format)
            assertEquals(1, found.startsAt)
        }
        val replaced = File(folder.root, "replaced.pdf")
        PdfToolsEngine.addPageNumbers(
            context, Uri.fromFile(numbered),
            PageNumbersConfig(position = PageNumberPosition.TOP_RIGHT, format = PageNumberFormat.N_SLASH_M, replaceExisting = true),
            replaced
        )
        val after = text(replaced)
        assertFalse(after, after.contains("Page1of3"))
        assertTrue(after, after.contains("1/3") && after.contains("3/3"))
        assertTrue(after.contains("Bodytextofthecontract"))
        load(replaced).use { doc ->
            val again = PdfStampTools.scanPageNumbers(doc)!!
            assertEquals(PageNumberPosition.TOP_RIGHT, again.position)
            assertEquals(3, again.pages)
        }
    }

    @Test fun anotherAppsPlainNumbersAreFoundAndRemoved() = runBlocking {
        val src = pdf("foreign-numbers.pdf", pages = 4) { _, _, cs, i ->
            cs.beginText(); cs.setFont(PDType1Font.TIMES_ROMAN, 10f); cs.newLineAtOffset(270f, 30f)
            cs.showText("Page ${i + 1} of 4"); cs.endText()
        }
        load(src).use { doc ->
            val found = PdfStampTools.scanPageNumbers(doc)!!
            assertFalse(found.tagged)
            assertEquals(4, found.pages)
            assertEquals(PageNumberPosition.BOTTOM_CENTER, found.position)
            assertEquals(PageNumberFormat.PAGE_N_OF_M, found.format)
        }
        val clean = File(folder.root, "foreign-numbers-clean.pdf")
        PdfStampTools.removePageNumbersFile(context, Uri.fromFile(src), clean)
        val after = text(clean)
        assertFalse(after, after.contains("Page2of4"))
        assertTrue(after.contains("Bodytextofthecontract"))
    }

    @Test fun aNumberInTheBodyOrOnOnePageIsNotPageNumbering() {
        val body = pdf("body-numbers.pdf") { _, _, cs, i ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 400f); cs.showText("${i + 1}"); cs.endText()
        }
        load(body).use { assertNull(PdfStampTools.scanPageNumbers(it)) }
        val once = pdf("one-number.pdf") { _, _, cs, i ->
            if (i == 2) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(290f, 30f); cs.showText("3"); cs.endText() }
        }
        load(once).use { assertNull(PdfStampTools.scanPageNumbers(it)) }
    }

    @Test fun aNumberInsideAFooterIsRemovedAndTheRestOfTheLineKept() = runBlocking {
        // E2: "Confidential - Page 2 of 4": only the page number goes.
        val src = pdf("footer-numbers.pdf", pages = 4) { _, _, cs, i ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 9f); cs.newLineAtOffset(200f, 30f)
            cs.showText("Confidential - Page ${i + 1} of 4"); cs.endText()
        }
        load(src).use { doc ->
            val found = PdfStampTools.scanPageNumbers(doc)!!
            assertEquals(4, found.pages)
            assertEquals(PageNumberFormat.PAGE_N_OF_M, found.format)
        }
        val clean = File(folder.root, "footer-clean.pdf")
        PdfStampTools.removePageNumbersFile(context, Uri.fromFile(src), clean)
        val after = text(clean)
        assertFalse(after, after.contains("Page2of4"))
        assertTrue(after, after.contains("Confidential"))
        assertTrue(after.contains("Bodytextofthecontract"))
    }

    @Test fun romanPageNumbersAreFound() {
        val src = pdf("roman.pdf", pages = 4) { _, _, cs, i ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(290f, 30f)
            cs.showText(listOf("i", "ii", "iii", "iv")[i]); cs.endText()
        }
        load(src).use { doc ->
            val found = PdfStampTools.scanPageNumbers(doc)!!
            assertEquals(4, found.pages)
            assertEquals(1, found.startsAt)
        }
        assertEquals(4, PdfStampTools.romanValue("iv"))
        assertEquals(1994, PdfStampTools.romanValue("MCMXCIV"))
        assertNull(PdfStampTools.romanValue("iiii"))
        assertNull(PdfStampTools.romanValue("mix up"))
    }

    @Test fun aDateInTheFooterIsNotAPageNumber() {
        val src = pdf("dated.pdf", pages = 3) { _, _, cs, _ ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 9f); cs.newLineAtOffset(200f, 30f)
            cs.showText("Printed 2026 - rev 3"); cs.endText()
        }
        load(src).use { assertNull(PdfStampTools.scanPageNumbers(it)) }
    }
}
