package com.example.scanpro.imaging

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/**
 * Edit PDF engine fidelity (W1-A of the 2026-12-18 audit): an edited line keeps its own character spacing, word spacing
 * and horizontal scaling (B3), wraps at the next column rather than the page edge (B4), keeps its font and kerning for
 * the letters not changed (B5), and leaves no deleted words in a tagged PDF's /ActualText or /Alt (B16).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfTextEditorFidelityTest {
    @Before fun setUp() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Application>())

    private fun reload(doc: PDDocument): PDDocument {
        val bytes = ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        doc.close()
        return PDDocument.load(bytes)
    }

    private fun text(doc: PDDocument) = PDFTextStripper().getText(doc)

    /** Every operator of page 0's content with its operands. */
    private fun operators(doc: PDDocument): List<Pair<String, List<Any>>> {
        val parser = PDFStreamParser(doc.getPage(0))
        parser.parse()
        val out = ArrayList<Pair<String, List<Any>>>()
        val operands = ArrayList<Any>()
        for (token in parser.tokens) {
            if (token is Operator) { out += token.name to operands.toList(); operands.clear() } else operands += token
        }
        return out
    }

    // ---- B3: character spacing, word spacing and horizontal scaling ---------------------------------------------

    /** One Helvetica line drawn with Tc 0.8, Tw 4 and Tz 80. */
    private fun spaced(words: String): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.setCharacterSpacing(0.8f); cs.setWordSpacing(4f); cs.setHorizontalScaling(80f)
            cs.newLineAtOffset(72f, 700f); cs.showText(words); cs.endText()
        }
        return reload(doc)
    }

    @Test fun aLinesSpacingIsReadIntoItsSpan() {
        spaced("Total amount due").use { doc ->
            val span = PdfTextEditor.spans(doc, 0).single()
            assertEquals(0.8f, span.charSpacing, 0.01f)
            assertEquals(4f, span.wordSpacing, 0.01f)
            assertEquals(80f, span.horizontalScaling, 0.01f)
        }
    }

    @Test fun anEditedLineKeepsItsSpacingAndScaling() {
        val replacement = "Total sum due by Friday"
        // The same words as if the PDF had set them itself: what the edited line has to measure.
        val reference = spaced(replacement).use { doc -> PdfTextEditor.spans(doc, 0).single().let { it.right - it.left } }
        spaced("Total amount due").use { doc0 ->
            val span = PdfTextEditor.spans(doc0, 0).single()
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(span).copy(text = replacement)))
            reload(doc0).use { doc ->
                val edited = PdfTextEditor.spans(doc, 0).single()
                assertEquals(replacement, edited.text)
                val width = edited.right - edited.left
                assertEquals("width $width against $reference", reference, width, reference * 0.02f)
                assertEquals(0.8f, edited.charSpacing, 0.01f)
                assertEquals(4f, edited.wordSpacing, 0.01f)
                assertEquals(80f, edited.horizontalScaling, 0.01f)
                // The new words set the three again (the old line's own settings are still there before them).
                val ops = operators(doc)
                fun values(name: String) = ops.filter { it.first == name }.map { (it.second.single() as COSNumber).floatValue() }
                assertEquals(listOf(0.8f, 0.8f), values("Tc"))
                assertEquals(listOf(4f, 4f), values("Tw"))
                assertEquals(listOf(80f, 80f), values("Tz"))
            }
        }
    }

    @Test fun letterSpacingAskedForIsAddedToTheLinesOwn() {
        spaced("Total amount due").use { doc0 ->
            val span = PdfTextEditor.spans(doc0, 0).single()
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(span).copy(text = "Total due", letterSpacing = 1f)))
            reload(doc0).use { doc -> assertEquals(1.8f, PdfTextEditor.spans(doc, 0).single().charSpacing, 0.01f) }
        }
    }

    // ---- B4: wrapping at the next column ------------------------------------------------------------------------

    /** An invoice: Item, Qty and Price columns at x 72, 300 and 400, a header and two rows. */
    private fun invoice(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            fun cell(x: Float, y: Float, words: String) {
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(x, y); cs.showText(words); cs.endText()
            }
            listOf(700f to listOf("Item", "Qty", "Price"), 680f to listOf("Widget", "2", "9.99"), 660f to listOf("Gadget", "1", "24.50"))
                .forEach { (y, cells) -> cells.forEachIndexed { i, words -> cell(listOf(72f, 300f, 400f)[i], y, words) } }
        }
        return reload(doc)
    }

    private val qtyLeft = 300f

    @Test fun aLongerItemNameIsMadeToFitBeforeTheQtyColumn() {
        invoice().use { doc0 ->
            val widget = PdfTextEditor.spans(doc0, 0).first { it.text == "Widget" }
            val qty = PdfTextEditor.spans(doc0, 0).first { it.text == "2" }
            val gadget = PdfTextEditor.spans(doc0, 0).first { it.text == "Gadget" }
            val longer = "Widget deluxe edition with extra long description"
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(widget).copy(text = longer)))
            reload(doc0).use { doc ->
                val spans = PdfTextEditor.spans(doc, 0)
                val edited = spans.single { it.text == longer }
                assertTrue("right edge ${edited.right}", edited.right < qtyLeft)
                // Smaller, but not below half size, and on the row's own baseline.
                assertTrue("size ${edited.fontSize}", edited.fontSize in 6f..11.99f)
                assertEquals(widget.bottom, edited.bottom, 1.5f)
                // The Qty cell and the row below are where they were.
                val qtyAfter = spans.single { it.text == "2" }
                assertEquals(qty.left, qtyAfter.left, 0.01f)
                assertEquals(qty.top, qtyAfter.top, 0.01f)
                assertEquals(gadget.top, spans.single { it.text == "Gadget" }.top, 0.01f)
            }
        }
    }

    @Test fun textTooLongEvenAtHalfSizeBreaksBeforeTheQtyColumn() {
        invoice().use { doc0 ->
            val widget = PdfTextEditor.spans(doc0, 0).first { it.text == "Widget" }
            val longest = "Widget deluxe edition with an extra long description that goes on and on about its many features and colours"
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(widget).copy(text = longest)))
            reload(doc0).use { doc ->
                val lines = PdfTextEditor.spans(doc, 0).filter { it.left < qtyLeft && it.fontSize < 12f }.sortedBy { it.top }
                assertTrue(lines.size >= 2)
                assertEquals(longest, lines.joinToString(" ") { it.text })
                lines.forEach { assertTrue("right edge ${it.right}", it.right < qtyLeft); assertEquals(6f, it.fontSize, 0.6f) }
            }
        }
    }

    @Test fun wrappingOnBreaksAtTheQtyColumnNotThePageEdge() {
        invoice().use { doc0 ->
            val widget = PdfTextEditor.spans(doc0, 0).first { it.text == "Widget" }
            val longer = "Widget deluxe edition with extra long description"
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(widget).copy(text = longer, wrap = true)))
            reload(doc0).use { doc ->
                val lines = PdfTextEditor.spans(doc, 0).filter { it.left < qtyLeft && it.text !in setOf("Item", "Gadget") }.sortedBy { it.top }
                assertEquals(longer, lines.joinToString(" ") { it.text })
                assertTrue(lines.size >= 2)
                lines.forEach { assertTrue("right edge ${it.right}", it.right < qtyLeft); assertEquals(12f, it.fontSize, 0.01f) }
            }
        }
    }

    @Test fun newWrappedTextStopsBeforeTheNextColumn() {
        invoice().use { doc0 ->
            // Tapped on the Gadget row's baseline, between the Item and Qty columns.
            val gadget = PdfTextEditor.spans(doc0, 0).first { it.text == "Gadget" }
            val words = "a note added beside the item that is far too long for the room"
            PdfTextEditor.apply(
                doc0,
                listOf(PdfTextEditor.Edit(0, PdfTextEditor.NEW, words, bold = false, italic = false, size = 10f, x = 130f, y = gadget.bottom - 3f, wrap = true, id = 1))
            )
            reload(doc0).use { doc ->
                val lines = PdfTextEditor.spans(doc, 0).filter { it.fontSize == 10f }
                assertEquals(words, lines.sortedBy { it.top }.joinToString(" ") { it.text })
                lines.forEach { assertTrue("right edge ${it.right}", it.right < qtyLeft) }
            }
        }
    }
}
