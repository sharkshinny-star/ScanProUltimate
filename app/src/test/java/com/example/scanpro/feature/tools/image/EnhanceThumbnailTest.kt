package com.example.scanpro.feature.tools.image

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import com.example.scanpro.imaging.ImageEnhanceConfig
import com.example.scanpro.imaging.ImageLook
import com.example.scanpro.imaging.ImageToolsEngine
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** H4: a look's thumbnail goes through the very pipeline the saved picture does, so the two agree. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class EnhanceThumbnailTest {
    private val calls = mutableListOf<Pair<PageFilter, PageAdjustments>>()

    /** A stand-in for the OpenCV filters: a different grey for each filter, shifted by brightness. */
    private val fake: (Bitmap, PageFilter, PageAdjustments, Int) -> Bitmap = { src, filter, adj, _ ->
        calls += filter to adj
        val grey = (filter.ordinal * 40 + (adj.brightness * 50).toInt() + 60).coerceIn(0, 255)
        Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(grey, grey, grey)) }
    }

    private fun source() = Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }

    @Test fun aThumbnailEqualsTheOutputForTheSameLook() {
        for (look in ImageLook.entries) {
            val config = ImageEnhanceConfig(look, removeShadows = true, rotation = 90, brightness = 0.3f, contrast = 1.2f)
            val src = source()
            calls.clear()
            val thumb = enhanceLookThumbnail(src, config, fake)
            val out = ImageToolsEngine.applyEnhance(src, config, fake)
            assertEquals("$look filter and adjustments", calls[0], calls[1])
            assertEquals(0.3f, calls[0].second.brightness, 0f)
            assertEquals(1.2f, calls[0].second.contrast, 0f)
            assertEquals(out.width, thumb.width)
            assertEquals(out.height, thumb.height)
            assertEquals(out.getPixel(3, 3), thumb.getPixel(3, 3))
        }
    }

    @Test fun differentLooksGiveDifferentThumbnails() {
        val pixels = ImageLook.entries.filter { it != ImageLook.ORIGINAL }.map { enhanceLookThumbnail(source(), ImageEnhanceConfig(it), fake).getPixel(1, 1) }
        assertEquals(pixels.size, pixels.toSet().size)
        assertNotEquals(pixels[0], enhanceLookThumbnail(source(), ImageEnhanceConfig(ImageLook.AUTO, brightness = 0.8f), fake).getPixel(1, 1))
    }

    @Test fun brightnessAndContrastCountAsAChange() {
        assertTrue(ImageEnhanceConfig(ImageLook.ORIGINAL, brightness = 0.1f).changesAnything)
        assertTrue(ImageEnhanceConfig(ImageLook.ORIGINAL, contrast = 1.2f).changesLook)
        assertEquals(false, ImageEnhanceConfig(ImageLook.ORIGINAL).changesAnything)
    }
}
