package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import com.example.scanpro.scanner.ui.reviewShownBitmap
import com.example.scanpro.scanner.ui.rotatePreviewBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class ScanReviewRotatePreviewTest {

    @Test
    fun `rotatePreviewBitmap swaps dimensions and rotates pixels clockwise and anticlockwise`() {
        val source = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            setPixel(0, 0, Color.RED)
            setPixel(3, 0, Color.BLUE)
        }

        val cw = rotatePreviewBitmap(source, clockwise = true)
        assertNotNull(cw)
        assertEquals(2, cw!!.width)
        assertEquals(4, cw.height)
        assertEquals(Color.RED, cw.getPixel(1, 0))
        assertEquals(Color.BLUE, cw.getPixel(1, 3))

        val ccw = rotatePreviewBitmap(source, clockwise = false)
        assertNotNull(ccw)
        assertEquals(2, ccw!!.width)
        assertEquals(4, ccw.height)
        assertEquals(Color.RED, ccw.getPixel(0, 3))
        assertEquals(Color.BLUE, ccw.getPixel(0, 0))
    }

    @Test
    fun `reviewShownBitmap keeps rotatedPlaceholder over raw photo and blank frame until resultPreview lands`() {
        val warped = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val result = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val rotated = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val filtered = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val raw = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)

        // While re-decoding after Rotate: raw is null, result is null -> keeps rotated placeholder (no blank flash).
        assertSame(rotated, reviewShownBitmap(false, null, null, rotated, null, null))
        // After raw photo decodes but before cropped result renders -> keeps rotated placeholder (no uncropped flash).
        assertSame(rotated, reviewShownBitmap(false, null, null, rotated, filtered, raw))
        // Once fresh cropped result finishes -> shows resultPreview.
        assertSame(result, reviewShownBitmap(false, warped, result, rotated, filtered, raw))
        // Without a rotation placeholder -> unchanged fallback order.
        assertSame(filtered, reviewShownBitmap(false, null, null, null, filtered, raw))
        assertSame(raw, reviewShownBitmap(false, null, null, null, null, raw))
        // Compare Original still shows warpedPreviewBase.
        assertSame(warped, reviewShownBitmap(true, warped, result, rotated, filtered, raw))
    }
}
