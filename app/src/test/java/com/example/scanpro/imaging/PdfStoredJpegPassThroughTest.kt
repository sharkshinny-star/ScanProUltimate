package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.PdfQuality
import com.example.scanpro.model.ScanPage
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Single JPEG generation at High (2026-12-16): an untouched stored page JPEG goes into the PDF byte for byte instead of
 * being decoded and saved again at 92; a page with annotations, any other quality, a picture read by another reader and
 * a JPEG the PDF cannot hold as it is still take the re-render path. Uses the exporter's own per-page step
 * ([PdfExporter.pagePicture]) and embedding step; Android's PdfDocument layout does not run under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PdfStoredJpegPassThroughTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private lateinit var out: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "pdf-pass-through-test").apply { deleteRecursively(); mkdirs() }
        out = File(dir, "pictures").apply { mkdirs() }
        // The pass-through is off in the app until the owner decides on the larger High PDFs; these tests check it works.
        PdfExporter.reuseStoredJpegAtHigh = true
    }

    @After
    fun tearDown() {
        PdfExporter.reuseStoredJpegAtHigh = false
    }

    /** A stored page as the app saves it: a filtered page with text lines and a little paper noise, JPEG 96. */
    private fun storedPage(name: String, width: Int = 900, height: Int = 1200, twoTone: Boolean = false): File {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(if (twoTone) Color.WHITE else Color.rgb(246, 245, 241))
        val ink = Paint().apply { color = Color.BLACK; textSize = 26f; isAntiAlias = !twoTone }
        var y = 90f
        while (y < height - 60) { canvas.drawText("Invoice 2026 total amount due quantity price", 60f, y, ink); y += 40f }
        if (!twoTone) {
            val random = Random(11)
            val px = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
            for (i in px.indices step 7) {
                val d = random.nextInt(-3, 4)
                px[i] = Color.rgb((Color.red(px[i]) + d).coerceIn(0, 255), (Color.green(px[i]) + d).coerceIn(0, 255), (Color.blue(px[i]) + d).coerceIn(0, 255))
            }
            bitmap.setPixels(px, 0, width, 0, 0, width, height)
        }
        val file = File(dir, name)
        ImageProcessor.saveBitmapJpeg(bitmap, file, 96)
        bitmap.recycle()
        return file
    }

    private fun page(file: File, filter: PageFilter = PageFilter.AUTO, annotations: List<PageAnnotation> = emptyList()) =
        ScanPage(id = file.name, documentId = "doc", position = 0, sourcePath = file.path, imagePath = file.path, filter = filter, annotations = annotations)

    @Test
    fun anUntouchedPageAtHighGoesIntoThePdfByteForByte() {
        val stored = storedPage("stored.jpg")
        val picture = PdfExporter.pagePicture(page(stored), 0, PdfQuality.HIGH, PdfExporter.StoredPageReader.DEFAULT, out)
        assertNull("nothing is decoded", picture.bitmap)
        assertEquals(900, picture.width)
        assertEquals(1200, picture.height)
        assertArrayEquals("the picture file is the stored JPEG", stored.readBytes(), requireNotNull(picture.file).readBytes())

        // Through the exporter's embedding step: the PDF's image stream is exactly the stored JPEG.
        val pdf = File(dir, "out.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(pdf) }
        PdfExporter.embedJpegs(pdf, listOf(PdfExporter.PageImage(0, picture.file, 18f, 18f, 559f, 745f, 842)))
        PDDocument.load(pdf).use { doc ->
            val resources = requireNotNull(doc.getPage(0).resources)
            val image = resources.xObjectNames.map { resources.getXObject(it) }.filterIsInstance<PDImageXObject>().single()
            assertEquals(COSName.DCT_DECODE, image.cosObject.filters)
            assertEquals(900, image.width)
            val raw = image.cosObject.createRawInputStream().use { it.readBytes() }
            assertArrayEquals("the embedded stream is the stored JPEG, byte for byte", stored.readBytes(), raw)
        }
    }

    @Test
    fun aPageWithAnnotationsIsReRendered() {
        val stored = storedPage("marked.jpg")
        val mark = PageAnnotation(type = AnnotationType.HIGHLIGHT, x = 0.1f, y = 0.1f, width = 0.3f, height = 0.05f)
        val picture = PdfExporter.pagePicture(page(stored, annotations = listOf(mark)), 0, PdfQuality.HIGH, PdfExporter.StoredPageReader.DEFAULT, out)
        val file = requireNotNull(picture.file)
        assertFalse("decoded and saved again", stored.readBytes().contentEquals(file.readBytes()))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }
        assertEquals(900, bounds.outWidth)
        assertEquals(1200, bounds.outHeight)
        assertTrue("a smaller q92 file", file.length() < stored.length())
    }

    @Test
    fun otherQualitiesAndOtherReadersAreReEncoded() {
        val stored = storedPage("page.jpg")
        for (quality in listOf(PdfQuality.BALANCED, PdfQuality.SMALL)) {
            val picture = PdfExporter.pagePicture(page(stored), 0, quality, PdfExporter.StoredPageReader.DEFAULT, out)
            assertFalse("$quality re-encodes", stored.readBytes().contentEquals(requireNotNull(picture.file).readBytes()))
        }
        // Images to PDF reads pictures its own way (EXIF turn, white under transparency): never passed through.
        val picked = PdfExporter.pagePicture(page(stored), 0, PdfQuality.HIGH, PdfExporter::decodePicture, out)
        assertFalse(stored.readBytes().contentEquals(requireNotNull(picked.file).readBytes()))
        // A Share PDF shrink step reads the page smaller than High's own size.
        val shrink = PdfExporter.pagePicture(page(stored), 0, PdfQuality.HIGH, PdfExporter.StoredPageReader(fixedSide = 1000), out)
        assertEquals(1000, shrink.height)
        // Without a picture folder (the lossless fallback) the page is decoded to be drawn.
        val drawn = PdfExporter.pagePicture(page(stored), 0, PdfQuality.HIGH, PdfExporter.StoredPageReader.DEFAULT, null)
        assertNotNull(drawn.bitmap)
        drawn.bitmap?.recycle()
    }

    @Test
    fun aTwoTonePageStillGoesInAsOneBit() {
        val stored = storedPage("bw.jpg", twoTone = true)
        val picture = PdfExporter.pagePicture(page(stored, filter = PageFilter.BW), 0, PdfQuality.HIGH, PdfExporter.StoredPageReader.DEFAULT, out)
        assertEquals(BilevelPdfImage.EXTENSION, requireNotNull(picture.file).extension)
    }

    @Test
    fun onlyAPageReadAtItsOwnSizeIsKept() {
        val reader = PdfExporter.StoredPageReader.DEFAULT
        assertTrue(reader.keepsFullSize(2550, 3400, PdfQuality.HIGH.maxImageDimension))
        assertFalse("an HD page is scaled to High's size", reader.keepsFullSize(3450, 4600, PdfQuality.HIGH.maxImageDimension))
        assertFalse(PdfExporter.StoredPageReader(fixedSide = 1000).keepsFullSize(2550, 3400, PdfQuality.HIGH.maxImageDimension))
    }

    @Test
    fun jpegsThePdfCannotHoldAsTheyAreAreRefused() {
        val good = storedPage("good.jpg").readBytes()
        assertEquals(900 to 1200, PdfExporter.reusableJpegSize(good))
        // EXIF right after the start: it could turn the picture, and it may carry a location.
        val exif = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, 8) + "Exif\u0000\u0000".toByteArray()
        assertNull(PdfExporter.reusableJpegSize(good.copyOfRange(0, 2) + exif + good.copyOfRange(2, good.size)))
        // A comment segment.
        val comment = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 5, 'h'.code.toByte(), 'i'.code.toByte(), '!'.code.toByte())
        assertNull(PdfExporter.reusableJpegSize(good.copyOfRange(0, 2) + comment + good.copyOfRange(2, good.size)))
        assertNull("cut short", PdfExporter.reusableJpegSize(good.copyOfRange(0, good.size - 100)))
        assertNull("not a JPEG", PdfExporter.reusableJpegSize(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0, 0, 0, 0, 0, 0)))
        // A greyscale (one-component) JPEG: PDFBox would declare it RGB.
        val grey = good.copyOf()
        val sof = (2 until grey.size - 1).first { (grey[it].toInt() and 0xFF) == 0xFF && (grey[it + 1].toInt() and 0xFF) in listOf(0xC0, 0xC2) }
        grey[sof + 9] = 1
        assertNull(PdfExporter.reusableJpegSize(grey))
    }
}
