package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.convert.ExtractTiny
import com.example.scanpro.feature.tools.edit.FitRect
import com.example.scanpro.feature.tools.edit.OcrScriptGuess
import com.example.scanpro.feature.tools.edit.OcrWordCopy
import com.example.scanpro.feature.tools.image.StraightenMath
import com.example.scanpro.feature.tools.pages.BookmarkDrag
import com.example.scanpro.imaging.PdfBookmarkTools.Bookmark
import com.example.scanpro.imaging.PdfStraightenTools.PageSkew
import com.example.scanpro.model.OcrScript
import com.example.scanpro.model.OcrWord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R7-c: the pure parts of the OCR copy, Straighten angle, Bookmarks drag, Extract images tiny filter and action label. */
class R7cToolLogicTest {
    // A fake OCR result (no ML Kit): two lines of an invoice, as page fractions.
    private val invoice = listOf(
        OcrWord("Invoice", 0.10f, 0.10f, 0.30f, 0.14f), OcrWord("number", 0.32f, 0.10f, 0.50f, 0.14f), OcrWord("4521", 0.52f, 0.101f, 0.62f, 0.141f),
        OcrWord("Total", 0.10f, 0.20f, 0.25f, 0.24f), OcrWord("£90", 0.27f, 0.20f, 0.36f, 0.24f)
    )

    @Test fun tappingAWordBoxCopiesThatWordAndLongPressCopiesItsLine() {
        assertEquals("4521", OcrWordCopy.textAt(invoice, 0.57f, 0.12f, wholeLine = false))
        assertEquals("Invoice number 4521", OcrWordCopy.textAt(invoice, 0.57f, 0.12f, wholeLine = true))
        assertEquals("Total £90", OcrWordCopy.textAt(invoice, 0.30f, 0.22f, wholeLine = true))
        assertNull(OcrWordCopy.textAt(invoice, 0.80f, 0.80f, wholeLine = false))
        assertEquals(2, OcrWordCopy.lines(invoice).size)
    }

    @Test fun touchesAndBoxesShareOneFittedRectangle() {
        // A 600 x 800 page fitted into a 300 x 300 box is 225 wide, centred: left edge at 37.5.
        val fit = FitRect(300f, 300f, 600f, 800f)
        val (x, y) = fit.toPixels(0.5f, 0.5f)
        assertEquals(150f, x, 0.01f); assertEquals(150f, y, 0.01f)
        val (fx, fy) = fit.toFractions(37.5f, 0f)
        assertEquals(0f, fx, 0.001f); assertEquals(0f, fy, 0.001f)
    }

    private fun words(vararg text: String) = text.mapIndexed { i, t -> OcrWord(t, 0f, i * 0.1f, 0.1f, i * 0.1f + 0.05f) }

    @Test fun theScriptIsDetectedFromWhatEachReaderFinds() = runBlocking {
        val hindi = words("नमस्ते", "दुनिया", "यह", "एक", "परीक्षा")
        val noise = words("m", "I", "wn", "l", "T")
        val asked = ArrayList<OcrScript>()
        val found = OcrScriptGuess.detect(OcrScript.LATIN) { script ->
            asked += script
            if (script == OcrScript.LATIN) noise else if (script == OcrScript.DEVANAGARI) hindi else throw IllegalStateException("model missing")
        }
        assertEquals(OcrScript.DEVANAGARI, found.script)
        assertEquals(listOf(OcrScript.LATIN, OcrScript.DEVANAGARI), asked)
        val english = OcrScriptGuess.detect(OcrScript.LATIN) { words("Invoice", "number", "and", "the", "total") }
        assertEquals(OcrScript.LATIN, english.script)
        // Nothing clear: the first choice stays, with what it read.
        val none = OcrScriptGuess.detect(OcrScript.KOREAN) { emptyList() }
        assertEquals(OcrScript.KOREAN, none.script)
        assertEquals(OcrScript.JAPANESE, OcrScriptGuess.dominant(words("日本語", "のテスト", "です")))
        assertFalse(OcrScriptGuess.plausibleLatin(noise))
    }

