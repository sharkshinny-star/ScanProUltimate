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

    // ------------------------------------------------------------------ Edit PDF round 2 (W2-B)

    private val ink = 0xFF212121.toInt()

    /** A saved PDF holding [items] on a Letter page, read back as the editor reads the file's own annotations. */
    private fun savedWith(vararg items: PageAnnotation, rotation: Int = 0): Pair<File, List<PdfAnnotateTools.ExistingAnnotation>> {
        val file = File(context.cacheDir, "annot_saved_${System.nanoTime()}.pdf")
        doc(rotation).use { d ->
            PdfAnnotateTools.writeAnnotations(d, items.toList(), author, Calendar.getInstance())
            d.save(file)
        }
        return file to PdfAnnotateTools.readAnnotations(file)
    }

    /** Writes [items] on the PDF [file] the way saving does, and opens the result. */
    private fun rewrite(file: File, vararg items: PageAnnotation): PDDocument {
        val out = File(context.cacheDir, "annot_rewritten_${System.nanoTime()}.pdf")
        PDDocument.load(file).use { d ->
            PdfAnnotateTools.writeAnnotations(d, items.toList(), author, Calendar.getInstance())
            d.save(out)
        }
        return PDDocument.load(out)
    }

    @Test fun everyNewShapeIsAStandardAnnotationWithAnAppearanceThatPrints() {
        val items = listOf(
            PageAnnotation(0, Kind.ELLIPSE, ink, 2.5f, listOf(0.1f, 0.1f, 0.4f, 0.3f)),
            PageAnnotation(0, Kind.LINE, ink, 2.5f, listOf(0.1f, 0.5f, 0.6f, 0.6f)),
            PageAnnotation(0, Kind.TEXTBOX, 0xFFE53935.toInt(), 0f, listOf(0.1f, 0.7f, 0.6f, 0.75f), "Pay by Friday", fontSize = 14f)
        )
        val (file, back) = savedWith(*items.toTypedArray())
        PDDocument.load(file).use { d ->
            val written = d.getPage(0).annotations
            assertEquals(listOf("Circle", "Line", "FreeText"), written.map { it.subtype })
            for (a in written) {
                assertTrue("${a.subtype} prints", a.isPrinted)
                assertTrue("${a.subtype} has an appearance stream", a.appearance?.normalAppearance?.isStream == true)
            }
            // A line has no arrow head; the text box keeps its text colour and size where a viewer reads them.
            assertEquals(PDAnnotationLine.LE_NONE, (written[1] as PDAnnotationLine).endPointEndingStyle)
            assertEquals("Pay by Friday", written[2].contents)
            val da = written[2].cosObject.getString(com.tom_roush.pdfbox.cos.COSName.DA)
            assertTrue("DA is $da", da.contains("14.0 Tf") && da.contains("0.89"))
        }
        assertEquals(listOf(Kind.ELLIPSE, Kind.LINE, Kind.TEXTBOX), back.map { it.annotation.kind })
        val box = back.last().annotation
        assertEquals("Pay by Friday", box.text)
        assertEquals(14f, box.fontSize, 0.01f)
        assertEquals(0xFFE53935.toInt(), box.colour)
        items[2].points.zip(box.points).forEachIndexed { i, (e, a) -> if (i != 3) assertNear(e, a, 0.003f) }
    }

    @Test fun aTextBoxGrowsToHoldItsTextAndStaysUprightOnATurnedPage() {
        val long = "A text box that is much too small for all of the words typed into it so it must grow downwards"
        for (rotation in listOf(0, 90, 270)) {
            val (file, back) = savedWith(PageAnnotation(0, Kind.TEXTBOX, ink, 0f, listOf(0.1f, 0.1f, 0.4f, 0.12f), long, fontSize = 12f), rotation = rotation)
            val box = back.single().annotation
            assertTrue("rotation $rotation: the box grew to ${box.points}", box.points[3] - box.points[1] > 0.05f)
            PDDocument.load(file).use { d ->
                val stream = d.getPage(0).annotations.single().appearance.normalAppearance.appearanceStream.contents.readBytes().decodeToString()
                assertTrue("rotation $rotation: text is drawn: $stream", stream.contains("Tj") && stream.contains("Tf"))
            }
        }
    }

    @Test fun textAHelveticaCannotWriteIsDrawnAsAPictureNotLost() {
        val (file, back) = savedWith(PageAnnotation(0, Kind.TEXTBOX, ink, 0f, listOf(0.1f, 0.1f, 0.6f, 0.2f), "வணக்கம் உலகம்", fontSize = 14f))
        assertEquals("வணக்கம் உலகம்", back.single().annotation.text)
        PDDocument.load(file).use { d ->
            val resources = d.getPage(0).annotations.single().appearance.normalAppearance.appearanceStream.resources
            assertTrue("the appearance holds a picture of the text", resources.xObjectNames.iterator().hasNext())
        }
    }

    @Test fun wrappingBreaksAtSpacesAndNewlinesAndLongWords() {
        val measure: (String) -> Float = { it.length * 10f }
        assertEquals(listOf("aaa bbb", "ccc"), PdfAnnotateTools.wrapLines("aaa bbb ccc", 70f, measure))
        assertEquals(listOf("one", "two"), PdfAnnotateTools.wrapLines("one\ntwo", 200f, measure))
        assertEquals(listOf("abcde", "fghij", "k"), PdfAnnotateTools.wrapLines("abcdefghijk", 50f, measure))
        assertEquals(listOf(""), PdfAnnotateTools.wrapLines("", 50f, measure))
    }

    @Test fun anExistingAnnotationIsReadWithItsPlaceInTheFileAndCanBeMovedAndSavedAtTheNewPlace() {
        val rect = PageAnnotation(0, Kind.RECTANGLE, ink, 2f, listOf(0.2f, 0.3f, 0.5f, 0.4f))
        val (file, back) = savedWith(rect)
        val existing = back.single()
        assertEquals(0, existing.annotation.source)
        assertTrue(existing.editable)
        val moved = PdfAnnotateTools.translate(existing.annotation, 0.2f, 0.25f)
        rewrite(file, moved).use { d ->
            val all = d.getPage(0).annotations
            assertEquals("moved, not copied", 1, all.size)
            assertTrue(all.single().isPrinted)
            assertTrue(all.single().appearance.normalAppearance.isStream)
            val read = PdfAnnotateTools.readAnnotations(d).single().annotation
            listOf(0.4f, 0.55f, 0.7f, 0.65f).zip(read.points).forEach { (e, a) -> assertNear(e, a, 0.003f) }
        }
    }

    @Test fun anExistingAnnotationCanBeRecolouredResizedAndDeletedWhileTheOthersAreKept() {
        val items = arrayOf(
            PageAnnotation(0, Kind.ELLIPSE, ink, 2f, listOf(0.1f, 0.1f, 0.3f, 0.2f)),
            PageAnnotation(0, Kind.LINE, ink, 2f, listOf(0.1f, 0.5f, 0.6f, 0.6f)),
            PageAnnotation(0, Kind.HIGHLIGHT, 0xFFFFD600.toInt(), 1f, listOf(0.1f, 0.7f, 0.4f, 0.73f)),
            PageAnnotation(0, Kind.NOTE, 0xFFFFD600.toInt(), 1f, listOf(0.8f, 0.2f), "Keep me")
        )
        val (file, back) = savedWith(*items)
        val (ellipse, line, highlight, note) = back.map { it.annotation }
        val red = 0xFFE53935.toInt()
        val resized = PdfAnnotateTools.dragHandle(ellipse, 3, 0.5f, 0.4f).copy(colour = red)
        val gone = line.copy(removed = true)
        rewrite(file, resized, gone, highlight.copy(colour = red)).use { d ->
            val read = PdfAnnotateTools.readAnnotations(d).map { it.annotation }
            // The line is gone, the note was not touched, nothing was duplicated.
            assertEquals(setOf(Kind.ELLIPSE, Kind.HIGHLIGHT, Kind.NOTE), read.map { it.kind }.toSet())
            assertEquals(3, d.getPage(0).annotations.size)
            val e = read.first { it.kind == Kind.ELLIPSE }
            assertEquals(red, e.colour)
            listOf(0.1f, 0.1f, 0.5f, 0.4f).zip(e.points).forEach { (x, a) -> assertNear(x, a, 0.003f) }
            assertEquals(red, read.first { it.kind == Kind.HIGHLIGHT }.colour)
            assertEquals("Keep me", read.first { it.kind == Kind.NOTE }.text)
            note.points.zip(read.first { it.kind == Kind.NOTE }.points).forEach { (x, a) -> assertNear(x, a, 0.003f) }
        }
    }

    @Test fun anAnnotationLeftAsItWasIsNotRewritten() {
        val (file, back) = savedWith(PageAnnotation(0, Kind.RECTANGLE, ink, 2f, listOf(0.2f, 0.3f, 0.5f, 0.4f)))
        val before = PDDocument.load(file).use { it.getPage(0).annotations.single().annotationName }
        rewrite(file, back.single().annotation).use { d ->
            assertEquals(before, d.getPage(0).annotations.single().annotationName)
        }
    }

    @Test fun annotationsThisEditorCannotRewriteAreShownAndKeptNotEdited() {
        val file = File(context.cacheDir, "annot_multi_${System.nanoTime()}.pdf")
        doc().use { d ->
            val twoStrokes = PDAnnotationMarkup().apply {
                cosObject.setName(com.tom_roush.pdfbox.cos.COSName.SUBTYPE, "Ink")
                inkList = arrayOf(floatArrayOf(100f, 100f, 200f, 200f), floatArrayOf(300f, 300f, 400f, 400f))
                rectangle = PDRectangle(90f, 90f, 320f, 320f)
            }
            val link = com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink().apply { rectangle = PDRectangle(10f, 10f, 50f, 20f) }
            d.getPage(0).annotations = listOf(link, twoStrokes)
            d.save(file)
        }
        val read = PdfAnnotateTools.readAnnotations(file)
        // The link is not an annotation this editor knows, so it is neither shown nor touched; the two-stroke ink is shown, not editable.
        assertEquals(listOf(Kind.INK), read.map { it.annotation.kind })
        assertEquals(1, read.single().annotation.source)
        assertEquals(false, read.single().editable)
        val newOne = PageAnnotation(0, Kind.LINE, ink, 1f, listOf(0.1f, 0.1f, 0.2f, 0.2f))
        rewrite(file, newOne).use { d -> assertEquals(listOf("Link", "Ink", "Line"), d.getPage(0).annotations.map { it.subtype }) }
    }

    @Test fun anExistingNotesPopupGoesWithItWhenItIsDeleted() {
        val file = File(context.cacheDir, "annot_popup_${System.nanoTime()}.pdf")
        doc().use { d ->
            val note = PDAnnotationText().apply { contents = "Hi"; rectangle = PDRectangle(100f, 600f, 20f, 20f) }
            val popup = com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup().apply { rectangle = PDRectangle(120f, 600f, 100f, 50f) }
            note.popup = popup
            d.getPage(0).annotations = listOf(note, popup)
            d.save(file)
        }
        val existing = PdfAnnotateTools.readAnnotations(file).single()
        rewrite(file, existing.annotation.copy(removed = true)).use { d -> assertEquals(0, d.getPage(0).annotations.size) }
    }

    @Test fun movesAndResizesStayOnThePageAndKeepStrokeShape() {
        val stroke = PageAnnotation(0, Kind.INK, ink, 2f, listOf(0.1f, 0.1f, 0.2f, 0.3f, 0.3f, 0.1f))
        val moved = PdfAnnotateTools.translate(stroke, 5f, -5f)
        val b = PdfAnnotateTools.bounds(moved)
        assertTrue(b[2] <= 1.0001f && b[1] >= -0.0001f)
        // Dragging the bottom right handle out doubles the stroke's size, shape kept, top left corner fixed.
        val old = PdfAnnotateTools.bounds(stroke)
        val bigger = PdfAnnotateTools.dragHandle(stroke, 3, old[0] + (old[2] - old[0]) * 2f, old[1] + (old[3] - old[1]) * 2f)
        assertNear(old[0], PdfAnnotateTools.bounds(bigger)[0], 0.0001f)
        assertNear(old[1], PdfAnnotateTools.bounds(bigger)[1], 0.0001f)
        assertNear((old[2] - old[0]) * 2f, PdfAnnotateTools.bounds(bigger).let { it[2] - it[0] }, 0.0005f)
        assertNear(old[0] + (stroke.points[2] - old[0]) * 2f, bigger.points[2], 0.0005f)
        // A box cannot be dragged smaller than a slip of the finger, and a line end follows the point.
        val box = PageAnnotation(0, Kind.RECTANGLE, ink, 1f, listOf(0.2f, 0.2f, 0.4f, 0.4f))
        val tiny = PdfAnnotateTools.dragHandle(box, 3, 0.2f, 0.2f)
        assertTrue(tiny.points[2] - tiny.points[0] >= PdfAnnotateTools.MIN_BOX_SHARE - 1e-6f)
        val line = PageAnnotation(0, Kind.ARROW, ink, 1f, listOf(0.1f, 0.1f, 0.5f, 0.5f))
        assertEquals(listOf(0.1f, 0.1f, 0.7f, 0.2f), PdfAnnotateTools.dragHandle(line, 1, 0.7f, 0.2f).points)
        assertEquals(emptyList<Float>(), PdfAnnotateTools.handles(PageAnnotation(0, Kind.NOTE, ink, 1f, listOf(0.5f, 0.5f))))
        assertEquals(emptyList<Float>(), PdfAnnotateTools.handles(PageAnnotation(0, Kind.HIGHLIGHT, ink, 1f, listOf(0.1f, 0.1f, 0.3f, 0.12f))))
    }

    @Test fun theEraserTakesWholeInkStrokesItCrossesAndNothingElse() {
        val a = PageAnnotation(0, Kind.INK, ink, 2f, listOf(0.1f, 0.5f, 0.5f, 0.5f, 0.9f, 0.5f))
        val b = PageAnnotation(0, Kind.INK, ink, 2f, listOf(0.1f, 0.8f, 0.9f, 0.8f))
        val box = PageAnnotation(0, Kind.RECTANGLE, ink, 2f, listOf(0.3f, 0.4f, 0.6f, 0.6f))
        val other = PageAnnotation(1, Kind.INK, ink, 2f, listOf(0.1f, 0.5f, 0.9f, 0.5f))
        val all = listOf(a, b, box, other)
        // A fast drag straight down across the first stroke, with no sample near it: the segment crosses it.
        assertEquals(listOf(0), PdfAnnotateTools.inkTouchedBy(all, 0, listOf(0.5f, 0.2f, 0.5f, 0.7f)))
        // A tap near the second one.
        assertEquals(listOf(1), PdfAnnotateTools.inkTouchedBy(all, 0, listOf(0.3f, 0.805f)))
        // A drag over both, but the box and the other page's stroke stay.
        assertEquals(listOf(0, 1), PdfAnnotateTools.inkTouchedBy(all, 0, listOf(0.2f, 0.4f, 0.2f, 0.9f)))
        assertEquals(emptyList<Int>(), PdfAnnotateTools.inkTouchedBy(all, 0, listOf(0.5f, 0.1f)))
        assertEquals(emptyList<Int>(), PdfAnnotateTools.inkTouchedBy(listOf(a.copy(removed = true)), 0, listOf(0.5f, 0.5f)))
    }

    @Test fun ellipsesAndLinesAreHitOnTheLineAndTextBoxesInsideTheBox() {
        val ellipse = PageAnnotation(0, Kind.ELLIPSE, ink, 2f, listOf(0.2f, 0.2f, 0.6f, 0.4f))
        assertEquals(0, PdfAnnotateTools.hitTest(listOf(ellipse), 0, 0.6f, 0.3f))
        assertEquals(-1, PdfAnnotateTools.hitTest(listOf(ellipse), 0, 0.4f, 0.3f))
        // The corner of the box is not on the ellipse.
        assertEquals(-1, PdfAnnotateTools.hitTest(listOf(ellipse), 0, 0.21f, 0.21f))
        val textBox = PageAnnotation(0, Kind.TEXTBOX, ink, 0f, listOf(0.2f, 0.5f, 0.6f, 0.6f), "Hi")
        assertEquals(0, PdfAnnotateTools.hitTest(listOf(textBox), 0, 0.4f, 0.55f))
        val gone = textBox.copy(removed = true)
        assertEquals(-1, PdfAnnotateTools.hitTest(listOf(gone), 0, 0.4f, 0.55f))
    }
}
