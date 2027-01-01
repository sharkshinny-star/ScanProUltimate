package com.example.scanpro.scanner.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** F886: on a full phone the photos picked in the camera were called unreadable, and half of one could stay in the scan. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PickedPhotosTest {
    @get:Rule val folder = TemporaryFolder()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun photo(name: String, stream: InputStream): Uri =
        Uri.parse("content://photos/$name").also { shadowOf(app.contentResolver).registerInputStream(it, stream) }

    private val jpeg = ByteArrayOutputStream().also { Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    private fun failing(message: String) = object : InputStream() {
        private var given = 0
        override fun read(): Int = if (given++ < 500) 0xFF else throw IOException(message)
    }

    @Test fun noRoomIsToldFromAPhotoThatCannotBeRead() {
        assertEquals(PickResult.NoRoom, copyPick(app, photo("full", failing("write failed: ENOSPC (No space left on device)")), folder.root))
        assertEquals(PickResult.Unreadable, copyPick(app, photo("lost", failing("connection reset")), folder.root))
        assertEquals("nothing of either photo stays in the scan", emptyList<File>(), folder.root.listFiles()!!.toList())
        assertTrue(copyPick(app, photo("fine", ByteArrayInputStream(jpeg)), folder.root) is PickResult.Copied)
        assertEquals(1, folder.root.listFiles()!!.size)
    }

    @Test fun theMessageNamesTheFullPhoneFirst() {
        val full = app.getString(R.string.err_no_space)
        assertEquals(full, skippedPicksMessage(app.resources, heic = 0, unreadable = 0, overLimit = 0, limit = 100, noRoom = true))
        val both = skippedPicksMessage(app.resources, heic = 0, unreadable = 1, overLimit = 0, limit = 100, noRoom = true)!!
        assertTrue(both, both.startsWith(full) && both.lines().size == 2)
        assertNull(skippedPicksMessage(app.resources, heic = 0, unreadable = 0, overLimit = 0, limit = 100))
    }
}
