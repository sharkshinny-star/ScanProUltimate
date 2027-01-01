package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.PDFRenderer
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Passport photos (F993): every copy is on the paper at its true size, and the sheet holds the part and the colours chosen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PassportSheetTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val out = File(app.cacheDir, "passport_out")

    /** 800 x 600, left half red and right half blue. */
    private fun picture(): File = File(app.cacheDir, "me.png").apply {
        val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        b.eraseColor(Color.RED)
        for (y in 0 until 600) for (x in 400 until 800) b.setPixel(x, y, Color.BLUE)
        outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun near(a: Int, b: Int) = listOf(Color.red(a) - Color.red(b), Color.green(a) - Color.green(b), Color.blue(a) - Color.blue(b)).all { kotlin.math.abs(it) < 30 }

    @Test fun everyPhotoIsOnThePaperAtItsTrueSizeAndNoneOverlap() {
        for (size in PassportPhotoSize.entries) for (paper in PassportPaper.entries) for (count in PassportSheet.COUNTS) {
            val l = PassportSheet.layout(size, count, paper) ?: continue
            val name = "$count of $size on $paper"
            assertEquals(name, count, l.photos.size)
            val sheet = RectF(-0.06f, -0.06f, l.sheetWidthMm + 0.06f, l.sheetHeightMm + 0.06f)
            l.photos.forEachIndexed { i, p ->
                assertEquals(name, size.widthMm, p.width(), 0.01f)
                assertEquals(name, size.heightMm, p.height(), 0.01f)
                assertTrue("$name: $p leaves the paper", sheet.contains(p))
                val inner = RectF(p).apply { inset(0.1f, 0.1f) }
                assertTrue("$name: two photos overlap", l.photos.drop(i + 1).none { RectF.intersects(inner, it) })
            }
        }
    }

    @Test fun a4HoldsEveryCountOfThePassportSizeAndSixAlwaysFit() {
        PassportSheet.COUNTS.forEach { assertNotNull("$it", PassportSheet.layout(PassportPhotoSize.MM_35_45, it, PassportPaper.A4)) }
        for (size in PassportPhotoSize.entries) for (paper in PassportPaper.entries) assertNotNull("$size $paper", PassportSheet.layout(size, 6, paper))
        // Nine 35 x 45 mm photos are 139 mm high with their gaps and 109 mm wide: more than a 4 x 6 inch sheet.
        assertNull(PassportSheet.layout(PassportPhotoSize.MM_35_45, 24, PassportPaper.INCH_4_6))
        assertEquals(6, PassportSheet.fittingCount(PassportPhotoSize.INCH_2_2, 24, PassportPaper.INCH_4_6))
        assertEquals(24, PassportSheet.fittingCount(PassportPhotoSize.MM_35_45, 24, PassportPaper.A4))
    }

    @Test fun theCutHasThePhotosShapeAndStaysInThePicture() {
        for (zoom in listOf(1f, 2.5f)) for (x in listOf(-1f, 0.5f, 2f)) {
            val c = PassportSheet.cropFor(800, 600, 35f / 45f, zoom, x, x)
            assertEquals(35f / 45f, (c.right - c.left) * 800 / ((c.bottom - c.top) * 600), 0.001f)
            assertTrue("$c", c.left >= -1e-5f && c.top >= -1e-5f && c.right <= 1.00001f && c.bottom <= 1.00001f)
        }
        assertTrue(PassportSheet.looksSoft(200, 200, ImageCropSpec(), PassportPhotoSize.MM_35_45))
        assertFalse(PassportSheet.looksSoft(800, 800, ImageCropSpec(), PassportPhotoSize.MM_35_45))
    }

    @Test fun aPdfIsTheRealPaperSizeWithTheChosenPartOnEveryPhoto() = runBlocking {
        val source = picture()
        val before = source.readBytes()
        // Zoomed in on the right: only blue.
        val crop = PassportSheet.cropFor(800, 600, 35f / 45f, 2f, 1f, 0.5f)
        val config = PassportSheetConfig(count = 24, crop = crop)
        val result = PassportSheet.make(app, Uri.fromFile(source), config, out)
        assertEquals("pdf", result.outputFile.extension)
        val layout = PassportSheet.layout(config.size, 24, config.paper)!!
        PDDocument.load(result.outputFile).use { doc ->
            assertEquals(1, doc.numberOfPages)
            assertEquals(595.3f, doc.getPage(0).mediaBox.width, 0.2f)
            assertEquals(841.9f, doc.getPage(0).mediaBox.height, 0.2f)
            assertEquals("the picture is in the file once", 1, doc.getPage(0).resources.xObjectNames.count())
            val page = PDFRenderer(doc).renderImageWithDPI(0, 72f)
            val k = 72f / 25.4f
            layout.photos.forEach { p -> assertTrue("$p", near(Color.BLUE, page.getPixel((p.centerX() * k).toInt(), (p.centerY() * k).toInt()))) }
            assertTrue("white between them", near(Color.WHITE, page.getPixel(5, 5)))
        }
        assertTrue("the original is not touched", before.contentEquals(source.readBytes()))
        assertTrue("no copy left behind", app.cacheDir.listFiles().orEmpty().none { it.name.startsWith("passport_in_") })
    }

    @Test fun aJpgIs300DotsPerInchAndSaysSo() = runBlocking {
        val config = PassportSheetConfig(
            size = PassportPhotoSize.INCH_2_2, paper = PassportPaper.INCH_4_6, asPdf = false,
            // Mirrored, so its left is the blue half.
            look = ImageEnhanceConfig(ImageLook.ORIGINAL, flipHorizontal = true), crop = PassportSheet.cropFor(800, 600, 1f, 2f, 0f, 0.5f)
        )
        val file = PassportSheet.make(app, Uri.fromFile(picture()), config, out).outputFile
        assertEquals("jpg", file.extension)
        val sheet = BitmapFactory.decodeFile(file.path)
        assertEquals(1200 to 1800, sheet.width to sheet.height)
        assertEquals("300/1", ExifInterface(file).getAttribute(ExifInterface.TAG_X_RESOLUTION))
        for (x in listOf(300, 900)) for (y in listOf(300, 900, 1500)) assertTrue("$x,$y", near(Color.BLUE, sheet.getPixel(x, y)))
    }

    @Test fun aBorderIsInsideThePhotoOnEveryEdgeAndNoneIsNone() {
        val source = BitmapFactory.decodeFile(picture().path)
        val config = PassportSheetConfig(size = PassportPhotoSize.INCH_2_2, crop = PassportSheet.cropFor(800, 600, 1f, 2f, 1f, 0.5f))
        val plain = PassportSheet.photo(source, config)
        assertTrue(near(Color.BLUE, plain.getPixel(0, 0)))
        val framed = PassportSheet.photo(source, config.copy(border = PassportBorder.THICK, borderColour = Color.BLACK))
        assertEquals("the photo keeps its size", plain.width to plain.height, framed.width to framed.height)
        val last = framed.width - 1
        listOf(0 to 50, last to 50, 50 to 0, 50 to last).forEach { (x, y) -> assertEquals("$x,$y", Color.BLACK, framed.getPixel(x, y)) }
        val line = (0 until framed.width).takeWhile { framed.getPixel(it, last / 2) == Color.BLACK }.size
        assertEquals("1.6 mm thick", 1.6f / 50.8f * framed.width, line.toFloat(), 1.5f)
        assertTrue(near(Color.BLUE, framed.getPixel(last / 2, last / 2)))
    }

    /** F1047: exactly the pixels a form asks for, never over its limit, also from a picture with fewer pixels. */
    @Test fun aPhotoForAFormHasItsPixelsAndFitsItsLimit() = runBlocking {
        val noisy = File(app.cacheDir, "noisy.png").apply {
            val random = java.util.Random(1)
            val b = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
            for (y in 0 until 400) for (x in 0 until 300) b.setPixel(x, y, Color.rgb(90 + random.nextInt(80), 90 + random.nextInt(80), 120))
            outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        for (form in listOf(PassportForm(413, 531, 50), PassportForm(600, 600, 100), PassportForm(200, 230, 20))) {
            val config = PassportSheetConfig(crop = PassportSheet.cropFor(300, 400, form.ratio, 1f, 0.5f, 0.5f), form = form)
            val file = PassportSheet.make(app, Uri.fromFile(noisy), config, out).outputFile
            val made = BitmapFactory.decodeFile(file.path)
            assertEquals("jpg", file.extension)
            assertEquals(form.widthPx to form.heightPx, made.width to made.height)
            assertTrue("${file.length()} bytes for ${form.maxKb} KB", file.length() <= form.maxKb * 1000L)
        }
        val before = out.listFiles().orEmpty().size
        val tooSmall = runCatching { PassportSheet.make(app, Uri.fromFile(noisy), PassportSheetConfig(form = PassportForm(2000, 2000, 5)), out) }
        assertTrue("says that it does not fit", tooSmall.isFailure)
        assertEquals("no half file", before, out.listFiles().orEmpty().size)
    }

    @Test fun aFormsSizesAreTheUsualPixelsAndNonsenseIsRefused() {
        assertEquals(413 to 531, PassportForm.pixelsOf(PassportPhotoSize.MM_35_45))
        assertEquals(600 to 600, PassportForm.pixelsOf(PassportPhotoSize.INCH_2_2))
        assertEquals(295 to 413, PassportForm.pixelsOf(PassportPhotoSize.MM_25_35))
        assertNull(PassportForm.of(null, 230, 20)); assertNull(PassportForm.of(20, 230, 20)); assertNull(PassportForm.of(2000, 100, 20)); assertNull(PassportForm.of(200, 230, 0))
        assertEquals(PassportForm(200, 230, 20), PassportForm.of(200, 230, 20))
    }
}
