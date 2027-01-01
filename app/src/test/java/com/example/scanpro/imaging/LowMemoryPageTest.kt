package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.scanpro.R
import com.example.scanpro.core.text.UserFacingException
import com.example.scanpro.model.PageFilter
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNativeBitmapFactory
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** A phone with room for pictures of up to [most] pixels; a larger one ends as Android ends it: null, or thrown before Android 8. */
@Implements(BitmapFactory::class)
class SmallMemoryBitmapFactory : ShadowNativeBitmapFactory() {
    companion object {
        var most = Long.MAX_VALUE
        var throws = false

        @Implementation
        @JvmStatic
        fun decodeFile(path: String?, options: BitmapFactory.Options?): Bitmap? {
            fun read(with: BitmapFactory.Options?): Bitmap? = Shadow.directlyOn(
                BitmapFactory::class.java, "decodeFile",
                ClassParameter.from(String::class.java, path), ClassParameter.from(BitmapFactory.Options::class.java, with)
            )
            if (options?.inJustDecodeBounds != true) {
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { read(it) }
                val sample = maxOf(1, options?.inSampleSize ?: 1)
                if ((size.outWidth / sample).toLong() * (size.outHeight / sample) > most) if (throws) throw OutOfMemoryError("test") else return null
            }
            return read(options)
        }
    }
}

/** F886: a page there was no memory for was taken for a photo nobody can read, left out of the document and then deleted. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, shadows = [SmallMemoryBitmapFactory::class])
class LowMemoryPageTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var photo: File

    @Before fun aSoundPhoto() {
        photo = folder.newFile("raw.jpg")
        val bitmap = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    @After fun roomAgain() {
        SmallMemoryBitmapFactory.most = Long.MAX_VALUE
        SmallMemoryBitmapFactory.throws = false
    }

    private fun render(source: File = photo) = File(folder.root, "page.jpg").also { ImageProcessor.renderPage(source, it, PageFilter.ORIGINAL, 0) }

    private fun size(file: File) = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(file.path, it) }.let { it.outWidth to it.outHeight }

    @Test fun aPageThatFitsAtHalfItsSizeIsSaved() {
        for (throws in listOf(false, true)) {
            SmallMemoryBitmapFactory.throws = throws
            SmallMemoryBitmapFactory.most = 1_000_000
            assertEquals("throws $throws", 800 to 600, size(render()))
        }
    }

    @Test fun aPageThereIsNoRoomForIsNotAnUnreadablePhoto() {
        for (throws in listOf(false, true)) {
            SmallMemoryBitmapFactory.throws = throws
            SmallMemoryBitmapFactory.most = 20_000
            assertThrows("throws $throws", OutOfMemoryError::class.java) { render() }
        }
    }

    @Test fun aBrokenPhotoStillCountsAsUnreadable() {
        val broken = folder.newFile("broken.jpg").apply { writeText("not a picture") }
        val error = assertThrows(UserFacingException::class.java) { render(broken) }
        assertEquals(R.string.err_could_not_decode_image, error.messageRes)
        assertTrue(size(render()).first == 1600)
    }
}
