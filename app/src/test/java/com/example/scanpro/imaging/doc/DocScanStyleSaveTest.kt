package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.CarriedFonts
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import com.tom_roush.pdfbox.util.Matrix
import java.awt.image.BufferedImage
import java.io.File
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
 * End to end: words changed on a scanned page are saved in the font closest to the print they replace
 * ([DocScanStyle]). The scan is a page-sized grey photo at 216 dpi with a paragraph printed in bold Gelasio and one in
 * regular Roboto ([ScanPrint]), and the OCR words hidden over them as a searchable scan has them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocScanStyleSaveTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    private companion object {
        /** Pixels to the point, and the print's size in pixels (12 points). */
        const val SCALE = 3
        const val PX = 36
        const val W = 595
        const val H = 842
        const val LEFT = 240
        val SERIF_BOLD = listOf("Payment of the full amount is", "expected within thirty days of", "the date printed on this invoice")
        val SERIF_TOPS = listOf(600, 648, 696)
        val SANS = listOf("Goods remain the property of", "the seller until they are paid")
        val SANS_TOPS = listOf(1500, 1548)
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docscanstyle").apply { deleteRecursively(); mkdirs() }
    }

    private class Line(val text: String, val left: Float, val baseline: Float, val width: Float)

    /** The scanned page; [wear] spoils the photo as a whole. */
    private fun scanned(name: String, wear: ScanPrint.Wear = ScanPrint.Wear("clean")): File = PDDocument().use { doc ->
        val page = PDPage(PDRectangle(W.toFloat(), H.toFloat()))
        doc.addPage(page)
        val w = W * SCALE
        val h = H * SCALE
        var photo = BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY)
        for (y in 0 until h) for (x in 0 until w) photo.raster.setSample(x, y, 0, ScanPrint.PAPER)
        val hidden = ArrayList<Line>()
        fun print(font: String, texts: List<String>, tops: List<Int>) = texts.zip(tops).forEach { (text, top) ->
            val line = ScanPrint.image(ScanPrint.carried(font), PX, text)
            for (y in 0 until line.height) for (x in 0 until line.width) photo.raster.setSample(LEFT + x, top + y, 0, line.raster.getSample(x, y, 0))
            hidden += Line(text, (LEFT + PX / 2f) / SCALE, (top + Math.round(PX * 1.1f)).toFloat() / SCALE, (line.width - PX).toFloat() / SCALE)
        }
        print("gelasio_bold", SERIF_BOLD, SERIF_TOPS)
        print("roboto_regular", SANS, SANS_TOPS)
        photo = ScanPrint.worn(photo, wear)
        val stream: COSStream = doc.document.createCOSStream()
        stream.setItem(COSName.TYPE, COSName.XOBJECT); stream.setItem(COSName.SUBTYPE, COSName.IMAGE)
        stream.setInt(COSName.WIDTH, w); stream.setInt(COSName.HEIGHT, h); stream.setInt(COSName.BITS_PER_COMPONENT, 8)
        stream.setItem(COSName.COLORSPACE, COSName.DEVICEGRAY)
        stream.createOutputStream(COSName.FLATE_DECODE).use { o ->
            val row = ByteArray(w)
            for (y in 0 until h) { for (x in 0 until w) row[x] = photo.raster.getSample(x, y, 0).toByte(); o.write(row) }
        }
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(PDImageXObject(PDStream(stream), null), 0f, 0f, W.toFloat(), H.toFloat())
            val size = PX.toFloat() / SCALE
            for (line in hidden) {
                // As an OCR layer writes them: invisible, stretched to the width the print has on the paper.
                val natural = PDType1Font.HELVETICA.getStringWidth(line.text) / 1000f * size
                cs.beginText(); cs.setRenderingMode(RenderingMode.NEITHER); cs.setFont(PDType1Font.HELVETICA, size)
                cs.setTextMatrix(Matrix(line.width / natural, 0f, 0f, 1f, line.left, H - line.baseline))
                cs.showText(line.text); cs.endText()
            }
        }
        File(dir, name).also { doc.save(it) }
    }

    /** Saves [input] with the paragraph holding [word] retyped as [text]. */
    private fun retype(input: File, word: String, text: String, name: String, options: DocSaver.Options): Pair<File, DocSaver.Report> {
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        assertEquals(PageKind.SCANNED, m.pages[0].kind)
        val b = m.pages[0].textBlocks.first { it.kind == BlockKind.OCR && word in it.text }
        val changed = b.edited(b.paragraphs.map { if (word in it.text) it.withText(text) else it })
        val out = File(dir, name)
        return out to DocSaver.saveTo(input, m.withBlock(0, changed), out, options, m)
    }

    /** The names of the fonts the letters of [words] are drawn in, in [file]. */
    private fun fontsOf(file: File, words: String): Set<String> = PDDocument.load(file).use { doc ->
        val names = HashSet<String>()
        object : PDFTextStripper() {
            override fun writeString(text: String, positions: MutableList<TextPosition>) {
                if (words.split(' ').any { it in text }) positions.forEach { names += it.font.name.orEmpty() }
                super.writeString(text, positions)
            }
        }.getText(doc)
        names
    }

    @Test fun wordsRetypedOnBoldSerifPrintAreSavedInTheBoldSerifFont() {
        val input = scanned("in.pdf")
        val (out, report) = retype(input, "thirty", "Settle the balance before the last day of March", "out.pdf", DocSaver.Options(fonts = CarriedFonts(context)))
        assertEquals(report.scanFailed.toString() + report.scanTooLong, 1, report.scanEdited)
        val fonts = fontsOf(out, "Settle balance March")
        assertTrue("fonts of the new words: $fonts", fonts.isNotEmpty() && fonts.all { "gelasio" in it.lowercase() && "bold" in it.lowercase() && "italic" !in it.lowercase() })
        val text = PDDocument.load(out).use { PDFTextStripper().getText(it) }
        assertTrue(text, "Settle the balance" in text)
        assertFalse("the old words are gone", "thirty" in text)
    }

    @Test fun wordsRetypedOnRegularSansPrintStayInTheRegularSansFont() {
        val input = scanned("in2.pdf")
        val (out, report) = retype(input, "seller", "Goods stay with the seller until paid in full", "out2.pdf", DocSaver.Options(fonts = CarriedFonts(context)))
        assertEquals(report.scanFailed.toString() + report.scanTooLong, 1, report.scanEdited)
        val fonts = fontsOf(out, "stay")
        assertTrue("fonts of the new words: $fonts", fonts.isNotEmpty() && fonts.all { "roboto" in it.lowercase() && "bold" !in it.lowercase() && "italic" !in it.lowercase() })
    }

    @Test fun withoutCarriedFontsTheStandardSerifBoldIsUsed() {
        val input = scanned("in3.pdf")
        val (out, report) = retype(input, "thirty", "Settle the balance before the last day of March", "out3.pdf", DocSaver.Options())
        assertEquals(1, report.scanEdited)
        assertEquals(setOf("Times-Bold"), fontsOf(out, "Settle balance March"))
    }

    @Test fun aGrainyJpegLikePhotoStillGivesTheBoldSerif() {
        val input = scanned("in4.pdf", ScanPrint.Wear("grainy", blur = 0.6f, noise = 3))
        val (out, report) = retype(input, "thirty", "Settle the balance before the last day of March", "out4.pdf", DocSaver.Options(fonts = CarriedFonts(context)))
        assertEquals(1, report.scanEdited)
        val fonts = fontsOf(out, "Settle balance March")
        assertTrue("fonts of the new words: $fonts", fonts.isNotEmpty() && fonts.all { "gelasio" in it.lowercase() && "bold" in it.lowercase() })
    }

    @Test fun aSmearedPhotoKeepsTheFontUsedBefore() {
        // Too blurred to tell: the words go in as they did before this was read from the pixels (regular sans).
        val input = scanned("in5.pdf", ScanPrint.Wear("smeared", blur = 3f))
        val (out, report) = retype(input, "thirty", "Settle the balance before the last day of March", "out5.pdf", DocSaver.Options(fonts = CarriedFonts(context)))
        assertEquals(1, report.scanEdited)
        val fonts = fontsOf(out, "Settle balance March")
        assertTrue("fonts of the new words: $fonts", fonts.isNotEmpty() && fonts.all { "roboto" in it.lowercase() && "bold" !in it.lowercase() })
    }
}
