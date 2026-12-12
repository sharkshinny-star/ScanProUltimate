package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** P8: opaque (JPEG) page thumbnails are held as RGB_565; a source that can carry transparency keeps alpha. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class ThumbnailStoreConfigTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun write(name: String, format: Bitmap.CompressFormat, argb: Int): String {
        val file = File(context.filesDir, name)
        val bitmap = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(argb) }
        FileOutputStream(file).use { check(bitmap.compress(format, 90, it)) }
        return file.absolutePath
    }

    @Test
    fun jpegThumbnailsAreRgb565OnFirstLoadAndFromDisk() {
        val path = write("opaque.jpg", Bitmap.CompressFormat.JPEG, Color.rgb(200, 120, 40))
        val first = requireNotNull(ThumbnailStore.load(context, path, 128))
        assertEquals(Bitmap.Config.RGB_565, first.config)
        // The second call reads the preview written by the first.
        val second = requireNotNull(ThumbnailStore.load(context, path, 128))
        assertEquals(Bitmap.Config.RGB_565, second.config)
        assertEquals(second.width * second.height * 2, second.byteCount)
    }

    @Test
    fun aTransparentPngKeepsItsAlpha() {
        val path = write("clear.png", Bitmap.CompressFormat.PNG, Color.argb(0, 0, 0, 0))
        val bitmap = requireNotNull(ThumbnailStore.load(context, path, 128))
        assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
        assertTrue(bitmap.hasAlpha())
        assertEquals(0, Color.alpha(bitmap.getPixel(1, 1)))
    }
}
