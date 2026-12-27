package com.example.scanpro.imaging.doc

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSFloat
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.font.PDType3Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Document mode R5: embedded fonts for the screen, the shared fallback chain, and Indian scripts through the save. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocFontsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File

    /** A fake shaper: each letter a 0.6 em box (as in DocSaverTest). */
    private val blocks = object : PdfTextEditor.Shaper {
        override fun width(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) = text.length * 0.6f
        override fun outline(text: String, family: PdfTextEditor.Family, bold: Boolean, italic: Boolean) =
            text.indices.filter { !text[it].isWhitespace() }.map { i -> floatArrayOf(i * 0.6f, 0f, i * 0.6f + 0.5f, 0f, i * 0.6f + 0.5f, 0.7f, i * 0.6f, 0.7f) }
    }

    @Before
    fun setUp() {
        PDFBoxResourceLoader.init(context)
        dir = File(context.cacheDir, "docfonts").apply { deleteRecursively(); mkdirs() }
    }

    private fun style(ref: String) = RunStyle(ref, PdfTextEditor.Family.SANS, 12f, bold = false, italic = false, colour = 0)

    /** A one-page PDF writing "Hello" in a subset of the carried Roboto, plus Helvetica, a Type 3 font and a bare CFF font. */
    private fun fontsPdf(): File {
        val file = File(dir, "fonts.pdf")
        PDDocument().use { doc ->
            val page = PDPage().also { doc.addPage(it) }
            // Whole (keeps its cmap) and as PDFBox subsets it (no cmap: made into a new file for the screen).
            val roboto = context.resources.openRawResource(R.font.roboto_regular).use { PDType0Font.load(doc, it, false) }
            val subset = context.resources.openRawResource(R.font.inter_regular).use { PDType0Font.load(doc, it, true) }
            PDPageContentStream(doc, page).use { s ->
                s.beginText(); s.setFont(roboto, 12f); s.newLineAtOffset(72f, 700f); s.showText("Hello"); s.endText()
                s.beginText(); s.setFont(subset, 12f); s.newLineAtOffset(72f, 660f); s.showText("Subset"); s.endText()
                s.beginText(); s.setFont(PDType1Font.HELVETICA, 12f); s.newLineAtOffset(72f, 680f); s.showText("Plain"); s.endText()
            }
            val resources: PDResources = page.resources
            val type3 = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TYPE3); setName(COSName.NAME, "DrawnT3")
                setItem(COSName.FONT_MATRIX, COSArray().apply { listOf(0.001f, 0f, 0f, 0.001f, 0f, 0f).forEach { add(COSFloat(it)) } })
                setItem(COSName.FONT_BBOX, COSArray().apply { repeat(4) { add(COSFloat(0f)) } })
                setItem(COSName.CHAR_PROCS, COSDictionary())
            }
            resources.put(COSName.getPDFName("T3"), PDType3Font(type3))
            val cff = PDStream(doc, ByteArrayInputStream(ByteArray(64) { it.toByte() })).also { it.cosObject.setItem(COSName.SUBTYPE, COSName.getPDFName("Type1C")) }
            val descriptor = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT_DESC); setName(COSName.FONT_NAME, "BareCff"); setInt(COSName.FLAGS, 32)
                setItem(COSName.FONT_FILE3, cff)
            }
            val bare = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT); setItem(COSName.SUBTYPE, COSName.TYPE1); setName(COSName.BASE_FONT, "BareCff")
                setItem(COSName.FONT_DESC, descriptor)
            }
            (page.resources.cosObject.getDictionaryObject(COSName.FONT) as COSDictionary).setItem(COSName.getPDFName("FC"), bare)
            doc.save(file)
        }
        return file
    }

    @Test
    fun anEmbeddedFontIsWrittenToTheCacheAndCoversOnlyItsLetters() {
        val cache = DocFontCache(File(dir, "pdfedit_doc/fonts"))
        PDDocument.load(fontsPdf()).use { doc ->
            val ref = PdfTextEditor.spans(doc, 0).first { it.text.contains("Hello") }.fontName
            val font = cache.extract(doc, 0, ref)
            assertNotNull(font)
            assertTrue(font!!.file.exists() && font.file.parentFile == cache.dir)
            assertTrue(font.covers("Hello z"))
            // The carried Roboto holds Western letters only: Greek is not in it.
            assertFalse(font.covers("Ω"))
            val chain = DocFontChain({ cache.extract(doc, 0, it) }, { null })
            assertTrue(chain.pick(style(ref), "Hell") is FontLink.Pdf)
            // A letter the font lacks falls back (no standard font has Greek: the system font); the rest stays in the PDF's.
            val runs = chain.runs(style(ref), "Hello Ωμ")
            assertTrue(runs.first().second is FontLink.Pdf)
            assertEquals(FontLink.System(PdfTextEditor.Family.SANS), runs.last().second)
            assertEquals("Ωμ", "Hello Ωμ".substring(runs.last().first))
            // A subset without a Unicode cmap is made into a font Android can load (F949); a letter it lacks goes to the standard font.
            val subsetRef = PdfTextEditor.spans(doc, 0).first { it.text.contains("Subset") }.fontName
            assertTrue(cache.extract(doc, 0, subsetRef)!!.covers("Subset"))
            assertTrue(chain.pick(style(subsetRef), "Subset") is FontLink.Pdf)
            assertEquals(FontLink.Standard(PdfTextEditor.Family.SANS), chain.pick(style(subsetRef), "Q"))
        }
        cache.clear()
        assertFalse(cache.dir.exists())
    }

    @Test
    fun unusableFontsFallBack() {
        val cache = DocFontCache(File(dir, "pdfedit_doc/fonts"))
        PDDocument.load(fontsPdf()).use { doc ->
            assertNull("not embedded", cache.extract(doc, 0, "Helvetica"))
            assertNull("Type 3", cache.extract(doc, 0, "DrawnT3"))
            assertNull("bare CFF", cache.extract(doc, 0, "BareCff"))
            assertNull("no such font", cache.extract(doc, 0, "Missing"))
            val chain = DocFontChain({ cache.extract(doc, 0, it) }, { null })
            assertEquals(FontLink.Standard(PdfTextEditor.Family.SANS), chain.pick(style("Helvetica"), "Plain"))
            assertEquals(FontLink.Standard(PdfTextEditor.Family.SANS), chain.pick(style("DrawnT3"), "abc"))
            assertEquals(FontLink.System(PdfTextEditor.Family.SANS), chain.pick(style("BareCff"), "Ωμέγα"))
        }
        assertTrue(cache.dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun indianScriptsGoToTheirScriptFont() {
        val files = IndicScript.entries.associateWith { File(dir, it.language + ".ttf") }
        val chain = DocFontChain({ null }, { files[it] })
        val samples = mapOf("हिन्दी" to IndicScript.DEVANAGARI, "తెలుగు" to IndicScript.TELUGU, "ಕನ್ನಡ" to IndicScript.KANNADA,
            "தமிழ்" to IndicScript.TAMIL, "മലയാളം" to IndicScript.MALAYALAM)
        for ((word, script) in samples) {
            val runs = chain.runs(style("F1"), "Name: $word")
            assertEquals(2, runs.size)
            assertEquals(FontLink.Script(script, files[script]), runs.last().second)
            assertEquals(word, "Name: $word".substring(runs.last().first))
        }
    }

    @Test
    fun indianTextSurvivesSaveAndReExtraction() {
        val words = listOf("नमस्ते दुनिया", "తెలుగు భాష", "ಕನ್ನಡ ಭಾಷೆ", "தமிழ் மொழி", "മലയാളം ഭാഷ")
        for ((n, words2) in words.withIndex()) {
            val input = DocR2Fixtures.article(dir)
            val m = PDDocument.load(input).use { DocExtractor.extract(it) }
            val b = m.pages[0].textBlocks.first { tb -> tb.paragraphs.any { "Charlie" in it.text } }
            val k = b.paragraphs.indexOfFirst { "Charlie" in it.text }
            val paras = b.paragraphs.toMutableList().also { it[k] = it[k].withText(words2) }
            val out = File(dir, "indic$n.pdf")
            DocSaver.saveTo(input, m.withBlock(0, b.edited(paras)), out, DocSaver.Options(shaper = blocks))
            val text = PDDocument.load(out).use { d -> PDFTextStripper().getText(d) }
            for (w in words2.split(' ')) assertTrue("$w not in ${text.take(200)}", text.contains(w))
            assertFalse(text.contains("Charlie"))
        }
    }
}
