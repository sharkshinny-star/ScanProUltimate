package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic frame sequences at 10 frames a second: each frame is (content id or null for no page, shake). */
class PageTurnDetectorTest {
    private data class Frame(val content: Int?, val shake: Float = 0f)

    private val frameMs = 100L

    /** Replays [frames]; the first capture happens at t=0 on content 0. Returns the times the detector fired. */
    private fun run(frames: List<Frame>, detector: PageTurnDetector = PageTurnDetector()): List<Long> {
        detector.onCaptured(0)
        val fires = mutableListOf<Long>()
        var previous: Int? = 0
        var t = 0L
        for (f in frames) {
            t += frameMs
            val from = f.content?.let { if (it == 0) f.shake else 0.6f }
            val since = if (f.content == null || previous == null) null else if (f.content == previous) f.shake else 0.6f
            if (detector.update(t, from, since)) fires += t
            previous = f.content
        }
        return fires
    }

    private fun hold(content: Int, n: Int) = List(n) { Frame(content) }

    /** A slow drift off the captured spread while steady must still wait the full hold from where it changed. */
    @Test fun aSlowDriftDoesNotInheritTimeSpentOnTheCapturedSpread() {
        val d = PageTurnDetector()
        d.onCaptured(0)
        var t = 0L
        repeat(30) { t += frameMs; assertFalse(d.update(t, 0.10f, 0.01f)) }   // steady on the captured spread
        t += frameMs
        assertFalse("no fire the moment the distance crosses", d.update(t, 0.35f, 0.01f))
        val changedAt = t
        var firedAt = -1L
        while (firedAt < 0 && t < changedAt + 3000) { t += frameMs; if (d.update(t, 0.35f, 0.01f)) firedAt = t }
        assertTrue(firedAt - changedAt >= PageTurnDetector.HOLD_MS)
    }

    @Test fun normalTurnFiresOnceAfterItSettles() {
        val frames = hold(0, 20) + List(4) { Frame(null) } + hold(1, 20)
        val fires = run(frames)
        assertEquals(1, fires.size)
        assertTrue("fires after the hold, not on the first new frame", fires[0] >= 2400L + 500L)
    }

    @Test fun handPassingWithoutATurnNeverFires() {
        val frames = hold(0, 20) + List(6) { Frame(null) } + hold(0, 30)
        assertTrue(run(frames).isEmpty())
    }

    @Test fun slowTurnStillFires() {
        // The new page appears behind a hand that dithers for two seconds before it settles.
        val dither = List(20) { Frame(if (it % 2 == 0) null else 1, shake = 0f) }
        val fires = run(hold(0, 15) + dither + hold(1, 15))
        assertEquals(1, fires.size)
    }

    @Test fun cameraBumpOnTheSameSpreadDoesNotFire() {
        val bump = List(5) { Frame(0, shake = 0.2f) }
        assertTrue(run(hold(0, 20) + bump + hold(0, 30)).isEmpty())
    }

    @Test fun changeBeforeTheCooldownEndsIsIgnoredUntilSteadyAfterIt() {
        // A turn that is already steady inside the cooldown must not fire early.
        val fires = run(List(3) { Frame(null) } + hold(1, 30))
        assertEquals(1, fires.size)
        assertTrue(fires[0] >= PageTurnDetector.COOLDOWN_MS)
    }

    @Test fun twentyPagesAreEachCapturedExactlyOnce() {
        val detector = PageTurnDetector()
        var captures = 0
        var armed = false
        var t = 0L
        var current = 0
        var captured: Int? = 0
        detector.onCaptured(t)
        captures++
        val seen = mutableListOf(0)
        var previous: Int? = 0
        fun frame(content: Int?) {
            t += frameMs
            val from = content?.let { if (it == captured) 0f else 0.6f }
            val since = if (content == null || previous == null) null else if (content == previous) 0f else 0.6f
            if (!armed && detector.update(t, from, since)) armed = true
            // The analyser's own gate: armed and the page is steady and found.
            if (armed && content != null && since != null && since < 0.04f) {
                armed = false
                captures++
                captured = content
                seen += content
                detector.onCaptured(t)
            }
            previous = content
        }
        repeat(19) {
            repeat(30) { frame(current) }          // read the page for three seconds, and shoot it
            repeat(5) { frame(null) }               // the hand turns it
            current++
            repeat(2) { frame(current) }            // the new page is still moving a little
        }
        repeat(30) { frame(current) }
        assertEquals(20, captures)
        assertEquals((0..19).toList(), seen)
    }

    /** D1 of the F399 review: half turned and held still for 0.7 s, then landed: one capture, of the landed page. */
    @Test fun pauseMidTurnFiresOnlyForTheLandedPage() {
        val d = PageTurnDetector()
        var captured = 0
        var prev: Int? = 0
        var t = 0L
        val fires = mutableListOf<Int>()
        d.onCaptured(0)
        fun frame(c: Int?) {
            t += frameMs
            val from = c?.let { if (it == captured) 0f else 0.6f }
            val since = if (c == null || prev == null) null else if (c == prev) 0f else 0.6f
            if (d.update(t, from, since)) { fires += c!!; captured = c; d.onCaptured(t) }
            prev = c
        }
        repeat(20) { frame(0) }
        repeat(2) { frame(null) }
        repeat(7) { frame(2) }     // the mid-turn view
        repeat(2) { frame(null) }
        repeat(30) { frame(1) }
        assertEquals(listOf(1), fires)
    }

    @Test fun noFireAfterReset() {
        val d = PageTurnDetector()
        d.onCaptured(0); d.reset()
        var fired = false
        for (i in 1..60) fired = fired or d.update(i * 100L, 0.6f, 0f)
        assertFalse(fired)
    }
}
