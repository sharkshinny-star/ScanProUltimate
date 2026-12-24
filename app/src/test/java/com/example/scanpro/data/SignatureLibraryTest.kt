package com.example.scanpro.data

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Saving one more signature never deletes an older one: only the person removes a saved signature. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SignatureLibraryTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun emptyLibrary() {
        File(context.filesDir, "saved_signatures").deleteRecursively()
    }

    @Test
    fun savingManySignaturesKeepsEveryOne() {
        val library = SignatureLibrary(context)
        val files = saveMany(library)
        assertTrue("the first signature is still there", files.first().isFile)
        assertEquals(files.map { it.name }.toSet(), library.items.value.map { it.name }.toSet())
        // Also after a restart, when the list is read from the folder again.
        assertEquals(files.size, SignatureLibrary(context).items.value.size)
    }

    @Test
    fun savingManySignaturesWithADefaultKeepsEveryOne() {
        val library = SignatureLibrary(context)
        val first = saveMany(library, count = 1).single()
        library.setDefault(first)
        val files = saveMany(library)
        assertTrue(files.all { it.isFile })
        assertEquals(files.size + 1, library.items.value.size)
        assertEquals(first.name, library.items.value.first().name)
    }

    private fun saveMany(library: SignatureLibrary, count: Int = 14): List<File> {
        val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        return List(count) { library.save(bitmap) }
    }
}
