package com.example.scanpro.imaging

import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Mat

/**
 * T50: the filter strip's previews make the auto-enhanced base once ([ImageProcessor.eachLook]) and give every filter
 * exactly the pixels [MatFilters.style] gives it on its own, with enhance on and off; the base is left unchanged.
 */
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

    /**
     * The filter strip's tile, the big preview and the saved page are one pipeline (owner, 2026-12-18: a filter's tile looked
     * normal and the big preview was almost white): each tile is exactly what [MatFilters.look] gives that filter, with the
     * page's clean-ups and tonal adjustments, at preview size.
     */
    @Test
    fun everyTileIsTheSameLookTheBigPreviewAndTheSavedPageGet() {
        val adjustments = PageAdjustments(brightness = 0.3f, contrast = 1.2f, saturation = 1.3f, removeShadows = true)
        val base = SyntheticPage.create()
        val cleaned = MatFilters.cleanUp(base.clone(), adjustments)
        val tiles = ImageProcessor.eachLook(cleaned, adjustments, preview = true) { bytes(it) }
        for (filter in PageFilter.entries) {
            val big = MatFilters.look(base.clone(), filter, adjustments, preview = true)
            assertArrayEquals("$filter", bytes(big), tiles.getValue(filter))
            big.release()
        }
        base.release()
    }
}
