package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.scanner.ui.edgeGuidanceRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** W2-B: which way to move the phone when the page's outline runs off the frame (spoken for screen reader users only). */
class EdgeDirectionTest {
    private fun quad(l: Float, t: Float, r: Float, b: Float) = CropQuad(
        NormalizedPoint(l, t), NormalizedPoint(r, t), NormalizedPoint(r, b), NormalizedPoint(l, b)
    )

    private fun direction(q: CropQuad?, w: Int = 1000, h: Int = 2000) = edgeDirection(q, w, h)

    @Test fun aPageWhollyInViewHasNoComplaint() = assertNull(direction(quad(0.1f, 0.1f, 0.9f, 0.9f)))

    @Test fun noOutlineOrNoFrameHasNoComplaint() {
        assertNull(direction(null))
        assertNull(direction(quad(0f, 0f, 0.5f, 0.5f), w = 0, h = 100))
    }

    @Test fun theTopEdgeCutOffMeansMoveUp() = assertEquals(EdgeDirection.TOP, direction(quad(0.1f, 0f, 0.9f, 0.8f)))

    @Test fun theBottomEdgeCutOffMeansMoveDown() = assertEquals(EdgeDirection.BOTTOM, direction(quad(0.1f, 0.2f, 0.9f, 1f)))

    @Test fun theLeftEdgeCutOffMeansMoveLeft() = assertEquals(EdgeDirection.LEFT, direction(quad(0f, 0.1f, 0.8f, 0.9f)))

    @Test fun theRightEdgeCutOffMeansMoveRight() = assertEquals(EdgeDirection.RIGHT, direction(quad(0.2f, 0.1f, 1f, 0.9f)))

    @Test fun twoOrMoreSidesCutOffMeansMoveBack() {
        assertEquals(EdgeDirection.BACK, direction(quad(0f, 0f, 0.8f, 0.8f)))
        assertEquals(EdgeDirection.BACK, direction(quad(0.1f, 0f, 0.9f, 1f)))
        assertEquals(EdgeDirection.BACK, direction(quad(0f, 0.2f, 1f, 0.8f)))
        assertEquals(EdgeDirection.BACK, direction(quad(0f, 0f, 1f, 1f)))
    }

    @Test fun aSingleCornerTouchingTheBorderIsNotACutEdge() {
        // A page turned a little: one corner reaches the top, the others do not.
        val turned = CropQuad(NormalizedPoint(0.3f, 0f), NormalizedPoint(0.9f, 0.1f), NormalizedPoint(0.8f, 0.9f), NormalizedPoint(0.1f, 0.8f))
        assertNull(direction(turned))
    }

    @Test fun theMarginIsAShareOfTheShorterSideSoJustInsideTheBorderStillCounts() {
        // 1000 x 2000: 2 % of 1000 = 20 px = 0.01 of the height, 0.02 of the width.
        assertEquals(EdgeDirection.TOP, direction(quad(0.1f, 0.005f, 0.9f, 0.8f)))
        assertNull(direction(quad(0.1f, 0.015f, 0.9f, 0.8f)))
        assertEquals(EdgeDirection.LEFT, direction(quad(0.015f, 0.1f, 0.8f, 0.9f)))
        assertNull(direction(quad(0.03f, 0.1f, 0.8f, 0.9f)))
    }

    @Test fun aTiltedPageCutAtTheTopIsStillAboutTheTop() {
        val tilted = CropQuad(NormalizedPoint(0.1f, 0f), NormalizedPoint(0.9f, 0.005f), NormalizedPoint(0.85f, 0.8f), NormalizedPoint(0.15f, 0.75f))
        assertEquals(EdgeDirection.TOP, direction(tilted))
    }

    @Test fun theHintIsOnlyForScreenReaderUsersAndGivesWayToTheDarkHint() {
        EdgeDirection.entries.forEach { d ->
            assertEquals(d.labelRes, edgeGuidanceRes(talkBackOn = true, dark = false, direction = d.ordinal))
            assertNull("no hint for sighted users", edgeGuidanceRes(talkBackOn = false, dark = false, direction = d.ordinal))
            assertNull("more light comes first", edgeGuidanceRes(talkBackOn = true, dark = true, direction = d.ordinal))
        }
        assertNull(edgeGuidanceRes(talkBackOn = true, dark = false, direction = -1))
        assertNull(edgeGuidanceRes(talkBackOn = true, dark = false, direction = EdgeDirection.entries.size))
    }
}
