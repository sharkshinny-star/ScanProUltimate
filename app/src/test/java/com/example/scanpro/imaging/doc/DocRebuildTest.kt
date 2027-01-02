package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1036, F1037: what is put in a page (a table, a picture, an empty page) and rows and columns added and taken out, in the saved PDF. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocRebuildTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val h = 842f
    private val xs = listOf(50f, 200f, 350f, 500f)
    private val ys = listOf(120f, 140f, 160f, 180f)
    private val grid = listOf(listOf("Name", "Plan", "Status"), listOf("Asha", "Beta", "Open"), listOf("Ravi", "Gamma", "Closed"))
    private val editor = DocExtractor.Options(emptyTables = true)

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docrebuild").apply { deleteRecursively(); mkdirs() }
    }

    private enum class Lines { LONG, BOXES, CLIPPED }

    /** A heading, a table with a shaded first row drawn in one of three ways, and a line under it. [turn]: the page is turned. */
    private fun fixture(lines: Lines = Lines.LONG, turn: Int = 0, merged: Boolean = false, low: Float = 0f): File {
        val doc = PDDocument()
        val page = PDPage(if (turn % 180 == 0) PDRectangle(595f, h) else PDRectangle(h, 595f)).apply { rotation = turn }
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            when (turn) { 90 -> cs.transform(com.tom_roush.pdfbox.util.Matrix(0f, 1f, -1f, 0f, h, 0f)); else -> Unit }
            fun words(x: Float, y: Float, s: String) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 10f); cs.newLineAtOffset(x, h - y - low); cs.showText(s); cs.endText() }
            words(50f, 80f, "Our customers")
            fun shade(x0: Float, x1: Float) { cs.setNonStrokingColor(210, 225, 250); cs.addRect(x0, h - ys[1] - low, x1 - x0, 20f); cs.fill(); cs.setNonStrokingColor(0, 0, 0) }
            cs.setLineWidth(0.8f)
            if (lines == Lines.LONG) {
                shade(xs.first(), xs.last())
                ys.forEachIndexed { k, y -> if (!(merged && k == 1)) { cs.moveTo(xs.first(), h - y - low); cs.lineTo(xs.last(), h - y - low); cs.stroke() } else { cs.moveTo(xs[1], h - y - low); cs.lineTo(xs.last(), h - y - low); cs.stroke() } }
                xs.forEach { x -> cs.moveTo(x, h - ys.first() - low); cs.lineTo(x, h - ys.last() - low); cs.stroke() }
            } else for (c in 0..2) shade(xs[c], xs[c + 1])
            grid.forEachIndexed { r, row -> row.forEachIndexed { c, s ->
                if (lines == Lines.BOXES) { cs.addRect(xs[c], h - ys[r + 1] - low, xs[c + 1] - xs[c], 20f); cs.stroke() }
                if (lines == Lines.CLIPPED) {
                    cs.addRect(xs[c], h - ys[r + 1] - low, xs[c + 1] - xs[c], 20f); cs.stroke()
                    cs.saveGraphicsState(); cs.addRect(xs[c] + 1f, h - ys[r + 1] - low + 1f, xs[c + 1] - xs[c] - 2f, 18f); cs.clip()
                }
                if (!(merged && r == 1 && c == 0)) words(xs[c] + 4f, ys[r] + 14f, s)
                if (lines == Lines.CLIPPED) cs.restoreGraphicsState()
            } }
            words(50f, 230f, "Read the terms")
        }
        return File(dir, "in_${lines}_$turn.pdf").also { f -> doc.use { it.save(f) } }
    }

    private fun read(file: File) = PDDocument.load(file).use { DocExtractor.extract(it, editor) }

    private fun save(file: File, name: String, change: (DocModel) -> DocModel): Triple<DocSaver.Report, DocModel, File> {
        val before = read(file)
        val out = File(dir, "$name.pdf")
        val report = DocSaver.saveTo(file, change(before), out, original = before)
        shot(out, name)
        return Triple(report, read(out), out)
    }

    /** The pages as pictures, for a person to look at, when asked for. */
    private fun shot(file: File, name: String) {
        val to = System.getenv("SCANPRO_SHOTS") ?: return
        PDDocument.load(file).use { doc ->
            for (i in 0 until doc.numberOfPages) File(to, "rebuild_${name}_$i.png").outputStream().use { PDFRenderer(doc).renderImage(i, 1.2f).compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private fun DocModel.changing(op: TableOp, at: Int): DocModel { val t = pages[0].tables.single(); return withBlock(0, t.copy(change = TableChange(op, at))) }
    private fun top(m: DocModel, words: String) = m.pages.firstNotNullOf { p -> p.blocks.firstOrNull { it is TextBlock && it.text == words } }.region.top

    @Test fun aRowIsAddedUnderAnyOther() {
        for (lines in Lines.entries) for (at in 0..2) {
            val file = fixture(lines)
            val (report, now) = save(file, "row_${lines}_$at") { it.changing(TableOp.ADD_ROW, at) }.let { it.first to it.second }
            val t = now.pages[0].tables.single()
            assertEquals("$lines $at", grid.toMutableList().also { it.add(at + 1, listOf("", "", "")) }, t.grid())
            assertNull(report.refused)
            assertEquals("the line under it goes down by the new row", top(read(file), "Read the terms") + t.region.height - 60f, top(now, "Read the terms"), 1f)
            val cell = t.cells.single { it.row == at + 1 && it.col == 0 }
            val land = report.landing!!
            assertTrue("it lands in the new row", land.page == 0 && land.y > t.rowEdges[at + 1] && land.y < t.rowEdges[at + 2] && land.x < t.colEdges[1] && cell.blockId >= 0)
        }
    }

    @Test fun aRowIsTakenOut() {
        for (lines in Lines.entries) for (at in 0..2) {
            val file = fixture(lines)
            val (report, now) = save(file, "rowout_${lines}_$at") { it.changing(TableOp.DELETE_ROW, at) }.let { it.first to it.second }
            assertEquals("$lines $at", grid.filterIndexed { r, _ -> r != at }, now.pages[0].tables.single().grid())
            assertEquals(top(read(file), "Read the terms") - 20f, top(now, "Read the terms"), 1f)
            assertNull(report.refused)
        }
    }

    @Test fun aColumnIsAddedAndTheTableKeepsItsWidth() {
        for (lines in Lines.entries) for (at in 0..2) {
            val (report, now) = save(fixture(lines), "col_${lines}_$at") { it.changing(TableOp.ADD_COLUMN, at) }.let { it.first to it.second }
            val t = now.pages[0].tables.single()
            assertEquals("$lines $at", grid.map { it.toMutableList().apply { add(at + 1, "") } }, t.grid())
            assertEquals(50f, t.region.left, 1f); assertEquals(500f, t.region.right, 1f)
            assertNull(report.refused)
            assertTrue(report.landing!!.x > t.colEdges[at + 1] && report.landing!!.x < t.colEdges[at + 2])
            for (c in t.cells.filter { it.text.isNotEmpty() }) {
                val b = t.cellBlocks.single { it.id == c.blockId }
                assertTrue("${c.text} is inside its cell", b.region.left >= t.colEdges[c.col] && b.region.right <= t.colEdges[c.col + 1] + 0.5f)
            }
        }
    }

    @Test fun aColumnIsTakenOut() {
        for (lines in Lines.entries) for (at in 0..2) {
            val (report, now) = save(fixture(lines), "colout_${lines}_$at") { it.changing(TableOp.DELETE_COLUMN, at) }.let { it.first to it.second }
            val t = now.pages[0].tables.single()
            assertEquals("$lines $at", grid.map { it.filterIndexed { c, _ -> c != at } }, t.grid())
            assertEquals(50f, t.region.left, 1f); assertEquals(500f, t.region.right, 1f)
            assertNull(report.refused)
        }
    }

    @Test fun aTableIsTakenOutAndTheTextClosesUp() {
        for (lines in Lines.entries) {
            val (_, now, out) = save(fixture(lines), "out_$lines") { it.changing(TableOp.DELETE_TABLE, 0) }
            val words = PDDocument.load(out).use { PdfTextEditor.lines(it, 0) }
            assertEquals(listOf("Our customers", "Read the terms"), words.map { it.text })
            assertEquals(0, now.pages[0].tables.size)
            PDDocument.load(out).use { doc -> assertTrue("nothing of its lines is left", FixedItemScanner.scan(doc, 0, false).none { it is FixedItem.Rule || it is FixedItem.Fill }) }
            assertEquals("as far down as the table was", ys.first() + 8f, words.last().baseline, 4f)
        }
    }

    @Test fun onATurnedPageToo() {
        val file = fixture(turn = 90)
        assertEquals(grid, read(file).pages[0].tables.single().grid())
        assertEquals(4, save(file, "turned_row") { it.changing(TableOp.ADD_ROW, 1) }.second.pages[0].tables.single().rows)
        assertEquals(4, save(file, "turned_col") { it.changing(TableOp.ADD_COLUMN, 1) }.second.pages[0].tables.single().cols)
        assertEquals(2, save(file, "turned_colout") { it.changing(TableOp.DELETE_COLUMN, 1) }.second.pages[0].tables.single().cols)
    }

    @Test fun aMergedCellInTheWayIsLeftAsItIs() {
        val file = fixture(merged = true)
        val before = read(file)
        assertTrue(before.pages[0].tables.single().cells.any { it.rowSpan == 2 })
        val (report, now) = save(file, "merged") { it.changing(TableOp.DELETE_ROW, 1) }.let { it.first to it.second }
        assertEquals(DocSaver.StopReason.TABLE_SHAPE, report.refused)
        assertEquals(before.pages[0].tables.single().grid(), now.pages[0].tables.single().grid())
        // A row under the second one crosses nothing; one between the two halves of the merged cell leaves that whole.
        assertEquals(4, save(file, "merged_row") { it.changing(TableOp.ADD_ROW, 0) }.second.pages[0].tables.single().rows)
    }

    @Test fun aRowWithNoRoomLeftOnThePageIsRefused() {
        // There is room for two more rows above the page's edge, and not for a third (F1066).
        val (first, _) = save(fixture(low = 600f), "low1") { it.changing(TableOp.ADD_ROW, 1) }.let { it.first to it.second }
        val (second, one) = save(File(dir, "low1.pdf"), "low2") { it.changing(TableOp.ADD_ROW, 1) }.let { it.first to it.second }
        assertEquals(null, first.refused); assertEquals(null, second.refused); assertEquals(5, one.pages[0].tables.single().rows)
        val (report, now) = save(File(dir, "low2.pdf"), "low") { it.changing(TableOp.ADD_ROW, 1) }.let { it.first to it.second }
        assertEquals(DocSaver.StopReason.TABLE_OVERFLOW, report.refused)
        assertEquals(one.pages[0].tables.single().grid(), now.pages[0].tables.single().grid())
    }

    /** A page of lines of text [n] long, a new table after line [at]. */
    private fun withTable(n: Int, at: Int, rows: Int = 3, cols: Int = 4): Pair<DocSaver.Report, DocModel> {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            for (k in 0 until n) { cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 11f); cs.newLineAtOffset(72f, h - 84f - k * 24f); cs.showText("Paragraph ${k + 1} of the letter, which says something short and then ends here."); cs.endText() }
        }
        val file = File(dir, "letter_$n.pdf"); doc.use { it.save(file) }
        val (report, now) = save(file, "table_${n}_$at") { m ->
            val k0 = m.pages[0].textBlocks.first { "Paragraph ${at + 1} " in it.text }
            val k = k0.paragraphs.indexOfFirst { "Paragraph ${at + 1} " in it.text }
            val p = k0.paragraphs[k]
            m.withBlock(0, k0.edited(k0.paragraphs.take(k + 1) + p.unplaced().copy(runs = listOf(DocRun("", p.runs.first().style)), grid = NewGrid(rows, cols)) + k0.paragraphs.drop(k + 1)))
        }.let { it.first to it.second }
        return report to now
    }

    @Test fun aNewTableComesUnderTheLineAndWhatFollowsGoesDown() {
        val (report, now) = withTable(6, 2)
        val t = now.pages[0].tables.single()
        assertEquals(3, t.rows); assertEquals(4, t.cols)
        assertTrue("every cell can be typed in", t.cells.all { it.blockId >= 0 } && t.cellBlocks.size == 12)
        val lines = now.pages[0].textBlocks.flatMap { b -> b.paragraphs.map { it.text to it.region } }
        assertEquals(6, lines.size)
        val above = lines.single { "Paragraph 3 " in it.first }.second; val below = lines.single { "Paragraph 4 " in it.first }.second
        assertTrue("$above ${t.region} $below", above.bottom < t.region.top && below.top > t.region.bottom && below.top - t.region.bottom < 24f)
        assertTrue(report.landing!!.let { it.page == 0 && it.x < t.colEdges[1] && it.y < t.rowEdges[1] && it.y > t.rowEdges[0] })
    }

    @Test fun aNewTableWithNoRoomGoesToTheNextPageWhole() {
        val (report, now) = withTable(29, 28, rows = 6)
        assertEquals(2, now.pages.size)
        assertEquals(6, now.pages[1].tables.single().rows)
        assertEquals(1, report.landing!!.page)
    }

    /** Words typed in the cells of a table that is still empty but for them are saved in those cells. */
    @Test fun anEmptyTableCanBeFilledCellByCell() {
        withTable(6, 2)
        val file = File(dir, "table_6_2.pdf")
        val (_, now) = save(file, "filled") { m ->
            val t = m.pages[0].tables.single()
            val b = t.cellBlocks.single { it.id == t.cell(1, 1)!!.blockId }
            m.withBlock(0, b.edited(listOf(b.paragraphs.single().withText("Rice"))))
        }.let { it.first to it.second }
        assertEquals("Rice", now.pages[0].tables.single().grid()[1][1])
    }

    @Test fun anEmptyPageComesAfterTheOneAsked() {
        val file = DocR2Fixtures.article(dir)
        val (report, now) = save(file, "blank") { m -> m.copy(pages = m.pages.map { if (it.index == 0) it.copy(blanksAfter = 1) else it }) }.let { it.first to it.second }
        val before = read(file)
        assertEquals(before.pages.size + 1, now.pages.size)
        assertEquals(PageKind.EMPTY, now.pages[1].kind)
        assertEquals(before.pages[0].width to before.pages[0].height, now.pages[1].width to now.pages[1].height)
        assertEquals(1, report.landing!!.page)
        assertEquals("the others are known already", before.pages.indices.associateBy { if (it == 0) 0 else it + 1 }, report.untouched)
        PDDocument.load(File(dir, "blank.pdf")).use { doc ->
            val known = report.untouched.mapValues { (to, from) -> before.pages[from].copy(index = to) }
            assertEquals(now.pages.map { it.blocks.size }, DocExtractor.extractRest(doc, known, editor).pages.map { it.blocks.size })
        }
    }

    @Test fun aPictureIsPutWhereAsked() {
        val picture = File(dir, "p.jpg").apply { writeBytes(DocFixtures.jpeg()!!) }
        val at = DocRect(100f, 400f, 300f, 500f)
        for (turn in listOf(0, 90)) {
            val (report, now) = save(fixture(turn = turn), "picture_$turn") { it.withNewImage(0, DocImage(DocImage.NEW, at, replacement = picture.path)) }.let { it.first to it.second }
            assertEquals(1, report.imagesChanged); assertEquals(emptyList<Int>(), report.imagesFailed)
            val image = now.pages[0].images.single()
            assertNull(image.lock)
            for ((a, b) in listOf(at.left to image.rect.left, at.top to image.rect.top, at.right to image.rect.right, at.bottom to image.rect.bottom)) assertTrue("$turn: $image", abs(a - b) < 0.6f)
            assertNotNull(now.pages[0].tables.single())
        }
    }
}
