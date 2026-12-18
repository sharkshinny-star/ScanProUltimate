package com.example.scanpro.scanner

import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The 3-2-1 before an automatic shot, with a fake clock (frames every 100 ms). */
class AutoCountdownTest {
    private val c = AutoCountdown()

    @Test fun idleUntilReady() {
        assertEquals(AutoCountdown.IDLE, c.update(0, false))
    }

    @Test fun countsThreeTwoOneThenCompletesAfterAboutTwoSeconds() {
        assertEquals(3, c.update(1000, true).number)
        assertEquals(3, c.update(1600, true).number)
        assertEquals(2, c.update(1650, true).number)
        assertEquals(2, c.update(2250, true).number)
        assertEquals(1, c.update(2300, true).number)
        val almost = c.update(2940, true)
        assertEquals(1, almost.number); assertFalse(almost.complete)
        assertTrue(c.update(2950, true).complete)
        assertTrue("about 2 s in all", c.totalMs in 1800L..2100L)
    }

    @Test fun movementOrALostPageCancelsAndItStartsAgainAtThree() {
        c.update(0, true); c.update(700, true)
        assertEquals(2, c.update(700, true).number)
        assertEquals("a long gap cancels", 0, c.update(1100, false).number)
        assertEquals(3, c.update(1200, true).number)
        assertEquals("restarted from the top", 3, c.update(1700, true).number)
    }

    @Test fun aSingleDroppedFrameDoesNotRestartIt() {
        c.update(0, true)
        c.update(700, true)
        assertEquals(2, c.update(800, false).number)
        assertEquals(2, c.update(900, true).number)
    }

    @Test fun resetForgetsTheCount() {
        c.update(0, true); c.update(500, true)
        c.reset()
        assertEquals(0, c.update(600, false).number)
        assertEquals(3, c.update(700, true).number)
    }

    // ------------------------------------------------------------------ with the gate

    private val quad = CropQuad.DEFAULT
    private val sigs = HashMap<Int, FloatArray>()
    private fun sig(id: Int) = sigs.getOrPut(id) { Random(id).let { r -> PageSignature.normalise(FloatArray(PageSignature.SIZE * PageSignature.SIZE) { r.nextFloat() }) } }

    private inner class Run {
        val gate = AutoCaptureGate(countdown = AutoCountdown())
        var t = 100_000L
        var captures = 0
        var last = AutoCountdown.IDLE
        fun frame(content: Int?, stable: Boolean = true) {
            t += 100
            val d = gate.onFrame(t, ScanMode.DOCUMENT, if (content != null) quad else null, content != null, stable, true, { content?.let { sig(it) } }, { true })
            if (d.capture) captures++
            last = d.countdown
        }
        fun hold(content: Int?, n: Int, stable: Boolean = true) = repeat(n) { frame(content, stable) }
    }

    @Test fun theShotIsTakenOnlyAfterTheCountdownAndOnce() {
        val r = Run()
        r.hold(1, 10)
        assertEquals("one second in: still counting", 0, r.captures)
        assertEquals(2, r.last.number)
        r.hold(1, 12)
        assertEquals(1, r.captures)
        r.hold(1, 60)
        assertEquals("the same page in view is not counted down again", 1, r.captures)
        assertEquals(0, r.last.number)
    }

    @Test fun movingTheCameraResetsTheCountdown() {
        val r = Run()
        r.hold(1, 15)
        r.hold(1, 4, stable = false)
        assertEquals(0, r.last.number)
        r.hold(1, 15)
        assertEquals("1.5 s since the restart: not yet", 0, r.captures)
        r.hold(1, 10)
        assertEquals(1, r.captures)
    }

    @Test fun losingThePageResetsItAndTappingTheShutterSkipsIt() {
        val r = Run()
        r.hold(1, 12)
        r.hold(null, 8)
        assertEquals(0, r.captures); assertEquals(0, r.last.number)
        r.hold(1, 8)
        r.gate.noteManualCapture(r.t)
        r.hold(1, 40)
        assertEquals("the tap took the picture; no countdown for that page", 0, r.captures)
        assertEquals(0, r.last.number)
    }
}
