package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.imaging.PdfAddImageTools.Mark
import com.example.scanpro.imaging.PdfAddImageTools.Options
import com.example.scanpro.imaging.PdfAddImageTools.Placement
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Add image or stamp (N4): the mark lands on the chosen pages at the place set, on turned and cropped pages too. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class PdfAddImageToolsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    private fun doc(pages: Int = 1, rotation: Int = 0, crop: PDRectangle? = null): PDDocument {
        val doc = PDDocument()
        repeat(pages) { i ->
            val page = PDPage(PDRectangle.A4)
            page.rotation = rotation
            if (crop != null) page.cropBox = crop
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(120f, 500f); cs.showText("Body text ${i + 1}"); cs.endText()
            }
        }
        return doc
    }

    private fun reload(doc: PDDocument): PDDocument {
        val file = folder.newFile("out_${System.nanoTime()}.pdf")
        doc.save(file)
        doc.close()
        return PDDocument.load(file)
    }

    private fun solid(width: Int, height: Int, colour: Int = Color.RED): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }

    /** How many `/Artifact <</Type /Layout /Subtype /Stamp>>` sections the page's drawing holds. */
    private fun stamps(page: PDPage): Int {
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens
        var found = 0
        for ((i, token) in tokens.withIndex()) {
            if (token is Operator && token.name == "BDC" && tokens.getOrNull(i - 2) == COSName.ARTIFACT) {
                val props = tokens[i - 1] as? com.tom_roush.pdfbox.cos.COSDictionary
                    ?: (tokens[i - 1] as? COSName)?.let { page.resources.getProperties(it)?.cosObject }
                if (props?.getCOSName(COSName.SUBTYPE)?.name == "Stamp") found++
            }
        }
        return found
    }

    /**
     * Renders [index] upright (as a reader shows it) and returns the red area's bounds as shares of the shown page:
     * left, top, right, bottom. An independent check: PDFBox's renderer applies /Rotate and the crop box itself.
     */
    private fun redBox(doc: PDDocument, index: Int): FloatArray? {
        val bitmap = PDFRenderer(doc).renderImage(index, 0.5f)
        var l = Int.MAX_VALUE; var t = Int.MAX_VALUE; var r = -1; var b = -1
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (x in row.indices) {
                val p = row[x]
                if (Color.red(p) > 180 && Color.green(p) < 90 && Color.blue(p) < 90) {
                    if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
                }
            }
        }
        if (r < 0) return null
        return floatArrayOf(l.toFloat() / bitmap.width, t.toFloat() / bitmap.height, (r + 1f) / bitmap.width, (b + 1f) / bitmap.height)
    }

    private fun assertNear(expected: Float, actual: Float, tolerance: Float = 0.02f) =
        assertTrue("expected $expected, was $actual", abs(expected - actual) <= tolerance)

    private fun assertPlaced(box: FloatArray?, placement: Placement, aspect: Float, pageAspect: Float) {
        assertNotNull("nothing red on the page", box)
        box!!
        assertNear(placement.centreX, (box[0] + box[2]) / 2f)
        assertNear(placement.centreY, (box[1] + box[3]) / 2f)
        assertNear(placement.width, box[2] - box[0])
        assertNear(placement.width * aspect / pageAspect, box[3] - box[1])
    }

    @Test
    fun aPictureLandsWhereItWasPlacedOnAnUprightPage() {
        val placement = Placement(0.3f, 0.2f, 0.4f)
        val doc = doc()
        assertEquals(1, PdfAddImageTools.addToDocument(doc, Options(Mark.Picture(Uri.EMPTY), placement), solid(400, 200)))
        reload(doc).use { assertPlaced(redBox(it, 0), placement, 0.5f, 842f / 595f) }
    }

    @Test
    fun aPictureLandsWhereItWasPlacedOnATurnedPage() {
        val placement = Placement(0.7f, 0.3f, 0.3f)
        val doc = doc(rotation = 90)
        PdfAddImageTools.addToDocument(doc, Options(Mark.Picture(Uri.EMPTY), placement), solid(300, 300))
        // Turned a quarter, the A4 page is shown landscape: 842 wide, 595 tall.
        reload(doc).use { assertPlaced(redBox(it, 0), placement, 1f, 595f / 842f) }
    }

    @Test
    fun aPictureLandsWhereItWasPlacedOnACroppedPage() {
        val crop = PDRectangle(100f, 200f, 300f, 400f)
        val placement = Placement(0.5f, 0.75f, 0.5f)
        val doc = doc(crop = crop)
        PdfAddImageTools.addToDocument(doc, Options(Mark.Picture(Uri.EMPTY), placement), solid(200, 100))
        reload(doc).use { assertPlaced(redBox(it, 0), placement, 0.5f, 400f / 300f) }
    }

    @Test
    fun aStampGoesOnTheChosenPagesOnlyAndReadsAsText() {
        val doc = doc(pages = 3)
        val stamp = Mark.Stamp("PAID", dateLine = "29 Nov 2026", colour = 0xFFC62828.toInt(), outline = true, tiltDegrees = 12f)
        assertEquals(2, PdfAddImageTools.addToDocument(doc, Options(stamp, Placement(0.7f, 0.15f, 0.36f), pages = setOf(0, 2), opacity = 0.8f)))
        reload(doc).use { out ->
            assertEquals(listOf(1, 0, 1), (0 until 3).map { stamps(out.getPage(it)) })
            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            val first = stripper.getText(out)
            assertTrue(first, first.contains("PAID") && first.contains("29 Nov 2026") && first.contains("Body text 1"))
            stripper.startPage = 2; stripper.endPage = 2
            assertFalse(stripper.getText(out).contains("PAID"))
            // See-through as asked: the stamp's graphics state carries the opacity.
            val states = out.getPage(0).resources.extGStateNames.mapNotNull { out.getPage(0).resources.getExtGState(it) }
            assertTrue(states.any { abs((it.nonStrokingAlphaConstant ?: 1f) - 0.8f) < 0.01f })
        }
    }

    @Test
    fun aStampInAnIndianScriptIsDrawnAsAPicture() {
        val doc = doc()
        val layout = PdfAddImageTools.layoutStamp("भुगतान हुआ", null)
        assertFalse(layout.vector)
        assertTrue(layout.aspect > 0f)
        assertEquals(1, PdfAddImageTools.addToDocument(doc, Options(Mark.Stamp("भुगतान हुआ"), Placement(0.5f, 0.5f, 0.4f))))
        reload(doc).use { out ->
            val images = out.getPage(0).resources.xObjectNames.map { out.getPage(0).resources.getXObject(it) }
            assertTrue(images.any { it is PDImageXObject })
        }
    }

    @Test
    fun transparencyIsKeptAndOpaquePicturesAreStoredAsJpeg() {
        val logo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (x in 25 until 75) for (y in 25 until 75) setPixel(x, y, Color.BLUE)
        }
        val doc = doc(pages = 2)
        PdfAddImageTools.addToDocument(doc, Options(Mark.Picture(Uri.EMPTY), Placement(0.5f, 0.5f, 0.3f), pages = setOf(0)), logo)
        PdfAddImageTools.addToDocument(doc, Options(Mark.Picture(Uri.EMPTY), Placement(0.5f, 0.5f, 0.3f), pages = setOf(1)), solid(100, 100))
        reload(doc).use { out ->
            fun image(i: Int) = out.getPage(i).resources.let { r -> r.xObjectNames.map { r.getXObject(it) }.filterIsInstance<PDImageXObject>().single() }
            assertNotNull("the logo lost its see-through mask", image(0).cosObject.getDictionaryObject(COSName.SMASK))
            assertNull(image(1).cosObject.getDictionaryObject(COSName.SMASK))
            assertEquals("jpg", image(1).suffix)
        }
    }

    @Test
    fun aLargePictureIsDownscaledAndTurnedByItsExifTag() {
        val file = folder.newFile("big.jpg")
        file.outputStream().use { solid(5000, 1000, Color.GREEN).compress(Bitmap.CompressFormat.JPEG, 80, it) }
        val plain = PdfAddImageTools.loadPicture(context, Uri.fromFile(file))!!
        assertEquals(PdfAddImageTools.MAX_PICTURE_EDGE, maxOf(plain.width, plain.height))
        assertTrue(plain.width > plain.height)
        ExifInterface(file.absolutePath).apply { setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString()); saveAttributes() }
        val turned = PdfAddImageTools.loadPicture(context, Uri.fromFile(file))!!
        assertEquals(PdfAddImageTools.MAX_PICTURE_EDGE, turned.height)
        assertTrue("an EXIF quarter turn stands the picture up", turned.height > turned.width)
    }

    @Test
    fun theToolWritesAFileAndRefusesAnEmptyStamp() = runBlocking {
        val source = folder.newFile("in.pdf")
        doc(pages = 2).use { it.save(source) }
        val out = File(folder.root, "out.pdf")
        val result = PdfAddImageTools.addImage(context, Uri.fromFile(source), Options(Mark.Stamp("APPROVED"), Placement(0.5f, 0.5f, 0.4f)), out)
        assertEquals(2, result.pageCount)
        PDDocument.load(out).use { d -> assertEquals(listOf(1, 1), (0 until 2).map { stamps(d.getPage(it)) }) }
        val refused = runCatching {
            PdfAddImageTools.addImage(context, Uri.fromFile(source), Options(Mark.Stamp("  "), Placement(0.5f, 0.5f, 0.4f)), File(folder.root, "none.pdf"))
        }.exceptionOrNull()
        assertTrue(refused is com.example.scanpro.core.text.UserFacingException)
    }

    @Test
    fun placementIsKeptOnThePage() {
        val kept = PdfAddImageTools.clamp(Placement(0.99f, -0.2f, 2f), aspect = 0.5f, pageAspect = 1.414f)
        assertTrue(kept.width <= PdfAddImageTools.MAX_WIDTH)
        assertTrue(kept.centreX + kept.width / 2f <= 1.0001f)
        assertTrue(kept.centreY - kept.width * 0.5f / 1.414f / 2f >= -0.0001f)
    }

    private val redLine = Mark.Border(Color.RED, thicknessPt = 5f, insetPt = 28.35f)

    /** F1030: 10 mm from every edge of the page as it is shown, however it is turned or cropped; inside it nothing changes. */
    @Test
    fun aBorderStandsAsFarFromEveryEdgeOnTurnedAndCroppedPages() {
        for ((rotation, crop) in listOf(0 to null, 90 to null, 270 to null, 0 to PDRectangle(50f, 60f, 400f, 500f), 90 to PDRectangle(50f, 60f, 400f, 500f))) {
            val doc = doc(rotation = rotation, crop = crop)
            assertEquals(1, PdfAddImageTools.addToDocument(doc, PdfAddImageTools.Options(redLine, Placement(0.5f, 0.5f, 0.3f))))
            reload(doc).use { out ->
                val box = redBox(out, 0)!!
                val page = out.getPage(0)
                val w = if (rotation % 180 == 0) page.cropBox.width else page.cropBox.height
                val h = if (rotation % 180 == 0) page.cropBox.height else page.cropBox.width
                val inset = 28.35f * minOf(w, h) / 595f
                listOf(box[0] * w, box[1] * h, (1 - box[2]) * w, (1 - box[3]) * h).forEach { assertNear(inset, it, 2.5f) }
                assertEquals("its own stamp mark", 1, stamps(page))
                val picture = PDFRenderer(out).renderImage(0, 0.5f)
                assertEquals("the middle stays white", Color.WHITE, picture.getPixel(picture.width / 2, picture.height / 4))
            }
        }
    }

    @Test
    fun aBorderGoesOnTheChosenPagesOnlyAndMayBeDouble() {
        val doc = doc(pages = 3)
        PdfAddImageTools.addToDocument(doc, PdfAddImageTools.Options(redLine.copy(double = true), Placement(0.5f, 0.5f, 0.3f), pages = setOf(1)))
        reload(doc).use { out ->
            assertNull(redBox(out, 0))
            assertNotNull(redBox(out, 1))
            assertNull(redBox(out, 2))
            // Across the left edge, half way down: line, paper, line.
            val picture = PDFRenderer(out).renderImage(1, 2f)
            val row = (0 until picture.width / 4).map { Color.green(picture.getPixel(it, picture.height / 2)) < 90 }
            assertEquals("two lines", 2, row.zipWithNext().count { (a, b) -> !a && b })
        }
    }
}