    @Test fun straightenAngleMaths() {
        assertEquals(1.5f, StraightenMath.nudge(1.0f, 0.5f), 0.001f)
        assertEquals(-0.5f, StraightenMath.nudge(0f, -0.5f), 0.001f)
        assertEquals(15f, StraightenMath.nudge(14.8f, 0.5f), 0.001f)
        assertEquals(-15f, StraightenMath.nudge(-15f, -0.5f), 0.001f)
        assertEquals(3.3f, StraightenMath.fromSlider(3.2999f), 0.001f)
        assertEquals(15f, StraightenMath.fromSlider(40f), 0.001f)
        val rows = listOf(PageSkew(0, null, hasText = true), PageSkew(1, 3f, false), PageSkew(2, 0.0f, false), PageSkew(3, null, false))
        assertEquals(mapOf(0 to false, 1 to true, 2 to false, 3 to false), StraightenMath.choicesFor(rows, true))
        assertEquals(mapOf(0 to true, 1 to true, 2 to false, 3 to false), StraightenMath.choicesFor(rows, true, includeText = true))
        assertTrue(StraightenMath.choicesFor(rows, false).values.none { it })
        val saved = StraightenMath.encodeAngles(mapOf(1 to 2.5f, 4 to -0.5f))
        assertEquals(mapOf(1 to 2.5f, 4 to -0.5f), StraightenMath.parseAngles(saved))
    }

    private val outline = listOf(
        Bookmark("A", 0, 0), Bookmark("A1", 1, 1), Bookmark("B", 2, 0), Bookmark("C", 3, 0)
    )

    @Test fun draggingABookmarkReordersAndIndents() {
        val (down, at) = BookmarkDrag.apply(outline, 0, rows = 1, indentSteps = 0)
        assertEquals(listOf("B", "A", "A1", "C"), down.map { it.title })
        assertEquals(1, at)
        val (up, _) = BookmarkDrag.apply(outline, 3, rows = -1, indentSteps = 0)
        assertEquals(listOf("A", "A1", "C", "B"), up.map { it.title })
        // C dragged right nests under B; dragged left again it comes out.
        val (nested, i) = BookmarkDrag.apply(outline, 3, rows = 0, indentSteps = 1)
        assertEquals(1, nested[i].level)
        val (out, _) = BookmarkDrag.apply(nested, i, rows = 0, indentSteps = -1)
        assertEquals(0, out[3].level)
        assertEquals(2 to 1, BookmarkDrag.steps(dx = 30f, dy = 120f, rowPx = 56f, levelPx = 24f))
        assertEquals(0 to 0, BookmarkDrag.steps(dx = 5f, dy = 10f, rowPx = 56f, levelPx = 24f))
    }

    @Test fun skipTinyPicturesFiltersLogosAndLines() {
        val sizes = listOf(1200 to 800, 40 to 40, 800 to 12, 100 to 100, 0 to 0, 640 to 480)
        assertEquals(setOf(1, 2, 4), ExtractTiny.indices(sizes))
        assertEquals(setOf(0, 3, 5), ExtractTiny.chosen(sizes, skip = true))
        assertEquals(sizes.indices.toSet(), ExtractTiny.chosen(sizes, skip = false))
    }

    @Test fun theActionButtonUsesTheTilesVerbAndTheCount() {
        assertEquals(com.example.scanpro.R.plurals.r7_act_rotate, toolActionPluralRes("rotate"))
        assertEquals(com.example.scanpro.R.plurals.r7_act_ocr, toolActionPluralRes("ocr"))
        // A tool that names the job alone (Compress PDF) has no count.
        assertNull(toolActionPluralRes("compress"))
    }
}
