package com.example.scanpro.core.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.scanpro.model.ScanDocument
import com.example.scanpro.model.ScanPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
