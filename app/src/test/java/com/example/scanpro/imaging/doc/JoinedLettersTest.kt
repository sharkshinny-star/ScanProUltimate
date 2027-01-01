package com.example.scanpro.imaging.doc

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.feature.tools.edit.doc.DocScreenFonts
import com.example.scanpro.imaging.PdfOwnLetters
import com.example.scanpro.imaging.PdfTextEditor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.File
import java.io.StringWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F881: letters a PDF's font draws as one joined shape ("ti", "ffi") stay joined on a changed line, in the saved file and on
 * the screen, and a letter the font has only inside such a shape does not send the word to another font.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class JoinedLettersTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var dir: File
    private val words = listOf(100f to "House rules", 130f to "Office notices are allowed", 160f to "Bring your own cup")
    private val groups = listOf("ti" to 'W', "ffi" to 'M')
    // No "f" of its own: the font has it only inside "ffi".
    private val letters = (words.joinToString("") { it.second } + "sta").filter { it != 'f' }.toSortedSet().joinToString("")

    @Before fun setUp() { PDFBoxResourceLoader.init(context); dir = File(context.cacheDir, "joined").apply { deleteRecursively(); mkdirs() } }

    private fun codes(text: String): ByteArray {
        val out = ArrayList<Byte>()
        var i = 0
        while (i < text.length) {
            val g = groups.indexOfFirst { text.startsWith(it.first, i) }
            out += (if (g >= 0) letters.length + g + 1 else letters.indexOf(text[i]) + 1).toByte()
            i += if (g >= 0) groups[g].first.length else 1
        }
        return out.toByteArray()
    }
    private val file by lazy { OwnFontPdfs.page(File(dir, "j.pdf"), words, font = { OwnFontPdfs.joining(context, it, letters, groups) }) { _, t -> codes(t) } }

    /** [file] with [more] typed after "allowed" and saved. */
    private fun typed(more: String): File {
        val model = PDDocument.load(file).use { DocExtractor.extract(it) }
        val block = model.pages[0].textBlocks.first { b -> "Office" in b.text }
        val changed = block.edited(block.paragraphs.map { p -> if ("Office" in p.text) p.copy(runs = p.runs.map { it.copy(text = it.text.replace("allowed", "allowed$more")) }) else p })
        val out = File(dir, "saved.pdf")
        DocSaver.saveTo(file, model.withBlock(0, changed), out, DocSaver.Options(), model)
        return out
    }

    /** What each letter drawn on [baseline] reads as, in order, and the fonts they are in. */
    private fun drawn(file: File, baseline: Float): Pair<List<String>, Set<String>> {
        val seen = ArrayList<TextPosition>()
        PDDocument.load(file).use { d ->
            object : PDFTextStripper() { override fun writeString(text: String, positions: List<TextPosition>) { seen += positions } }.writeText(d, StringWriter())
            val on = seen.filter { kotlin.math.abs(it.yDirAdj - baseline) < 2f }
            return on.map { it.unicode } to on.map { it.font.name }.toSet()
        }
    }

    @Test fun aChangedLineKeepsItsJoinedLettersAndItsFont() {
        val (before, font) = drawn(file, 130f)
        assertTrue("$before", "ffi" in before && "ti" in before)
        val (now, fonts) = drawn(typed(" at our station"), 130f)
        assertEquals("Office notices are allowed at our station", now.joinToString(""))
        assertEquals(1, now.count { it == "ffi" })
        assertEquals("$now", 2, now.count { it == "ti" })
        assertEquals(font, fonts)
    }

    @Test fun aLetterOnlyInsideAJoinedShapeStillNeedsAnotherFontAlone() {
        val (now, fonts) = drawn(typed(" for us"), 130f)
        assertEquals("Office notices are allowed for us", now.joinToString(""))
        assertTrue("$now", "ffi" in now && "f" in now)
        assertEquals("$fonts", 2, fonts.size)
    }

    @Test fun theScreenDrawsTheJoinedShapes() {
        PDDocument.load(file).use { doc ->
            val ref = PdfTextEditor.baseName(doc.getPage(0).resources.let { r -> r.getFont(r.fontNames.first()) }.name)
            val font = DocFontCache(File(dir, "fonts")).extract(doc, 0, ref)!!
            assertEquals(setOf("ti", "ffi"), font.joined)
            assertFalse(font.covers("f"))
            val face = Typeface.Builder(font.file).build()
            val plain = PDDocument().use { d -> PdfOwnLetters.writable(OwnFontPdfs.numbered(context, d, "WM")).let { it.getStringWidth("W") / 1000f to it.getStringWidth("M") / 1000f } }
            assertEquals(plain.first, wide(face, "ti"), 0.01f)
            assertEquals(plain.second, wide(face, "ffi"), 0.01f)
            // Another letter between them, or only the first two of three, is not that shape.
            assertTrue(wide(face, "tai") > plain.first * 1.1f)
            // The joined shape is really drawn: its ink is the shape's, not that of the letters side by side.
            val shape = Typeface.Builder(PDDocument().use { d -> letterFont(d) }).build()
            assertTrue(unlike(ink(face, "ti"), ink(shape, "W")) < 0.02f)
            assertTrue(unlike(ink(face, "ti"), ink(shape, "ti")) > 0.2f)
            // One run in the PDF's own font, although it has no "f" by itself; a lone "f" is another font's.
            val chain = DocFontChain({ if (it == ref) font else null })
            val style = RunStyle(ref, PdfTextEditor.Family.ORIGINAL, bold = false, italic = false, size = 10f, colour = 0)
            assertEquals(listOf(FontLink.Pdf::class), chain.runs(style, "Office notices").map { it.second::class })
            assertEquals(3, chain.runs(style, "are f us").size)
        }
    }

    /** Inter with every letter of its own, as the comparison. */
    private fun letterFont(doc: PDDocument): File = File(dir, "inter.ttf").apply { writeBytes(OwnFontPdfs.inter(context)) }

    @Test fun theScreenMeasuresThemAsTheSaveDoes() {
        val doc = PDDocument.load(file)
        val page = DocExtractor.extract(doc).pages[0]
        DocScreenFonts(doc, DocSaver.Options(), dir).use { fonts ->
            val style = page.textBlocks.first { "Office" in it.text }.paragraphs[0].runs[0].style
            val screen = fonts.ready(page)!!
            val rich = DocSaver.richFonts(doc, DocSaver.Options())
            for (text in listOf("Office", "notices", "Office notices are allowed", "station")) {
                rich.prepare(0, style, text)
                assertEquals(text, rich.measure(0).width(text, style), screen.measure.width(text, style), 0.05f)
            }
        }
    }

    /** F893: "fi" and "ft" side by side are wider than the gap that parts two columns, and "fifty" was read as "fift", a tab and "y". */
    @Test fun twoJoinedShapesInARowAreNoGapInTheWord() {
        val letters = "the y1.asks "
        val pairs = listOf("fi" to 'W', "ft" to 'M')
        fun codes(text: String): ByteArray {
            val out = ArrayList<Byte>()
            var i = 0
            while (i < text.length) {
                val g = pairs.indexOfFirst { text.startsWith(it.first, i) }
                out += (if (g >= 0) letters.length + g + 1 else letters.indexOf(text[i]) + 1).toByte()
                i += if (g >= 0) 2 else 1
            }
            return out.toByteArray()
        }
        val made = OwnFontPdfs.page(File(dir, "f.pdf"), listOf(100f to "the fifty tasks", 200f to "1. fifty"), font = { OwnFontPdfs.joining(context, it, letters, pairs) }) { _, t -> codes(t) }
        PDDocument.load(made).use { doc ->
            val lines = PdfTextEditor.lines(doc, 0)
            assertEquals(listOf("the fifty tasks", "1. fifty"), lines.map { it.text })
            assertEquals("one piece", 1, lines[0].runs.size)
            // A list's number is a piece of its own also when its words start with a joined shape.
            assertEquals(listOf("1.", "fifty"), lines[1].runs.map { it.text })
            val paragraphs = DocExtractor.extract(doc).pages[0].textBlocks.flatMap { it.paragraphs }.map { it.text }
            assertTrue("$paragraphs", "the fifty tasks" in paragraphs)
            assertTrue("$paragraphs", paragraphs.none { '\t' in it })
        }
    }

    @Test fun ornamentsAreNotPutInTheText() {
        val made = OwnFontPdfs.page(File(dir, "o.pdf"), listOf(100f to "a cost"), font = { OwnFontPdfs.joining(context, it, "acost ", listOf("st" to 'W', "tt" to 'M')) }) { _, t -> ByteArray(t.length) { ("acost ".indexOf(t[it]) + 1).toByte() } }
        PDDocument.load(made).use { doc ->
            val r = doc.getPage(0).resources
            assertEquals(setOf("tt"), PdfOwnLetters.joined(r.getFont(r.fontNames.first())).keys)
        }
    }

    private fun paint(face: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = face; textSize = 60f }
    // Not measureText, which rounds up to whole pixels.
    private fun wide(face: Typeface, text: String) = paint(face).getRunAdvance(text, 0, text.length, 0, text.length, false, text.length) / 60f
    private fun ink(face: Typeface, text: String): Bitmap = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawText(text, 10f, 75f, paint(face)) } }
    private fun unlike(a: Bitmap, b: Bitmap): Float {
        var differ = 0; var dark = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val p = Color.red(a.getPixel(x, y)) < 128; val q = Color.red(b.getPixel(x, y)) < 128
            if (p || q) dark++
            if (p != q) differ++
        }
        return differ.toFloat() / dark.coerceAtLeast(1)
    }
}
