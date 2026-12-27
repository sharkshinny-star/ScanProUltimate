package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocR2Fixtures
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.TextBlock
import com.example.scanpro.imaging.doc.textBlock
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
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

/** What the document editor's commands leave in the saved PDF: "Split here" on text of the page and on added text (F917). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocEditSavedTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var dir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docsaved").apply { deleteRecursively(); mkdirs() }
    }

    private fun lines(file: File) = PDDocument.load(file).use { PdfTextEditor.lines(it, 0) }

    private fun opened(input: File) = DocEditViewModel().also { vm ->
        vm.begin("file:///a.pdf")
        vm.loaded(PDDocument.load(input).use { DocExtractor.extract(it) })
    }

    private fun DocEditViewModel.saved(input: File): List<PdfTextEditor.TextLine> {
        val out = File(dir, "out.pdf")
        val report = DocSaver.saveTo(input, model!!, out, DocSaver.Options(), original)
        assertTrue(report.newPages.isEmpty())
        return lines(out).sortedBy { it.baseline }
    }

    private fun apart(lines: List<PdfTextEditor.TextLine>) = lines.zipWithNext { a, b ->
        assertTrue("\"${a.text}\" (${a.baseline}) and \"${b.text}\" (${b.baseline})", b.baseline - a.baseline > 9f)
    }

    @Test fun theTwoHalvesOfASplitParagraphAreOneUnderTheOther() {
        val input = DocR2Fixtures.article(dir)
        for (word in listOf("the report", "went")) {
            val vm = opened(input)
            val block: TextBlock = vm.model!!.pages[0].textBlocks.first { "Alpha begins" in it.text }
            assertTrue(vm.split(0, block.id, block.text.indexOf(word)))
            val lines = vm.saved(input)
            apart(lines)
            val second = lines.first { it.text.trim().startsWith(word) }
            assertTrue("the half before ends right above", lines[lines.indexOf(second) - 1].let { second.baseline - it.baseline < 20f })
            // The first line did not move, and what follows is at most a line lower.
            assertEquals(DocR2Fixtures.ARTICLE_BASELINES[0], lines.first { "Alpha" in it.text }.baseline, 0.5f)
            assertEquals(DocR2Fixtures.ARTICLE_BASELINES[1], lines.first { "Bravo" in it.text }.baseline, 16f)
        }
    }

    @Test fun addedTextSplitInTwoIsOneUnderTheOther() {
        val input = DocR2Fixtures.article(dir)
        val vm = opened(input)
        val id = vm.newBlock(0, 72f, 500f, 320f, DocEditTestKit.body)!!
        vm.typed(0, id, "First part second part")
        assertTrue(vm.split(0, id, 11))
        val second = vm.model!!.textBlock(0, vm.focus!!.blockId)!!
        assertFalse(second.text.isEmpty())
        apart(vm.saved(input).filter { it.baseline > 480f }.also { assertEquals(2, it.size) })
    }
}
