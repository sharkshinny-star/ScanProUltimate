package com.example.scanpro.core.ui

import android.app.Application
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** PDF to images and Extract images results go to the gallery as Pictures/Document Scanner-PDF Converter, published (not left pending). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class GallerySaverTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun file(name: String) = File(context.cacheDir, name).apply { writeBytes(byteArrayOf(1, 2, 3)) }

    @Test fun savesEachPictureUnderPicturesDocumentScannerPDFConverterWithItsOwnTypeAndClearsPending() {
        val files = listOf(file("page_1.jpg"), file("page_2.png"), file("page_3.webp"), file("notes.txt"))
        assertEquals(3, GallerySaver.save(context, files))

        val resolver = shadowOf(context.contentResolver)
        val inserts = resolver.insertStatements.filter { it.uri == MediaStore.Images.Media.EXTERNAL_CONTENT_URI }
        assertEquals(listOf("image/jpeg", "image/png", "image/webp"), inserts.map { it.contentValues.getAsString(MediaStore.Images.Media.MIME_TYPE) })
        assertEquals(listOf("page_1.jpg", "page_2.png", "page_3.webp"), inserts.map { it.contentValues.getAsString(MediaStore.Images.Media.DISPLAY_NAME) })
        inserts.forEach {
            assertEquals("Pictures/Document Scanner-PDF Converter", it.contentValues.getAsString(MediaStore.Images.Media.RELATIVE_PATH))
            assertEquals(1, it.contentValues.getAsInteger(MediaStore.Images.Media.IS_PENDING))
        }
        val updates = resolver.updateStatements
        assertEquals(3, updates.size)
        updates.forEach { assertEquals(0, it.contentValues.getAsInteger(MediaStore.Images.Media.IS_PENDING)) }
    }

    @Test @Config(sdk = [28])
    fun savesNothingBeforeAndroid10() {
        assertEquals(0, GallerySaver.save(context, listOf(file("page_1.jpg"))))
        assertEquals(0, shadowOf(context.contentResolver).insertStatements.size)
    }
}
