package com.example.scanpro.feature.tools

import android.net.Uri
import android.os.Looper
import com.example.scanpro.R
import com.example.scanpro.core.notifications.AppNotifications
import com.example.scanpro.core.operations.OperationRunner
import com.example.scanpro.core.text.AppStrings
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.RecentPdfStore
import com.example.scanpro.data.RepositoryTestBase
import com.example.scanpro.data.SettingsStore
import com.example.scanpro.data.ToolResultsStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** tools-1: a failed Remove watermark says the watermark could not be removed, not that it could not be applied. */
class RemoveWatermarkFailureTextTest : RepositoryTestBase() {
    @Test fun removeWatermarkFailureNamesTheRemoval() {
        PDFBoxResourceLoader.init(context)
        AppStrings.init(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val notifications = AppNotifications(context, SettingsStore(context))
        val viewModel = PdfToolsViewModel(
            context, RecentPdfStore(context), ToolResultsStore(context), ocr,
            OperationRunner(context, DocumentLibrary(repository, scope), scope, notifications), notifications, scope,
        )
        val garbage = File(context.cacheDir, "not a pdf.pdf").apply { writeText("this is not a PDF at all") }

        viewModel.removeWatermark(Uri.fromFile(garbage))
        val deadline = System.currentTimeMillis() + 30_000
        while (viewModel.failure.value == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }

        val expected = context.getString(R.string.tools_err_remove_watermark)
        assertEquals(expected, viewModel.failure.value)
        assertNotEquals(context.getString(R.string.tools_err_watermark), viewModel.failure.value)
    }
}
