package com.example.scanpro.imaging

import android.graphics.Bitmap
import android.graphics.Color
import com.example.scanpro.model.AnnotationType
import com.example.scanpro.model.PageAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A redaction cut by a crop keeps its whole box; only the part on the page is painted, in its right place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarksPastTheEdgeTest {
    private fun painted(x: Float, width: Float): List<Int> {
        val page = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val out = ImageProcessor.applyAnnotations(page, listOf(PageAnnotation(type = AnnotationType.REDACT, x = x, y = 0.4f, width = width, height = 0.2f)))
        return (0 until 100).filter { out.getPixel(it, 50) == Color.BLACK }
    }

    @Test
    fun onlyThePartOnThePageIsPainted() {
        assertEquals((0 until 30).toList(), painted(-0.2f, 0.5f))
        assertEquals((80 until 100).toList(), painted(0.8f, 0.5f))
        assertEquals((0 until 100).toList(), painted(-1f, 3f))
        assertEquals((20 until 50).toList(), painted(0.2f, 0.3f))
    }

    @Test
    fun aRedactionCroppedAwayPaintsNothing() {
        assertEquals(emptyList<Int>(), painted(-2f, 0.5f))
        assertEquals(emptyList<Int>(), painted(1.2f, 0.5f))
    }
}
