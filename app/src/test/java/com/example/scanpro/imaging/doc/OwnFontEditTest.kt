package com.example.scanpro.imaging.doc

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.imaging.PdfOwnLetters
import com.example.scanpro.imaging.PdfPageDrawer
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A changed line keeps the size (F948) and the font (F949) it has in the PDF, on the screen and in the saved file. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class OwnFontEditTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val words = listOf(100f to "House rules", 130f to "Pets are not allowed", 160f to "Bring your own cup")
    private val letters = words.joinToString("") { it.second }.toSortedSet().joinToString("")

    @Before fun setUp() { PDFBoxResourceLoader.init(context); dir = File(context.cacheDir, "ownfont").apply { deleteRecursively(); mkdirs() } }

    private fun helvetica(name: String, scale: Float) = OwnFontPdfs.page(File(dir, name), words, scale = scale, font = { PDType1Font.HELVETICA })
    private fun numbered(name: String = "n.pdf", scale: Float = 1f) =
        OwnFontPdfs.page(File(dir, name), words, scale = scale, font = { OwnFontPdfs.numbered(context, it, letters) }) { _, t -> ByteArray(t.length) { (letters.indexOf(t[it]) + 1).toByte() } }

    /** [file] with " at night" typed after "allowed" in Edit text and saved. */
    private fun typed(file: File, more: String = " at night"): File {
        val model = PDDocument.load(file).use { DocExtractor.extract(it) }
        val block = model.pages[0].textBlocks.first { b -> "Pets" in b.text }
        val changed = block.edited(block.paragraphs.map { p -> if ("Pets" in p.text) p.copy(runs = p.runs.map { it.copy(text = it.text.replace("allowed", "allowed$more")) }) else p })
        val out = File(dir, "saved_${file.name}")
        DocSaver.saveTo(file, model.withBlock(0, changed), out, DocSaver.Options(), model)
        return out
    }

    private fun span(file: File, word: String) = PDDocument.load(file).use { d -> PdfTextEditor.spans(d, 0).first { word in it.text } }

    /** The line whose letters stand on [baseline]: its text, the fonts and the sizes in it. */
    private fun line(file: File, baseline: Float): Triple<String, Set<String>, Set<Float>> = PDDocument.load(file).use { d ->
        val line = PdfTextEditor.lines(d, 0).single { it.top < baseline - 2f && it.bottom > baseline - 2f }
        val spans = PdfTextEditor.spans(d, 0).filter { it.top < baseline - 2f && it.bottom > baseline - 2f && it.text.isNotBlank() }
        Triple(line.text, spans.map { it.fontName }.toSet(), spans.map { it.fontSize }.toSet())
    }

    @Test fun theSizeReadIsTheSizeOnThePage() {
        for (scale in listOf(1f, 0.75f, 0.5f, 0.24f, 3f)) {
            val spans = PDDocument.load(helvetica("s.pdf", scale)).use { PdfTextEditor.spans(it, 0) }
            for (s in spans) assertEquals("$scale: ${s.text}", 10.5f, s.fontSize, 0.02f)
        }
    }

    @Test fun aLineTypedInKeepsItsSizeOnAScaledPage() {
        for (scale in listOf(0.75f, 0.5f, 3f)) {
            val before = helvetica("t.pdf", scale)
            val was = span(before, "Pets")
            val now = span(typed(before), "Pets")
            val (text, _, sizes) = line(typed(before), 130f)
            assertEquals("Pets are not allowed at night", text)
            assertEquals("one size at $scale", 1, sizes.size)
            assertEquals("size at $scale", was.fontSize, now.fontSize, 0.02f)
            assertEquals("start at $scale", was.left, now.left, 0.2f)
            assertEquals("height at $scale", was.bottom, now.bottom, 0.2f)
        }
    }

    /** F955: words typed at the end of the page's longest line went to a new line with half the page free beside it. */
    @Test fun aLineGrowsIntoTheFreeRoomBesideIt() {
        val block = PDDocument.load(helvetica("r.pdf", 1f)).use { DocExtractor.extract(it) }.pages[0].textBlocks.first { b -> "Pets" in b.text }
        assertEquals("the page's margin on the other side", 595f - 60f, block.roomRight, 1f)
        val (text, _, _) = line(typed(helvetica("r.pdf", 1f), " at night, or in the garden in the day"), 130f)
        assertEquals("Pets are not allowed at night, or in the garden in the day", text)
        // Words beside it stop it half way; a column whose lines wrap keeps its width.
        val beside = OwnFontPdfs.page(File(dir, "s.pdf"), words, font = { PDType1Font.HELVETICA })
        PDDocument.load(beside).use { doc ->
            com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, doc.getPage(0), com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND, true, true).use { c ->
                for ((top, t) in listOf(100f to "Fee", 130f to "Ten", 160f to "Six")) { c.beginText(); c.setFont(PDType1Font.HELVETICA, 10.5f); c.newLineAtOffset(400f, 842f - top); c.showText(t); c.endText() }
            }
            doc.save(File(dir, "s2.pdf"))
        }
        val stopped = PDDocument.load(File(dir, "s2.pdf")).use { DocExtractor.extract(it) }.pages[0]
        for (b in stopped.textBlocks.filter { "Pets" in it.text }) assertTrue("room to ${b.roomRight}", !(b.roomRight > 400f))
        val wrapped = PDDocument.load(DocFixtures.perWord(dir)).use { DocExtractor.extract(it) }.pages[0].textBlocks
        assertTrue(wrapped.all { it.roomRight.isNaN() })
    }

    @Test fun aLabelNarrowerThanAnyMarginIsRead() {
        val label = OwnFontPdfs.page(File(dir, "l.pdf"), listOf(100f to "Pets"), left = 5f, width = 60f, font = { PDType1Font.HELVETICA })
        assertEquals("Pets", PDDocument.load(label).use { DocExtractor.extract(it) }.pages[0].textBlocks.single().text)
    }

    @Test fun aFontThatNumbersItsLettersIsWrittenInAgain() {
        val file = numbered(scale = 0.75f)
        PDDocument.load(file).use { doc ->
            val font = doc.getPage(0).resources.let { it.getFont(it.fontNames.first()) }
            // As it was: the library's own way refuses the letters.
            assertTrue(runCatching { font.encode("Pets") }.isFailure)
            val own = PdfOwnLetters.writable(font)
            assertSame("the same font in the file", font.cosObject, own.cosObject)
            assertEquals((letters.indexOf('P') + 1).toByte(), own.encode("P").single())
            assertTrue(PdfTextEditor.canShow(own, "Pets are"))
            assertFalse("a letter the PDF has no copy of", PdfTextEditor.canShow(own, "Z"))
            assertSame("asked again, the same", own, PdfOwnLetters.writable(font))
        }
        val (text, fonts, sizes) = line(typed(file, " as a pet is loud"), 130f)
        assertEquals("Pets are not allowed as a pet is loud", text)
        assertEquals(setOf("Inter-Regular"), fonts)
        assertEquals(10.5f, sizes.single(), 0.02f)
    }

    /** One letter the PDF's copy of the font lacks is drawn in a stand-in; the rest of the line stays as it was. */
    @Test fun onlyAMissingLetterIsInAnotherFont() {
        val file = typed(numbered(), " at Zoo")
        assertEquals("Pets are not allowed at Zoo", line(file, 130f).first)
        val others = PDDocument.load(file).use { PdfTextEditor.spans(it, 0) }.filter { it.fontName != "Inter-Regular" }
        assertEquals(listOf("Z"), others.map { it.text.trim() })
    }

    @Test fun theScreenDrawsTheNumberedFontsOwnShapes() {
        val cache = DocFontCache(File(dir, "fonts"))
        val font = PDDocument.load(numbered()).use { cache.extract(it, 0, "Inter-Regular") }
        assertNotNull(font)
        assertTrue(font!!.covers("Pets are not allowed"))
        assertFalse(font.covers("Z"))
        val made = Typeface.createFromFile(font.file)
        val real = ResourcesCompat.getFont(context, R.font.inter_regular)!!
        val text = "Pets are not allowed"
        assertEquals(paint(real).measureText(text), paint(made).measureText(text), 1.5f)
        val a = ink(real, text); val b = ink(made, text); val other = ink(Typeface.SERIF, text)
        assertTrue("${unlike(a, b)} of the ink differs", unlike(a, b) < 0.06f)
        assertTrue("the test can tell fonts apart", unlike(a, other) > 0.3f)
        cache.clear()
    }

    /** Bare CFF, as page-layout programs embed: Android cannot load it, so it is made into a font it can. */
    @Test fun aBareCffFontIsShownAndEveryLetterIsDrawn() {
        val file = OwnFontPdfs.page(File(dir, "b.pdf"), listOf(200f to "ABAB"), size = 40f, font = { OwnFontPdfs.boxes(it) }) { _, t -> t.toByteArray() }
        val cache = DocFontCache(File(dir, "fonts"))
        PDDocument.load(file).use { doc ->
            val font = cache.extract(doc, 0, "BoxLetters")
            assertNotNull(font)
            assertTrue(font!!.covers("AB BA"))
            assertEquals(2, bars(ink(Typeface.createFromFile(font.file), "B")))
            // F952: the library drew each letter of such a font once and lost its later copies.
            assertEquals("A, B, A and B are 6 bars", 6, bars(PdfPageDrawer(doc).renderImage(0, 1f)))
        }
        cache.clear()
    }

    private fun mislabelled(name: String) =
        OwnFontPdfs.page(File(dir, name), words, font = { OwnFontPdfs.mislabelled(OwnFontPdfs.inter(context), it, letters, 0x41) }) { _, t -> ByteArray(t.length) { (letters.indexOf(t[it]) + 0x41).toByte() } }

    /** F957, the owner's report: one space typed in a CV, and "Jupyter Notebook" read "dRupyterdd%otebook". */
    @Test fun aFontWhoseLetterTableIsWrongIsShownAndSavedRight() {
        val file = mislabelled("m.pdf")
        val cache = DocFontCache(File(dir, "fonts"))
        val font = PDDocument.load(file).use { cache.extract(it, 0, "Inter-Regular") }!!
        val real = ResourcesCompat.getFont(context, R.font.inter_regular)!!
        val text = "Pets are not allowed"
        assertTrue(font.covers(text))
        assertTrue("on the screen", unlike(ink(real, text), ink(Typeface.createFromFile(font.file), text)) < 0.06f)
        cache.clear()
        val (saved, fonts, _) = line(typed(file, " as a pet is loud"), 130f)
        assertEquals("Pets are not allowed as a pet is loud", saved)
        assertEquals(setOf("Inter-Regular"), fonts)
        // The page drawn from the saved file: the words that were there are where and as they were, pixel for pixel or nearly.
        val before = PDDocument.load(file).use { PdfPageDrawer(it).renderImage(0, 3f) }
        val after = PDDocument.load(File(dir, "saved_m.pdf")).use { PdfPageDrawer(it).renderImage(0, 3f) }
        val wide = (60 * 3 + 3 * 10.5f * width(real, text)).toInt()
        fun cut(b: Bitmap) = Bitmap.createBitmap(b, 170, 118 * 3, wide - 170, 16 * 3)
        assertTrue("in the file: ${unlike(cut(before), cut(after))}", unlike(cut(before), cut(after)) < 0.05f)
    }

    /** F1001, the owner's videos: words drawn as a smear or on one spot, and the selection beside them. */
    @Test fun aFontFileWithoutWidthsIsShownAsThePdfSays() {
        val cache = DocFontCache(File(dir, "fonts"))
        val file = OwnFontPdfs.page(File(dir, "z.pdf"), words, font = { OwnFontPdfs.widthless(context, it) })
        val font = PDDocument.load(file).use { cache.extract(it, 0, "Inter-Regular") }!!
        val real = ResourcesCompat.getFont(context, R.font.inter_regular)!!
        val made = Typeface.createFromFile(font.file)
        val text = "Pets are not allowed"
        assertEquals(paint(real).measureText(text), paint(made).measureText(text), 1.5f)
        assertTrue(unlike(ink(real, text), ink(made, text)) < 0.06f)
        cache.clear()
    }

    /** A letter the page has none of must not be taken from the wrong place of such a table. */
    @Test fun aWrongTableIsNotAskedForNewLetters() {
        PDDocument.load(mislabelled("w.pdf")).use { doc ->
            val own = PdfOwnLetters.writable(doc.getPage(0).resources.let { it.getFont(it.fontNames.first()) })
            assertFalse("K", PdfTextEditor.canShow(own, "K"))
            assertTrue(PdfTextEditor.canShow(own, "Pets"))
        }
    }

    private fun width(face: Typeface, text: String) = paint(face).measureText(text) / 60f

    @Test fun aFontWithNothingToDrawStaysOut() {
        assertNull(OutlineFont.build(emptyMap(), false, false, 0.9f, -0.2f))
        assertSame(PDType1Font.HELVETICA, PdfOwnLetters.writable(PDType1Font.HELVETICA))
    }

    private fun paint(face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = 60f; fontFeatureSettings = "'kern' 0, 'calt' 0" }
    private fun ink(face: Typeface, text: String): Bitmap = Bitmap.createBitmap(800, 100, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawText(text, 10f, 70f, paint(face)) } }
    private fun dark(b: Bitmap, x: Int, y: Int) = Color.red(b.getPixel(x, y)) < 128
    private fun unlike(a: Bitmap, b: Bitmap): Float {
        var ink = 0; var off = 0
        for (y in 0 until a.height) for (x in 0 until a.width) { val p = dark(a, x, y); val q = dark(b, x, y); if (p || q) ink++; if (p != q) off++ }
        return off / ink.toFloat()
    }
    /** How many separate dark stretches the row through the letters' middle has. */
    private fun bars(b: Bitmap): Int = (0 until b.height).maxOf { y -> (1 until b.width).count { x -> dark(b, x, y) && !dark(b, x - 1, y) } }

    /**
     * F895: the spaces of a justified line are widened, not the letter that happens to have number 32 in the PDF's font. A
     * paragraph from LibreOffice came back with a gap behind every "F" and lines that ended short of the margin.
     */
    @Test fun aJustifiedParagraphInANumberedFontStaysJustified() {
        val words = "Final notes for the Fjord house and the Friday walk with Frida and the small Ferry to the Far side of the Fjord at First light, then Food for us all."
        // "F" is letter number 32, as it can be in such a font; the space is number 5.
        val rest = (words + "again").toSortedSet().filter { it != ' ' && it != 'F' }.joinToString("")
        val letters = (rest.take(4) + " " + rest.drop(4) + ('G'..'Z').filter { it !in rest }.joinToString("")).take(31) + "F"
        assertTrue((words + "again").all { it in letters })
        val file = OwnFontPdfs.justified(context, File(dir, "just.pdf"), letters, words)
        val model = PDDocument.load(file).use { DocExtractor.extract(it) }
        val block = model.pages[0].textBlocks.single()
        // The gap beside a space is not read as a second space.
        assertEquals(words, block.text)
        assertEquals(DocAlign.JUSTIFY, block.paragraphs.single().align)
        val changed = block.edited(block.paragraphs.map { p -> p.copy(runs = p.runs.map { it.copy(text = it.text.replace("us all", "us all again")) }) })
        val out = File(dir, "just_saved.pdf")
        DocSaver.saveTo(file, model.withBlock(0, changed), out, DocSaver.Options(), model)
        /** The letters of each line of [pdf]. */
        fun rows(pdf: File): List<List<com.tom_roush.pdfbox.text.TextPosition>> {
            val seen = ArrayList<com.tom_roush.pdfbox.text.TextPosition>()
            PDDocument.load(pdf).use { d ->
                object : com.tom_roush.pdfbox.text.PDFTextStripper() {
                    override fun writeString(text: String, positions: List<com.tom_roush.pdfbox.text.TextPosition>) { seen += positions }
                }.writeText(d, java.io.StringWriter())
            }
            return seen.groupBy { Math.round(it.yDirAdj) }.toSortedMap().values.toList()
        }
        fun text(row: List<com.tom_roush.pdfbox.text.TextPosition>) = row.joinToString("") { it.unicode }
        fun end(row: List<com.tom_roush.pdfbox.text.TextPosition>) = row.last().let { it.xDirAdj + it.widthDirAdj }
        val before = rows(file)
        val after = rows(out)
        assertTrue("several lines", before.size >= 4)
        assertEquals(before.dropLast(1).map(::text) + text(before.last()).replace("us all", "us all again"), after.map(::text))
        for (k in 0 until before.lastIndex) assertEquals("line $k reaches the margin", end(before[k]), end(after[k]), 0.6f)
        for (row in after) row.zipWithNext { a, b ->
            if (a.unicode != " " && b.unicode != " ") assertEquals("${a.unicode}${b.unicode}", a.xDirAdj + a.widthDirAdj, b.xDirAdj, 0.1f)
        }
    }
}
