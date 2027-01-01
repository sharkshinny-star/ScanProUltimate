package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T73 / F372: recorded outline sequences (30 frames a second) through [QuadStability] and [Steadiness], as the analyser runs them. */
class QuadStabilityTest {
    private fun box(left: Float, top: Float, right: Float, bottom: Float) = CropQuad(
        NormalizedPoint(left, top), NormalizedPoint(right, top), NormalizedPoint(right, bottom), NormalizedPoint(left, bottom)
    )

    private fun page(dx: Float = 0f, dy: Float = 0f) = box(0.2f + dx, 0.1f + dy, 0.8f + dx, 0.9f + dy)

    /** Time (ms from the first frame) at which the sequence first counts as steady, or null when it never does. */
    private fun firstSteady(sequence: List<CropQuad?>, frameMs: Long = 33): Long? {
        val stability = QuadStability()
        val steadiness = Steadiness()
        sequence.forEachIndexed { i, quad ->
            val now = i * frameMs
            val still = if (quad == null) { steadiness.reset(); stability.reset(); false } else stability.onFrame(quad)
            if (steadiness.onFrame(still, now)) return now
        }
        return null
    }

    @Test
    fun `detector jitter on a page lying still still counts as steady`() {
        val jitter = List(40) { i -> page(dx = if (i % 2 == 0) 0.003f else -0.003f, dy = if (i % 3 == 0) 0.002f else 0f) }
        assertNotNull(firstSteady(jitter))
    }

    @Test
    fun `a card held close may tremble more than a page, but not move away`() {
        // F1012: the outline of a card held close jumps about 0.016 a frame though the hand holds it still.
        val trembling = List(40) { i -> page(dx = if (i % 2 == 0) 0.008f else -0.008f) }
        fun steady(frames: List<CropQuad>, slack: Float): Boolean {
            val stability = QuadStability(); val hold = Steadiness()
            return frames.withIndex().any { (i, quad) -> hold.onFrame(stability.onFrame(quad, slack), i * 33L) }
        }
        assertFalse("a page", steady(trembling, 1f))
        assertTrue("a card", steady(trembling, QuadStability.CARD_SLACK))
        assertFalse("a card being moved", steady(List(60) { i -> page(dx = i * 0.008f) }, QuadStability.CARD_SLACK))
    }

    @Test
    fun `a slow drift is movement, though every step is small`() {
        // 0.008 a frame is under the old per-frame limit (0.018), so the old test called this page still for ever.
        val drift = List(60) { i -> page(dx = i * 0.008f) }
        var previousStep = true
        drift.zipWithNext().forEach { (a, b) -> previousStep = previousStep && OutlineTracker.cornerDistance(a, b) < 0.018f }
        assertTrue("every step is under the old limit", previousStep)
        assertNull("steady on a drifting page", firstSteady(drift))
    }

    @Test
    fun `a drift too slow for the run limit still ends each run before the hold is reached`() {
        val drift = List(120) { i -> page(dy = i * 0.002f) }
        assertNull(firstSteady(drift))
    }

    @Test
    fun `a sudden jump ends steadiness at once`() {
        val stability = QuadStability()
        assertFalse(stability.onFrame(page()))
        repeat(10) { assertTrue(stability.onFrame(page())) }
        assertFalse("the jump frame", stability.onFrame(page(dx = 0.1f)))
        // The new place is calm from the next frame on; the shutter still waits a full hold (next test).
        assertTrue(stability.onFrame(page(dx = 0.1f)))
    }

    @Test
    fun `after a jump the shutter waits a full hold on the new place`() {
        val sequence = List(30) { page() } + List(30) { page(dx = 0.1f) }
        val stability = QuadStability()
        val steadiness = Steadiness()
        val jumpAt = 30 * 33L
        var steadyAgain: Long? = null
        sequence.forEachIndexed { i, quad ->
            val now = i * 33L
            val steady = steadiness.onFrame(stability.onFrame(quad), now)
            if (i >= 30 && steady && steadyAgain == null) steadyAgain = now
        }
        assertNotNull(steadyAgain)
        assertTrue("fired ${steadyAgain!! - jumpAt} ms after the jump", steadyAgain!! - jumpAt >= Steadiness.HOLD_MS)
    }

    @Test
    fun `steps between the enter and stay limits keep a run but cannot start one`() {
        // Every step 0.014: above ENTER_STEP (0.010), below STAY_STEP (0.018), alternating direction so there is no drift.
        val shaky = List(40) { i -> page(dx = if (i % 2 == 0) 0f else 0.014f) }
        assertNull("a shaky outline never starts a run", firstSteady(shaky))
        val calmThenShaky = List(20) { page() } + shaky
        val stability = QuadStability()
        val results = calmThenShaky.map { stability.onFrame(it) }
        assertTrue("run started while calm", results[19])
        assertTrue("run kept through the same steps that could not start one", results.drop(20).all { it })
    }

    @Test
    fun `a frame without a page ends the run`() {
        val stability = QuadStability()
        repeat(5) { stability.onFrame(page()) }
        assertFalse(stability.onFrame(null))
        assertFalse("first frame after the gap has nothing to compare with", stability.onFrame(page()))
        assertTrue(stability.onFrame(page()))
    }

    @Test
    fun `a still page is steady at the hold time on a fast phone`() {
        val waited = firstSteady(List(40) { page() }, frameMs = 33)
        assertNotNull(waited)
        assertTrue("steady after $waited ms", waited!! >= Steadiness.HOLD_MS && waited < Steadiness.HOLD_MS + 66)
    }
}
