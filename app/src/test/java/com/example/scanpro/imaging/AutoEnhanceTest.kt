package com.example.scanpro.imaging

import com.example.scanpro.data.PageAdjustments
import com.example.scanpro.data.PageFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat

/** T50: the auto-enhance switch and where the step runs (before every named filter except Original). */
class AutoEnhanceTest {
    @Before fun opencv() = NativeOpenCv.require()

    private fun page(): Mat {
        val w = 120; val h = 90
        val bytes = ByteArray(w * h * 3) { i -> (150 + (i / 3 % w) / 2 + if ((i / 3) % 17 == 0) -90 else 0).toByte() }
        return Mat(h, w, CvType.CV_8UC3).also { it.put(0, 0, bytes) }
    }

    private fun bytesOf(m: Mat): ByteArray = ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it); m.release() }

    @Test
    fun enhanceIsOnForNewPages() {
        assertTrue(PageAdjustments().enhance)
    }

    @Test
    fun originalIsNeverEnhanced() {
        val source = page()
        val expected = bytesOf(source.clone())
        assertArrayEquals(expected, bytesOf(MatFilters.style(source, PageFilter.ORIGINAL, PageAdjustments(enhance = true))))
    }

    @Test
    fun theNeutralStepLeavesEveryFilterAsBefore() {
        // The API's first version changes nothing: the named filters give the same pixels with the switch on or off.
        for (filter in PageFilter.entries) {
            val on = bytesOf(MatFilters.style(page(), filter, PageAdjustments(enhance = true)))
            val off = bytesOf(MatFilters.style(page(), filter, PageAdjustments(enhance = false)))
            assertArrayEquals(filter.name, off, on)
        }
    }
}
