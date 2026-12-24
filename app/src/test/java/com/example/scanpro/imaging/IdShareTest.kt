package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.OcrWord
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** S18 and D4: the ID page layout (what the preview shows is what is drawn) and the privacy-safe share. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class IdShareTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val card = 85.6f / 54f

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "id-share-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun realSizeIsId1AndTheSidesAreStackedCentred() {
        val placed = IdShare.place(IdShare.Sheet(), listOf(card, card))
        assertEquals(2, placed.size)
        placed.forEach { assertEquals(0, it.page); assertEquals(85.6f, it.rect.width, 0.01f); assertEquals(54f, it.rect.height, 0.01f) }
        assertEquals((210f - 85.6f) / 2f, placed[0].rect.left, 0.01f)
        // 54 + 15 + 54 = 123 mm, centred on 297 mm.
        assertEquals(87f, placed[0].rect.top, 0.01f)
        assertEquals(156f, placed[1].rect.top, 0.01f)
        // 85.6 mm at 250 dpi is 843 px; at 200 dpi 674 px.
        assertEquals(843f, IdShare.toPx(placed[0].rect, IdShare.pxPerMm(250f)).width().toFloat(), 1f)
        assertEquals(674f, IdShare.toPx(placed[0].rect, IdShare.pxPerMm(200f)).width().toFloat(), 1f)
        // A portrait side keeps its long edge at 85.6 mm too.
        val upright = IdShare.sideSizeMm(54f / 85.6f, IdShare.Sheet(), 2)
        assertEquals(54f, upright.first, 0.01f)
        assertEquals(85.6f, upright.second, 0.01f)
    }

    @Test
    fun passportRealSizeIsTheId3DataPage() {
        val placed = IdShare.place(IdShare.Sheet(realLongMm = IdShare.ID3_LONG_MM), listOf(125f / 88f))
        assertEquals(125f, placed[0].rect.width, 0.01f)
        assertEquals(88f, placed[0].rect.height, 0.01f)
    }

    @Test
    fun fillAndSeparatePagesUseThePage() {
        val fill = IdShare.place(IdShare.Sheet(size = IdShare.Size.FILL), listOf(card, card))
        assertEquals(180f, fill[0].rect.width, 0.01f)
        assertTrue(fill[1].rect.bottom <= 297f - IdShare.MARGIN_MM + 0.01f)
        val separate = IdShare.place(IdShare.Sheet(layout = IdShare.Layout.SEPARATE), listOf(card, card))
        assertEquals(listOf(0, 1), separate.map { it.page })
        assertEquals(2, IdShare.pageCount(IdShare.Sheet(layout = IdShare.Layout.SEPARATE), 2))
        separate.forEach { assertEquals((297f - 54f) / 2f, it.rect.top, 0.01f) }
    }

    @Test
    fun aDraggedSideStaysOnThePage() {
        var sheet = IdShare.drag(IdShare.Sheet(), listOf(card, card), 1, 10f, 20f)
        assertEquals(62.2f + 10f, IdShare.place(sheet, listOf(card, card))[1].rect.left, 0.01f)
        assertEquals(176f, IdShare.place(sheet, listOf(card, card))[1].rect.top, 0.01f)
        sheet = IdShare.drag(sheet, listOf(card, card), 0, -1000f, 1000f)
        val r = IdShare.place(sheet, listOf(card, card))[0].rect
        assertEquals(0f, r.left, 0.001f)
        assertEquals(297f - 54f, r.top, 0.01f)
    }

    @Test
    fun theDrawnPageMatchesThePreviewLayout() {
        val sides = listOf(solid(Color.RED), solid(Color.BLUE))
        val sheet = IdShare.drag(IdShare.Sheet(), listOf(card, card), 0, -20f, -30f)
        val dpi = 100f
        val page = IdShare.renderPages(sides, sheet, dpi).single()
        assertEquals(IdShare.pagePixels(dpi), page.width to page.height)
        IdShare.place(sheet, listOf(card, card)).forEachIndexed { i, p ->
            val r = IdShare.toPx(p.rect, IdShare.pxPerMm(dpi))
            assertEquals(if (i == 0) Color.RED else Color.BLUE, page.getPixel(r.centerX(), r.centerY()))
            assertEquals(Color.WHITE, page.getPixel(r.centerX(), (r.top - 6).coerceAtLeast(0)))
        }
        val two = IdShare.renderPages(sides, sheet.copy(layout = IdShare.Layout.SEPARATE, moved = emptyMap()), dpi)
        assertEquals(2, two.size)
        assertEquals(Color.BLUE, two[1].getPixel(two[1].width / 2, two[1].height / 2))
    }

    @Test
    fun longNumbersAreCoveredButTheLastFourAndDatesStay() {
        fun w(t: String, l: Float, r: Float, top: Float) = OcrWord(t, l, top, r, top + 0.05f)
        val words = listOf(
            w("1234", 0.10f, 0.20f, 0.70f), w("5678", 0.22f, 0.32f, 0.70f), w("9012", 0.34f, 0.44f, 0.70f),
            w("DOB:", 0.10f, 0.18f, 0.40f), w("18/12/1990", 0.20f, 0.40f, 0.40f),
            w("Government", 0.10f, 0.40f, 0.10f),
            w("ABCDE1234F", 0.50f, 0.90f, 0.55f),
        )
        val boxes = IdShare.findNumberMasks(words)
        assertEquals(3, boxes.size)
        // Aadhaar: the first two groups whole, the last 4 digits left.
        assertTrue(boxes.any { it.left == 0.10f && it.right == 0.20f })
        assertTrue(boxes.any { it.left == 0.22f && it.right == 0.32f })
        assertFalse(boxes.any { it.right > 0.33f && it.top == 0.70f })
        // PAN: 6 of its 10 characters.
        val pan = boxes.single { it.top == 0.55f }
        assertEquals(0.50f + 0.40f * 0.6f, pan.right, 0.001f)
    }

    /** One word per entry on its own line, 0.5 wide, so a covered share of a word is easy to read off. */
    private fun dateBoxes(vararg lines: String): List<List<IdShare.Box>> = lines.map { text ->
        val parts = text.split(' ')
        val step = 0.8f / parts.size
        IdShare.findDateMasks(parts.mapIndexed { i, t -> OcrWord(t, 0.1f + i * step, 0.4f, 0.1f + (i + 1) * step - 0.01f, 0.45f) })
    }

    @Test
    fun datesInDigitsAreCoveredWhole() {
        // dd/mm/yyyy, dd-mm-yy, yyyy.mm.dd and dd mm yyyy; a label before the date stays readable.
        val boxes = dateBoxes("18/12/1990", "18-12-90", "1990.12.18", "18.12.1990", "DOB: 18/12/1990", "18 12 1990", "18 / 12 / 1990", "12/2031")
        assertEquals(listOf(1, 1, 1, 1, 1, 3, 5, 1), boxes.map { it.size })
        // A whole word: from its left edge to its right edge.
        assertEquals(0.1f, boxes[0].single().left, 0.001f)
        assertEquals(0.89f, boxes[0].single().right, 0.001f)
        // "DOB:" is the first of two words: the box starts at the second.
        assertEquals(0.5f, boxes[4].single().left, 0.001f)
    }

    @Test
    fun datesWithAMonthNameAreCoveredWhole() {
        val boxes = dateBoxes("18 Dec 1990", "18 December 1990", "December 18, 1990", "Valid till 05-Jan-2031", "Issued 1st March 2020 Delhi")
        assertEquals(listOf(3, 3, 3, 1, 3), boxes.map { it.size })
        // "Issued" and "Delhi" stay: the boxes are the three words between them.
        assertTrue(boxes[4].all { it.left >= 0.25f && it.right <= 0.74f })
    }

    @Test
    fun datesInIndianNumeralsAreCovered() {
        // Devanagari, Telugu, Kannada, Tamil and Malayalam digits for 18/12/1990.
        val boxes = dateBoxes("१८/१२/१९९०", "౧౮/౧౨/౧౯౯౦", "೧೮/೧೨/೧೯೯೦", "௧௮/௧௨/௧௯௯௦", "൧൮/൧൨/൧൯൯൦", "१८ १२ १९९०")
        assertEquals(listOf(1, 1, 1, 1, 1, 3), boxes.map { it.size })
    }

    @Test
    fun ordinaryWordsAndOtherNumbersAreNotDates() {
        val boxes = dateBoxes(
            "Government of India", "May Kumar", "March Road 12", "1234 5678 9012", "45/13/1990", "32.01.2020", "Ward 12 34 5678",
            "Flat 12/4 Main Road", "ABCDE1234F", "Height 172 cm", "DL-0420110149646", "Blood group B+",
        )
        assertEquals(List(12) { 0 }, boxes.map { it.size })
    }

    @Test
    fun hideNumbersAndDatesCoversBothWithOneBoxEach() {
        fun w(t: String, l: Float, r: Float, top: Float) = OcrWord(t, l, top, r, top + 0.05f)
        val words = listOf(
            w("1234", 0.10f, 0.20f, 0.70f), w("5678", 0.22f, 0.32f, 0.70f), w("9012", 0.34f, 0.44f, 0.70f),
            w("DOB:", 0.10f, 0.18f, 0.40f), w("18/12/1990", 0.20f, 0.40f, 0.40f),
            w("Expiry", 0.10f, 0.20f, 0.25f), w("05", 0.22f, 0.26f, 0.25f), w("11", 0.28f, 0.32f, 0.25f), w("2031", 0.34f, 0.42f, 0.25f),
            w("Government", 0.10f, 0.40f, 0.10f),
        )
        val boxes = IdShare.findSensitiveMasks(words)
        // The date of birth, whole; the label beside it and the heading stay.
        assertEquals(listOf(IdShare.Box(0.20f, 0.40f, 0.40f, 0.40f + 0.05f)), boxes.filter { it.top == 0.40f })
        assertTrue(boxes.none { it.top == 0.10f })
        // "05 11 2031" reads as a number too: only the date's three boxes are kept, the year included.
        assertEquals(listOf(0.22f, 0.28f, 0.34f), boxes.filter { it.top == 0.25f }.map { it.left })
        // The Aadhaar number keeps its last four digits, as before.
        assertEquals(2, boxes.count { it.top == 0.70f })
        assertEquals(6, boxes.size)
    }

    @Test
    fun numbersWithHyphensOrSlashesAreCoveredButDatesStay() {
        fun w(t: String, top: Float) = OcrWord(t, 0.10f, top, 0.60f, top + 0.05f)
        val words = listOf(
            w("DL-0420110149646", 0.10f), w("123-45-6789", 0.20f), w("1234-5678-9012", 0.30f), w("AB/1234/5678", 0.40f),
            w("18-12-1990", 0.50f), w("1990-12-18", 0.60f), w("18/12/1990", 0.70f), w("-1234-", 0.80f),
        )
        val boxes = IdShare.findNumberMasks(words)
        assertEquals(listOf(0.10f, 0.20f, 0.30f, 0.40f), boxes.map { it.top })
        // "123-45-6789": 9 characters, the first 5 ("123-45") covered: 6 of the 11 printed characters, the hyphen after
        // them left with the kept digits.
        val ssn = boxes.single { it.top == 0.20f }
        assertEquals(0.10f + 0.50f * 6f / 11f, ssn.right, 0.001f)
        assertTrue(IdShare.isNumberish("K1234567"))
        assertFalse(IdShare.isNumberish("18-12-1990"))
        assertFalse(IdShare.isNumberish("-1234-"))
        assertFalse(IdShare.isNumberish("A-B"))
    }

    @Test
    fun theMaskedShareHasNoDigitsAnywhereAndSolidBoxes() {
        val number = "1234 5678 9012"
        val side = createBitmapWithText(number)
        val words = listOf(OcrWord("1234", 0.05f, 0.4f, 0.32f, 0.6f), OcrWord("5678", 0.35f, 0.4f, 0.62f, 0.6f), OcrWord("9012", 0.65f, 0.4f, 0.92f, 0.6f))
        val masks = listOf(IdShare.findNumberMasks(words), emptyList())
        val sheet = IdShare.Sheet(size = IdShare.Size.FILL)
        val pages = IdShare.renderPages(listOf(side, solid(Color.LTGRAY)), sheet, IdShare.SHARE_DPI, masks, "For bank only · 18 Dec 2026")
        // Burned in: every covered pixel is pure black in the drawn page.
        val placed = IdShare.place(sheet, listOf(side.width.toFloat() / side.height, side.width.toFloat() / side.height))
        val sideRect = IdShare.toPx(placed[0].rect, IdShare.pxPerMm(IdShare.SHARE_DPI))
        masks[0].forEach { box ->
            val r = IdShare.maskPx(box, sideRect)
            for (y in r.top until r.bottom step 3) for (x in r.left until r.right step 3) assertEquals(Color.BLACK, pages[0].getPixel(x, y))
        }
        val pdf = File(dir, "masked.pdf")
        IdShare.writePdf(pages, pdf, stripDetails = true)

        PDDocument.load(pdf).use { doc ->
            assertEquals("", PDFTextStripper().getText(doc).trim())
            assertTrue(doc.documentInformation.cosObject.keySet().isEmpty())
            assertNull(doc.documentCatalog.metadata)
            // Every stream, inflated where it is Flate, and every raw stream: none holds a digit group of the number.
            val texts = StringBuilder(String(pdf.readBytes(), Charsets.ISO_8859_1))
            doc.document.objects.mapNotNull { it.`object` as? COSStream }.forEach { stream ->
                val filter = stream.filters
                texts.append(String(stream.createRawInputStream().use { it.readBytes() }, Charsets.ISO_8859_1))
                if (filter == null || filter == COSName.FLATE_DECODE) {
                    texts.append(String(stream.createInputStream().use { it.readBytes() }, Charsets.ISO_8859_1))
                }
            }
            listOf("1234", "5678", "123456789012", number).forEach { assertFalse(it, texts.contains(it)) }

            // The picture in the PDF: the covered area is still solid after JPEG.
            val image = doc.getPage(0).resources.let { res -> res.getXObject(res.xObjectNames.first()) as PDImageXObject }
            val jpeg = image.cosObject.createRawInputStream().use { it.readBytes() }
            val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            val scale = decoded.width.toFloat() / pages[0].width
            masks[0].forEach { box ->
                val r = IdShare.maskPx(box, sideRect)
                var worst = 0
                for (y in (r.top + 4) until (r.bottom - 4) step 2) for (x in (r.left + 4) until (r.right - 4) step 2) {
                    val p = decoded.getPixel((x * scale).roundToInt(), (y * scale).roundToInt())
                    worst = maxOf(worst, Color.red(p), Color.green(p), Color.blue(p))
                }
                assertTrue("covered area not solid: $worst", worst < 40)
            }
        }
    }

    @Test
    fun theWatermarkIsOnThePageAndUnderTheBoxes() {
        val sides = listOf(solid(Color.WHITE), solid(Color.WHITE))
        val plain = IdShare.renderPages(sides, IdShare.Sheet(), 100f).single()
        val marked = IdShare.renderPages(sides, IdShare.Sheet(), 100f, watermark = "For bank only · 18 Dec 2026").single()
        var changed = 0
        var grey = 0
        for (y in 0 until plain.height step 2) for (x in 0 until plain.width step 2) {
            val p = marked.getPixel(x, y)
            if (p != plain.getPixel(x, y)) changed++
            // See-through: never darker than the 70/255 grey ink over white.
            if (p != Color.WHITE) grey = maxOf(grey, 255 - Color.red(p))
        }
        assertTrue("watermark pixels: $changed", changed > plain.width * plain.height / 4 / 100)
        assertTrue("watermark too dark: $grey", grey in 1..120)
    }

    @Test
    fun keptDetailsNeverIncludeATitle() {
        val pdf = File(dir, "kept.pdf")
        IdShare.writePdf(IdShare.renderPages(listOf(solid(Color.RED)), IdShare.Sheet(), 50f), pdf, stripDetails = false)
        PDDocument.load(pdf).use { doc ->
            assertEquals("ScanAnyTime", doc.documentInformation.creator)
            assertNull(doc.documentInformation.title)
            assertNull(doc.documentCatalog.metadata)
        }
    }

    private fun solid(color: Int): Bitmap = Bitmap.createBitmap(856, 540, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun createBitmapWithText(text: String): Bitmap = solid(Color.WHITE).also { bitmap ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 90f }
        Canvas(bitmap).drawText(text, 40f, 300f, paint)
    }
}
