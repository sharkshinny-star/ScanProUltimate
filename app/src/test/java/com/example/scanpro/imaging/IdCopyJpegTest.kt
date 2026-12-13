package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R102: the ID copy sheet embeds its two pictures as JPEG at the rectangles [SpecialExporters.fitRect] gives. PdfDocument
 * does not run under Robolectric, so this covers the placement maths and the embedding step on a PDFBox page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class IdCopyJpegTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "id-copy-jpeg-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun aPictureIsFittedAndCentredInItsSlot() {
        val slot = RectF(62f, 120f, 533f, 370f)
        val wide = SpecialExporters.fitRect(1000, 500, slot) // wider than the slot's 471 x 250 shape: width-bound
        assertEquals(471f, wide.width(), 0.01f)
        assertEquals(235.5f, wide.height(), 0.01f)
        assertEquals(127.25f, wide.top, 0.01f)
        val tall = SpecialExporters.fitRect(500, 1000, slot) // height-bound, centred sideways
        assertEquals(250f, tall.height(), 0.01f)
        assertEquals(125f, tall.width(), 0.01f)
        assertEquals(235f, tall.left, 0.01f)
    }

    @Test
    fun bothPicturesGoIntoTheSheetAsJpeg() {
        val pdf = File(dir, "id.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle(595f, 842f))); doc.save(pdf) }
        fun jpeg(name: String): File {
            val bitmap = Bitmap.createBitmap(800, 500, Bitmap.Config.ARGB_8888)
            val random = Random(3)
            bitmap.setPixels(IntArray(800 * 500) { (0xFF shl 24) or random.nextInt(0x1000000) }, 0, 800, 0, 0, 800, 500)
            return File(dir, name).also { f -> FileOutputStream(f).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }; bitmap.recycle() }
        }
        val front = jpeg("front.jpg")
        val back = jpeg("back.jpg")
        val a = SpecialExporters.fitRect(800, 500, RectF(62f, 120f, 533f, 370f))
        val b = SpecialExporters.fitRect(800, 500, RectF(62f, 430f, 533f, 680f))
        PdfExporter.embedJpegs(pdf, listOf(
            PdfExporter.PageImage(0, front, a.left, a.top, a.width(), a.height(), 842),
            PdfExporter.PageImage(0, back, b.left, b.top, b.width(), b.height(), 842)
        ))
        PDDocument.load(pdf).use { doc ->
            val resources = requireNotNull(doc.getPage(0).resources)
            val pictures = resources.xObjectNames.map { resources.getXObject(it) }.filterIsInstance<PDImageXObject>()
            assertEquals(2, pictures.size)
            assertTrue(pictures.all { it.suffix == "jpg" })
        }
        assertTrue("pdf ${pdf.length()} vs jpegs ${front.length() + back.length()}", pdf.length() < front.length() + back.length() + 20_000)
    }
}
