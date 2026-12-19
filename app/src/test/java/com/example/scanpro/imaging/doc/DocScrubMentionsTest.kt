package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R3 privacy decision: bookmark titles, document details and other people's notes that quote a removed word are cleared by
 * the save step's switch (default on), and left alone, but counted, when it is off. The write through [DocEditTool]
 * (what the screen's Save runs) keeps the edited text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocScrubMentionsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docscrubmentions").apply { deleteRecursively(); mkdirs() }
    }

    /** The article fixture with a bookmark, a title, and a note on page 1 (far from the text) that all quote "Bravo". */
    private fun withMentions(): File {
        val input = DocR2Fixtures.article(dir)
        val out = File(dir, "mentions.pdf")
        PDDocument.load(input).use { doc ->
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            outline.addLast(PDOutlineItem().apply { title = "Bravo section" })
            outline.addLast(PDOutlineItem().apply { title = "Appendix" })
            doc.documentInformation.title = "Notes on Bravo"
            doc.documentInformation.subject = "Quarterly"
            val note = PDAnnotationText().apply { rectangle = PDRectangle(500f, 20f, 16f, 16f); contents = "Please recheck Bravo here" }
            doc.getPage(0).annotations = doc.getPage(0).annotations + note
            doc.save(out)
        }
        return out
    }

    private fun removeBravo(input: File): Pair<DocModel, DocModel> {
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val block = m.pages[0].textBlocks.first { b -> b.paragraphs.any { "Bravo" in it.text } }
        val paras = block.paragraphs.map { p -> if ("Bravo" in p.text) p.withText(p.text.replace("Bravo", "Delta")) else p }
        return m to m.withBlock(0, block.edited(paras))
    }

    private fun titles(file: File) = PDDocument.load(file).use { doc ->
        doc.documentCatalog.documentOutline.children().map { it.title } to doc.documentInformation.title
    }

    @Test fun theSwitchOnClearsBookmarksDetailsAndNotesThatQuoteTheRemovedWord() {
        val input = withMentions()
        val (original, edited) = removeBravo(input)
        val out = File(dir, "on.pdf")
        val report = DocSaver.saveTo(input, edited, out, DocSaver.Options(scrubMentions = true), original)
        assertEquals(3, report.mentions)
        val (bookmarks, title) = titles(out)
        assertFalse(bookmarks.any { "Bravo" in it })
        assertTrue("Appendix" in bookmarks)
        assertTrue(title.isNullOrEmpty())
        PDDocument.load(out).use { doc ->
            assertTrue(doc.getPage(0).annotations.filterIsInstance<PDAnnotationText>().none { "Bravo" in (it.contents ?: "") })
            assertEquals("Quarterly", doc.documentInformation.subject)
        }
        assertFalse(PdfByteScan.contains(out, "Bravo"))
    }

    @Test fun theSwitchOffLeavesThemButStillCountsThem() {
        val input = withMentions()
        val (original, edited) = removeBravo(input)
        val out = File(dir, "off.pdf")
        val report = DocSaver.saveTo(input, edited, out, DocSaver.Options(scrubMentions = false), original)
        assertEquals(3, report.mentions)
        val (bookmarks, title) = titles(out)
        assertTrue(bookmarks.any { "Bravo" in it })
        assertEquals("Notes on Bravo", title)
    }

    @Test fun aSaveThatRemovesNoWordFindsNothingToScrub() {
        val input = withMentions()
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val block = m.pages[0].textBlocks.first { b -> b.paragraphs.any { "Bravo" in it.text } }
        // The same words, typed again: nothing is gone from the document.
        val out = File(dir, "same.pdf")
        val report = DocSaver.saveTo(input, m.withBlock(0, block.edited(block.paragraphs.map { it.withText(it.text + " ") })), out, original = m)
        assertEquals(0, report.mentions)
    }

    @Test fun theEditorsWriteKeepsTheEditedTextAndReportsTheMentions() = runBlocking {
        val input = withMentions()
        val (original, edited) = removeBravo(input)
        val out = File(dir, "tool.pdf")
        var said: DocSaver.Report? = null
        val result = DocEditTool.save(context, Uri.fromFile(input), edited, original, true, out) { said = it }
        assertEquals(out, result.outputFile)
        assertEquals(3, said!!.mentions)
        val text = PDDocument.load(out).use { PDFTextStripper().getText(it) }
        assertTrue(text, "Delta" in text)
        assertFalse(text, "Bravo" in text)
        assertTrue("Quarterly report" in text)
        assertFalse(titles(out).first.any { "Bravo" in it })
    }
}
