package com.example.scanpro.imaging

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * W1-B: edits drawn as shapes (Tamil, Hindi, Arabic) get an invisible text layer, so the saved PDF can be searched and
 * copied and Find and replace sees the words. The shaper here is a stand-in (blocks of fixed width); what the phone's own
 * shaper draws is a device check.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ShapedTextLayerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val tamil = "வணக்கம் உலகம் இது"
    private val hindi = "नमस्ते दुनिया यह"
    private val arabic = "مرحبا بالعالم اليوم"

    @Before fun setUp() = PDFBoxResourceLoader.init(context)

    private val blocks = object : PdfTextEditor.Shaper {
        override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
        override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
            text.indices.filter { !text[it].isWhitespace() }.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
    }

    private fun sample(rotation: Int = 0): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        page.rotation = rotation
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello World"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.TIMES_BOLD, 18f); cs.newLineAtOffset(72f, 650f); cs.showText("Total: 100"); cs.endText()
        }
        return reload(doc)
    }

    private fun reload(doc: PDDocument): PDDocument {
        val bytes = ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        doc.close()
        return PDDocument.load(bytes)
    }

    /**
     * The words as text extraction reads them, by position along each line's own direction: on a line that reads up or
     * down the shown page the invisible words now lie along it (m9), as the page's own words there do, and extraction
     * in content order reads such a line a letter at a time, the original words and the new alike.
     */
    private fun words(doc: PDDocument) = PDFTextStripper().apply { sortByPosition = true }.getText(doc).trim().split(Regex("\\s+"))

    /** The words of the shaped scripts only: the page's other lines ("Total: 100") are ordinary text. */
    private fun scriptWords(doc: PDDocument) = words(doc).filter { w -> w.any { PdfTextEditor.needsShaping(it.toString()) } }

    private fun edit(doc: PDDocument, line: String, text: String, extra: (PdfTextEditor.Edit) -> PdfTextEditor.Edit = { it }): PdfTextEditor.Edit {
        val span = PdfTextEditor.spans(doc, 0).first { it.text == line }
        return extra(PdfTextEditor.Edit(0, span.index, text, bold = false, italic = false, size = 12f))
    }

    /** Applies [edits] with the stand-in shaper and writes the layer, as the edit tool does. */
    private fun run(doc: PDDocument, vararg edits: PdfTextEditor.Edit): PdfTextEditor.Outcome {
        val outcome = PdfTextEditor.apply(doc, edits.toList(), shaper = blocks)
        ShapedTextLayer.append(doc, outcome.placed, blocks)
        return outcome
    }

    @Test fun tamilAndHindiEditsComeBackAsWordsInOrder() {
        sample().use { doc ->
            val outcome = run(doc, edit(doc, "Hello World", tamil), edit(doc, "Total: 100", hindi))
            assertEquals(2, outcome.shaped)
            reload(doc).use { saved ->
                val got = scriptWords(saved)
                // Top line first (Tamil), then the Hindi line; each word once and in typed order.
                assertEquals(tamil.split(" ") + hindi.split(" "), got)
                // The words are invisible text, not a second visible copy of the shapes.
                val spans = PdfTextEditor.spans(saved, 0)
                assertTrue(spans.isNotEmpty() && spans.all { it.shaped && !it.invisible })
                assertFalse(PDFTextStripper().getText(saved).contains("Hello"))
            }
        }
    }

    @Test fun wordBoxesSitInsideTheBoxTheEngineReported() {
        sample().use { doc ->
            val outcome = run(doc, edit(doc, "Hello World", tamil))
            val placed = outcome.placed.single()
            reload(doc).use { saved ->
                val spans = PdfTextEditor.spans(saved, 0).filter { it.shaped }
                assertTrue(spans.isNotEmpty())
                for (span in spans) {
                    assertTrue("${span.left} in ${placed.left}..${placed.right}", span.left >= placed.left - 1.5f && span.right <= placed.right + 1.5f)
                    assertTrue("${span.top}..${span.bottom} in ${placed.top}..${placed.bottom}", span.top >= placed.top - 3f && span.bottom <= placed.bottom + 3f)
                }
            }
        }
    }

    @Test fun wordsOfOneLineAreSeparateBoxesLeftToRight() {
        val placed = PdfTextEditor.Placed(edit(sample(), "Hello World", hindi), 72f, 100f, 272f, 116f)
        val tokens = ShapedTextLayer.tokensOf(placed, blocks, 595f, 842f)
        assertEquals(hindi.split(" "), tokens.map { it.text })
        val boxes = tokens.map { it.box!! }
        assertTrue(boxes.zipWithNext().all { (a, b) -> a.right <= b.left + 1e-4f })
        assertEquals(72f / 595f, boxes.first().left, 1e-3f)
        assertEquals(272f / 595f, boxes.last().right, 1e-3f)
    }

    @Test fun anArabicLineKeepsItsWordsInTypedOrderRightToLeft() {
        val placed = PdfTextEditor.Placed(edit(sample(), "Hello World", arabic), 72f, 100f, 272f, 116f)
        val tokens = ShapedTextLayer.tokensOf(placed, blocks, 595f, 842f)
        assertEquals(arabic.split(" "), tokens.map { it.text })
        // The first typed word is the rightmost one.
        assertTrue(tokens.map { it.box!!.left }.zipWithNext().all { (a, b) -> a > b })
    }

    @Test fun searchAndFindAndReplaceSeeTheWords() {
        val source = File(context.cacheDir, "shaped_src.pdf")
        sample().use { it.save(source) }
        val out = File(context.cacheDir, "shaped_out.pdf")
        PDDocument.load(source).use { doc ->
            run(doc, edit(doc, "Hello World", tamil), edit(doc, "Total: 100", hindi))
            doc.save(out)
        }
        runBlocking {
            PdfTextEditSession.open(context, Uri.fromFile(out)).use { session ->
                assertEquals(1, session.find("உலகம்", matchCase = true).size)
                assertEquals(1, session.find("दुनिया", matchCase = true).size)
                assertTrue(session.find("Hello", matchCase = false).isEmpty())
            }
        }
    }

    @Test fun aSecondEditOfTheSameLineStartsFromTheOriginalAndLeavesNoOldWords() {
        val source = File(context.cacheDir, "shaped_src2.pdf")
        sample().use { it.save(source) }
        fun save(text: String): ByteArray = PDDocument.load(source).use { doc ->
            run(doc, edit(doc, "Hello World", text))
            ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        }
        val first = save(tamil)
        val second = save(hindi)
        PDDocument.load(first).use { assertEquals(tamil.split(" "), scriptWords(it)) }
        PDDocument.load(second).use { saved ->
            assertEquals(hindi.split(" "), scriptWords(saved))
        }
    }

    @Test fun otherScriptsAndPlainEditsAddNoLayer() {
        sample().use { doc ->
            val outcome = PdfTextEditor.apply(doc, listOf(edit(doc, "Hello World", "Good morning")), shaper = blocks)
            assertEquals(0, outcome.shaped)
            val before = ByteArrayOutputStream().also { doc.save(it) }.size()
            assertEquals(0, ShapedTextLayer.append(doc, outcome.placed, blocks))
            assertEquals(before, ByteArrayOutputStream().also { doc.save(it) }.size())
        }
    }

    @Test fun aRotatedPageStillGetsWordsInsideTheBox() {
        sample(rotation = 90).use { doc ->
            val outcome = run(doc, edit(doc, "Hello World", hindi))
            val placed = outcome.placed.single()
            reload(doc).use { saved ->
                assertEquals(hindi.split(" "), scriptWords(saved))
                val spans = PdfTextEditor.spans(saved, 0).filter { it.shaped }
                assertTrue(spans.isNotEmpty())
                for (span in spans) assertTrue("${span.left}..${span.right} vs ${placed.left}..${placed.right}", span.left >= placed.left - 2f && span.right <= placed.right + 2f)
            }
        }
    }

    @Test fun theLayerIsSmall() {
        val plain = ByteArrayOutputStream().also { out -> sample().use { doc -> PdfTextEditor.apply(doc, listOf(edit(doc, "Hello World", tamil)), shaper = blocks); doc.save(out) } }.size()
        val layered = ByteArrayOutputStream().also { out -> sample().use { doc -> run(doc, edit(doc, "Hello World", tamil)); doc.save(out) } }.size()
        assertTrue("grew by ${layered - plain}", layered - plain < 60 * 1024)
    }

    @Test fun theEditToolWritesTheLayerWithThePhonesShaper() = runBlocking {
        val source = File(context.cacheDir, "shaped_tool_src.pdf")
        val spanIndex = sample().use { doc -> doc.save(source); PdfTextEditor.spans(doc, 0).first { s -> s.text == "Hello World" }.index }
        val out = File(context.cacheDir, "shaped_tool_out.pdf")
        val edits = listOf(PdfTextEditor.Edit(0, spanIndex, tamil, bold = false, italic = false, size = 12f))
        PdfTextEditTool.save(context, Uri.fromFile(source), edits, out)
        PDDocument.load(out).use { saved ->
            assertEquals(tamil.split(" "), scriptWords(saved))
            assertTrue(PdfTextEditor.spans(saved, 0).first { it.text.startsWith("வ") }.shaped)
        }
        // And again from the original with other words: the old ones are gone.
        PdfTextEditTool.save(context, Uri.fromFile(source), edits.map { it.copy(text = hindi) }, out)
        PDDocument.load(out).use { saved -> assertEquals(hindi.split(" "), scriptWords(saved)) }
    }

    // ---- M1: a shaped edit is a line a later session can edit and delete ------------------------------------------

    /** The page's content instructions, in order (names only). */
    private fun operators(doc: PDDocument): List<String> =
        com.tom_roush.pdfbox.pdfparser.PDFStreamParser(doc.getPage(0)).also { it.parse() }.tokens
            .filterIsInstance<com.tom_roush.pdfbox.contentstream.operator.Operator>().map { it.name }

    /** How many [PdfTextEditor.SHAPED_TAG] marks the page's content opens. */
    private fun marks(doc: PDDocument): Int {
        val tokens = com.tom_roush.pdfbox.pdfparser.PDFStreamParser(doc.getPage(0)).also { it.parse() }.tokens
        return tokens.indices.count { i ->
            (tokens[i] as? com.tom_roush.pdfbox.contentstream.operator.Operator)?.name == "BDC" &&
                (tokens.getOrNull(i - 2) as? com.tom_roush.pdfbox.cos.COSName)?.name == PdfTextEditor.SHAPED_TAG
        }
    }

    /** Saves [doc] (closing it) and opens the saved bytes: the next session's base. */
    private fun nextSession(doc: PDDocument): PDDocument = reload(doc)

    @Test fun aSavedTamilEditIsOneEditableLineInTheNextSession() {
        val saved = nextSession(sample().also { doc -> run(doc, edit(doc, "Hello World", "$tamil\nஇரண்டாம் வரி")) })
        saved.use { doc ->
            val spans = PdfTextEditor.spans(doc, 0)
            val shaped = spans.single { it.shaped }
            assertFalse("not hidden OCR text", shaped.invisible)
            // Both rows are one line to tap, in typed order, with the size and weight it was drawn at.
            assertEquals("$tamil\nஇரண்டாம் வரி", shaped.text)
            assertEquals(12f, shaped.fontSize, 0.01f)
            assertEquals(listOf(shaped.index), PdfTextEditor.paragraphOf(spans, shaped.index))
            assertEquals(2, marks(doc))
        }
    }

    @Test fun editingASavedTamilEditAgainLeavesOnlyTheNewWords() {
        val first = nextSession(sample().also { doc -> run(doc, edit(doc, "Hello World", tamil)) })
        val before = first.use { doc ->
            val shaped = PdfTextEditor.spans(doc, 0).single { it.shaped }
            val fills = operators(doc).count { it == "f" }
            val outcome = run(doc, PdfTextEditor.unchanged(shaped).copy(text = hindi))
            assertEquals(1, outcome.applied)
            assertEquals(0, outcome.covered)
            assertEquals(0, outcome.skipped)
            fills to nextSession(doc)
        }
        before.second.use { doc ->
            // The new words only: no Tamil word is found, and each Hindi word once.
            assertEquals(hindi.split(" "), scriptWords(doc))
            val text = PDFTextStripper().getText(doc)
            tamil.split(" ").forEach { assertFalse(it, text.contains(it)) }
            assertTrue(text.contains("Total: 100"))
            // The old shapes went with the old words: one mark for the new shapes, one for their words.
            assertEquals(2, marks(doc))
            assertEquals(before.first, operators(doc).count { it == "f" })
            // And it is still one editable line in the session after.
            val again = PdfTextEditor.spans(doc, 0).single { it.shaped }
            assertEquals(hindi, again.text)
        }
    }

    @Test fun deletingASavedTamilEditTakesTheShapesAndTheWordsAway() {
        sample().use { base ->
            val clean = operators(base).count { it == "f" }
            val saved = nextSession(base.also { doc -> run(doc, edit(doc, "Hello World", tamil)) })
            saved.use { doc ->
                val shaped = PdfTextEditor.spans(doc, 0).single { it.shaped }
                assertTrue(operators(doc).count { it == "f" } > clean)
                val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.unchanged(shaped).copy(text = "")), shaper = blocks)
                assertEquals(0, outcome.covered)
                nextSession(doc).use { after ->
                    assertEquals(emptyList<String>(), scriptWords(after))
                    // The outlines are cut out, not covered: no fill is left, no mark, no box drawn over them.
                    assertEquals(clean, operators(after).count { it == "f" })
                    assertEquals(0, marks(after))
                    assertEquals(listOf("Total: 100"), PdfTextEditor.spans(after, 0).map { it.text })
                    val ops = operators(after)
                    assertEquals(ops.count { it == "BDC" || it == "BMC" }, ops.count { it == "EMC" })
                    assertEquals(ops.count { it == "q" }, ops.count { it == "Q" })
                }
            }
        }
    }

    @Test fun aSavedTamilEditCanBeReplacedWithLatinWordsAndFoundByReplaceAll() {
        nextSession(sample().also { doc -> run(doc, edit(doc, "Hello World", tamil)) }).use { doc ->
            val shaped = PdfTextEditor.spans(doc, 0).single { it.shaped }
            val (edits, count) = PdfTextEditor.replaceAll(emptyList(), listOf(shaped), tamil, "Hello World", matchCase = true)
            assertEquals(1, count)
            assertEquals(0, PdfTextEditor.unchangeable(listOf(shaped)))
            PdfTextEditor.apply(doc, edits, shaper = blocks)
            nextSession(doc).use { after ->
                val text = PDFTextStripper().getText(after)
                assertTrue(text, text.contains("World"))
                assertFalse(text, text.contains("உலகம்"))
                // Written as ordinary text where the shapes started, in the size they were drawn at.
                val line = PdfTextEditor.spans(after, 0).first { "World" in it.text }
                assertFalse(line.shaped || line.invisible)
                assertEquals(shaped.left, line.left, 3f)
                assertEquals(12f, line.fontSize, 0.5f)
            }
        }
    }

    @Test fun aLineUpTheSideOfThePageGetsItsWordsAlongIt() {
        // m9: a heading that reads up the side; its invisible words used to lie across, each squeezed into a sliver.
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 14f)
            cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix(0f, 1f, -1f, 0f, 60f, 300f)); cs.showText("Side heading words"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(150f, 700f); cs.showText("Body"); cs.endText()
        }
        reload(doc0).use { doc ->
            val outcome = run(doc, edit(doc, "Side heading words", tamil) { it.copy(size = 14f) })
            val placed = outcome.placed.single()
            assertEquals(90, placed.along?.rotation)
            reload(doc).use { saved ->
                assertEquals(tamil.split(" "), scriptWords(saved))
                // The page's own turn is as it was.
                assertEquals(0, saved.getPage(0).rotation)
                val span = PdfTextEditor.spans(saved, 0).single { it.shaped }
                val wide = span.right - span.left
                val tall = span.bottom - span.top
                assertTrue("laid along the line: $wide x $tall", tall > wide * 3f)
                assertTrue("inside the edit's box", span.left >= placed.left - 2f && span.right <= placed.right + 2f &&
                    span.top >= placed.top - 2f && span.bottom <= placed.bottom + 2f)
            }
        }
    }
}
