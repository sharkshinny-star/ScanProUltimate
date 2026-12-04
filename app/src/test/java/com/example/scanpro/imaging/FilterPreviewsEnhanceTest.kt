package com.example.scanpro.imaging

import android.app.Application
import com.example.scanpro.data.PageAdjustments
import com.example.scanpro.data.PageFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.core.Mat
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T50: the filter strip's previews make the auto-enhanced base once ([ImageProcessor.eachLook]) and give every filter
 * exactly the pixels [MatFilters.style] gives it on its own, with enhance on and off; the base is left unchanged.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FilterPreviewsEnhanceTest {
    @Before fun opencv() = NativeOpenCv.require()

    private fun bytes(m: Mat): ByteArray = ByteArray((m.total() * m.channels()).toInt()).also { m.get(0, 0, it) }

    @Test
    fun sharedBaseGivesTheSameLooksAsEachFilterAlone() {
        val base = SyntheticPage.create()
        val before = bytes(base)
        for (adjustments in listOf(PageAdjustments(enhance = true), PageAdjustments(enhance = false))) {
            val looks = ImageProcessor.eachLook(base, adjustments) { bytes(it) }
            for (filter in PageFilter.entries) {
                val alone = MatFilters.style(base.clone(), filter, adjustments)
                assertArrayEquals("$filter, enhance ${adjustments.enhance}", bytes(alone), looks.getValue(filter))
                alone.release()
            }
        }
        assertTrue("the base is left as it was", before.contentEquals(bytes(base)))
        base.release()
    }
}
