package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.OcrWord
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
 * R175: the searchable text layer used to stop silently at 6,000 words a page. A page above that cap must keep every
 * word (this is the layer for existing PDFs; the exporter's own layer is InvisiblePdfTextLayerTest, F418).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfTextCompleteTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = PDFBoxResourceLoader.init(context)

    private fun tokens(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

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
