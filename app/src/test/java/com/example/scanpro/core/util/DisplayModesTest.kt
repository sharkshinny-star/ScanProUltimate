package com.example.scanpro.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayModesTest {
    private val hd60 = DisplayModeInfo(1, 1080, 2400, 60f)
    private val hd90 = DisplayModeInfo(2, 1080, 2400, 90f)
    private val hd120 = DisplayModeInfo(3, 1080, 2400, 120f)
    private val qhd144 = DisplayModeInfo(4, 1440, 3200, 144f)

    @Test
    fun picksHighestRateAtSameResolution() {
        assertEquals(hd120, chooseHighestRefreshMode(hd60, listOf(hd60, hd90, hd120, qhd144)))
    }

    @Test
    fun neverChangesResolution() {
        assertNull(chooseHighestRefreshMode(hd60, listOf(hd60, qhd144)))
    }

    @Test
    fun nothingToAskWhenAlreadyFastest() {
        assertNull(chooseHighestRefreshMode(hd120, listOf(hd60, hd90, hd120)))
        assertNull(chooseHighestRefreshMode(hd60, listOf(hd60)))
        assertNull(chooseHighestRefreshMode(hd60, emptyList()))
    }

    @Test
    fun ignoresRoundingNoise() {
        assertNull(chooseHighestRefreshMode(DisplayModeInfo(1, 1080, 2400, 60f), listOf(DisplayModeInfo(5, 1080, 2400, 60.0001f))))
    }
}
