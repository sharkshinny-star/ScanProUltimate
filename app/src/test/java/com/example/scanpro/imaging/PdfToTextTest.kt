package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.core.text.isAppMessage
import com.example.scanpro.model.OcrScript
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PDF to Word or text: pages with a text layer are read with PDFBox, pages without one are handed to the OCR (faked
 * here), and the result is plain text or a .docx.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfToTextTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "pdf-to-text-test").apply { deleteRecursively(); mkdirs() }
    }

    @Test
    fun pagesWithTextAreReadFromTheirTextLayerAndNeverSentToOcr() {
        val file = pdf("text.pdf", listOf("First page words", "Second page words"))
        val asked = mutableListOf<Int>()

        val pages = read(file) { index -> asked += index; "should not be used" }

        assertEquals(2, pages.size)
        assertTrue(pages.all { it.source == PageTextSource.TEXT_LAYER })
        assertTrue(pages[0].text.contains("First page words"))
        assertTrue(pages[1].text.contains("Second page words"))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aPageWithoutTextFallsBackToOcrAndOnlyThatPage() {
        val file = pdf("mixed.pdf", listOf("Typed page", null, "Another typed page"))
        val asked = mutableListOf<Int>()

        val pages = read(file) { index -> asked += index; "  words from the scan \n" }

        assertEquals(listOf(1), asked)
        assertEquals(listOf(PageTextSource.TEXT_LAYER, PageTextSource.OCR, PageTextSource.TEXT_LAYER), pages.map { it.source })
        assertEquals("words from the scan", pages[1].text)
    }

    @Test
    fun aPageThatOcrCannotReadEitherIsMarkedAsHavingNoText() {
        val file = pdf("blank.pdf", listOf("Typed page", null))

        val pages = read(file) { "   " }

        assertEquals(PageTextSource.NONE, pages[1].source)
        assertEquals("", pages[1].text)
    }

    @Test
    fun plainTextHasAHeadingAndTheTextOfEveryPage() {
        val pages = listOf(
            PdfTextPage("Alpha line", PageTextSource.TEXT_LAYER),
            PdfTextPage("", PageTextSource.NONE),
            PdfTextPage("Gamma line", PageTextSource.OCR)
        )

        val text = PdfToTextEngine.plainText(pages)

        assertTrue(text.contains("Alpha line"))
        assertTrue(text.contains("Gamma line"))
        assertTrue(text.indexOf("Alpha line") < text.indexOf("Gamma line"))
        // One block per page, a blank line apart.
        assertEquals(3, text.trim().split("\n\n").size)
    }

    @Test
    fun theWordDocumentIsAValidZipThatHoldsTheTextOnePageAfterAnother() {
        val pages = listOf(
            PdfTextPage("Alpha line\nSecond line", PageTextSource.TEXT_LAYER),
            PdfTextPage("Gamma & <delta>", PageTextSource.OCR)
        )
        val output = File(dir, "out.docx")

        PdfToTextEngine.write("My title", pages, TextExportFormat.WORD, output)

        ZipFile(output).use { zip ->
            assertNotNull(zip.getEntry("[Content_Types].xml"))
            assertNotNull(zip.getEntry("word/styles.xml"))
            val entry = zip.getEntry("word/document.xml")
            assertNotNull(entry)
            val xml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            assertTrue(xml.contains("My title"))
            assertTrue(xml.contains("Alpha line"))
            assertTrue(xml.contains("Second line"))
            // Markup in the text is escaped, and the pages are apart by a page break.
            assertTrue(xml.contains("Gamma &amp; &lt;delta&gt;"))
            assertTrue(xml.contains("w:type=\"page\""))
        }
    }

    @Test
    fun thePowerPointFileHoldsOneSlidePerPageAndANoteForAnEmptyPage() {
        val pages = listOf(
            PdfTextPage("Alpha line\nSecond line", PageTextSource.TEXT_LAYER),
            PdfTextPage("", PageTextSource.NONE)
        )
        val output = File(dir, "out.pptx")

        PdfToTextEngine.write("My title", pages, TextExportFormat.POWERPOINT, output)

        ZipFile(output).use { zip ->
            val first = zip.getInputStream(zip.getEntry("ppt/slides/slide1.xml")).bufferedReader().readText()
            val second = zip.getInputStream(zip.getEntry("ppt/slides/slide2.xml")).bufferedReader().readText()
            assertTrue(first.contains("Alpha line") && first.contains("Second line"))
            assertTrue(second.contains(com.example.scanpro.core.text.AppStrings.get(com.example.scanpro.R.string.tools_text_page_empty)))
        }
    }

    @Test
    fun pageListIsCutShortWhenLong() {
        assertEquals("3, 4, 9", PdfToTextEngine.pageList(listOf(3, 4, 9)))
        assertEquals("1, 2…", PdfToTextEngine.pageList(listOf(1, 2, 3), limit = 2))
    }

    @Test
    fun convertWritesATextFileFromATextPdfWithoutNeedingOcr() = runBlocking {
        val file = pdf("source.pdf", listOf("Readable words on page one"))
        val output = File(dir, "result.txt")

        val outcome = PdfToTextEngine.convert(
            context, Uri.fromFile(file), TextExportFormat.TEXT, OcrScript.LATIN, OcrEngine(context), "source", output
        )

        assertEquals(1, outcome.pageCount)
        assertEquals(1, outcome.textLayerPages)
        assertTrue(outcome.ocrPages.isEmpty())
        assertTrue(outcome.emptyPages.isEmpty())
        assertTrue(output.readText().contains("Readable words on page one"))
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("pdftext_") })
    }

    @Test
    fun aProtectedPdfAsksForItsPasswordAndThenGivesAnUnprotectedResult() {
        val locked = pdf("locked.pdf", listOf("Secret words"), userPassword = "open sesame")
        val output = File(dir, "locked.txt")
        val uri = Uri.fromFile(locked)

        val none = passwordNeeded { convert(uri, output, null) }
        assertFalse(none.wrongPassword)
        val wrong = passwordNeeded { convert(uri, output, "not it") }
        assertTrue(wrong.wrongPassword)
        assertFalse(output.exists())

        val outcome = runBlocking { convert(uri, output, "open sesame") }
        assertEquals(1, outcome.pageCount)
        assertTrue(output.readText().contains("Secret words"))
    }

    /** Text recognition that cannot start (no Play services); counts how often it was asked to. */
    private inner class NoOcr : OcrEngine(context) {
        var prepares = 0
        override suspend fun prepare(script: OcrScript) {
            prepares++
            throw UserFacingException(R.string.msg_ocr_needs_play_services)
        }
    }

    private fun convertWithoutOcr(pageTexts: List<String?>, output: File, ocr: OcrEngine) = runBlocking {
        PdfToTextEngine.convert(context, Uri.fromFile(pdf("scan.pdf", pageTexts)), TextExportFormat.WORD, OcrScript.LATIN, ocr, "scan", output)
    }

    @Test
    fun aScannedPdfWithoutTheTextModelSaysSoAfterOneTryInsteadOfBlamingThePdf() {
        val ocr = NoOcr()
        val output = File(dir, "scan.docx")

        val error = runCatching { convertWithoutOcr(listOf(null, null, null), output, ocr) }.exceptionOrNull()

        assertEquals(R.string.msg_ocr_needs_play_services, (error as UserFacingException).messageRes)
        assertEquals(1, ocr.prepares)
        assertFalse(output.exists())
    }

    @Test
    fun aMixedPdfWithoutTheTextModelIsStillConvertedAndCarriesTheReason() {
        val ocr = NoOcr()
        val output = File(dir, "mixed.docx")

        val outcome = convertWithoutOcr(listOf("Typed page", null, null), output, ocr)

        assertTrue(output.length() > 0)
        assertEquals(listOf(2, 3), outcome.emptyPages)
        assertEquals(1, ocr.prepares)
        assertEquals(AppStrings.get(R.string.msg_ocr_needs_play_services), outcome.ocrProblem)
    }

    @Test
    fun aTypedPdfNeverAsksForTheTextModel() {
        val ocr = NoOcr()

        val outcome = convertWithoutOcr(listOf("Typed page", "Another typed page"), File(dir, "typed.docx"), ocr)

        assertEquals(0, ocr.prepares)
        assertEquals(null, outcome.ocrProblem)
    }

    @Test
    fun aModelStillDownloadingAfterTheWaitIsAMessageForPeople() {
        val error = OcrEngine.modelStillDownloading("Latin")
        assertEquals(R.string.msg_ocr_model_downloading_retry, error.messageRes)
        assertTrue(isAppMessage(error))
    }

    private suspend fun convert(uri: Uri, output: File, password: String?) =
        PdfToTextEngine.convert(context, uri, TextExportFormat.TEXT, OcrScript.LATIN, OcrEngine(context), "locked", output, password)

    private fun passwordNeeded(block: suspend () -> Unit): PdfPasswordNeededException {
        try {
            runBlocking { block() }
        } catch (asked: PdfPasswordNeededException) {
            return asked
        }
        fail("The tool should have asked for a password")
        throw AssertionError()
    }

    // A legacy Indian-font page (Kruti Dev and the like) has a text layer made of glyph codes; it is read with OCR (#18).
    private val krutiDevLine = "\u00BCjk\u00C6\u00DDh; \u00A2fK\u00A6k \u00BDfodkl \u00BCvkS|ksfxd\u00BD \u00A7kk\u00BE\u00CCk \u00D2\u00DBl\u00DEk"

    @Test
    fun aPageWhoseTextLayerIsLegacyFontGlyphCodesIsReadWithOcr() {
        val file = pdf("legacy.pdf", listOf(krutiDevLine, "A normal English page with enough words to be real text."))
        val asked = mutableListOf<Int>()
        val pages = read(file) { index -> asked += index; "\u0928\u092E\u0938\u094D\u0924\u0947" }
        assertEquals(listOf(0), asked)
        assertEquals(PageTextSource.OCR, pages[0].source)
        assertEquals(PageTextSource.TEXT_LAYER, pages[1].source)
        // Make searchable counts pages the same way, so it OCRs the legacy page and keeps the real one.
        val counts = PDDocument.load(file).use { PageTextRules.visibleCharsPerPage(it) }
        assertEquals(0, counts[0])
        assertTrue(counts[1] > 0)
    }

    @Test
    fun ordinaryTextIsNeverMistakenForLegacyFontGlyphs() {
        val unreadable = PageTextRules::looksUnreadable
        assertFalse(unreadable("The quick brown fox jumps over the lazy dog. Price: 25 \u00B0C, 5 m\u00B2, 10 \u00B1 2."))
        assertFalse(unreadable("\u00C9t\u00E9 \u00E0 l'\u00E9cole, o\u00F9 l'\u00E9l\u00E8ve \u00E9tudie la fran\u00E7aise. \u00AB Bonjour \u00BB, dit-il."))
        assertFalse(unreadable("\u00BFC\u00F3mo est\u00E1s? \u00A1Ma\u00F1ana es el 1\u00BA de mayo! Educaci\u00F3n y informaci\u00F3n."))
        assertFalse(unreadable("\u00DCBER DIE \u00C4NDERUNG DER \u00D6FFENTLICHEN \u00C7ARS\u00C9 \u00C9COLE \u00C0 L'\u00C9TUDE \u00D1OQUI"))
        assertFalse(unreadable("\u0928\u092E\u0938\u094D\u0924\u0947 \u092D\u093E\u0930\u0924 \u0938\u0930\u0915\u093E\u0930 \u0915\u0947 \u0935\u093F\u0915\u093E\u0938 \u0939\u0947\u0924\u0941 \u092F\u094B\u091C\u0928\u093E"))
        assertFalse(unreadable("\u0BA4\u0BAE\u0BBF\u0BB4\u0BCD \u0BAE\u0BCA\u0BB4\u0BBF \u0B87\u0BA9\u0BBF\u0BAE\u0BC8\u0BAF\u0BBE\u0BA9\u0BA4\u0BC1"))
        // A bulleted list: the private-use bullet that opens each line is not counted.
        assertFalse(unreadable((1..12).joinToString("\n") { "\uF0B7 item number $it with a few words" }))
        assertFalse(unreadable(""))
        // Review batch 3, m3: a UK statement, a statute's contents, TeX accents and tick boxes stay text.
        assertFalse(unreadable((1..10).joinToString("\n") { "\u00A3$it.50 paid \u00A3${it}0 \u00A7$it \u00A5$it \u00A2$it" }))
        assertFalse(unreadable("R\u00B4esum\u00B4e de l\u00B4\u00B4etude, na\u00A8\u0131ve gar\u00B8con, d\u00B4ej\u00B4a vu, \u00B4el\u00B4eve"))
        assertFalse(unreadable((1..10).joinToString("\n") { "Item $it \uF0FE done \uF0A8 open \u00C5RHUS \u00C6RE" }))
        assertTrue(unreadable(krutiDevLine + "\n" + krutiDevLine))
        assertTrue(unreadable("abc \uFFFD\uFFFD\uFFFD\uFFFD\uFFFD\uFFFD\uFFFD\uFFFD def"))
        assertEquals(0, PageTextRules.usableVisible(krutiDevLine))
        assertEquals(5, PageTextRules.usableVisible("hello"))
    }

    private fun read(file: File, ocr: suspend (Int) -> String): List<PdfTextPage> = runBlocking {
        PDDocument.load(file).use { document -> PdfToTextEngine.readPages(document, ocr) }
    }

    /** A PDF with one page per entry; a null entry is a page with nothing on it, like a scan with no text layer. */
    private fun pdf(name: String, pageTexts: List<String?>, userPassword: String? = null): File {
        val file = File(dir, name)
        PDDocument().use { document ->
            pageTexts.forEach { text ->
                val page = PDPage()
                document.addPage(page)
                if (text != null) {
                    PDPageContentStream(document, page).use { stream ->
                        stream.beginText()
                        stream.setFont(PDType1Font.HELVETICA, 12f)
                        stream.newLineAtOffset(50f, 700f)
                        stream.showText(text)
                        stream.endText()
                    }
                }
            }
            if (userPassword != null) {
                document.protect(
                    StandardProtectionPolicy(userPassword, userPassword, AccessPermission()).apply { encryptionKeyLength = 128 }
                )
            }
            document.save(file)
        }
        return file
    }
}
