package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.model.OcrScript
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Translate PDF end to end with a stand-in translator and made-up pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfTranslateToolTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val words = mapOf("The garden is open today" to "Le jardin est ouvert", "Bring your own lunch" to "Apportez votre repas")

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "translate-test").apply { deleteRecursively(); mkdirs() }
    }

    private fun source(): File = File(dir, "source.pdf").also { file ->
        PDDocument().use { doc ->
            for (text in words.keys) {
                val page = PDPage().also(doc::addPage)
                PDPageContentStream(doc, page).use { s ->
                    s.beginText(); s.setFont(PDType1Font.HELVETICA, 12f); s.newLineAtOffset(72f, 700f); s.showText(text); s.endText()
                }
            }
            doc.save(file)
        }
    }

    private fun run(output: TranslationOutput, original: File = source(), labels: MutableList<String> = mutableListOf(), ocr: OcrEngine = OcrEngine(context), translate: suspend (String) -> String = { words[it.trim()] ?: it }): TranslatedPdf {
        val out = File(dir, "out.${output.extension}")
        return runBlocking {
            PdfTranslateTool.translate(
                context, Uri.fromFile(original), output, OcrScript.LATIN, ocr, "source", out,
                report = { _, _, label -> labels += label }
            ) { sample -> assertTrue(sample, "garden" in sample); translate }
        }
    }

    @Test fun aPdfKeepsItsPagesAndNoneOfTheOriginalWords() {
        val labels = mutableListOf<String>()
        val original = source()
        val before = original.readBytes()
        val done = run(TranslationOutput.PDF, original, labels)
        assertEquals("pdf", done.file.extension)
        PDDocument.load(done.file).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val text = PDFTextStripper().getText(doc)
            for ((old, new) in words) {
                assertTrue(text, new in text)
                assertFalse(text, old in text)
            }
        }
        assertTrue("$labels", com.example.scanpro.core.text.AppStrings.get(com.example.scanpro.R.string.tools_translate_page, 2, 2) in labels)
        assertTrue("the original is untouched", before.contentEquals(original.readBytes()))
        assertEquals("nothing left behind", emptyList<String>(), context.cacheDir.list().orEmpty().filter { it.startsWith("translate_") })
    }

    @Test fun wordAndTextCarryTheTranslation() {
        val text = run(TranslationOutput.TEXT)
        for (new in words.values) assertTrue(new in text.file.readText() && new in text.text)
        val word = ZipFile(run(TranslationOutput.WORD).file).use { zip -> zip.getInputStream(zip.getEntry("word/document.xml")).readBytes().decodeToString() }
        for (new in words.values) assertTrue(word, new in word)
    }

    @Test fun withoutTheTextModelAScanSaysSoAndAMixedPdfCarriesTheReason() {
        var prepares = 0
        val noOcr = object : OcrEngine(context) {
            override suspend fun prepare(script: OcrScript) {
                prepares++
                throw UserFacingException(R.string.msg_ocr_needs_play_services)
            }
        }
        val scan = File(dir, "scan.pdf")
        PDDocument().use { doc -> repeat(3) { doc.addPage(PDPage()) }; doc.save(scan) }
        val error = runCatching { run(TranslationOutput.TEXT, scan, ocr = noOcr) }.exceptionOrNull()
        assertEquals(R.string.msg_ocr_needs_play_services, (error as UserFacingException).messageRes)
        assertEquals(1, prepares)
        assertFalse(File(dir, "out.txt").exists())

        val mixed = source()
        PDDocument.load(mixed).use { doc -> doc.addPage(PDPage()); doc.save(File(dir, "mixed.pdf")) }
        val done = run(TranslationOutput.TEXT, File(dir, "mixed.pdf"), ocr = noOcr)
        assertEquals(listOf(AppStrings.get(R.string.msg_ocr_needs_play_services)), done.notes)
    }

    @Test fun stoppingLeavesNoFile() {
        try {
            run(TranslationOutput.PDF) { throw CancellationException("stopped") }
            fail("should have stopped")
        } catch (_: CancellationException) {
        }
        assertFalse(File(dir, "out.pdf").exists())
        assertEquals(emptyList<String>(), context.cacheDir.list().orEmpty().filter { it.startsWith("translate_") })
    }
}
