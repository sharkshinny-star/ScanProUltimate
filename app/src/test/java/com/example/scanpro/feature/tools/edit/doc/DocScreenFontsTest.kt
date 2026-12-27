package com.example.scanpro.feature.tools.edit.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.imaging.PdfTextEditor
import com.example.scanpro.imaging.doc.DocExtractor
import com.example.scanpro.imaging.doc.DocFontCache
import com.example.scanpro.imaging.doc.DocLayout
import com.example.scanpro.imaging.doc.DocModel
import com.example.scanpro.imaging.doc.DocR2Fixtures
import com.example.scanpro.imaging.doc.DocSaver
import com.example.scanpro.imaging.doc.edited
import com.example.scanpro.imaging.doc.withBlock
import com.example.scanpro.imaging.doc.withText
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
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

/** Document mode R5, risk 1: the screen lays changed text out with the save's own fonts and shaper, so lines break alike. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocScreenFontsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    /** A fake shaper: each letter a 0.6 em box. */
    private val blocks = object : PdfTextEditor.Shaper {
        override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
        override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
            text.indices.filter { !text[it].isWhitespace() }.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docscreen").apply { deleteRecursively(); mkdirs() }
    }

    private fun edited(input: File, text: String): DocModel {
        val m = PDDocument.load(input).use { DocExtractor.extract(it) }
        val b = m.pages[0].textBlocks.first { tb -> tb.paragraphs.any { "Charlie" in it.text } }
        val k = b.paragraphs.indexOfFirst { "Charlie" in it.text }
        val paras = b.paragraphs.toMutableList().also { it[k] = it[k].withText(text) }
        return m.withBlock(0, b.edited(paras))
    }

    private fun screen(input: File, m: DocModel, options: DocSaver.Options): Map<Int, DocLayout.Laid> {
        val original = PDDocument.load(input).use { DocExtractor.extract(it) }
        val fonts = DocScreenFonts(PDDocument.load(input), options, context.cacheDir)
        return try { fonts.layout(m.pages[0], original.pages[0]) } finally { fonts.close() }
    }

    /** F954: each make of phone has a "sans" of its own; a standard PDF font is shown in one the app carries. */
    @Test fun aStandardFontLooksTheSameOnEveryPhone() {
        val asked = ArrayList<com.example.scanpro.imaging.PdfTextEditor.Family>()
        val own = android.graphics.Typeface.create("casual", android.graphics.Typeface.NORMAL)
        val carried = { s: com.example.scanpro.imaging.doc.RunStyle -> asked += s.family; if (s.family == com.example.scanpro.imaging.PdfTextEditor.Family.ROBOTO || s.family == com.example.scanpro.imaging.PdfTextEditor.Family.GELASIO) own else null }
        fun face(f: com.example.scanpro.imaging.PdfTextEditor.Family) = DocScreenFonts.standardFace(f, com.example.scanpro.imaging.doc.RunStyle.PLAIN.copy(family = f), carried)
        org.junit.Assert.assertSame(own, face(com.example.scanpro.imaging.PdfTextEditor.Family.SANS))
        org.junit.Assert.assertSame(own, face(com.example.scanpro.imaging.PdfTextEditor.Family.SERIF))
        org.junit.Assert.assertTrue(com.example.scanpro.imaging.PdfTextEditor.Family.ROBOTO in asked && com.example.scanpro.imaging.PdfTextEditor.Family.GELASIO in asked)
        // Fixed-width letters: the phone's own, as the app carries none.
        org.junit.Assert.assertNotSame(own, face(com.example.scanpro.imaging.PdfTextEditor.Family.MONO))
    }

    @Test
    fun screenAndSaveBreakLatinTextOnTheSameLines() {
        val input = DocR2Fixtures.article(dir)
        val long = "This paragraph is long enough that it has to wrap over several lines of the column when it is laid out again by the editor and by the save alike"
        val m = edited(input, long)
        val options = DocSaver.Options(shaper = blocks)
        val laid = screen(input, m, options).values.single()
        // The paragraph re-laid (the others stay as they are on the page, on screen and in the save alike).
        val screenLines = laid.paragraphs.filter { !it.kept }.flatMap { p -> p.lines.map { it.text.trim() } }.filter { it.isNotEmpty() }
        assertTrue(screenLines.size >= 3)
        val out = File(dir, "latin.pdf")
        DocSaver.saveTo(input, m, out, options)
        val saved = PDDocument.load(out).use { PdfTextEditor.lines(it, 0) }.map { l -> l.runs.joinToString(" ") { it.text.trim() }.trim() }
        // Every line the screen shows is a line of the saved page, in the same order.
        val at = screenLines.map { s -> saved.indexOfFirst { it == s } }
        assertFalse("screen $screenLines vs saved $saved", at.contains(-1))
        assertEquals(at.sorted(), at)
    }

    @Test
    fun screenAndSaveBreakIndianTextOnTheSameLinesWithTheFakeShaper() {
        val input = DocR2Fixtures.article(dir)
        val text = "नमस्ते दुनिया यह एक लंबा अनुच्छेद है जो कई पंक्तियों में टूटता है क्षत्रिय हिन्दी भाषा में लिखा गया है और आगे भी चलता रहता है"
        val m = edited(input, text)
        val options = DocSaver.Options(shaper = blocks)
        val onScreen = screen(input, m, options).values.single()
        // The save's own layout of the same block, with its own copy of the PDF and fonts.
        val inSave = PDDocument.load(input).use { doc ->
            val shaper = DocSaver.shaperFor(DocSaver.richFonts(doc, options), m.pages[0])
            DocLayout.block(onScreen.block, shaper)
        }
        assertTrue(onScreen.lines.size >= 2)
        assertEquals(inSave.lines.map { it.start to it.end }, onScreen.lines.map { it.start to it.end })
    }

    @Test
    fun closingTheScreenFontsDeletesTheirFiles() {
        val fonts = DocScreenFonts(PDDocument(), DocSaver.Options(), context.cacheDir)
        fonts.cache.dir.mkdirs()
        File(fonts.cache.dir, "x.ttf").writeText("x")
        assertTrue(fonts.cache.dir.parentFile == DocFontCache.dirIn(context.cacheDir))
        fonts.close()
        assertFalse(fonts.cache.dir.exists())
        assertNull(DocScreenFonts.loadTypeface(File(dir, "missing.ttf")))
    }
}
