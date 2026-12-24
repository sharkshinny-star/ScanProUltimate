package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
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
 * Pictures in a PDF: found with where they are and whether they can be changed; a move or resize, a replacement and a
 * deletion are written into the page; and a picture taken off or replaced leaves the saved file altogether, unless
 * another page still draws it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocImagesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val h = 842f

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docimages").apply { deleteRecursively(); mkdirs() }
    }

    /** A picture no other has: stripes whose width and colours follow [seed]. */
    private fun picture(seed: Int, w: Int = 120, h: Int = 80, alpha: Boolean = false) = BufferedImage(w, h, if (alpha) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB).apply {
        for (y in 0 until h) for (x in 0 until w) {
            val band = (x / (3 + seed) + y / (2 + seed)) % 5
            val rgb = ((40 * band + 17 * seed) % 256 shl 16) or ((90 + 31 * band * seed) % 256 shl 8) or ((200 - 23 * band + seed * 7) % 256)
            setRGB(x, y, (if (alpha && x < w / 3) 0 else 0xFF shl 24) or rgb)
        }
    }

    private fun jpeg(seed: Int): ByteArray = ScanPrint.jpegBytes(picture(seed), 0.9f)
    private fun jpegImage(doc: PDDocument, bytes: ByteArray, w: Int = 120, h: Int = 80) = PDImageXObject(doc, ByteArrayInputStream(bytes), COSName.DCT_DECODE, w, h, 8, PDDeviceRGB.INSTANCE)

    /** Stored without loss: its samples as they are, deflated. */
    private fun plainImage(doc: PDDocument, img: BufferedImage): PDImageXObject {
        val stream: COSStream = doc.document.createCOSStream()
        stream.setItem(COSName.TYPE, COSName.XOBJECT); stream.setItem(COSName.SUBTYPE, COSName.IMAGE)
        stream.setInt(COSName.WIDTH, img.width); stream.setInt(COSName.HEIGHT, img.height); stream.setInt(COSName.BITS_PER_COMPONENT, 8)
        stream.setItem(COSName.COLORSPACE, COSName.DEVICERGB)
        stream.createOutputStream(COSName.FLATE_DECODE).use { o -> for (y in 0 until img.height) for (x in 0 until img.width) { val p = img.getRGB(x, y); o.write(p shr 16); o.write(p shr 8); o.write(p) } }
        return PDImageXObject(PDStream(stream), null)
    }

    private val a = jpeg(1)
    private val c = jpeg(7)

    /**
     * Page 1: picture A (a JPEG, nowhere else), picture B (also on page 2), an inline picture, one inside a drawing,
     * one cut by a clip and one set at a slant, and a line of words. Page 2: picture B again.
     */
    private fun fixture(rotate: Int = 0): File {
        val doc = PDDocument()
        val one = PDPage(PDRectangle(595f, h)).also { it.rotation = rotate }
        val two = PDPage(PDRectangle(595f, h))
        doc.addPage(one); doc.addPage(two)
        val shared = plainImage(doc, picture(3, 40, 40))
        val form = PDFormXObject(doc).apply {
            bBox = PDRectangle(0f, 0f, 60f, 40f); resources = PDResources()
            val name = resources.add(jpegImage(doc, jpeg(4)))
            stream.createOutputStream().use { it.write("q 60 0 0 40 0 0 cm /${name.name} Do Q".toByteArray()) }
        }
        PDPageContentStream(doc, one).use { cs ->
            cs.drawImage(jpegImage(doc, a), 100f, 500f, 200f, 150f)
            cs.drawImage(shared, 350f, 600f, 80f, 80f)
            cs.saveGraphicsState(); cs.transform(Matrix(20f, 0f, 0f, 20f, 500f, 100f))
            @Suppress("DEPRECATION") cs.appendRawCommands("BI /W 2 /H 2 /CS /G /BPC 8 /F /AHx ID 00FFFF00> EI\n")
            cs.restoreGraphicsState()
            cs.saveGraphicsState(); cs.transform(Matrix.getTranslateInstance(450f, 300f)); cs.drawForm(form); cs.restoreGraphicsState()
            cs.saveGraphicsState(); cs.addRect(60f, 60f, 50f, 50f); cs.clip(); cs.drawImage(jpegImage(doc, jpeg(5)), 40f, 40f, 100f, 100f); cs.restoreGraphicsState()
            cs.saveGraphicsState(); cs.transform(Matrix.getRotateInstance(0.5, 300f, 300f)); cs.drawImage(jpegImage(doc, jpeg(6)), 0f, 0f, 60f, 40f); cs.restoreGraphicsState()
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 760f); cs.showText("Hello picture page"); cs.endText()
        }
        PDPageContentStream(doc, two).use { cs ->
            cs.drawImage(shared, 100f, 600f, 80f, 80f)
            cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 760f); cs.showText("Second page"); cs.endText()
        }
        return File(dir, "in$rotate.pdf").also { doc.save(it); doc.close() }
    }

    /** Stands in for the phone's: a JPEG as it is, a PNG without loss. */
    private val source = DocImages.Source { doc, file ->
        val bytes = file.readBytes()
        val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: return@Source null
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) jpegImage(doc, bytes, img.width, img.height) else plainImage(doc, img)
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }
    private fun save(input: File, m: DocModel, was: DocModel, name: String): Pair<File, DocSaver.Report> =
        File(dir, name).let { it to DocSaver.saveTo(input, m, it, DocSaver.Options(imageSource = source), was) }

    private fun holds(file: File, bytes: ByteArray): Boolean {
        val all = file.readBytes()
        val part = bytes.copyOfRange(bytes.size / 2, bytes.size / 2 + 48)
        return (0..all.size - part.size).any { i -> part.indices.all { all[i + it] == part[it] } }
    }

    /** Every picture object in [file], used or not: width, height and its samples' hash. */
    private fun stored(file: File): List<Triple<Int, Int, Int>> = PDDocument.load(file).use { doc ->
        doc.document.objects.mapNotNull { it.`object` as? COSStream }.filter { it.getCOSName(COSName.SUBTYPE) == COSName.IMAGE }
            .map { s -> Triple(s.getInt(COSName.WIDTH), s.getInt(COSName.HEIGHT), runCatching { s.createInputStream().use { it.readBytes() }.contentHashCode() }.getOrDefault(0)) }
    }

    private fun near(e: DocRect, r: DocRect) { assertEquals(e.left, r.left, 0.6f); assertEquals(e.top, r.top, 0.6f); assertEquals(e.right, r.right, 0.6f); assertEquals(e.bottom, r.bottom, 0.6f) }

    @Test fun picturesAreFoundWithTheirPlacesAndTheOnesThatAreLeftAlone() {
        val m = model(fixture())
        val images = m.pages[0].images
        assertEquals(listOf(0, 1, 2, 3, 4), images.filter { it.id >= 0 }.map { it.id })
        near(DocRect(100f, h - 650f, 300f, h - 500f), images[0].rect); assertNull(images[0].lock)
        near(DocRect(350f, h - 680f, 430f, h - 600f), images[1].rect); assertNull(images[1].lock)
        assertEquals(ImageLock.INLINE, images[2].lock)
        assertEquals(ImageLock.CLIPPED, images[3].lock)
        assertEquals(ImageLock.TURNED, images[4].lock)
        val inner = images.single { it.id < 0 }
        assertEquals(ImageLock.IN_DRAWING, inner.lock)
        near(DocRect(450f, h - 340f, 510f, h - 300f), inner.rect)
        assertEquals(1, m.pages[1].images.size)
        assertTrue(m.changedImages(m).isEmpty())
    }

    @Test fun aPictureAsLargeAsThePageIsNotOneToTakeHoldOf() {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        PDPageContentStream(doc, page).use { it.drawImage(jpegImage(doc, a), 0f, 0f, 595f, h) }
        val file = File(dir, "whole.pdf").also { doc.save(it); doc.close() }
        assertEquals(ImageLock.WHOLE_PAGE, model(file).pages[0].images.single().lock)
    }

    @Test fun aPictureMovedAndResizedIsDrawnAtItsNewPlace() {
        val input = fixture()
        val m = model(input)
        val to = DocRect(60f, 400f, 160f, 475f)
        val (out, report) = save(input, m.withImage(0, m.image(0, 0)!!.copy(rect = to)), m, "moved.pdf")
        assertEquals(1, report.imagesChanged); assertTrue(report.imagesFailed.isEmpty())
        val after = model(out)
        near(to, after.pages[0].images[0].rect)
        assertNull(after.pages[0].images[0].lock)
        // Everything else is where it was, and the picture is still the same one.
        near(m.pages[0].images[1].rect, after.pages[0].images[1].rect)
        assertTrue(holds(out, a))
        assertTrue("Hello picture page" in PDDocument.load(out).use { PDFTextStripper().getText(it) })
    }

    @Test fun aDeletedPictureIsOutOfThePageAndOutOfTheFile() {
        val input = fixture()
        assertTrue(holds(input, a))
        val m = model(input)
        val (out, report) = save(input, m.withImage(0, m.image(0, 0)!!.copy(deleted = true)), m, "deleted.pdf")
        assertEquals(1, report.imagesChanged)
        val after = model(out)
        // The others keep their order: B is now the page's first picture.
        near(m.pages[0].images[1].rect, after.pages[0].images[0].rect)
        assertEquals(4, after.pages[0].images.count { it.id >= 0 })
        assertFalse("the old picture's data is still in the saved file", holds(out, a))
        assertEquals(stored(input).size - 1, stored(out).size)
    }

    @Test fun aPictureAnotherPageStillDrawsStaysInTheFile() {
        val input = fixture()
        val m = model(input)
        val shared = stored(input).single { it.first == 40 && it.second == 40 }
        val (out, _) = save(input, m.withImage(0, m.image(0, 1)!!.copy(deleted = true)), m, "shared.pdf")
        val after = model(out)
        assertEquals(4, after.pages[0].images.count { it.id >= 0 })
        near(m.pages[1].images[0].rect, after.pages[1].images[0].rect)
        assertEquals(1, stored(out).count { it == shared })
        // Deleted from the second page too, nothing draws it: now it goes.
        val (gone, _) = save(out, after.withImage(1, after.image(1, 0)!!.copy(deleted = true)), after, "shared2.pdf")
        assertEquals(0, stored(gone).count { it == shared })
    }

    @Test fun aReplacedPictureIsTheNewOneAndTheOldOnesDataIsGone() {
        val input = fixture()
        val m = model(input)
        val file = File(dir, "new.jpg").also { it.writeBytes(c) }
        val was = m.image(0, 0)!!
        val to = DocRect(was.rect.left, was.rect.top, was.rect.left + 150f, was.rect.top + 100f)
        val (out, report) = save(input, m.withImage(0, was.copy(replacement = file.path, rect = to)), m, "replaced.pdf")
        assertEquals(1, report.imagesChanged)
        assertTrue(holds(out, c))
        assertFalse("the old picture's data is still in the saved file", holds(out, a))
        assertEquals(stored(input).size, stored(out).size)
        val after = model(out)
        near(to, after.pages[0].images[0].rect)
        assertNull(after.pages[0].images[0].lock)
        assertEquals(5, after.pages[0].images.count { it.id >= 0 })
    }

    @Test fun aPictureWithSeeThroughPartsReplacesOneWithoutLoss() {
        val input = fixture()
        val m = model(input)
        val file = File(dir, "new.png").also { ImageIO.write(picture(9, 64, 48), "png", it) }
        val (out, _) = save(input, m.withImage(0, m.image(0, 0)!!.copy(replacement = file.path)), m, "png.pdf")
        assertFalse(holds(out, a))
        assertTrue(stored(out).any { it.first == 64 && it.second == 48 })
    }

    @Test fun thePhonesOwnReaderTakesAJpegAsItIsAndAPngWithoutLoss() {
        val input = fixture()
        val m = model(input)
        val jpg = File(dir, "phone.jpg").also { it.writeBytes(c) }
        val out = File(dir, "phone.pdf")
        val report = DocSaver.saveTo(input, m.withImage(0, m.image(0, 0)!!.copy(replacement = jpg.path)), out, DocSaver.Options(), m)
        assertEquals(report.imagesFailed.toString(), 1, report.imagesChanged)
        assertTrue(holds(out, c)); assertFalse(holds(out, a))
        val png = File(dir, "phone.png").also { ImageIO.write(picture(9, 64, 48, alpha = true), "png", it) }
        val out2 = File(dir, "phone2.pdf")
        assertEquals(1, DocSaver.saveTo(input, m.withImage(0, m.image(0, 0)!!.copy(replacement = png.path)), out2, DocSaver.Options(), m).imagesChanged)
        assertTrue(stored(out2).any { it.first == 64 && it.second == 48 })
    }

    @Test fun picturesThatAreLeftAloneAreNotChangedAndTheSaveSaysSo() {
        val input = fixture()
        val m = model(input)
        val clipped = m.image(0, 3)!!
        val forced = m.withImage(0, clipped.copy(deleted = true))
        val (out, report) = save(input, forced, m, "locked.pdf")
        assertEquals(0, report.imagesChanged); assertEquals(listOf(0), report.imagesFailed)
        assertEquals(m.pages[0].images.map { it.rect to it.lock }, model(out).pages[0].images.map { it.rect to it.lock })
        // A replacement whose file is gone: the picture stays as it was.
        val (out2, report2) = save(input, m.withImage(0, m.image(0, 0)!!.copy(replacement = File(dir, "missing.jpg").path)), m, "missing.pdf")
        assertEquals(listOf(0), report2.imagesFailed)
        assertTrue(holds(out2, a))
    }

    @Test fun wordsAndAPictureChangedOnOnePageAreBothSaved() {
        val input = fixture()
        val m = model(input)
        val words = m.pages[0].textBlocks.first { "Hello" in it.text }
        val to = DocRect(60f, 400f, 160f, 475f)
        // Words no longer than before: the line does not wrap, so nothing below it is pushed down.
        val changed = m.withBlock(0, words.edited(listOf(words.paragraphs.single().withText("Hi picture page")))).withImage(0, m.image(0, 0)!!.copy(rect = to))
        val (out, report) = save(input, changed, m, "both.pdf")
        assertEquals(1, report.edited); assertEquals(1, report.imagesChanged)
        near(to, model(out).pages[0].images[0].rect)
        val text = PDDocument.load(out).use { PDFTextStripper().getText(it) }
        assertTrue(text, "Hi picture page" in text); assertFalse("Hello" in text)
    }

    @Test fun onATurnedPageAPictureStillGoesWhereItIsPut() {
        val input = fixture(rotate = 90)
        val m = model(input)
        val was = m.image(0, 0)!!
        assertNull(was.lock)
        val to = DocRect(was.rect.left + 40f, was.rect.top + 25f, was.rect.left + 40f + was.rect.width / 2f, was.rect.top + 25f + was.rect.height / 2f)
        val (out, _) = save(input, m.withImage(0, was.copy(rect = to)), m, "turned.pdf")
        near(to, model(out).pages[0].images[0].rect)
        // And a replacement stands upright as the page is read, in the box it was given.
        val file = File(dir, "new2.jpg").also { it.writeBytes(c) }
        val (out2, _) = save(input, m.withImage(0, was.copy(replacement = file.path, rect = to)), m, "turned2.pdf")
        near(to, model(out2).pages[0].images[0].rect)
        assertNull(model(out2).pages[0].images[0].lock)
    }

    @Test fun aPictureADrawingStillDrawsWithThePagesResourcesStays() {
        // An old way of writing a drawing: no resources of its own, the page's are used.
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        val resources = PDResources().also { page.resources = it }
        val picture = resources.add(jpegImage(doc, a))
        val form = PDFormXObject(doc).apply { bBox = PDRectangle(0f, 0f, 60f, 40f); stream.createOutputStream().use { it.write("q 60 0 0 40 0 0 cm /${picture.name} Do Q".toByteArray()) } }
        val drawing = resources.add(form)
        PDPageContentStream(doc, page).use { cs ->
            @Suppress("DEPRECATION") cs.appendRawCommands("q 200 0 0 150 100 500 cm /${picture.name} Do Q\nq 1 0 0 1 300 200 cm /${drawing.name} Do Q\n")
        }
        val input = File(dir, "bare.pdf").also { doc.save(it); doc.close() }
        val m = model(input)
        assertNull(m.image(0, 0)!!.lock)
        assertEquals(1, m.pages[0].images.count { it.lock == ImageLock.IN_DRAWING })
        val (out, report) = save(input, m.withImage(0, m.image(0, 0)!!.copy(deleted = true)), m, "bare_out.pdf")
        assertEquals(1, report.imagesChanged)
        val after = model(out)
        assertEquals(listOf(ImageLock.IN_DRAWING), after.pages[0].images.map { it.lock })
        assertTrue("the drawing still needs the picture", holds(out, a))
    }

    @Test fun aPageThumbnailThatStillShowsTheOldPictureGoesWithIt() {
        val input = fixture()
        val withThumb = File(dir, "thumb.pdf")
        PDDocument.load(input).use { doc ->
            doc.getPage(0).cosObject.setItem(COSName.getPDFName("Thumb"), jpegImage(doc, a).cosObject)
            doc.save(withThumb)
        }
        val m = model(withThumb)
        val (out, _) = save(withThumb, m.withImage(0, m.image(0, 0)!!.copy(deleted = true)), m, "thumb_out.pdf")
        assertFalse(holds(out, a))
        assertNotNull(model(out))
    }
}
