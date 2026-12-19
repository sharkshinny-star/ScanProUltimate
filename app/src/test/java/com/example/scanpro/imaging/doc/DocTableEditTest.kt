package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import java.io.File
import kotlin.math.abs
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

/** Document mode R7: a ruled 3 x 3 table found as a cell grid; a cell that grows makes its row taller and moves the rest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocTableEditTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    private val h = 842f
    private val xs = listOf(50f, 200f, 350f, 500f)
    private val ys = listOf(120f, 140f, 160f, 180f)
    private val grid = listOf(listOf("Name", "Plan", "Status"), listOf("Asha", "Beta", "Open"), listOf("Ravi", "Gamma", "Closed"))

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "doctable").apply { deleteRecursively(); mkdirs() }
    }

    /** A 3 x 3 ruled table (rules as lines), links on "Beta" (row 1), "Gamma" (row 2) and on the text below the table. */
    private fun fixture(circle: Boolean = false, slant: Boolean = false): File {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h))
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.setLineWidth(0.8f)
            ys.forEach { y -> cs.moveTo(xs.first(), h - y); cs.lineTo(xs.last(), h - y); cs.stroke() }
            xs.forEach { x -> cs.moveTo(x, h - ys.first()); cs.lineTo(x, h - ys.last()); cs.stroke() }
            grid.forEachIndexed { r, row -> row.forEachIndexed { c, s ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(xs[c] + 4f, h - (ys[r] + 14f)); cs.showText(s); cs.endText()
            } }
            if (circle) {
                // A small filled circle (four curves) in the cell "Closed": not a rule, must survive.
                val cx = 480f; val cy = h - (ys[2] + 10f); val r = 4f; val k = 0.5523f * r
                cs.setNonStrokingColor(200, 0, 0)
                cs.moveTo(cx + r, cy)
                cs.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r); cs.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
                cs.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r); cs.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
                cs.fill()
                cs.setNonStrokingColor(0, 0, 0)
            }
            if (slant) {
                // A slanted line from the cell "Beta" into "Open": neither a rule nor inside one cell.
                cs.moveTo(xs[1] + 60f, h - (ys[1] + 4f)); cs.lineTo(xs[2] + 60f, h - (ys[1] + 16f)); cs.stroke()
            }
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(50f, h - 230f); cs.showText("Read the terms"); cs.endText()
        }
        fun link(x: Float, baselineTop: Float, w: Float, uri: String) = PDAnnotationLink().apply {
            rectangle = PDRectangle(x, h - (baselineTop + 3f), w, 12f)
            action = PDActionURI().apply { this.uri = uri }
        }
        page.annotations = listOf(
            link(xs[1] + 4f, ys[1] + 14f, 22f, "https://example.org/l1"),
            link(xs[1] + 4f, ys[2] + 14f, 30f, "https://example.org/l2"),
            link(50f, 230f, 70f, "https://example.org/l3")
        )
        val file = File(dir, "table.pdf")
        doc.save(file); doc.close()
        return file
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }
    private fun lines(file: File) = PDDocument.load(file).use { PdfTextEditor.lines(it, 0) }
    private fun uris(file: File) = PDDocument.load(file).use { d -> d.getPage(0).annotations.filterIsInstance<PDAnnotationLink>().associate { (it.action as PDActionURI).uri to it.rectangle } }
    private fun hRules(file: File) = PDDocument.load(file).use { d -> FixedItemScanner.scan(d, 0).filterIsInstance<FixedItem.Rule>().filter { it.horizontal }.map { it.rect.centreY } }

    private fun cellBlock(m: DocModel, text: String): TextBlock = m.pages[0].tables.single().cellBlocks.first { it.text == text }

    private fun saved(input: File, m: DocModel, name: String): Pair<File, DocSaver.Report> {
        val out = File(dir, name)
        return out to DocSaver.saveTo(input, m, out, DocSaver.Options())
    }

    private val long = "Gamma plan with a much longer description that wraps over several lines inside its cell"

    @Test
    fun aRuledThreeByThreeTableIsFoundAsACellGrid() {
        val t = model(fixture()).pages[0].tables.single()
        assertEquals(3, t.rows); assertEquals(3, t.cols); assertTrue(t.ruled)
        assertEquals(9, t.cellBlocks.size)
        assertEquals(xs, t.colEdges.map { Math.round(it).toFloat() })
        assertEquals(ys, t.rowEdges.map { Math.round(it).toFloat() })
        assertEquals(grid, t.grid())
        assertTrue(t.cellBlocks.all { it.kind == BlockKind.CELL })
        assertEquals(9, t.cells.map { it.blockId }.distinct().size)
        // The cells are editable blocks of the page, in reading order, and the text below is a block of its own.
        assertEquals(10, model(fixture()).pages[0].editBlocks.size)
    }

    @Test
    fun aCellThatGrowsMakesItsRowTallerAndMovesTheRulesAndTheContentBelow() {
        val input = fixture()
        val m = model(input)
        val cell = cellBlock(m, "Beta")
        val edited = m.withBlock(0, cell.edited(listOf(cell.paragraphs.single().copy(runs = listOf(DocRun(long, cell.paragraphs.single().runs.first().style, "https://example.org/l1"))))))
        val before = lines(input)
        val (out, report) = saved(input, edited, "grown.pdf")
        assertTrue(report.stops.isEmpty())
        val after = lines(out)
        // The row below and the text below the table moved by the same amount; the rows above did not.
        val grew = after.first { it.text.startsWith("Ravi") }.baseline - before.first { it.text.startsWith("Ravi") }.baseline
        assertTrue("row grew by $grew", grew > 20f)
        assertEquals(grew, after.first { it.text.startsWith("Closed") }.baseline - before.first { it.text.startsWith("Closed") }.baseline, 0.5f)
        assertEquals(grew, after.first { it.text.startsWith("Read the terms") }.baseline - before.first { it.text.startsWith("Read the terms") }.baseline, 0.5f)
        assertEquals(before.first { it.text.startsWith("Asha") }.baseline, after.first { it.text.startsWith("Asha") }.baseline, 0.5f)
        // Rules: the top two stay, the lower two are at their new places; none is left at the old places.
        val rules = hRules(out).sorted()
        val at = rules.fold(emptyList<Float>()) { acc, y -> if (acc.isNotEmpty() && abs(acc.last() - y) < 1f) acc else acc + y }
        assertEquals(4, at.size)
        listOf(ys[0], ys[1], ys[2] + grew, ys[3] + grew).forEachIndexed { k, e -> assertEquals(e, at[k], 1f) }
        assertTrue(rules.none { abs(it - ys[2]) < 1f || abs(it - ys[3]) < 1f })
        // The old words are gone from the file, the new ones are in it.
        assertFalse(PdfByteScan.contains(out, "Beta"))
        assertTrue(PdfByteScan.contains(out, "wraps"))
        // Links: the one on the edited cell is the size of its words now, the others moved with their text.
        val links = uris(out)
        val old = uris(input)
        assertEquals(3, links.size)
        assertEquals(old.getValue("https://example.org/l2").lowerLeftY - grew, links.getValue("https://example.org/l2").lowerLeftY, 0.6f)
        assertEquals(old.getValue("https://example.org/l3").lowerLeftY - grew, links.getValue("https://example.org/l3").lowerLeftY, 0.6f)
        assertTrue(links.getValue("https://example.org/l1").width > old.getValue("https://example.org/l1").width)
    }

    @Test
    fun deletingTheTextOfALinkedCellRemovesTheLinkFromTheFile() {
        val input = fixture()
        val m = model(input)
        val cell = cellBlock(m, "Beta")
        val (out, report) = saved(input, m.withBlock(0, cell.edited(emptyList())), "emptied.pdf")
        assertEquals(1, report.linksDropped)
        assertEquals(setOf("https://example.org/l2", "https://example.org/l3"), uris(out).keys)
        assertFalse(PdfByteScan.contains(out, "Beta"))
        assertTrue(PdfByteScan.contains(out, "Gamma"))
    }

    @Test
    fun aCellEditedInTheEditorFollowsIntoTheTableText() {
        val m = model(fixture())
        val cell = cellBlock(m, "Open")
        val next = m.withBlock(0, cell.edited(listOf(cell.paragraphs.single().withText("Done"))))
        assertEquals("Done", next.pages[0].tables.single().grid()[1][2])
        assertEquals("Done", next.textBlock(0, cell.id)?.text)
        assertNotNull(next.changedBlocks(m).singleOrNull())
    }

    @Test
    fun aShapeInACellThatIsNotARuleSurvivesAndMovesWithItsRow() {
        val input = fixture(circle = true)
        val shapeBefore = PDDocument.load(input).use { d -> DocObjects.scan(d, 0).single { it.kind == DocObjects.Kind.PATH && !it.simple }.rect }
        val m = model(input)
        val cell = cellBlock(m, "Beta")
        val edited = m.withBlock(0, cell.edited(listOf(cell.paragraphs.single().withText(long))))
        val before = lines(input)
        val (out, report) = saved(input, edited, "shape.pdf")
        assertTrue(report.stops.isEmpty())
        val grew = lines(out).first { it.text.startsWith("Ravi") }.baseline - before.first { it.text.startsWith("Ravi") }.baseline
        assertTrue(grew > 20f)
        val shapeAfter = PDDocument.load(out).use { d -> DocObjects.scan(d, 0).single { it.kind == DocObjects.Kind.PATH && !it.simple }.rect }
        assertEquals(shapeBefore.centreY + grew, shapeAfter.centreY, 0.6f)
        assertEquals(shapeBefore.centreX, shapeAfter.centreX, 0.6f)
        assertTrue(hRules(out).any { abs(it - (ys[3] + grew)) < 1f })
    }

    @Test
    fun aSlantedDrawingAcrossCellsKeepsTheRowsButTheChangedCellIsStillSavedAndSaidPlainly() {
        val input = fixture(slant = true)
        val m = model(input)
        val cell = cellBlock(m, "Beta")
        val before = lines(input)
        val (out, report) = saved(input, m.withBlock(0, cell.edited(listOf(cell.paragraphs.single().withText(long)))), "slant.pdf")
        // Its own reason and its own words, not "would run past the bottom of the page".
        assertEquals(listOf(DocSaver.StopReason.TABLE_SHAPE), report.stops.map { it.reason })
        assertEquals(com.example.scanpro.R.string.doc_note_stop_table_shape, DocEditTool.stopRes(DocSaver.StopReason.TABLE_SHAPE))
        assertEquals(com.example.scanpro.R.string.doc_note_stop_table, DocEditTool.stopRes(DocSaver.StopReason.TABLE_OVERFLOW))
        assertTrue(context.getString(com.example.scanpro.R.string.doc_note_stop_table_shape, 1).contains("drawing"))
        // The rows did not grow and nothing below moved, but the cell holds the new words and none of the old.
        val after = lines(out)
        assertEquals(before.first { it.text.startsWith("Ravi") }.baseline, after.first { it.text.startsWith("Ravi") }.baseline, 0.5f)
        assertEquals(before.first { it.text.startsWith("Read the terms") }.baseline, after.first { it.text.startsWith("Read the terms") }.baseline, 0.5f)
        assertFalse(PdfByteScan.contains(out, "Beta"))
        assertTrue(PdfByteScan.contains(out, "wraps"))
        // The drawing is still there, where it was.
        val slants = { f: File -> PDDocument.load(f).use { d -> DocObjects.scan(d, 0).filter { it.kind == DocObjects.Kind.PATH && !it.simple }.map { it.rect } } }
        assertEquals(1, slants(out).size)
        assertEquals(slants(input).single().centreY, slants(out).single().centreY, 0.6f)
    }

    @Test
    fun wordsDeletedFromACellOfATableWithASlantedDrawingAreGoneFromTheFile() {
        val input = fixture(slant = true)
        val m = model(input)
        val (out, report) = saved(input, m.withBlock(0, cellBlock(m, "Beta").edited(emptyList())), "slantcut.pdf")
        assertTrue(report.stops.isEmpty())
        assertFalse(PdfByteScan.contains(out, "Beta"))
        assertTrue(PdfByteScan.contains(out, "Gamma"))
    }
}
