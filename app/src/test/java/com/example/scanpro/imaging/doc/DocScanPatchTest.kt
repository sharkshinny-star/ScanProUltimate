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
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDDeviceRGB
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** [img] as a JPEG at [quality] (0 to 1), through ImageIO. */
private fun jpeg(img: BufferedImage, quality: Float): ByteArray {
    val writer = ImageIO.getImageWritersByFormatName("jpg").next()
    val out = ByteArrayOutputStream()
    ImageIO.createImageOutputStream(out).use { ios ->
        writer.output = ios
        val param = writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality }
        writer.write(null, IIOImage(img, null, null), param)
    }
    writer.dispose()
    return out.toByteArray()
}

/**
 * Document mode R6: editing the hidden OCR words of a scanned page. The old ink is painted out of the photo with the
 * paper colour (not covered), the old OCR words are gone from the file, the new words are text, and the rest of the
 * scan and its OCR are left alone. No OpenCV: the scans are made here, pixel by pixel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocScanPatchTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    private companion object {
        const val W = 595
        const val H = 842
        /** Off-white paper with a little grain, and dark ink. */
        const val PAPER = 0xF3EFE6
        const val INK = 0x1E1E28
        const val LINE1 = "Invoice number 4471 is due"
        const val LINE2 = "Please pay the full amount by Friday"
        const val OTHER = "Untouched footer words remain"
        const val X = 80f
        const val SIZE = 12f
        val TOPS = floatArrayOf(200f, 216f)
        const val OTHER_BASE = 520f
    }

    /** JPEG through the desktop's ImageIO, the phone's codec stand-in on the JVM. */
    private object ImageIoCodec : DocScanPatch.Codec {
        override fun decodeJpeg(bytes: ByteArray, comps: Int): DocScanPatch.Raster? {
            val img = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
            val data = ByteArray(img.width * img.height * comps)
            var o = 0
            for (y in 0 until img.height) for (x in 0 until img.width) {
                val p = img.getRGB(x, y)
                if (comps == 1) data[o++] = (p shr 16).toByte()
                else { data[o++] = (p shr 16).toByte(); data[o++] = (p shr 8).toByte(); data[o++] = p.toByte() }
            }
            return DocScanPatch.Raster(img.width, img.height, comps, 8, data)
        }

        override fun encodeJpeg(raster: DocScanPatch.Raster, quality: Int): ByteArray? {
            val img = BufferedImage(raster.width, raster.height, if (raster.comps == 1) BufferedImage.TYPE_BYTE_GRAY else BufferedImage.TYPE_INT_RGB)
            for (y in 0 until raster.height) for (x in 0 until raster.width) {
                val p = raster.pixel(x, y)
                img.setRGB(x, y, if (raster.comps == 1) (p[0] shl 16) or (p[0] shl 8) or p[0] else (p[0] shl 16) or (p[1] shl 8) or p[2])
            }
            return jpeg(img, quality / 100f)
        }
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docscan").apply { deleteRecursively(); mkdirs() }
    }

    private fun width(s: String) = PDType1Font.HELVETICA.getStringWidth(s) / 1000f * SIZE

    /** Paper with grain, and ink under each word (rows from baseline − 9 to baseline + 2), one pixel per point. */
    private fun scanPixels(): IntArray {
        val px = IntArray(W * H) { i -> val g = ((i * 7 + i / W * 3) % 5) - 2; rgbPlus(PAPER, g) }
        fun ink(x0: Float, text: String, base: Float) {
            for (y in (base - 9).toInt()..(base + 2).toInt()) for (x in x0.toInt() until (x0 + width(text)).toInt()) {
                // Letters, not a bar: every third column is paper.
                if (x % 3 != 0) px[y * W + x] = INK
            }
        }
        ink(X, LINE1, TOPS[0]); ink(X, LINE2, TOPS[1]); ink(X, OTHER, OTHER_BASE)
        return px
    }

    private fun rgbPlus(rgb: Int, d: Int) = (((rgb shr 16) + d).coerceIn(0, 255) shl 16) or ((((rgb shr 8) and 0xFF) + d).coerceIn(0, 255) shl 8) or ((rgb and 0xFF) + d).coerceIn(0, 255)

    /** A scanned page: the photo over the whole page and the OCR words hidden over it. [asJpeg]: the photo is a JPEG. */
    private fun scanned(asJpeg: Boolean, name: String): File = PDDocument().use { doc ->
        val page = PDPage(PDRectangle(W.toFloat(), H.toFloat()))
        doc.addPage(page)
        val px = scanPixels()
        val image = if (asJpeg) {
            val img = BufferedImage(W, H, BufferedImage.TYPE_INT_RGB).apply { setRGB(0, 0, W, H, px, 0, W) }
            PDImageXObject(doc, ByteArrayInputStream(jpeg(img, 0.9f)), COSName.DCT_DECODE, W, H, 8, PDDeviceRGB.INSTANCE)
        } else {
            val stream: COSStream = doc.document.createCOSStream()
            stream.setItem(COSName.TYPE, COSName.XOBJECT); stream.setItem(COSName.SUBTYPE, COSName.IMAGE)
            stream.setInt(COSName.WIDTH, W); stream.setInt(COSName.HEIGHT, H); stream.setInt(COSName.BITS_PER_COMPONENT, 8)
            stream.setItem(COSName.COLORSPACE, COSName.DEVICERGB)
            stream.createOutputStream(COSName.FLATE_DECODE).use { o -> for (p in px) { o.write(p shr 16); o.write(p shr 8); o.write(p) } }
            PDImageXObject(PDStream(stream), null)
        }
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(image, 0f, 0f, W.toFloat(), H.toFloat())
            fun hidden(text: String, base: Float) {
                cs.beginText(); cs.setRenderingMode(RenderingMode.NEITHER); cs.setFont(PDType1Font.HELVETICA, SIZE)
                cs.newLineAtOffset(X, H - base); cs.showText(text); cs.endText()
            }
            hidden(LINE1, TOPS[0]); hidden(LINE2, TOPS[1]); hidden(OTHER, OTHER_BASE)
        }
        File(dir, name).also { doc.save(it) }
    }

    private fun model(file: File) = PDDocument.load(file).use { DocExtractor.extract(it) }

    private fun ocrBlock(m: DocModel, word: String) = m.pages[0].textBlocks.first { it.kind == BlockKind.OCR && word in it.text }

    private fun save(input: File, text: String?, name: String): Pair<File, DocSaver.Report> {
        val m = model(input)
        val b = ocrBlock(m, "4471")
        // The paragraph (or two) of the first two lines changes; the footer paragraph further down stays.
        val hit = b.paragraphs.filter { "4471" in it.text || "Friday" in it.text }
        val kept = b.paragraphs.filter { it !in hit }
        val at = b.paragraphs.indexOf(hit.first())
        val replaced = if (text == null) kept else kept.toMutableList().apply { add(at, hit.first().withText(text)) }
        val changed = b.edited(replaced)
        val out = File(dir, name)
        return out to DocSaver.saveTo(input, m.withBlock(0, changed), out, DocSaver.Options(scanCodec = ImageIoCodec), m)
    }

    /** The scan's pixels in the saved file, as 0xRRGGBB. */
    private fun pixels(file: File): Pair<IntArray, COSName?> = PDDocument.load(file).use { doc ->
        val scan = DocScanPatch.findScan(doc, 0)!!
        val filter = scan.image.stream.filters?.lastOrNull()
        val px = IntArray(W * H)
        if (filter == COSName.DCT_DECODE) {
            val raster = ImageIoCodec.decodeJpeg(scan.image.stream.createInputStream(listOf(COSName.DCT_DECODE.name)).use { it.readBytes() }, 3)!!
            for (y in 0 until H) for (x in 0 until W) { val p = raster.pixel(x, y); px[y * W + x] = (p[0] shl 16) or (p[1] shl 8) or p[2] }
        } else {
            val raw = scan.image.cosObject.createInputStream().use { it.readBytes() }
            for (i in 0 until W * H) px[i] = ((raw[i * 3].toInt() and 0xFF) shl 16) or ((raw[i * 3 + 1].toInt() and 0xFF) shl 8) or (raw[i * 3 + 2].toInt() and 0xFF)
        }
        assertEquals("never upscaled", W, scan.image.width)
        px to filter
    }

    private fun near(a: Int, b: Int, tolerance: Int) =
        abs((a shr 16) - (b shr 16)) <= tolerance && abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) <= tolerance && abs((a and 0xFF) - (b and 0xFF)) <= tolerance

    /** Pixels of the ink under [text] at [base] that are not paper (within [tolerance]). */
    private fun inkLeft(px: IntArray, text: String, base: Float, tolerance: Int): Int {
        var n = 0
        for (y in (base - 9).toInt()..(base + 2).toInt()) for (x in X.toInt() until (X + width(text)).toInt()) if (!near(px[y * W + x], PAPER, tolerance)) n++
        return n
    }

    private fun text(file: File) = PDDocument.load(file).use { PDFTextStripper().getText(it) }

    @Test fun scannedPagesAreToldFromNormalOnes() {
        val scan = model(scanned(false, "detect.pdf")).pages[0]
        assertEquals(PageKind.SCANNED, scan.kind)
        assertTrue(DocScanPatch.editable(scan))
        assertFalse(DocScanPatch.scanWithoutText(scan))
        val letter = model(DocFixtures.letter(dir)).pages[0]
        assertTrue(letter.kind != PageKind.SCANNED)
        assertFalse(DocScanPatch.editable(letter))
        // A photo with no OCR words: a scan, but nothing to edit.
        val bare = PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).also { doc.addPage(it) }
            val img = BufferedImage(60, 80, BufferedImage.TYPE_INT_RGB)
            PDPageContentStream(doc, page).use { it.drawImage(PDImageXObject(doc, ByteArrayInputStream(jpeg(img, 0.8f)), COSName.DCT_DECODE, 60, 80, 8, PDDeviceRGB.INSTANCE), 0f, 0f, 595f, 842f) }
            File(dir, "bare.pdf").also { doc.save(it) }
        }
        val barePage = model(bare).pages[0]
        assertTrue(DocScanPatch.scanWithoutText(barePage))
        assertFalse(DocScanPatch.editable(barePage))
        // Hidden words over a small picture are not a scan.
        assertTrue(DocScanPatch.findScan(PDDocument.load(DocFixtures.letter(dir)), 0) == null)
    }

    @Test fun editedLinesArePaperAndOldOcrWordsAreGoneFromTheFile() {
        val input = scanned(false, "flate.pdf")
        val (out, report) = save(input, "Invoice number 9902 is due now", "flate_out.pdf")
        assertEquals(1, report.scanEdited)
        assertTrue(report.scanFailed.isEmpty() && report.scanTooLong.isEmpty())
        val (px, filter) = pixels(out)
        assertEquals("lossless stays lossless", COSName.FLATE_DECODE, filter)
        // Old ink painted with the paper's colour (its median, not white), on both lines of the block.
        assertEquals(0, inkLeft(px, LINE1, TOPS[0], 3))
        assertEquals(0, inkLeft(px, LINE2, TOPS[1], 3))
        assertFalse(near(px[(TOPS[0] - 4).toInt() * W + X.toInt() + 1], 0xFFFFFF, 3))
        // The untouched block's ink and OCR are as they were.
        assertTrue(inkLeft(px, OTHER, OTHER_BASE, 3) > 100)
        val after = text(out)
        assertTrue(after.contains(OTHER))
        // Old words out of every stream and string; new words in the text layer.
        assertFalse(PdfByteScan.contains(out, "4471"))
        assertFalse(PdfByteScan.contains(out, "Friday"))
        assertTrue(after.contains("9902"))
        assertTrue(PdfByteScan.contains(input, "4471"))
        // The new words are on the old first line, in a dark ink sampled from the scan.
        val line = PDDocument.load(out).use { d -> com.example.scanpro.imaging.PdfTextEditor.lines(d, 0) }.first { "9902" in it.text }
        assertEquals(TOPS[0], line.baseline, 1f)
        assertFalse(line.invisible)
    }

    @Test fun jpegScansAreStoredAsJpegAtTheirQuality() {
        val input = scanned(true, "jpeg.pdf")
        val (out, report) = save(input, "Invoice number 9902 is due", "jpeg_out.pdf")
        assertEquals(1, report.scanEdited)
        val (px, filter) = pixels(out)
        assertEquals(COSName.DCT_DECODE, filter)
        assertEquals(0, inkLeft(px, LINE1, TOPS[0], 14))
        assertTrue(inkLeft(px, OTHER, OTHER_BASE, 14) > 100)
        assertFalse(PdfByteScan.contains(out, "4471"))
        assertTrue(text(out).contains("9902"))
        // About the size it was: the same quality, not a lossless copy.
        assertTrue(out.length() < input.length() * 2)
    }

    @Test fun aDeletedBlockLeavesPaperAndNoWords() {
        val (out, report) = save(scanned(false, "del.pdf"), null, "del_out.pdf")
        assertEquals(1, report.scanEdited)
        val (px, _) = pixels(out)
        assertEquals(0, inkLeft(px, LINE1, TOPS[0], 3))
        assertFalse(PdfByteScan.contains(out, "4471"))
        assertFalse(PdfByteScan.contains(out, "Invoice"))
        assertTrue(text(out).contains(OTHER))
    }

    @Test fun textTooLongForTheLinesIsLeftAsItWasAndReported() {
        val input = scanned(false, "long.pdf")
        val long = (1..40).joinToString(" ") { "Supercalifragilistic$it" }
        // Below the block there is blank paper for two more lines only; this needs many more.
        val (out, report) = save(input, long, "long_out.pdf")
        assertEquals(0, report.scanEdited)
        assertEquals(1, report.scanTooLong.size)
        assertTrue(text(out).contains("4471"))
        val (px, _) = pixels(out)
        assertTrue(inkLeft(px, LINE1, TOPS[0], 3) > 100)
    }

    @Test fun fittingShrinksToSeventyPerCentAtMostThenGrowsOverPaper() {
        val slots = listOf(DocScanPatch.Slot(0f, 100f, 10f, 0f, 12f), DocScanPatch.Slot(0f, 100f, 26f, 16f, 28f))
        val w = { s: String, scale: Float -> s.length * 5f * scale }
        // 20 letters a line at full size.
        val fits = DocScanPatch.fit(listOf("aaaa bbbb cccc dddd eeee ffff"), slots, slots, w)
        assertTrue(fits.fits); assertEquals(1f, fits.scale, 0.001f); assertEquals(2, fits.lines.size)
        // 2 × 24 letters: needs about 0.83.
        val smaller = DocScanPatch.fit(listOf("aaaaa bbbbb ccccc ddddd eeeee fffff ggggg hhhhh"), slots, slots, w)
        assertTrue(smaller.fits); assertTrue(smaller.scale < 1f && smaller.scale >= DocScanPatch.MIN_SCALE)
        // 2 × 35 letters would need 0.57: not set, and the save warns.
        val tooLong = listOf((1..12).joinToString(" ") { "abcde" })
        val no = DocScanPatch.fit(tooLong, slots, slots, w)
        assertFalse(no.fits)
        // With a third line of blank paper it fits, at no less than 70 %.
        val grown = slots + DocScanPatch.Slot(0f, 100f, 42f, 32f, 44f)
        val yes = DocScanPatch.fit(tooLong, slots, grown, w)
        assertTrue(yes.fits); assertTrue(yes.grown); assertTrue(yes.scale >= DocScanPatch.MIN_SCALE)
        // A typed line break starts a new line; an empty text sets nothing.
        assertEquals(2, DocScanPatch.fit(listOf("one", "two"), slots, slots, w).lines.size)
        assertTrue(DocScanPatch.fit(listOf(""), slots, slots, w).lines.isEmpty())
    }

    @Test fun paperColourIsTheMedianAroundALineAndJpegQualityIsRead() {
        val r = DocScanPatch.Raster(40, 20, 3, 8, ByteArray(40 * 20 * 3))
        for (y in 0 until 20) for (x in 0 until 40) { val v = if ((x + y) % 7 == 0) 30 else 230 + (x % 3); r.set(x, y, 0, v); r.set(x, y, 1, v); r.set(x, y, 2, v - 10) }
        val box = DocScanPatch.Box(10, 8, 30, 12)
        val paper = DocScanPatch.paperColour(r, box, 4)
        assertTrue(paper[0] in 230..232); assertTrue(paper[2] in 220..222)
        DocScanPatch.paint(r, box, paper)
        assertTrue(DocScanPatch.blank(r, box, paper))
        val img = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB)
        for (q in listOf(60, 75, 90)) {
            val est = DocScanPatch.jpegQuality(jpeg(img, q / 100f))
            assertNotNull(est); assertTrue("quality $q read as $est", abs(est!! - q) <= 3)
        }
        // One-bit scans: paper is the commonest bit.
        val bits = DocScanPatch.Raster(16, 4, 1, 1, ByteArray(2 * 4) { 0xFF.toByte() })
        bits.set(3, 1, 0, 0)
        assertEquals(1, DocScanPatch.paperColour(bits, DocScanPatch.Box(2, 1, 5, 2), 2)[0])
    }
}
