package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.util.StorageSpace
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end runs of tool engines whose success path no other test exercised (TOOLS-E2E-4): each test builds a real
 * input, runs the engine function the tool screen calls and opens the output to check what the user would get.
 * Straighten, Fill scan, Crop image and File info already have such tests (PdfStraightenToolsTest,
 * PdfFillScanToolsTest, ImageToolsEngineTest, PdfMetadataEngineTest).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ToolEnginesEndToEndTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val defaultAvailability = StorageSpace.availableBytes
    private val defaultLayout = PdfExporter.writeStep

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        // Robolectric's volume reports no free space; the export's space check is tested in PdfExportStorageTest.
        StorageSpace.availableBytes = { Long.MAX_VALUE / 2 }
        dir = File(context.cacheDir, "tool-engines-e2e").apply { deleteRecursively(); mkdirs() }
    }

    @After
    fun tearDown() {
        StorageSpace.availableBytes = defaultAvailability
        PdfExporter.writeStep = defaultLayout
    }

    @Test
    fun extractAndOrganiseSayWhenChosenPagesWereSkipped() = runBlocking<Unit> {
        // G1: pages that are not in the file were skipped without a word; the result now says so.
        com.example.scanpro.core.text.AppStrings.init(context)
        val source = pdf("three.pdf", listOf(100f, 200f, 300f))
        val extracted = PdfToolsEngine.extractPages(context, source, listOf(0, 9, 12), File(dir, "ex.pdf"))
        assertEquals(1, extracted.pageCount)
        org.junit.Assert.assertTrue(extracted.message, extracted.message.contains("2 chosen pages were not in this file"))
        val organised = PdfToolsEngine.organizePages(context, source, listOf(PageSpec(1), PageSpec(8)), File(dir, "org.pdf"))
        org.junit.Assert.assertTrue(organised.message, organised.message.contains("1 chosen page was not in this file"))
        val clean = PdfToolsEngine.extractPages(context, source, listOf(0, 1), File(dir, "ok.pdf"))
        org.junit.Assert.assertFalse(clean.message, clean.message.contains("not in this file"))
    }

    @Test
    fun organiseWithNoPagesKeptMakesNoEmptyPdf() = runBlocking<Unit> {
        // Audit test gap: deleting every page must be refused, never written as an empty PDF.
        val source = pdf("two.pdf", listOf(100f, 200f))
        val out = File(dir, "none.pdf")
        try {
            PdfToolsEngine.organizePages(context, source, emptyList(), out)
            org.junit.Assert.fail("An empty page list should be refused")
        } catch (expected: com.example.scanpro.core.text.UserFacingException) {
            org.junit.Assert.assertFalse(out.exists())
        }
    }

    @Test
    fun organiseWithOnlyMissingPagesMakesNoEmptyPdf() = runBlocking<Unit> {
        val source = pdf("two.pdf", listOf(100f, 200f))
        val out = File(dir, "missing.pdf")
        try {
            PdfToolsEngine.organizePages(context, source, listOf(PageSpec(7), PageSpec(9)), out)
            org.junit.Assert.fail("Pages that do not exist should leave nothing to write")
        } catch (expected: com.example.scanpro.core.text.UserFacingException) {
            org.junit.Assert.assertFalse(out.exists())
        }
    }

    @Test
    fun organiseReordersDropsAndTurnsPages() = runBlocking<Unit> {
        // Page widths 100, 200, 300 tell the pages apart in the output.
        val source = pdf("three.pdf", listOf(100f, 200f, 300f))
        val out = File(dir, "organised.pdf")
        val result = PdfToolsEngine.organizePages(
            context, source, listOf(PageSpec(2), PageSpec(0, rotationDegrees = 90)), out
        )
        assertEquals(2, result.pageCount)
        PDDocument.load(out).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals(300f, doc.getPage(0).mediaBox.width, 0.5f)
            assertEquals(0, doc.getPage(0).rotation)
            assertEquals(100f, doc.getPage(1).mediaBox.width, 0.5f)
            assertEquals(90, doc.getPage(1).rotation)
        }
    }

    @Test
    fun deletePagesKeepsOnlyTheTickedPagesInOrder() = runBlocking<Unit> {
        // Delete pages (P3-1) opens Organise with every page ticked; unticking page 2 leaves pages 1 and 3.
        val source = pdf("three-delete.pdf", listOf(100f, 200f, 300f))
        val out = File(dir, "deleted.pdf")
        val result = PdfToolsEngine.organizePages(context, source, listOf(PageSpec(0), PageSpec(2)), out)
        assertEquals(2, result.pageCount)
        PDDocument.load(out).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals(100f, doc.getPage(0).mediaBox.width, 0.5f)
            assertEquals(300f, doc.getPage(1).mediaBox.width, 0.5f)
        }
    }

    @Test
    fun imagesToPdfMakesOnePagePerPictureInOrderAndShape() = runBlocking<Unit> {
        // Robolectric cannot run android.graphics.pdf, so the page writer is stood in for by PDFBox; the pictures
        // are still read through the tool's own decoder and laid out by the exporter's real page layout.
        PdfExporter.writeStep = { pages, destination, _, pageSize, _, pageNumbers, decode, beforePage, _, pointSizes, margin ->
            PDDocument().use { doc ->
                pages.sortedBy { it.position }.forEachIndexed { index, model ->
                    beforePage(index + 1, pages.size)
                    val bitmap = decode(model.imagePath, 4096)!!
                    val layout = PdfExporter.layoutPage(pageSize, pointSizes?.getOrNull(index), bitmap.width, bitmap.height, pageNumbers, margin)
                    bitmap.recycle()
                    doc.addPage(PDPage(PDRectangle(layout.pageWidth.toFloat(), layout.pageHeight.toFloat())))
                }
                doc.save(destination)
            }
            emptyList()
        }
        val wide = picture("wide.png", 400, 200)
        val tall = picture("tall.png", 200, 400)
        val out = File(dir, "pictures.pdf")
        val result = PdfToolsEngine.imagesToPdf(context, listOf(wide, tall), outputFile = out)
        assertEquals(2, result.pageCount)
        assertTrue(out.length() > 0)
        PDDocument.load(out).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val first = doc.getPage(0).mediaBox
            val second = doc.getPage(1).mediaBox
            assertTrue("first page follows the wide picture: $first", first.width > first.height)
            assertTrue("second page follows the tall picture: $second", second.height > second.width)
        }
        // The pictures the user picked are left as they were.
        assertTrue(File(wide.path!!).exists() && File(tall.path!!).exists())
    }

    @Test
    fun protectThenUnlockRoundTripsThePassword() = runBlocking<Unit> {
        val source = pdf("plain.pdf", listOf(200f, 200f, 200f))
        val locked = File(dir, "locked.pdf")
        assertEquals(3, PdfToolsEngine.protectPdf(context, source, PASSWORD, locked).pageCount)
        try {
            PDDocument.load(locked).close()
            fail("A protected PDF must not open without its password")
        } catch (expected: InvalidPasswordException) {
        }
        PDDocument.load(locked, PASSWORD).use { assertEquals(3, it.numberOfPages) }

        val unlocked = File(dir, "unlocked.pdf")
        assertEquals(3, PdfToolsEngine.unlockPdf(context, Uri.fromFile(locked), PASSWORD, unlocked).pageCount)
        PDDocument.load(unlocked).use { doc ->
            assertFalse(doc.isEncrypted)
            assertEquals(3, doc.numberOfPages)
        }
    }

    @Test
    fun unlockWithTheWrongPasswordLeavesNoOutput() = runBlocking<Unit> {
        val locked = File(dir, "locked.pdf")
        PdfToolsEngine.protectPdf(context, pdf("plain.pdf", listOf(200f)), PASSWORD, locked)
        val out = File(dir, "unlocked.pdf")
        try {
            PdfToolsEngine.unlockPdf(context, Uri.fromFile(locked), "not the password", out)
            fail("A wrong password must not unlock the file")
        } catch (expected: Exception) {
        }
        assertFalse(out.exists())
    }

    @Test
    fun cropByMarginsTightensTheCropBoxAndKeepsThePage() = runBlocking<Unit> {
        val source = pdf("a4.pdf", listOf(PDRectangle.A4.width, PDRectangle.A4.width), height = PDRectangle.A4.height)
        val out = File(dir, "cropped.pdf")
        val mm = PdfCropTools.PT_PER_MM
        val result = PdfCropTools.cropPdf(
            context, source,
            PdfCropTools.CropOptions(PdfCropTools.Mode.MARGINS, topMm = 10f, bottomMm = 20f, leftMm = 5f, rightMm = 15f),
            out
        )
        assertEquals(2, result.pageCount)
        PDDocument.load(out).use { doc ->
            assertEquals(2, doc.numberOfPages)
            for (i in 0 until 2) {
                val page = doc.getPage(i)
                val box = page.cropBox
                assertEquals(5f * mm, box.lowerLeftX, 0.5f)
                assertEquals(20f * mm, box.lowerLeftY, 0.5f)
                assertEquals(PDRectangle.A4.width - 20f * mm, box.width, 0.5f)
                assertEquals(PDRectangle.A4.height - 30f * mm, box.height, 0.5f)
                // Only the crop box changes: the page itself keeps its full size.
                assertEquals(PDRectangle.A4.width, page.mediaBox.width, 0.5f)
            }
        }
    }

    private fun pdf(name: String, widths: List<Float>, height: Float = 400f): Uri {
        val file = File(dir, name)
        PDDocument().use { doc ->
            widths.forEach { doc.addPage(PDPage(PDRectangle(it, height))) }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun picture(name: String, width: Int, height: Int): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawColor(Color.rgb(30, 90, 160))
        val file = File(dir, name)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return Uri.fromFile(file)
    }

    private companion object {
        const val PASSWORD = "Correct-Horse-9"
    }
}
