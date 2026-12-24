package com.example.scanpro.core.ui

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.R
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * After-scan audit (2026-12-16): "Share as JPG" in the saved sheet right after a rename shares files with the new name.
 * The sheet hands over the typed name; the document it has may still carry the old one, as the rename saves in the background.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShareImagesNameTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun document(pages: Int): ScanDocument {
        val dir = File(app.filesDir, "documents/d1").apply { mkdirs() }
        return ScanDocument(
            id = "d1", title = "Scan 16 Dec 2026", createdAt = 0L, updatedAt = 0L, pdfPath = File(dir, "d1.pdf").path,
            pages = (0 until pages).map { i ->
                val image = File(dir, "page_$i.jpg").apply { writeText("page $i") }
                ScanPage("p$i", "d1", i, image.path, image.path)
            },
            sizeBytes = 1L
        )
    }

    @Test
    fun `the copies carry the name typed in the sheet, not the stale title`() {
        val copies = copyPagesForShare(app, document(pages = 2), title = "Electricity bill")
        assertEquals(listOf("Electricity bill - 1.jpg", "Electricity bill - 2.jpg"), copies.map { it.name })
        assertEquals("page 1", copies[1].readText())
    }

    @Test
    fun `one page is named after the title alone, and a blank name keeps the document's`() {
        assertEquals(listOf("Lease.jpg"), copyPagesForShare(app, document(pages = 1), title = "Lease").map { it.name })
        assertEquals(listOf("Scan 16 Dec 2026.jpg"), copyPagesForShare(app, document(pages = 1), title = " ").map { it.name })
    }

    // A nearly full phone: a share with pages missing must not open as if it were the whole document.

    private val activity: Activity by lazy { Robolectric.buildActivity(Activity::class.java).setup().get() }

    /** Copies until the [failAt]th file, which stops part-way as it does when the phone fills up. */
    private fun fullAt(failAt: Int): (File, File) -> Unit {
        var calls = 0
        return { source, target ->
            if (++calls == failAt) {
                target.writeText("pa")
                throw IOException("write failed: ENOSPC (No space left on device)")
            }
            source.copyTo(target, overwrite = true)
        }
    }

    private fun shareFolders() = File(app.cacheDir, "exports").listFiles().orEmpty().filter { it.name.startsWith("share_") }.map { it.name }

    private fun assertSaysFullAndSharesNothing(share: () -> Unit) {
        ShadowToast.reset()
        share()
        val deadline = System.currentTimeMillis() + 10_000
        while (ShadowToast.shownToastCount() == 0 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertEquals(app.getString(R.string.err_no_space), ShadowToast.getTextOfLatestToast())
        assertNull("no share sheet", shadowOf(activity).nextStartedActivity)
        assertEquals(emptyList<String>(), shareFolders())
    }

    @Test
    fun `a page that cannot be copied fails the whole share and leaves no copies`() {
        assertThrows(IOException::class.java) { copyPagesForShare(app, document(pages = 3), "Lease", fullAt(3)) }
        assertEquals(emptyList<String>(), shareFolders())
    }

    @Test
    fun `a page whose picture is missing is still left out`() {
        val document = document(pages = 3)
        File(document.pages[1].imagePath).delete()
        assertEquals(listOf("page 0", "page 2"), copyPagesForShare(app, document, "Lease").map { it.readText() })
    }

    @Test
    fun `sharing pictures on a full phone says so`() =
        assertSaysFullAndSharesNothing { shareImages(activity, document(pages = 3), "Lease", fullAt(3)) }

    @Test
    fun `sharing PDFs on a full phone says so`() {
        val document = document(pages = 1).also { File(it.pdfPath).writeText("%PDF") }
        assertSaysFullAndSharesNothing { sharePdfs(activity, listOf(document), fullAt(1)) }
        assertSaysFullAndSharesNothing { sharePdfs(activity, listOf(document, document), fullAt(2)) }
    }

    @Test
    fun `sharing a long text on a full phone says so`() {
        val document = document(pages = 1).let { d ->
            d.copy(pages = d.pages.map { it.copy(ocrText = "x".repeat(MAX_INLINE_TEXT_CHARS + 1)) })
        }
        assertSaysFullAndSharesNothing {
            shareOcrText(activity, document) { file, _ -> file.writeText("x"); throw IOException("write failed: ENOSPC (No space left on device)") }
        }
    }
}
