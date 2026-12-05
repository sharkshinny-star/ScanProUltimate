package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLine
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationMarkup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import java.io.File
import java.util.Calendar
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

/** Annotate PDF (F297): real PDF annotations, placed right on turned and cropped pages, read back on reopening. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PdfAnnotateToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val font get() = PDType1Font.HELVETICA
    private val author = "Tester"

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private fun width(text: String) = font.getStringWidth(text) / 1000f * 12f

    /** A Letter page with two lines of text, turned by [rotation] and cropped to [crop] when given. */
    private fun doc(rotation: Int = 0, crop: PDRectangle? = null, textAt: Pair<Float, Float> = 72f to 700f): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.LETTER)
        page.rotation = rotation
        if (crop != null) page.cropBox = crop
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText(); cs.setFont(font, 12f); cs.newLineAtOffset(textAt.first, textAt.second); cs.showText("Hello brave new world"); cs.endText()
            cs.beginText(); cs.setFont(font, 12f); cs.newLineAtOffset(textAt.first, textAt.second - 20f); cs.showText("Second line here"); cs.endText()
        }
        return doc
    }

    private fun reload(doc: PDDocument): PDDocument {
        val file = File(context.cacheDir, "annot_${System.nanoTime()}.pdf")
        doc.save(file)
        doc.close()
        return PDDocument.load(file)
    }

    private fun write(doc: PDDocument, vararg items: PageAnnotation): PDDocument {
        assertEquals(items.size, PdfAnnotateTools.writeAnnotations(doc, items.toList(), author, Calendar.getInstance()))
        return reload(doc)
    }

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 1.5f) =
        assertTrue("expected $expected, was $actual", kotlin.math.abs(expected - actual) <= tolerance)

    private fun drag(doc: PDDocument, from: String, to: String): Pair<List<Float>, String> {
        val words = PdfAnnotateTools.pageWords(doc, 0)
        val a = words.first { it.text == from }
        val b = words.first { it.text == to }
        return PdfAnnotateTools.snapToWords(words, a.left + 0.002f, (a.top + a.bottom) / 2f, b.right - 0.002f, (b.top + b.bottom) / 2f)!!
    }

    @Test fun theWordsOfAPageAreReadInOrder() {
        doc().use { doc ->
            val words = PdfAnnotateTools.pageWords(doc, 0)
            assertEquals(listOf("Hello", "brave", "new", "world", "Second", "line", "here"), words.map { it.text })
            val brave = words[1]
            // 612 x 792 page: the word starts after "Hello " and its baseline is 92 points from the top.
            assertNear((72f + width("Hello ")) / 612f, brave.left, 0.004f)
            assertTrue(brave.top < 92f / 792f && brave.bottom > 92f / 792f)
        }
    }

    @Test fun aDragSnapsToTheWordsLineByLine() {
        doc().use { doc ->
            val (one, text) = drag(doc, "brave", "world")
            assertEquals(4, one.size)
            assertEquals("brave new world", text)
            val (two, both) = drag(doc, "new", "line")
            assertEquals("two lines, two rectangles", 8, two.size)
            assertEquals("new world Second line", both)
            // Away from any text there is nothing to snap to; the editor then marks the dragged rectangle.
            assertNull(PdfAnnotateTools.snapToWords(PdfAnnotateTools.pageWords(doc, 0), 0.5f, 0.9f, 0.8f, 0.9f))
        }
    }

    @Test fun aHighlightIsATextMarkupOverTheRightWords() {
        val reopened = doc().use { doc ->
            val (rects, text) = drag(doc, "brave", "world")
            write(doc, PageAnnotation(0, Kind.HIGHLIGHT, 0xFFFFD600.toInt(), 1f, rects, text))
        }
        reopened.use { doc ->
            val highlight = doc.getPage(0).annotations.single() as PDAnnotationTextMarkup
            assertEquals(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT, highlight.subtype)
            val q = highlight.quadPoints
            assertEquals(8, q.size)
            val left = 72f + width("Hello ")
            val right = 72f + width("Hello brave new world")
            // Upper-left, upper-right, lower-left, lower-right, over the words and around the baseline at 700.
            assertNear(left, q[0]); assertNear(right, q[2]); assertNear(left, q[4]); assertNear(right, q[6])
            assertTrue(q[1] > 706f && q[5] < 700f)
            val c = highlight.color.components
            assertNear(1f, c[0], 0.01f); assertNear(0.84f, c[1], 0.01f); assertNear(0f, c[2], 0.01f)
            assertNear(PdfAnnotateTools.HIGHLIGHT_OPACITY, highlight.constantOpacity, 0.01f)
            assertEquals(author, highlight.titlePopup)
            assertNotNull(highlight.creationDate)
            assertEquals("brave new world", highlight.contents)
            assertTrue(highlight.rectangle.lowerLeftX <= left + 0.5f && highlight.rectangle.upperRightX >= right - 0.5f)
            assertNotNull("appearance stream", highlight.normalAppearanceStream)
        }
    }

    @Test fun everyKindIsWrittenWithItsSubtypeAndAnAppearance() {
        val red = 0xFFE53935.toInt()
        val reopened = doc().use { doc ->
            val (rects, _) = drag(doc, "Second", "here")
            write(
                doc,
                PageAnnotation(0, Kind.UNDERLINE, red, 1f, rects),
                PageAnnotation(0, Kind.STRIKEOUT, red, 1f, rects),
                PageAnnotation(0, Kind.INK, red, 2.5f, listOf(0.1f, 0.5f, 0.2f, 0.55f, 0.3f, 0.5f)),
                PageAnnotation(0, Kind.RECTANGLE, red, 2f, listOf(0.25f, 0.5f, 0.75f, 0.75f)),
                PageAnnotation(0, Kind.ARROW, red, 2f, listOf(0.2f, 0.8f, 0.6f, 0.9f)),
                PageAnnotation(0, Kind.NOTE, 0xFFFFD600.toInt(), 1f, listOf(0.9f, 0.1f), "Check this figure")
            )
        }
        reopened.use { doc ->
            val all = doc.getPage(0).annotations
            assertEquals(listOf("Underline", "StrikeOut", "Ink", "Square", "Line", "Text"), all.map { it.subtype })
            all.forEach { assertNotNull("${it.subtype} appearance", it.normalAppearanceStream) }
            all.forEach { assertEquals(author, (it as PDAnnotationMarkup).titlePopup) }
            assertNear(0.898f, all[0].color.components[0], 0.01f)
            val ink = all[2] as PDAnnotationMarkup
            assertEquals(1, ink.inkList.size)
            assertNear(0.1f * 612f, ink.inkList[0][0]); assertNear(792f * 0.5f, ink.inkList[0][1])
            val square = all[3] as PDAnnotationSquareCircle
            // 0.25..0.75 across, 0.5..0.75 down, grown by the 2-point stroke: half for the stroke, half as /RD.
            assertNear(153f - 2f, square.rectangle.lowerLeftX, 0.5f); assertNear(459f + 2f, square.rectangle.upperRightX, 0.5f)
            assertNear(198f - 2f, square.rectangle.lowerLeftY, 0.5f); assertNear(396f + 2f, square.rectangle.upperRightY, 0.5f)
            val line = all[4] as PDAnnotationLine
            assertEquals(PDAnnotationLine.LE_OPEN_ARROW, line.endPointEndingStyle)
            assertNear(0.2f * 612f, line.line[0]); assertNear(792f * 0.2f, line.line[1])
            assertNear(0.6f * 612f, line.line[2]); assertNear(792f * 0.1f, line.line[3])
            val note = all[5] as PDAnnotationText
            assertEquals("Check this figure", note.contents)
            assertEquals(PDAnnotationText.NAME_NOTE, note.name)
            assertNear(0.9f * 612f, (note.rectangle.lowerLeftX + note.rectangle.upperRightX) / 2f)
            assertNear(792f * 0.9f, (note.rectangle.lowerLeftY + note.rectangle.upperRightY) / 2f)
        }
    }

    @Test fun placementIsRightOnAPageTurnedBy90() {
        // Turned clockwise: shown 792 wide and 612 tall, the page's left edge along the top.
        val reopened = doc(rotation = 90, textAt = 100f to 300f).use { doc ->
            val words = PdfAnnotateTools.pageWords(doc, 0)
            val hello = words.first { it.text == "Hello" }
            // The baseline start (100, 300) shows at (300, 100) from the top-left; the text runs downwards.
            assertTrue(hello.left < 300f / 792f && hello.right > 300f / 792f)
            assertNear(100f / 612f, hello.top, 0.01f)
            assertNear((100f + width("Hello")) / 612f, hello.bottom, 0.01f)
            val (rects, text) = PdfAnnotateTools.snapToWords(words, (hello.left + hello.right) / 2f, hello.top + 0.002f, (hello.left + hello.right) / 2f, hello.bottom - 0.002f)!!
            assertEquals("Hello", text)
            write(
                doc,
                PageAnnotation(0, Kind.HIGHLIGHT, 0xFFFFD600.toInt(), 1f, rects, text),
                PageAnnotation(0, Kind.NOTE, 0xFFFFD600.toInt(), 1f, listOf(0.25f, 0.5f), "Turned")
            )
        }
        reopened.use { doc ->
            val (highlight, note) = doc.getPage(0).annotations
            val r = highlight.rectangle
            assertTrue("highlight $r covers the word", r.lowerLeftX < 100.5f && r.upperRightX > 100f + width("Hello") - 0.5f)
            assertTrue("highlight $r around the baseline", r.lowerLeftY < 300f && r.upperRightY > 306f)
            // (0.25, 0.5) shown is 198 across, 306 down: the page's own (306, 198).
            assertNear(306f, (note.rectangle.lowerLeftX + note.rectangle.upperRightX) / 2f)
            assertNear(198f, (note.rectangle.lowerLeftY + note.rectangle.upperRightY) / 2f)
            val back = PdfAnnotateTools.readAnnotations(doc).first { it.annotation.kind == Kind.NOTE }.annotation
            assertNear(0.25f, back.points[0], 0.002f); assertNear(0.5f, back.points[1], 0.002f)
        }
    }

    @Test fun placementIsRightOnACropBoxThatDoesNotStartAtZero() {
        val crop = PDRectangle(100f, 100f, 400f, 500f)
        val reopened = doc(crop = crop, textAt = 150f to 520f).use { doc ->
            val hello = PdfAnnotateTools.pageWords(doc, 0).first { it.text == "Hello" }
            // (150, 520) is 50 in from the crop's left and 80 down from its top (600).
            assertNear(50f / 400f, hello.left, 0.004f)
            assertTrue(hello.top < 80f / 500f && hello.bottom > 80f / 500f)
            write(doc, PageAnnotation(0, Kind.RECTANGLE, 0xFF1E88E5.toInt(), 2f, listOf(0.25f, 0.2f, 0.75f, 0.4f)))
        }
        reopened.use { doc ->
            val r = doc.getPage(0).annotations.single().rectangle
            // 0.25..0.75 of 400 from x 100; 0.2..0.4 of 500 down from y 600; grown by the 2-point stroke.
            assertNear(198f, r.lowerLeftX, 0.5f); assertNear(402f, r.upperRightX, 0.5f)
            assertNear(398f, r.lowerLeftY, 0.5f); assertNear(502f, r.upperRightY, 0.5f)
            val back = PdfAnnotateTools.readAnnotations(doc).single().annotation
            assertEquals(Kind.RECTANGLE, back.kind)
            listOf(0.25f, 0.2f, 0.75f, 0.4f).zip(back.points).forEach { (e, a) -> assertNear(e, a, 0.0005f) }
        }
    }

    @Test fun theFilesOwnAnnotationsAreKept() {
        val reopened = doc().use { doc ->
            val own = PDAnnotationText().apply { contents = "Earlier note"; rectangle = PDRectangle(10f, 10f, 20f, 20f) }
            doc.getPage(0).annotations = listOf(own)
            write(doc, PageAnnotation(0, Kind.ARROW, 0xFF212121.toInt(), 1f, listOf(0.1f, 0.1f, 0.3f, 0.3f)))
        }
        reopened.use { doc ->
            val all = doc.getPage(0).annotations
            assertEquals(2, all.size)
            assertEquals("Earlier note", all[0].contents)
            assertEquals("Line", all[1].subtype)
        }
    }

    @Test fun reopeningReadsEveryKindBack() {
        val items = listOf(
            PageAnnotation(0, Kind.HIGHLIGHT, 0xFF43A047.toInt(), 1f, listOf(0.1f, 0.1f, 0.4f, 0.13f)),
            PageAnnotation(0, Kind.UNDERLINE, 0xFF1E88E5.toInt(), 1f, listOf(0.1f, 0.2f, 0.4f, 0.23f)),
            PageAnnotation(0, Kind.STRIKEOUT, 0xFFEC407A.toInt(), 1f, listOf(0.1f, 0.3f, 0.4f, 0.33f)),
            PageAnnotation(0, Kind.INK, 0xFFE53935.toInt(), 2.5f, listOf(0.1f, 0.5f, 0.2f, 0.6f, 0.3f, 0.5f)),
            PageAnnotation(0, Kind.RECTANGLE, 0xFF212121.toInt(), 1f, listOf(0.5f, 0.5f, 0.7f, 0.6f)),
            PageAnnotation(0, Kind.ARROW, 0xFF212121.toInt(), 2.5f, listOf(0.5f, 0.7f, 0.8f, 0.8f)),
            PageAnnotation(0, Kind.NOTE, 0xFFFFD600.toInt(), 1f, listOf(0.8f, 0.2f), "Hello")
        )
        val file = File(context.cacheDir, "annot_src_${System.nanoTime()}.pdf")
        doc().use { it.save(file) }
        val out = File(context.cacheDir, "annot_out_${System.nanoTime()}.pdf")
        val result = runBlocking { PdfAnnotateTools.annotatePdf(context, Uri.fromFile(file), items, out, author) }
        assertEquals(1, result.pageCount)
        assertTrue(out.length() > 0)
        val back = runBlocking { PdfAnnotateTools.readAnnotations(context, Uri.fromFile(out)) }
        assertEquals(items.map { it.kind }, back.map { it.annotation.kind })
        assertTrue(back.all { it.hasAppearance })
        items.zip(back.map { it.annotation }).forEach { (written, read) ->
            assertEquals("${written.kind} colour", written.colour, read.colour)
            assertEquals(written.points.size, read.points.size)
            written.points.zip(read.points).forEach { (e, a) -> assertNear(e, a, 0.003f) }
        }
        assertEquals("Hello", back.last().annotation.text)
    }

    @Test fun strokesAreThinnedAndTapsHitTheLineNotTheHole() {
        val straight = (0..100).flatMap { listOf(0.1f + it * 0.005f, 0.5f) }
        assertEquals(4, PdfAnnotateTools.thin(straight).size)
        val ring = PageAnnotation(0, Kind.INK, 0, 1f, (0..40).flatMap {
            val a = it / 40f * 2f * Math.PI
            listOf(0.5f + 0.2f * kotlin.math.cos(a).toFloat(), 0.5f + 0.2f * kotlin.math.sin(a).toFloat())
        })
        assertEquals(0, PdfAnnotateTools.hitTest(listOf(ring), 0, 0.7f, 0.5f))
        assertEquals(-1, PdfAnnotateTools.hitTest(listOf(ring), 0, 0.5f, 0.5f))
        assertEquals(-1, PdfAnnotateTools.hitTest(listOf(ring), 1, 0.7f, 0.5f))
    }
}
