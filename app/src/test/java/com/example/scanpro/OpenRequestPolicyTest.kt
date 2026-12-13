package com.example.scanpro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenRequestPolicyTest {
    @Test
    fun waitsWhileTheLibraryMayStillBeCatchingUp() {
        assertEquals(OpenRequestAction.OPEN, openRequestAction(exists = true, waitedMs = 0))
        assertEquals(OpenRequestAction.WAIT, openRequestAction(exists = false, waitedMs = 0))
        assertEquals(OpenRequestAction.WAIT, openRequestAction(exists = false, waitedMs = OPEN_REQUEST_GRACE_MS - 1))
    }

    @Test
    fun givesUpOnlyAfterTheGracePeriod() {
        assertEquals(OpenRequestAction.GIVE_UP, openRequestAction(exists = false, waitedMs = OPEN_REQUEST_GRACE_MS))
        // A document that turns up late is still opened, never reported missing.
        assertEquals(OpenRequestAction.OPEN, openRequestAction(exists = true, waitedMs = OPEN_REQUEST_GRACE_MS * 3))
        assertTrue(OPEN_REQUEST_GRACE_MS in 2_000L..15_000L)
        assertFalse(OpenRequestAction.GIVE_UP == openRequestAction(true, 0))
    }
}
