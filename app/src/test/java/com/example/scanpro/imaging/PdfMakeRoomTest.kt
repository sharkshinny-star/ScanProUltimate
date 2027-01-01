package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationPopup
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Make room": a header, footer or page number must not print over text the page already has. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PdfMakeRoomTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "room-test").apply { deleteRecursively(); mkdirs() }
    }

    /** A one-page A4 PDF with the line "ORIGFOOT ..." whose baseline is [y] points above the bottom, and a body line mid-page. */
    private fun pdfWithLine(y: Float, link: Boolean = false): File {
        val file = File(dir, "in-${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(72f, 400f); cs.showText("BODYLINE in the middle"); cs.endText()
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(72f, y); cs.showText("ORIGFOOT c. Additional platform charge of 20 per passenger"); cs.endText()
            }
            if (link) {
                val l = PDAnnotationLink()
                l.rectangle = PDRectangle(100f, 15f, 200f, 20f)
                page.annotations = listOf(l)
            }
            doc.save(file)
        }
        return file
    }

    private class Line(val text: String, val x0: Float, val x1: Float, val top: Float, val bottom: Float) {
        fun overlaps(o: Line) = x0 < o.x1 && o.x0 < x1 && top < o.bottom && o.top < bottom
    }

    private fun lines(file: File): List<Line> = PDDocument.load(file).use { doc ->
        val out = ArrayList<Line>()
        val s = object : PDFTextStripper() {
            override fun writeString(string: String, textPositions: List<TextPosition>) {
                val p = textPositions
                out.add(Line(string, p.minOf { it.xDirAdj }, p.maxOf { it.xDirAdj + it.widthDirAdj }, p.minOf { it.yDirAdj - it.heightDir }, p.maxOf { it.yDirAdj }))
            }
        }
        s.startPage = 1; s.endPage = 1
        s.getText(doc)
        out
    }

    private fun footer(config: PdfHeaderFooterTools.HeaderFooterConfig, input: File): File {
        val out = File(dir, "out-${System.nanoTime()}.pdf")
        runBlocking { PdfHeaderFooterTools.headerFooter(context, Uri.fromFile(input), config, out) }
        return out
    }

    private fun Line.isOriginal() = text.contains("ORIGFOOT")
    private fun mediaHeight(f: File) = PDDocument.load(f).use { it.getPage(0).mediaBox.height }
    private fun mediaWidth(f: File) = PDDocument.load(f).use { it.getPage(0).mediaBox.width }

    @Test
    fun autoShrinksTheContentToClearTheFooterAndKeepsThePaperSize() {
        val input = pdfWithLine(20f)
        val before = lines(input).first { it.isOriginal() }
        val out = footer(PdfHeaderFooterTools.HeaderFooterConfig(footerText = "FOOTERNEW"), input)
        val all = lines(out)
        val orig = all.first { it.isOriginal() }
        val foot = all.first { it.text.contains("FOOTERNEW") }
        val ratio = (orig.x1 - orig.x0) / (before.x1 - before.x0)
        assertTrue("shrunk to $ratio", ratio < 0.995f && ratio >= 0.9f)
        assertFalse("footer overlaps old text", foot.overlaps(orig))
        assertEquals(PDRectangle.A4.height, mediaHeight(out), 0.01f)
        assertEquals(PDRectangle.A4.width, mediaWidth(out), 0.01f)
    }

    @Test
    fun moreThanTenPercentGrowsThePageInstead() {
        // Margin mode always adds a strip; Auto does the same when more than 10 % would be needed (see the plan test).
        val input = pdfWithLine(20f)
        val before = lines(input).first { it.isOriginal() }
        val config = PdfHeaderFooterTools.HeaderFooterConfig(footerText = "FOOTERNEW", roomMode = RoomMode.MARGIN)
        val out = footer(config, input)
        val all = lines(out)
        val orig = all.first { it.isOriginal() }
        val foot = all.first { it.text.contains("FOOTERNEW") }
        assertTrue("page grew: ${mediaHeight(out)}", mediaHeight(out) > PDRectangle.A4.height + 10f)
        assertEquals("content stays at 100 %", before.x1 - before.x0, orig.x1 - orig.x0, 0.05f)
        assertFalse(foot.overlaps(orig))
    }

    @Test
    fun autoFallsBackToAStripWhenMoreThanTenPercentIsNeeded() {
        // A 200 pt tall page with text 20 pt from the bottom and a stamp zone reaching 50 pt in: 57 % would be needed.
        val page = PageRoomInput(200f, listOf(SeenBox(170f, 180f)), null, Zone(20f, 50f))
        val plan = PdfMakeRoom.plan(RoomMode.AUTO, listOf(page))
        assertFalse(plan.shrinks)
        assertEquals(54f - 20f, plan.extendBottomPt, 0.01f)
        assertEquals(0f, plan.extendTopPt, 0.01f)
        // A 5 % need shrinks, and Overlay never moves anything.
        val small = PageRoomInput(842f, listOf(SeenBox(810f, 822f)), null, Zone(10f, 34f))
        assertTrue(PdfMakeRoom.plan(RoomMode.AUTO, listOf(small)).shrinks)
        assertFalse(PdfMakeRoom.plan(RoomMode.OVERLAY, listOf(page)).any)
    }

    @Test
    fun overlayKeepsTheOldBehaviour() {
        val input = pdfWithLine(20f)
        val before = lines(input).first { it.isOriginal() }
        val out = footer(PdfHeaderFooterTools.HeaderFooterConfig(footerText = "FOOTERNEW", roomMode = RoomMode.OVERLAY), input)
        val all = lines(out)
        val orig = all.first { it.isOriginal() }
        assertEquals(before.x1 - before.x0, orig.x1 - orig.x0, 0.05f)
        assertEquals(before.bottom, orig.bottom, 0.05f)
        assertEquals(PDRectangle.A4.height, mediaHeight(out), 0.01f)
        assertTrue("overlay does overlap", all.first { it.text.contains("FOOTERNEW") }.overlaps(orig))
    }

    @Test
    fun aFreeBandChangesNothingExceptTheFooter() {
        val input = pdfWithLine(300f)
        val before = lines(input).first { it.isOriginal() }
        val out = footer(PdfHeaderFooterTools.HeaderFooterConfig(footerText = "FOOTERNEW"), input)
        val orig = lines(out).first { it.isOriginal() }
        assertEquals(before.x1 - before.x0, orig.x1 - orig.x0, 0.05f)
        assertEquals(before.bottom, orig.bottom, 0.05f)
        assertEquals(PDRectangle.A4.height, mediaHeight(out), 0.01f)
    }

    /** F884: a stamp up the side of the page (as arXiv puts one) counted as text at its edge, so every page was made smaller. */
    @Test
    fun textUpTheSideCountsWhereItStands() {
        fun box(rotation: Int, turn: Double, x: Float, y: Float) = PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also { it.rotation = rotation; doc.addPage(it) }
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(turn, x, y))
                cs.showText("SIDEWAYS STAMP"); cs.endText()
            }
            val boxes = PdfMakeRoom.textBoxes(doc, 0)
            boxes.minOf { it.top } to boxes.maxOf { it.bottom }
        }
        val high = PDRectangle.A4.height
        val wide = PDRectangle.A4.width
        val long = PDType1Font.HELVETICA.getStringWidth("SIDEWAYS STAMP") / 100f
        fun near(what: String, top: Float, bottom: Float, seen: Pair<Float, Float>) {
            assertEquals("$what: top", top, seen.first, 3f)
            assertEquals("$what: bottom", bottom, seen.second, 3f)
        }
        near("up the left side", high - 300f - long, high - 300f, box(0, Math.PI / 2, 20f, 300f))
        near("down the right side", high - 500f, high - 500f + long, box(0, -Math.PI / 2, 570f, 500f))
        near("level", high - 407f, high - 398f, box(0, 0.0, 72f, 400f))
        near("upside down", high - 402f, high - 393f, box(0, Math.PI, 372f, 400f))
        // A page shown turned a quarter: its text is written turned the other way, and stands level.
        near("level on a turned page", 93f, 102f, box(90, Math.PI / 2, 100f, 300f))
        near("level on a page turned the other way", wide - 107f, wide - 98f, box(270, -Math.PI / 2, 100f, 300f))
        near("up the side of a turned page", 100f, 100f + long, box(90, 0.0, 100f, 300f))
    }

    @Test
    fun linkRectanglesFollowTheScale() {
        val input = pdfWithLine(20f, link = true)
        val before = lines(input).first { it.isOriginal() }
        val out = footer(PdfHeaderFooterTools.HeaderFooterConfig(footerText = "FOOTERNEW"), input)
        val s = (lines(out).first { it.isOriginal() }.let { it.x1 - it.x0 }) / (before.x1 - before.x0)
        PDDocument.load(out).use { doc ->
            val rect = doc.getPage(0).annotations.single().rectangle
            val cx = PDRectangle.A4.width / 2f
            val cy = PDRectangle.A4.height / 2f
            assertEquals(cx * (1 - s) + 100f * s, rect.lowerLeftX, 0.2f)
            assertEquals(cy * (1 - s) + 15f * s, rect.lowerLeftY, 0.2f)
            assertEquals(200f * s, rect.width, 0.2f)
        }
    }

    @Test
    fun pageNumbersAtTheBottomDoNotOverlapAnExistingFooterLine() {
        val input = pdfWithLine(20f)
        val out = File(dir, "pn.pdf")
        runBlocking { PdfToolsEngine.addPageNumbers(context, Uri.fromFile(input), PageNumbersConfig(format = PageNumberFormat.SIMPLE), out) }
        val all = lines(out)
        val orig = all.first { it.isOriginal() }
        val number = all.first { !it.isOriginal() && !it.text.contains("BODYLINE") }
        assertFalse("number overlaps old footer", number.overlaps(orig))
        assertEquals(PDRectangle.A4.height, mediaHeight(out), 0.01f)
    }

    private fun number(config: PageNumbersConfig, input: File): File {
        val out = File(dir, "pn-${System.nanoTime()}.pdf")
        runBlocking { PdfToolsEngine.addPageNumbers(context, Uri.fromFile(input), config, out) }
        return out
    }

    private fun plan(config: PageNumbersConfig, input: File): RoomPlan =
        runBlocking { PdfToolsEngine.planPageNumberRoom(context, Uri.fromFile(input), config) }!!

    /** R346: a form or drawing that must stay at 100 % can be numbered without the page being changed. */
    @Test
    fun pageNumbersWithOverlayLeaveThePageAsItWas() {
        val input = pdfWithLine(40f)
        val before = lines(input).first { it.isOriginal() }
        val config = PageNumbersConfig(format = PageNumberFormat.SIMPLE, roomMode = RoomMode.OVERLAY)
        val out = number(config, input)
        val orig = lines(out).first { it.text.contains("ORIGFOOT") }
        // The number is on the same line now, a little lower, so the line's start and top are the old text's.
        assertEquals(before.x0, orig.x0, 0.05f)
        assertEquals(before.top, orig.top, 0.05f)
        PDDocument.load(out).use { assertEquals(PDRectangle.A4.height, it.getPage(0).cropBox.height, 0.01f) }
        assertEquals(RoomPlan(), plan(config, input))
    }

    /** The set-up page's notice (R346) comes from the plan, so the plan must be what the run then does. */
    @Test
    fun thePageNumberPlanIsWhatTheRunDoes() {
        val input = pdfWithLine(40f)
        val before = lines(input).first { it.isOriginal() }
        val config = PageNumbersConfig(format = PageNumberFormat.SIMPLE)
        val shrink = plan(config, input)
        assertTrue("shrinks: $shrink", shrink.shrinks)
        val orig = lines(number(config, input)).first { it.isOriginal() }
        assertEquals((before.x1 - before.x0) * shrink.scale, orig.x1 - orig.x0, 0.1f)

        val margin = config.copy(roomMode = RoomMode.MARGIN)
        val strip = plan(margin, input)
        assertTrue("extends: $strip", strip.extends)
        assertEquals(PDRectangle.A4.height + strip.extendBottomPt, mediaHeight(number(margin, input)), 0.05f)
    }

    @Test
    fun thePlanDoesNotCountNumbersThatAreToBeReplaced() {
        val numbered = number(PageNumbersConfig(format = PageNumberFormat.SIMPLE), pdfWithLine(300f))
        assertTrue("the old number is in the way when kept", plan(PageNumbersConfig(), numbered).any)
        val replace = PageNumbersConfig(replaceExisting = true)
        assertEquals(RoomPlan(), plan(replace, numbered))
        assertEquals(PDRectangle.A4.height, mediaHeight(number(replace, numbered)), 0.01f)
    }

    @Test
    fun anUnreadableFileHasNoPlan() {
        val broken = File(dir, "broken.pdf").apply { writeText("not a PDF") }
        assertEquals(null, runBlocking { PdfToolsEngine.planPageNumberRoom(context, Uri.fromFile(broken), PageNumbersConfig()) })
    }

    /** An A4 page cropped by hand 100 pt up, with the line [hidden] below the new edge and VISIBLE just above it. */
    private fun croppedPage(doc: PDDocument, hidden: Boolean): PDPage {
        val page = PDPage(PDRectangle(595f, 842f))
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.setFont(PDType1Font.HELVETICA, 10f)
            if (hidden) { cs.beginText(); cs.newLineAtOffset(72f, 85f); cs.showText("HIDDEN"); cs.endText() }
            cs.beginText(); cs.newLineAtOffset(72f, 110f); cs.showText("VISIBLE"); cs.endText()
        }
        page.cropBox = PDRectangle(0f, 100f, 595f, 742f)
        return page
    }

    @Test
    fun textACropHidDoesNotCountAsBeingInTheWay() {
        fun planWith(hidden: Boolean, mode: RoomMode): RoomPlan = PDDocument().use { doc ->
            croppedPage(doc, hidden)
            PdfMakeRoom.plan(mode, listOf(PageRoomInput(742f, PdfMakeRoom.textBoxes(doc, 0), null, Zone(10f, 34f))))
        }
        for (mode in listOf(RoomMode.AUTO, RoomMode.MARGIN)) {
            assertTrue(planWith(hidden = false, mode).any)
            assertEquals(planWith(hidden = false, mode), planWith(hidden = true, mode))
        }
    }

    /** Checked on the operators: PDFBox's own Android renderer draws text outside a clip, PDFium and Poppler do not. */
    @Test
    fun whatACropHidStaysHiddenWhenRoomIsMade() {
        for (plan in listOf(RoomPlan(scale = 0.9f), RoomPlan(extendBottomPt = 30f))) PDDocument().use { doc ->
            val page = croppedPage(doc, hidden = true)
            val own = PDFStreamParser(page).run { parse(); tokens.size }
            PdfMakeRoom.apply(doc, page, plan)
            val tokens = PDFStreamParser(page).run { parse(); tokens }
            val words = tokens.map { (it as? Operator)?.name ?: (it as? COSNumber)?.floatValue()?.toString() ?: "?" }
            val clip = listOf("0.0", "100.0", "595.0", "742.0", "re", "W", "n")
            val at = Collections.indexOfSubList(words, clip)
            assertTrue("$plan: clipped to the old page first: ${words.take(16)}", at in 1..8)
            assertEquals("$plan: only the wrapper is added", at + clip.size + own + 1, words.size)
            assertEquals("Q", words.last())
        }
    }

    /** pdfout-11: the clip does not reach notes and form fields, so those a crop hid are given the hidden flag. */
    @Test
    fun notesAndFieldsACropHidStayHiddenWhenRoomIsMade() {
        for (plan in listOf(RoomPlan(scale = 0.9f), RoomPlan(extendBottomPt = 30f))) PDDocument().use { doc ->
            val page = croppedPage(doc, hidden = true)
            fun <T : PDAnnotation> T.at(y: Float, height: Float) = apply { rectangle = PDRectangle(72f, y, 80f, height); isPrinted = true }
            val note = PDAnnotationText().at(80f, 18f)
            val itsWindow = PDAnnotationPopup().at(20f, 60f)
            note.popup = itsWindow
            val crossing = PDAnnotationText().at(90f, 18f)
            val seen = PDAnnotationText().at(300f, 18f)
            val seenWindow = PDAnnotationPopup().at(20f, 60f)
            seen.popup = seenWindow
            val form = PDAcroForm(doc).also { doc.documentCatalog.acroForm = it }
            val field = PDTextField(form).apply { partialName = "secret"; cosObject.setString(COSName.V, "42") }
            form.fields = listOf(field)
            val widget = field.widgets.single().at(82f, 14f)
            page.annotations = listOf(note, itsWindow, crossing, seen, seenWindow, widget)

            PdfMakeRoom.apply(doc, page, plan)

            assertEquals("$plan", listOf(true, true, false, false, false, true), page.annotations.map { it.isHidden })
            assertTrue("$plan: the other flags stay", page.annotations.all { it.isPrinted })
            assertEquals("42", (doc.documentCatalog.acroForm.getField("secret") as PDTextField).value)
        }
    }

    /** pdfout-10: a Q too many in the page's own content must not end the shrink part-way down the page. */
    @Test
    fun aSpareQDoesNotUndoTheShrink() = PDDocument().use { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val name = PDResources().also { page.resources = it }.add(PDType1Font.HELVETICA).name
        page.setContents(PDStream(doc, "q Q Q BT /$name 12 Tf 50 60 Td (AFTER) Tj ET".toByteArray().inputStream()))
        PdfMakeRoom.apply(doc, page, RoomPlan(scale = 0.9f))
        var first: TextPosition? = null
        object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) { if (first == null) first = text }
        }.getText(doc)
        val matrix = first!!.textMatrix
        assertEquals(PDRectangle.A4.width * 0.05f + 50f * 0.9f, matrix.translateX, 0.05f)
        assertEquals(PDRectangle.A4.height * 0.05f + 60f * 0.9f, matrix.translateY, 0.05f)
    }

    @Test
    fun theSameScaleApplyToEveryPageWhenOneNeedsIt() {
        val a = pdfWithLine(20f)
        val b = pdfWithLine(300f)
        val merged = File(dir, "two.pdf")
        PDDocument().use { doc ->
            for (f in listOf(a, b)) PDDocument.load(f).use { src -> doc.importPage(src.getPage(0)) }
            doc.save(merged)
        }
        val out = footer(PdfHeaderFooterTools.HeaderFooterConfig(footerText = "FOOTERNEW"), merged)
        PDDocument.load(out).use { doc ->
            fun width(index: Int): Float {
                var w = 0f
                val s = object : PDFTextStripper() {
                    override fun writeString(string: String, textPositions: List<TextPosition>) {
                        if (string.contains("ORIGFOOT")) w = textPositions.maxOf { it.xDirAdj + it.widthDirAdj } - textPositions.minOf { it.xDirAdj }
                    }
                }
                s.startPage = index + 1; s.endPage = index + 1
                s.getText(doc)
                return w
            }
            assertEquals(width(0), width(1), 0.05f)
        }
    }

    @Test
    fun planRoomIsNullForAPdfThatCannotBeCopiedOrOpened() = runBlocking {
        val config = PdfHeaderFooterTools.HeaderFooterConfig(headerText = "A")
        val damaged = File(dir, "damaged.pdf").apply { writeBytes(kotlin.random.Random(7).nextBytes(4096)) }
        assertNull(PdfHeaderFooterTools.planRoom(context, Uri.fromFile(damaged), config))
        assertNull(PdfHeaderFooterTools.planRoom(context, Uri.fromFile(File(dir, "missing.pdf")), config))
        assertEquals(emptyList<String>(), context.cacheDir.list().orEmpty().filter { it.startsWith("hf_plan_") })
    }

    @Test
    fun prepareRoomStopsBetweenPagesWhenCancelled() {
        var calls = 0
        PDDocument().use { doc ->
            repeat(5) { doc.addPage(PDPage(PDRectangle.A4)) }
            assertThrows(CancellationException::class.java) {
                PdfHeaderFooterTools.prepareRoom(doc, PdfHeaderFooterTools.HeaderFooterConfig(headerText = "A")) {
                    if (++calls == 2) throw CancellationException("stopped")
                }
            }
        }
        assertEquals(2, calls)
    }
}
