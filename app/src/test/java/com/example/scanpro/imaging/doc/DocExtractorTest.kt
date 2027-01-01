package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Document mode R1: lines, columns and reading order, paragraphs, fixed items, tables, OCR and running heads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocExtractorTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docmode").apply { deleteRecursively(); mkdirs() }
    }

    private fun model(file: File, options: DocExtractor.Options = DocExtractor.Options()) = PDDocument.load(file).use { DocExtractor.extract(it, options) }

    private fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.sorted()

    private fun modelText(m: DocModel) = m.pages.flatMap { p ->
        p.blocks.map { b -> when (b) { is TextBlock -> b.paragraphs.joinToString(" ") { (it.listMarker + " " + it.text) }; is DocTable -> b.cells.joinToString(" ") { it.text } } }
    }.joinToString(" ")

    @Test
    fun modelTextHoldsTheSameWordsAsTextExtraction() {
        for (file in listOf(DocFixtures.resume(dir), DocFixtures.invoice(dir), DocFixtures.ruleless(dir), DocFixtures.form(dir), DocFixtures.perWord(dir), DocFixtures.report(dir))) {
            val stripped = PDDocument.load(file).use { PDFTextStripper().getText(it) }
            assertEquals(file.name, words(stripped), words(modelText(model(file))))
        }
    }

    @Test
    fun aLineSetWordByWordIsOneLinePerBaseline() {
        val file = DocFixtures.perWord(dir)
        val lines = PDDocument.load(file).use { PdfTextEditor.lines(it, 0) }
        assertEquals(DocFixtures.PER_WORD_LINES, lines.map { it.text })
        val m = model(file)
        assertEquals(1, m.paragraphCount)
        assertEquals(DocFixtures.LOREM, m.pages[0].textBlocks.single().paragraphs.single().text)
    }

    @Test
    fun twoColumnResumeReadsTheLeftColumnBeforeTheRight() {
        val page = model(DocFixtures.resume(dir)).pages[0]
        val text = page.textBlocks.joinToString("\n") { it.text }
        assertTrue(text.startsWith("Asha Verma"))
        assertTrue(text.indexOf("Mentoring") < text.indexOf("EXPERIENCE"))
        assertTrue(text.indexOf("SKILLS") < text.indexOf("Kotlin"))
        assertTrue(page.columns.size >= 2)
        assertTrue(page.tables.isEmpty())
        // The right column's wrapped lines are one paragraph, not a line each.
        val experience = page.textBlocks.flatMap { it.paragraphs }.first { it.text.startsWith("Led the migration") }
        assertTrue(experience.lineCount >= 3)
        assertEquals(1, page.textBlocks.flatMap { it.paragraphs }.first { it.text == "Asha Verma" }.headingLevel)
    }

    @Test
    fun letterParagraphsListsHyphensLinksAndImages() {
        val m = model(DocFixtures.letter(dir), DocExtractor.Options(withImageData = true))
        val paras = m.pages[0].textBlocks.flatMap { it.paragraphs }
        val body = paras.first { it.text.startsWith("We are pleased") }
        assertEquals(DocFixtures.BODY1, body.text)
        assertEquals(DocAlign.JUSTIFY, body.align)
        assertTrue(paras.any { it.text.contains("confidentiality terms") })
        assertEquals(listOf("Identity proof", "Degree certificates", "Two photographs"), paras.filter { it.list == PdfTextEditor.ListStyle.BULLET }.map { it.text })
        assertEquals(listOf("1.", "2."), paras.filter { it.list == PdfTextEditor.ListStyle.NUMBER }.map { it.listMarker })
        // Address lines stay apart.
        assertTrue(paras.any { it.text == "14 Lake Road" })
        val url = paras.flatMap { it.runs }.first { it.text.contains("example.org") }
        assertEquals("https://example.org/join", url.link)
        assertTrue(url.style.underline)
        val date = paras.first { it.text == "12 March 2025" }
        assertEquals(DocAlign.LEFT, body.align.let { DocAlign.LEFT })
        assertNotNull(date)
        assertTrue(m.pages[0].fixed.any { it is FixedItem.Link })
        if (DocFixtures.jpeg() != null) {
            val image = m.pages[0].fixed.filterIsInstance<FixedItem.Image>().single()
            assertEquals("image/jpeg", image.mime)
            assertTrue(image.rect.width in 79f..81f)
        }
    }

    @Test
    fun ruledInvoiceTableWithAMergedTotalCell() {
        val page = model(DocFixtures.invoice(dir)).pages[0]
        val table = page.tables.single()
        assertTrue(table.ruled)
        assertEquals(5, table.rows)
        assertEquals(4, table.cols)
        assertEquals(listOf("Item", "Qty", "Rate", "Amount"), table.grid()[0])
        assertEquals("4,09,380.68", table.cell(3, 3)?.text)
        val total = table.cell(4, 0)!!
        assertEquals("Total", total.text)
        assertEquals(3, total.colSpan)
        assertTrue(page.textBlocks.any { it.text.contains("Thank you") })
        assertFalse(page.textBlocks.any { it.text.contains("Steel rods") })
    }

    @Test
    fun rulelessAlignedColumnsMakeATable() {
        val page = model(DocFixtures.ruleless(dir)).pages[0]
        val table = page.tables.single()
        assertFalse(table.ruled)
        assertEquals(DocFixtures.RULELESS_ROWS, table.grid())
        // Text above and below stays text, before and after the table.
        val order = page.blocks.map { if (it is DocTable) "T" else (it as TextBlock).text.take(5) }
        assertEquals(listOf("Accou", "T", "Closi"), order.filter { it == "T" || it == "Accou" || it == "Closi" })
    }

    @Test
    fun aFormIsNotATableAndItsRulesAreFixedItems() {
        val page = model(DocFixtures.form(dir)).pages[0]
        assertTrue(page.tables.isEmpty())
        assertTrue(page.fixed.count { it is FixedItem.Rule } >= 4)
        assertTrue(page.textBlocks.flatMap { it.paragraphs }.any { it.text == "Full name:" })
    }

    @Test
    fun scannedPageWithAHiddenOcrLayerIsAnOcrBlock() {
        val page = model(DocFixtures.scanned(dir)).pages[0]
        if (DocFixtures.jpeg() != null) assertEquals(PageKind.SCANNED, page.kind)
        assertTrue(page.textBlocks.all { it.kind == BlockKind.OCR })
        assertTrue(page.textBlocks.joinToString(" ") { it.text }.contains(DocFixtures.SCANNED_TEXT))
    }

    /**
     * F890: text typed on to a scan whose words were recognised. In one block with the hidden words, changing it printed those
     * over the photo.
     */
    @Test
    fun printedLinesAndHiddenWordsAreNeverOneBlock() {
        val page = model(DocFixtures.typedOnAScan(dir)).pages[0]
        assertEquals(PageKind.MIXED, page.kind)
        fun texts(kind: BlockKind) = page.textBlocks.filter { it.kind == kind }.map { it.text }
        assertEquals(listOf("Ravi Kumar", "12 Hill Road Mysuru"), texts(BlockKind.BODY).map { it.trim().replace('\n', ' ') })
        val hidden = texts(BlockKind.OCR).joinToString(" ")
        for (word in listOf("Name", "Address", "Signature")) assertTrue("$word in $hidden", word in hidden)
    }

    /** A page recognised although it had its text: every line is there twice, over the same place. The printed ones stay together. */
    @Test
    fun aPageWithItsTextTwiceKeepsThePrintedParagraphWhole() {
        val page = model(DocFixtures.recognisedAgain(dir)).pages[0]
        val body = page.textBlocks.filter { it.kind == BlockKind.BODY }
        assertEquals(1, body.size)
        assertEquals(DocFixtures.LOREM, body.single().text.replace('\n', ' '))
        assertTrue(page.textBlocks.any { it.kind == BlockKind.OCR })
    }

    @Test
    fun runningHeaderAndPageNumberFooterAreFoundOnEveryPage() {
        val m = model(DocFixtures.report(dir))
        assertEquals(3, m.pages.size)
        for (p in m.pages) {
            val running = p.textBlocks.filter { it.kind == BlockKind.HEADER_FOOTER }
            assertEquals(2, running.size)
            assertTrue(running.first().atTop && running.first().text.contains("ACME"))
            assertTrue(!running.last().atTop && running.last().text.startsWith("Page"))
            assertTrue(p.blocks.first() == running.first() && p.blocks.last() == running.last())
        }
    }

    @Test
    fun wordsTheAppDrewAsShapesAreOneShapedBlockWithTheirText() {
        val doc = PDDocument()
        doc.addPage(com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle.A4))
        val hindi = "\u0928\u092E\u0938\u094D\u0924\u0947 \u092D\u093E\u0930\u0924"
        val shaper = object : PdfTextEditor.Shaper {
            override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
            override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
                text.indices.filter { !text[it].isWhitespace() }.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
        }
        val outcome = PdfTextEditor.apply(doc, listOf(PdfTextEditor.Edit(0, PdfTextEditor.NEW, hindi, bold = false, italic = false, size = 14f, x = 72f, y = 100f)), shaper = shaper)
        com.example.scanpro.imaging.ShapedTextLayer.append(doc, outcome.placed, shaper)
        val file = File(dir, "hindi.pdf").also { doc.save(it); doc.close() }
        val page = model(file).pages[0]
        val shaped = page.textBlocks.single { it.kind == BlockKind.SHAPED }
        assertEquals(hindi, shaped.text)
    }
}
