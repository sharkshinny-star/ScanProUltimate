package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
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
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Maximum compression (and the estimate of a large photo) decodes pictures at a fraction of their size. PDFBox can do
 * that only for pictures it unpacks itself: a JPEG asked for at half size failed, so a PDF of photos came out as it
 * was. Real JPEG coding, so native graphics.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompressJpegPhotoTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    /**
     * A Letter page with a line of text and an 1800x1350 noisy photo stored as a JPEG, as a camera picture is. With
     * [transparentEdge] its left edge is see-through, so the JPEG carries a soft mask.
     */
    private fun source(transparentEdge: Boolean = false): File {
        val file = File(context.cacheDir, "jpeg_src_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also(doc::addPage)
            val photo = Bitmap.createBitmap(1800, 1350, Bitmap.Config.ARGB_8888)
            val random = java.util.Random(11)
            val row = IntArray(1800)
            for (y in 0 until 1350) {
                for (x in 0 until 1800) {
                    val base = (x / 6 + y / 5) % 255
                    val n = random.nextInt(40)
                    val alpha = if (transparentEdge && x < 200) 0 else 255
                    row[x] = android.graphics.Color.argb(alpha, (base + n) % 256, (base * 2 + n) % 256, (255 - base + n) % 256)
                }
                photo.setPixels(row, 0, 1800, 0, y, 1800, 1)
            }
            // Without this an ARGB bitmap counts as see-through and JPEGFactory gives it a mask of its own.
            photo.setHasAlpha(transparentEdge)
            val image = JPEGFactory.createFromImage(doc, photo, 0.95f)
            photo.recycle()
            PDPageContentStream(doc, page).use { content ->
                content.beginText()
                content.setFont(PDType1Font.HELVETICA, 14f)
                content.newLineAtOffset(72f, 740f)
                content.showText("Holiday photos 2026")
                content.endText()
                content.drawImage(image, 72f, 200f, 468f, 351f)
            }
            doc.save(file)
        }
        return file
    }

    private fun picture(doc: PDDocument): PDImageXObject {
        val resources = requireNotNull(doc.getPage(0).resources)
        return resources.xObjectNames.map { resources.getXObject(it) }.filterIsInstance<PDImageXObject>().single()
    }

    @Test
    fun `maximum shrinks a JPEG photo`() {
        val input = source()
        val output = File(context.cacheDir, "exports/jpeg_max_${System.nanoTime()}.pdf")
        val result = runBlocking {
            CompressPdfEngine.compressPdf(context, Uri.fromFile(input), CompressionPreset.MAXIMUM, output)
        }
        assertTrue("smaller: ${result.compressedSizeBytes} vs ${result.originalSizeBytes}", result.compressedSizeBytes < result.originalSizeBytes / 2)
        assertTrue("text kept", result.isSearchablePreserved)
        PDDocument.load(output).use { doc ->
            val photo = picture(doc)
            assertEquals("jpg", photo.suffix)
            assertTrue("scaled down: ${photo.width}", photo.width < 1000)
            assertTrue(PDFTextStripper().getText(doc).contains("Holiday photos 2026"))
        }
    }

    @Test
    fun `the estimate counts a large JPEG photo`() {
        val input = source()
        val estimate = runBlocking { CompressPdfEngine.estimate(context, Uri.fromFile(input)) }
        assertTrue(estimate.hasText)
        assertTrue(estimate.imageBytes > 0L)
        val maximum = estimate.bytes.getValue(CompressionPreset.MAXIMUM)
        assertTrue("estimate $maximum vs ${estimate.originalBytes}", maximum < estimate.originalBytes / 2)
    }

    @Test
    fun `a JPEG with a soft mask keeps its transparency`() {
        val input = source(transparentEdge = true)
        val output = File(context.cacheDir, "exports/jpeg_mask_${System.nanoTime()}.pdf")
        runBlocking { CompressPdfEngine.compressPdf(context, Uri.fromFile(input), CompressionPreset.MAXIMUM, output) }
        PDDocument.load(output).use { doc ->
            assertTrue("soft mask kept", picture(doc).cosObject.containsKey(COSName.SMASK))
        }
    }
}
