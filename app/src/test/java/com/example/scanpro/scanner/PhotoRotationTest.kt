package com.example.scanpro.scanner

import android.app.Application
import android.graphics.Bitmap
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Review m2: a turn replaces the photo in one rename and leaves nothing beside it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PhotoRotationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `a turn is written to the photo and leaves no working copy`() {
        val session = temp.newFolder("session")
        val photo = java.io.File(session, "raw_1.jpg")
        photo.outputStream().use { Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        // As CameraX writes it: an upright orientation tag.
        ExifInterface(photo.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
        }.saveAttributes()
        rotatePhotoAtomically(photo, 90)
        assertEquals(90, ExifInterface(photo.absolutePath).rotationDegrees)
        rotatePhotoAtomically(photo, -90)
        assertEquals(0, ExifInterface(photo.absolutePath).rotationDegrees)
        assertEquals(listOf("raw_1.jpg"), session.list()!!.toList())
        assertEquals(listOf(photo), sessionPhotos(session))
    }

    @Test
    fun `a photo that cannot be turned is left as it was`() {
        val session = temp.newFolder("session")
        val photo = java.io.File(session, "raw_2.jpg").apply { writeText("not a jpeg") }
        val failed = runCatching { rotatePhotoAtomically(photo, 90) }.isFailure
        assertTrue(failed)
        assertEquals("not a jpeg", photo.readText())
        assertEquals(listOf("raw_2.jpg"), session.list()!!.toList())
    }
}
