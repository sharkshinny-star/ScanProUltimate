package com.example.scanpro.imaging

import com.example.scanpro.imaging.PdfAnnotateTools.Kind
import com.example.scanpro.imaging.PdfAnnotateTools.PageAnnotation
import com.example.scanpro.imaging.PdfAnnotateTools.WordBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Marks over words: joined over the same words, replaced by another colour, stretched word by word, none on empty space. */
class TextMarksTest {
    private val yellow = 0xFFFFD600.toInt()
    private val green = 0xFF43A047.toInt()

    /** Three lines of five words, w0 to w14, each line 0.02 tall. */
    private val words = (0 until 15).map { i ->
        val x = 0.1f + (i % 5) * 0.15f
        val y = 0.2f + (i / 5) * 0.04f
        WordBox("w$i", x, y, x + 0.12f, y + 0.02f)
    }

    private fun mark(range: IntRange, colour: Int = yellow, source: Int = -1, kind: Kind = Kind.HIGHLIGHT, text: String? = null): PageAnnotation {
        val (rects, said) = PdfAnnotateTools.markWords(words.subList(range.first, range.last + 1))
        return PageAnnotation(0, kind, colour, 0f, rects, text ?: said, source = source)
    }

    @Test fun theSameColourOverTheSameWordsIsOneMark() {
        val (list, at) = TextMarks.join(listOf(mark(1..3)), mark(2..6), words)
        assertEquals(1, list.size)
        assertEquals((1..6).toSet(), TextMarks.covered(list[at], words))
        assertEquals("w1 w2 w3 w4 w5 w6", list[at].text)
        // The very same words again change nothing you can see.
        val (again, same) = TextMarks.join(list, mark(1..6), words)
        assertEquals(1, again.size)
        assertEquals(list[at].points, again[same].points)
    }

    @Test fun anotherColourTakesTheSharedWordsOver() {
        val (list, at) = TextMarks.join(listOf(mark(0..8)), mark(3..5, green), words)
        assertEquals(3, list.size)
        assertEquals(green, list[at].colour)
        assertEquals((3..5).toSet(), TextMarks.covered(list[at], words))
        assertEquals(setOf("w0 w1 w2", "w6 w7 w8"), list.filter { it.colour == yellow }.map { it.text }.toSet())
        val (whole, _) = TextMarks.join(listOf(mark(3..4)), mark(2..5, green), words)
        assertEquals(listOf(green), whole.map { it.colour })
    }

    @Test fun otherKindsPagesAndWordsAreLeftAlone() {
        val line = mark(1..3, kind = Kind.UNDERLINE)
        val other = mark(1..3).copy(page = 1)
        val far = mark(10..12)
        val (list, at) = TextMarks.join(listOf(line, other, far), mark(1..3), words)
        assertEquals(listOf(line, other, far, mark(1..3)), list)
        assertEquals(3, at)
    }

    @Test fun aMarkTheFileHadIsReplacedNotDoubledAndKeepsItsComment() {
        val (list, at) = TextMarks.join(listOf(mark(1..3, source = 4, text = "Check this")), mark(3..5), words)
        assertEquals(1, list.size)
        assertEquals(4, list[at].source)
        assertEquals("Check this", list[at].text)
        // With two of them, one is replaced and the other marked as removed, so saving takes it out.
        val (two, place) = TextMarks.join(listOf(mark(1..2, source = 4), mark(4..5, source = 5)), mark(2..4), words)
        assertEquals(4, two[place].source)
        assertEquals("w1 w2 w3 w4 w5", two[place].text)
        assertEquals(listOf(5), two.filter { it.removed }.map { it.source })
    }

    @Test fun marksOnAScanJoinWhenTheyTouchOnOneLine() {
        fun free(l: Float, t: Float, r: Float) = PageAnnotation(0, Kind.HIGHLIGHT, yellow, 0f, listOf(l, t, r, t + 0.02f))
        val (list, at) = TextMarks.join(listOf(free(0.1f, 0.5f, 0.4f), free(0.1f, 0.6f, 0.4f)), free(0.3f, 0.502f, 0.7f), emptyList())
        assertEquals(2, list.size)
        assertEquals(0.1f, list[at].points[0], 1e-4f)
        assertEquals(0.7f, list[at].points[2], 1e-4f)
    }

    @Test fun aDragFromTheMarginMarksTheLineAndOneOverEmptySpaceNothing() {
        assertEquals("w5 w6 w7 w8 w9", TextMarks.along(words, 0.01f, 0.25f, 0.99f, 0.25f)!!.second)
        assertNull(TextMarks.along(words, 0.1f, 0.7f, 0.8f, 0.7f))
        assertTrue(TextMarks.isTextPage(words))
        assertFalse(TextMarks.isTextPage(words.take(3)))
    }

    @Test fun theEndsOfAMarkFollowTheFingerWordByWord() {
        val start = mark(2..4)
        val longer = TextMarks.drag(start, 1, words[8].left + 0.05f, words[8].top + 0.01f, words)
        assertEquals((2..8).toSet(), TextMarks.covered(longer, words))
        val shorter = TextMarks.drag(longer, 0, words[6].left, words[6].bottom, words)
        assertEquals("w6 w7 w8", shorter.text)
        // Past the other end it turns round rather than vanishing.
        assertEquals("w1 w2 w3 w4", TextMarks.drag(mark(4..8), 1, words[1].left + 0.05f, words[1].top + 0.01f, words).text)
        assertFalse(TextMarks.canMove(start, words))
        assertEquals(4, TextMarks.handles(start, words).size)
    }

    @Test fun twoFingersMakeAMarkLargerButKeepItOnThePage() {
        val box = PageAnnotation(0, Kind.RECTANGLE, green, 2f, listOf(0.4f, 0.4f, 0.6f, 0.5f))
        assertEquals(listOf(0.3f, 0.35f, 0.7f, 0.55f), TextMarks.scale(box, 2f, 0f, 0f).points.map { Math.round(it * 100) / 100f })
        val huge = PdfAnnotateTools.bounds(TextMarks.scale(box, 50f, 0.9f, 0.9f))
        assertTrue(huge.all { it in -1e-4f..1.0001f })
        val tiny = PdfAnnotateTools.bounds(TextMarks.scale(box, 0.0001f, 0f, 0f))
        assertTrue(tiny[3] - tiny[1] >= PdfAnnotateTools.MIN_BOX_SHARE - 1e-4f)
    }
}
