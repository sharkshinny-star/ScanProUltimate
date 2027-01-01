package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfTextEditor.ListStyle
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** R4: the styles, alignment and list markers a user gave a new block are in the saved PDF and read back by the extractor. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocFormatRoundTripTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docformat").apply { deleteRecursively(); mkdirs() }
    }

    private val plain = RunStyle("", PdfTextEditor.Family.SANS, 11f, bold = false, italic = false, colour = 0)
    private val red = 0xC62828

    private fun para(top: Float, align: DocAlign = DocAlign.LEFT, list: ListStyle = ListStyle.NONE, marker: String = "", vararg runs: DocRun) =
        DocParagraph(
            runs.toList(), DocRect(72f, top, 392f, top + 14f), align, indentLeft = if (list == ListStyle.NONE) 0f else 18f,
            firstIndent = if (list == ListStyle.NONE) 0f else -14f, list = list, listMarker = marker
        )

    private fun saveAndRead(paragraphs: List<DocParagraph>): List<DocParagraph> {
        val input = DocR2Fixtures.article(dir)
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val page = m.pages[0]
        val id = (page.blocks.maxOf { it.id }) + 1
        val region = DocRect(72f, 600f, 392f, 600f + 20f * paragraphs.size)
        val block = TextBlock(id, region, 0, 99, paragraphs, dirty = true, band = DocRect(72f, 72f, 392f, 770f))
        val out = File(dir, "out.pdf")
        DocSaver.saveTo(input, m.withNewBlock(0, block), out, original = m)
        val back = PDDocument.load(out).use { DocExtractor.extract(it) }
        return back.pages[0].textBlocks.flatMap { it.paragraphs }
    }

    @Test fun boldItalicUnderlineAndColourComeBack() {
        val styles = listOf(
            plain.copy(bold = true), plain.copy(italic = true), plain.copy(underline = true), plain.copy(colour = red), plain.copy(size = 16f)
        )
        val words = listOf("Heavy", "Slanted", "Lined", "Crimson", "Large")
        val paragraphs = words.zip(styles).mapIndexed { i, (w, st) -> para(600f + 20f * i, runs = arrayOf(DocRun(w, st))) }
        val back = saveAndRead(paragraphs)
        val byWord = back.flatMap { it.runs }.filter { it.text.isNotBlank() }.associate { it.text.trim() to it.style }
        assertTrue(byWord.toString(), byWord.getValue("Heavy").bold)
        assertTrue(byWord.getValue("Slanted").italic)
        assertTrue(byWord.getValue("Lined").underline)
        assertEquals(red, byWord.getValue("Crimson").colour)
        assertTrue(byWord.getValue("Large").size > 14f)
        assertTrue(!byWord.getValue("Large").bold && !byWord.getValue("Large").italic)
    }

    /** Every font the bar offers for existing words: the saved words are in it, and "Same as PDF" leaves the PDF's own. */
    @Test fun aFontChosenForExistingWordsIsTheOneInTheSavedPdf() {
        val input = DocR2Fixtures.article(dir)
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val block = m.pages[0].textBlocks.first { tb -> tb.paragraphs.any { "Bravo" in it.text } }
        val expected = mapOf(
            PdfTextEditor.Family.SANS to "Helvetica", PdfTextEditor.Family.SERIF to "Times", PdfTextEditor.Family.MONO to "Courier",
            PdfTextEditor.Family.ROBOTO to "Roboto", PdfTextEditor.Family.INTER to "Inter", PdfTextEditor.Family.GELASIO to "Gelasio",
            PdfTextEditor.Family.MONTSERRAT to "Montserrat", PdfTextEditor.Family.ARIMO to "Arimo", PdfTextEditor.Family.TINOS to "Tinos",
            PdfTextEditor.Family.CARLITO to "Carlito", PdfTextEditor.Family.CALADEA to "Caladea", PdfTextEditor.Family.OPEN_SANS to "OpenSans",
            PdfTextEditor.Family.POPPINS to "Poppins", PdfTextEditor.Family.DANCING_SCRIPT to "DancingScript"
        )
        for ((family, name) in expected) {
            val paragraphs = block.paragraphs.map { p -> if ("Bravo" in p.text) p.copy(runs = p.runs.map { it.copy(style = it.style.copy(fontRef = "", family = family)) }) else p }
            val out = File(dir, "font_$family.pdf")
            DocSaver.saveTo(input, m.withBlock(0, block.edited(paragraphs)), out, DocSaver.Options(fonts = com.example.scanpro.imaging.CarriedFonts(context)), original = m)
            PDDocument.load(out).use { doc ->
                val runs = PdfTextEditor.lines(doc, 0).flatMap { it.runs }
                val font = runs.first { "Bravo" in it.text }.span.fontName
                assertTrue("$family saved as $font", name.lowercase() in fontNameOf(doc, font).lowercase())
                assertTrue("$family: the other words keep theirs", runs.filter { "Alpha" in it.text }.all { "helvetica" in fontNameOf(doc, it.span.fontName).lowercase() })
            }
        }
    }

    /** The font's real name, whether the span gives that already or the name of the page's resource. */
    private fun fontNameOf(doc: PDDocument, name: String): String =
        runCatching { doc.getPage(0).resources.getFont(com.tom_roush.pdfbox.cos.COSName.getPDFName(name))?.name }.getOrNull() ?: name

    @Test fun alignmentComesBack() {
        val back = saveAndRead(
            listOf(
                para(600f, DocAlign.CENTRE, runs = arrayOf(DocRun("Centred line", plain))),
                para(620f, DocAlign.RIGHT, runs = arrayOf(DocRun("Right line", plain)))
            )
        )
        val byText = back.associateBy { it.text.trim() }
        assertEquals(DocAlign.CENTRE, byText.getValue("Centred line").align)
        assertEquals(DocAlign.RIGHT, byText.getValue("Right line").align)
    }

    @Test fun listMarkersAreDrawnAndReadBackAsLists() {
        val back = saveAndRead(
            listOf(
                para(600f, list = ListStyle.BULLET, marker = "•", runs = arrayOf(DocRun("First point", plain))),
                para(620f, list = ListStyle.BULLET, marker = "•", runs = arrayOf(DocRun("Second point", plain))),
                para(640f, list = ListStyle.NUMBER, marker = "1.", runs = arrayOf(DocRun("Step one", plain))),
                para(660f, list = ListStyle.NUMBER, marker = "2.", runs = arrayOf(DocRun("Step two", plain)))
            )
        )
        val byText = back.associateBy { it.text.trim() }
        assertEquals(ListStyle.BULLET, byText.getValue("First point").list)
        assertEquals(ListStyle.BULLET, byText.getValue("Second point").list)
        assertEquals(ListStyle.NUMBER, byText.getValue("Step one").list)
        assertEquals("1.", byText.getValue("Step one").listMarker)
        assertEquals("2.", byText.getValue("Step two").listMarker)
    }
}
