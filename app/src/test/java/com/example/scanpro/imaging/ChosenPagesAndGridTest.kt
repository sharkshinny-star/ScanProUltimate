package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationSquareCircle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceDictionary
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAppearanceStream
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4-c: Greyscale and Flatten change only the pages chosen, and N-up takes an explicit rows x columns grid (3 x 5 puts
 * 15 pages on a sheet in reading order).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ChosenPagesAndGridTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        dir = File(context.cacheDir, "chosen-pages-test").apply { deleteRecursively(); mkdirs() }
    }

    private fun textDoc(count: Int): PDDocument {
        val doc = PDDocument()
        for (i in 1..count) {
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, page).use {
                it.beginText(); it.setFont(PDType1Font.HELVETICA, 12f); it.newLineAtOffset(20f, 800f); it.showText("Page-$i"); it.endText()
            }
        }
        return doc
    }

    private fun textOf(doc: PDDocument, page: Int): String =
        PDFTextStripper().apply { startPage = page; endPage = page }.getText(doc).trim()

    private fun hasPicture(page: PDPage): Boolean =
        page.resources?.xObjectNames?.any { page.resources.getXObject(it) is PDImageXObject } == true

    @Test
    fun greyscaleOfChosenPagesLeavesTheOthersAsTheyWere() = runBlocking {
        textDoc(3).use { doc ->
            PdfCleanupTools.recolourChosenPages(
                doc, listOf(1), PdfCleanupTools.Recolour.GREY,
                pageSize = { 612f to 792f },
                draw = { _, target -> target.eraseColor(Color.rgb(220, 40, 30)) }
            )
            assertEquals("Page-1", textOf(doc, 1))
            assertEquals("", textOf(doc, 2))
            assertEquals("Page-3", textOf(doc, 3))
            assertTrue(hasPicture(doc.getPage(1)))
            assertFalse(hasPicture(doc.getPage(0)))
            assertEquals(PDRectangle(612f, 792f).width, doc.getPage(1).mediaBox.width, 0.01f)
            assertEquals(PDRectangle.A4.width, doc.getPage(2).mediaBox.width, 0.01f)
            // The picture really is grey: every channel equal.
            val picture = doc.getPage(1).resources.let { r -> r.xObjectNames.map { r.getXObject(it) }.filterIsInstance<PDImageXObject>().single() }
            val bitmap: Bitmap = picture.image
            val p = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            assertTrue("grey pixel", Math.abs(Color.red(p) - Color.green(p)) <= 2 && Math.abs(Color.green(p) - Color.blue(p)) <= 2)
        }
    }

    @Test
    fun invertOfChosenPagesDarkensOnlyThose() = runBlocking {
        textDoc(2).use { doc ->
            PdfCleanupTools.recolourChosenPages(
                doc, listOf(0), PdfCleanupTools.Recolour.INVERT,
                pageSize = { 300f to 400f },
                draw = { _, target -> target.eraseColor(Color.WHITE) }
            )
            assertEquals("", textOf(doc, 1))
            assertEquals("Page-2", textOf(doc, 2))
            val picture = doc.getPage(0).resources.let { r -> r.xObjectNames.map { r.getXObject(it) }.filterIsInstance<PDImageXObject>().single() }
            val bitmap = picture.image
            assertTrue("white paper turned dark", Color.red(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)) < 40)
        }
    }

    /** The page is redrawn upright and whole, so a turn or crop box set on the page tree must not be applied to it again. */
    @Test
    fun recolouredPageIgnoresTurnAndCropBoxOfThePageTree() = runBlocking {
        val file = File(dir, "inherited.pdf")
        textDoc(2).use { doc ->
            doc.documentCatalog.pages.cosObject.let {
                it.setInt(COSName.ROTATE, 90)
                it.setItem(COSName.CROP_BOX, PDRectangle(50f, 50f, 200f, 300f))
            }
            for (page in doc.pages) for (key in listOf(COSName.ROTATE, COSName.CROP_BOX)) page.cosObject.removeItem(key)
            assertEquals("the page takes the turn from the page tree", 90, doc.getPage(0).rotation)
            PdfCleanupTools.recolourChosenPages(
                doc, listOf(0), PdfCleanupTools.Recolour.GREY,
                pageSize = { 300f to 200f },
                draw = { _, target -> target.eraseColor(Color.WHITE) }
            )
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val page = doc.getPage(0)
            assertEquals(0, page.rotation)
            assertEquals(300f, page.mediaBox.width, 0.01f)
            assertEquals(page.mediaBox.toString(), page.cropBox.toString())
            // The page that was not chosen keeps both.
            assertEquals(90, doc.getPage(1).rotation)
            assertEquals(200f, doc.getPage(1).cropBox.width, 0.01f)
        }
    }

    private fun withSquareNote(doc: PDDocument, page: Int) {
        val note = PDAnnotationSquareCircle(PDAnnotationSquareCircle.SUB_TYPE_SQUARE)
        note.rectangle = PDRectangle(100f, 100f, 50f, 50f)
        val look = PDAppearanceStream(doc)
        look.bBox = PDRectangle(50f, 50f)
        PDPageContentStream(doc, look).use { it.addRect(0f, 0f, 50f, 50f); it.fill() }
        note.appearance = PDAppearanceDictionary().also { it.setNormalAppearance(look) }
        doc.getPage(page).annotations = doc.getPage(page).annotations + note
    }

    @Test
    fun flattenOfChosenPagesLeavesTheOtherPagesNotesAlone() {
        textDoc(3).use { doc ->
            for (i in 0..2) withSquareNote(doc, i)
            val count = PdfCleanupTools.flattenDocument(doc, setOf(1))
            assertEquals(1, count.annotations)
            assertEquals(1, doc.getPage(0).annotations.size)
            assertEquals(0, doc.getPage(1).annotations.size)
            assertEquals(1, doc.getPage(2).annotations.size)
        }
    }

    @Test
    fun flattenOfEveryPageStillFlattensAll() {
        textDoc(3).use { doc ->
            for (i in 0..2) withSquareNote(doc, i)
            val count = PdfCleanupTools.flattenDocument(doc)
            assertEquals(3, count.annotations)
            for (i in 0..2) assertEquals(0, doc.getPage(i).annotations.size)
        }
    }

    @Test
    fun flattenPreviewCountsDrawableThingsPerPage() {
        textDoc(3).use { doc ->
            withSquareNote(doc, 1)
            assertEquals(listOf(0, 1, 0), PdfCleanupTools.flattenPreview(doc).perPage)
        }
    }

    // ---- N-up rows x columns ----

    @Test
    fun threeByFiveIsAPortraitSheetWithFifteenCellsInReadingOrder() {
        val grid = PdfNupTools.NupGrid.of(3, 5)
        assertEquals(15, grid.perSheet)
        val (w, h) = PdfNupTools.sheetSize(grid, 595f, 842f)
        assertTrue(h > w)
        // Turned the other way, a 5 x 3 grid is landscape, whatever the first page's shape.
        val (w2, h2) = PdfNupTools.sheetSize(PdfNupTools.NupGrid.of(5, 3), 595f, 842f)
        assertTrue(w2 > h2)
        val cells = PdfNupTools.cells(grid, w, h)
        assertEquals(15, cells.size)
        // Row by row from the top: x grows along a row, then y drops to the next row.
        for (slot in 1 until 15) {
            if (slot % 3 != 0) assertTrue(cells[slot].x > cells[slot - 1].x && cells[slot].y == cells[slot - 1].y)
            else assertTrue(cells[slot].y < cells[slot - 1].y && cells[slot].x == cells[0].x)
        }
        assertEquals(3 to 5, PdfNupTools.resolve(grid, w, h))
    }

    @Test
    fun theOldCountMapsToTheAutomaticGrid() {
        for (n in PdfNupTools.PER_SHEET_CHOICES + 12) {
            val auto = PdfNupTools.NupGrid.automatic(n)
            assertFalse(auto.isExplicit)
            assertEquals(PdfNupTools.grid(n, 842f, 595f), PdfNupTools.resolve(auto, 842f, 595f))
            assertEquals(PdfNupTools.sheetSize(n, 595f, 842f), PdfNupTools.sheetSize(auto, 595f, 842f))
        }
        assertNull(PdfNupTools.NupGrid.ofOrNull(9, 2))
        assertNull(PdfNupTools.NupGrid.ofOrNull(5, 4))
        assertNull(PdfNupTools.NupGrid.ofOrNull(0, 2))
        assertEquals(16, PdfNupTools.NupGrid.ofOrNull(4, 4)?.perSheet)
    }

    @Test
    fun threeByFiveMakesFifteenPerSheetInOrder() = runBlocking {
        val source = File(dir, "src16.pdf")
        textDoc(16).use { it.save(source) }
        val out = File(dir, "nup35.pdf")
        val result = PdfNupTools.nup(context, Uri.fromFile(source), PdfNupTools.NupGrid.of(3, 5), out)
        assertEquals(2, result.pageCount)
        PDDocument.load(out).use { doc ->
            val sheet = doc.getPage(0).mediaBox
            val cells = PdfNupTools.cells(PdfNupTools.NupGrid.of(3, 5), sheet.width, sheet.height)
            val found = HashMap<String, Pair<Float, Float>>()
            val stripper = object : PDFTextStripper() {
                override fun writeString(text: String, positions: MutableList<TextPosition>) {
                    if (startPage == 1 && positions.isNotEmpty()) found[text.trim()] = positions.first().x to (sheet.height - positions.first().y)
                }
            }
            stripper.startPage = 1; stripper.endPage = 1
            stripper.getText(doc)
            assertEquals(15, found.size)
            for (page in 1..15) {
                val (x, y) = found.getValue("Page-$page")
                val cell = cells[page - 1]
                assertTrue("page $page x $x in ${cell.x}..${cell.x + cell.width}", x >= cell.x - 1f && x <= cell.x + cell.width + 1f)
                assertTrue("page $page y $y in ${cell.y}..${cell.y + cell.height}", y >= cell.y - 1f && y <= cell.y + cell.height + 1f)
            }
            assertTrue(textOf(doc, 2).contains("Page-16"))
        }
    }
}
