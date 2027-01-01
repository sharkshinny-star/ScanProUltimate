package com.example.scanpro.imaging.doc

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pages written as real programs write them, one word changed in Edit PDF and the page saved (F896 to F985): what was not touched stays as
 * it was. The pages are small ones made here, each after something found in real documents.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocRealPageTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() { PDFBoxResourceLoader.init(context); dir = File(context.cacheDir, "realpage").apply { deleteRecursively(); mkdirs() } }

    /** An A4 page drawn by [content]; /F1 is Helvetica, /F2 Helvetica Bold. */
    private fun page(content: String): File = File(dir, "p${System.nanoTime()}.pdf").also { f ->
        PDDocument().use { doc ->
            val p = PDPage(PDRectangle.A4); doc.addPage(p)
            p.resources = PDResources().apply { put(COSName.getPDFName("F1"), PDType1Font.HELVETICA); put(COSName.getPDFName("F2"), PDType1Font.HELVETICA_BOLD) }
            p.setContents(PDStream(doc).apply { createOutputStream(COSName.FLATE_DECODE).use { it.write(content.toByteArray(Charsets.ISO_8859_1)) } })
            doc.save(f)
        }
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }

    /** [file] with [from] in its first block that has it made [to], saved. */
    private fun changed(file: File, from: String, to: String): File {
        val model = model(file)
        val block = model.pages[0].editBlocks.first { from in it.text }
        val now = block.edited(block.paragraphs.map { p -> p.copy(runs = p.runs.map { it.copy(text = it.text.replace(from, to)) }) })
        assertNotEquals("the words are in one run", block.text, now.text)
        return File(dir, "saved${System.nanoTime()}.pdf").also { DocSaver.saveTo(file, model.withBlock(0, now), it, DocSaver.Options(), model) }
    }

    private fun spans(file: File) = PDDocument.load(file).use { PdfTextEditor.spans(it, 0) }
    private fun text(file: File) = PDDocument.load(file).use { PDFTextStripper().getText(it) }.trim()
    private fun content(file: File) = PDDocument.load(file).use { d -> d.getPage(0).contents.use { it.readBytes() }.toString(Charsets.ISO_8859_1) }

    private fun line(x: Int, y: Int, words: String, before: String = "") = "BT $before /F1 11 Tf 1 0 0 1 $x $y Tm ($words) Tj ET\n"

    @Test fun linesThatWereNotChangedStayWhereTheyAre() {
        val file = page((0 until 5).joinToString("") { line(60, 700 - it * 14, "Line number $it of the letter says the rent is paid in time") })
        val before = spans(file); val after = spans(changed(file, "number 2 of", "number 7 of"))
        for (k in listOf(0, 1, 3, 4)) {
            val a = before.single { "number $k" in it.text }; val b = after.single { "number $k" in it.text }
            assertEquals("line $k", listOf(a.text, a.left, a.bottom, a.fontSize), listOf(b.text, b.left, b.bottom, b.fontSize))
        }
        assertTrue(text(changed(file, "number 2 of", "number 7 of")).lines().size == 5)
    }

    @Test fun twoColoursInOneLineAreKept() {
        val file = page("BT /F1 11 Tf 1 0 0 1 60 700 Tm 1 0 0 rg (Overdue: ) Tj 0 0 0 rg (please pay before Monday) Tj ET\n")
        val after = spans(changed(file, "Monday", "Friday"))
        assertEquals(0xFF0000, after.first { "Overdue" in it.text }.colour)
        assertEquals(0x000000, after.first { "Friday" in it.text }.colour)
        assertEquals("Overdue: please pay before Friday", text(changed(file, "Monday", "Friday")))
    }

    @Test fun printInkStaysPrintInk() {
        val file = page(line(60, 700, "Opening hours from nine to five", "0.9 0.1 0 0.2 k"))
        val saved = content(changed(file, "nine", "ten"))
        assertTrue("the ink of the page: $saved", Regex("""0?\.9\d* 0?\.1\d* 0(\.0)? 0?\.2\d* k""").containsMatchIn(saved))
    }

    @Test fun aRaisedLetterStaysRaised() {
        val file = page("BT /F1 12 Tf 1 0 0 1 60 700 Tm (Due on the 15) Tj /F1 7 Tf 5 Ts (th) Tj 0 Ts /F1 12 Tf ( of March at noon) Tj ET\n")
        val saved = changed(file, "noon", "night")
        assertEquals("Due on the 15th of March at night", text(saved).replace("\n", ""))
        val th = spans(saved).first { it.text.trim() == "th" }; val word = spans(saved).first { "Due" in it.text }
        assertEquals("as small", 7f, th.fontSize, 0.1f)
        assertTrue("and as high: ${th.bottom} over ${word.bottom}", word.bottom - th.bottom > 3f)
    }

    @Test fun cellsWithARuleBetweenThemStayApart() {
        val rule = "0.5 w 60 668 m 400 668 l S 60 690 m 400 690 l S 60 712 m 400 712 l S 60 668 m 60 712 l S 200 668 m 200 712 l S 400 668 m 400 712 l S\n"
        // One run of text for both cells of a row, with spaces from one to the other, as some programs write a table.
        val file = page(rule + line(66, 697, "Name of tenant                            Ravi") + line(66, 675, "Name of guest                             Anita"))
        val amount = model(file).pages[0].editBlocks.map { it.text.trim() }
        assertTrue("$amount", "Name of tenant" in amount)
        val before = spans(file).first { "Ravi" in it.text }
        val after = spans(changed(file, "tenant", "the tenant"))
        assertTrue(after.any { "Name of the tenant" in it.text } && after.any { "Ravi" in it.text })
        assertEquals("the other cell stands where it did", before.right, after.first { "Ravi" in it.text }.right, 0.6f)
    }

    @Test fun aShadowIsNotLeftBehindWithTheOldWord() {
        val file = page("0.7 g\n" + line(61, 699, "Grand opening") + "0 g\n" + line(60, 700, "Grand opening"))
        assertTrue("no trace of the old word", "opening" !in text(changed(file, "opening", "closing")))
    }

    @Test fun sidewaysWordsAreLeftAloneWhenTheLineBesideThemChanges() {
        val file = page("BT /F1 11 Tf 0 1 -1 0 40 400 Tm (Registered office) Tj ET\n" + line(60, 700, "Dear tenant"))
        val side = model(file).pages[0].editBlocks.single { it.kind == BlockKind.TURNED }
        assertEquals("Registered office", side.text)
        val a = spans(file).single { "Registered" in it.text }; val b = spans(changed(file, "tenant", "landlord")).single { "Registered" in it.text }
        assertEquals(listOf(a.left, a.top, a.turn), listOf(b.left, b.top, b.turn))
    }

    /** F989: a form's line under rows of narrow columns, beside a column without rules of its own. */
    @Test fun aLineAcrossAFormStaysWholeWhenOneWordOfItChanges() {
        val across = (0..4).joinToString("") { "${if (it in 1..3) 140 else 60} ${720 - it * 20} m 500 ${720 - it * 20} l S\n" }
        val upright = listOf(140, 200, 260, 320, 380, 440).joinToString("") { "$it 720 m $it 660 l S\n" } + "60 720 m 60 640 l S 500 720 m 500 640 l S\n"
        val cells = listOf(145, 205, 265, 325, 385, 445).joinToString("") { line(it, 706, "Yes") + line(it, 686, "No") }
        val whole = "Check if you lived apart from your spouse for the last months of the year or so"
        val file = page("0.5 w\n$across$upright$cells" + line(64, 706, "Dependants") + line(146, 646, whole).replace("/F1 11", "/F1 8"))
        assertEquals(1, model(file).pages[0].editBlocks.count { "spouse" in it.text || "lived" in it.text })
        val saved = text(changed(file, "apart from", "away from"))
        assertTrue(saved, whole.replace("apart from", "away from") in saved)
    }

    /** F989: words that already hang over their row's lower edge are no reason to move the rows below. */
    @Test fun rowsStayWhenTheWordsHungOverTheirRowBefore() {
        val rows = (0..3).joinToString("") { "60 ${720 - it * 12} m 400 ${720 - it * 12} l S\n" } + "60 720 m 60 684 l S 200 720 m 200 684 l S 400 720 m 400 684 l S\n"
        val file = page("0.5 w\n$rows" + line(64, 706, "If more") + line(204, 711, "First") + line(204, 699, "Second") + line(204, 687, "Third"))
        val before = spans(file).single { "Third" in it.text }; val after = spans(changed(file, "more", "less")).single { "Third" in it.text }
        assertEquals(before.top, after.top, 0.01f)
    }

    /** F989: a narrow column in the middle, between two pictures, under lines as wide as the page's text. */
    @Test fun wordsBesideAPictureKeepTheirColumn() {
        val wide = (0..4).joinToString("") { line(60, 740 - it * 14, "These words run from one side of the page to the other side of it and back, line $it of five.") }
        val narrow = listOf("Here the words", "stand between two", "pictures, and all", "lines are as long", "as the others are").mapIndexed { i, w ->
            val width = com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA.getStringWidth(w) * 0.011f
            "${(130 - width) / (w.count { it == ' ' })} Tw " + line(215, 670 - i * 14, w) + "0 Tw "
        }.joinToString("")
        val file = page(wide + narrow)
        val now = spans(changed(file, "pictures", "drawings")).filter { it.top > 160f }
        assertTrue("left ${now.minOf { it.left }}, right ${now.maxOf { it.right }}", now.minOf { it.left } > 213f && now.maxOf { it.right } < 348f)
    }

    /** F990: a journal's two columns with little more than one em between them. */
    @Test fun columnsSetCloseToEachOtherAreReadApart() {
        val left = (0..9).joinToString("") { line(60, 700 - it * 14, "Left line $it runs over the whole width of it") }
        val edge = spans(page(left)).maxOf { it.right }.toInt() + 1
        val file = page(left + (0..9).joinToString("") { line(edge + 12, 700 - it * 14, "Right line $it runs over the whole width") })
        val blocks = model(file).pages[0].editBlocks
        assertTrue(blocks.joinToString { it.text }, blocks.none { "Left" in it.text && "Right" in it.text })
        // As drawn, not by [spans]: that reads two words this close as one line.
        fun right(pdf: File) = Regex("BT[^B]*\\(Right line[^)]*\\) Tj").findAll(content(pdf)).map { it.value.replace(Regex("\\s+"), " ") }.toList()
        assertEquals(10, right(file).size)
        assertEquals("the other column is drawn as it was", right(file), right(changed(file, "line 4 runs", "line 4 turns")))
    }

    /** F960: the hidden layer's small print under a large stamp word is not that word. */
    @Test fun hiddenWordsUnderLargePrintStay() {
        val hidden = (0 until 8).joinToString("") { "BT 3 Tr /F1 11 Tf 1 0 0 1 60 ${560 - it * 16} Tm (${it + 1}. The tenant and the landlord agree clause $it) Tj 0 Tr ET\n" }
        val file = page(hidden + "BT /F2 80 Tf 1 0 0 1 150 480 Tm (DRAFT) Tj ET\n")
        val saved = text(changed(file, "DRAFT", "FINAL"))
        for (k in 0 until 8) assertTrue("clause $k: $saved", "agree clause $k" in saved)
        assertTrue("FINAL" in saved && "DRAFT" !in saved)
    }

    @Test fun aWordBetweenTwoDotsIsNoListItem() {
        assertNull(DocExtractor.listMarker("• CAUTION •"))
        assertEquals("•", DocExtractor.listMarker("• Bring your own cup")?.second?.trim())
    }
}
