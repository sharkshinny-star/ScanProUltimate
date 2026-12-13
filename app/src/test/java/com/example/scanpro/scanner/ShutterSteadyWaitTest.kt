package com.example.scanpro.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShutterSteadyWaitTest {
    private val sharp = PageQuality.BLUR_LIMIT * 3

    @Test fun sharperRecentFrameExists_waits() {
        val w = ShutterSteadyWait()
        w.record(0, sharp, true); w.record(100, sharp, true); w.record(200, sharp * 0.3, true)
        assertTrue(w.shouldWait(250, 0))
    }

    @Test fun steadyAndSharp_firesNow() {
        val w = ShutterSteadyWait()
        for (t in 0..2) w.record(t * 100L, sharp, true)
        assertFalse(w.shouldWait(250, 0))
    }

    @Test fun blurryThroughout_firesNow() {
        val w = ShutterSteadyWait()
        for (t in 0..2) w.record(t * 100L, PageQuality.BLUR_LIMIT * 0.3, true)
        assertFalse(w.shouldWait(250, 0))
    }

    @Test fun timeout_firesAtBound() {
        val w = ShutterSteadyWait()
        w.record(0, sharp, true); w.record(100, sharp * 0.3, true)
        assertTrue(w.shouldWait(150, ShutterSteadyWait.MAX_WAIT_MS - 1))
        assertFalse(w.shouldWait(150, ShutterSteadyWait.MAX_WAIT_MS))
    }

    @Test fun staleFramesOrNoPage_fireNow() {
        val w = ShutterSteadyWait()
        assertFalse(w.shouldWait(0, 0))
        w.record(0, sharp, true); w.record(100, sharp * 0.3, true)
        assertFalse(w.shouldWait(100 + ShutterSteadyWait.FRESH_MS + 1, 0))
        w.record(1000, sharp, true); w.record(1100, sharp * 0.3, false)
        assertFalse(w.shouldWait(1150, 0))
    }

    @Test fun sharperFrameTooOld_isIgnored() {
        val w = ShutterSteadyWait()
        w.record(0, sharp, true); w.record(900, sharp * 0.3, true); w.record(950, sharp * 0.3, true)
        assertFalse(w.shouldWait(1000, 0))
    }

    @Test fun settlesDuringWait_firesOnSteadyFrame() {
        val w = ShutterSteadyWait()
        w.record(0, sharp, true); w.record(100, sharp * 0.3, true)
        assertTrue(w.shouldWait(120, 0))
        w.record(150, sharp, true)
        assertFalse(w.shouldWait(160, 40))
    }
}
