package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.data.OcrWord
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R175: the searchable text layer used to stop silently at 6,000 words a page and 4,000 lines in the text strip. A page
 * above both old caps must now keep every word. (android.graphics.pdf.PdfDocument does not run under Robolectric, so the
 * strip is checked through its layout plan and the word layer through a real PDF made with PDFBox.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfTextCompleteTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    private fun tokens(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

    @Test
    fun textStripKeepsEveryLineAboveTheOldFourThousandLineCap() {
        // 6,000 lines of 3 words each (18,000 words), well above both old caps.
        val lines = (0 until 6000).map { "alpha$it beta$it gamma$it" }
        val plan = PdfExporter.planStrip(lines.joinToString("\n"), 842)
        assertEquals(6000, plan.runs.size)
        assertEquals(lines.flatMap(::tokens), plan.runs.flatMap { tokens(it.text) })
        assertTrue("the rest continues in further columns", plan.runs.maxOf { it.column } > 0)
        assertTrue(plan.runs.all { it.y > 0f })
    }

    @Test
    fun textStripSplitsLongLinesWithoutLosingWords() {
        val words = (0 until 9000).map { "word$it" }
        val plan = PdfExporter.planStrip(words.joinToString(" "), 842)
        assertEquals(words, plan.runs.flatMap { tokens(it.text) })
    }

    @Test
    fun wordLayerKeepsEveryWordAboveTheOldSixThousandWordCap() {
        val total = 8000
        val words = (0 until total).map { index ->
            // 60 words a row with a visible gap between them, so the extractor reads each as its own word.
            val column = index % 60
            val row = index / 60
            val left = column * 0.0165f
            val top = row * 0.0074f
            OcrWord("w$index", left, top, left + 0.012f, top + 0.0065f)
        }
        val file = File(context.cacheDir, "words-cap.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            assertEquals(total, PdfTextLayer.addInvisibleWords(doc, page, words, PDType1Font.HELVETICA))
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val extracted = tokens(PDFTextStripper().getText(doc))
            assertEquals(total, extracted.size)
            assertEquals(words.map { it.text }.toSet(), extracted.toSet())
        }
    }
}
