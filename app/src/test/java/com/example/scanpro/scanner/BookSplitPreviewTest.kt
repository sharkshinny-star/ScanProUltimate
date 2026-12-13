package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Test

/** Follow-up of S6: the camera's live split line predicts the next cut from the cuts made so far. */
class BookSplitPreviewTest {
    private val eps = 1e-5f

    @Test
    fun firstCutIsTakenAsItIs() {
        assertEquals(0.46f, BookGutter.previewFraction(null, 0.46f), eps)
    }

    @Test
    fun laterCutsMoveTheLineHalfWay() {
        assertEquals(0.48f, BookGutter.previewFraction(0.50f, 0.46f), eps)
        assertEquals(0.47f, BookGutter.previewFraction(0.48f, 0.46f), eps)
    }

    @Test
    fun keptWithinTheSearchWindow() {
        assertEquals(BookGutter.PREVIEW_MAX, BookGutter.previewFraction(null, 0.9f), eps)
        assertEquals(BookGutter.PREVIEW_MIN, BookGutter.previewFraction(null, 0.1f), eps)
        assertEquals(0.5f, BookGutter.previewFraction(0.9f, 0.4f), eps)
    }

    @Test
    fun brokenValuesCountAsTheMiddle() {
        assertEquals(0.5f, BookGutter.previewFraction(null, Float.NaN), eps)
        assertEquals(0.45f, BookGutter.previewFraction(Float.NaN, 0.45f), eps)
        assertEquals(0.475f, BookGutter.previewFraction(0.45f, Float.POSITIVE_INFINITY), eps)
    }

    @Test
    fun aCutAtTheMiddleDrawsTheLineBackTowardsIt() {
        var line: Float? = null
        repeat(10) { line = BookGutter.previewFraction(line, 0.44f) }
        repeat(10) { line = BookGutter.previewFraction(line, 0.5f) }
        assertEquals(0.5f, line!!, 1e-3f)
    }
}
