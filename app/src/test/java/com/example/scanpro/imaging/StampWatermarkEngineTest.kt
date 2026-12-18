package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.PdfAddImageTools.Mark
import com.example.scanpro.imaging.PdfAddImageTools.Options
import com.example.scanpro.imaging.PdfAddImageTools.Placement
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Stamp & watermark, "Every page" and "On a page": a mark goes only on the pages chosen, with the same place, size and
 * angle on each of them; a tiled watermark is several marks; a page range is honoured.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class StampWatermarkEngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    private fun blank(pages: Int): File {
        val file = folder.newFile("in_${System.nanoTime()}.pdf")
        PDDocument().use { doc -> repeat(pages) { doc.addPage(PDPage(PDRectangle.A4)) }; doc.save(file) }
        return file
    }

    /** The marks' text positions on each page (1-based), as (x, y, direction) rounded to 0.1 pt. */
    private fun marksByPage(file: File, word: String): Map<Int, List<Triple<Float, Float, Float>>> {
        val found = sortedMapOf<Int, MutableList<Triple<Float, Float, Float>>>()
        PDDocument.load(file).use { doc ->
            val stripper = object : PDFTextStripper() {
                override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                    if (text.contains(word)) textPositions.firstOrNull()?.let {
                        found.getOrPut(currentPageNo) { mutableListOf() }.add(Triple(r(it.x), r(it.y), r(it.dir)))
                    }
                }
            }
            stripper.getText(doc)
        }
        return found
    }

    private fun r(v: Float) = Math.round(v * 10f) / 10f

    private fun watermark(pages: Int, config: WatermarkConfig): File {
        val out = folder.newFile("wm_${System.nanoTime()}.pdf")
        runBlocking { PdfToolsEngine.watermarkPdf(context, Uri.fromFile(blank(pages)), config, out) }
        return out
    }

    @Test fun everyPageMarksEachChosenPageWithTheSameTransformAndHonoursTheRange() {
        val out = watermark(5, WatermarkConfig(text = "DRAFT", pageRange = "2-4", angleDegrees = 45f, centerX = 0.3f, centerY = 0.7f))
        val marks = marksByPage(out, "DRAFT")
        assertEquals(setOf(2, 3, 4), marks.keys)
        val first = marks.getValue(2)
        assertEquals(1, first.size)
        assertEquals(first, marks.getValue(3))
        assertEquals(first, marks.getValue(4))
    }

    @Test fun everyPageWithNoRangeMarksAllPages() {
        val marks = marksByPage(watermark(3, WatermarkConfig(text = "DRAFT")), "DRAFT")
        assertEquals(setOf(1, 2, 3), marks.keys)
    }

    @Test fun aTiledWatermarkIsSeveralMarksOnEachPage() {
        val marks = marksByPage(watermark(2, WatermarkConfig(text = "DRAFT", tiled = true)), "DRAFT")
        assertEquals(setOf(1, 2), marks.keys)
        marks.values.forEach { assertTrue("tiled gave ${it.size} marks", it.size > 1) }
        assertEquals(marks.getValue(1), marks.getValue(2))
    }

    private fun cmOperands(page: PDPage): List<List<Float>> {
        val tokens = PDFStreamParser(page).also { it.parse() }.tokens
        val out = mutableListOf<List<Float>>()
        val operands = mutableListOf<COSBase>()
        tokens.forEach { t ->
            if (t is Operator) {
                if (t.name == "cm") out.add(operands.map { (it as com.tom_roush.pdfbox.cos.COSNumber).floatValue() })
                operands.clear()
            } else operands.add(t as COSBase)
        }
        return out
    }

    private fun solid(): Bitmap = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    @Test fun aPictureOnChosenPagesLandsOnlyThereWithOneTransform() {
        PDDocument.load(blank(4)).use { doc ->
            val marked = PdfAddImageTools.addToDocument(
                doc, Options(Mark.Picture(Uri.EMPTY), Placement(0.4f, 0.6f, 0.3f, 30f), pages = setOf(1, 2), opacity = 0.3f), solid()
            )
            assertEquals(2, marked)
            val perPage = (0 until 4).map { cmOperands(doc.getPage(it)) }
            assertTrue(perPage[0].isEmpty() && perPage[3].isEmpty())
            assertTrue(perPage[1].isNotEmpty())
            assertEquals(perPage[1], perPage[2])
        }
    }

    @Test fun aPictureWithNoPageSetGoesOnEveryPage() {
        PDDocument.load(blank(3)).use { doc ->
            assertEquals(3, PdfAddImageTools.addToDocument(doc, Options(Mark.Picture(Uri.EMPTY), Placement(0.5f, 0.5f, 0.3f)), solid()))
        }
    }
}
