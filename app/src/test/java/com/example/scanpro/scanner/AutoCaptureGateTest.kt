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

    // B7 (owner's decision, 2026-12-12): this test used to say that a page which left the frame and came back is a
    // duplicate and is refused. A sheet lifted away and put back cannot be told from the next sheet of a stack of the
    // same printed form, and refusing it meant a stack of forms was never auto-captured after its first sheet. Outside
    // Book mode a page gone for LOST_FRAMES frames is now forgotten, so what comes back is taken as a new sheet. A page
    // that stays in view is still captured only once (the first assertion here, and aHeldPageIsNeverTakenTwice).
    @Test fun aPageThatLeftTheFrameAndCameBackIsTakenAsANewSheet() {
        val r = Run()
        r.hold(1, 40)
        assertEquals(listOf(1), r.captured)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)   // the page leaves the frame: armed again, and forgotten
        r.hold(1, 30)                               // the same-looking sheet (or the next of a stack) is taken
        assertEquals(listOf(1, 1), r.captured)
        assertEquals("no same-page guidance for a sheet after a gap", 0, r.duplicates)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)
        r.hold(2, 30)
        assertEquals(listOf(1, 1, 2), r.captured)
    }

    /** B7: the forms of a stack differ only by a little handwriting; each is taken once as it is uncovered. */
    @Test fun aStackOfSameLookingFormsGivesEachSheetOnce() {
        val form = Random(4242).let { r -> FloatArray(PageSignature.SIZE * PageSignature.SIZE) { r.nextFloat() } }
        for (k in 1..6) {
            val noise = Random(k)
            pages[1000 + k] = PageSignature.normalise(FloatArray(form.size) { form[it] + (noise.nextFloat() - 0.5f) * 0.1f })
        }
        assertTrue("the sheets look like one page", PageSignature.isSamePage(sig(1001), sig(1006)))
        val r = Run()
        for (k in 1..6) {
            r.hold(1000 + k, 30)                      // the sheet lies there, steady, for three seconds
            r.hold(null, AutoCaptureGate.LOST_FRAMES) // the hand takes it off the stack
        }
        assertEquals((1001..1006).toList(), r.captured)
    }

    /** The guard that stays: a page held in view, with a hand passing briefly over it, is never taken twice. */
    @Test fun aHeldPageIsNeverTakenTwice() {
        for (mode in ScanMode.values()) {
            val r = Run(mode)
            r.hold(1, 40)
            r.hold(null, AutoCaptureGate.LOST_FRAMES - 1)   // a hand passes over it, shorter than a page leaving
            r.hold(1, 60)
            assertEquals("$mode", listOf(1), r.captured)
        }
    }

    /** Book mode keeps the captured spread across a gap: a hand resting over the book must not retake the spread. */
    @Test fun bookModeDoesNotRetakeTheSameSpreadAfterAGap() {
        val r = Run(ScanMode.BOOK)
        r.hold(0, 30)
        r.hold(null, AutoCaptureGate.LOST_FRAMES + 2)
        r.hold(0, 30)
        assertEquals(listOf(0), r.captured)
        assertTrue("the guidance says it is the same page", r.duplicates > 0)
    }

    /** B7: in every mode a different page put down where the last one lay, with no gap, is taken once it settles. */
    @Test fun aPageSwappedInPlaceIsTakenInEveryMode() {
        for (mode in ScanMode.values()) {
            val r = Run(mode)
            r.hold(1, 30)
            r.hold(2, 40)
            assertEquals("$mode", listOf(1, 2), r.captured)
        }
    }

    // F602: a page taken with the shutter counts as captured. The gate used to hear only of its own captures, so the
    // same page, still steady in view, was taken again by auto-capture a moment after a manual shot.
    @Test fun aPageTakenWithTheShutterIsNotTakenAgainByAutoCapture() {
        val r = Run()
        r.hold(1, 1)                                 // page 1 captured automatically
        r.hold(null, AutoCaptureGate.LOST_FRAMES)    // swapped for page 2: armed again
        r.gate.noteManualCapture(r.t)                // the user taps the shutter on page 2 before the cooldown is over
        r.hold(2, 60)                                // page 2 stays in view, steady, for six seconds
        assertEquals("page 2 must not be captured a second time", listOf(1), r.captured)
        // B7: once page 2 has left the frame, what comes back is taken as a new sheet (a stack of same-looking forms
        // cannot be told from one sheet put back). Before B7 this part asserted that page 2 was refused.
        r.hold(null, AutoCaptureGate.LOST_FRAMES)    // page 2 leaves...
        r.hold(2, 30)                                // ...and a same-looking sheet is put down
        assertEquals(listOf(1, 2), r.captured)
        r.hold(null, AutoCaptureGate.LOST_FRAMES)
        r.hold(3, 30)                                // a new page is captured as before
        assertEquals(listOf(1, 2, 3), r.captured)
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

    /** A manual shot whose page left before any frame showed it: the next sheet is not taken for the shot page. */
    @Test fun aManualShotsPageThatLeftUnseenDoesNotHideTheNextSheet() {
        val r = Run()
        r.gate.noteManualCapture(r.t)
        r.hold(null, AutoCaptureGate.LOST_FRAMES + 2)
        r.hold(5, 40)
        assertEquals(listOf(5), r.captured)
        assertEquals(0, r.duplicates)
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
