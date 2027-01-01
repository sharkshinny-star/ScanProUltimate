package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** F1043: the outline glides between two analysed frames and fades in and out. */
class OutlineGlideTest {
    private fun page(left: Float, width: Float = 0.5f) = CropQuad(
        NormalizedPoint(left, 0.1f), NormalizedPoint(left + width, 0.1f), NormalizedPoint(left + width, 0.9f), NormalizedPoint(left, 0.9f)
    )

    private fun OutlineGlide.settle(target: CropQuad?): Int {
        var frames = 1
        while (step(target, 16f)) { frames++; check(frames < 100) { "never settles" } }
        return frames
    }

    @Test
    fun `a first outline fades in where it was found`() {
        val glide = OutlineGlide()
        assertTrue(glide.step(page(0.2f), 16f))
        assertEquals(page(0.2f), glide.outline)
        assertTrue(glide.alpha in 0.05f..0.3f)
        glide.settle(page(0.2f))
        assertEquals(1f, glide.alpha)
    }

    @Test
    fun `it glides to where the page is now, and stops there`() {
        val glide = OutlineGlide().apply { settle(page(0.2f)) }
        val lefts = ArrayList<Float>()
        while (glide.step(page(0.25f), 16f)) lefts += glide.outline!!.topLeft.x
        assertTrue("in steps: $lefts", lefts.size in 5..20 && lefts.zipWithNext().all { (a, b) -> b > a })
        assertTrue("most of the way in 50 ms: $lefts", lefts[2] > 0.235f)
        assertEquals(page(0.25f), glide.outline)
        assertFalse("no more frames asked for", glide.step(page(0.25f), 16f))
    }

    @Test
    fun `another page is not glided to across the screen`() {
        val glide = OutlineGlide().apply { settle(page(0.1f)) }
        glide.step(page(0.5f, width = 0.3f), 16f)
        assertEquals(page(0.5f, width = 0.3f), glide.outline)
    }

    @Test
    fun `a page that is gone fades out in place`() {
        val glide = OutlineGlide().apply { settle(page(0.2f)) }
        assertTrue(glide.step(null, 16f))
        assertNotNull(glide.outline)
        glide.settle(null)
        assertNull(glide.outline)
    }

    @Test
    fun `with animations off it is simply there`() {
        val glide = OutlineGlide()
        glide.jumpTo(page(0.2f))
        assertEquals(1f, glide.alpha)
        glide.jumpTo(null)
        assertNull(glide.outline)
    }
}
