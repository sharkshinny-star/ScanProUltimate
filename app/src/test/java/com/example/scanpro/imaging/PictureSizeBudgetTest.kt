package com.example.scanpro.imaging

import com.example.scanpro.model.PdfQuality
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * T55-06: Images to PDF gives tall and wide pictures extra length (C02), but a 4:3 or 16:9 photo keeps the preset's
 * long side, as before C02; C02 had given a 4:3 photo about twice the pixels.
 */
class PictureSizeBudgetTest {
    private fun allowed(width: Int, height: Int, preset: Int) =
        ImageProcessor.longestSideAllowed(width, height, preset, pixelBudget = preset.toLong() * preset * 3 / 2)

    @Test
    fun photosKeepThePresetsLongSide() {
        for (preset in PdfQuality.entries.map { it.maxImageDimension }) {
            assertEquals("4:3 at $preset", preset, allowed(4000, 3000, preset))
            assertEquals("3:4 at $preset", preset, allowed(3000, 4000, preset))
            assertEquals("16:9 at $preset", preset, allowed(4000, 2250, preset))
            assertEquals("square at $preset", preset, allowed(3000, 3000, preset))
            assertEquals("50 MP at $preset", preset, allowed(8160, 6120, preset))
        }
    }

    @Test
    fun tallScreenshotsKeepTheirWidth() {
        // 1080 × 8000: full width at Balanced and High (C02), and 630 px rather than 189 px at Small.
        assertEquals(8000, allowed(1080, 8000, 2800))
        assertEquals(8000, allowed(1080, 8000, 3400))
        val small = allowed(1080, 8000, 1400)
        assertEquals(630.0, small * 1080.0 / 8000, 2.0)
        // A wide panorama the same way.
        assertEquals(8000, allowed(8000, 1080, 2800))
    }

    @Test
    fun justBeyondTwoToOneTheShortSideStaysAtHalfThePreset() {
        // 3:1 at Small: 2100 × 700, so the step from 2:1 photos is smooth (no sudden doubling).
        assertEquals(2100, allowed(6000, 2000, 1400))
        assertEquals(1400, allowed(4000, 2000, 1400))
    }
}
