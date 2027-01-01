package com.example.scanpro.imaging

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.model.OcrScript
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F984: a form (made-up names) is translated label by label: none skipped, none joined with its neighbour, all on the same page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PdfTranslateFormTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "translate-form").apply { deleteRecursively(); mkdirs() }
    }

    private class Words(val x: Float, val y: Float, val text: String, val bold: Boolean)

    private val form = buildList {
        fun row(y: Float, vararg cells: Pair<Float, String>) = cells.forEachIndexed { i, (x, t) -> add(Words(x, y, t, i % 2 == 1)) }
        add(Words(40f, 60f, "Student details", true))
        row(90f, 40f to "Application Number", 200f to "204400112233")
        add(Words(390f, 104f, "Student photo", false))
        row(118f, 40f to "Student Name", 200f to "GARDENIA ROSEBUD")
        // Two lines of a value beside one line of its label, as a web page sets them.
        add(Words(200f, 140f, "MARIGOLD THISTLE", true)); add(Words(200f, 154f, "ROSEBUD", true))
        row(147f, 40f to "Guardian Name"); row(147f, 390f to "Date of Birth", 490f to "01-02-2003")
        row(176f, 40f to "District", 200f to "MEADOWFIELD", 390f to "Mandal", 490f to "RIVERTON")
        row(196f, 40f to "Village", 200f to "RIVERTON", 390f to "Phone No", 490f to "******1111")
        add(Words(40f, 230f, "Exam details", true))
        // The value almost touches the next label.
        row(260f, 40f to "Exam Number", 150f to "3434343434", 218f to "Exam Rank", 330f to "5656")
        row(280f, 40f to "Exam Year", 150f to "2025-26", 218f to "Exam Type", 330f to "Spring")
        add(Words(40f, 320f, "Pending at the office", false))
    }

    private fun source(): File = File(dir, "form.pdf").also { file ->
        PDDocument().use { doc ->
            val page = PDPage().also(doc::addPage)
            PDPageContentStream(doc, page).use { s ->
                for (w in form) {
                    s.beginText(); s.setFont(if (w.bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA, 12f)
                    s.newLineAtOffset(w.x, page.mediaBox.height - w.y); s.showText(w.text); s.endText()
                }
            }
            doc.save(file)
        }
    }

    private fun translate(original: File, output: TranslationOutput, given: MutableList<String>, say: (String) -> String): File = runBlocking {
        PdfTranslateTool.translate(
            context, Uri.fromFile(original), output, OcrScript.LATIN, OcrEngine(context), "form", File(dir, "out.${output.extension}"), report = { _, _, _ -> }
        ) { { text -> given += text; if (text.any { it.isLetter() }) say(text) else text } }.file
    }

    @Test fun everyLabelIsTranslatedInItsOwnPlaceOnTheSamePage() {
        val given = mutableListOf<String>()
        val out = translate(source(), TranslationOutput.PDF, given) { "Zu $it ganz lang" }
        val labels = form.map { it.text } - setOf("MARIGOLD THISTLE", "ROSEBUD") + "MARIGOLD THISTLE ROSEBUD"
        assertEquals("each phrase by itself", labels.sorted(), given.sorted())
        PDDocument.load(out).use { doc ->
            assertEquals("no second page", 1, doc.numberOfPages)
            val text = PDFTextStripper().getText(doc).replace(Regex("\\s+"), " ")
            assertEquals(text, labels.count { l -> l.any { it.isLetter() } }, Regex("\\bZu\\b").findAll(text).count())
            val lines = PdfTextEditor.lines(doc, 0, joinGapEm = 0.3f)
            for (w in form) {
                if (w.text == "ROSEBUD") continue
                val start = lines.flatMap { it.runs }.firstOrNull { abs(it.left - w.x) <= 1.5f && abs(it.baseline - w.y) <= 4f }
                assertNotNull("${w.text} is no longer at ${w.x}, ${w.y}", start)
            }
            // Nothing runs into what stands beside it.
            val runs = lines.flatMap { it.runs }
            for (a in runs) for (b in runs) if (a !== b && abs(a.baseline - b.baseline) < 2f && a.left < b.left)
                assertTrue("${a.text} runs into ${b.text}", a.right <= b.left + 0.5f)
        }
    }

    @Test fun aPageGivenByHandForLooking() {
        val page = System.getenv("TRANSLATE_LOOK")?.let(::File)?.takeIf { it.exists() } ?: return
        translate(page, TranslationOutput.PDF, mutableListOf()) { "$it translated" }.copyTo(File(page.parentFile, "out.pdf"), overwrite = true)
    }

    @Test fun wordAndPlainTextHaveEveryCellToo() {
        val out = translate(source(), TranslationOutput.TEXT, mutableListOf()) { "Zu $it" }.readText()
        for (label in listOf("Application Number", "District", "Village", "Phone No")) assertTrue("$label: $out", "Zu $label" in out)
    }

    @Test fun ordinaryPagesAreNotTakenForForms() {
        val file = File(dir, "prose.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also(doc::addPage)
            PDPageContentStream(doc, page).use { s ->
                for (column in 0..1) for (i in 0 until 12) {
                    s.beginText(); s.setFont(PDType1Font.HELVETICA, 11f); s.newLineAtOffset(60f + column * 260f, 700f - i * 14f)
                    s.showText("the garden is open and the path is long $i"); s.endText()
                }
            }
            doc.save(file)
        }
        PDDocument.load(file).use { doc ->
            val page = DocExtractor.extractPage(doc, 0, DocExtractor.Options(formCells = true))
            assertFalse(page.textBlocks.any { it.inPlace })
        }
    }
}
