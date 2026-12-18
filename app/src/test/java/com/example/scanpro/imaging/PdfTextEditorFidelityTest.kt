package com.example.scanpro.imaging

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSNumber
import com.tom_roush.pdfbox.cos.COSObject
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureTreeRoot
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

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

    private val longest = "Widget deluxe edition with an extra long description that goes on and on about its many features and colours"

    @Test fun textTooLongEvenAtHalfSizeStaysOneRowCutOffAtTheQtyColumn() {
        // m2: with the rows below pushed down (the default) a table row stays one row: half size, cut off at Qty.
        invoice().use { doc0 ->
            val spans0 = PdfTextEditor.spans(doc0, 0)
            val widget = spans0.first { it.text == "Widget" }
            val gadget = spans0.first { it.text == "Gadget" }
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(widget).copy(text = longest)))
            assertEquals(1, outcome.clipped)
            // The box the editor marks ends at the column, not past it.
            assertTrue("placed right ${outcome.placed.single().right}", outcome.placed.single().right < qtyLeft)
            reload(doc0).use { doc ->
                val spans = PdfTextEditor.spans(doc, 0)
                // One row at half size on the row's own baseline (the words hidden past Qty still read, under its cells).
                val small = spans.filter { it.fontSize < 7f }
                assertTrue(small.first().text, small.first().text.startsWith("Widget deluxe"))
                assertEquals(6f, small.first().fontSize, 0.01f)
                small.forEach { assertEquals(widget.bottom, it.bottom, 2f) }
                // Nothing below moved, and the Qty cell is where it was.
                assertEquals(gadget.top, spans.single { it.text == "Gadget" }.top, 0.01f)
                assertEquals(widget.top, spans.single { it.text == "2" && it.fontSize > 11f }.top, 0.01f)
                // The words past the column are clipped away: a clip path comes before them.
                val ops = operators(doc).map { it.first }
                assertTrue(ops.contains("W"))
                assertTrue(ops.indexOf("W") < ops.lastIndexOf("TJ").coerceAtLeast(ops.lastIndexOf("Tj")))
            }
        }
    }

    @Test fun withPushBelowOffTextTooLongAtHalfSizeStillBreaksBeforeTheQtyColumn() {
        invoice().use { doc0 ->
            val widget = PdfTextEditor.spans(doc0, 0).first { it.text == "Widget" }
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(widget).copy(text = longest, pushBelow = false)))
            assertEquals(0, outcome.clipped)
            reload(doc0).use { doc ->
                val lines = PdfTextEditor.spans(doc, 0).filter { it.left < qtyLeft && it.fontSize < 12f }.sortedBy { it.top }
                assertTrue(lines.size >= 2)
                assertEquals(longest, lines.joinToString(" ") { it.text })
                lines.forEach { assertTrue("right edge ${it.right}", it.right < qtyLeft); assertEquals(6f, it.fontSize, 0.6f) }
            }
        }
    }

    @Test fun aRightAlignedPriceThatGrowsLeftStopsAtTheQtyColumn() {
        // m1: a right-aligned edit grows to the left; it used to run over the Qty cell.
        invoice().use { doc0 ->
            val price = PdfTextEditor.spans(doc0, 0).first { it.text == "9.99" }
            val qty = PdfTextEditor.spans(doc0, 0).first { it.text == "2" }
            val longer = "1,234,567.99 incl. VAT and delivery"
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(price).copy(text = longer, align = PdfTextEditor.Align.RIGHT)))
            reload(doc0).use { doc ->
                val edited = PdfTextEditor.spans(doc, 0).single { it.text == longer }
                assertTrue("left edge ${edited.left} past Qty ${qty.right}", edited.left > qty.right)
                assertEquals("still ends where the old price ended", price.right, edited.right, 1f)
                assertTrue("made smaller to fit: ${edited.fontSize}", edited.fontSize < 12f)
            }
        }
    }

    @Test fun aCentredEditKeepsClearOfBothNeighbours() {
        invoice().use { doc0 ->
            val qty = PdfTextEditor.spans(doc0, 0).first { it.text == "2" }
            val widget = PdfTextEditor.spans(doc0, 0).first { it.text == "Widget" }
            val price = PdfTextEditor.spans(doc0, 0).first { it.text == "9.99" }
            val longer = "two hundred and forty-two units, boxed in pairs"
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(qty).copy(text = longer, align = PdfTextEditor.Align.CENTRE)))
            reload(doc0).use { doc ->
                val edited = PdfTextEditor.spans(doc, 0).single { it.text == longer }
                assertTrue("left ${edited.left} vs Widget ${widget.right}", edited.left > widget.right)
                assertTrue("right ${edited.right} vs price ${price.left}", edited.right < price.left)
            }
        }
    }

    @Test fun zeroOrNegativeHorizontalScalingCountsAsFull() {
        // m3: Tz 0 or below (mirrored or hidden text tricks) made the new words 5 % wide.
        assertEquals(1f, PdfTextEditor.scaleOf(0f), 0f)
        assertEquals(1f, PdfTextEditor.scaleOf(-100f), 0f)
        assertEquals(1f, PdfTextEditor.scaleOf(Float.NaN), 0f)
        assertEquals(1f, PdfTextEditor.scaleOf(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0.8f, PdfTextEditor.scaleOf(80f), 1e-6f)
    }

    @Test fun indianWordsKeepTheirVowelSignsSoAnAncestorsAlternativeTextGoes() {
        // m-a: vowel signs and viramas split "சுரேஷ்" into one-letter pieces, all of which the new text also had, so
        // nothing counted as gone and a section's /ActualText kept the old name.
        val tamil = PdfTextEditor.goneWords(listOf("சுரேஷ்"), listOf("ரமேஷ் சுந்தர்"))
        assertEquals(setOf("சுரேஷ்"), tamil)
        assertTrue(PdfTextEditor.mentions("வாடிக்கையாளர்: சுரேஷ்", tamil))
        assertFalse(PdfTextEditor.mentions("வாடிக்கையாளர்: ரமேஷ்", tamil))
        val hindi = PdfTextEditor.goneWords(listOf("ग्राहक सुरेश"), listOf("ग्राहक रमेश सुंदर"))
        assertEquals(setOf("सुरेश"), hindi)
        assertTrue(PdfTextEditor.mentions("ग्राहक: सुरेश कुमार", hindi))
        assertFalse(PdfTextEditor.mentions("ग्राहक: रमेश", hindi))
    }

    @Test fun ancestorAlternativeTextsAreMatchedWithoutSpacesHyphensOrBreaks() {
        // m4: a section's /ActualText written differently from the cut words still counts.
        assertTrue(PdfTextEditor.mentions("This is confidential", setOf("confi", "dential")))
        assertTrue(PdfTextEditor.mentions("Card 41111111 on file", setOf("4111", "1111")))
        assertTrue(PdfTextEditor.mentions("Card 4111-1111", setOf("41111111")))
        assertTrue(PdfTextEditor.mentions("本文件为机密文件", setOf("机密")))
        assertTrue(PdfTextEditor.mentions("机密", setOf("这是机密信息")))
        assertFalse(PdfTextEditor.mentions("A line that stays", setOf("1234", "555")))
        assertFalse(PdfTextEditor.mentions("Contact us", setOf("at")))
        assertFalse(PdfTextEditor.mentions("公开信息", setOf("机密")))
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

    // ---- B5: one changed letter keeps the line's font and kerning -------------------------------------------------

    /** Each letter drawn on page 0: its character, where it starts along the line, and its font's name. */
    private fun letters(doc: PDDocument): List<Triple<String, Float, String>> {
        val out = ArrayList<Triple<String, Float, String>>()
        object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                out += Triple(text.unicode, text.xDirAdj, PdfTextEditor.baseName(text.font.name))
                super.processTextPosition(text)
            }
        }.getText(doc)
        return out
    }

    @Test fun aLetterTheEmbeddedFontLacksChangesOnlyThatLetter() {
        val ttf = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
        Assume.assumeTrue("needs the DejaVu font (present on Ubuntu)", ttf.canRead())
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        val font = PDType0Font.load(doc0, ttf)
        PDPageContentStream(doc0, page).use { cs -> cs.beginText(); cs.setFont(font, 14f); cs.newLineAtOffset(60f, 500f); cs.showText("Price 100 USD"); cs.endText() }
        reload(doc0).use { doc1 ->
            val span = PdfTextEditor.spans(doc1, 0).single()
            // The cut-down copy of the font has no E and no R.
            val outcome = PdfTextEditor.apply(doc1, listOf(PdfTextEditor.unchanged(span).copy(text = "Price 100 EUR")))
            assertEquals(1, outcome.applied)
            reload(doc1).use { doc ->
                assertTrue(text(doc), text(doc).contains("Price 100 EUR"))
                val drawn = letters(doc).filter { it.first.isNotBlank() }
                assertEquals("Price100EUR", drawn.joinToString("") { it.first })
                for ((letter, _, name) in drawn) {
                    if (letter == "E" || letter == "R") assertTrue("$letter in $name", name.startsWith("Helvetica"))
                    else assertTrue("$letter in $name", name.startsWith("DejaVuSans"))
                }
            }
        }
    }

    @Test fun kerningOfTheLettersKeptIsKept() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 20f); cs.newLineAtOffset(72f, 600f)
            // A typesetter's kerning: A and V pulled together, T and o too.
            cs.showTextWithPositioning(arrayOf<Any>("W", 60f, "AV", 80f, "E", -40f, "S To", 90f, "o"))
            cs.endText()
        }
        reload(doc0).use { doc1 ->
            val span = PdfTextEditor.spans(doc1, 0).single()
            assertEquals("WAVES Too", span.text)
            val before = letters(doc1)
            // One letter in the middle changed: everything before and after it keeps its place against its neighbours.
            PdfTextEditor.apply(doc1, listOf(PdfTextEditor.unchanged(span).copy(text = "WAVEZ Too")))
            reload(doc1).use { doc ->
                val after = letters(doc)
                assertEquals("WAVEZ Too", after.joinToString("") { it.first })
                fun gaps(list: List<Triple<String, Float, String>>, from: Int, to: Int) = (from until to).map { list[it + 1].second - list[it].second }
                val kept = gaps(before, 0, 3) to gaps(before, 6, 8)
                val now = gaps(after, 0, 3) to gaps(after, 6, 8)
                for ((a, b) in kept.first.zip(now.first) + kept.second.zip(now.second)) assertEquals(a, b, 0.02f)
                // The line still starts where it did.
                assertEquals(before[0].second, after[0].second, 0.05f)
            }
        }
    }

    // ---- B16: no deleted words left in a tagged PDF's alternative texts -------------------------------------------

    /** Every string and every decoded stream in the saved file, searched for [word] (case ignored). */
    private fun anywhere(doc: PDDocument, word: String): List<String> {
        val bytes = ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        val found = ArrayList<String>()
        PDDocument.load(bytes).use { saved ->
            val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<COSBase, Boolean>())
            fun walk(value: COSBase?, where: String) {
                val base = if (value is COSObject) value.`object` else value
                if (base == null || !seen.add(base)) return
                when (base) {
                    is COSString -> if (base.string.contains(word, ignoreCase = true)) found += "$where: ${base.string}"
                    is COSStream -> {
                        val data = base.createInputStream().use { it.readBytes() }
                        if (String(data, Charsets.ISO_8859_1).contains(word, ignoreCase = true)) found += "$where: stream"
                        base.entrySet().forEach { (k, v) -> walk(v, "$where/${k.name}") }
                    }
                    is COSDictionary -> base.entrySet().forEach { (k, v) -> walk(v, "$where/${k.name}") }
                    is COSArray -> for (i in 0 until base.size()) walk(base.get(i), "$where[$i]")
                    else -> {}
                }
            }
            walk(saved.document.trailer, "trailer")
        }
        return found
    }

    /**
     * A tagged page: "Call 555 1234 now" in a /P (MCID 0) holding a /Span with that /ActualText inline, "Kept line" in a
     * /P (MCID 1) whose element has an /Alt, and "Phone 555 1234" in a /Span whose /ActualText is in the page's
     * /Properties. The structure elements repeat the words in /ActualText, and their /Sect parent's /Alt holds 1234.
     */
    private fun tagged(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val resources = PDResources()
        val font = resources.add(PDType1Font.HELVETICA)
        val properties = COSDictionary()
        properties.setItem(COSName.getPDFName("MC0"), COSDictionary().apply { setString(COSName.getPDFName("ActualText"), "Phone 555 1234") })
        resources.cosObject.setItem(COSName.PROPERTIES, properties)
        page.resources = resources
        val f = font.name
        val content = """
            /P <</MCID 0>> BDC /Span <</ActualText (Call 555 1234 now)>> BDC
            BT /$f 12 Tf 72 700 Td (Call 555 1234 now) Tj ET
            EMC EMC
            /P <</MCID 1>> BDC BT /$f 12 Tf 72 680 Td (Kept line) Tj ET EMC
            /Span /MC0 BDC BT /$f 12 Tf 72 660 Td (Phone 555 1234) Tj ET EMC
        """.trimIndent()
        val stream = PDStream(doc)
        stream.createOutputStream().use { it.write(content.toByteArray(Charsets.ISO_8859_1)) }
        page.setContents(stream)
        val root = PDStructureTreeRoot()
        doc.documentCatalog.structureTreeRoot = root
        val section = COSDictionary().apply {
            setName(COSName.TYPE, "StructElem"); setName(COSName.S, "Sect"); setItem(COSName.P, root.cosObject)
            setString(COSName.getPDFName("Alt"), "Contact section 1234")
        }
        fun element(id: Int, key: String, words: String) = COSDictionary().apply {
            setName(COSName.TYPE, "StructElem"); setName(COSName.S, "P"); setItem(COSName.P, section)
            setItem(COSName.PG, page.cosObject); setInt(COSName.K, id); setString(COSName.getPDFName(key), words)
        }
        val first = element(0, "ActualText", "Call 555 1234 now")
        val second = element(1, "Alt", "A line that stays")
        section.setItem(COSName.K, COSArray().apply { add(first); add(second) })
        root.cosObject.setItem(COSName.K, section)
        val owners = COSArray().apply { add(first); add(second) }
        root.cosObject.setItem(COSName.getPDFName("ParentTree"), COSDictionary().apply { setItem(COSName.NUMS, COSArray().apply { add(COSInteger.get(0)); add(owners) }) })
        page.structParents = 0
        return reload(doc)
    }

    @Test fun deletedWordsLeaveNoActualTextOrAltBehind() {
        tagged().use { doc0 ->
            assertTrue(anywhere(doc0, "1234").size >= 4)
            val spans = PdfTextEditor.spans(doc0, 0)
            val call = spans.single { it.text == "Call 555 1234 now" }
            val phone = spans.single { it.text == "Phone 555 1234" }
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.unchanged(call).copy(text = "Call us now"), PdfTextEditor.unchanged(phone).copy(text = "")))
            reload(doc0).use { doc ->
                val all = text(doc)
                assertFalse(all, all.contains("1234"))
                assertTrue(all, all.contains("Call us now") && all.contains("Kept line"))
                assertEquals(emptyList<String>(), anywhere(doc, "1234"))
                assertEquals(emptyList<String>(), anywhere(doc, "555"))
                // The untouched line's element keeps its /Alt, and the marked content stays balanced.
                assertEquals(1, anywhere(doc, "A line that stays").size)
                val ops = operators(doc).map { it.first }
                assertEquals(ops.count { it == "BDC" || it == "BMC" }, ops.count { it == "EMC" })
            }
        }
    }

    // ---- B1 (wave 2): text in a nested drawing ----------------------------------------------------------------

    @Test fun deletedTextInsideANestedDrawingLeavesTheFile() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        val form = PDFormXObject(doc0)
        form.bBox = PDRectangle(0f, 0f, 300f, 100f)
        form.resources = PDResources()
        PDPageContentStream(doc0, form, form.stream.createOutputStream()).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(10f, 50f); cs.showText("Phone 555 1234"); cs.endText()
        }
        PDPageContentStream(doc0, page).use { cs -> cs.drawForm(form) }
        reload(doc0).use { doc ->
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(PdfTextEditor.spans(doc, 0).single()).copy(text = "")))
            reload(doc).use { d2 -> assertEquals(emptyList<String>(), anywhere(d2, "1234")) }
        }
    }
}
