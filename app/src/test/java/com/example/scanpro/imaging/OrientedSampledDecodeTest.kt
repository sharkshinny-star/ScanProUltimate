package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A code read from a gallery picture (BarcodeFrameAnalyzer.scanImage) now comes from a picture decoded by
 * [ImageProcessor.decodeOrientedSampled] instead of ML Kit's InputImage.fromFilePath. Within the pixel limit it must
 * be exactly the picture fromFilePath made, for every EXIF orientation, so what ML Kit reads cannot change; only a
 * picture over the limit is subsampled.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class OrientedSampledDecodeTest {
    @get:Rule val folder = TemporaryFolder()
    private val app: Application = ApplicationProvider.getApplicationContext()

    /** 48 x 32 with a different colour in each quarter, so each turn and mirror gives a different picture. */
    private fun quarters(): Bitmap {
        val bitmap = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).forEachIndexed { index, colour ->
            paint.color = colour
            val left = (index % 2) * 24f
            val top = (index / 2) * 16f
            canvas.drawRect(left, top, left + 24f, top + 16f, paint)
        }
        return bitmap
    }

    private fun stored(orientation: Int): File {
        val file = folder.newFile("photo_$orientation.jpg")
        file.outputStream().use { assertTrue(quarters().compress(Bitmap.CompressFormat.JPEG, 100, it)) }
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return file
    }

    /** What InputImage.fromFilePath made (vision-common 17.3.0's ImageUtils): a full-size decode turned by this table. */
    private fun mlKitPicture(file: File): Bitmap {
        val decoded = BitmapFactory.decodeFile(file.absolutePath)
        val matrix = Matrix()
        when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            2 -> matrix.postScale(-1f, 1f)
            3 -> matrix.postRotate(180f)
            4 -> matrix.postScale(1f, -1f)
            5 -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            6 -> matrix.postRotate(90f)
            7 -> { matrix.postRotate(-90f); matrix.postScale(-1f, 1f) }
            8 -> matrix.postRotate(-90f)
            else -> return decoded
        }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    private fun pixels(bitmap: Bitmap) = IntArray(bitmap.width * bitmap.height).also {
        bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }

    @Test fun withinTheLimitEveryOrientationGivesThePictureMlKitMade() {
        for (orientation in 1..8) {
            val file = stored(orientation)
            assertEquals(orientation, ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
            val expected = mlKitPicture(file)
            val decoded = ImageProcessor.decodeOrientedSampled(app.contentResolver, Uri.fromFile(file))
            assertNotNull("orientation $orientation", decoded)
            // Orientations 5 to 8 turn the picture a quarter, so it comes out 32 x 48.
            assertEquals("orientation $orientation", if (orientation >= 5) 32 else 48, decoded!!.width)
            assertEquals("orientation $orientation", expected.width, decoded.width)
            assertEquals("orientation $orientation", expected.height, decoded.height)
            assertArrayEquals("orientation $orientation", pixels(expected), pixels(decoded))
        }
    }

    @Test fun aPictureAtTheLimitIsReadAtFullSize() {
        val decoded = ImageProcessor.decodeOrientedSampled(app.contentResolver, Uri.fromFile(stored(1)), maxPixels = 48L * 32)
        assertEquals(48, decoded!!.width)
        assertEquals(32, decoded.height)
    }

    @Test fun aLargerPictureIsReadAtAPowerOfTwoSubsampleAndStillTurned() {
        // 48 x 32 is 1,536 pixels: over a limit of 600 it is read at half size (24 x 16), then turned a quarter.
        val file = stored(ExifInterface.ORIENTATION_ROTATE_90)
        val decoded = ImageProcessor.decodeOrientedSampled(app.contentResolver, Uri.fromFile(file), maxPixels = 600)
        assertEquals(16, decoded!!.width)
        assertEquals(24, decoded.height)
    }

    @Test fun somethingThatIsNoPictureGivesNull() {
        val file = folder.newFile("not_a_picture.jpg").apply { writeText("hello") }
        assertNull(ImageProcessor.decodeOrientedSampled(app.contentResolver, Uri.fromFile(file)))
    }
}
