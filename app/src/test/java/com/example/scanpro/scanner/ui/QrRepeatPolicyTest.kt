package com.example.scanpro.scanner.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrRepeatPolicyTest {
    @Test
    fun `the code just dismissed is ignored for a moment while still in view (audit F3)`() {
        assertTrue(shouldIgnoreRepeatedCode(raw = "A", lastRaw = "A", lastClosedAt = 10_000, now = 10_800))
    }

    @Test
    fun `a different code, or the same one after the pause, opens normally`() {
        assertFalse(shouldIgnoreRepeatedCode(raw = "B", lastRaw = "A", lastClosedAt = 10_000, now = 10_100))
        assertFalse(shouldIgnoreRepeatedCode(raw = "A", lastRaw = "A", lastClosedAt = 10_000, now = 13_000))
        assertFalse(shouldIgnoreRepeatedCode(raw = "A", lastRaw = null, lastClosedAt = 0, now = 100))
    }
}
