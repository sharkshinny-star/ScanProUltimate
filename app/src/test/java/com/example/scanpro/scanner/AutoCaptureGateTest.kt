package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * The analyser's auto-capture gate frame by frame (M1 of the F399 review): the real cooldown, the same-page check and
 * the Book-mode page turn together, at 10 frames a second. Each page has its own signature; a page in view is steady.
 */
class AutoCaptureGateTest {
    private val quad = CropQuad.DEFAULT
    private fun page(id: Int) = PageSignature.normalise(Random(id).let { r -> FloatArray(PageSignature.SIZE * PageSignature.SIZE) { r.nextFloat() } })
    private val pages = HashMap<Int, FloatArray>()
    private fun sig(id: Int) = pages.getOrPut(id) { page(id) }

    private inner class Run(val mode: ScanMode = ScanMode.DOCUMENT, val gate: AutoCaptureGate = AutoCaptureGate()) {
        var t = 100_000L
        var currentMode = mode
        val captured = mutableListOf<Int>()
        var duplicates = 0
        fun frame(content: Int?) {
            t += 100
            val d = gate.onFrame(
                now = t, mode = currentMode, quad = if (content != null) quad else null, isReady = content != null,
                stable = content != null, autoCaptureEnabled = true,
                signature = { content?.let { sig(it) } }, sharpEnough = { true }
            )
            if (d.duplicate) duplicates++
            if (d.capture) captured += content!!
        }
        fun hold(content: Int?, frames: Int) = repeat(frames) { frame(content) }
    }

