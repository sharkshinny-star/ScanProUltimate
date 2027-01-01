package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutlineTrackerTest {
    private fun box(left: Float, top: Float, right: Float, bottom: Float) = CropQuad(
        NormalizedPoint(left, top), NormalizedPoint(right, top), NormalizedPoint(right, bottom), NormalizedPoint(left, bottom)
    )

    private val page = box(0.2f, 0.1f, 0.8f, 0.9f)
    private val desk = box(0.02f, 0.02f, 0.98f, 0.6f)

    /** Shows [quad] as a first outline: F510 draws it once [OutlineTracker.APPEAR_FRAMES] frames agree. */
    private fun OutlineTracker.lockOn(quad: CropQuad): CropQuad? {
        var shown: CropQuad? = null
        repeat(OutlineTracker.APPEAR_FRAMES) { shown = update(quad, 0) }
        return shown
    }

    @Test
    fun `the first outline is shown once a few frames agree`() {
        val tracker = OutlineTracker()
        repeat(OutlineTracker.APPEAR_FRAMES - 1) { assertNull(tracker.update(page, 33L * it)) }
        assertEquals(page, tracker.update(page, 200))
    }

    @Test
    fun `a rectangle found for a single frame in a room is never drawn`() {
        // F510: the detector finds a different stray rectangle each frame over a bed or a wall; none is drawn.
        val tracker = OutlineTracker()
        val other = box(0.5f, 0.5f, 0.98f, 0.98f)
        var now = 0L
        repeat(4) {
            now += 33; assertNull(tracker.update(desk, now))
            now += 33; assertNull(tracker.update(other, now))
            now += 33; assertNull(tracker.update(null, now))
        }
    }

    @Test
    fun `a frame or two without a page keeps the outline, a long gap drops it`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        assertEquals(page, tracker.update(null, 66))
        assertEquals(page, tracker.update(null, 133))
        assertEquals(page, tracker.update(null, OutlineTracker.HOLD_MS))
        assertNull(tracker.update(null, OutlineTracker.HOLD_MS + 1))
    }

    @Test
    fun `one stray outline far away is ignored`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        assertEquals(page, tracker.update(desk, 33))
        // The page is back the next frame: nothing moved.
        assertEquals(page, tracker.update(page, 66))
    }

    @Test
    fun `a far outline the detector repeats replaces the one shown in one step`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        var shown: CropQuad? = null
        repeat(OutlineTracker.JUMP_FRAMES) { frame -> shown = tracker.update(desk, 33L * (frame + 1)) }
        assertEquals(desk, shown)
    }

    @Test
    fun `stray frames that do not agree with each other never replace the outline`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        val other = box(0.5f, 0.5f, 0.98f, 0.98f)
        var now = 0L
        repeat(3) {
            now += 33; assertEquals(page, tracker.update(desk, now))
            now += 33; assertEquals(page, tracker.update(other, now))
            // The page itself is seen in between, so the outline is not stale.
            now += 33; assertEquals(page, tracker.update(page, now))
        }
    }

    @Test
    fun `one side jumping is a jump although the mean corner movement is small`() {
        // A card's face without its header band, then the whole card: only the top two corners move.
        val face = box(0.1f, 0.4f, 0.9f, 0.8f)
        val card = box(0.1f, 0.3f, 0.9f, 0.8f)
        assertTrue(OutlineTracker.cornerDistance(face, card) < OutlineTracker.JUMP)
        val tracker = OutlineTracker()
        tracker.lockOn(face)
        assertEquals(face, tracker.update(card, 33))
        assertEquals(face, tracker.update(face, 66))
    }

    @Test
    fun `a far outline is taken once the one shown has had no support for the hold time`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        // The page has gone unsupported for the hold time: it is dropped, and the desk is a first outline again, drawn
        // once it is found APPEAR_FRAMES times in a row (before, one frame was enough).
        var now = OutlineTracker.HOLD_MS + 1
        repeat(OutlineTracker.APPEAR_FRAMES - 1) { assertNull(tracker.update(desk, now)); now += 33 }
        assertEquals(desk, tracker.update(desk, now))
    }

    @Test
    fun `after a gap in the frames a single stray outline does not replace the page`() {
        // Phone test, 2026-12-17: the analysis stalls for about a second while a photo is taken; the first frame after it
        // found a rectangle over nearly the whole preview, which was drawn at once.
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        val nearlyWhole = box(0.03f, 0.04f, 0.97f, 0.95f)
        val after = 1_000L
        assertNull("the stray outline is not drawn, nor the stale page", tracker.update(nearlyWhole, after))
        // The page is found again: drawn once it is found APPEAR_FRAMES times, as when the camera opens.
        var shown: CropQuad? = null
        repeat(OutlineTracker.APPEAR_FRAMES) { shown = tracker.update(page, after + 33L * (it + 1)) }
        assertEquals(page, shown)
    }

    @Test
    fun `stray outlines with no page in between do not keep a stale outline or replace it`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        val other = box(0.5f, 0.5f, 0.98f, 0.98f)
        var now = 0L
        while (now <= OutlineTracker.HOLD_MS) { now += 33; tracker.update(if ((now / 33) % 2 == 0L) desk else other, now) }
        now += 33
        assertNull(tracker.update(desk, now))
    }

    @Test
    fun `trembling barely moves the outline and a real move is followed quickly`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        val trembling = box(0.202f, 0.102f, 0.802f, 0.902f)
        val afterTremble = tracker.update(trembling, 33)
        assertNotNull(afterTremble)
        assertTrue("moved ${OutlineTracker.cornerDistance(page, afterTremble!!)}", OutlineTracker.cornerDistance(page, afterTremble) < 0.0006f)

        val moved = box(0.24f, 0.13f, 0.84f, 0.93f)
        val fresh = OutlineTracker()
        fresh.lockOn(page)
        val afterMove = fresh.update(moved, 33)!!
        val whole = OutlineTracker.cornerDistance(page, moved)
        assertTrue(OutlineTracker.cornerDistance(page, afterMove) > whole * 0.75f)
    }

    @Test
    fun `the follow share grows with the distance and is capped`() {
        assertEquals(0.12f, OutlineTracker.followShare(0.001f), 1e-6f)
        assertTrue(OutlineTracker.followShare(0.01f) > OutlineTracker.followShare(0.006f))
        assertEquals(0.8f, OutlineTracker.followShare(0.06f), 1e-6f)
    }

    @Test
    fun `a page carried along quickly is followed without waiting`() {
        // F1042: every corner moves farther than the jump gate allows, together: the phone moved.
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        val shown = tracker.update(box(0.3f, 0.05f, 0.9f, 0.85f), 33)!!
        assertTrue("moved to ${shown.topLeft.x}", shown.topLeft.x > 0.27f)
    }

    @Test
    fun `a doubtful outline keeps the page shown for a while, but never brings one up`() {
        val tracker = OutlineTracker()
        repeat(10) { assertNull(tracker.update(page, 33L * it, sure = false)) }
        tracker.lockOn(page)
        var now = 0L
        while (now + 33 <= OutlineTracker.DOUBT_MS) { now += 33; assertNotNull("after $now ms", tracker.update(page, now, sure = false)) }
        assertNull("doubted for too long", tracker.update(page, OutlineTracker.DOUBT_MS + OutlineTracker.HOLD_MS + 33, sure = false))
    }

    @Test
    fun `a doubtful outline elsewhere counts for nothing`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        var shown: CropQuad? = page
        for (i in 1..20) shown = tracker.update(desk, i * 33L, sure = false)
        assertNull(shown)
    }

    @Test
    fun `after a reset the next outline is shown once it is found again`() {
        val tracker = OutlineTracker()
        tracker.lockOn(page)
        tracker.reset()
        assertNull(tracker.update(desk, 33))
        assertEquals(desk, tracker.lockOn(desk))
    }

    // ID card mode: the card's own outline inside the guide.
    private val guide = box(0.06f, 0.3f, 0.94f, 0.7f)

    @Test
    fun `a card lined up in the guide is cropped to its own outline`() {
        val card = CropQuad(NormalizedPoint(0.1f, 0.32f), NormalizedPoint(0.9f, 0.33f), NormalizedPoint(0.89f, 0.68f), NormalizedPoint(0.11f, 0.67f))
        assertTrue(IdCardOutline.fits(guide, card))
        assertEquals(card, IdCardOutline.choose(guide, card))
    }

    @Test
    fun `an outline slightly over the guide still counts, one well outside does not`() {
        assertTrue(IdCardOutline.fits(guide, box(0.03f, 0.29f, 0.96f, 0.71f)))
        assertFalse(IdCardOutline.fits(guide, box(0.06f, 0.1f, 0.94f, 0.7f)))
        assertEquals(guide, IdCardOutline.choose(guide, box(0.06f, 0.1f, 0.94f, 0.7f)))
    }

    @Test
    fun `a small outline inside the guide is the portrait, not the card`() {
        assertFalse(IdCardOutline.fits(guide, box(0.1f, 0.35f, 0.35f, 0.65f)))
    }

    @Test
    fun `no outline or the whole photo keeps the guide`() {
        assertEquals(guide, IdCardOutline.choose(guide, null))
        assertEquals(guide, IdCardOutline.choose(guide, CropQuad.DEFAULT))
    }
}
