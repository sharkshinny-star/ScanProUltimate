package com.example.scanpro.feature.document

import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupKeptWithinTest {
    private fun box(x: Float, w: Float) = PageAnnotation(type = AnnotationType.REDACT, x = x, y = 0.4f, width = w, height = 0.1f)

    @Test
    fun aMarkOnThePageStaysOnThePage() {
        val was = box(0.7f, 0.2f)
        assertEquals(0.8f, was.copy(x = 0.95f).keptWithin(was).x, 1e-4f)
        assertEquals(1f, was.copy(width = 3f).keptWithin(was).width, 1e-4f)
    }

    @Test
    fun aMarkCutByACropIsNeitherCutNorShiftedWhenItIsNudged() {
        val was = box(-0.4f, 1.6f)
        val now = was.copy(y = 0.41f).keptWithin(was)
        assertEquals(-0.4f, now.x, 1e-4f)
        assertEquals(1.6f, now.width, 1e-4f)
        assertEquals(0.41f, now.y, 1e-4f)
    }

    @Test
    fun aMarkCroppedAwayIsNotShown() {
        assertTrue(box(-0.4f, 0.5f).onPage)
        assertFalse(box(1.2f, 0.5f).onPage)
    }
}
