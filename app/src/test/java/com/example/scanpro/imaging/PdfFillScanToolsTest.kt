package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfFillScanTools.FieldKind
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Fill scanned forms (N8): lines, boxes and tick boxes on a synthetic scanned form are found with the right
 * rectangles (and underlined text is not taken for a line to write on); typed text lands in the right place in PDF
 * coordinates, on an upright and on a turned, cropped page, in an embedded font that PDFTextStripper reads back.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfFillScanToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    companion object {
        const val W = 1200
        const val H = 1698

        /** A form: a heading with an underline under its text, a labelled line, a box and two tick boxes. */
        internal fun form(): SyntheticPages.Page {
            val page = SyntheticPages.Page(W, H)
            val rnd = Random(3)
            // Heading text with a rule right under it: not a place to write.
            page.words(150, 700, 200, 16, rnd)
            page.fill(150, 206, 700, 208)
            // "Name" label, then a line to write on from x 330 to 1050 at y 400 (2 px thick).
            page.words(150, 300, 398, 12, rnd)
            page.fill(330, 400, 1050, 402)
            // An address box.
            page.frame(150, 500, 1050, 620)
            // Two tick boxes, 26 px, with labels.
            page.frame(150, 700, 176, 726)
            page.words(200, 400, 722, 12, rnd)
            page.frame(500, 700, 526, 726)
            page.words(550, 750, 722, 12, rnd)
            return page
        }
    }

    @Test fun linesBoxesAndTickBoxesAreFound() {
        val page = form()
        val fields = PdfFillScanTools.detectFields(page.luma, W, H)
        val lines = fields.filter { it.kind == FieldKind.LINE }
        val boxes = fields.filter { it.kind == FieldKind.BOX }
        val ticks = fields.filter { it.kind == FieldKind.CHECKBOX }
        assertEquals(fields.toString(), 1, lines.size)
        assertEquals(fields.toString(), 1, boxes.size)
        assertEquals(fields.toString(), 2, ticks.size)
        val tol = 4f
        val line = lines.single()
        assertEquals(330f, line.left * W, tol)
        assertEquals(1050f, line.right * W, tol)
        assertEquals(401f, line.bottom * H, tol)
        assertTrue("line field has height", line.bottom - line.top > 0.01f)
        val box = boxes.single()
        assertEquals(150f, box.left * W, tol); assertEquals(500f, box.top * H, tol)
        assertEquals(1050f, box.right * W, tol); assertEquals(620f, box.bottom * H, tol)
        val (a, b) = ticks.sortedBy { it.left }
        assertEquals(150f, a.left * W, tol); assertEquals(700f, a.top * H, tol); assertEquals(176f, a.right * W, tol)
        assertEquals(500f, b.left * W, tol)
        // The bitmap path finds the same.
        assertEquals(fields, PdfFillScanTools.detectFields(page.bitmap()))
        // A tap on the tick box picks it, not the larger field around.
        assertEquals(fields.indexOf(a), PdfFillScanTools.fieldAt(fields, (a.left + a.right) / 2f, (a.top + a.bottom) / 2f))
        assertEquals(-1, PdfFillScanTools.fieldAt(fields, 0.05f, 0.95f))
    }

    @Test fun blankPageHasNoFields() {
        assertTrue(PdfFillScanTools.detectFields(SyntheticPages.Page(600, 849).luma, 600, 849).isEmpty())
    }

    @Test fun textIsSizedToTheFieldAndShrunkToFitItsWidth() {
        val entry = FillEntry(0, 0.2f, 0.2f, 0.8f, 0.225f, "Jane")
        val at = PdfFillScanTools.placement(entry, 595f, 842f) { it.length * 0.5f }
        // 0.025 of 842 pt is 21 pt of room; text is 70% of that, capped at 16.
        assertEquals(14.7f, at.size, 0.1f)
        assertTrue("baseline on the line, above it", at.baseline < 0.225f && at.baseline > 0.215f)
        val long = PdfFillScanTools.placement(entry.copy(text = "x".repeat(200)), 595f, 842f) { it.length * 0.5f }
        assertEquals(PdfFillScanTools.MIN_FONT_PT, long.size, 0.01f)
    }

    private val roboto = PdfFillScanTools.FontSource { doc ->
        val file = File("src/main/res/font/roboto_regular.ttf").takeIf { it.exists() } ?: File("app/src/main/res/font/roboto_regular.ttf")
        listOf(file.inputStream().use { PDType0Font.load(doc, it, true) })
    }

    @Test fun filledTextLandsInPlaceOnUprightAndTurnedPagesAndIsSearchable() {
        val file = File(context.cacheDir, "fillscan_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val turned = PDPage(PDRectangle.LETTER)
            turned.rotation = 90
            turned.cropBox = PDRectangle(10f, 20f, 580f, 760f)
            doc.addPage(turned)
            val entries = listOf(
                FillEntry(0, 0.25f, 0.2f, 0.85f, 0.225f, "Jane Doe"),
                FillEntry(0, 0.1f, 0.4f, 0.13f, 0.42f, tick = true),
                FillEntry(1, 0.3f, 0.5f, 0.9f, 0.55f, "Turned page entry"),
                FillEntry(1, 0.3f, 0.6f, 0.9f, 0.65f, "   ")
            )
            assertEquals(3, PdfFillScanTools.writeEntries(doc, entries, roboto))
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue(text, text.contains("Jane Doe"))
            assertTrue(text, text.contains("Turned page entry"))
            // The words sit where they were placed, in the page as it is shown.
            val jane = PdfAnnotateTools.pageWords(doc, 0).first { it.text == "Jane" }
            assertEquals(0.25f, jane.left, 0.01f)
            assertTrue("Jane at ${jane.top}..${jane.bottom}", jane.top > 0.19f && jane.bottom < 0.23f)
            val turned = PdfAnnotateTools.pageWords(doc, 1).first { it.text == "Turned" }
            assertEquals(0.3f, turned.left, 0.01f)
            assertTrue("Turned at ${turned.top}..${turned.bottom}", turned.top > 0.49f && turned.bottom < 0.56f)
            // Upright as shown: wider than tall on the turned page too.
            assertTrue((turned.right - turned.left) * 760f > (turned.bottom - turned.top) * 580f)
            // The font is embedded.
            val fonts = doc.getPage(0).resources.fontNames.map { doc.getPage(0).resources.getFont(it) }
            assertTrue(fonts.isNotEmpty() && fonts.all { it.isEmbedded })
        }
        file.delete()
    }

    @Test fun deviceFontsLoadTheAppsRoboto() {
        PDDocument().use { doc ->
            val fonts = PdfFillScanTools.DeviceFonts(context).fonts(doc)
            assertTrue("Roboto from res/font", fonts.isNotEmpty())
        }
    }
}
