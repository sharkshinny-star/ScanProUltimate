package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compress on a scan with no text layer (a PDF from another app, WhatsApp): it is redrawn from pictures of its pages, which
 * was 65 to 122 dpi whatever the scan held. A preset now keeps the scan's own resolution up to its ceiling (High 150 dpi,
 * Balanced 120) and never draws a page above what the scan has.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class CompressScanResolutionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        FakePdfRenderer.reset()
        // A 4 x 6 inch page (288 x 432 pt).
        FakePdfRenderer.pageSizes = listOf(288 to 432)
    }

    /** A 4 x 6 inch page holding one noisy picture of [pxWide] x [pxHigh] pixels (stored losslessly, so large). */
    private fun scan(pxWide: Int, pxHigh: Int): File {
        val file = File(context.cacheDir, "scan_${pxWide}_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle(288f, 432f)).also(doc::addPage)
            val bitmap = Bitmap.createBitmap(pxWide, pxHigh, Bitmap.Config.ARGB_8888)
            val random = java.util.Random(3)
            val row = IntArray(pxWide)
            for (y in 0 until pxHigh) {
                for (x in 0 until pxWide) row[x] = android.graphics.Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
                bitmap.setPixels(row, 0, pxWide, 0, y, pxWide, 1)
            }
            val image = LosslessFactory.createFromImage(doc, bitmap)
            bitmap.recycle()
            PDPageContentStream(doc, page).use { it.drawImage(image, 0f, 0f, 288f, 432f) }
            doc.save(file)
        }
        return file
    }

    private fun compress(input: File, preset: CompressionPreset): Pair<Int, CompressionResult> {
        val output = File(context.cacheDir, "exports/c_${System.nanoTime()}.pdf")
        val result = runBlocking { CompressPdfEngine.compressPdf(context, Uri.fromFile(input), preset, output) }
        val width = PDDocument.load(output).use { doc ->
            val found = ArrayList<PDImageXObject>()
            PdfCleanupTools.pageImages(doc.getPage(0), HashSet<COSBase>(), found)
            found.single().width
        }
        return width to result
    }

    @Test
    fun `high keeps a 300 dpi scan at about 150 dpi and is smaller`() {
        val (width, result) = compress(scan(1200, 1800), CompressionPreset.HIGH)
        assertEquals("150 dpi on a 4 inch wide page", 600, width)
        assertTrue("smaller: ${result.compressedSizeBytes} vs ${result.originalSizeBytes}", result.compressedSizeBytes < result.originalSizeBytes)
    }

    @Test
    fun `balanced keeps about 120 dpi and maximum stays small`() {
        assertEquals(480, compress(scan(1200, 1800), CompressionPreset.BALANCED).first)
        assertEquals("about 65 dpi, as before", 259, compress(scan(1200, 1800), CompressionPreset.MAXIMUM).first)
    }

    @Test
    fun `a page is never drawn above the resolution of the scan it holds`() {
        // 100 dpi: High would ask for 150, the scan has 100.
        val (width, _) = compress(scan(400, 600), CompressionPreset.HIGH)
        assertEquals(400, width)
    }

    @Test
    fun `the ceiling logic`() {
        assertEquals(2.08f, CompressPdfEngine.rasterScaleFor(150f / 72f, 4.17f), 0.01f)
        assertEquals(1.39f, CompressPdfEngine.rasterScaleFor(150f / 72f, 1.39f), 0.01f)
        assertEquals(2.08f, CompressPdfEngine.rasterScaleFor(150f / 72f, null), 0.01f)
    }

    @Test
    fun `native resolution is read only from a picture that fills the page`() {
        assertEquals(1200f / 432f * 1f, CompressPdfEngine.nativePxPerPt(scan(800, 1200)).single()!!, 0.01f)
        // A wide picture on a tall page (a photo on a page of drawn text) says nothing about the page's resolution.
        assertNull(CompressPdfEngine.nativePxPerPt(scan(1200, 400)).single())
    }
}
