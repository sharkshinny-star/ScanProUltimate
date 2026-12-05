package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.model.PdfPageSize
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.example.scanpro.core.util.StorageSpace
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R170: large documents and a full disk. android.graphics.pdf.PdfDocument does not run under Robolectric, so the page
 * layout step is stood in for by PDFBox (blank pages plus the JPEG pictures); everything after it is the real exporter:
 * the JPEG embedding with PDFBox's temp-file mode, the temp file and rename, the free-space check and the clean-up.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PdfExportStorageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private lateinit var picture: File
    private val defaultLayout = PdfExporter.writeStep
    private val defaultAvailability = StorageSpace.availableBytes

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "pdf-export-storage").apply { deleteRecursively(); mkdirs() }
        picture = File(dir, "page.jpg.src")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
        FileOutputStream(picture).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bitmap.recycle()
        PdfExporter.writeStep = fakeLayout()
        // Robolectric's StatFs reports a nearly empty volume; these tests are not about the free-space check.
        StorageSpace.availableBytes = { Long.MAX_VALUE / 2 }
    }

    @After
    fun tearDown() {
        PdfExporter.writeStep = defaultLayout
        PdfExporter.saveStep = { doc, file -> doc.save(file) }
        StorageSpace.availableBytes = defaultAvailability
    }

    private fun pages(count: Int) = (0 until count).map {
        ScanPage(id = "p$it", documentId = "d", position = it, sourcePath = picture.path, imagePath = picture.path)
    }

    /** Stands in for PdfDocument: writes [pages] blank A4 pages to [destination] and returns one JPEG picture per page. */
    private fun fakeLayout(failAfterBytes: Boolean = false): (
        List<ScanPage>, File, PdfQuality, PdfPageSize, Boolean, Boolean, (String, Int) -> Bitmap?, (Int, Int) -> Unit, File?, List<Pair<Int, Int>>?, Float
    ) -> List<PdfExporter.PageImage> = { pages, destination, _, _, _, _, _, _, jpegDir, _, _ ->
        PDDocument().use { doc ->
            pages.forEach { _ -> doc.addPage(PDPage(PDRectangle.A4)) }
            doc.save(destination)
        }
        if (failAfterBytes) throw IOException("write failed: ENOSPC (No space left on device)")
        pages.indices.map { index ->
            val copy = File(jpegDir ?: dir, "page_$index.jpg")
            picture.copyTo(copy, overwrite = true)
            PdfExporter.PageImage(index, copy, 18f, 18f, 559f, 806f, 842)
        }
    }

    private fun export(count: Int, destination: File) =
        PdfExporter.export(pages(count), destination, PdfQuality.BALANCED, PdfPageSize.A4, searchable = false, pageNumbers = false)

    private fun usedHeap(): Long {
        System.gc()
        return Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
    }

    private fun exportWithHeapBound(count: Int) {
        val destination = File(dir, "out$count.pdf")
        val before = usedHeap()
        var peak = 0L
        val sampler = Thread {
            while (!Thread.currentThread().isInterrupted) {
                peak = maxOf(peak, Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() })
                try { Thread.sleep(20) } catch (_: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
        export(count, destination)
        sampler.interrupt()
        PDDocument.load(destination).use { assertEquals(count, it.numberOfPages) }
        val growth = peak - before
        // The pages go through PDFBox's temp-file mode, so heap use does not grow with the page count.
        assertTrue("$count pages grew the heap by ${growth / (1024 * 1024)} MB", growth < 400L * 1024 * 1024)
        assertEquals("no scratch files left", listOf(destination.name), dir.listFiles()!!.map { it.name }.filter { it.startsWith("out$count") || it.startsWith(".") })
    }

    @Test
    fun hundredPagesExportWithinTheHeapBound() = exportWithHeapBound(100)

    @Test
    fun fiveHundredPagesExportWithinTheHeapBound() = exportWithHeapBound(500)

    @Test
    fun aDiskFillingWhileTheLayoutIsWrittenLeavesTheOriginalAndNoTempFiles() {
        val original = File(dir, "doc.pdf").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        val before = original.readBytes()
        PdfExporter.writeStep = fakeLayout(failAfterBytes = true)
        try {
            export(5, original)
            fail("the full disk should stop the export")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("ENOSPC"))
        }
        assertArrayEquals(before, original.readBytes())
        assertEquals(listOf("doc.pdf", "page.jpg.src"), dir.list()!!.sorted())
    }

    @Test
    fun aDiskFillingWhileTheFinalPdfIsSavedLeavesTheOriginalAndNoTempFiles() {
        val original = File(dir, "doc.pdf").apply { writeBytes(ByteArray(2048) { (it * 3).toByte() }) }
        val before = original.readBytes()
        PdfExporter.saveStep = { _, staged ->
            staged.writeBytes(ByteArray(1000)) // part of the file reaches the disk, then it is full
            throw IOException("write failed: ENOSPC (No space left on device)")
        }
        try {
            export(5, original)
            fail("the full disk should stop the export")
        } catch (expected: IOException) {
            assertTrue(expected.message!!.contains("ENOSPC"))
        }
        assertArrayEquals(before, original.readBytes())
        assertEquals(listOf("doc.pdf", "page.jpg.src"), dir.list()!!.sorted())
    }

    @Test
    fun tooLittleFreeSpaceIsRefusedBeforeAnythingIsWritten() {
        val original = File(dir, "doc.pdf").apply { writeBytes(ByteArray(512) { 7 }) }
        val before = original.readBytes()
        StorageSpace.availableBytes = { 1024L }
        try {
            export(5, original)
            fail("the export should be refused")
        } catch (expected: UserFacingException) {
            assertEquals(com.example.scanpro.R.string.err_no_space, expected.messageRes)
        }
        assertArrayEquals(before, original.readBytes())
        assertEquals(listOf("doc.pdf", "page.jpg.src"), dir.list()!!.sorted())
    }
}
