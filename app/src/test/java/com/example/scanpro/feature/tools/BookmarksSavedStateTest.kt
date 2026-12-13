package com.example.scanpro.feature.tools

import com.example.scanpro.feature.tools.pages.BookmarksEditorViewModel
import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** A10: a long outline no longer goes into the saved state (TransactionTooLargeException), and edits still survive. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BookmarksSavedStateTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun manual(count: Int): File = File(context.cacheDir, "manual.pdf").also { f ->
        PDFBoxResourceLoader.init(context)
        PDDocument().use { doc ->
            val pages = List(20) { PDPage().also(doc::addPage) }
            val outline = PDDocumentOutline()
            repeat(count) { i ->
                outline.addLast(PDOutlineItem().apply {
                    title = "Section ${i + 1}: a heading of the usual length for a manual"
                    destination = PDPageFitDestination().apply { page = pages[i % pages.size] }
                })
            }
            doc.documentCatalog.documentOutline = outline
            doc.save(f)
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        repeat(400) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(25)
        }
        throw AssertionError("timed out")
    }

    /** The size of [handle]'s contents as Android would parcel them. */
    private fun parcelledBytes(handle: SavedStateHandle): Int {
        val bundle = Bundle()
        handle.keys().forEach { key ->
            when (val v = handle.get<Any>(key)) {
                is Uri -> bundle.putParcelable(key, v)
                is ArrayList<*> -> bundle.putStringArrayList(key, ArrayList(v.map { it.toString() }))
                is Boolean -> bundle.putBoolean(key, v)
                is String -> bundle.putString(key, v)
            }
        }
        val parcel = Parcel.obtain()
        return try { bundle.writeToParcel(parcel, 0); parcel.dataSize() } finally { parcel.recycle() }
    }

    @Test
    fun aLongEditedOutlineSurvivesProcessDeathWithoutFillingTheSavedState() {
        val uri = Uri.fromFile(manual(3_000))
        val handle = SavedStateHandle()
        val first = BookmarksEditorViewModel(context, handle)
        first.open(uri)
        waitFor { !first.state.value.loading && first.state.value.bookmarks.size == 3_000 }
        first.rename(1, "Renamed")
        waitFor { File(context.cacheDir, "bookmarks-edit/outline.bin").isFile }
        assertTrue("saved state ${parcelledBytes(handle)} bytes", parcelledBytes(handle) < 10_000)

        // The process is gone; a new ViewModel starts from the same saved state.
        val second = BookmarksEditorViewModel(context, handle)
        waitFor { !second.state.value.loading && second.state.value.bookmarks.size == 3_000 }
        assertEquals("Renamed", second.state.value.bookmarks[1].title)
        assertTrue(second.state.value.edited)
    }

    /** T55-10: the spill file has one name, so one left by a killed session of another PDF must not come back as this PDF's edits. */
    @Test
    fun aSpillFileLeftByAnotherPdfIsNotRestored() {
        val other = Uri.fromFile(manual(3_000))
        val otherHandle = SavedStateHandle()
        val first = BookmarksEditorViewModel(context, otherHandle)
        first.open(other)
        waitFor { !first.state.value.loading && first.state.value.bookmarks.size == 3_000 }
        first.rename(1, "From the other PDF")
        val spill = File(context.cacheDir, "bookmarks-edit/outline.bin")
        waitFor { spill.isFile }

        // This PDF's session was killed after its saved state named the file but before its own list was written.
        val uri = Uri.fromFile(manual(3_001).copyTo(File(context.cacheDir, "second.pdf"), overwrite = true))
        val handle = SavedStateHandle()
        handle["bookmarks_uri"] = uri
        handle["bookmarks_edited"] = true
        handle["bookmarks_file"] = spill.absolutePath
        val second = BookmarksEditorViewModel(context, handle)
        waitFor { !second.state.value.loading && second.state.value.bookmarks.size == 3_001 }
        assertTrue(second.state.value.bookmarks.none { it.title == "From the other PDF" })
        assertEquals(false, second.state.value.edited)
    }

    @Test
    fun aShortEditedOutlineStaysInTheSavedState() {
        val uri = Uri.fromFile(manual(5))
        val handle = SavedStateHandle()
        val first = BookmarksEditorViewModel(context, handle)
        first.open(uri)
        waitFor { !first.state.value.loading && first.state.value.bookmarks.size == 5 }
        first.rename(0, "Intro")
        val second = BookmarksEditorViewModel(context, handle)
        waitFor { !second.state.value.loading }
        assertEquals("Intro", second.state.value.bookmarks[0].title)
    }
}