    @Test fun aHeldPageIsCapturedOnceAndNotAgainWhenItComesBack() {
        val r = Run()
        r.hold(1, 40)
        assertEquals(listOf(1), r.captured)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)   // the page leaves the frame: armed again
        r.hold(1, 30)                               // ...but it is the same page
        assertEquals(listOf(1), r.captured)
        assertTrue("the guidance says it is the same page", r.duplicates > 0)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)
        r.hold(2, 30)
        assertEquals(listOf(1, 2), r.captured)
    }

    // F600: a page taken with the shutter counts as captured. The gate used to hear only of its own captures, so the
    // same page, still steady in view, was taken again by auto-capture a moment after a manual shot.
    @Test fun aPageTakenWithTheShutterIsNotTakenAgainByAutoCapture() {
        val r = Run()
        r.hold(1, 1)                                 // page 1 captured automatically
        r.hold(null, AutoCaptureGate.LOST_FRAMES)    // swapped for page 2: armed again
        r.gate.noteManualCapture(r.t)                // the user taps the shutter on page 2 before the cooldown is over
        r.hold(2, 60)                                // page 2 stays in view, steady, for six seconds
        assertEquals("page 2 must not be captured a second time", listOf(1), r.captured)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)    // page 2 leaves...
        r.hold(2, 30)                                // ...and comes back: still the same page
        assertEquals(listOf(1), r.captured)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)
        r.hold(3, 30)                                // a new page is captured as before
        assertEquals(listOf(1, 3), r.captured)
    }

    // A manual shot that failed asks for a re-arm: the same page may then be captured.
    @Test fun aFailedManualShotLetsThePageBeCaptured() {
        val r = Run()
        r.gate.noteManualCapture(r.t)
        r.gate.rearm()
        r.hold(1, 40)
        assertEquals(listOf(1), r.captured)
    }

    @Test fun theCooldownHoldsBetweenTwoCaptures() {
        val r = Run()
        r.hold(1, 1)
        val first = r.t
        r.hold(null, AutoCaptureGate.LOST_FRAMES)
        r.hold(2, 40)
        assertEquals(listOf(1, 2), r.captured)
        // The second came no sooner than the cooldown after the first.
        val gate = AutoCaptureGate()
        var t = first
        assertTrue(gate.onFrame(t, ScanMode.DOCUMENT, quad, true, true, true, { sig(1) }, { true }).capture)
        repeat(AutoCaptureGate.LOST_FRAMES) { t += 100; gate.onFrame(t, ScanMode.DOCUMENT, null, false, false, true, { null }, { true }) }
        var second = -1L
        while (second < 0) { t += 100; if (gate.onFrame(t, ScanMode.DOCUMENT, quad, true, true, true, { sig(2) }, { true }).capture) second = t }
        assertTrue("second capture ${second - first} ms after the first", second - first > AutoCaptureGate.cooldownMs(ScanMode.DOCUMENT))
    }

    @Test fun bookTwentyTurnsGiveTwentyPagesEachOnce() {
        val r = Run(ScanMode.BOOK)
        for (p in 0 until 20) {
            r.hold(p, 30)      // read the spread
            r.hold(null, 5)    // the hand turns the page
        }
        r.hold(20, 30)
        assertEquals((0..20).toList(), r.captured)
    }

    /** D1 of the F399 review: a page held still mid-turn (0.7 s) must not become a capture of its own. */
    @Test fun bookPauseMidTurnCapturesOnlyTheLandedSpread() {
        val r = Run(ScanMode.BOOK)
        r.hold(0, 30)
        r.hold(null, 2)        // the hand lifts the page
        r.hold(500, 7)         // half turned, held still for 0.7 s
        r.hold(null, 2)        // it lands
        r.hold(1, 30)
        assertEquals(listOf(0, 1), r.captured)
    }

    /** M2: a mode change forgets the turn being watched, so the old spread cannot re-arm the new mode. */
    @Test fun aModeChangeForgetsTheTurnBeingWatched() {
        val r = Run(ScanMode.BOOK)
        r.hold(0, 30)
        r.currentMode = ScanMode.DOCUMENT
        r.hold(0, 3)
        r.currentMode = ScanMode.BOOK
        r.hold(1, 30)          // a new spread, no gap: nothing re-arms it but a turn watched since a capture
        assertEquals(listOf(0), r.captured)
    }

    /** M2: re-arm (a failed shot) lets the same page trigger again and stops watching for a turn. */
    @Test fun rearmLetsTheSamePageTriggerAgain() {
        val r = Run(ScanMode.BOOK)
        r.hold(0, 30)
        r.gate.rearm()
        r.hold(0, 30)
        assertEquals(listOf(0, 0), r.captured)
    }

    /** R174: the cooldown is per mode, shorter in Book mode; Document keeps 2.2 s. */
    @Test fun theCooldownIsPerModeAndShorterInBookMode() {
        assertEquals(2200L, AutoCaptureGate.cooldownMs(ScanMode.DOCUMENT))
        assertEquals(2200L, AutoCaptureGate.cooldownMs(ScanMode.ID_CARD))
        assertTrue(AutoCaptureGate.cooldownMs(ScanMode.BOOK) < AutoCaptureGate.cooldownMs(ScanMode.DOCUMENT))
        fun gap(mode: ScanMode): Long {
            val gate = AutoCaptureGate()
            var t = 50_000L
            val times = mutableListOf<Long>()
            fun f(content: Int?) {
                t += 100
                if (gate.onFrame(t, mode, if (content != null) quad else null, content != null, content != null, true, { content?.let { sig(it) } }, { true }).capture) times += t
            }
            f(1)
            repeat(AutoCaptureGate.LOST_FRAMES) { f(null) }   // the page is swapped as fast as it can be
            repeat(30) { f(2) }
            return times[1] - times[0]
        }
        val book = gap(ScanMode.BOOK)
        val document = gap(ScanMode.DOCUMENT)
        assertTrue("Book: $book ms", book > AutoCaptureGate.BOOK_COOLDOWN_MS && book < AutoCaptureGate.COOLDOWN_MS)
        assertTrue("Document: $document ms", document > AutoCaptureGate.COOLDOWN_MS)
    }
}
