package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.core.text.AppStrings
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** mark-1: a mark put behind the content is drawn before it, in the same place; pages that would hide it are found. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class MarkBehindContentTest {
    @get:Rule val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
    }

    private fun PDPageContentStream.word(text: String) {
        beginText(); setFont(PDType1Font.HELVETICA, 12f); newLineAtOffset(150f, 400f); showText(text); endText()
    }

    /** One page turned on its side, with a crop box that does not start at 0,0, whose content leaves its matrix changed. */
    private fun turned(): File = folder.newFile().also { file ->
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4).apply { rotation = 90; cropBox = PDRectangle(40f, 60f, 400f, 600f) }
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.transform(com.tom_roush.pdfbox.util.Matrix.getScaleInstance(0.5f, 0.5f))
                cs.word("BODY")
            }
            doc.save(file)
        }
    }

    private fun watermark(source: File, config: WatermarkConfig): File = folder.newFile().also { out ->
        runBlocking { PdfToolsEngine.watermarkPdf(context, Uri.fromFile(source), config, out) }
    }

    /** The words shown, in drawing order. Fails when q and Q do not pair up. */
    private fun drawn(file: File): List<String> = PDDocument.load(file).use { doc ->
        val tokens = PDFStreamParser(doc.getPage(0)).also { it.parse() }.tokens
        var depth = 0
        tokens.filterIsInstance<Operator>().forEach { if (it.name == "q") depth++ else if (it.name == "Q") depth--; assertTrue("Q without q", depth >= 0) }
        assertEquals("q and Q pair up", 0, depth)
        tokens.filterIsInstance<COSString>().map { it.string }
    }

    private fun place(file: File, word: String): List<Int> {
        var found = emptyList<Int>()
        PDDocument.load(file).use { doc ->
            object : PDFTextStripper() {
                override fun writeString(text: String, positions: MutableList<TextPosition>) {
                    if (text.contains(word)) positions.first().let { found = listOf(it.x, it.y, it.dir, it.fontSizeInPt * 10).map(Math::round) }
                }
            }.getText(doc)
        }
        return found
    }

    @Test fun aWatermarkBehindIsDrawnBeforeTheTextInTheSamePlace() {
        val config = WatermarkConfig("DRAFT", angleDegrees = 0f, centerX = 0.4f, centerY = 0.3f)
        val source = turned()
        val front = watermark(source, config)
        val behind = watermark(source, config.copy(behind = true))
        assertEquals(listOf("BODY", "DRAFT"), drawn(front))
        assertEquals(listOf("DRAFT", "BODY"), drawn(behind))
        assertTrue(place(front, "DRAFT").isNotEmpty())
        assertEquals(place(front, "DRAFT"), place(behind, "DRAFT"))
        assertEquals(place(front, "BODY"), place(behind, "BODY"))
    }

    @Test fun aWatermarkBehindCanBeReplacedAndRemoved() {
        val behind = watermark(turned(), WatermarkConfig("DRAFT", behind = true))
        assertEquals(listOf("FINAL", "BODY"), drawn(watermark(behind, WatermarkConfig("FINAL", replaceExisting = true, behind = true))))
        val removed = folder.newFile()
        runBlocking { PdfStampTools.removeWatermarkFile(context, Uri.fromFile(behind), removed) }
        assertEquals(listOf("BODY"), drawn(removed))
    }

    @Test fun aPictureMarkBehindIsDrawnBeforeTheText() {
        val red = Bitmap.createBitmap(80, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        for (behind in listOf(false, true)) PDDocument.load(turned()).use { doc ->
            val options = PdfAddImageTools.Options(PdfAddImageTools.Mark.Picture(Uri.EMPTY), PdfAddImageTools.Placement(0.5f, 0.5f, 0.3f), behind = behind)
            PdfAddImageTools.addToDocument(doc, options, red)
            val operators = PDFStreamParser(doc.getPage(0)).also { it.parse() }.tokens.filterIsInstance<Operator>().map { it.name }
            assertEquals(behind, operators.indexOf("Do") < operators.indexOf("Tj"))
        }
    }

    private fun covered(box: PDRectangle = PDRectangle.A4, draw: PDPageContentStream.(PDDocument, PDRectangle) -> Unit): Boolean = PDDocument().use { doc ->
        val page = PDPage(PDRectangle.A4).apply { cropBox = box }
        doc.addPage(page)
        PDPageContentStream(doc, page).use { it.draw(doc, box) }
        PageCover.isCovered(page)
    }

    private fun photo(doc: PDDocument) =
        JPEGFactory.createFromImage(doc, Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY); setHasAlpha(false) }, 0.9f)

    @Test fun aScanOrAPaintedBackgroundCoversThePage() {
        val crop = PDRectangle(40f, 60f, 400f, 600f)
        assertTrue("scan", covered(crop) { doc, b -> drawImage(photo(doc), b.lowerLeftX, b.lowerLeftY, b.width, b.height) })
        assertTrue("scan in strips", covered { doc, b -> repeat(4) { drawImage(photo(doc), 0f, b.height / 4 * it, b.width, b.height / 4) } })
        assertTrue("white background", covered { _, b -> setNonStrokingColor(1f); addRect(0f, 0f, b.width, b.height); fill(); setNonStrokingColor(0f); word("BODY") })
    }

    @Test fun textASmallPictureAndThingsThatLetTheMarkThroughDoNot() {
        assertFalse("text", covered { _, _ -> word("BODY") })
        assertFalse("photo", covered { doc, b -> drawImage(photo(doc), 50f, 50f, b.width / 2, b.height / 2) })
        assertFalse("clipped fill", covered { _, b -> addRect(50f, 50f, 100f, 100f); clip(); addRect(0f, 0f, b.width, b.height); fill() })
        assertFalse("see-through picture", covered { doc, b ->
            setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.3f })
            drawImage(photo(doc), 0f, 0f, b.width, b.height)
        })
        assertFalse("masked picture", covered { doc, b ->
            drawImage(photo(doc).apply { cosObject.setItem(COSName.SMASK, photo(doc)) }, 0f, 0f, b.width, b.height)
        })
    }
}
