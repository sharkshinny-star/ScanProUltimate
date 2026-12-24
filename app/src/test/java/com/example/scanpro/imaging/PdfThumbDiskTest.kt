package com.example.scanpro.imaging

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first-page pictures kept between starts (F798): what may be kept, that nothing of a file's name is in the folder, and how they go. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class PdfThumbDiskTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val folder get() = File(app.cacheDir, "file_thumbs")
    private val phonePdf = "content://media/external/file/41"

    private fun picture(colour: Int = Color.RED) = Bitmap.createBitmap(96, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(colour) }

    @Before fun empty() { PdfThumbDisk.clear(app) }

    @Test fun `only a file read where it lies may be kept`() {
        assertTrue(PdfThumbDisk.mayKeep(app, Uri.parse(phonePdf)))
        assertTrue(PdfThumbDisk.mayKeep(app, Uri.parse("content://com.android.providers.downloads.documents/document/7")))
        assertTrue(PdfThumbDisk.mayKeep(app, File("/storage/emulated/0/Download/Bill.pdf")))
        // The app's own folders hold unlocked copies of protected PDFs and the tools' results: never.
        assertFalse(PdfThumbDisk.mayKeep(app, File(app.cacheDir, "pdf_working_copies/unlocked.pdf")))
        assertFalse(PdfThumbDisk.mayKeep(app, File(app.cacheDir, "exports/Loan papers unlocked.pdf")))
        assertFalse(PdfThumbDisk.mayKeep(app, File(app.filesDir, "tool_results/Invoice compressed.pdf")))
        assertFalse(PdfThumbDisk.mayKeep(app, Uri.fromFile(File(app.cacheDir, "exports/x.pdf"))))
        assertFalse(PdfThumbDisk.mayKeep(app, Uri.parse("content://${app.packageName}.files/exports/x.pdf")))
        assertFalse(PdfThumbDisk.mayKeep(app, File(app.cacheDir, "../cache/exports/x.pdf")))
        assertFalse(PdfThumbDisk.mayKeep(app, "a name"))
    }

    @Test fun `a picture comes back for the same version only, and the folder says nothing of the file`() {
        PdfThumbDisk.write(app, phonePdf, "100|2048|96", picture())
        val back = PdfThumbDisk.read(app, phonePdf, "100|2048|96")
        assertNotNull(back)
        assertEquals(96 to 128, back!!.width to back.height)
        assertNull("the file changed", PdfThumbDisk.read(app, phonePdf, "200|2048|96"))
        assertNull("another file", PdfThumbDisk.read(app, "content://media/external/file/42", "100|2048|96"))
        val names = folder.list()!!.toList()
        assertEquals(1, names.size)
        assertTrue("a hash, not an address: $names", names.single().matches(Regex("[0-9a-f]{24}-[0-9a-f]{24}[.]jpg")))
        // A new version takes the old one's place.
        PdfThumbDisk.write(app, phonePdf, "200|4096|96", picture(Color.BLUE))
        assertEquals(1, folder.list()!!.size)
        assertNull(PdfThumbDisk.read(app, phonePdf, "100|2048|96"))
    }

    @Test fun `taken off the list, or the list cleared, the pictures go`() {
        PdfThumbDisk.write(app, phonePdf, "1", picture())
        PdfThumbDisk.write(app, "content://media/external/file/42", "1", picture())
        PdfThumbDisk.forget(app, phonePdf)
        assertNull(PdfThumbDisk.read(app, phonePdf, "1"))
        assertNotNull(PdfThumbDisk.read(app, "content://media/external/file/42", "1"))
        PdfThumbDisk.clear(app)
        assertFalse(folder.exists())
        assertNull(PdfThumbDisk.read(app, "content://media/external/file/42", "1"))
    }

    @Test fun `the oldest go when the folder is over its budget`() {
        folder.mkdirs()
        repeat(10) { i -> File(folder, "f$i.jpg").apply { writeBytes(ByteArray(1000)); setLastModified(1_000_000L + i * 1000) } }
        PdfThumbDisk.trim(folder, maxBytes = 8_000, trimTo = 5_000)
        assertEquals(listOf("f5.jpg", "f6.jpg", "f7.jpg", "f8.jpg", "f9.jpg"), folder.list()!!.sorted())
        PdfThumbDisk.trim(folder, maxBytes = 8_000, trimTo = 5_000)
        assertEquals("under the budget nothing goes", 5, folder.list()!!.size)
    }
}
