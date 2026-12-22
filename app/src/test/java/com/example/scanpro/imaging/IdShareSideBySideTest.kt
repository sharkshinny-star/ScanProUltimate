package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.util.StorageSpace
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The owner's ID card page (2026-12-22): front left, back right, once or twice on one white A4 page, nothing else on it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class IdShareSideBySideTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val defaultAvailability = StorageSpace.availableBytes
    private val defaultLayout = PdfExporter.writeStep
    private val card = 85.6f / 54f
    private val pair = IdShare.Sheet(IdShare.Layout.SIDE_BY_SIDE, IdShare.Size.FILL)

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "id-side-by-side").apply { deleteRecursively(); mkdirs() }
        // Robolectric's StatFs reports a full volume; these tests are not about the free-space check.
        StorageSpace.availableBytes = { Long.MAX_VALUE / 2 }
    }

    @After
    fun tearDown() {
        StorageSpace.availableBytes = defaultAvailability
        PdfExporter.writeStep = defaultLayout
    }

    private fun assertOnPage(placed: List<IdShare.Placed>) = placed.forEach {
        assertTrue("$it", it.rect.left >= 0f && it.rect.top >= 0f && it.rect.right <= 210.001f && it.rect.bottom <= 297.001f)
    }

    @Test
    fun theFrontIsLeftTheBackRightTheSameWidthCentredNearTheTop() {
        listOf(IdShare.Size.FILL, IdShare.Size.REAL).forEach { size ->
            val (front, back) = IdShare.place(pair.copy(size = size), listOf(card, card))
            assertEquals(front.rect.width, back.rect.width, 0.001f)
            assertEquals(front.rect.top, back.rect.top, 0.001f)
            assertTrue(front.side == 0 && back.side == 1 && front.rect.right < back.rect.left)
            assertEquals(IdShare.PAIR_GAP_MM, back.rect.left - front.rect.right, 0.001f)
            assertEquals("centred", front.rect.left, 210f - back.rect.right, 0.001f)
            assertEquals(297f * 0.04f, front.rect.top, 0.01f)
            assertOnPage(listOf(front, back))
        }
        // Filling the width prints the card larger than it is; real size is 85.6 mm.
        assertEquals(IdShare.PAIR_MARGIN_MM, IdShare.place(pair, listOf(card, card))[0].rect.left, 0.001f)
        assertEquals(85.6f, IdShare.place(pair.copy(size = IdShare.Size.REAL), listOf(card, card))[0].rect.width, 0.01f)
        assertEquals(1, IdShare.pageCount(pair, 2))
        val (w, h) = IdShare.sideSizeMm(card, pair, 2)
        assertEquals(card, w / h, 0.001f)
        assertTrue(w > 85.6f)
    }

    @Test
    fun unequalShapesKeepTheirOwnAndTheShorterIsCentred() {
        val placed = IdShare.place(pair, listOf(1.6f, 1.4f))
        assertEquals(placed[0].rect.width, placed[1].rect.width, 0.001f)
        assertEquals((placed[0].rect.top + placed[0].rect.bottom) / 2, (placed[1].rect.top + placed[1].rect.bottom) / 2, 0.001f)
        val scale = IdShare.pxPerMm(IdShare.SIDE_BY_SIDE_DPI)
        listOf(1.6f, 1.4f).forEachIndexed { i, aspect ->
            val r = IdShare.toPx(placed[i].rect, scale)
            assertEquals(r.width() / aspect, r.height().toFloat(), 1f)
        }
    }

    @Test
    fun twoCopiesRepeatTheFirstRowExactlyAndLeaveItWhereItWas() {
        val one = IdShare.place(pair, listOf(card, card))
        val two = IdShare.place(pair.copy(copies = 2), listOf(card, card))
        assertEquals(4, two.size)
        assertEquals("the first row is in the same place", one, two.take(2))
        assertEquals(listOf(0, 1, 0, 1), two.map { it.side })
        assertEquals(listOf(0, 0, 1, 1), two.map { it.copy })
        for (i in 0..1) {
            assertEquals(two[i].rect.left, two[i + 2].rect.left, 0f)
            assertEquals(two[i].rect.width, two[i + 2].rect.width, 0f)
            assertEquals(two[i].rect.height, two[i + 2].rect.height, 0f)
        }
        assertEquals(297f * 0.58f, two[2].rect.top, 0.01f)
        assertEquals(two[1].rect.left - two[0].rect.right, two[3].rect.left - two[2].rect.right, 0f)
        assertTrue("clear space between the rows", two[2].rect.top - two[0].rect.bottom > 40f)
        assertOnPage(two)
        assertEquals(1, IdShare.pageCount(pair.copy(copies = 2), 2))
    }

    @Test
    fun uprightCardsShrinkTogetherInsteadOfOverlappingOrLeavingThePage() {
        listOf(listOf(0.63f, 0.63f), listOf(0.4f, 1.58f), listOf(0.2f, 0.2f)).forEach { aspects ->
            listOf(1, 2).forEach { copies ->
                val placed = IdShare.place(pair.copy(copies = copies), aspects)
                assertOnPage(placed)
                assertEquals("equal widths", 1, placed.map { it.rect.width }.toSet().size)
                assertEquals("centred", placed[0].rect.left, 210f - placed[1].rect.right, 0.01f)
                placed.forEach { assertEquals(aspects[it.side], it.rect.width / it.rect.height, 0.001f) }
                if (copies == 2) assertTrue(placed.filter { it.copy == 1 }.minOf { it.rect.top } - placed.filter { it.copy == 0 }.maxOf { it.rect.bottom } > 40f)
            }
        }
    }

    @Test
    fun aDraggedSideMovesInBothRowsAndStaysOnThePage() {
        val aspects = listOf(card, card)
        val sheet = IdShare.drag(pair.copy(copies = 2), aspects, 1, 0f, 1000f)
        val placed = IdShare.place(sheet, aspects)
        assertOnPage(placed)
        assertEquals("both rows move together", placed[3].rect.top - placed[1].rect.top, placed[2].rect.top - placed[0].rect.top, 0.001f)
        assertEquals(297f, placed[3].rect.bottom, 0.01f)
        assertTrue(placed[1].rect.bottom < placed[3].rect.top)
        assertEquals("the front stays", IdShare.place(pair, aspects)[0], placed[0])
    }

    @Test
    fun onlyAFrontAndABackGoSideBySide() {
        listOf(listOf(card), listOf(card, card, card)).forEach { aspects ->
            assertEquals(IdShare.place(pair.copy(layout = IdShare.Layout.ONE_PAGE), aspects), IdShare.place(pair.copy(copies = 2), aspects))
        }
        // The other layouts have no second row.
        assertEquals(2, IdShare.place(IdShare.Sheet(copies = 2), listOf(card, card)).size)
        assertEquals(2, IdShare.pageCount(IdShare.Sheet(IdShare.Layout.SEPARATE, copies = 2), 2))
    }

    private fun solid(color: Int, w: Int = 856, h: Int = 540): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    /** Every pixel of [page]: exactly the card's colour in its rectangle, exactly white everywhere else (no edge, text or shadow). */
    private fun assertOnlyCards(page: Bitmap, rects: List<Pair<Rect, Int>>) {
        val row = IntArray(page.width)
        for (y in 0 until page.height) {
            page.getPixels(row, 0, page.width, 0, y, page.width, 1)
            for (x in row.indices) {
                val wanted = rects.firstOrNull { it.first.contains(x, y) }?.second ?: Color.WHITE
                if (row[x] != wanted) throw AssertionError("pixel $x,$y is ${Integer.toHexString(row[x])}, wanted ${Integer.toHexString(wanted)}")
            }
        }
    }

    @Test
    fun thePageIsWhiteWithTheTwoCardPicturesAndNothingElse() {
        val page = IdShare.renderPages(listOf(solid(Color.RED), solid(Color.BLUE)), pair, 100f).single()
        assertEquals(IdShare.pagePixels(100f), page.width to page.height)
        val rects = IdShare.place(pair, listOf(856f / 540, 856f / 540)).map { IdShare.toPx(it.rect, IdShare.pxPerMm(100f)) }
        assertTrue(rects[0].right < rects[1].left && rects[0].top == rects[1].top && rects[0].width() == rects[1].width())
        assertOnlyCards(page, listOf(rects[0] to Color.RED, rects[1] to Color.BLUE))
        listOf(0 to 0, page.width - 1 to 0, 0 to page.height - 1, (rects[0].right + rects[1].left) / 2 to rects[0].centerY(), page.width / 2 to rects[0].bottom + 40)
            .forEach { (x, y) -> assertEquals(Color.WHITE, page.getPixel(x, y)) }
    }

    @Test
    fun twoCopiesAreFourPicturesInTwoIdenticalRows() {
        // Also upright cards, which are made smaller to fit.
        listOf(856 to 540, 540 to 856).forEach { (w, h) ->
            val sheet = pair.copy(copies = 2)
            // A picture that differs from place to place, so "the same row" means the same picture and not only the same colour.
            val front = solid(Color.RED, w, h).apply { for (x in 0 until w / 3) for (y in 0 until h / 3) setPixel(x, y, Color.GREEN) }
            val page = IdShare.renderPages(listOf(front, solid(Color.BLUE, w, h)), sheet, IdShare.SAVE_DPI).single()
            val rects = IdShare.place(sheet, listOf(w.toFloat() / h, w.toFloat() / h)).map { IdShare.toPx(it.rect, IdShare.pxPerMm(IdShare.SAVE_DPI)) }
            assertEquals(1, rects.map { it.width() to it.height() }.toSet().size)
            assertTrue(rects.all { it.left >= 0 && it.right <= page.width && it.bottom <= page.height } && rects[0].bottom < rects[2].top)
            fun rowPixels(top: Int, height: Int) = IntArray(page.width * height).also { page.getPixels(it, 0, page.width, 0, top, page.width, height) }
            assertTrue("rows identical", rowPixels(rects[0].top, rects[0].height()).contentEquals(rowPixels(rects[2].top, rects[2].height())))
            assertEquals(Color.GREEN, page.getPixel(rects[2].left + 5, rects[2].top + 5))
            assertEquals(Color.RED, page.getPixel(rects[2].right - 5, rects[2].bottom - 5))
            assertEquals(Color.BLUE, page.getPixel(rects[3].centerX(), rects[3].centerY()))
            // White between the rows and under the last.
            for (range in listOf(0 until rects[0].top, rects[0].bottom until rects[2].top, rects[2].bottom until page.height)) {
                assertTrue(rowPixels(range.first, range.last - range.first + 1).all { it == Color.WHITE })
            }
        }
    }

    @Test
    fun theOtherLayoutsKeepTheirHairlineUnlessTheScanTurnsItOff() {
        val sides = listOf(solid(Color.WHITE), solid(Color.WHITE))
        fun ink(sheet: IdShare.Sheet): Int {
            val page = IdShare.renderPages(sides, sheet, 60f).first()
            return IntArray(page.width * page.height).also { page.getPixels(it, 0, page.width, 0, 0, page.width, page.height) }.count { it != Color.WHITE }
        }
        assertTrue(ink(IdShare.Sheet()) > 0)
        assertEquals(0, ink(IdShare.Sheet(edges = false)))
        assertEquals(0, ink(pair))
        assertEquals(0, ink(pair.copy(copies = 2)))
    }

    /** The ID copy share: what is covered on a side is covered in both rows, and only there; the watermark is on request. */
    @Test
    fun coveredNumbersAreCoveredInEveryCopyAndTheWatermarkOnlyWhenAsked() {
        val sheet = pair.copy(copies = 2)
        val sides = listOf(solid(Color.RED), solid(Color.BLUE))
        val masks = listOf(listOf(IdShare.Box(0.4f, 0.4f, 0.6f, 0.6f)), emptyList())
        val rects = IdShare.place(sheet, listOf(856f / 540, 856f / 540)).map { IdShare.toPx(it.rect, IdShare.pxPerMm(100f)) }
        val page = IdShare.renderPages(sides, sheet, 100f, masks).single()
        assertEquals(listOf(Color.BLACK, Color.BLUE, Color.BLACK, Color.BLUE), rects.map { page.getPixel(it.centerX(), it.centerY()) })
        fun ink(bitmap: Bitmap) = IntArray(bitmap.width * 200).also { bitmap.getPixels(it, 0, bitmap.width, 0, rects[0].bottom + 20, bitmap.width, 200) }.count { it != Color.WHITE }
        assertEquals(0, ink(page))
        assertTrue(ink(IdShare.renderPages(sides, sheet, 100f, masks, "Copy").single()) > 0)
    }

    private fun imageOf(doc: PDDocument): Bitmap {
        val image = doc.getPage(0).resources.let { res -> res.xObjectNames.map(res::getXObject).filterIsInstance<PDImageXObject>().single() }
        val jpeg = image.cosObject.createRawInputStream().use { it.readBytes() }
        return BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
    }

    private fun assertRedLeftBlueRight(picture: Bitmap, sheet: IdShare.Sheet) {
        val scale = picture.width / IdShare.PAGE_WIDTH_MM
        IdShare.place(sheet, listOf(856f / 540, 856f / 540)).forEach { p ->
            val pixel = picture.getPixel(((p.rect.left + p.rect.width / 2) * scale).toInt(), ((p.rect.top + p.rect.height / 2) * scale).toInt())
            if (p.side == 0) assertTrue(Integer.toHexString(pixel), Color.red(pixel) > 200 && Color.blue(pixel) < 60)
            else assertTrue(Integer.toHexString(pixel), Color.blue(pixel) > 200 && Color.red(pixel) < 60)
        }
        val low = picture.getPixel(picture.width / 2, picture.height - 10)
        assertTrue(Color.red(low) > 250 && Color.green(low) > 250 && Color.blue(low) > 250)
    }

    /**
     * The scanner's composite, saved as a page of a document and exported as every document is. android.graphics.pdf does
     * not run under Robolectric, so the page frame is stood in for by PDFBox (as in PdfExportStorageTest); the picture
     * and everything after it are the real exporter's.
     */
    @Test
    fun theExportedPdfOfTheComposedPageHasOnePageWithBothSides() {
        PdfExporter.writeStep = { pages, destination, _, _, _, _, _, _, jpegDir, _, _ ->
            PDDocument().use { doc ->
                pages.forEach { _ -> doc.addPage(PDPage(PDRectangle.A4)) }
                doc.save(destination)
            }
            pages.mapIndexed { i, page ->
                PdfExporter.PageImage(i, File(page.imagePath).copyTo(File(jpegDir, "page_$i.jpg"), overwrite = true), 18f, 18f, 559f, 806f, 842)
            }
        }
        listOf(1, 2).forEach { copies ->
            val sheet = pair.copy(copies = copies, edges = false)
            val composite = File(dir, "id_$copies.jpg")
            IdShare.writeJpegs(IdShare.renderPages(listOf(solid(Color.RED), solid(Color.BLUE)), sheet, IdShare.scanDpi(sheet, 2)), listOf(composite))
            val pdf = File(dir, "id_$copies.pdf")
            val page = ScanPage(id = "p", documentId = "d", position = 0, sourcePath = composite.path, imagePath = composite.path)
            PdfExporter.export(listOf(page), pdf, PdfQuality.HIGH, PdfPageSize.A4, searchable = false, pageNumbers = false)
            PDDocument.load(pdf).use { doc ->
                assertEquals(1, doc.numberOfPages)
                assertEquals("", PDFTextStripper().getText(doc).trim())
                assertRedLeftBlueRight(imageOf(doc), sheet)
            }
        }
    }

    /** "ID copy" of a saved two-page document: side by side is one PDF page, with nothing on it that was not asked for. */
    @Test
    fun theSharedCopyIsOnePageToo() {
        val sides = listOf(Color.RED, Color.BLUE).mapIndexed { i, color ->
            File(dir, "side$i.jpg").also { file -> file.outputStream().use { solid(color).compress(Bitmap.CompressFormat.JPEG, 95, it) } }.path
        }
        val sheet = pair.copy(copies = 2)
        val pdf = File(dir, "copy.pdf")
        IdShare.export(sides, IdShare.Request(sheet), pdf)
        PDDocument.load(pdf).use { doc ->
            assertEquals(1, doc.numberOfPages)
            assertFalse(PDFTextStripper().getText(doc).trim().isNotEmpty())
            assertRedLeftBlueRight(imageOf(doc), sheet)
        }
    }
}
