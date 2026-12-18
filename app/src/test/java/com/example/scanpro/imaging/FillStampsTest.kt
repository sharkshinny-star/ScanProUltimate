package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfFillScanTools.FillEntry
import com.example.scanpro.imaging.PdfFillScanTools.Mark
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * W8-E fill and sign stamps: tick, cross, dot, today's date and initials. The geometry helpers are pure; the saved PDF
 * is read back (operators and text) on an upright and on a turned, cropped page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class FillStampsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private val roboto = PdfFillScanTools.FontSource { doc ->
        val file = File("src/main/res/font/roboto_regular.ttf").takeIf { it.exists() } ?: File("app/src/main/res/font/roboto_regular.ttf")
        listOf(file.inputStream().use { PDType0Font.load(doc, it, true) })
    }

    private fun entry(mark: Mark, l: Float, t: Float, r: Float, b: Float, text: String = "") =
        FillEntry(0, l, t, r, b, text, tick = mark == Mark.TICK, mark = mark)

    // ------------------------------------------------------------------ geometry

    @Test fun shapeAndTextStampsAreCentredOnTheTapAndKeptOnThePage() {
        val (l, t, r, b) = PdfFillScanTools.shapeStampArea(0.5f, 0.5f, 595f, 842f)
        val side = PdfFillScanTools.FREE_TEXT_PT * 1.2f
        assertEquals(side, (r - l) * 595f, 0.01f)
        assertEquals(side, (b - t) * 842f, 0.01f)
        assertEquals(0.5f, (l + r) / 2f, 0.0001f)
        // Tapped on the corner: moved in, not cut.
        val corner = PdfFillScanTools.shapeStampArea(1f, 0f, 595f, 842f)
        assertEquals(1f, corner[2], 0.0001f)
        assertEquals(0f, corner[1], 0.0001f)
        assertEquals(side, (corner[2] - corner[0]) * 595f, 0.01f)
        val text = PdfFillScanTools.textStampArea(0.5f, 0.5f, "18/12/2026", 595f, 842f)
        // The box is wide enough for the text at the stamp's own size: the text is not shrunk.
        val at = PdfFillScanTools.placement(entry(Mark.DATE, text[0], text[1], text[2], text[3], "18/12/2026"), 595f, 842f) { it.length * 0.56f }
        assertEquals(PdfFillScanTools.FREE_TEXT_PT, at.size, 0.6f)
        assertFalse(at.overflow)
        val edge = PdfFillScanTools.textStampArea(0f, 1f, "18/12/2026", 595f, 842f)
        assertTrue(edge[0] >= 0f && edge[3] <= 1f && edge[2] <= 1f)
    }

    @Test fun aStampIsMovedAndResizedWithinTheLimitsAndStaysOnThePage() {
        val e = entry(Mark.CROSS, 0.4f, 0.4f, 0.4f + 14.4f / 595f, 0.4f + 14.4f / 842f)
        val moved = PdfFillScanTools.movedBy(e, 0.1f, -0.05f)
        assertEquals(0.5f, moved.left, 0.0001f)
        assertEquals(e.right - e.left, moved.right - moved.left, 0.0001f)
        val off = PdfFillScanTools.movedBy(e, 5f, 5f)
        assertTrue(off.right <= 1.0001f && off.bottom <= 1.0001f && off.right - off.left == e.right - e.left)
        assertEquals(0f, PdfFillScanTools.movedBy(e, -5f, -5f).left, 0f)

        val bigger = PdfFillScanTools.resizedBy(e, 1.25f, 595f, 842f)
        assertEquals(14.4f * 1.25f, (bigger.right - bigger.left) * 595f, 0.05f)
        assertEquals((e.left + e.right) / 2f, (bigger.left + bigger.right) / 2f, 0.0001f)
        var x = e
        repeat(40) { x = PdfFillScanTools.resizedBy(x, 1.25f, 595f, 842f) }
        assertEquals(PdfFillScanTools.STAMP_MAX_PT, minOf((x.right - x.left) * 595f, (x.bottom - x.top) * 842f), 0.1f)
        repeat(60) { x = PdfFillScanTools.resizedBy(x, 0.8f, 595f, 842f) }
        assertEquals(PdfFillScanTools.STAMP_MIN_PT, minOf((x.right - x.left) * 595f, (x.bottom - x.top) * 842f), 0.1f)
        // Grown at the page edge: pushed in, never off the page.
        val edge = PdfFillScanTools.resizedBy(entry(Mark.DOT, 0.97f, 0.97f, 1f, 1f), 3f, 595f, 842f)
        assertTrue(edge.right <= 1.0001f && edge.bottom <= 1.0001f && edge.left >= 0f)
    }

    @Test fun stampTextMayGrowPastTheOrdinaryLimitButTypedTextMayNot() {
        val wide = floatArrayOf(0.2f, 0.2f, 0.9f, 0.4f)
        val typed = FillEntry(0, wide[0], wide[1], wide[2], wide[3], "Hi")
        val stamp = typed.copy(mark = Mark.DATE)
        val a = PdfFillScanTools.placement(typed, 595f, 842f) { it.length * 0.5f }
        val b = PdfFillScanTools.placement(stamp, 595f, 842f) { it.length * 0.5f }
        assertEquals(PdfFillScanTools.MAX_FONT_PT, a.size, 0.01f)
        assertTrue("stamp ${b.size}", b.size > PdfFillScanTools.MAX_FONT_PT && b.size <= PdfFillScanTools.MAX_STAMP_FONT_PT)
    }

    @Test fun todaysDateFollowsTheLocalesFormat() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, Calendar.DECEMBER, 18, 12, 0) }
        val ms = cal.timeInMillis
        fun fmt(locale: Locale) = DateFormat.getDateInstance(DateFormat.SHORT, locale).also { it.timeZone = TimeZone.getTimeZone("UTC") }
        assertEquals("18/12/2026", PdfFillScanTools.dateText(ms, fmt(Locale.UK)))
        assertEquals("12/18/26", PdfFillScanTools.dateText(ms, fmt(Locale.US)))
        assertTrue(PdfFillScanTools.dateText(ms, fmt(Locale.forLanguageTag("hi-IN"))).contains("18"))
        assertTrue(PdfFillScanTools.dateText(ms, fmt(Locale.GERMANY)).startsWith("18.12."))
    }

    @Test fun initialsComeFromTheFirstLettersOfTheName() {
        assertEquals("ARM", PdfFillScanTools.initialsOf("Asha R. Menon"))
        assertEquals("RK", PdfFillScanTools.initialsOf("  ravi   kumar "))
        assertEquals("A", PdfFillScanTools.initialsOf("ab"))
        assertEquals("ABC", PdfFillScanTools.initialsOf("a b c d e"))
        assertEquals("", PdfFillScanTools.initialsOf("   "))
        // A letter with its vowel sign is one unit: मे, not म.
        assertEquals("आमे", PdfFillScanTools.initialsOf("आशा मेनन"))
    }

    // ------------------------------------------------------------------ in the saved PDF

    private data class Op(val name: String, val operands: List<Float>)

    private fun ops(page: PDPage): List<Op> {
        val parser = PDFStreamParser(page)
        parser.parse()
        val out = ArrayList<Op>()
        val pending = ArrayList<Float>()
        for (token in parser.tokens) when (token) {
            is COSNumber -> pending += token.floatValue()
            is Operator -> { out += Op(token.name, pending.toList()); pending.clear() }
            else -> pending.clear()
        }
        return out
    }

    @Test fun crossDotAndTickAreDrawnInsideTheirBoxAndTextStampsAreSearchableText() {
        val file = File(context.cacheDir, "stamps_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            doc.addPage(PDPage(PDRectangle.A4))
            val entries = listOf(
                entry(Mark.CROSS, 0.10f, 0.10f, 0.20f, 0.10f + 0.10f * 595f / 842f),
                entry(Mark.DOT, 0.30f, 0.10f, 0.40f, 0.10f + 0.10f * 595f / 842f),
                entry(Mark.TICK, 0.50f, 0.10f, 0.60f, 0.10f + 0.10f * 595f / 842f),
                entry(Mark.DATE, 0.1f, 0.3f, 0.5f, 0.32f, "18/12/2026"),
                entry(Mark.INITIALS, 0.6f, 0.3f, 0.7f, 0.32f, "AR"),
                entry(Mark.DATE, 0.1f, 0.5f, 0.5f, 0.52f, "   ")
            )
            assertEquals(5, PdfFillScanTools.writeEntries(doc, entries, roboto))
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val page = doc.getPage(0)
            val all = ops(page)
            // Cross: two strokes, corner to corner, a little inside the box (display fractions 0.24..0.76).
            val pw = page.cropBox.width
            val ph = page.cropBox.height
            val firstMove = all.first { it.name == "m" }.operands
            assertEquals(pw * (0.10f + 0.10f * 0.24f), firstMove[0], 0.05f)
            assertEquals(ph - ph * (0.10f + 0.10f * 595f / 842f * 0.24f), firstMove[1], 0.05f)
            assertTrue("two cross strokes and one tick", all.count { it.name == "S" } >= 3)
            // Dot: four curves and a fill, centred on its box.
            val curveEnds = all.filter { it.name == "c" }.map { it.operands[4] to it.operands[5] }
            assertEquals(4, curveEnds.size)
            assertEquals(pw * 0.35f, curveEnds.map { it.first }.average().toFloat(), 0.1f)
            assertEquals(ph - ph * (0.10f + 0.05f * 595f / 842f), curveEnds.map { it.second }.average().toFloat(), 0.1f)
            val radius = curveEnds.maxOf { it.first } - pw * 0.35f
            assertEquals(0.3f * 0.10f * pw, radius, 0.1f)
            assertEquals(1, all.count { it.name == "f" || it.name == "f*" })
            // The text stamps are real, searchable text; the blank one was not written.
            val text = PDFTextStripper().getText(doc)
            assertTrue(text, text.contains("18/12/2026"))
            assertTrue(text, text.contains("AR"))
        }
        file.delete()
    }

    @Test fun aTurnedAndCroppedPageDrawsAStampWhereItWasPlacedInTheShownPage() {
        val file = File(context.cacheDir, "stamps_turned_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val turned = PDPage(PDRectangle.LETTER).apply { rotation = 90; cropBox = PDRectangle(10f, 20f, 580f, 760f) }
            doc.addPage(turned)
            val box = entry(Mark.CROSS, 0.4f, 0.5f, 0.5f, 0.5f + 0.1f * 760f / 580f)
            PdfFillScanTools.writeEntries(doc, listOf(box), roboto)
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val page = doc.getPage(0)
            val shape = PdfAnnotateTools.Shape.of(page)
            val start = ops(page).first { it.name == "m" }.operands
            val w = box(0.4f, 0.5f, 0.5f, 0.5f + 0.1f * 760f / 580f)
            val expected = shape.toUser(w[0] + (w[2] - w[0]) * 0.24f, w[1] + (w[3] - w[1]) * 0.24f)
            assertEquals(expected.first, start[0], 0.05f)
            assertEquals(expected.second, start[1], 0.05f)
        }
        file.delete()
    }

    private fun box(l: Float, t: Float, r: Float, b: Float) = floatArrayOf(l, t, r, b)

    @Test fun anEntryWithNothingToWriteIsNotCounted() {
        assertFalse(entry(Mark.DATE, 0f, 0f, 0.1f, 0.1f, " ").hasContent)
        assertTrue(entry(Mark.CROSS, 0f, 0f, 0.1f, 0.1f).hasContent)
        assertTrue(entry(Mark.DOT, 0f, 0f, 0.1f, 0.1f).isStamp)
        assertFalse(FillEntry(0, 0f, 0f, 0.1f, 0.1f, tick = true).isStamp)
    }
}
