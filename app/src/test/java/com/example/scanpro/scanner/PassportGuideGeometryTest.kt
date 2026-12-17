package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.IdCardKind
import com.example.scanpro.scanner.ui.PASSPORT_GUIDE_MAX_HEIGHT
import com.example.scanpro.scanner.ui.idCardCrop
import com.example.scanpro.scanner.ui.idCardFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The passport guide is the open booklet held upright (about 125 x 176 mm): the facing page above, the kept data page
 * (125 x 88 mm) below. [idCardFrame] returns the kept window; the booklet is the window plus one window-height above it.
 */
class PassportGuideGeometryTest {
    private val p = IdCardKind.PASSPORT

    @Test fun cardsAreUnchangedAndOnlyThePassportHasAFacingPage() {
        assertEquals(0f, IdCardKind.ONE_SIDE.aboveShare, 0f)
        assertEquals(0f, IdCardKind.BOTH_SIDES.aboveShare, 0f)
        assertEquals(1f, p.aboveShare, 0f)
        assertEquals(idCardFrame(1080f, 2000f, 1f), idCardFrame(1080f, 2000f, 1f, 0.63f, 0f))
    }

    @Test fun theKeptWindowKeepsTheDataPageShape() {
        val frame = idCardFrame(1080f, 2000f, 1f, p.heightRatio, p.aboveShare)
        assertEquals(88f / 125f, frame.height() / frame.width(), 1e-4f)
    }

    @Test fun theWholeBookletFitsEveryViewfinderSizeAndTheWindowIsItsLowerHalf() {
        val sizes = listOf(
            1080f to 2000f, 1080f to 1600f, 720f to 1280f, 2286f to 1080f /* landscape */, 1600f to 700f, 900f to 520f, 600f to 400f
        )
        for ((w, h) in sizes) {
            val density = w / 411f
            val frame = idCardFrame(w, h, density, p.heightRatio, p.aboveShare)
            val facingTop = frame.top - frame.height()
            assertTrue("$w x $h: the facing page starts inside the area ($facingTop)", facingTop >= -0.5f)
            assertTrue("$w x $h: the window ends inside the area (${frame.bottom})", frame.bottom <= h + 0.5f)
            assertTrue("$w x $h: the window is inside the width", frame.left >= 0f && frame.right <= w)
            assertTrue("$w x $h: the booklet is at most 92% of the height", frame.height() * 2f <= h * PASSPORT_GUIDE_MAX_HEIGHT + 0.5f)
            assertTrue("$w x $h: the booklet is centred across", kotlin.math.abs(frame.left - (w - frame.right)) < 0.5f)
        }
    }

    @Test fun inPortraitTheBookletIsWidthLedAndTheWindowSitsBelowTheFold() {
        val frame = idCardFrame(1080f, 2000f, 1f, p.heightRatio, p.aboveShare)
        assertEquals(1080f * 0.88f, frame.width(), 0.5f)
        val booklet = frame.height() * 2f
        // Centred in the area (the passport guide takes no lift), so the window starts at the middle.
        assertEquals((2000f - booklet) / 2f + frame.height(), frame.top, 0.5f)
    }

    @Test fun theCropIsTheLowerHalfNotTheWholeBooklet() {
        val crop = idCardCrop(1080f, 2000f, 3000, 4000, density = 1f, heightRatio = p.heightRatio, aboveShare = p.aboveShare)
        assertNotNull(crop); crop!!
        val frame = idCardFrame(1080f, 2000f, 1f, p.heightRatio, p.aboveShare)
        // The 3:4 photo is shown 1080 x 1440, 280 px down.
        assertEquals((frame.top - 280f) / 1440f, crop.topLeft.y, 1e-4f)
        assertEquals((frame.bottom - 280f) / 1440f, crop.bottomLeft.y, 1e-4f)
        val keptHeight = (crop.bottomLeft.y - crop.topLeft.y) * 1440f
        val keptWidth = (crop.topRight.x - crop.topLeft.x) * 1080f
        assertEquals("what is kept is the 125 x 88 data page", 88f / 125f, keptHeight / keptWidth, 1e-3f)
    }

    @Test fun halfwayThroughTheMorphTheWindowIsBetweenTheTwoLayouts() {
        val card = idCardFrame(1080f, 2000f, 1f, 0.63f, 0f)
        val passport = idCardFrame(1080f, 2000f, 1f, p.heightRatio, 1f)
        val mid = idCardFrame(1080f, 2000f, 1f, (0.63f + p.heightRatio) / 2f, 0.5f)
        assertTrue(mid.top in minOf(card.top, passport.top)..maxOf(card.top, passport.top))
        assertTrue(mid.height() in minOf(card.height(), passport.height())..maxOf(card.height(), passport.height()))
    }
}
