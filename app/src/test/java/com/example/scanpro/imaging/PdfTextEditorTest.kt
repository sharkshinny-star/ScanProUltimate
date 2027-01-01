package com.example.scanpro.imaging

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Edit PDF text (F193): spans, cutting the old letters out, keeping the rest of a line in place, the PDF's own font
 * (also a cut-down embedded one), a bold or italic asked for, removal, and text inside a nested drawing (covered).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfTextEditorTest {
    @Before fun setUp() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Application>())

    private fun reload(doc: PDDocument): PDDocument {
        val bytes = ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
        doc.close()
        return PDDocument.load(bytes)
    }
    private fun text(doc: PDDocument) = PDFTextStripper().getText(doc)

    private fun sample(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Hello World"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.TIMES_BOLD, 18f); cs.newLineAtOffset(72f, 650f); cs.showText("Total: 100"); cs.endText()
            // One TJ with two runs far apart: two spans from one instruction.
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(72f, 600f)
            cs.showTextWithPositioning(arrayOf<Any>("Left", -8000f, "Right")); cs.endText()
        }
        return reload(doc)
    }

    @Test fun spansCarryTextFontSizeAndWeight() {
        sample().use { doc ->
            val spans = PdfTextEditor.spans(doc, 0)
            assertEquals(listOf("Hello World", "Total: 100", "Left", "Right"), spans.map { it.text })
            val total = spans[1]
            assertEquals("Times-Bold", total.fontName)
            assertEquals(18f, total.fontSize, 0.01f)
            assertTrue(total.bold)
            assertFalse(spans[0].bold)
        }
    }

    @Test fun spaceGlyphsAtTheEdgesOfALineAreNotPartOfItsBox() {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("  Total  "); cs.endText()
        }
        reload(doc).use { reloaded ->
            val span = PdfTextEditor.spans(reloaded, 0).single()
            assertEquals("Total", span.text)
            // Two Helvetica spaces at 12 pt are 6.7 pt wide, and "Total" is 26.7 pt: the box starts after the leading
            // spaces and ends before the trailing ones.
            assertTrue("box starts after the leading spaces: ${span.left}", span.left > 77f)
            assertTrue("box ends before the trailing spaces: ${span.right}", span.right < 107.5f)
        }
    }

    @Test fun editReplacesTheWordsInTheSameFontAndRemovesTheOldOnes() {
        sample().use { doc0 ->
            val span = PdfTextEditor.spans(doc0, 0)[0]
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, span.index, "Hello ScanPro", bold = false, italic = false, size = span.fontSize)))
            assertEquals(PdfTextEditor.Outcome(1, 1, 0, 0), outcome.copy(placed = emptyList()))
            reload(doc0).use { doc ->
                val all = text(doc)
                assertTrue(all, "Hello ScanPro" in all)
                assertFalse(all, "World" in all)
                val again = PdfTextEditor.spans(doc, 0).first { it.text == "Hello ScanPro" }
                assertEquals("Helvetica", again.fontName)
                assertEquals(span.left, again.left, 0.5f)
                assertEquals(span.bottom, again.bottom, 0.5f)
            }
        }
    }

    @Test fun anEditAfterNextLineInstructionsCutsTheRightLetters() {
        // F290: T*, TD, ' and " run sub-operators through processOperator, which counted them as instructions of their
        // own; after the first T* the edit cut letters out of a different instruction.
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.setLeading(20f); cs.newLineAtOffset(72f, 700f)
            cs.showText("Line one"); cs.newLine(); cs.showText("Line two"); cs.newLine(); cs.showText("Line three")
            cs.endText()
        }
        reload(doc0).use { doc ->
            val two = PdfTextEditor.spans(doc, 0).first { it.text == "Line two" }
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, two.index, "Changed", bold = false, italic = false, size = two.fontSize)))
            assertEquals("cut out, not covered with a white box", 0, outcome.covered)
            reload(doc).use { after ->
                val texts = PdfTextEditor.spans(after, 0).map { it.text }
                assertTrue(texts.toString(), "Line one" in texts && "Changed" in texts && "Line three" in texts)
                assertFalse(texts.toString(), texts.any { "two" in it })
            }
        }
    }

    @Test fun anEditLeavesTheNextSpansFirstLetterAlone() {
        // F290: a footnote "1" right after "Total", no space, smaller size: within a quarter em of the "l" it was cut
        // out with the edited word and never drawn back.
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f); cs.showText("Total")
            cs.setFont(PDType1Font.TIMES_ROMAN, 7f); cs.newLineAtOffset(26.7f, 4f); cs.showText("1"); cs.endText()
        }
        reload(doc0).use { doc ->
            val spans = PdfTextEditor.spans(doc, 0)
            val total = spans.first { it.text == "Total" }
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, total.index, "Sum", bold = false, italic = false, size = total.fontSize)))
            reload(doc).use { after ->
                val all = text(after)
                assertTrue(all, "Sum" in all)
                assertTrue("the footnote went too: $all (spans before: ${spans.map { it.text }})", "1" in all)
            }
        }
    }

    @Test fun cuttingPartOfAnInstructionLeavesTheRestWhereItWas() {
        sample().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0)
            val left = before.first { it.text == "Left" }
            val right = before.first { it.text == "Right" }
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, left.index, "L", bold = false, italic = false, size = left.fontSize)))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0)
                val moved = after.first { it.text == "Right" }
                assertEquals(right.left, moved.left, 0.2f)
                assertTrue(after.any { it.text == "L" })
                assertFalse(after.any { it.text == "Left" })
            }
        }
    }

    @Test fun boldAskedForUsesTheBoldFont() {
        sample().use { doc0 ->
            val span = PdfTextEditor.spans(doc0, 0)[0]
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, span.index, "Hello World", bold = true, italic = false, size = 14f)))
            assertEquals(1, outcome.similarFont)
            reload(doc0).use { doc ->
                val again = PdfTextEditor.spans(doc, 0).first { it.text == "Hello World" }
                assertEquals("Helvetica-Bold", again.fontName)
                assertEquals(14f, again.fontSize, 0.01f)
                assertTrue(again.bold)
            }
        }
    }

    @Test fun anEmbeddedCutDownFontIsKeptWhenItHasTheLetters() {
        val ttf = File("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf")
        Assume.assumeTrue("needs the DejaVu font (present on Ubuntu)", ttf.canRead())
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        val font = PDType0Font.load(doc0, ttf)
        PDPageContentStream(doc0, page).use { cs -> cs.beginText(); cs.setFont(font, 16f); cs.newLineAtOffset(50f, 500f); cs.showText("Hello there"); cs.endText() }
        reload(doc0).use { doc ->
            val span = PdfTextEditor.spans(doc, 0).single()
            assertTrue(span.fontName.startsWith("DejaVuSans"))
            // "there hello" uses only letters already in the subset; "Jump" does not.
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, 0, "Hollo three", bold = false, italic = false, size = 16f)))
            assertEquals(1, outcome.sameFont)
            reload(doc).use { d2 ->
                val s = PdfTextEditor.spans(d2, 0).single()
                assertEquals("Hollo three", s.text)
                assertTrue(s.fontName, s.fontName.startsWith("DejaVuSans"))
                val outcome2 = PdfTextEditor.apply(d2, listOf(PdfTextEditor.Edit(0, 0, "Jump", bold = false, italic = false, size = 16f)))
                assertEquals(1, outcome2.similarFont)
                reload(d2).use { d3 -> assertEquals("Jump", PdfTextEditor.spans(d3, 0).single().text) }
            }
        }
    }

    @Test fun textInsideANestedDrawingIsCutOut() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        val form = PDFormXObject(doc0)
        form.bBox = PDRectangle(0f, 0f, 300f, 100f)
        form.resources = PDResources()
        PDPageContentStream(doc0, form, form.stream.createOutputStream()).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(10f, 50f); cs.showText("In a form"); cs.endText()
        }
        PDPageContentStream(doc0, page).use { cs -> cs.saveGraphicsState(); cs.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(100f, 400f)); cs.drawForm(form); cs.restoreGraphicsState() }
        reload(doc0).use { doc ->
            val span = PdfTextEditor.spans(doc, 0).single()
            assertEquals("In a form", span.text)
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, 0, "Changed", bold = false, italic = false, size = 12f)))
            // W2-A: the drawing is drawn into the page first, so its words are cut out, not covered.
            assertEquals(0, outcome.covered)
            reload(doc).use { d2 ->
                val all = text(d2)
                assertTrue(all, all.contains("Changed"))
                assertFalse(all, all.contains("In a form"))
                assertEquals(span.left, PdfTextEditor.spans(d2, 0).single().left, 0.5f)
            }
        }
    }

    @Test fun italicAndRemoval() {
        sample().use { doc0 ->
            val spans = PdfTextEditor.spans(doc0, 0)
            PdfTextEditor.apply(doc0, listOf(
                PdfTextEditor.Edit(0, spans[1].index, "", bold = true, italic = false, size = 18f),
                PdfTextEditor.Edit(0, spans[0].index, "Slanted", family = PdfTextEditor.Family.SERIF, bold = false, italic = true, size = 12f)
            ))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0)
                assertFalse(after.any { "Total" in it.text })
                val s = after.first { it.text == "Slanted" }
                assertEquals("Times-Italic", s.fontName)
                assertTrue(s.italic)
            }
        }
    }
    @Test fun aCroppedPageKeepsTheNewWordsWhereTheOldOnesWere() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(150f, 400f); cs.showText("Cropped page"); cs.endText() }
        page.cropBox = PDRectangle(100f, 200f, 300f, 400f)
        reload(doc0).use { doc ->
            val before = PdfTextEditor.spans(doc, 0).single()
            assertEquals(50f, before.left, 0.5f)
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, 0, "Cropped text", bold = false, italic = false, size = 12f)))
            reload(doc).use { d2 ->
                val after = PdfTextEditor.spans(d2, 0).single()
                assertEquals("Cropped text", after.text)
                assertEquals(before.left, after.left, 0.5f)
                assertEquals(before.bottom, after.bottom, 0.5f)
            }
        }
    }

    @Test fun aTurnedPageGivesBoxesAsThePageIsShown() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(72f, 700f); cs.showText("Sideways"); cs.endText() }
        page.rotation = 90
        reload(doc0).use { doc ->
            val span = PdfTextEditor.spans(doc, 0).single()
            // Turned a quarter clockwise for display: the page's height runs across, and the line runs down the screen.
            assertEquals(697.5f, span.left, 0.6f)
            assertEquals(709f, span.right, 0.6f)
            assertEquals(72f, span.top, 0.6f)
            assertTrue(span.bottom > 100f)
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, 0, "Turned", bold = false, italic = false, size = 10f)))
            reload(doc).use { d2 -> assertEquals("Turned", PdfTextEditor.spans(d2, 0).single().text) }
        }
    }

    @Test fun textNoFontCanDrawLeavesTheLineAsItWas() {
        sample().use { doc0 ->
            val span = PdfTextEditor.spans(doc0, 0)[0]
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, span.index, "नमस्ते", bold = false, italic = false, size = 12f)))
            assertEquals(1, outcome.skipped)
            assertEquals(0, outcome.applied)
            reload(doc0).use { doc -> assertTrue(text(doc).contains("Hello World")) }
        }
    }

    @Test fun aSuperscriptBesideTheLineIsNotCut() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        PDPageContentStream(doc0, page).use { cs ->
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 500f); cs.showText("Price"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 7f); cs.newLineAtOffset(103f, 503f); cs.showText("1"); cs.endText()
        }
        reload(doc0).use { doc ->
            val spans = PdfTextEditor.spans(doc, 0)
            val price = spans.first { it.text == "Price" }
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, price.index, "Cost", bold = false, italic = false, size = 12f)))
            reload(doc).use { d2 -> val all = PdfTextEditor.spans(d2, 0).map { it.text }; assertTrue(all.toString(), "1" in all && "Cost" in all) }
        }
    }
    @Test fun newTextGoesWhereTappedInTheNearestLinesFont() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            // Below "Hello World", left-aligned with it.
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, PdfTextEditor.NEW, "Added line", bold = false, italic = false, size = 12f, x = hello.left, y = hello.bottom + 6f)))
            assertEquals(1, outcome.sameFont)
            reload(doc0).use { doc ->
                val added = PdfTextEditor.spans(doc, 0).first { it.text == "Added line" }
                assertEquals("Helvetica", added.fontName)
                assertEquals(hello.left, added.left, 0.5f)
                assertEquals(hello.bottom + 6f + 3f, added.bottom, 0.5f)
                assertTrue(PdfTextEditor.spans(doc, 0).any { it.text == "Hello World" })
            }
        }
    }

    @Test fun newTextOnATurnedPageReadsAcrossTheShownPage() {
        val doc0 = PDDocument()
        val page = PDPage(PDRectangle.A4); doc0.addPage(page)
        page.rotation = 90
        reload(doc0).use { doc ->
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, PdfTextEditor.NEW, "Across", bold = true, italic = false, size = 14f, x = 100f, y = 200f)))
            reload(doc).use { d2 ->
                val s = PdfTextEditor.spans(d2, 0).single()
                assertEquals("Across", s.text)
                assertEquals(100f, s.left, 1f)
                assertTrue("runs left to right as shown: ${'$'}s", s.right - s.left > s.bottom - s.top)
                assertEquals(200f, s.bottom - 14f * 0.25f, 1f)
                assertTrue(s.bold)
            }
        }
    }

    @Test fun aChosenColourIsUsed() {
        sample().use { doc0 ->
            val span = PdfTextEditor.spans(doc0, 0)[0]
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, span.index, "Red words", bold = false, italic = false, size = 12f, colour = 0xC62828)))
            reload(doc0).use { doc -> assertEquals(0xC62828, PdfTextEditor.spans(doc, 0).first { it.text == "Red words" }.colour) }
        }
    }
    @Test fun rightAlignedWordsEndWhereTheOldOnesEnded() {
        sample().use { doc0 ->
            val total = PdfTextEditor.spans(doc0, 0)[1]
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, total.index, "Total: 5", bold = true, italic = false, size = 18f, align = PdfTextEditor.Align.RIGHT)))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0).first { it.text == "Total: 5" }
                assertEquals(total.right, after.right, 0.6f)
                assertTrue(after.left > total.left + 5f)
            }
        }
    }

    @Test fun centredWordsKeepTheMiddleOfTheOldOnes() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, hello.index, "Hi", bold = false, italic = false, size = 12f, align = PdfTextEditor.Align.CENTRE)))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0).first { it.text == "Hi" }
                assertEquals((hello.left + hello.right) / 2f, (after.left + after.right) / 2f, 0.6f)
            }
        }
    }

    @Test fun aLongLineWrapsAtThePagesRightEdge() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            val long = "This sentence is much longer than the two words it replaces and has to run onto a second line to stay on the page it is written on"
            // Without wrapping it runs off the page (A4 is 595 points wide).
            sample().use { plain ->
                PdfTextEditor.apply(plain, listOf(PdfTextEditor.Edit(0, hello.index, long, bold = false, italic = false, size = 12f)))
                reload(plain).use { d -> assertTrue(PdfTextEditor.spans(d, 0).maxOf { it.right } > 595f) }
            }
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, hello.index, long, bold = false, italic = false, size = 12f, wrap = true)))
            reload(doc0).use { doc ->
                val lines = PdfTextEditor.spans(doc, 0).filter { it.fontSize == 12f }.sortedBy { it.top }
                assertEquals(2, lines.size)
                assertEquals(long, lines.joinToString(" ") { it.text })
                lines.forEach { assertEquals(hello.left, it.left, 0.6f); assertTrue("right edge ${it.right}", it.right <= 523.5f) }
                assertEquals(12f * 1.2f, lines[1].bottom - lines[0].bottom, 0.3f)
            }
        }
    }

    @Test fun aTypedLineBreakStartsANewLine() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, hello.index, "First line\nSecond", bold = false, italic = false, size = 12f, align = PdfTextEditor.Align.RIGHT)))
            reload(doc0).use { doc ->
                val spans = PdfTextEditor.spans(doc, 0)
                val first = spans.first { it.text == "First line" }
                val second = spans.first { it.text == "Second" }
                assertEquals(14.4f, second.bottom - first.bottom, 0.3f)
                // Both end where "Hello World" ended.
                assertEquals(hello.right, first.right, 0.6f)
                assertEquals(hello.right, second.right, 0.6f)
            }
        }
    }

    @Test fun newTextCanBeCentredOnTheTap() {
        sample().use { doc0 ->
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, PdfTextEditor.NEW, "Centred title", family = PdfTextEditor.Family.SANS, bold = true, italic = false, size = 16f, x = 297f, y = 300f, align = PdfTextEditor.Align.CENTRE)))
            reload(doc0).use { doc ->
                val s = PdfTextEditor.spans(doc, 0).first { it.text == "Centred title" }
                assertEquals(297f, (s.left + s.right) / 2f, 0.6f)
            }
        }
    }

    @Test fun layoutBreaksAtSpacesAndInsideAWordTooLongForALine() {
        val width: (String) -> Float = { it.length * 10f }
        assertEquals(listOf("one two", "three"), PdfTextEditor.layout("one two three", 75f, width))
        assertEquals(listOf("abcdefgh", "ij kl"), PdfTextEditor.layout("abcdefghij kl", 80f, width))
        assertEquals(listOf("a", "", "b c"), PdfTextEditor.layout("a\n\nb c", null, width))
        assertEquals(listOf("no wrapping here at all"), PdfTextEditor.layout("no wrapping here at all", null, width))
    }
    @Test fun aMovedLineSitsWhereItWasMovedTo() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, hello.index, "Hello World", bold = false, italic = false, size = 12f, dx = 30f, dy = -8f)))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0).filter { it.text == "Hello World" }
                assertEquals("the old words are gone, not doubled", 1, after.size)
                assertEquals(hello.left + 30f, after[0].left, 0.5f)
                assertEquals(hello.bottom - 8f, after[0].bottom, 0.5f)
            }
        }
    }

    @Test fun replaceInTakesTheQueryAsPlainText() {
        assertEquals("Total: 200 (200)", PdfTextEditor.replaceIn("Total: 100 (100)", "100", "200", matchCase = true))
        assertEquals("Dear Ms Rao", PdfTextEditor.replaceIn("Dear mr Rao", "MR", "Ms", matchCase = false))
        assertEquals(null, PdfTextEditor.replaceIn("Dear mr Rao", "MR", "Ms", matchCase = true))
        // Signs that mean something in a pattern are just letters here, in the query and in the replacement.
        assertEquals("cost: $5", PdfTextEditor.replaceIn("cost: (a.b)", "(a.b)", "$5", matchCase = true))
        assertEquals(null, PdfTextEditor.replaceIn("anything", "", "x", matchCase = false))
    }

    /** A paragraph of three lines 14 points apart, a line well below it and a footer. */
    private fun paragraph(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            for ((i, line) in listOf("First line of it", "Second line of it", "Third line of it").withIndex()) {
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f - i * 14f); cs.showText(line); cs.endText()
            }
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 560f); cs.showText("A heading further down"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 9f); cs.newLineAtOffset(72f, 40f); cs.showText("Footer"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(400f, 686f); cs.showText("Side note"); cs.endText()
        }
        return reload(doc)
    }

    @Test fun theLinesBelowMoveDownWhenTheNewTextTakesMoreLines() {
        paragraph().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0).associateBy { it.text }
            val first = before.getValue("First line of it")
            val long = "This sentence is much longer than the line it replaces and has to run onto a second line to stay on the page it is written on here"
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, first.index, long, bold = false, italic = false, size = 12f, wrap = true)))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0).associateBy { it.text }
                val extra = 12f * 1.2f
                // The rest of the paragraph (and the note beside it, which the wider text now reaches) moved down by one line.
                for (name in listOf("Second line of it", "Third line of it", "Side note")) {
                    assertEquals(name, before.getValue(name).top + extra, after.getValue(name).top, 0.3f)
                    assertEquals(before.getValue(name).left, after.getValue(name).left, 0.3f)
                    assertEquals("Helvetica", after.getValue(name).fontName)
                }
                // The gap above the heading took the extra line up: it and the footer stayed.
                assertEquals(before.getValue("A heading further down").top, after.getValue("A heading further down").top, 0.1f)
                assertEquals(before.getValue("Footer").top, after.getValue("Footer").top, 0.1f)
                assertEquals(3, outcome.moved.size)
                assertEquals(extra, outcome.moved.getValue(0 to before.getValue("Second line of it").index), 0.01f)
            }
        }
        // Asked not to: nothing below moves.
        paragraph().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0).associateBy { it.text }
            val first = before.getValue("First line of it")
            val outcome = PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, first.index, "One\nTwo", bold = false, italic = false, size = 12f, pushBelow = false)))
            assertTrue(outcome.moved.isEmpty())
            reload(doc0).use { doc -> assertEquals(before.getValue("Third line of it").top, PdfTextEditor.spans(doc, 0).first { it.text == "Third line of it" }.top, 0.1f) }
        }
    }

    @Test fun aPushedLineThatIsAlsoEditedIsDrawnLower() {
        paragraph().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0).associateBy { it.text }
            val first = before.getValue("First line of it")
            val second = before.getValue("Second line of it")
            PdfTextEditor.apply(doc0, listOf(
                PdfTextEditor.Edit(0, first.index, "One\nTwo\nThree", bold = false, italic = false, size = 12f),
                PdfTextEditor.Edit(0, second.index, "Second changed", bold = false, italic = false, size = 12f)
            ))
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0).associateBy { it.text }
                assertEquals(second.top + 28.8f, after.getValue("Second changed").top, 0.3f)
                assertEquals(before.getValue("Third line of it").top + 28.8f, after.getValue("Third line of it").top, 0.3f)
            }
        }
    }

    @Test fun placedSaysWhereTheWordsNowAre() {
        sample().use { doc0 ->
            val added = PdfTextEditor.Edit(0, PdfTextEditor.NEW, "Added words", family = PdfTextEditor.Family.SANS, bold = false, italic = false, size = 12f, x = 100f, y = 300f, id = 7)
            val outcome = PdfTextEditor.apply(doc0, listOf(added))
            val placed = outcome.placed.single()
            assertEquals(added, placed.edit)
            reload(doc0).use { doc ->
                val s = PdfTextEditor.spans(doc, 0).first { it.text == "Added words" }
                assertEquals(s.left, placed.left, 0.6f)
                assertEquals(s.right, placed.right, 0.6f)
                assertEquals(s.top, placed.top, 0.6f)
                assertEquals(s.bottom, placed.bottom, 0.6f)
            }
        }
    }

    private fun fills(doc: PDDocument): Int {
        val parser = com.tom_roush.pdfbox.pdfparser.PDFStreamParser(doc.getPage(0)); parser.parse()
        return parser.tokens.count { it is com.tom_roush.pdfbox.contentstream.operator.Operator && (it.name == "f" || it.name == "f*") }
    }

    @Test fun underlineStrikeAndHighlightAreDrawnWithTheWords() {
        sample().use { doc ->
            val hello = PdfTextEditor.spans(doc, 0)[0]
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, hello.index, "Hello World", bold = false, italic = false, size = 12f, underline = true, strike = true, highlight = 0xFFF176)))
            assertEquals(3, fills(doc))
            assertTrue(text(doc).contains("Hello World"))
        }
    }

    @Test fun justifiedLinesReachBothEdgesButTheLastOne() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            val long = "This sentence is much longer than the two words it replaces and has to run onto a second line to stay on the page it is written on"
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, hello.index, long, bold = false, italic = false, size = 12f, wrap = true, align = PdfTextEditor.Align.JUSTIFY)))
            reload(doc0).use { doc ->
                val lines = PdfTextEditor.spans(doc, 0).filter { it.fontSize == 12f }.groupBy { Math.round(it.top) }.toSortedMap().values.toList()
                assertEquals(2, lines.size)
                assertEquals(523.3f, lines[0].maxOf { it.right }, 0.8f)
                assertTrue(lines[1].maxOf { it.right } < 500f)
                assertEquals(long, lines.joinToString(" ") { row -> row.sortedBy { it.left }.joinToString(" ") { it.text } })
            }
        }
    }

    @Test fun aNumberedListNumbersItsParagraphsAndIndentsThem() {
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            PdfTextEditor.apply(doc0, listOf(PdfTextEditor.Edit(0, hello.index, "Apples\nPears", bold = false, italic = false, size = 12f, list = PdfTextEditor.ListStyle.NUMBER)))
            reload(doc0).use { doc ->
                val spans = PdfTextEditor.spans(doc, 0)
                val all = text(doc)
                assertTrue(all, all.contains("1.") && all.contains("2."))
                val pears = spans.first { it.text.endsWith("Pears") }
                assertTrue(pears.right > hello.left + 18f)
            }
        }
        sample().use { doc ->
            val hello = PdfTextEditor.spans(doc, 0)[0]
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, hello.index, "Apples\nPears", bold = false, italic = false, size = 12f, list = PdfTextEditor.ListStyle.BULLET)))
            assertEquals(2, fills(doc))
            PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, PdfTextEditor.NEW, "To do", bold = false, italic = false, size = 12f, x = 80f, y = 400f, list = PdfTextEditor.ListStyle.CHECK)))
            assertEquals(3, fills(doc))
        }
    }

    @Test fun letterSpacingAndIndentsChangeWhereTheWordsSit() {
        fun placed(edit: (PdfTextEditor.Span) -> PdfTextEditor.Edit): PdfTextEditor.Placed = sample().use { doc ->
            PdfTextEditor.apply(doc, listOf(edit(PdfTextEditor.spans(doc, 0)[0]))).placed.single()
        }
        val plain = placed { PdfTextEditor.Edit(0, it.index, "Hello World", bold = false, italic = false, size = 12f) }
        val spaced = placed { PdfTextEditor.Edit(0, it.index, "Hello World", bold = false, italic = false, size = 12f, letterSpacing = 2f) }
        val indented = placed { PdfTextEditor.Edit(0, it.index, "Hello World", bold = false, italic = false, size = 12f, indentLeft = 20f, spaceBefore = 10f) }
        val raised = placed { PdfTextEditor.Edit(0, it.index, "Hello World", bold = false, italic = false, size = 12f, script = PdfTextEditor.Script.SUPER) }
        assertEquals(plain.right - plain.left + 22f, spaced.right - spaced.left, 0.1f)
        assertEquals(plain.left + 20f, indented.left, 0.1f)
        assertEquals(plain.top + 10f, indented.top, 0.1f)
        assertTrue(raised.right - raised.left < (plain.right - plain.left) * 0.7f)
    }

    @Test fun aShaperDrawsJoinedScriptsAsOutlines() {
        val shaper = object : PdfTextEditor.Shaper {
            override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
            override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
                text.indices.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
        }
        assertTrue(PdfTextEditor.needsShaping("नमस्ते"))
        assertFalse(PdfTextEditor.needsShaping("Namaste 123"))
        sample().use { doc ->
            val hello = PdfTextEditor.spans(doc, 0)[0]
            val hindi = "नमस्ते"
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, hello.index, hindi, bold = false, italic = false, size = 12f)), shaper = shaper)
            assertEquals(1, outcome.shaped)
            assertEquals(0, outcome.skipped)
            assertEquals(1, fills(doc))
            assertFalse(text(doc).contains("Hello World"))
            val placed = outcome.placed.single()
            assertEquals(hello.left, placed.left, 0.1f)
            assertEquals(hello.left + hindi.length * 0.6f * 12f, placed.right, 0.1f)
            // Latin text is still written as text, in the PDF's font.
            val total = PdfTextEditor.spans(doc, 0).first { it.text == "Total: 100" }
            assertEquals(0, PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, total.index, "Total: 200", bold = true, italic = false, size = 18f)), shaper = shaper).shaped)
        }
    }

    @Test fun aCarriedFontIsEmbeddedWhenAskedFor() {
        val fonts = CarriedFonts(org.robolectric.RuntimeEnvironment.getApplication())
        sample().use { doc0 ->
            val hello = PdfTextEditor.spans(doc0, 0)[0]
            // The rupee sign is in the carried fonts; no standard PDF font has it.
            val outcome = PdfTextEditor.apply(
                doc0, listOf(PdfTextEditor.Edit(0, hello.index, "Hello \u20B9500", family = PdfTextEditor.Family.ROBOTO, bold = true, italic = false, size = 12f)), fonts = fonts
            )
            assertEquals(1, outcome.sameFont)
            assertEquals(0, outcome.similarFont)
            assertEquals(0, outcome.skipped)
            reload(doc0).use { doc ->
                val span = PdfTextEditor.spans(doc, 0).first { it.text == "Hello \u20B9500" }
                assertTrue(span.fontName, span.fontName.contains("Roboto"))
                assertTrue(span.bold)
                assertEquals(hello.left, span.left, 0.6f)
            }
        }
        // Every family has a file for every weight and slant, and each loads.
        val withoutRupee = setOf(PdfTextEditor.Family.CALADEA, PdfTextEditor.Family.OPEN_SANS)
        for (family in PdfTextEditor.Family.values().filter { it.carried }) for (bold in listOf(false, true)) for (italic in listOf(false, true)) {
            val sample = if (family in withoutRupee) "Quick brown fox, 0123456789 \u00A3\u20AC" else "Quick brown fox, 0123456789 \u00A3\u20AC\u20B9"
            PDDocument().use { doc ->
                val font = fonts.load(doc, family, bold, italic)
                assertTrue("$family bold=$bold italic=$italic", font != null && PdfTextEditor.canShow(font, sample))
            }
        }
        // Without the files (or for letters they lack) the edit still goes in, in a standard font.
        sample().use { doc ->
            val hello = PdfTextEditor.spans(doc, 0)[0]
            val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, hello.index, "Plain words", family = PdfTextEditor.Family.GELASIO, bold = false, italic = false, size = 12f)))
            assertEquals(1, outcome.applied)
            assertEquals("Times-Roman", PdfTextEditor.spans(doc, 0).first { it.text == "Plain words" }.fontName)
        }
    }

    /**
     * A scanned page made searchable: a photo with the OCR words drawn invisibly (rendering mode 3) over it. Editing
     * that text used to cut nothing seen and draw the new words over the photo of the old ones; now those lines are
     * marked hidden and an edit of them is skipped, while visible text on the same page still edits.
     */
    @Test fun hiddenOcrTextOverAPhotoIsMarkedAndNotEdited() {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val photo = android.graphics.Bitmap.createBitmap(40, 40, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFDDDDDD.toInt()) }
        val image = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, photo)
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER)
            cs.newLineAtOffset(72f, 700f); cs.showText("Invoice 2024"); cs.endText()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.FILL)
            cs.newLineAtOffset(72f, 600f); cs.showText("Stamped note"); cs.endText()
        }
        reload(doc).use { saved ->
            val spans = PdfTextEditor.spans(saved, 0)
            val hidden = spans.first { it.text == "Invoice 2024" }
            val shown = spans.first { it.text == "Stamped note" }
            assertTrue(hidden.invisible)
            assertFalse(shown.invisible)
            val edit = PdfTextEditor.unchanged(hidden).copy(text = "Invoice 2025")
            val outcome = PdfTextEditor.apply(saved, listOf(edit, PdfTextEditor.unchanged(shown).copy(text = "New note")))
            assertEquals(1, outcome.skipped)
            assertEquals(1, outcome.applied)
            val after = text(saved)
            assertTrue(after.contains("Invoice 2024"))
            assertFalse(after.contains("Invoice 2025"))
            assertTrue(after.contains("New note"))
            // Replace all leaves hidden lines alone too.
            assertEquals(0, PdfTextEditor.replaceAll(emptyList(), listOf(hidden), "2024", "2025", matchCase = true).second)
            // ... and an editor can say how many it left (M1).
            assertEquals(1, PdfTextEditor.unchangeable(listOf(hidden, shown)))
        }
    }

    // ---- a paragraph edited as one block (PLAN-edit-2) ----------------------------------------------------------------

    private val oldLines = listOf("Old words in a quiet line", "more old text sits down here", "and yet one more short row", "the last line ends it")

    /** A heading, a four-line paragraph with a second column beside it, then a second paragraph and a footer. */
    private fun blocks(): PDDocument {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            fun line(font: PDType1Font, size: Float, x: Float, y: Float, text: String) {
                cs.beginText(); cs.setFont(font, size); cs.newLineAtOffset(x, y); cs.showText(text); cs.endText()
            }
            line(PDType1Font.HELVETICA_BOLD, 16f, 72f, 740f, "A Heading")
            oldLines.forEachIndexed { i, text -> line(PDType1Font.HELVETICA, 11f, 72f, 720f - i * 14f, text) }
            listOf("Column two first", "column two second").forEachIndexed { i, text -> line(PDType1Font.HELVETICA, 11f, 330f, 720f - i * 14f, text) }
            listOf("Next paragraph starts", "and goes on here").forEachIndexed { i, text -> line(PDType1Font.HELVETICA, 11f, 72f, 650f - i * 14f, text) }
            line(PDType1Font.HELVETICA, 9f, 72f, 40f, "Footer")
        }
        return reload(doc)
    }

    @Test fun aParagraphIsItsLinesInOneColumnWithoutTheHeadingOrTheNextParagraph() {
        blocks().use { doc ->
            val spans = PdfTextEditor.spans(doc, 0)
            val byText = spans.associateBy { it.text }
            val para = PdfTextEditor.paragraphOf(spans, byText.getValue("more old text sits down here").index)
            assertEquals(oldLines, para.map { i -> spans.first { it.index == i }.text })
            // The column beside it is a paragraph of its own; the heading and the next paragraph stand apart.
            assertEquals(listOf("Column two first", "column two second"), PdfTextEditor.paragraphOf(spans, byText.getValue("Column two first").index).map { i -> spans.first { it.index == i }.text })
            assertEquals(listOf(byText.getValue("A Heading").index), PdfTextEditor.paragraphOf(spans, byText.getValue("A Heading").index))
            assertEquals(2, PdfTextEditor.paragraphOf(spans, byText.getValue("and goes on here").index).size)
            val edit = PdfTextEditor.paragraph(spans, byText.getValue("the last line ends it").index)!!
            assertEquals(oldLines.joinToString(" "), edit.text)
            assertEquals(byText.getValue(oldLines[0]).index, edit.index)
            assertEquals(3, edit.joined.size)
            assertEquals(14f / 11f, edit.lineSpacing, 0.02f)
        }
    }

    /** Words drawn one by one where they are asked for, 11 pt, and the paragraph each line of [asked] is taken to be in. */
    private fun paragraphsOf(vararg words: Triple<Float, Float, String>, asked: List<String>): List<List<String>> {
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            for ((x, y, word) in words) {
                // A bullet comes from another font, as Word draws it.
                cs.beginText(); cs.setFont(if (word == "\u2022") PDType1Font.TIMES_ROMAN else PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(x, y); cs.showText(word); cs.endText()
            }
        }
        return reload(doc).use { d ->
            val spans = PdfTextEditor.spans(d, 0)
            asked.map { a -> PdfTextEditor.paragraphOf(spans, spans.first { it.text == a }.index).map { i -> spans.first { it.index == i }.text } }
        }
    }

    @Test fun listItemsAreNotOneParagraph() {
        val numbered = listOf("1. Apples", "2. Pears and plums", "3. Figs")
        assertEquals(
            numbered.map { listOf(it) },
            paragraphsOf(*numbered.mapIndexed { i, t -> Triple(72f, 700f - i * 14f, t) }.toTypedArray(), asked = numbered)
        )
        // Items as wide as each other, so only the bullet drawn apart from the words tells them apart.
        val bulleted = listOf("Pears and plums", "Plums and pears", "Pears and grapes")
        assertEquals(
            bulleted.map { listOf(it) },
            paragraphsOf(*bulleted.flatMapIndexed { i, t -> listOf(Triple(72f, 700f - i * 14f, "\u2022"), Triple(90f, 700f - i * 14f, t)) }.toTypedArray(), asked = bulleted)
        )
    }

    @Test fun anAddressLineBrokenEarlyStandsAlone() {
        val address = listOf("Mr Rao", "12 Long Garden Street East", "Kochi")
        assertEquals(
            listOf(listOf("Mr Rao")),
            paragraphsOf(*address.mapIndexed { i, t -> Triple(72f, 700f - i * 14f, t) }.toTypedArray(), asked = address.take(1))
        )
    }

    @Test fun oneWordTableCellsAreNotOneParagraph() {
        val rows = listOf(listOf("Rent", "January", "900"), listOf("Food", "January", "250"), listOf("Travel", "March", "75"))
        val cells = rows.flatMapIndexed { i, row -> row.mapIndexed { c, t -> Triple(72f + c * 120f, 700f - i * 14f, t) } }
        val asked = rows.map { it[0] } + "900"
        assertEquals(asked.map { listOf(it) }, paragraphsOf(*cells.toTypedArray(), asked = asked))
    }

    @Test fun aWrappedParagraphWithATextBesideItStaysWhole() {
        val lines = listOf("The rent is due on the first day of", "every month and is paid by bank", "transfer to the account shown in", "the letter.")
        val drawn = lines.mapIndexed { i, t -> Triple(72f, 700f - i * 14f, t) } + Triple(330f, 700f, "Beside") + Triple(330f, 686f, "it")
        assertEquals(lines.map { lines }, paragraphsOf(*drawn.toTypedArray(), asked = lines))
    }

    @Test fun aWordSplitAtALineEndOpensWhole() {
        val lines = listOf("This is a long exam-", "ple of a broken word")
        val doc = PDDocument()
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            lines.forEachIndexed { i, t ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 11f); cs.newLineAtOffset(72f, 700f - i * 14f); cs.showText(t); cs.endText()
            }
        }
        reload(doc).use { d ->
            val spans = PdfTextEditor.spans(d, 0)
            val edit = PdfTextEditor.paragraph(spans, spans.first { it.text == lines[1] }.index)!!
            assertEquals("This is a long example of a broken word", edit.text)
            assertEquals(1, edit.joined.size)
        }
    }

    @Test fun joinWordsDropsOnlyAHyphenThatSplitsAWord() {
        assertEquals("a long example of it", PdfTextEditor.joinWords(listOf(" a long exam- ", "ple of it")))
        assertEquals("a long example of it", PdfTextEditor.joinWords(listOf("a long exam\u00AD", "ple of it")))
        assertEquals("one example split twice", PdfTextEditor.joinWords(listOf("one ex-", "am-", "ple split", "", "twice")))
        assertEquals("pages 10-12 of it", PdfTextEditor.joinWords(listOf("pages 10-", "12 of it")))
        assertEquals("Smith-Jones", PdfTextEditor.joinWords(listOf("Smith-", "Jones")))
        assertEquals("a well-known name", PdfTextEditor.joinWords(listOf("a well-", "known name")))
        assertEquals("a dash - then more", PdfTextEditor.joinWords(listOf("a dash -", "then more")))
        assertEquals("- then", PdfTextEditor.joinWords(listOf("-", "then")))
        // The line that held the rest of the word was taken out: what follows it is another word.
        assertEquals("a long exam- and more", PdfTextEditor.joinWords(listOf("a long exam-", "", "and more")))
        assertEquals("", PdfTextEditor.joinWords(listOf("", " ")))
    }

    @Test fun aParagraphKeepsTheChangesAlreadyMadeToItsLines() {
        blocks().use { doc ->
            val spans = PdfTextEditor.spans(doc, 0)
            val byText = spans.associateBy { it.text }
            val first = byText.getValue(oldLines[0])
            val second = byText.getValue(oldLines[1])
            val earlier = listOf(
                PdfTextEditor.unchanged(first).copy(bold = true, dx = 3f),
                PdfTextEditor.unchanged(second).copy(text = "fixed second line")
            )
            val edit = PdfTextEditor.paragraph(spans, first.index, earlier)!!
            assertEquals((listOf(oldLines[0], "fixed second line") + oldLines.drop(2)).joinToString(" "), edit.text)
            assertTrue(edit.bold)
            assertEquals(3f, edit.dx, 0f)
            assertTrue(edit.wrap)
            assertEquals(3, edit.joined.size)
        }
    }

    @Test fun anEditedParagraphReWrapsInItsColumnAndPushesTheNextOneDown() {
        blocks().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0)
            val byText = before.associateBy { it.text }
            val edit = PdfTextEditor.paragraph(before, byText.getValue(oldLines[0]).index)!!
            val columnRight = oldLines.maxOf { byText.getValue(it).right }
            val added = (1..20).joinToString(" ") { "word$it" }
            val text = "New start of this paragraph " + added
            PdfTextEditor.apply(doc0, listOf(edit.copy(text = text)))
            reload(doc0).use { doc ->
                val all = PDFTextStripper().getText(doc)
                for (old in listOf("Old", "quiet", "sits", "yet", "ends")) assertFalse(old, all.contains(old))
                val after = PdfTextEditor.spans(doc, 0)
                val next = after.first { it.text == "Next paragraph starts" }
                val mine = after.filter { it.left < 300f && it.top > byText.getValue("A Heading").bottom && it.top < next.top - 1f }.sortedBy { it.top }
                assertTrue("more lines than before: ${mine.size}", mine.size > oldLines.size)
                assertEquals(text, mine.joinToString(" ") { it.text })
                // Nothing past the paragraph's own right edge, so the column beside it is untouched.
                for (line in mine) assertTrue("${line.text} ends at ${line.right}", line.right <= columnRight + 0.5f)
                for (name in listOf("Column two first", "column two second", "A Heading", "Footer")) assertEquals(name, byText.getValue(name).top, after.first { it.text == name }.top, 0.1f)
                // The next paragraph moved down, and both its lines by the same amount, never up.
                val moved = next.top - byText.getValue("Next paragraph starts").top
                assertTrue("moved $moved", moved > 1f)
                assertEquals(moved, after.first { it.text == "and goes on here" }.top - byText.getValue("and goes on here").top, 0.3f)
                // Its last line sits clear of the next paragraph.
                assertTrue(mine.last().bottom <= next.top)
            }
        }
    }

    @Test fun anUnchangedOrShorterParagraphNeverPullsTextUpAndDeletingRemovesEveryLine() {
        blocks().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0)
            val byText = before.associateBy { it.text }
            val edit = PdfTextEditor.paragraph(before, byText.getValue(oldLines[1]).index)!!
            val outcome = PdfTextEditor.apply(doc0, listOf(edit.copy(text = "Short now")))
            assertTrue(outcome.moved.isEmpty())
            reload(doc0).use { doc ->
                val after = PdfTextEditor.spans(doc, 0)
                assertEquals(byText.getValue("Next paragraph starts").top, after.first { it.text == "Next paragraph starts" }.top, 0.1f)
                assertEquals(byText.getValue(oldLines[0]).top, after.first { it.text == "Short now" }.top, 0.3f)
                for (old in oldLines) assertTrue(after.none { it.text == old })
            }
        }
        blocks().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0)
            val edit = PdfTextEditor.paragraph(before, before.first { it.text == oldLines[2] }.index)!!
            // A separate edit of a line inside the paragraph is part of the block's and is not drawn twice.
            PdfTextEditor.apply(doc0, listOf(edit.copy(text = ""), PdfTextEditor.unchanged(before.first { it.text == oldLines[3] }).copy(text = "Stray")))
            reload(doc0).use { doc ->
                val words = PDFTextStripper().getText(doc)
                for (old in listOf("Old", "quiet", "sits", "yet", "ends", "Stray")) assertFalse(old, words.contains(old))
                assertTrue(words.contains("Column two first") && words.contains("Next paragraph starts"))
            }
        }
    }

    @Test fun undoingTheParagraphEditLeavesThePageAsItWas() {
        blocks().use { doc0 ->
            val before = PdfTextEditor.spans(doc0, 0)
            val edit = PdfTextEditor.paragraph(before, before.first { it.text == oldLines[0] }.index)!!
            val original = PdfTextEditor.unchanged(before.first { it.text == oldLines[0] })
            val edits = PdfTextEditor.withEdit(emptyList(), edit.copy(text = "Changed"), original)
            // Undo goes back to the changes before the step: none. The page then reads as it did.
            val undone = PdfTextEditor.withEdit(edits, original, original)
            assertTrue(undone.isEmpty())
            PdfTextEditor.apply(doc0, undone)
            reload(doc0).use { doc -> assertEquals(before, PdfTextEditor.spans(doc, 0)) }
        }
    }
}
