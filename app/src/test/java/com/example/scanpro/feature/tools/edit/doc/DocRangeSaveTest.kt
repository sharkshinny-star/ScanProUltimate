package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocCvFixtures
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocSaver
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F1031, F1032 to the saved file: on every kind of page the editor is tried on, only the edited lines change and nothing else moves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DocRangeSaveTest {
    private val context: Application = ApplicationProvider.getApplicationContext<Application>().also { PDFBoxResourceLoader.init(it) }

    private fun lines(file: File) = PDDocument.load(file).use { d -> (0 until d.numberOfPages).map { PdfTextEditor.lines(d, it) } }

    @Test fun replacingAWordLeavesEveryOtherLineWhereItWas() {
        for (name in DocCvFixtures.ALL) {
            val cv = DocCvFixtures.build(context.cacheDir, name)
            val model = PDDocument.load(cv.file).use { DocExtractor.extract(it) }
            val vm = DocEditViewModel().also { it.begin("file:///$name"); it.loaded(model) }
            // The first word of five letters or more, replaced all over by another as long, so that no line wraps anew.
            val word = vm.model!!.pages.flatMap { it.textBlocks }.firstNotNullOf { b -> Regex("[a-z]{5,}").find(b.text)?.value }
            val other = word.reversed()
            val count = vm.replace(DocRange.find(model, word, matchCase = true), other)
            assertTrue("$name: $word", count > 0)
            val out = File(context.cacheDir, "replaced.pdf")
            assertEquals(name.toString(), emptyList<Any>(), DocSaver.saveTo(cv.file, vm.model!!, out, DocSaver.Options(), model).stops)
            val before = lines(cv.file); val after = lines(out)
            assertEquals("$name pages", before.size, after.size)
            for ((p, was) in before.withIndex()) for (line in was.filter { word !in it.text }) {
                assertTrue("$name page $p: \"${line.text}\" moved or is gone", after[p].any { it.text == line.text && abs(it.baseline - line.baseline) < 0.6f && abs(it.left - line.left) < 0.6f })
            }
            assertTrue("$name: $word is still there", after.flatten().none { word in it.text })
        }
    }
}
