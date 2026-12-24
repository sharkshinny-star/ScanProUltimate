package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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
import org.robolectric.annotation.GraphicsMode

/**
 * Tables without rules: a grid found from text alone has one editable block per cell, as a ruled table's; a changed
 * cell is saved in its place, a cell that grows makes its row taller and moves the rest. Paragraphs, lists, addresses,
 * articles in columns and forms of labels and values must not be cut into cells.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocRulelessTableTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val h = 842f
    private val size = 10f

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docruleless").apply { deleteRecursively(); mkdirs() }
    }

    private class Pen(private val doc: PDDocument, private val cs: PDPageContentStream, private val h: Float, private val size: Float) {
        /** A thin level line from [x0] to [x1], [y] points down the page. */
        fun rule(x0: Float, x1: Float, y: Float) { cs.setLineWidth(0.6f); cs.moveTo(x0, h - y); cs.lineTo(x1, h - y); cs.stroke() }
        /** A light grey box (a shaded row). */
        fun shade(left: Float, top: Float, right: Float, bottom: Float) {
            cs.setNonStrokingColor(230, 230, 230); cs.addRect(left, h - bottom, right - left, bottom - top); cs.fill(); cs.setNonStrokingColor(0, 0, 0)
        }
        /** A small picture with its top left corner at [left], [top]. */
        fun picture(left: Float, top: Float, side: Float) {
            val stream = doc.document.createCOSStream()
            stream.setItem(COSName.TYPE, COSName.XOBJECT); stream.setItem(COSName.SUBTYPE, COSName.IMAGE)
            stream.setInt(COSName.WIDTH, 4); stream.setInt(COSName.HEIGHT, 4); stream.setInt(COSName.BITS_PER_COMPONENT, 8)
            stream.setItem(COSName.COLORSPACE, COSName.DEVICERGB)
            stream.createOutputStream(COSName.FLATE_DECODE).use { o -> repeat(48) { o.write(40 + it * 4) } }
            cs.drawImage(PDImageXObject(PDStream(stream), null), left, h - top - side, side, side)
        }
        /** [text] starting at [x], on the baseline [y] points down the page. */
        fun left(text: String, x: Float, y: Float) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, size); cs.newLineAtOffset(x, h - y); cs.showText(text); cs.endText() }
        /** [text] ending at [x]. */
        fun right(text: String, x: Float, y: Float) = left(text, x - PDType1Font.HELVETICA.getStringWidth(text) / 1000f * size, y)
    }

    private fun pdf(name: String, draw: Pen.() -> kotlin.Unit): File {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h))
        doc.addPage(page)
        PDPageContentStream(doc, page).use { Pen(doc, it, h, size).draw() }
        return File(dir, name).also { doc.save(it); doc.close() }
    }

    private val items = listOf(listOf("Item", "Qty", "Price"), listOf("Blue pens", "12", "48.00"), listOf("Paper, A4 ream", "3", "1,250.00"), listOf("Stapler", "1", "310.50"))
    private val ys = listOf(200f, 218f, 236f, 254f)

    /** A paragraph, a 4 x 3 table set with spaces only (names, counts, figures ending on one line), and a line below it. */
    private fun order(emptyQty: Boolean = false) = pdf("order.pdf") {
        left("Your order of the fourth of March is set out below.", 60f, 160f)
        items.forEachIndexed { r, row ->
            left(row[0], 60f, ys[r])
            if (!(emptyQty && r == 2)) left(row[1], 300f, ys[r])
            right(row[2], 520f, ys[r])
        }
        left("Thank you for your order.", 60f, 300f)
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }
    private fun lines(file: File) = PDDocument.load(file).use { PdfTextEditor.lines(it, 0) }
    private fun line(file: File, start: String) = lines(file).first { it.text.startsWith(start) }
    private fun cell(m: DocModel, text: String): TextBlock = m.pages[0].tables.single().cellBlocks.first { it.text == text }
    private fun retyped(m: DocModel, b: TextBlock, text: String) = m.withBlock(0, b.edited(listOf(b.paragraphs.single().withText(text))))
    private fun saved(input: File, m: DocModel, name: String): Pair<File, DocSaver.Report> = File(dir, name).let { it to DocSaver.saveTo(input, m, it, DocSaver.Options()) }
    private fun cellTables(file: File) = model(file).pages[0].tables.filter { it.cellBlocks.isNotEmpty() }

    @Test fun aTableSetWithSpacesAloneIsFoundAsACellGrid() {
        val m = model(order())
        val t = m.pages[0].tables.single()
        assertFalse(t.ruled)
        assertEquals(4, t.rows); assertEquals(3, t.cols)
        assertEquals(items, t.grid())
        assertEquals(12, t.cellBlocks.size)
        assertTrue(t.cellBlocks.all { it.kind == BlockKind.CELL })
        assertEquals(12, t.cells.map { it.blockId }.distinct().size)
        // The cells and the two lines around the table are what the editor can put a cursor in.
        assertEquals(14, m.pages[0].editBlocks.size)
        // Names start on one line and may grow towards the counts; figures end on one line.
        assertEquals(DocAlign.LEFT, cell(m, "Stapler").paragraphs.single().align)
        assertEquals(DocAlign.RIGHT, cell(m, "310.50").paragraphs.single().align)
        assertEquals(60f, cell(m, "Stapler").band!!.left, 0.5f)
        assertTrue(cell(m, "Stapler").band!!.right in 250f..298f)
        assertEquals(520f, cell(m, "310.50").band!!.right, 0.5f)
    }

    @Test fun aChangedCellIsSavedInItsPlaceAndNothingElseMoves() {
        val input = order()
        val m = model(input)
        val (out, report) = saved(input, retyped(m, cell(m, "Stapler"), "Hole punch"), "same.pdf")
        assertTrue(report.stops.isEmpty()); assertEquals(1, report.edited)
        val before = lines(input)
        val now = line(out, "Hole punch")
        val was = before.first { it.text.startsWith("Stapler") }
        assertEquals(was.left, now.left, 0.5f); assertEquals(was.baseline, now.baseline, 0.5f)
        for (start in listOf("Item", "Blue pens", "Paper", "12", "310.50", "Thank you", "Your order")) {
            val a = before.first { it.text.startsWith(start) }; val b = line(out, start)
            assertEquals(start, a.baseline, b.baseline, 0.5f); assertEquals(start, a.left, b.left, 0.5f)
        }
        assertFalse("the old word is out of the file", PdfByteScan.contains(out, "Stapler"))
        // Saved, it is still the same table.
        assertEquals(items.map { r -> r.map { if (it == "Stapler") "Hole punch" else it } }, model(out).pages[0].tables.single().grid())
    }

    @Test fun aCellThatGrowsMakesItsRowTallerAndMovesTheRowsAndTheTextBelow() {
        val input = order()
        val m = model(input)
        val long = "Blue pens with a fine tip and refillable ink, sold in packs of ten"
        val (out, report) = saved(input, retyped(m, cell(m, "Blue pens"), long), "grown.pdf")
        assertTrue(report.stops.toString(), report.stops.isEmpty())
        val before = lines(input)
        fun moved(start: String) = line(out, start).baseline - before.first { it.text.startsWith(start) }.baseline
        val grew = moved("Paper")
        assertTrue("one line more: $grew", grew in 9f..16f)
        assertEquals(grew, moved("Stapler"), 0.5f); assertEquals(grew, moved("310.50"), 0.5f); assertEquals(grew, moved("Thank you"), 0.5f)
        assertEquals(0f, moved("Item"), 0.5f); assertEquals(0f, moved("48.00"), 0.5f); assertEquals(0f, moved("Your order"), 0.5f)
        // The long name wrapped inside its column: it starts where the names start and stops short of the counts.
        val wrapped = lines(out).filter { it.text.startsWith("Blue pens") || "packs of ten" in it.text || "refillable" in it.text }
        assertTrue(wrapped.size >= 2)
        assertTrue(wrapped.all { it.left >= 59.5f && it.right <= 298f })
        assertFalse(PdfByteScan.contains(out, "Blue pens 12"))
    }

    @Test fun rulesShadingAndAPictureInsideTheTableMoveWithTheirRows() {
        // Where the plain table's rows meet, to set the rules there as a designer would.
        val edges = model(order()).pages[0].tables.single().rowEdges
        val input = pdf("decorated.pdf") {
            // Shading behind the last row, a rule under the heading and one above the last row, a small picture in the last row.
            shade(60f, edges[3] + 0.5f, 520f, edges[4] - 0.2f)
            left("Your order of the fourth of March is set out below.", 60f, 160f)
            items.forEachIndexed { r, row -> left(row[0], 60f, ys[r]); left(row[1], 300f, ys[r]); right(row[2], 520f, ys[r]) }
            rule(60f, 520f, edges[1] - 0.8f)
            rule(60f, 520f, edges[3] - 0.8f)
            picture(400f, edges[3] + 2f, 9f)
            left("Thank you for your order.", 60f, 300f)
        }
        val m = model(input)
        val t = m.pages[0].tables.single()
        assertEquals("still found as the same table of cells", 12, t.cellBlocks.size)
        fun rules(file: File) = PDDocument.load(file).use { d -> FixedItemScanner.scan(d, 0).filterIsInstance<FixedItem.Rule>().filter { it.horizontal }.map { it.rect.centreY }.sorted() }
        fun shading(file: File) = PDDocument.load(file).use { d -> FixedItemScanner.scan(d, 0).filterIsInstance<FixedItem.Fill>().single().rect }
        fun picture(file: File) = model(file).pages[0].images.single().rect
        val long = "Blue pens with a fine tip and refillable ink, sold in packs of ten"
        val (out, report) = saved(input, retyped(m, cell(m, "Blue pens"), long), "decorated_out.pdf")
        assertTrue(report.stops.toString(), report.stops.isEmpty())
        val grew = line(out, "Stapler").baseline - line(input, "Stapler").baseline
        assertTrue("one line more: $grew", grew in 9f..16f)
        // The rule under the heading stays; the one above the last row, the shading and the picture go down with that row.
        val before = rules(input); val after = rules(out)
        assertEquals(2, after.size)
        assertEquals(before[0], after[0], 0.6f)
        assertEquals(before[1] + grew, after[1], 0.6f)
        assertEquals(shading(input).top + grew, shading(out).top, 0.6f); assertEquals(shading(input).bottom + grew, shading(out).bottom, 0.6f)
        assertEquals(picture(input).top + grew, picture(out).top, 0.6f); assertEquals(picture(input).left, picture(out).left, 0.6f)
        assertEquals(grew, line(out, "Thank you").baseline - line(input, "Thank you").baseline, 0.5f)
    }

    @Test fun aChangedFigureStillEndsOnTheColumnsLine() {
        val input = order()
        val m = model(input)
        val (out, _) = saved(input, retyped(m, cell(m, "48.00"), "1,048.00"), "figure.pdf")
        assertEquals(520f, line(out, "1,048.00").right, 1f)
        assertEquals(line(input, "48.00").baseline, line(out, "1,048.00").baseline, 0.5f)
    }

    @Test fun anEmptyCellTakesWordsOnItsRowsLine() {
        val input = order(emptyQty = true)
        val m = model(input)
        val t = m.pages[0].tables.single()
        assertEquals(12, t.cellBlocks.size)
        val empty = t.cellBlocks.first { it.id == t.cell(2, 1)!!.blockId }
        assertEquals("", empty.text)
        val style = empty.paragraphs.single().runs.first().style
        val (out, _) = saved(input, m.withBlock(0, empty.edited(listOf(empty.paragraphs.single().copy(runs = listOf(DocRun("7", style)))))), "filled.pdf")
        val seven = line(out, "7")
        assertEquals(line(input, "Paper").baseline, seven.baseline, 0.7f)
        assertEquals(300f, seven.left, 1f)
    }

    @Test fun namesAndFiguresInTwoColumnsAreATable() {
        val file = pdf("totals.pdf") {
            listOf("Subtotal" to "2,500.00", "Delivery" to "120.00", "Tax at 18 %" to "471.60", "Total" to "3,091.60").forEachIndexed { i, (a, b) ->
                left(a, 320f, 200f + i * 16f); right(b, 520f, 200f + i * 16f)
            }
        }
        val t = cellTables(file).single()
        assertEquals(4, t.rows); assertEquals(2, t.cols); assertEquals(8, t.cellBlocks.size)
    }

    // ---- What must not become a table of cells ----

    @Test fun ordinaryParagraphsAreNotATable() {
        val file = pdf("paras.pdf") {
            listOf(
                "The committee met on the fourth of March to consider the report of the", "auditors and the accounts for the year. After some discussion it was agreed",
                "that the accounts be adopted and that the report be sent to every member.", "", "A second meeting will be held in June, when the new rules will be put to",
                "the members for their approval. Notice of that meeting will follow."
            ).forEachIndexed { i, s -> if (s.isNotEmpty()) left(s, 60f, 200f + i * 14f) }
        }
        assertTrue(model(file).pages[0].tables.isEmpty())
    }

    @Test fun aNumberedListAndABulletedListAreNotCutIntoCells() {
        val numbered = pdf("numbered.pdf") {
            listOf("Read the terms", "Sign both copies", "Keep one copy", "Post the other").forEachIndexed { i, s -> left("${i + 1}.", 60f, 200f + i * 16f); left(s, 90f, 200f + i * 16f) }
        }
        assertTrue(cellTables(numbered).isEmpty())
        val bulleted = pdf("bulleted.pdf") {
            listOf("Passport" to "2 copies", "Photograph" to "4 copies", "Bank statement" to "1 copy", "Fee receipt" to "1 copy").forEachIndexed { i, (a, b) ->
                left("-", 60f, 200f + i * 16f); left(a, 90f, 200f + i * 16f); left(b, 260f, 200f + i * 16f)
            }
        }
        assertTrue(cellTables(bulleted).isEmpty())
    }

    @Test fun anAddressBesideADateBlockIsNotCutIntoCells() {
        val words = pdf("address.pdf") {
            listOf("Ravi Kumar" to "Invoice 4471", "12 MG Road" to "12 March 2024", "Bengaluru 560001" to "Due in 30 days").forEachIndexed { i, (a, b) -> left(a, 60f, 200f + i * 14f); left(b, 380f, 200f + i * 14f) }
        }
        assertTrue(cellTables(words).isEmpty())
        // Figures on the right that start on one line (not end on one) are a block of details, not a column of amounts.
        val figures = pdf("address2.pdf") {
            listOf("Ravi Kumar" to "4471", "12 MG Road" to "12/03/2024", "Bengaluru" to "560001", "Karnataka" to "98450 12345").forEachIndexed { i, (a, b) -> left(a, 60f, 200f + i * 14f); left(b, 380f, 200f + i * 14f) }
        }
        assertTrue(cellTables(figures).isEmpty())
    }

    @Test fun anArticleInColumnsIsNotCutIntoCells() {
        val two = pdf("article2.pdf") {
            val a = listOf("The river rose through the night and by", "morning the lower fields were under a", "foot of water. The road to the mill was", "closed and the school stayed shut for the", "day while the bridge was looked over.")
            val b = listOf("Farmers moved their stock to the higher", "ground behind the church. No houses were", "flooded, though several cellars along the", "quay took in water, and the ferry did not", "run until late in the afternoon.")
            a.forEachIndexed { i, s -> left(s, 60f, 200f + i * 13f) }; b.forEachIndexed { i, s -> left(s, 320f, 200f + i * 13f) }
        }
        assertTrue(model(two).pages[0].tables.isEmpty())
        // Three narrow columns of short lines: short enough to pass for cells by length, but every line fills its column.
        val three = pdf("article3.pdf") {
            val cols = listOf(
                listOf("The river rose in the night", "and by morning the fields", "were under a foot of water.", "The road to the mill shut", "and the school was closed."),
                listOf("Farmers moved their stock", "to the higher ground behind", "the church. No houses were", "flooded, though cellars on", "the quay took in water all"),
                listOf("day. The ferry did not run", "until late in the afternoon", "and the bridge was looked at", "by the engineer, who found", "it sound and opened it again.")
            )
            cols.forEachIndexed { c, col -> col.forEachIndexed { i, s -> left(s, 60f + c * 170f, 200f + i * 13f) } }
        }
        assertTrue(cellTables(three).isEmpty())
    }

    @Test fun aFormOfLabelsAndValuesIsNotCutIntoCells() {
        val colons = pdf("form.pdf") {
            listOf("Name:" to "Ravi Kumar", "Date of birth:" to "12/03/1990", "Phone:" to "98450 12345", "PIN code:" to "560001").forEachIndexed { i, (a, b) -> left(a, 60f, 200f + i * 18f); left(b, 180f, 200f + i * 18f) }
        }
        assertTrue(cellTables(colons).isEmpty())
        val plain = pdf("form2.pdf") {
            listOf("Account" to "00123456789", "Branch code" to "560078", "Phone" to "98450 12345", "PIN code" to "560001").forEachIndexed { i, (a, b) -> left(a, 60f, 200f + i * 18f); left(b, 180f, 200f + i * 18f) }
        }
        assertTrue(cellTables(plain).isEmpty())
        // Labels and values side by side in pairs, four columns across.
        val pairs = pdf("form3.pdf") {
            listOf(listOf("Name:", "Ravi Kumar", "Date:", "12/03/2024"), listOf("Phone:", "98450 12345", "Ref:", "4471"), listOf("City:", "Bengaluru", "PIN:", "560001")).forEachIndexed { i, r ->
                r.forEachIndexed { c, s -> left(s, 60f + c * 120f, 200f + i * 18f) }
            }
        }
        assertTrue(cellTables(pairs).isEmpty())
    }

    @Test fun twoRowsOrCellsThatDoNotLineUpAreNotATable() {
        val twoRows = pdf("two.pdf") { left("Item", 60f, 200f); left("Qty", 300f, 200f); right("Price", 520f, 200f); left("Pens", 60f, 218f); left("12", 300f, 218f); right("48.00", 520f, 218f) }
        assertTrue(cellTables(twoRows).isEmpty())
        // Words scattered across three rows: in columns by overlap, but no column's cells share an edge.
        val ragged = pdf("ragged.pdf") {
            listOf(listOf(60f to "Signed", 250f to "Witness", 430f to "Dated"), listOf(75f to "A. Rao", 262f to "M. Iyer", 418f to "4 March"), listOf(52f to "Director", 239f to "Secretary", 441f to "2024"), listOf(68f to "Pune", 270f to "Pune", 425f to "Pune"))
                .forEachIndexed { i, r -> r.forEach { (x, s) -> left(s, x, 200f + i * 18f) } }
        }
        assertTrue(cellTables(ragged).isEmpty())
    }

    @Test fun theCellsAreWhatATapFinds() {
        val m = model(order())
        val page = m.pages[0]
        val stapler = cell(m, "Stapler")
        val hit = page.editBlocks.filter { it.region.contains(stapler.region.centreX, stapler.region.centreY, 2f) }
        assertEquals(listOf(stapler.id), hit.map { it.id })
        assertNotNull(m.textBlock(0, stapler.id))
    }
}
