package com.example.scanpro.core.util

import com.example.scanpro.core.concurrent.BackgroundWork
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** OEM row 8 (F532): which phones get the smaller image limits, and what those limits change. */
class DeviceMemoryTest {
    private val gb = 1_000_000_000L

    @Test
    fun threeGbPhonesAndAndroidsLowRamFlagAreLow() {
        assertTrue(DeviceMemory.classify(totalRamBytes = 2_800_000_000L, lowRamDevice = false, sdk = 34, heapClassMb = 256))
        assertTrue(DeviceMemory.classify(totalRamBytes = 1_900_000_000L, lowRamDevice = false, sdk = 30, heapClassMb = 192))
        assertTrue(DeviceMemory.classify(totalRamBytes = 6 * gb, lowRamDevice = true, sdk = 34, heapClassMb = 512))
    }

    @Test
    fun fourGbAndLargerPhonesAreNotLow() {
        assertFalse(DeviceMemory.classify(totalRamBytes = 3_700_000_000L, lowRamDevice = false, sdk = 34, heapClassMb = 256))
        assertFalse(DeviceMemory.classify(totalRamBytes = 8 * gb, lowRamDevice = false, sdk = 35, heapClassMb = 512))
        // Unknown RAM (0) on a recent Android is not treated as low.
        assertFalse(DeviceMemory.classify(totalRamBytes = 0L, lowRamDevice = false, sdk = 34, heapClassMb = 0))
    }

    @Test
    fun android7WithASmallHeapIsLowBecauseBitmapsLiveInTheHeap() {
        assertTrue(DeviceMemory.classify(totalRamBytes = 4 * gb, lowRamDevice = false, sdk = 24, heapClassMb = 192))
        assertFalse(DeviceMemory.classify(totalRamBytes = 4 * gb, lowRamDevice = false, sdk = 24, heapClassMb = 256))
        // From Android 8 bitmaps are native memory: the heap class alone does not make a phone low.
        assertFalse(DeviceMemory.classify(totalRamBytes = 4 * gb, lowRamDevice = false, sdk = 26, heapClassMb = 192))
    }

    @Test
    fun aLowMemoryPhoneRunsTwoToolJobsAtOnce() {
        assertEquals(2, BackgroundWork.toolThreads(cores = 8, lowMemory = true))
        assertEquals(4, BackgroundWork.toolThreads(cores = 8, lowMemory = false))
        assertEquals(2, BackgroundWork.toolThreads(cores = 2, lowMemory = false))
    }
}
