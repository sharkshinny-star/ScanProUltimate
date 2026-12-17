package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * #16: Greyscale and Invert changed every page into a 150 dpi picture, halving a 300 dpi scan and deleting the OCR text
 * layer. A page that is only a scan is now recoloured where it is.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
class RecolourInPlaceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        FakePdfRenderer.reset()
        dir = File(context.cacheDir, "recolour-inplace").apply { deleteRecursively(); mkdirs() }
    }

    private fun colourBitmap(w: Int, h: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.setHasAlpha(false)
        for (y in 0 until h) for (x in 0 until w) bitmap.setPixel(x, y, android.graphics.Color.rgb(220, 40 + y % 50, 30))
        return bitmap
    }

    /** One A4 page that is a [w] x [h] picture (a 300 dpi scan when 2480 x 3508; smaller here) with invisible text over it. */
    private fun scan(name: String, grey: Boolean = false, visibleText: Boolean = false): File {
        val file = File(dir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            val bitmap = colourBitmap(620, 877)
            val image: PDImageXObject = if (grey) {
                // A real one-channel picture: 8-bit DeviceGray, stored as is.
                PDImageXObject(com.tom_roush.pdfbox.pdmodel.common.PDStream(doc, java.io.ByteArrayInputStream(ByteArray(620 * 877) { 90 })), null).apply {
                    width = 620
                    height = 877
                    bitsPerComponent = 8
                    colorSpace = com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceGray.INSTANCE
                }
            } else JPEGFactory.createFromImage(doc, bitmap, 0.9f)
            bitmap.recycle()
            PDPageContentStream(doc, page).use { c ->
                c.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                c.beginText()
                c.setFont(PDType1Font.HELVETICA, 12f)
                if (!visibleText) c.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER)
                c.newLineAtOffset(50f, 700f)
                c.showText("Invoice 4471")
                c.endText()
            }
            doc.documentInformation.title = "Scanned invoice"
            doc.save(file)
        }
        return file
    }

    private fun text(file: File): String = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    @Test
    fun `greyscale keeps a scan's resolution and its text layer and makes the picture grey`() = runBlocking {
        val src = scan("a.pdf")
        val out = File(dir, "a-grey.pdf")

        val result = PdfCleanupTools.greyscale(context, Uri.fromFile(src), out)

        assertTrue("the picture route was not used: ${FakePdfRenderer.openedFiles}", FakePdfRenderer.openedFiles.isEmpty())
        assertFalse(result.message, result.message.contains(AppStrings.get(com.example.scanpro.R.string.tools_recolour_text_lost)))
        assertTrue(text(out), text(out).contains("Invoice 4471"))
        PDDocument.load(out).use { doc ->
            assertEquals("Scanned invoice", doc.documentInformation.title)
            val res = doc.getPage(0).resources
            val image = res.xObjectNames.map { res.getXObject(it) }.filterIsInstance<PDImageXObject>().single()
            assertEquals("resolution is the scan's own", 620, image.width)
            assertEquals(877, image.height)
            val pixel = image.image.getPixel(300, 400)
            val r = android.graphics.Color.red(pixel); val g = android.graphics.Color.green(pixel); val b = android.graphics.Color.blue(pixel)
            assertTrue("not grey: $r $g $b", kotlin.math.abs(r - g) <= 6 && kotlin.math.abs(g - b) <= 6)
        }
    }

    @Test
    fun `invert keeps the text and reverses the colours of a scan`() = runBlocking {
        val src = scan("b.pdf")
        val out = File(dir, "b-inv.pdf")

        PdfCleanupTools.invertColors(context, Uri.fromFile(src), out)

        assertTrue(FakePdfRenderer.openedFiles.toString(), FakePdfRenderer.openedFiles.isEmpty())
        assertTrue(text(out).contains("Invoice 4471"))
        PDDocument.load(out).use { doc ->
            val res = doc.getPage(0).resources
            val image = res.xObjectNames.map { res.getXObject(it) }.filterIsInstance<PDImageXObject>().single()
            val pixel = image.image.getPixel(300, 400)
            // The source pixel is about (220, 40..89, 30): red was high, now low; blue was low, now high.
            assertTrue(android.graphics.Color.red(pixel) < 80)
            assertTrue(android.graphics.Color.blue(pixel) > 180)
        }
    }

    @Test
    fun `inverting a grey picture only reverses its decode array`() = runBlocking {
        val src = scan("c.pdf", grey = true)
        val out = File(dir, "c-inv.pdf")

        PdfCleanupTools.invertColors(context, Uri.fromFile(src), out)

        assertTrue(FakePdfRenderer.openedFiles.isEmpty())
        PDDocument.load(out).use { doc ->
            val res = doc.getPage(0).resources
            val image = res.xObjectNames.map { res.getXObject(it) }.filterIsInstance<PDImageXObject>().single()
            val decode = image.cosObject.getDictionaryObject(COSName.DECODE) as? COSArray
            assertNotNull(decode)
            assertEquals(1, decode!!.getInt(0))
            assertEquals(0, decode.getInt(1))
        }
    }

    @Test
    fun `a page with visible text is redrawn as before and says its text is lost`() = runBlocking {
        val src = scan("d.pdf", visibleText = true)
        FakePdfRenderer.pageSizes = listOf(595 to 842)
        val out = File(dir, "d-grey.pdf")

        val result = PdfCleanupTools.greyscale(context, Uri.fromFile(src), out)

        assertTrue("the renderer should have drawn the page", FakePdfRenderer.openedFiles.isNotEmpty())
        assertTrue(result.message, result.message.contains(AppStrings.get(com.example.scanpro.R.string.tools_recolour_text_lost)))
        assertFalse(text(out).contains("Invoice 4471"))
    }

    @Test
    fun `what counts as a picture page`() {
        PDDocument.load(scan("e.pdf")).use { doc -> assertEquals(1, PdfCleanupTools.pictureOnlyPage(doc.getPage(0))!!.size) }
        PDDocument.load(scan("f.pdf", visibleText = true)).use { doc -> assertNull(PdfCleanupTools.pictureOnlyPage(doc.getPage(0))) }
        // An empty page has nothing to recolour and is not a reason to redraw the others.
        val blank = File(dir, "blank.pdf")
        PDDocument().use { doc -> doc.addPage(PDPage(PDRectangle.A4)); doc.save(blank) }
        PDDocument.load(blank).use { doc -> assertEquals(emptyList<String>(), PdfCleanupTools.pictureOnlyPage(doc.getPage(0))) }
        // A page of drawn shapes is not a scan.
        val drawn = File(dir, "drawn.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also(doc::addPage)
            PDPageContentStream(doc, page).use { it.addRect(10f, 10f, 100f, 100f); it.fill() }
            doc.save(drawn)
        }
        PDDocument.load(drawn).use { doc -> assertNull(PdfCleanupTools.pictureOnlyPage(doc.getPage(0))) }
    }

    @Test
    fun `pages redrawn as pictures keep a scan's own resolution up to 300 dpi`() {
        assertEquals(150f, PdfCleanupTools.redrawDpi(null), 0.01f)
        assertEquals(300f, PdfCleanupTools.redrawDpi(300f / 72f), 0.5f)
        assertEquals(300f, PdfCleanupTools.redrawDpi(600f / 72f), 0.01f)
        assertEquals(100f, PdfCleanupTools.redrawDpi(100f / 72f), 0.5f)
    }
}
