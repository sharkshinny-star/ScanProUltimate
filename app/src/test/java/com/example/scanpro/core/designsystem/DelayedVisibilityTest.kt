package com.example.scanpro.core.designsystem

import com.example.scanpro.core.designsystem.scenes.DelayedVisibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The loading state's timing on a virtual clock: 250 ms delay before it shows, then at least 500 ms on screen. */
class DelayedVisibilityTest {
    @Test
    fun `quick work never shows a loading state`() {
        val v = DelayedVisibility()
        assertEquals(250L, v.update(loading = true, now = 0))
        assertFalse(v.visible)
        assertNull(v.update(loading = false, now = 200))
        assertFalse(v.visible)
        // A later load starts its delay again rather than counting the earlier one.
        assertEquals(1_250L, v.update(loading = true, now = 1_000))
        assertFalse(v.visible)
    }

    @Test
    fun `slow work shows after the delay and stays at least the minimum`() {
        val v = DelayedVisibility()
        v.update(loading = true, now = 0)
        assertNull(v.update(loading = true, now = 250))
        assertTrue(v.visible)
        // Finished 100 ms after showing: still shown until 750.
        assertEquals(750L, v.update(loading = false, now = 350))
        assertTrue(v.visible)
        assertNull(v.update(loading = false, now = 750))
        assertFalse(v.visible)
    }

    @Test
    fun `long work hides as soon as it ends`() {
        val v = DelayedVisibility()
        v.update(loading = true, now = 0)
        v.update(loading = true, now = 250)
        assertNull(v.update(loading = false, now = 2_000))
        assertFalse(v.visible)
    }

    @Test
    fun `loading again during the minimum keeps it shown without a flicker`() {
        val v = DelayedVisibility()
        v.update(loading = true, now = 0)
        v.update(loading = true, now = 250)
        v.update(loading = false, now = 300)
        assertNull(v.update(loading = true, now = 400))
        assertTrue(v.visible)
    }
}
