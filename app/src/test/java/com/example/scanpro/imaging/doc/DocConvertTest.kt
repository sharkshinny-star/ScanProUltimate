package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.OcrEngine
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.PdfToTextEngine
import com.example.scanpro.imaging.TextExportFormat
import com.example.scanpro.model.OcrScript
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** PDF to Word, Excel and text on the document model: the files' XML, cell types and reading order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocConvertTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docconvert").apply { deleteRecursively(); mkdirs() }
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it, DocExtractor.Options(withImageData = true)) }

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip -> generateSequence { zip.nextEntry }.forEach { out[it.name] = zip.readBytes() } }
        return out
    }

    private fun docx(m: DocModel) = unzip(ByteArrayOutputStream().also { DocxWriter.write(m, it) }.toByteArray())
    private fun xlsx(m: DocModel, options: DocXlsxWriter.Options = DocXlsxWriter.Options()) = unzip(ByteArrayOutputStream().also { DocXlsxWriter.write(m, it, options) }.toByteArray())

    private fun Map<String, ByteArray>.xml(name: String) = String(getValue(name), Charsets.UTF_8)

    private fun count(text: String, what: String) = Regex(Regex.escape(what)).findAll(text).count()

    /** Every XML part parses, and every part has a content type ([Content_Types].xml valid without LibreOffice). */
    private fun assertValidPackage(parts: Map<String, ByteArray>) {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        for ((name, bytes) in parts) if (name.endsWith(".xml") || name.endsWith(".rels")) factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        val types = parts.xml("[Content_Types].xml")
        for (name in parts.keys) {
            if (name == "[Content_Types].xml") continue
            val ext = name.substringAfterLast('.')
            assertTrue("no content type for $name", types.contains("PartName=\"/$name\"") || types.contains("Extension=\"$ext\""))
        }
    }

    @Test
    fun wordHasRealParagraphsListsBoldLinksAndAnImage() {
        val parts = docx(model(DocFixtures.letter(dir)))
        assertValidPackage(parts)
        val doc = parts.xml("word/document.xml")
        // The justified paragraph is one paragraph, its words in one run.
        assertTrue(doc.contains(">${DocFixtures.BODY1}<"))
        assertTrue(doc.contains("confidentiality terms"))
        assertTrue(doc.contains("""<w:jc w:val="both"/>"""))
        // Bullets (numId 1) and a numbered list (its own numbering).
        assertEquals(3, count(doc, """<w:numId w:val="1"/>"""))
        assertEquals(2, count(doc, """<w:numId w:val="2"/>"""))
        assertTrue(parts.xml("word/numbering.xml").contains("""<w:numFmt w:val="decimal"/>"""))
        assertFalse(doc.contains(">•<") || doc.contains(">1.<"))
        // Bold signature.
        assertTrue(Regex("<w:r><w:rPr><w:rFonts[^>]*/><w:b/>.*?Meera Nair").containsMatchIn(doc))
        // The link.
        assertTrue(doc.contains("<w:hyperlink r:id="))
        assertTrue(parts.xml("word/_rels/document.xml.rels").contains("""Target="https://example.org/join" TargetMode="External""""))
        if (DocFixtures.jpeg() != null) {
            assertNotNull(parts["word/media/image1.jpeg"])
            assertTrue(doc.contains("<a:blip r:embed="))
        }
        // A4 page size from the PDF.
        assertTrue(doc.contains("""<w:pgSz w:w="11906" w:h="16838"/>"""))
        // Far fewer paragraphs than the PDF has lines.
        assertTrue(count(doc, "<w:p>") in 14..24)
    }

    @Test
    fun wordTableHasTheGridAndTheMergedTotal() {
        val doc = docx(model(DocFixtures.invoice(dir))).also(::assertValidPackage).xml("word/document.xml")
        val table = doc.substring(doc.indexOf("<w:tbl>"), doc.indexOf("</w:tbl>"))
        assertEquals(5, count(table, "<w:tr>"))
        assertEquals(4, count(table, "<w:gridCol "))
        assertTrue(table.contains("""<w:gridSpan w:val="3"/>"""))
        assertTrue(table.contains(">4,09,380.68<"))
        assertEquals(1, count(doc, "<w:tbl>"))
    }

    @Test
    fun wordHeaderAndFooterWithPageFieldsAndAPageBreakPerPage() {
        val parts = docx(model(DocFixtures.report(dir)))
        assertValidPackage(parts)
        assertTrue(parts.xml("word/header1.xml").contains("ACME Ltd"))
        val footer = parts.xml("word/footer1.xml")
        assertTrue(footer.contains(" PAGE ") && footer.contains(" NUMPAGES "))
        val doc = parts.xml("word/document.xml")
        assertEquals(3, count(doc, "<w:sectPr>"))
        assertEquals(2, count(doc, """<w:type w:val="nextPage"/>"""))
        assertEquals(3, count(doc, "<w:headerReference"))
        assertFalse(doc.contains("ACME Ltd"))
    }

    @Test
    fun indianScriptTextIsKeptAsUnicode() {
        val hindi = "\u0928\u092E\u0938\u094D\u0924\u0947 \u092D\u093E\u0930\u0924"
        val tamil = "\u0BA4\u0BAE\u0BBF\u0BB4\u0BCD"
        val para = DocParagraph(listOf(DocRun("$hindi $tamil", RunStyle.PLAIN)), DocRect(72f, 72f, 300f, 90f))
        val m = DocModel(listOf(DocPage(0, 595f, 842f, 0, PageKind.VECTOR, listOf(TextBlock(0, para.region, 0, 0, listOf(para))), emptyList(), emptyList())))
        val doc = docx(m).xml("word/document.xml")
        assertTrue(doc.contains("$hindi $tamil"))
        assertTrue(doc.contains("""<w:lang w:bidi="hi-IN"/>"""))
        assertTrue(DocTextWriter.text(m).contains("$hindi $tamil"))
        assertTrue(xlsx(m).xml("xl/worksheets/sheet1.xml").contains(hindi))
    }

    @Test
    fun excelSheetsTypedCellsBoldFrozenHeaderAndMerges() {
        val m = model(DocFixtures.invoice(dir))
        val parts = xlsx(m)
        assertValidPackage(parts)
        val book = parts.xml("xl/workbook.xml")
        assertTrue(book.contains("name=\"Table 1\"") && book.contains("name=\"Other text\""))
        val sheet = parts.xml("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("""<c r="D4" s="2"><v>409380.68</v></c>"""))
        assertTrue(sheet.contains("""<c r="B2"><v>10</v></c>"""))
        assertTrue(sheet.contains("""<c r="A1" s="1" t="inlineStr">"""))
        assertTrue(sheet.contains("""state="frozen""""))
        assertTrue(sheet.contains("""<mergeCell ref="A5:C5"/>"""))
        assertTrue(sheet.contains("<cols><col "))
        assertTrue(parts.xml("xl/styles.xml").contains("<b/>"))
        assertTrue(parts.xml("xl/worksheets/sheet2.xml").contains("Thank you for your business."))
        // Tables only: no text sheet.
        assertFalse(xlsx(m, DocXlsxWriter.Options(tablesOnly = true)).xml("xl/workbook.xml").contains("Other text"))
    }

    @Test
    fun rupeeAmountsDatesAndStackedTables() {
        fun table(rows: List<List<String>>) = DocTable(0, DocRect(0f, 0f, 100f, 100f), 0, 0, rows.size, rows[0].size,
            rows.flatMapIndexed { r, row -> row.mapIndexed { c, t -> DocCell(r, c, text = t) } }, ruled = false, colEdges = emptyList(), rowEdges = emptyList())
        val t1 = table(listOf(listOf("Date", "Amount"), listOf("01/04/2025", "₹1,23,456.78"), listOf("2025-04-12", "(1,234.00)")))
        val t2 = table(DocFixtures.RULELESS_ROWS)
        val m = DocModel(listOf(DocPage(0, 595f, 842f, 0, PageKind.VECTOR, listOf(t1, t2), emptyList(), emptyList())))
        val sheet = xlsx(m).xml("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("""<c r="B2" s="3"><v>123456.78</v></c>"""))
        assertTrue(sheet.contains("""<c r="A2" s="4"><v>45748</v></c>"""))
        assertTrue(sheet.contains("""<c r="A3" s="4"><v>45759</v></c>"""))
        assertTrue(sheet.contains("""<v>-1234</v>"""))
        val stacked = xlsx(m, DocXlsxWriter.Options(stacked = true, tablesOnly = true))
        assertEquals(1, count(stacked.xml("xl/workbook.xml"), "<sheet "))
        val one = stacked.xml("xl/worksheets/sheet1.xml")
        // Three rows of the first table, a blank row, then the second table's header.
        assertTrue(one.contains("""<row r="4"></row>"""))
        assertTrue(one.contains("""<c r="A5" s="1" t="inlineStr"><is><t xml:space="preserve">Date</t>"""))
    }

    @Test
    fun cellValuesUnderstandIndianNumbersAndLeaveCodesAsText() {
        assertEquals(CellValue.Number(123456.78, CellValue.NumberFormat.RUPEE), CellValue.of("₹1,23,456.78"))
        assertEquals(CellValue.Number(5000.0, CellValue.NumberFormat.RUPEE), CellValue.of("Rs. 5,000"))
        assertEquals(CellValue.Number(-1234.0, CellValue.NumberFormat.GROUPED), CellValue.of("(1,234.00)"))
        assertEquals(CellValue.Number(0.125, CellValue.NumberFormat.PERCENT), CellValue.of("12.5%"))
        assertEquals(CellValue.Number(-250.0, CellValue.NumberFormat.GENERAL), CellValue.of("250 Dr"))
        assertEquals(CellValue.Text("0123"), CellValue.of("0123"))
        assertEquals(CellValue.Text("(1)"), CellValue.of("(1)"))
        assertEquals(CellValue.Text("+91 98450 12345"), CellValue.of("+91 98450 12345"))
        assertEquals(CellValue.Date(2025, 3, 12), CellValue.of("12 Mar 2025"))
        assertEquals(CellValue.Date(2025, 12, 31), CellValue.of("12/31/2025"))
        assertEquals(45748L, CellValue.Date(2025, 4, 1).serial)
    }

    @Test
    fun plainTextReadsColumnsInOrderWithTablesAsTabsAndWholeWords() {
        val resume = DocTextWriter.text(model(DocFixtures.resume(dir)))
        assertTrue(resume.indexOf("Mentoring") < resume.indexOf("EXPERIENCE"))
        assertTrue(resume.contains("\n\nLed the migration of a large payments application"))
        assertFalse(resume.contains("Kotlin Led"))
        val statement = DocTextWriter.text(model(DocFixtures.ruleless(dir)))
        assertTrue(statement.contains(DocFixtures.RULELESS_ROWS.joinToString("\n") { it.joinToString("\t") }))
        val letter = DocTextWriter.text(model(DocFixtures.letter(dir)))
        assertTrue(letter.contains("confidentiality terms"))
        assertTrue(letter.contains("• Identity proof\n• Degree certificates\n• Two photographs"))
        assertTrue(letter.contains("1. Sign the offer\n2. Return it by Friday"))
        assertTrue(letter.contains("${DocFixtures.BODY1}\n\n"))
    }

    @Test
    fun convertWritesFromTheModelAndSummarisesIt() = runBlocking {
        val file = DocFixtures.invoice(dir)
        val output = File(dir, "invoice.docx")
        val outcome = PdfToTextEngine.convert(context, Uri.fromFile(file), TextExportFormat.WORD, OcrScript.LATIN, OcrEngine(context), "invoice", output)
        val summary = outcome.summary!!
        assertEquals(1, summary.pages)
        assertEquals(1, summary.tables)
        assertTrue(summary.paragraphs >= 3)
        assertTrue(unzip(output.readBytes()).xml("word/document.xml").contains("<w:tbl>"))
        val xlsxOut = File(dir, "invoice.xlsx")
        PdfToTextEngine.convert(context, Uri.fromFile(file), TextExportFormat.EXCEL, OcrScript.LATIN, OcrEngine(context), "invoice", xlsxOut, tablesOnly = true)
        assertEquals(1, count(unzip(xlsxOut.readBytes()).xml("xl/workbook.xml"), "<sheet "))
    }

    @Test
    fun ocrWordsBecomeLinesAndATable() {
        val words = ArrayList<com.example.scanpro.model.OcrWord>()
        DocFixtures.RULELESS_ROWS.forEachIndexed { r, row ->
            val xs = listOf(0.08f, 0.25f, 0.55f, 0.75f)
            row.forEachIndexed { c, cell ->
                var x = xs[c]
                cell.split(' ').forEach { w ->
                    val wWidth = w.length * 0.009f
                    words += com.example.scanpro.model.OcrWord(w, x, 0.2f + r * 0.02f, x + wWidth, 0.2f + r * 0.02f + 0.012f)
                    x += wWidth + 0.005f
                }
            }
        }
        val m = DocExtractor.build(listOf(DocExtractor.rawFromWords(0, 595f, 842f, words)))
        assertEquals(DocFixtures.RULELESS_ROWS, m.pages[0].tables.single().grid())
        assertEquals(PdfTextEditor.ListStyle.NONE, PdfTextEditor.ListStyle.NONE)
    }
}
