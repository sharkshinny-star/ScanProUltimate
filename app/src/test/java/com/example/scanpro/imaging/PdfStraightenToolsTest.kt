package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlin.math.atan2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Straighten pages (N9): the tilt of synthetic text pages is measured to within 0.3°, straight and blank pages read
 * as straight or unmeasured, and saving wraps the page content in a rotation about the centre that keeps the text.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfStraightenToolsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private val straight by lazy { SyntheticPages.textPage() }

    private fun measure(page: SyntheticPages.Page) = PdfStraightenTools.estimateSkew(page.luma, page.width, page.height)

    @Test fun tiltOfThreeDegreesIsFound() {
        val angle = measure(straight.rotated(3.0))
        assertNotNull(angle)
        assertEquals(3f, angle!!, 0.3f)
    }

    @Test fun tiltOfMinusSevenDegreesIsFound() {
        val angle = measure(straight.rotated(-7.0))
        assertNotNull(angle)
        assertEquals(-7f, angle!!, 0.3f)
    }

    @Test fun smallTiltIsFoundAndStraightPageReadsStraight() {
        assertEquals(0f, measure(straight)!!, 0.1f)
        assertEquals(0.8f, measure(straight.rotated(0.8))!!, 0.2f)
    }

    @Test fun bitmapMeasuresLikeLuminanceAndBlankPageIsNotMeasured() {
        val angle = PdfStraightenTools.estimateSkew(straight.rotated(-2.5).bitmap())
        assertEquals(-2.5f, angle!!, 0.3f)
        assertNull(measure(SyntheticPages.Page(400, 560)))
    }

    @Test fun blackScanBorderDoesNotPullTheAngle() {
        val page = straight.rotated(4.0)
        // A dark band down the left edge and along the bottom, as a scanner lid leaves.
        page.fill(0, 0, 60, page.height, 20)
        page.fill(0, page.height - 50, page.width, page.height, 20)
        assertEquals(4f, measure(page)!!, 0.3f)
    }

    @Test fun defaultChoiceSkipsTextAndSmallTilts() {
        assertTrue(PdfStraightenTools.straightenByDefault(PdfStraightenTools.PageSkew(0, 1.2f, false)))
        assertTrue(PdfStraightenTools.straightenByDefault(PdfStraightenTools.PageSkew(0, -0.5f, false)))
        assertFalse(PdfStraightenTools.straightenByDefault(PdfStraightenTools.PageSkew(0, 0.2f, false)))
        assertFalse(PdfStraightenTools.straightenByDefault(PdfStraightenTools.PageSkew(0, 3f, true)))
        assertFalse(PdfStraightenTools.straightenByDefault(PdfStraightenTools.PageSkew(0, null, false)))
    }

    private fun bodyText(doc: PDDocument, page: PDPage, mode: RenderingMode = RenderingMode.FILL) {
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.setRenderingMode(mode); cs.newLineAtOffset(72f, 600f)
            cs.showText("Body text survives straightening of this scanned page, every word of it.")
            cs.endText()
        }
    }

    @Test fun pagesWithVisibleTextAreSkippedButInvisibleOcrTextIsNot() {
        PDDocument().use { doc ->
            val text = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            bodyText(doc, text)
            val ocr = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            bodyText(doc, ocr, RenderingMode.NEITHER)
            doc.addPage(PDPage(PDRectangle.A4))
            assertEquals(listOf(true, false, false), PdfStraightenTools.pagesWithText(doc))
        }
    }

    /** The rotation of the first character of the page's text, in degrees anticlockwise in the page's coordinates. */
    private fun textAngle(doc: PDDocument): Double {
        var first: TextPosition? = null
        val stripper = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) { if (first == null) first = text; super.processTextPosition(text) }
        }
        stripper.getText(doc)
        val m = first!!.textMatrix
        return Math.toDegrees(atan2(m.shearY.toDouble(), m.scaleX.toDouble()))
    }

    /** pdfout-10: a Q too many in the page's own content must not end the turn part-way down the page. */
    @Test fun aSpareQDoesNotUndoTheTurn() = PDDocument().use { doc ->
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val name = PDResources().also { page.resources = it }.add(PDType1Font.HELVETICA).name
        page.setContents(PDStream(doc, "q Q Q BT /$name 12 Tf 50 60 Td (AFTER) Tj ET".toByteArray().inputStream()))
        PdfStraightenTools.straightenPage(doc, 0, 5f)
        assertEquals(5.0, textAngle(doc), 0.01)
    }

    @Test fun savingWrapsTheContentInARotationAboutTheCentreAndKeepsTheText() {
        for (rotation in listOf(0, 90)) {
            val file = File(context.cacheDir, "straighten_${rotation}_${System.nanoTime()}.pdf")
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                page.rotation = rotation
                page.cropBox = PDRectangle(20f, 30f, 500f, 760f)
                doc.addPage(page)
                bodyText(doc, page)
                assertEquals(1, PdfStraightenTools.straighten(doc, mapOf(0 to 3f, 5 to 2f)))
                doc.save(file)
            }
            PDDocument.load(file).use { doc ->
                val page = doc.getPage(0)
                val streams = page.contentStreams.asSequence().toList()
                val first = streams.first().createInputStream().use { String(it.readBytes()) }
                val last = streams.last().createInputStream().use { String(it.readBytes()) }
                val (turn, clip) = first.trim().lines()
                assertTrue(first, turn.startsWith("q ") && turn.endsWith(" cm"))
                // The old page's edge, turned with the content: what the crop hid does not show in the corner wedges.
                assertEquals("20.000000 30.000000 500.000000 760.000000 re W n", clip)
                assertEquals("Q", last.trim())
                // The page keeps its size and turn; its content is turned 3 degrees anticlockwise in page space.
                assertEquals(500f, page.cropBox.width, 0.01f)
                assertEquals(rotation, page.rotation)
                assertEquals(3.0, textAngle(doc), 0.01)
                // Turned text comes out in pieces across lines; every letter is still there, in order.
                val text = PDFTextStripper().getText(doc).filterNot { it.isWhitespace() }
                assertTrue(text, text.contains("Bodytextsurvivesstraighteningofthisscannedpage"))
                // The centre of the crop box stays where it was.
                val cm = turn.removePrefix("q ").removeSuffix(" cm").split(' ').map { it.toDouble() }
                val cx = 20.0 + 250.0
                val cy = 30.0 + 380.0
                assertEquals(cx, cm[0] * cx + cm[2] * cy + cm[4], 0.01)
                assertEquals(cy, cm[1] * cx + cm[3] * cy + cm[5], 0.01)
            }
            file.delete()
        }
    }
}
