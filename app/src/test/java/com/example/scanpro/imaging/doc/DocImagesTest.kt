package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSInteger
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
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
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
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

    /** A paragraph as wide as its column and a picture under it; with [caption] a line under that, which makes them one block of text round the picture. */
    private fun column(caption: Boolean): File {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            for ((y, words) in listOf(700f to SENTENCE, 686f to SENTENCE) + if (caption) listOf(480f to "Caption line under it") else emptyList()) {
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, y); cs.showText(words); cs.endText()
            }
            cs.drawImage(jpegImage(doc, a), 100f, 520f, 200f, 150f)
        }
        return File(dir, "column$caption.pdf").also { doc.save(it); doc.close() }
    }

    /** [m] with three more lines' worth of words in the paragraph above the picture. */
    private fun grown(m: DocModel): DocModel {
        val words = m.pages[0].textBlocks.first { "quick" in it.text }
        val p = words.paragraphs.first()
        return m.withBlock(0, words.edited(listOf(p.withText(p.text + " " + List(3) { SENTENCE }.joinToString(" "))) + words.paragraphs.drop(1)))
    }

    @Test fun aPicturePlacedByHandStaysThereWhenTheTextAboveItGrows() {
        for (caption in listOf(false, true)) {
            val input = column(caption)
            val m = model(input)
            val to = DocRect(110f, 420f, 310f, 570f)
            val (out, report) = save(input, grown(m).withImage(0, m.image(0, 0)!!.copy(rect = to)), m, "placed.pdf")
            assertEquals(1, report.imagesChanged)
            assertTrue("${report.movedImages}", report.movedImages[0].orEmpty().isEmpty())
            near(to, model(out).image(0, 0)!!.rect)
            // The words under the picture still made room for the new ones above.
            fun lineTop(d: DocModel) = d.pages[0].textBlocks.flatMap { it.paragraphs }.first { "Caption" in it.text }.baseline
            if (caption) assertTrue(lineTop(model(out)) > lineTop(m) + 25f)
        }
    }

    @Test fun aPictureLeftAloneMovesWithTheTextAndTheReportSaysHowFar() {
        for (caption in listOf(false, true)) {
            val input = column(caption)
            val m = model(input)
            val was = m.image(0, 0)!!.rect
            val (out, report) = save(input, grown(m), m, "along.pdf")
            val dy = report.movedImages.getValue(0).getValue(0)
            assertTrue("moved $dy", dy > 25f)
            near(was.copy(top = was.top + dy, bottom = was.bottom + dy), model(out).image(0, 0)!!.rect)
            // Replaced by one of another shape, in the same place: it still goes with the text, as far.
            val file = File(dir, "tall.jpg").also { it.writeBytes(ScanPrint.jpegBytes(picture(7, 60, 120), 0.9f)) }
            val fitted = DocRect(was.centreX - 37.5f, was.top, was.centreX + 37.5f, was.bottom)
            val (out2, report2) = save(input, grown(m).withImage(0, m.image(0, 0)!!.copy(rect = fitted, replacement = file.path)), m, "along2.pdf")
            assertEquals(dy, report2.movedImages.getValue(0).getValue(0), 0.01f)
            near(fitted.copy(top = fitted.top + dy, bottom = fitted.bottom + dy), model(out2).image(0, 0)!!.rect)
        }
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

    // ---- Clips, shared lists, descriptions, Type 3 fonts ----

    private val im1 = COSName.getPDFName("Im1")

    /** A one-page PDF whose instructions are [content], with picture A as /Im1 and whatever [more] adds. */
    private fun raw(name: String, content: String, more: (PDDocument, PDPage) -> kotlin.Unit = { _, _ -> }): File {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        page.resources = PDResources().also { it.put(im1, jpegImage(doc, a)) }
        more(doc, page)
        page.setContents(PDStream(doc, ByteArrayInputStream(content.toByteArray(Charsets.ISO_8859_1))))
        return File(dir, name).also { doc.save(it); doc.close() }
    }

    private fun drawn(file: File) = PDDocument.load(file).use { doc -> DocObjects.scan(doc, 0).filter { it.kind == DocObjects.Kind.IMAGE } }

    @Test fun aPictureWithAClipOfItsOwnTakesTheClipWithIt() {
        // As most programs write a picture: its box as a clip, then the picture, in one group; and with a group inside.
        for ((k, content) in listOf(
            "q 72 500 200 150 re W n 200 0 0 150 72 500 cm /Im1 Do Q",
            "q 72 500 200 150 re W n q 200 0 0 150 72 500 cm /Im1 Do Q Q"
        ).withIndex()) {
            val input = raw("ownclip$k.pdf", content)
            val m = model(input)
            val was = m.image(0, 0)!!
            assertNull("own clip $k", was.lock)
            near(DocRect(72f, h - 650f, 272f, h - 500f), was.rect)
            // Dragged 250 points to the right and made larger: outside the old clip altogether.
            val to = DocRect(322f, 150f, 572f, 337.5f)
            val (out, report) = save(input, m.withImage(0, was.copy(rect = to)), m, "ownclip${k}_out.pdf")
            assertEquals(1, report.imagesChanged)
            val picture = drawn(out).single()
            near(to, picture.rect)
            // The clip went with it: it is the picture's box still, so all of the picture shows.
            near(to, picture.clip!!)
            assertFalse(picture.clipped)
            assertNull(model(out).image(0, 0)!!.lock)
            // Replaced by a picture of other proportions, fitted in a smaller box: clip and picture agree again.
            val file = File(dir, "clipnew$k.jpg").also { it.writeBytes(c) }
            val small = DocRect(100f, 400f, 220f, 480f)
            val (out2, _) = save(input, m.withImage(0, was.copy(replacement = file.path, rect = small)), m, "ownclip${k}_new.pdf")
            val replaced = drawn(out2).single()
            near(small, replaced.rect); near(small, replaced.clip!!)
            assertTrue(holds(out2, c)); assertFalse(holds(out2, a))
        }
    }

    @Test fun aPictureUnderAnyOtherClipOrASoftMaskIsLeftAlone() {
        val locked = mapOf(
            "others are drawn under the clip" to "q 50 450 300 300 re W n 60 460 10 10 re f q 200 0 0 150 72 500 cm /Im1 Do Q Q",
            "the clip crops the picture" to "q 100 520 100 80 re W n 200 0 0 150 72 500 cm /Im1 Do Q",
            "the clip is set outside any group" to "72 500 200 150 re W n q 200 0 0 150 72 500 cm /Im1 Do Q",
            "the clip is not a rectangle" to "q 60 490 m 290 490 l 172 900 l h W n 200 0 0 150 72 500 cm /Im1 Do Q",
            "a second clip narrows it" to "q 60 490 230 170 re W n 72 500 200 150 re W n 200 0 0 150 72 500 cm /Im1 Do Q",
            "a clip from outside holds it" to "q 50 450 300 300 re W n q 72 500 200 150 re W n 200 0 0 150 72 500 cm /Im1 Do Q Q Q"
        )
        for ((why, content) in locked) {
            val input = raw("clip.pdf", content)
            val m = model(input)
            assertEquals(why, ImageLock.CLIPPED, m.image(0, 0)!!.lock)
            // Forced all the same, it is refused and stays where it was.
            val (out, report) = save(input, m.withImage(0, m.image(0, 0)!!.copy(rect = DocRect(322f, 150f, 572f, 337.5f))), m, "clip_out.pdf")
            assertEquals(why, 0, report.imagesChanged); assertEquals(why, listOf(0), report.imagesFailed)
            near(m.image(0, 0)!!.rect, model(out).image(0, 0)!!.rect)
        }
        // A soft mask in force (set by a graphics state) hides whatever leaves its shape.
        val masked = raw("mask.pdf", "q /GS1 gs 200 0 0 150 72 500 cm /Im1 Do Q") { doc, page ->
            val group = PDFormXObject(doc).apply { bBox = PDRectangle(0f, 0f, 595f, h) }
            group.cosObject.setItem(COSName.GROUP, COSDictionary().apply { setItem(COSName.S, COSName.getPDFName("Transparency")) })
            val mask = COSDictionary().apply { setItem(COSName.TYPE, COSName.getPDFName("Mask")); setItem(COSName.S, COSName.LUMINOSITY); setItem(COSName.G, group.cosObject) }
            val state = COSDictionary().apply { setItem(COSName.TYPE, COSName.getPDFName("ExtGState")); setItem(COSName.SMASK, mask) }
            page.resources.cosObject.setItem(COSName.EXT_G_STATE, COSDictionary().apply { setItem(COSName.getPDFName("GS1"), state) })
        }
        assertEquals(ImageLock.CLIPPED, model(masked).image(0, 0)!!.lock)
        // A clip that leaves none of the page out is no clip: the picture moves as any other.
        val whole = raw("wholeclip.pdf", "q 0 0 595 842 re W n q 200 0 0 150 72 500 cm /Im1 Do Q Q")
        val m = model(whole)
        assertNull(m.image(0, 0)!!.lock)
        val to = DocRect(322f, 150f, 572f, 337.5f)
        val (out, _) = save(whole, m.withImage(0, m.image(0, 0)!!.copy(rect = to)), m, "wholeclip_out.pdf")
        near(to, drawn(out).single().rect)
    }

    @Test fun aListOfPicturesSharedByTwoPagesKeepsWhatTheOtherPageDraws() {
        // Two pages, each with resources of its own, both pointing at one and the same list of pictures.
        val doc = PDDocument()
        val shared = COSDictionary().also { it.setItem(im1, jpegImage(doc, a).cosObject) }
        repeat(2) {
            val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
            page.resources = PDResources().also { it.cosObject.setItem(COSName.XOBJECT, shared) }
            page.setContents(PDStream(doc, ByteArrayInputStream("q 200 0 0 150 100 500 cm /Im1 Do Q".toByteArray())))
        }
        val m = DocExtractor.extract(doc)
        val report = DocSaver.save(doc, m.withImage(0, m.image(0, 0)!!.copy(deleted = true)), DocSaver.Options(imageSource = source), m)
        assertEquals(1, report.imagesChanged)
        val out = File(dir, "sharedlist.pdf").also { doc.save(it) }
        doc.close()
        val after = model(out)
        assertTrue(after.pages[0].images.isEmpty())
        assertNull("the other page's picture is still drawn", after.pages[1].images.single().lock)
        assertTrue(holds(out, a))
    }

    @Test fun aDrawingThatUsesTheSameListKeepsWhatItDraws() {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        val shared = COSDictionary().also { it.setItem(im1, jpegImage(doc, a).cosObject) }
        val form = PDFormXObject(doc).apply {
            bBox = PDRectangle(0f, 0f, 60f, 40f)
            cosObject.setItem(COSName.RESOURCES, COSDictionary().apply { setItem(COSName.XOBJECT, shared) })
            stream.createOutputStream().use { it.write("q 60 0 0 40 0 0 cm /Im1 Do Q".toByteArray()) }
        }
        shared.setItem(COSName.getPDFName("Fm1"), form.cosObject)
        page.resources = PDResources().also { it.cosObject.setItem(COSName.XOBJECT, shared) }
        page.setContents(PDStream(doc, ByteArrayInputStream("q 200 0 0 150 100 500 cm /Im1 Do Q q 1 0 0 1 300 200 cm /Fm1 Do Q".toByteArray())))
        val m = DocExtractor.extract(doc)
        assertEquals(listOf(null, ImageLock.IN_DRAWING), m.pages[0].images.map { it.lock })
        DocSaver.save(doc, m.withImage(0, m.image(0, 0)!!.copy(deleted = true)), DocSaver.Options(imageSource = source), m)
        val out = File(dir, "formlist.pdf").also { doc.save(it) }
        doc.close()
        assertEquals(listOf(ImageLock.IN_DRAWING), model(out).pages[0].images.map { it.lock })
        assertTrue("the drawing still needs the picture", holds(out, a))
    }

    /**
     * Only these names are kept of each page while a picture is taken out, not the page's instructions. The memory that
     * saves in a long document cannot be asserted reliably here.
     */
    @Test fun theNamesAPageDrawsAreTheOnesBeforeEachDo() {
        val tokens = PDFStreamParser("/Im1 Do q /F1 12 Tf /Im2 Do Q /Im3 gs".toByteArray()).also { it.parse() }.tokens
        assertEquals(setOf(COSName.getPDFName("Im1"), COSName.getPDFName("Im2")), DocImages.drawnNames(tokens))
        assertEquals(emptySet<COSName>(), DocImages.drawnNames(emptyList()))
    }

    @Test fun aPictureAnotherPageOnlyListsDoesNotStayInTheFile() {
        // Page 2's own resources name the picture but nothing on page 2 draws it: that entry alone would keep its data.
        val doc = PDDocument()
        val one = PDPage(PDRectangle(595f, h)); val two = PDPage(PDRectangle(595f, h))
        doc.addPage(one); doc.addPage(two)
        val image = jpegImage(doc, a)
        PDPageContentStream(doc, one).use { it.drawImage(image, 100f, 500f, 200f, 150f) }
        two.resources = PDResources().also { it.put(COSName.getPDFName("ImX"), image) }
        PDPageContentStream(doc, two).use { cs -> cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 760f); cs.showText("Second page"); cs.endText() }
        val input = File(dir, "listed.pdf").also { doc.save(it); doc.close() }
        assertTrue(holds(input, a))
        val m = model(input)
        val (out, _) = save(input, m.withImage(0, m.image(0, 0)!!.copy(deleted = true)), m, "listed_out.pdf")
        assertFalse("the old picture's data is still in the saved file", holds(out, a))
        assertTrue("Second page" in PDDocument.load(out).use { PDFTextStripper().getText(it) })
    }

    @Test fun theWordsThatDescribedAPictureGoWithIt() {
        val xmp = "<?xpacket begin='' id='W5M0MpCehiHzreSzNTczkc9d'?><x:xmpmeta xmlns:x='adobe:ns:meta/'><rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#'>" +
            "<rdf:Description rdf:about='' xmlns:xmp='http://ns.adobe.com/xap/1.0/'><xmp:Thumbnails><rdf:Alt><rdf:li>THUMBNAILDATA12345</rdf:li></rdf:Alt></xmp:Thumbnails>" +
            "<xmp:CreatorTool>Kept tool name</xmp:CreatorTool></rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end='w'?>"
        val content = "/Figure <</MCID 0 /Alt (Inline alt wording) /ActualText (Inline actual wording)>> BDC q 200 0 0 150 100 500 cm /Im1 Do Q EMC\n" +
            "/Figure /MC0 BDC q 100 0 0 80 350 500 cm /Im2 Do Q EMC\n/Figure <</MCID 5>> BDC q 50 0 0 40 100 300 cm /Im3 Do Q EMC\n"
        val input = raw("tagged.pdf", content) { doc, page ->
            page.resources.put(COSName.getPDFName("Im2"), jpegImage(doc, jpeg(8)))
            page.resources.put(COSName.getPDFName("Im3"), jpegImage(doc, jpeg(9)))
            page.resources.cosObject.setItem(COSName.PROPERTIES, COSDictionary().apply {
                setItem(COSName.getPDFName("MC0"), COSDictionary().apply { setInt(COSName.MCID, 1); setString(COSName.ALT, "Listed alt wording") })
            })
            val root = COSDictionary().apply { setItem(COSName.TYPE, COSName.STRUCT_TREE_ROOT) }
            fun figure(words: String, kids: COSBase, onPage: Boolean) = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.getPDFName("StructElem")); setItem(COSName.S, COSName.getPDFName("Figure")); setItem(COSName.getPDFName("P"), root)
                if (onPage) setItem(COSName.PG, page.cosObject)
                setItem(COSName.K, kids)
                setString(COSName.ALT, "$words alt wording"); setString(COSName.ACTUAL_TEXT, "$words actual wording"); setString(COSName.E, "$words expansion wording")
            }
            val reference = COSDictionary().apply { setItem(COSName.TYPE, COSName.getPDFName("MCR")); setInt(COSName.MCID, 1); setItem(COSName.PG, page.cosObject) }
            root.setItem(COSName.K, COSArray().apply {
                add(figure("Tree", COSInteger.get(0), onPage = true)); add(figure("Second", reference, onPage = false)); add(figure("Kept", COSInteger.get(5), onPage = true))
            })
            doc.documentCatalog.cosObject.setItem(COSName.STRUCT_TREE_ROOT, root)
            doc.documentCatalog.metadata = PDMetadata(doc, ByteArrayInputStream(xmp.toByteArray()))
        }
        val gone = listOf(
            "Inline alt wording", "Inline actual wording", "Tree alt wording", "Tree actual wording", "Tree expansion wording", "Listed alt wording",
            "Second alt wording", "Second actual wording", "THUMBNAILDATA12345"
        )
        for (words in gone + "Kept alt wording" + "Kept tool name") assertTrue(words, PdfByteScan.contains(input, words))
        val m = model(input)
        val file = File(dir, "tagnew.jpg").also { it.writeBytes(c) }
        // The first picture taken off, the second replaced, the third left as it is.
        val changed = m.withImage(0, m.image(0, 0)!!.copy(deleted = true)).withImage(0, m.image(0, 1)!!.copy(replacement = file.path))
        val (out, report) = save(input, changed, m, "tagged_out.pdf")
        assertEquals(2, report.imagesChanged)
        for (words in gone) assertFalse("'$words' is still in the saved file", PdfByteScan.contains(out, words))
        assertTrue(PdfByteScan.contains(out, "Kept alt wording")); assertTrue(PdfByteScan.contains(out, "Kept tool name"))
        assertEquals(2, model(out).pages[0].images.size)
    }

    /** A searchable scan that does not fill its page: a till receipt on A4 with its hidden words, a hidden word beside it, and a line of print. */
    private fun receipt(): File {
        val doc = PDDocument()
        val page = PDPage(PDRectangle(595f, h)); doc.addPage(page)
        fun words(cs: PDPageContentStream, x: Float, y: Float, text: String, hidden: Boolean) {
            cs.beginText(); cs.setRenderingMode(if (hidden) RenderingMode.NEITHER else RenderingMode.FILL)
            cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(x, y); cs.showText(text); cs.endText()
        }
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(jpegImage(doc, a), 160f, 40f, 280f, 740f)
            words(cs, 200f, 500f, "TOTAL 1234", hidden = true)
            words(cs, 200f, 470f, "Thank you", hidden = true)
            words(cs, 470f, 300f, "Beside", hidden = true)
            // One instruction that reaches from the picture to the margin.
            cs.beginText(); cs.setRenderingMode(RenderingMode.NEITHER); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(300f, 200f)
            cs.showTextWithPositioning(arrayOf<Any>("Across", -12000f, "Margin")); cs.endText()
            words(cs, 40f, 805f, "Hello printed line", hidden = false)
        }
        doc.documentInformation.title = "TOTAL 1234"
        return File(dir, "receipt.pdf").also { doc.save(it); doc.close() }
    }

    private fun textOf(file: File) = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    @Test fun theHiddenWordsOfAScanGoWithItsPicture() {
        val input = receipt()
        val m = model(input)
        assertEquals(PageKind.MIXED, m.pages[0].kind)
        val was = m.image(0, 0)!!
        assertNull(was.lock)
        val file = File(dir, "receiptnew.jpg").also { it.writeBytes(c) }
        val print = m.pages[0].textBlocks.first { "Hello" in it.text }
        // Reworded: no longer than before, or ([long]) so long that what stands under it moves down or on to a new page.
        fun reworded(d: DocModel, long: Int = 0) =
            d.withBlock(0, print.edited(listOf(print.paragraphs.first().withText("Hi printed line" + (" " + SENTENCE).repeat(long))) + print.paragraphs.drop(1)))
        val off = m.withImage(0, was.copy(deleted = true))
        val other = m.withImage(0, was.copy(replacement = file.path))
        for ((name, changed) in listOf("off" to off, "other" to other, "offwords" to reworded(off), "otherwords" to reworded(other), "offlong" to reworded(off, 6), "offlonger" to reworded(off, 40))) {
            val (out, report) = save(input, changed, m, "receipt_$name.pdf")
            assertEquals(name, 1, report.imagesChanged); assertTrue(name, report.imagesFailed.isEmpty()); assertTrue(name, report.hiddenWordsLeft.isEmpty())
            val text = textOf(out)
            for (gone in listOf("TOTAL", "1234", "Thank", "Across")) assertFalse("$name: '$gone' is still in $text", gone in text)
            for (kept in listOf("Beside", "Margin", if (name == "off" || name == "other") "Hello printed line" else "Hi printed line")) assertTrue("$name: '$kept' is not in $text", kept in text)
            if (name == "offlonger") continue
            // What is left hidden is still hidden, beside where the picture was.
            val hidden = PDDocument.load(out).use { com.example.scanpro.imaging.PdfTextEditor.spans(it, 0) }.filter { it.invisible }
            assertEquals(name, setOf("Beside", "Margin"), hidden.map { it.text.trim() }.toSet())
            assertTrue(name, hidden.all { it.left > 440f })
            assertNull(name, PDDocument.load(out).use { it.documentInformation.title })
        }
    }

    @Test fun hiddenWordsThatCannotBeCutAreToldApartFromAPictureThatCouldNotBeChanged() {
        // The hidden words stand in a transparency group, which is never drawn into the page, so they cannot be cut.
        val input = raw("grouped.pdf", "q 280 0 0 740 160 40 cm /Im1 Do Q\n/Fm1 Do\nBT /F1 12 Tf 40 805 Td (Hello printed line) Tj ET\n") { doc, page ->
            page.resources.put(COSName.getPDFName("F1"), PDType1Font.HELVETICA)
            val form = PDFormXObject(PDStream(doc, ByteArrayInputStream("BT 3 Tr /F1 12 Tf 200 500 Td (TOTAL 1234) Tj ET".toByteArray())))
            form.bBox = PDRectangle(595f, h)
            form.resources = PDResources().also { it.put(COSName.getPDFName("F1"), PDType1Font.HELVETICA) }
            form.cosObject.setItem(COSName.GROUP, COSDictionary().apply { setItem(COSName.S, COSName.TRANSPARENCY) })
            page.resources.put(COSName.getPDFName("Fm1"), form)
        }
        val m = model(input)
        val print = m.pages[0].textBlocks.first { "Hello" in it.text }
        val off = m.withImage(0, m.image(0, 0)!!.copy(deleted = true))
        AppStrings.init(context)
        // Alone, and with the page's text edited too: the two places the hidden words are cut.
        val reworded = off.withBlock(0, print.edited(listOf(print.paragraphs.first().withText("Hi printed line"))))
        for ((name, changed) in listOf("alone" to off, "words" to reworded)) {
            val (out, report) = save(input, changed, m, "grouped_$name.pdf")
            assertTrue(name, model(out).pages[0].images.isEmpty())
            assertTrue(name, "TOTAL 1234" in textOf(out))
            assertEquals(name, 1, report.imagesChanged); assertEquals(name, emptyList<Int>(), report.imagesFailed)
            assertEquals(name, listOf(0), report.hiddenWordsLeft)
            assertEquals(name, listOf(context.getString(R.string.doc_image_hidden_left, 1)), DocEditTool.notes(report))
        }
    }

    @Test fun aScansPictureOnlyMovedKeepsItsHiddenWords() {
        val input = receipt()
        val m = model(input)
        val was = m.image(0, 0)!!
        val (out, report) = save(input, m.withImage(0, was.copy(rect = DocRect(20f, was.rect.top, 300f, was.rect.bottom))), m, "receipt_moved.pdf")
        assertEquals(1, report.imagesChanged); assertTrue(report.imagesFailed.isEmpty())
        val text = textOf(out)
        for (kept in listOf("TOTAL 1234", "Thank you", "Beside", "Across", "Margin")) assertTrue("'$kept' is not in $text", kept in text)
        assertEquals("TOTAL 1234", PDDocument.load(out).use { it.documentInformation.title })
    }

    @Test fun aLockedPictureAsLargeAsThePageIsStillThePageItself() {
        // Inline and as large as the page: taps on it must go on working as taps on the page, not say "can't be changed".
        val input = raw("wholeinline.pdf", "q 595 0 0 842 0 0 cm BI /W 2 /H 2 /CS /G /BPC 8 /F /AHx ID 00FFFF00> EI Q")
        assertEquals(listOf(ImageLock.WHOLE_PAGE), model(input).pages[0].images.map { it.lock })
        val cropped = raw("wholecropped.pdf", "q 10 10 575 822 re W n 595 0 0 842 0 0 cm /Im1 Do Q")
        assertEquals(listOf(ImageLock.WHOLE_PAGE), model(cropped).pages[0].images.map { it.lock })
    }

    @Test fun theGlyphsOfAType3FontAreNotThePagesInstructionsNorItsPictures() {
        // Each letter of a Type 3 font is drawn by instructions of its own (here a box and a bitmap), run by the same reader.
        val input = raw("type3.pdf", "BT /F1 12 Tf 72 700 Td (aaaa) Tj ET\nq 200 0 0 150 100 400 cm /Im1 Do Q\n") { doc, page ->
            val glyph = doc.document.createCOSStream().also { s ->
                s.createOutputStream().use { it.write("1000 0 d0 0 0 750 750 re f q 500 0 0 500 100 100 cm BI /W 2 /H 2 /CS /G /BPC 8 /F /AHx ID 00FFFF00> EI Q".toByteArray()) }
            }
            fun numbers(vararg v: Float) = COSArray().apply { v.forEach { add(COSFloat(it)) } }
            val font = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TYPE3)
                setItem(COSName.FONT_BBOX, numbers(0f, 0f, 1000f, 1000f)); setItem(COSName.FONT_MATRIX, numbers(0.001f, 0f, 0f, 0.001f, 0f, 0f))
                setItem(COSName.CHAR_PROCS, COSDictionary().apply { setItem(COSName.getPDFName("a"), glyph) })
                setItem(COSName.ENCODING, COSDictionary().apply {
                    setItem(COSName.TYPE, COSName.ENCODING); setItem(COSName.DIFFERENCES, COSArray().apply { add(COSInteger.get(97)); add(COSName.getPDFName("a")) })
                })
                setInt(COSName.FIRST_CHAR, 97); setInt(COSName.LAST_CHAR, 97); setItem(COSName.WIDTHS, numbers(1000f)); setItem(COSName.RESOURCES, COSDictionary())
            }
            page.resources.cosObject.setItem(COSName.FONT, COSDictionary().apply { setItem(COSName.getPDFName("F1"), font) })
        }
        // BT Tf Td Tj ET q cm Do Q: the picture is the page's eighth instruction, whatever the letters before it ran.
        assertEquals(7, drawn(input).single().firstOp)
        val m = model(input)
        assertEquals("the letters' bitmaps are not pictures of the page", listOf(0), m.pages[0].images.map { it.id })
        assertNull(m.image(0, 0)!!.lock)
        val to = DocRect(300f, 500f, 500f, 650f)
        val (out, report) = save(input, m.withImage(0, m.image(0, 0)!!.copy(rect = to)), m, "type3_out.pdf")
        assertEquals(report.imagesFailed.toString(), 1, report.imagesChanged)
        near(to, model(out).image(0, 0)!!.rect)
    }

    /** The instruction names of page 1's own content, in order: what [DocObjects.rewrite] looks an object's instructions up in. */
    private fun instructions(file: File): List<String> = PDDocument.load(file).use { doc ->
        PDFStreamParser(doc.getPage(0)).also { it.parse() }.tokens.filterIsInstance<Operator>().map { it.name }
    }

    @Test fun instructionsThatStandForOthersAreCountedOnce() {
        // PDFBox runs T*, TD, ' and " and the paths' s, b and b* as the operators they stand for, through the same reader.
        val input = raw(
            "shorthand.pdf",
            "BT /F1 12 Tf 14 TL 72 760 Td (One) Tj T* (Two) Tj 0 -14 TD (Three) Tj (Four) ' 0 0 (Five) \" ET\n" +
                "72 600 m 300 600 l s 72 400 50 20 re b 172 400 50 20 re b*\nq 120 0 0 80 72 500 cm /Im1 Do Q\n"
        ) { _, page -> page.resources.put(COSName.getPDFName("F1"), PDType1Font.HELVETICA) }
        val names = instructions(input)
        val objects = PDDocument.load(input).use { DocObjects.scan(it, 0) }
        assertEquals(listOf("m s", "re b", "re b*", "Do Do"), objects.map { "${names.getOrNull(it.firstOp)} ${names.getOrNull(it.lastOp)}" })
        val m = model(input)
        val read = m.pages[0].textBlocks.flatMap { b -> b.paragraphs.map { it.text } }.joinToString(" ")
        for (word in listOf("One", "Two", "Three", "Four", "Five")) assertTrue("$word in: $read", word in read)
        assertNull(m.image(0, 0)!!.lock)
        val to = DocRect(300f, 500f, 420f, 580f)
        val (out, report) = save(input, m.withImage(0, m.image(0, 0)!!.copy(rect = to)), m, "shorthand_out.pdf")
        assertTrue(report.imagesFailed.toString(), report.imagesFailed.isEmpty())
        assertEquals(1, report.imagesChanged)
        near(to, model(out).image(0, 0)!!.rect)
        val words = PDDocument.load(out).use { PDFTextStripper().getText(it) }
        for (word in listOf("One", "Two", "Three", "Four", "Five")) assertTrue(word, word in words)
    }

    private companion object {
        const val SENTENCE = "The quick brown fox jumps over the lazy dog and then sleeps in the warm sun all day"
    }
}
