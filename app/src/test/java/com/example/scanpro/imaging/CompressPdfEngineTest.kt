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
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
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

/**
 * Compress PDF on a document with selectable text and a large photo: the photo is shrunk, the text and the page size
 * survive. Real image encoding, so native graphics.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompressPdfEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    /** A Letter page with a line of text and a 1600x1200 noisy photo stored losslessly (large, as a camera image is). */
    private fun source(): File {
        val file = File(context.cacheDir, "compress_src_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER).also(doc::addPage)
            val photo = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
            val random = java.util.Random(7)
            val row = IntArray(1600)
            for (y in 0 until 1200) {
                for (x in 0 until 1600) {
                    val base = (x / 6 + y / 5) % 255
                    val n = random.nextInt(40)
                    row[x] = android.graphics.Color.rgb((base + n) % 256, (base * 2 + n) % 256, (255 - base + n) % 256)
                }
                photo.setPixels(row, 0, 1600, 0, y, 1600, 1)
            }
            val image = LosslessFactory.createFromImage(doc, photo)
            photo.recycle()
            PDPageContentStream(doc, page).use { content ->
                content.beginText()
                content.setFont(PDType1Font.HELVETICA, 14f)
                content.newLineAtOffset(72f, 740f)
                content.showText("Quarterly report 2026")
                content.endText()
                content.drawImage(image, 72f, 200f, 468f, 351f)
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun `a photo is shrunk while the text and the page size survive`() {
        val input = source()
        val output = File(context.cacheDir, "exports/compressed_${System.nanoTime()}.pdf")
        val result = runBlocking {
            CompressPdfEngine.compressPdf(context, Uri.fromFile(input), CompressionPreset.BALANCED, output)
        }
        assertTrue("smaller: ${result.compressedSizeBytes} vs ${result.originalSizeBytes}", result.compressedSizeBytes < result.originalSizeBytes / 2)
        assertTrue("text kept", result.isSearchablePreserved)
        PDDocument.load(output).use { doc ->
            assertEquals(1, doc.numberOfPages)
            assertEquals(PDRectangle.LETTER.width, doc.getPage(0).mediaBox.width, 0.5f)
            assertEquals(PDRectangle.LETTER.height, doc.getPage(0).mediaBox.height, 0.5f)
            assertTrue(PDFTextStripper().getText(doc).contains("Quarterly report 2026"))
        }
    }

    @Test
    fun `images about to be shrunk are decoded smaller`() {
        assertEquals(1, CompressPdfEngine.subsamplingFor(0.85f))
        assertEquals(1, CompressPdfEngine.subsamplingFor(0.65f))
        assertEquals(2, CompressPdfEngine.subsamplingFor(0.45f))
        assertEquals(4, CompressPdfEngine.subsamplingFor(0.25f))
        assertEquals(8, CompressPdfEngine.subsamplingFor(0.01f))
    }

    /** The page-picture rebuild keeps the source's bookmarks (titles and pages) and its title (tools-pdf-pages-2). */
    @Test
    fun `the page-picture rebuild keeps bookmarks and the title`() {
        val file = File(context.cacheDir, "compress_outline_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            repeat(3) { doc.addPage(PDPage(PDRectangle.A4)) }
            PdfBookmarkTools.writeOutline(
                doc,
                listOf(PdfBookmarkTools.Bookmark("Chapter 1", 0), PdfBookmarkTools.Bookmark("Chapter 2", 2))
            )
            doc.documentInformation.title = "Owner's manual"
            doc.documentInformation.author = "A. Writer"
            doc.save(file)
        }
        PDDocument().use { rebuilt ->
            repeat(3) { rebuilt.addPage(PDPage(PDRectangle.A4)) }
            CompressPdfEngine.carryStructure(file, rebuilt)
            val bookmarks = PdfBookmarkTools.read(rebuilt).bookmarks
            assertEquals(listOf("Chapter 1", "Chapter 2"), bookmarks.map { it.title })
            assertEquals(listOf(0, 2), bookmarks.map { it.page })
            assertEquals("Owner's manual", rebuilt.documentInformation.title)
            assertEquals("A. Writer", rebuilt.documentInformation.author)
        }
        file.delete()
    }

    private fun compressTo(input: File, target: Long): Pair<CompressionResult, File> {
        val output = File(context.cacheDir, "exports/target_${System.nanoTime()}.pdf")
        FakePdfRenderer.pageSizes = listOf(612 to 792)
        return runBlocking { CompressPdfEngine.compressPdf(context, Uri.fromFile(input), CompressionPreset.BALANCED, output, customTargetBytes = target) } to output
    }

    /**
     * F929: a PDF with text whose photos alone cannot shrink to the typed size stopped at "as small as it gets", although
     * pages saved as pictures (which the page warns about) do fit.
     */
    @Test
    @Config(shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
    fun `a custom size the photos cannot reach is reached with page pictures`() {
        val input = textHeavy()
        val target = input.length() / 3
        val (result, output) = compressTo(input, target)
        assertTrue("${output.length()} for $target", output.length() <= target)
        assertFalse(result.missedTarget)
        assertFalse("the result says that the text went", result.isSearchablePreserved)
    }

    /** F929: when not even the pictures fit, the copy that kept its text is the one returned. */
    @Test
    @Config(shadows = [FakePdfRenderer::class, FakePdfRendererPage::class])
    fun `a size nothing can reach keeps the text`() {
        val (result, output) = compressTo(textHeavy(), 300L)
        assertTrue(result.missedTarget)
        assertTrue(result.isSearchablePreserved)
        assertEquals(output.length(), result.compressedSizeBytes)
        PDDocument.load(output).use { assertTrue(PDFTextStripper().getText(it).contains("Line 7")) }
    }

    /** A small photo that shrinks, and a large amount of text (never the same twice) that does not. */
    private fun textHeavy(): File {
        val file = source()
        PDDocument.load(file).use { doc ->
            val random = java.util.Random(11)
            PDPageContentStream(doc, doc.getPage(0), PDPageContentStream.AppendMode.APPEND, true).use { content ->
                content.beginText(); content.setFont(PDType1Font.HELVETICA, 2f); content.setLeading(2f); content.newLineAtOffset(72f, 180f)
                repeat(6_000) { line ->
                    content.showText("Line $line " + (1..40).joinToString("") { ('!' + random.nextInt(90)).toString() })
                    content.newLine()
                }
                content.endText()
            }
            doc.getPage(0).resources.xObjectNames.toList().forEach { name ->
                val small = Bitmap.createBitmap(200, 150, Bitmap.Config.ARGB_8888)
                for (y in 0 until 150) for (x in 0 until 200) small.setPixel(x, y, android.graphics.Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)))
                doc.getPage(0).resources.put(name, LosslessFactory.createFromImage(doc, small))
            }
            doc.save(File(file.path + "x"))
        }
        return File(file.path + "x")
    }
}
