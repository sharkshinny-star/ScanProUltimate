package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1040: the quicker reading and saving of big tables and long documents must give what the plain way gave. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class CrowdedPagesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "crowdedpages").apply { deleteRecursively(); mkdirs() }
    }

    // Clear of the page's top and bottom 8 %, where a line that every page has is read as its header or footer.
    private val TOP = 715f
    private val ROW = 16f
    private val rows = 40
    private val cols = 8
    private fun word(page: Int, r: Int, c: Int) = "p${page}r${r}c$c"

    /** Ruled tables of 40 x 8 cells, one a page; the last column set right. */
    private fun tables(pages: Int): File = File(dir, "t$pages.pdf").also { file ->
        PDDocument().use { doc ->
            repeat(pages) { n ->
                val page = PDPage(); doc.addPage(page)
                PDPageContentStream(doc, page).use { c ->
                    c.setLineWidth(0.5f)
                    for (r in 0..rows) { c.moveTo(30f, TOP - r * ROW); c.lineTo(590f, TOP - r * ROW); c.stroke() }
                    for (k in 0..cols) { c.moveTo(30f + k * 70f, TOP); c.lineTo(30f + k * 70f, TOP - rows * ROW); c.stroke() }
                    for (r in 0 until rows) for (k in 0 until cols) {
                        val w = word(n, r, k); val x = 30f + k * 70f
                        val at = if (k == cols - 1) x + 66f - PDType1Font.HELVETICA.getStringWidth(w) / 1000f * 8f else x + 4f
                        c.beginText(); c.setFont(PDType1Font.HELVETICA, 8f); c.newLineAtOffset(at, TOP - r * ROW - 12f); c.showText(w); c.endText()
                    }
                }
            }
            doc.save(file)
        }
    }

    private fun read(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }
    private fun changed(b: TextBlock, text: String) = b.edited(listOf(b.paragraphs.first().copy(runs = listOf(DocRun(text, b.paragraphs.first().runs.first().style)))))

    @Test fun everyWordOfABigTableIsInItsOwnCell() {
        val table = read(tables(1)).pages[0].tables.single()
        assertEquals(rows to cols, table.rows to table.cols)
        assertEquals(List(rows) { r -> List(cols) { c -> word(0, r, c) } }, table.grid())
        assertTrue((0 until rows).all { table.cell(it, 0)!!.align == DocAlign.LEFT && table.cell(it, cols - 1)!!.align == DocAlign.RIGHT })
    }

    @Test fun cellsPutInTogetherAreTheSameAsOneByOne() {
        val page = read(tables(1)).pages[0]
        val table = page.tables.single()
        val new = table.cellBlocks.filterIndexed { i, _ -> i % 3 == 0 }.map { changed(it, "new ${it.id}") }
        assertEquals(new.fold(table) { t, b -> t.withCellBlock(b) }, table.withCellBlocks(new))
        for (b in page.editBlocks) assertSame(b, page.editBlock(b.id))
        assertEquals(null, page.editBlock(-7))
    }

    @Test fun changesOnSeveralPagesLandOnTheirOwnPage() = runBlocking {
        val input = tables(3)
        val original = read(input)
        // One cell on the first page and one on the last; the middle page is left alone.
        val model = original.copy(pages = original.pages.map { page ->
            if (page.index == 1) page
            else page.copy(blocks = page.blocks.map { b ->
                if (b is DocTable) b.withCellBlocks(listOf(changed(b.cellBlocks.first { it.text == word(page.index, 5, 2) }, "here${page.index}"))) else b
            })
        })
        val out = File(dir, "out.pdf")
        DocSaver.saveTo(input, model, out, DocSaver.Options(), original)
        val saved = read(out)
        for (n in 0 until 3) assertEquals(
            List(rows) { r -> List(cols) { c -> if (n != 1 && r == 5 && c == 2) "here$n" else word(n, r, c) } }, saved.pages[n].tables.single().grid()
        )
    }
}
