package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.OcrWord
import com.example.scanpro.model.PageAnnotation
import com.example.scanpro.model.ScanPage
import com.tom_roush.fontbox.ttf.TTFParser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F418: the invisible, positioned text layer, read back with PDFBox. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class InvisiblePdfTextLayerTest {
    @Before
    fun init() = PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Context>())

    private val image = PdfImagePlacement(20f, 40f, 500f, 700f, 595f, 842f)
    private val first = PdfOcrBox(.1f, .1f, .3f, .13f)
    private val second = PdfOcrBox(.4f, .1f, .65f, .13f)
    private val third = PdfOcrBox(.1f, .2f, .3f, .23f)

    private fun write(text: PdfPageText, rotation: Int = 0, placement: PdfImagePlacement = image): ByteArray = PDDocument().use { doc ->
        val page = PDPage(PDRectangle(595f, 842f))
        page.rotation = rotation
        doc.addPage(page)
        InvisiblePdfTextLayer.append(doc, page, placement, text)
        ByteArrayOutputStream().use { bytes -> doc.save(bytes); bytes.toByteArray() }
    }

    private fun extract(bytes: ByteArray): Pair<String, List<TextPosition>> = PDDocument.load(bytes).use { doc ->
        val positions = mutableListOf<TextPosition>()
        val stripper = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                positions += text
                super.processTextPosition(text)
            }
        }
        stripper.sortByPosition = false
        stripper.getText(doc) to positions
    }

    @Test
    fun wordsKeepOrderAndSitAtTheirBoxes() {
        val words = listOf(PdfOcrToken("Invoice", first), PdfOcrToken("भारत", second), PdfOcrToken("中文", third))
        val bytes = write(PdfPageText(words))
        val (text, positions) = extract(bytes)
        assertTrue(text, text.indexOf("Invoice") in 0 until text.indexOf("भारत"))
        assertTrue(text, text.indexOf("भारत") < text.indexOf("中文"))
        val run = image.run("Invoice", first)
        val start = positions.first { it.unicode == "I" }
        assertEquals(run.x, start.xDirAdj, 1f)
        assertEquals(run.bottom, start.yDirAdj, 1f)
        assertEquals(run.width / "Invoice".length, start.widthDirAdj, 0.5f)
        val last = positions.first { it.unicode == "e" }
        assertEquals(run.x + run.width, last.xDirAdj + last.widthDirAdj, 1f)
    }

    @Test
    fun nothingIsPaintedAndEveryWordUsesRenderModeThree() {
        val bytes = write(PdfPageText(listOf(PdfOcrToken("Invoice", first), PdfOcrToken("two", second))))
        PDDocument.load(bytes).use { doc ->
            val ops = doc.getPage(0).contents.bufferedReader(Charsets.US_ASCII).use { it.readText() }
            assertTrue(ops.contains("3 Tr"))
            assertFalse("no other render mode", Regex("\\b[0124567] Tr").containsMatchIn(ops))
            assertFalse("no image or path painting", Regex("\\b(re|f|S|B|Do|BI)\\b").containsMatchIn(ops.replace(Regex("<[0-9A-F]*>"), "")))
        }
    }

    @Test
    fun devanagariWithCombiningMarksRoundTrips() {
        val words = listOf("नमस्ते", "दुनिया", "कृपया", "क्षत्रिय", "हिन्दी")
        val boxes = words.indices.map { PdfOcrBox(.05f + it * .18f, .3f, .2f + it * .18f, .33f) }
        val (text, _) = extract(write(PdfPageText(words.zip(boxes).map { (w, b) -> PdfOcrToken(w, b) })))
        assertEquals(words, text.trim().split(Regex("\\s+")))
    }

    @Test
    fun scalarOutsideTheBasicPlaneUsesOneCode() {
        val book = OcrCidBook()
        book.register("A𠀀")
        assertEquals("00010002", book.encode("A𠀀"))
        assertTrue(book.toUnicode().contains("<0002> <D840DC00>"))
        val (text, _) = extract(write(PdfPageText(listOf(PdfOcrToken("A𠀀", first)))))
        assertTrue(text, text.contains("A𠀀"))
    }

    @Test
    fun embeddedFontParsesAndHasBlankGlyphs() {
        val font = TTFParser().parse(java.io.ByteArrayInputStream(InvisiblePdfTextLayer.fontBytes()))
        assertTrue(font.numberOfGlyphs >= 2)
    }

    @Test
    fun rotatedPageKeepsWordsAtTheirShownPositions() {
        // /Rotate 90: the page is shown 842 wide and 595 tall; the picture fills the shown page with a 20 pt margin.
        val placement = PdfImagePlacement(20f, 20f, 802f, 555f, 842f, 595f)
        val box = PdfOcrBox(.2f, .4f, .5f, .45f)
        val (text, positions) = extract(write(PdfPageText(listOf(PdfOcrToken("Rotated", box), PdfOcrToken("page", PdfOcrBox(.6f, .4f, .8f, .45f)))), 90, placement))
        assertTrue(text, text.contains("Rotated") && text.contains("page"))
        val run = placement.run("Rotated", box)
        val start = positions.first { it.unicode == "R" }
        assertEquals(run.x, start.xDirAdj, 1.5f)
        assertEquals(run.bottom, start.yDirAdj, 1.5f)
    }

    @Test
    fun redactedWordsAndUnpositionedTextOnRedactedPagesAreAbsent() {
        val text = PdfPageText(
            listOf(PdfOcrToken("PUBLIC", first), PdfOcrToken("SECRET", second), PdfOcrToken("UNKNOWNLEAK", null)),
            redactions = listOf(PdfOcrBox(.38f, .08f, .7f, .15f)), hasRedactions = true
        )
        val (extracted, _) = extract(write(text))
        assertTrue(extracted.contains("PUBLIC"))
        assertFalse(extracted.contains("SECRET"))
        assertFalse(extracted.contains("UNKNOWNLEAK"))
    }

    @Test
    fun aRedactionMarkOnTheScanPageKeepsItsWordsOutOfTheLayer() {
        val mark = PageAnnotation(type = AnnotationType.REDACT, x = .38f, y = .08f, width = .3f, height = .07f)
        val page = ScanPage(
            id = "p", documentId = "d", position = 0, sourcePath = "s", imagePath = "i", ocrText = "PUBLIC SECRET",
            ocrWords = listOf(OcrWord("PUBLIC", .1f, .1f, .3f, .13f), OcrWord("SECRET", .4f, .1f, .65f, .13f)),
            annotations = listOf(mark)
        )
        val tokens = PdfPageText.from(page)!!.safeTokens().map { it.text }
        assertEquals(listOf("PUBLIC"), tokens)
        val unpositioned = page.copy(ocrWords = emptyList(), ocrEdited = true)
        assertEquals(null, PdfPageText.from(unpositioned))
        // A word the user added has a box of no width (R186): written on a clean page, left out of one with a black-out.
        val added = page.copy(ocrWords = page.ocrWords + OcrWord("ADDED", .3f, .1f, .3f, .13f), ocrEdited = true)
        assertEquals(listOf("PUBLIC"), PdfPageText.from(added)!!.safeTokens().map { it.text })
        assertEquals(listOf("PUBLIC", "SECRET", "ADDED"), PdfPageText.from(added.copy(annotations = emptyList()))!!.safeTokens().map { it.text })
    }

    @Test
    fun aRedactionMarkThatCannotBeMappedDropsThePagesTextInsteadOfFailingTheExport() {
        val offPage = PageAnnotation(type = AnnotationType.REDACT, x = 1.5f, y = .1f, width = .1f, height = .1f)
        val page = ScanPage(
            id = "p", documentId = "d", position = 0, sourcePath = "s", imagePath = "i", ocrText = "SECRET",
            ocrWords = listOf(OcrWord("SECRET", .4f, .1f, .65f, .13f)), annotations = listOf(offPage)
        )
        assertEquals(null, PdfPageText.from(page))
    }

    @Test
    fun unpositionedTextIsKeptInOrderInsideThePictureWithoutPiling() {
        val words = (1..400).map { "word$it" }
        val (text, positions) = extract(write(PdfPageText(listOf(PdfOcrToken(words.joinToString(" "), null)))))
        assertEquals(words, text.trim().split(Regex("\\s+")))
        assertTrue(positions.all { it.xDirAdj >= image.left - 0.5f && it.yDirAdj <= image.top + image.height + 0.5f && it.yDirAdj >= image.top })
        val starts = positions.filter { it.unicode == "w" }.map { it.xDirAdj to it.yDirAdj }
        assertEquals("no two words start at the same place", starts.size, starts.toSet().size)
    }

    @Test
    fun editedTextWithoutBoxesIsKeptOnAnUnredactedPage() {
        val page = ScanPage(id = "p", documentId = "d", position = 0, sourcePath = "s", imagePath = "i", ocrText = "corrected text here", ocrEdited = true)
        val (text, _) = extract(write(PdfPageText.from(page)!!))
        assertEquals(listOf("corrected", "text", "here"), text.trim().split(Regex("\\s+")))
    }
}
