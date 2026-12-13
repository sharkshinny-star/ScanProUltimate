package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.NormalizedPoint
import com.example.scanpro.model.PageAdjustments
import com.example.scanpro.model.PageFilter
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R102: the review's finished-page preview cuts the page out once ([ImageProcessor.prepareWarpedPreviewBase]) and then
 * only applies the look to it ([ImageProcessor.renderLookPreview]) for every slider step, instead of decoding and
 * cutting out the photo each time. The result must have the shape of the full render, and the base must stay usable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PreviewBaseReuseTest {
    @get:Rule val folder = TemporaryFolder()

    private val crop = CropQuad(
        NormalizedPoint(0.2f, 0.1f), NormalizedPoint(0.8f, 0.1f), NormalizedPoint(0.8f, 0.9f), NormalizedPoint(0.2f, 0.9f)
    )

    private fun photo(): Pair<File, Bitmap> {
        val bitmap = Bitmap.createBitmap(1000, 750, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.DKGRAY)
        canvas.drawRect(200f, 75f, 800f, 675f, Paint().apply { color = Color.WHITE })
        val file = folder.newFile("photo.jpg")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return file to bitmap
    }

    @Test
    fun theLookOnTheBaseHasTheShapeOfTheFullRenderAndLeavesTheBaseAlone() {
        val (file, source) = photo()
        val adjustments = PageAdjustments.DEFAULT
        val full = ImageProcessor.renderPreview(file, PageFilter.ORIGINAL, 0, crop, adjustments, maxDimension = 1400)
        val base = ImageProcessor.prepareWarpedPreviewBase(source, crop, maxDimension = 1400)
        val first = ImageProcessor.renderLookPreview(base, PageFilter.ORIGINAL, adjustments)
        val second = ImageProcessor.renderLookPreview(base, PageFilter.ORIGINAL, adjustments)
        // Within a pixel or two: one path decodes the file (JPEG), the other starts from the in-memory photo.
        assertEquals(full.width.toFloat(), first.width.toFloat(), 2f)
        assertEquals(full.height.toFloat(), first.height.toFloat(), 2f)
        assertFalse("the base is never recycled", base.isRecycled)
        assertEquals(first.width, second.width)
        assertFalse(first === base)
    }
}
