package com.example.scanpro.work

import android.app.Application
import android.net.Uri
import com.example.scanpro.model.CropQuad
import com.example.scanpro.model.PageFilter
import com.example.scanpro.model.ScanMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The name typed on the review screen travels with the scan to the worker, whichever way the request is stored. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ImportTitleTest {
    private fun request(title: String?, folder: String? = null) = ImportScanWorker.inputFor(
        listOf(Uri.parse("file:///data/user/0/com.scanpro.android/files/pro_scanner_session/s1/raw_1.jpg")),
        ScanMode.DOCUMENT, listOf(CropQuad.DEFAULT), listOf(PageFilter.AUTO), title = title, folder = folder
    )

    @Test
    fun `a typed name is trimmed and kept in WorkManager data and in the saved JSON`() {
        val input = request("  Tax return 2026 ")
        assertEquals("Tax return 2026", input.getString(ImportScanWorker.KEY_TITLE))
        assertEquals("Tax return 2026", ImportRequest.fromData(input.toWorkData()!!).getString(ImportScanWorker.KEY_TITLE))
        assertEquals("Tax return 2026", ImportRequest.fromJson(input.toJson()).getString(ImportScanWorker.KEY_TITLE))
    }

    @Test
    fun `a chosen folder travels the same way, and none or blank means no folder`() {
        val input = request(null, folder = " Tax ")
        assertEquals("Tax", ImportRequest.fromData(input.toWorkData()!!).getString(ImportScanWorker.KEY_FOLDER))
        assertEquals("Tax", ImportRequest.fromJson(input.toJson()).getString(ImportScanWorker.KEY_FOLDER))
        assertNull(request(null).getString(ImportScanWorker.KEY_FOLDER))
        assertNull(request(null, folder = "  ").getString(ImportScanWorker.KEY_FOLDER))
    }

    @Test
    fun `no name or a blank one leaves the title to the automatic naming`() {
        assertNull(request(null).getString(ImportScanWorker.KEY_TITLE))
        assertNull(request("   ").getString(ImportScanWorker.KEY_TITLE))
    }
}
