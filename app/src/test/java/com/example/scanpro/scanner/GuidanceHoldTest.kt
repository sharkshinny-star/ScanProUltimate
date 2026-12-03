package com.example.scanpro.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuidanceHoldTest {
    @Test
    fun aVerdictShowsOnlyAfterItHasHeldForTheHoldTime() {
        val hold = GuidanceHold(400)
        assertNull(hold.update(1, 0))
        assertNull(hold.update(1, 399))
        assertEquals(1, hold.update(1, 400))
        assertNull(hold.update(1, 800))
    }

    @Test
    fun aFlickeringVerdictNeverReplacesTheShownOne() {
        val hold = GuidanceHold(400)
        hold.update(1, 0)
        assertEquals(1, hold.update(1, 400))
        // 2, 3, 2, 3 every 100 ms: none of them holds for 400 ms.
        var t = 500L
        repeat(8) { i ->
            assertNull(hold.update(if (i % 2 == 0) 2 else 3, t))
            t += 100
        }
    }

    @Test
    fun aNewVerdictThatSticksReplacesTheOldOne() {
        val hold = GuidanceHold(400)
        hold.update(1, 0)
        hold.update(1, 400)
        assertNull(hold.update(2, 500))
        assertNull(hold.update(2, 899))
        assertEquals(2, hold.update(2, 900))
    }

    @Test
    fun lockOnShowsAtOnceAndASingleDroppedFrameDoesNotUnlock() {
        val hold = StableHold(300)
        assertEquals(false, hold.update(false, 0))
        assertEquals(true, hold.update(true, 33))
        // One frame without the flag, then it is back: the pill stays green, the dots stay drawn.
        assertEquals(true, hold.update(false, 66))
        assertEquals(true, hold.update(true, 100))
        // Flickering every frame for a second never unlocks either.
        var t = 133L
        repeat(30) { i ->
            assertEquals(true, hold.update(i % 2 == 0, t))
            t += 33
        }
    }

    @Test
    fun aLostPageUnlocksAfterTheReleaseTime() {
        val hold = StableHold(300)
        hold.update(true, 0)
        assertEquals(true, hold.update(false, 100))
        assertEquals(true, hold.update(false, 399))
        assertEquals(false, hold.update(false, 400))
        assertEquals(false, hold.update(false, 1000))
    }

    @Test
    fun resetStartsTheNextPageUnlocked() {
        val hold = StableHold(300)
        hold.update(true, 0)
        hold.reset()
        assertEquals(false, hold.update(false, 10))
    }
}
