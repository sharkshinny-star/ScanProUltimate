package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class DuplicatePagesTest {
    /** A white page with a few dark blocks; [seed] moves the blocks so different seeds are different pages. */
    private fun page(seed: Int, brightness: Int = 0, width: Int = 400): Bitmap {
        val bmp = Bitmap.createBitmap(width, width * 4 / 3, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(250 - brightness, 250 - brightness, 250 - brightness))
        val p = Paint().apply { color = Color.rgb(30, 30, 30) }
        val s = width / 400f
        for (i in 0 until 6) {
            val top = ((seed * 37 + i * 61) % 300 + 20) * s
            val left = ((seed * 53 + i * 29) % 200 + 20) * s
            c.drawRect(left, top, left + (60 + (seed + i) % 5 * 20) * s, top + 18 * s, p)
        }
        return bmp
    }

    @Test fun theSamePageScannedTwiceIsFoundEvenWithAnotherSizeAndBrightness() {
        val hashes = listOf(page(1), page(2), page(1, brightness = 12, width = 300), page(3)).map { DuplicatePages.hash(it) }
        assertEquals(listOf(listOf(1, 3)), DuplicatePages.groups(hashes))
    }

    @Test fun differentPagesAreNotReported() {
        val hashes = (1..5).map { DuplicatePages.hash(page(it * 7)) }
        assertTrue(DuplicatePages.groups(hashes).isEmpty())
    }

    @Test fun threeCopiesFormOneGroupAndUnreadablePagesAreSkipped() {
        val h = DuplicatePages.hash(page(4))
        assertEquals(listOf(listOf(1, 2, 4)), DuplicatePages.groups(listOf(h, h, null, h)))
    }

    @Test fun anUnreadableFileGivesNoHash() {
        assertEquals(null, DuplicatePages.hashFile("/no/such/file.jpg"))
    }
}
