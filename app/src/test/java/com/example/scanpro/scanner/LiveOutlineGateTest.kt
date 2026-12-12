package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F510: the live camera draws an outline only over something that looks like a page, as Google's scanner does. */
class LiveOutlineGateTest {
    private val page = CropQuad(NormalizedPoint(0.2f, 0.15f), NormalizedPoint(0.8f, 0.15f), NormalizedPoint(0.8f, 0.85f), NormalizedPoint(0.2f, 0.85f))

    private fun found(
        confidence: Float = 0.7f, brightness: Double = 140.0, ml: Float = -1f, framed: Int = 0, objectLike: Boolean = false,
        quad: CropQuad? = page
    ) = DocumentDetection(
        quad = quad, confidence = confidence, blurScore = 500.0, brightness = brightness, frameWidth = 640, frameHeight = 480,
        guidance = Guidance.READY, framedSides = framed, mlPageScore = ml, looksLikeObject = objectLike
    )

    @Test
    fun aConfidentPageInALitFrameIsDrawn() {
        assertTrue(found().showsLiveOutline())
        assertTrue(found(ml = 0.9f).showsLiveOutline())
    }

    @Test
    fun theOutlineIsDrawnFromTheLiveBarWhichIsBelowTheReadyBar() {
        // F607: 0.44 draws the outline a little before the hint stops asking to move closer (0.48).
        assertTrue(found(confidence = 0.45f).showsLiveOutline())
        assertFalse(found(confidence = 0.43f).showsLiveOutline())
    }

    @Test
    fun aWeakGuessIsNotDrawn() {
        // A rectangle pieced together from a bed's pattern or a window frame: found, but with little confidence.
        assertFalse(found(confidence = 0.40f).showsLiveOutline())
    }

    @Test
    fun clutterIsNotDrawnAlthoughTheDetectorReturnedAnOutline() {
        assertFalse("low ML page score", found(ml = 0.30f).showsLiveOutline())
        assertFalse("dark-rimmed object, no ML", found(framed = DocumentDetection.FRAMED_OBJECT_SIDES).showsLiveOutline())
        assertFalse("does not look like a page", found(objectLike = true).showsLiveOutline())
    }

    @Test
    fun aDarkFrameDrawsNothing() {
        assertFalse(found(brightness = PageQuality.DARK_LIMIT - 1.0).showsLiveOutline())
    }

    @Test
    fun noOutlineOrTheWholeFrameDrawsNothing() {
        assertFalse(found(quad = null).showsLiveOutline())
        val whole = CropQuad(NormalizedPoint(0f, 0f), NormalizedPoint(1f, 0f), NormalizedPoint(1f, 1f), NormalizedPoint(0f, 1f))
        assertFalse(found(quad = whole).showsLiveOutline())
    }
}
