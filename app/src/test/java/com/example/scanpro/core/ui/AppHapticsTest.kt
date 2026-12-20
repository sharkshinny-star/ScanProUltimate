package com.example.scanpro.core.ui

import android.view.HapticFeedbackConstants as H
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppHapticsTest {
    @Test fun newerLevelsUseTheSpecificConstants() {
        assertEquals(H.TOGGLE_ON, hapticConstant(AppHapticEvent.ToggleOn, 34))
        assertEquals(H.TOGGLE_OFF, hapticConstant(AppHapticEvent.ToggleOff, 34))
        assertEquals(H.SEGMENT_TICK, hapticConstant(AppHapticEvent.Select, 34))
        assertEquals(H.SEGMENT_FREQUENT_TICK, hapticConstant(AppHapticEvent.Drag, 34))
        assertEquals(H.CONFIRM, hapticConstant(AppHapticEvent.Confirm, 30))
        assertEquals(H.REJECT, hapticConstant(AppHapticEvent.Reject, 30))
    }

    @Test fun olderLevelsFallBackToConstantsEveryLevelHas() {
        assertEquals(H.KEYBOARD_TAP, hapticConstant(AppHapticEvent.Confirm, 29))
        assertEquals(H.LONG_PRESS, hapticConstant(AppHapticEvent.Reject, 29))
        assertEquals(H.CLOCK_TICK, hapticConstant(AppHapticEvent.Select, 33))
        assertEquals(H.CLOCK_TICK, hapticConstant(AppHapticEvent.Drag, 24))
        assertEquals(H.CONTEXT_CLICK, hapticConstant(AppHapticEvent.ToggleOn, 33))
        assertEquals(H.LONG_PRESS, hapticConstant(AppHapticEvent.Delete, 24))
    }

    @Test fun toggleOnAndOffFeelDifferentOnEveryLevel() {
        for (sdk in listOf(24, 30, 33, 34, 36)) {
            assertNotEquals(hapticConstant(AppHapticEvent.ToggleOn, sdk), hapticConstant(AppHapticEvent.ToggleOff, sdk))
        }
    }

    @Test fun noViewMeansNoCrash() {
        val h = AppHaptics(null)
        h.select(); h.toggle(false); h.confirm(); h.delete(); h.reject(); h.drag()
    }
}
