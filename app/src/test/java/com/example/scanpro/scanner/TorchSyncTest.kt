package com.example.scanpro.scanner

import com.example.scanpro.scanner.ui.CameraOpenTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * flash-2: after Home or the lock screen CameraX reopens the same camera with the torch off, and the flash effect did not
 * run again, so Torch stayed amber with no light. The camera's move into OPEN now re-applies it, once per open.
 */
class TorchSyncTest {
    @Test
    fun firstOpenAndEachReopenCountOnce() {
        val tracker = CameraOpenTracker()
        assertFalse(tracker.onState(isOpen = false)) // OPENING
        assertTrue(tracker.onState(isOpen = true)) // OPEN
        assertFalse(tracker.onState(isOpen = false)) // CLOSING after Home
        assertFalse(tracker.onState(isOpen = false)) // CLOSED
        assertFalse(tracker.onState(isOpen = false)) // OPENING on return
        assertTrue(tracker.onState(isOpen = true)) // OPEN again: re-apply the torch
    }

    @Test
    fun aRepeatedOpenDoesNotReapply() {
        val tracker = CameraOpenTracker()
        assertTrue(tracker.onState(isOpen = true))
        // LiveData re-delivers the last state when the screen starts again: no second re-apply, so no loop.
        assertFalse(tracker.onState(isOpen = true))
        assertFalse(tracker.onState(isOpen = true))
    }

    @Test
    fun anotherAppTakingTheCameraThenReleasingItReapplies() {
        val tracker = CameraOpenTracker()
        val opens = listOf(true, false, false, true).count { tracker.onState(it) }
        assertEquals(2, opens)
    }
}
