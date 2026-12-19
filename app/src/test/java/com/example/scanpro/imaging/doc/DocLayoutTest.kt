package com.example.scanpro.imaging.doc

import com.example.scanpro.imaging.PdfTextEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Document mode R2: the one layout for screen and PDF (line breaking, mixed runs, justify, hanging lists, block reflow). */
class DocLayoutTest {
    private val plain = RunStyle("F1", PdfTextEditor.Family.SANS, 10f, bold = false, italic = false, colour = 0)
    private val bold = plain.copy(fontRef = "F2", bold = true)
    /** Half a size per letter, bold letters a little wider. */
    private val measure = DocLayout.TextShaper { text, style -> text.length * style.size * (if (style.bold) 0.6f else 0.5f) }

    private fun para(vararg runs: DocRun, align: DocAlign = DocAlign.LEFT) = DocParagraph(runs.toList(), DocRect(0f, 0f, 0f, 0f), align = align)

    @Test
    fun oneStyleBreaksLikeTheEditorsLayout() {
        val text = "the quick brown fox jumps over the lazy dog and keeps running far away"
        val laid = DocLayout.paragraph(para(DocRun(text, plain)), 0f, 100f, 20f, measure)
        val expected = PdfTextEditor.layout(text, 100f) { it.length * 5f }
        assertEquals(expected, laid.lines.map { it.text })
        laid.lines.forEach { assertTrue(it.right <= 100.01f) }
    }

    @Test
    fun mixedRunsMeasureInTheirOwnStyleAndSitEndToEnd() {
        val laid = DocLayout.paragraph(para(DocRun("plain ", plain), DocRun("BOLD", bold), DocRun(" end", plain)), 10f, 1000f, 30f, measure)
        val pieces = laid.lines.single().pieces
        assertEquals(listOf("plain ", "BOLD", " end"), pieces.map { it.text })
        assertEquals(10f, pieces[0].x, 0.001f)
        assertEquals(10f + 30f, pieces[1].x, 0.001f)
        assertEquals(10f + 30f + 24f, pieces[2].x, 0.001f)
        assertTrue(pieces[1].style.bold)
    }

    @Test
    fun justifiedLinesReachTheRightEdgeButNotTheLast() {
        val text = "aa bb cc dd ee ff gg hh ii jj kk ll mm nn oo pp"
        val laid = DocLayout.paragraph(para(DocRun(text, plain), align = DocAlign.JUSTIFY), 0f, 62f, 0f, measure)
        assertTrue(laid.lines.size >= 3)
        laid.lines.dropLast(1).forEach { assertEquals(62f, it.right, 0.01f); assertTrue(it.wordSpacing > 0f) }
        assertEquals(0f, laid.lines.last().wordSpacing, 0f)
        // The words of a stretched line are placed with the extra room at each space.
        val line = laid.lines.first()
        assertEquals(line.left, line.pieces.first().x, 0.001f)
    }

    @Test
    fun aListHangsItsMarker() {
        val p = para(DocRun("one two three four five six seven eight nine ten", plain)).copy(
            list = PdfTextEditor.ListStyle.BULLET, listMarker = "•", indentLeft = 20f, firstIndent = -12f
        )
        val laid = DocLayout.paragraph(p, 50f, 150f, 0f, measure)
        assertEquals(58f, laid.marker!!.x, 0.001f)
        laid.lines.forEach { assertEquals(70f, it.left, 0.001f) }
        assertTrue(laid.lines.size >= 2)
    }

    @Test
    fun aBlockKeepsItsSpacingAndMovesWhatFollowsAGrowingParagraph() {
        val step = 12f
        fun orig(text: String, baseline: Float, lines: Int, gap: Float) = para(DocRun(text, plain)).copy(
            baseline = baseline, lastBaseline = baseline + (lines - 1) * step, gapBefore = gap, lineSpacing = 1.2f
        )
        val a = orig("short first", 100f, 1, Float.NaN)
        val b = orig("second one", 130f, 1, 30f)
        val block = TextBlock(1, DocRect(0f, 90f, 200f, 135f), 0, 0, listOf(a, b), band = DocRect(0f, 90f, 200f, 135f), baseline = 100f, lastBaseline = 130f)
        val same = DocLayout.block(block, measure)
        assertEquals(listOf(100f, 130f), same.paragraphs.map { it.firstBaseline })
        assertEquals(0f, same.delta, 0.001f)
        // A paragraph inserted between them: the second moves down by its height and its space before.
        val added = para(DocRun("inserted", plain)).copy(spaceBefore = 6f)
        val grown = DocLayout.block(block.copy(paragraphs = listOf(a, added, b)), measure)
        assertEquals(100f + 6f + step, grown.paragraphs[1].firstBaseline, 0.001f)
        assertEquals(130f + 6f + step, grown.paragraphs[2].firstBaseline, 0.001f)
        assertEquals(6f + step, grown.delta, 0.001f)
        // The first deleted: the second closes up to the block's first baseline.
        val closed = DocLayout.block(block.copy(paragraphs = listOf(b.copy(gapBefore = Float.NaN))), measure)
        assertEquals(100f, closed.paragraphs.single().firstBaseline, 0.001f)
        assertEquals(-30f, closed.delta, 0.001f)
        // Kept paragraphs keep their own extent even if they would break differently now.
        val kept = DocLayout.block(block.copy(paragraphs = listOf(a, added, b)), measure) { it === b || it === a }
        assertTrue(kept.paragraphs[2].kept)
        assertEquals(6f + step, kept.paragraphs[2].shift, 0.001f)
    }
}
