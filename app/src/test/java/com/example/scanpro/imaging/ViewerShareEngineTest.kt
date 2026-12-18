package com.example.scanpro.imaging

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** E19 and Delight 1: "Selected pages" gives exactly those pages; the size guard's copy fits a chat app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ViewerShareEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    private fun textPdf(pages: Int): File {
        val file = File(context.cacheDir, "share_text_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            for (n in 1..pages) {
                val page = PDPage(PDRectangle.LETTER).also(doc::addPage)
                PDPageContentStream(doc, page).use { c ->
                    c.beginText(); c.setFont(PDType1Font.HELVETICA, 14f); c.newLineAtOffset(72f, 700f)
                    c.showText("Marker page $n end"); c.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun `selected pages produce exactly those pages in order`() = runBlocking {
        val out = ViewerShareEngine.selectedPages(context, Uri.fromFile(textPdf(8)), listOf(6, 2, 3, 2))
        PDDocument.load(out).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val text = PDFTextStripper().getText(doc)
            listOf(2, 3, 6).forEach { assertTrue("page $it missing", text.contains("Marker page $it end")) }
            listOf(1, 4, 5, 7, 8).forEach { assertFalse("page $it leaked", text.contains("Marker page $it end")) }
            assertTrue(text.indexOf("page 2 ") < text.indexOf("page 3 ") && text.indexOf("page 3 ") < text.indexOf("page 6 "))
        }
    }

    @Test
    fun `a range such as 1-3, 5 becomes sorted distinct pages and a bad one fails`() {
        assertEquals(listOf(1, 2, 3, 5), ViewerShareEngine.pagesFromRanges("5, 1-3, 2", 8).getOrThrow())
        assertTrue(ViewerShareEngine.pagesFromRanges("9", 8).isFailure)
        assertTrue(ViewerShareEngine.pagesFromRanges("x", 8).isFailure)
    }

    @Test
    fun `size guard threshold is 16 MB`() {
        assertFalse(ViewerShareEngine.isLarge(16_000_000L))
        assertTrue(ViewerShareEngine.isLarge(16_000_001L))
    }

    /** 40 scanned pages, each a different noisy photo, well over what chat apps take. */
    private fun imageHeavy(): File {
        val file = File(context.cacheDir, "share_heavy_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val w = 1500; val h = 2000
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setHasAlpha(false)
            val row = IntArray(w)
            for (n in 0 until 40) {
                val random = java.util.Random(n.toLong())
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val base = (x / 7 + y / 5 + n * 13) % 255
                        val noise = random.nextInt(90)
                        row[x] = android.graphics.Color.rgb((base + noise) % 256, (base * 2 + noise) % 256, (255 - base + noise) % 256)
                    }
                    bmp.setPixels(row, 0, w, 0, y, w, 1)
                }
                val page = PDPage(PDRectangle.A4).also(doc::addPage)
                val image = JPEGFactory.createFromImage(doc, bmp, 0.97f)
                PDPageContentStream(doc, page).use {
                    it.drawImage(image, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
                    // A text layer keeps Compress on its picture-shrinking pass, the one this phone's scans use.
                    it.beginText(); it.setFont(PDType1Font.HELVETICA, 10f); it.newLineAtOffset(36f, 800f)
                    it.showText("Scan page ${n + 1}"); it.endText()
                }
            }
            bmp.recycle()
            doc.save(file)
        }
        return file
    }

    @Test
    fun `smaller copy of a 40 page image-heavy scan is under the chat limit`() = runBlocking {
        val source = imageHeavy()
        assertTrue("fixture must be large: ${source.length()}", ViewerShareEngine.isLarge(source.length()))
        val result = ViewerShareEngine.smallerCopy(context, Uri.fromFile(source))
        assertEquals(40, PDDocument.load(result.outputFile).use { it.numberOfPages })
        assertTrue("copy is ${result.outputFile.length()} bytes", result.outputFile.length() < ViewerShareEngine.LARGE_BYTES)
    }
}
